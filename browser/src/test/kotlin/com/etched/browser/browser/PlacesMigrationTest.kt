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

        // 4. Verify soft-delete hides rows from active queries while retaining tombstones for sync.
        runSqlite(
            dbFile,
            """
            UPDATE bookmarks SET deleted = 1, hlc = '9000:0:devA' WHERE url = 'https://example.com';
            UPDATE history SET deleted = 1, hlc = '9000:1:devA' WHERE url = 'https://news.ycombinator.com';
            UPDATE shortcuts SET deleted = 1, hlc = '9000:2:devA' WHERE id = 'sc2';
            """.trimIndent(),
        )
        assertEquals("https://mozilla.org", runSqlite(dbFile, "SELECT url FROM bookmarks WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("https://mozilla.org", runSqlite(dbFile, "SELECT url FROM history WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("sc1", runSqlite(dbFile, "SELECT id FROM shortcuts WHERE ${PlacesSchema.ACTIVE_FILTER};"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks;"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM history;"))
        assertEquals("2", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts;"))

        // 5. Verify re-adding a soft-deleted row resurrects it cleanly.
        runSqlite(dbFile, "UPDATE bookmarks SET deleted = 0, hlc = '9500:0:devA' WHERE url = 'https://example.com';")
        val activeBookmarks = runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks WHERE ${PlacesSchema.ACTIVE_FILTER};")
        assertTrue(activeBookmarks == "2")
    }
}
