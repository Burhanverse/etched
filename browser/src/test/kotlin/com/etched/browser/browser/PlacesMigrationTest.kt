// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlacesMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun runSqlite(dbFile: File, sql: String): String {
        val proc = ProcessBuilder("sqlite3", dbFile.absolutePath, sql)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        assertEquals("sqlite3 failed ($exit): $out", 0, exit)
        return out.trim()
    }

    @Test
    fun v4DatabaseMigratesToV5PreservingRowsAndSoftDeletingCleanly() {
        val dbFile = tempFolder.newFile("places_v4.db")
        // 1. Create authentic v4 schema and populate real v4 rows.
        val setupSql = buildString {
            PlacesSchema.V4_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO bookmarks VALUES ('https://mozilla.org', 'Mozilla', 1000, 'Dev');\n")
            append("INSERT INTO bookmarks VALUES ('https://example.com', 'Example', 2000, '');\n")
            append("INSERT INTO history VALUES ('https://mozilla.org', 'Mozilla', 5000, 3);\n")
            append("INSERT INTO history VALUES ('https://news.ycombinator.com', 'HN', 6000, 1);\n")
            append("INSERT INTO shortcuts VALUES ('sc1', 'Mozilla', 'https://mozilla.org', NULL, 0, 1000);\n")
            append("INSERT INTO shortcuts VALUES ('sc2', 'Example', 'https://example.com', 12345, 1, 2000);\n")
            append("PRAGMA user_version = 4;\n")
        }
        runSqlite(dbFile, setupSql)

        // 2. Apply v5 migration DDL.
        val migrateSql = buildString {
            PlacesSchema.V5_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        // 3. Verify all v4 rows survived with deleted = 0.
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("0", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmark_folders WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("0", runSqlite(dbFile, "SELECT COUNT(*) FROM history_clears;"))

        // 4. Verify real deletes purge URLs/titles from history & bookmarks, leaving only hash-only tombstones when sync is ON.
        val secretUrl = "https://example.com/private-history-path"
        val secretTitle = "SecretHistoryTitle"
        runSqlite(
            dbFile,
            """
            INSERT INTO history VALUES ('$secretUrl', '$secretTitle', 7000, 1, '8000:0:devA', 0);
            DELETE FROM history WHERE url = '$secretUrl';
            INSERT INTO sync_tombstones VALUES ('history', 'hist_deadbeef1234', '9000:1:devA');
            DELETE FROM bookmarks WHERE url = 'https://example.com';
            """.trimIndent(),
        )
        assertEquals("https://mozilla.org", runSqlite(dbFile, "SELECT url FROM bookmarks WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM sync_tombstones WHERE kind = 'history';"))

        // Inspect full DB dump to guarantee deleted URL/title is completely gone from SQLite.
        val dump = runSqlite(dbFile, ".dump")
        assertTrue(!dump.contains(secretUrl))
        assertTrue(!dump.contains(secretTitle))
    }

    @Test
    fun v5DatabaseMigratesToV6PreservingRowsAndIsolatingProfiles() {
        val dbFile = tempFolder.newFile("places_v5.db")
        val setupSql = buildString {
            PlacesSchema.V5_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO bookmarks VALUES ('https://shared.example/', 'Default BM', 1000, 'Work', 'bm_1', 'fld_1', 'a0', '1000:0:d', 0);\n")
            append("INSERT INTO history VALUES ('https://shared.example/', 'Default Hist', 2000, 4, '2000:0:d', 0);\n")
            append("INSERT INTO shortcuts VALUES ('sc_def', 'Default SC', 'https://shared.example/', NULL, 0, 1000, 'sc_1', 'a0', '1000:0:d', 0);\n")
            append("INSERT INTO bookmark_folders VALUES ('fld_1', 'Work', NULL, 'a0', '1000:0:d', 0);\n")
            append("PRAGMA user_version = 5;\n")
        }
        runSqlite(dbFile, setupSql)

        val migrateSql = buildString {
            PlacesSchema.V6_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        // Default profile exists and every v5 row survives under profile_id = 'default'.
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM profiles WHERE id = 'default' AND is_default = 1;"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks WHERE profile_id = 'default' AND url = 'https://shared.example/';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE profile_id = 'default' AND visit_count = 4;"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts WHERE profile_id = 'default' AND id = 'sc_def';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmark_folders WHERE profile_id = 'default' AND id = 'fld_1';"))

        // Second profile ('work') stores the exact same URL independently without colliding.
        runSqlite(
            dbFile,
            """
            INSERT INTO profiles VALUES ('work', 'Work', 'work', 2, 'briefcase', 0, 5000);
            INSERT INTO bookmarks VALUES ('work', 'https://shared.example/', 'Work BM', 3000, '', '', NULL, 'a0', '3000:0:l', 0);
            INSERT INTO history VALUES ('work', 'https://shared.example/', 'Work Hist', 4000, 1, '4000:0:l', 0);
            INSERT INTO shortcuts VALUES ('sc_work', 'work', 'Work SC', 'https://shared.example/', NULL, 0, 3000, '', 'a0', '3000:0:l', 0);
            """.trimIndent(),
        )
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks;"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM history;"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts;"))
        // Sync query locked to 'default' never sees 'work' rows.
        assertEquals("Default BM", runSqlite(dbFile, "SELECT title FROM bookmarks WHERE profile_id = 'default' AND deleted = 0;"))

        // Deleting 'work' wipes only 'work' rows and leaves 'default' untouched.
        runSqlite(
            dbFile,
            """
            DELETE FROM bookmarks WHERE profile_id = 'work';
            DELETE FROM history WHERE profile_id = 'work';
            DELETE FROM shortcuts WHERE profile_id = 'work';
            DELETE FROM profiles WHERE id = 'work' AND is_default = 0;
            """.trimIndent(),
        )
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts WHERE profile_id = 'default';"))
        assertEquals("0", runSqlite(dbFile, "SELECT COUNT(*) FROM profiles WHERE id = 'work';"))
    }

    @Test
    fun v6DatabaseMigratesToV7AddingEmojiColumnAndPreservingProfiles() {
        val dbFile = tempFolder.newFile("places_v6.db")
        val setupSql = buildString {
            PlacesSchema.V6_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO profiles VALUES ('work', 'Work', 'work', 2, 'briefcase', 0, 5000);\n")
            append("PRAGMA user_version = 6;\n")
        }
        runSqlite(dbFile, setupSql)

        val migrateSql = buildString {
            PlacesSchema.V7_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM profiles;"))
        assertEquals("''", runSqlite(dbFile, "SELECT quote(emoji) FROM profiles WHERE id = 'default';"))
        assertEquals("briefcase", runSqlite(dbFile, "SELECT icon FROM profiles WHERE id = 'work';"))
        assertEquals("''", runSqlite(dbFile, "SELECT quote(emoji) FROM profiles WHERE id = 'work';"))

        // Update Default & Work with custom icon + emoji including multi-codepoint flag / skin tone.
        runSqlite(
            dbFile,
            """
            UPDATE profiles SET icon = 'home', emoji = '🏠' WHERE id = 'default';
            UPDATE profiles SET icon = 'star', emoji = '🇮🇳' WHERE id = 'work';
            """.trimIndent(),
        )
        assertEquals("🏠", runSqlite(dbFile, "SELECT emoji FROM profiles WHERE id = 'default';"))
        assertEquals("🇮🇳", runSqlite(dbFile, "SELECT emoji FROM profiles WHERE id = 'work';"))
    }

    @Test
    fun v7DatabaseMigratesToV8AddingWebAppsTableAndIsolatingProfiles() {
        val dbFile = tempFolder.newFile("places_v7.db")
        val setupSql = buildString {
            PlacesSchema.V7_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO profiles VALUES ('work', 'Work', 'work', 2, 'briefcase', '', 0, 5000);\n")
            append("PRAGMA user_version = 7;\n")
        }
        runSqlite(dbFile, setupSql)

        val migrateSql = buildString {
            PlacesSchema.V8_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        // Same start_url can exist separately in default and work, never duplicated within one profile.
        runSqlite(
            dbFile,
            """
            INSERT INTO web_apps VALUES ('w_def', 'default', 'App', 'App', 'https://app.example/', 'https://app.example/', 'https://app.example', 'standalone', 'any', NULL, NULL, '', 100, 100);
            INSERT INTO web_apps VALUES ('w_wrk', 'work', 'App', 'App', 'https://app.example/', 'https://app.example/', 'https://app.example', 'standalone', 'any', NULL, NULL, '', 200, 200);
            """.trimIndent(),
        )
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM web_apps;"))
        // Deleting 'work' profile removes only 'work' web apps.
        runSqlite(dbFile, "DELETE FROM web_apps WHERE profile_id = 'work';")
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM web_apps WHERE profile_id = 'default';"))
    }

    @Test
    fun v8DatabaseMigratesToV9AddingSiteShortcutColumnsPreservingWebApps() {
        val dbFile = tempFolder.newFile("places_v8.db")
        val setupSql = buildString {
            PlacesSchema.V8_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO web_apps VALUES ('w_existing', 'default', 'Mail', 'Mail', 'https://mail.example/', 'https://mail.example/', 'https://mail.example', 'standalone', 'any', NULL, NULL, '', 100, 100);\n")
            append("PRAGMA user_version = 8;\n")
        }
        runSqlite(dbFile, setupSql)

        val migrateSql = buildString {
            PlacesSchema.V9_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        assertEquals("0", runSqlite(dbFile, "SELECT is_site_shortcut FROM web_apps WHERE id = 'w_existing';"))
        assertEquals("''", runSqlite(dbFile, "SELECT quote(allowed_domains) FROM web_apps WHERE id = 'w_existing';"))
        assertEquals("1", runSqlite(dbFile, "SELECT allow_subdomains FROM web_apps WHERE id = 'w_existing';"))

        runSqlite(
            dbFile,
            "INSERT INTO web_apps VALUES ('sc_work', 'work', 'Docs', 'Docs', 'https://docs.example/', 'https://docs.example/', 'https://docs.example', 'standalone', 'any', NULL, NULL, '', 200, 200, 1, 'docs.example\nauth.example.org', 1);",
        )
        assertEquals("1", runSqlite(dbFile, "SELECT is_site_shortcut FROM web_apps WHERE id = 'sc_work';"))
    }

    @Test
    fun v9DatabaseMigratesToV10AddingProfileLockColumnDefaultingUnlocked() {
        val dbFile = tempFolder.newFile("places_v9.db")
        val setupSql = buildString {
            PlacesSchema.V9_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO profiles VALUES ('work', 'Work', 'work', 2, 'briefcase', '', 0, 100);\n")
            append("PRAGMA user_version = 9;\n")
        }
        runSqlite(dbFile, setupSql)

        val migrateSql = buildString {
            PlacesSchema.V10_MIGRATION_DDL.forEach { append(it).append(";\n") }
            append("PRAGMA user_version = ${PlacesSchema.SCHEMA_VERSION};\n")
        }
        runSqlite(dbFile, migrateSql)

        assertEquals("0", runSqlite(dbFile, "SELECT locked FROM profiles WHERE id = 'default';"))
        assertEquals("0", runSqlite(dbFile, "SELECT locked FROM profiles WHERE id = 'work';"))
        runSqlite(dbFile, "UPDATE profiles SET locked = 1 WHERE id = 'default';")
        assertEquals("1", runSqlite(dbFile, "SELECT locked FROM profiles WHERE id = 'default';"))
    }
}
