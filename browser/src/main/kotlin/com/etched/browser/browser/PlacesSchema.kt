// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * SQLite schema & v4 -> v5 migration definitions for [HistoryBookmarkDb],
 * shared between the runtime database helper and real-SQLite migration tests.
 */
object PlacesSchema {
    const val SCHEMA_VERSION = 10
    const val ACTIVE_FILTER = "deleted = 0"
    const val DEFAULT_PROFILE_ID = "default"

    val V4_CREATE_STATEMENTS: List<String> = listOf(
        "CREATE TABLE bookmarks (url TEXT PRIMARY KEY, title TEXT NOT NULL, created_at INTEGER NOT NULL, " +
            "folder TEXT NOT NULL DEFAULT '')",
        "CREATE TABLE history (url TEXT PRIMARY KEY, title TEXT NOT NULL, visited_at INTEGER NOT NULL, " +
            "visit_count INTEGER NOT NULL DEFAULT 1)",
        "CREATE TABLE IF NOT EXISTS shortcuts (id TEXT PRIMARY KEY, title TEXT NOT NULL, " +
            "url TEXT UNIQUE NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0)",
    )

    val V5_CREATE_STATEMENTS: List<String> = listOf(
        "CREATE TABLE bookmarks (url TEXT PRIMARY KEY, title TEXT NOT NULL, created_at INTEGER NOT NULL, " +
            "folder TEXT NOT NULL DEFAULT '', sync_id TEXT NOT NULL DEFAULT '', folder_id TEXT, " +
            "order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE history (url TEXT PRIMARY KEY, title TEXT NOT NULL, visited_at INTEGER NOT NULL, " +
            "visit_count INTEGER NOT NULL DEFAULT 1, hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS shortcuts (id TEXT PRIMARY KEY, title TEXT NOT NULL, " +
            "url TEXT UNIQUE NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0, sync_id TEXT NOT NULL DEFAULT '', " +
            "order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS bookmark_folders (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "parent_id TEXT, order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS history_clears (id TEXT PRIMARY KEY, cleared_before_ms INTEGER NOT NULL, hlc TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS sync_tombstones (kind TEXT NOT NULL, sync_id TEXT NOT NULL, hlc TEXT NOT NULL, PRIMARY KEY (kind, sync_id))",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_active ON bookmarks(deleted, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_sync ON bookmarks(sync_id)",
        "CREATE INDEX IF NOT EXISTS idx_history_active ON history(deleted, visited_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_shortcuts_active ON shortcuts(deleted, position ASC, created_at ASC)",
        "CREATE INDEX IF NOT EXISTS idx_folders_active ON bookmark_folders(deleted, order_key ASC)",
    )

    val V5_MIGRATION_DDL: List<String> = listOf(
        "ALTER TABLE bookmarks ADD COLUMN sync_id TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE bookmarks ADD COLUMN folder_id TEXT",
        "ALTER TABLE bookmarks ADD COLUMN order_key TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE bookmarks ADD COLUMN hlc TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE bookmarks ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE history ADD COLUMN hlc TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE history ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE shortcuts ADD COLUMN sync_id TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE shortcuts ADD COLUMN order_key TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE shortcuts ADD COLUMN hlc TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE shortcuts ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0",
        "CREATE TABLE IF NOT EXISTS bookmark_folders (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "parent_id TEXT, order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS history_clears (id TEXT PRIMARY KEY, cleared_before_ms INTEGER NOT NULL, hlc TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS sync_tombstones (kind TEXT NOT NULL, sync_id TEXT NOT NULL, hlc TEXT NOT NULL, PRIMARY KEY (kind, sync_id))",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_active ON bookmarks(deleted, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_sync ON bookmarks(sync_id)",
        "CREATE INDEX IF NOT EXISTS idx_history_active ON history(deleted, visited_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_shortcuts_active ON shortcuts(deleted, position ASC, created_at ASC)",
        "CREATE INDEX IF NOT EXISTS idx_folders_active ON bookmark_folders(deleted, order_key ASC)",
    )

    val V6_CREATE_STATEMENTS: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS profiles (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "context_id TEXT UNIQUE NOT NULL, color_index INTEGER NOT NULL DEFAULT 0, " +
            "icon TEXT NOT NULL DEFAULT 'user', is_default INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0)",
        "INSERT OR IGNORE INTO profiles (id, name, context_id, color_index, icon, is_default, created_at) " +
            "VALUES ('default', 'Default', 'default', 0, 'user', 1, 0)",
        "CREATE TABLE bookmarks (profile_id TEXT NOT NULL DEFAULT 'default', url TEXT NOT NULL, " +
            "title TEXT NOT NULL, created_at INTEGER NOT NULL, folder TEXT NOT NULL DEFAULT '', " +
            "sync_id TEXT NOT NULL DEFAULT '', folder_id TEXT, order_key TEXT NOT NULL DEFAULT '', " +
            "hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "PRIMARY KEY (profile_id, url))",
        "CREATE TABLE history (profile_id TEXT NOT NULL DEFAULT 'default', url TEXT NOT NULL, " +
            "title TEXT NOT NULL, visited_at INTEGER NOT NULL, visit_count INTEGER NOT NULL DEFAULT 1, " +
            "hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "PRIMARY KEY (profile_id, url))",
        "CREATE TABLE IF NOT EXISTS shortcuts (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL DEFAULT 'default', " +
            "title TEXT NOT NULL, url TEXT NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0, sync_id TEXT NOT NULL DEFAULT '', " +
            "order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "UNIQUE (profile_id, url))",
        "CREATE TABLE IF NOT EXISTS bookmark_folders (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL DEFAULT 'default', " +
            "name TEXT NOT NULL, parent_id TEXT, order_key TEXT NOT NULL DEFAULT '', " +
            "hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS history_clears (id TEXT PRIMARY KEY, cleared_before_ms INTEGER NOT NULL, hlc TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS sync_tombstones (kind TEXT NOT NULL, sync_id TEXT NOT NULL, hlc TEXT NOT NULL, PRIMARY KEY (kind, sync_id))",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_active ON bookmarks(profile_id, deleted, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_sync ON bookmarks(profile_id, sync_id)",
        "CREATE INDEX IF NOT EXISTS idx_history_active ON history(profile_id, deleted, visited_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_shortcuts_active ON shortcuts(profile_id, deleted, position ASC, created_at ASC)",
        "CREATE INDEX IF NOT EXISTS idx_folders_active ON bookmark_folders(profile_id, deleted, order_key ASC)",
    )

    val V6_MIGRATION_DDL: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS profiles (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "context_id TEXT UNIQUE NOT NULL, color_index INTEGER NOT NULL DEFAULT 0, " +
            "icon TEXT NOT NULL DEFAULT 'user', is_default INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0)",
        "INSERT OR IGNORE INTO profiles (id, name, context_id, color_index, icon, is_default, created_at) " +
            "VALUES ('default', 'Default', 'default', 0, 'user', 1, 0)",
        // Rebuild bookmarks with composite PK (profile_id, url) preserving every v5 row under 'default'.
        "CREATE TABLE bookmarks_v6 (profile_id TEXT NOT NULL DEFAULT 'default', url TEXT NOT NULL, " +
            "title TEXT NOT NULL, created_at INTEGER NOT NULL, folder TEXT NOT NULL DEFAULT '', " +
            "sync_id TEXT NOT NULL DEFAULT '', folder_id TEXT, order_key TEXT NOT NULL DEFAULT '', " +
            "hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "PRIMARY KEY (profile_id, url))",
        "INSERT INTO bookmarks_v6 (profile_id, url, title, created_at, folder, sync_id, folder_id, order_key, hlc, deleted) " +
            "SELECT 'default', url, title, created_at, folder, sync_id, folder_id, order_key, hlc, deleted FROM bookmarks",
        "DROP TABLE bookmarks",
        "ALTER TABLE bookmarks_v6 RENAME TO bookmarks",
        // Rebuild history with composite PK (profile_id, url).
        "CREATE TABLE history_v6 (profile_id TEXT NOT NULL DEFAULT 'default', url TEXT NOT NULL, " +
            "title TEXT NOT NULL, visited_at INTEGER NOT NULL, visit_count INTEGER NOT NULL DEFAULT 1, " +
            "hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "PRIMARY KEY (profile_id, url))",
        "INSERT INTO history_v6 (profile_id, url, title, visited_at, visit_count, hlc, deleted) " +
            "SELECT 'default', url, title, visited_at, visit_count, hlc, deleted FROM history",
        "DROP TABLE history",
        "ALTER TABLE history_v6 RENAME TO history",
        // Rebuild shortcuts with UNIQUE (profile_id, url).
        "CREATE TABLE shortcuts_v6 (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL DEFAULT 'default', " +
            "title TEXT NOT NULL, url TEXT NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
            "created_at INTEGER NOT NULL DEFAULT 0, sync_id TEXT NOT NULL DEFAULT '', " +
            "order_key TEXT NOT NULL DEFAULT '', hlc TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
            "UNIQUE (profile_id, url))",
        "INSERT INTO shortcuts_v6 (id, profile_id, title, url, color, position, created_at, sync_id, order_key, hlc, deleted) " +
            "SELECT id, 'default', title, url, color, position, created_at, sync_id, order_key, hlc, deleted FROM shortcuts",
        "DROP TABLE shortcuts",
        "ALTER TABLE shortcuts_v6 RENAME TO shortcuts",
        // Add profile_id column to bookmark_folders.
        "ALTER TABLE bookmark_folders ADD COLUMN profile_id TEXT NOT NULL DEFAULT 'default'",
        "DROP INDEX IF EXISTS idx_bookmarks_active",
        "DROP INDEX IF EXISTS idx_bookmarks_sync",
        "DROP INDEX IF EXISTS idx_history_active",
        "DROP INDEX IF EXISTS idx_shortcuts_active",
        "DROP INDEX IF EXISTS idx_folders_active",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_active ON bookmarks(profile_id, deleted, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_bookmarks_sync ON bookmarks(profile_id, sync_id)",
        "CREATE INDEX IF NOT EXISTS idx_history_active ON history(profile_id, deleted, visited_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_shortcuts_active ON shortcuts(profile_id, deleted, position ASC, created_at ASC)",
        "CREATE INDEX IF NOT EXISTS idx_folders_active ON bookmark_folders(profile_id, deleted, order_key ASC)",
    )

    val V7_CREATE_STATEMENTS: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS profiles (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "context_id TEXT UNIQUE NOT NULL, color_index INTEGER NOT NULL DEFAULT 0, " +
            "icon TEXT NOT NULL DEFAULT 'user', emoji TEXT NOT NULL DEFAULT '', " +
            "is_default INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL DEFAULT 0)",
        "INSERT OR IGNORE INTO profiles (id, name, context_id, color_index, icon, emoji, is_default, created_at) " +
            "VALUES ('default', 'Default', 'default', 0, 'user', '', 1, 0)",
    ) + V6_CREATE_STATEMENTS.drop(2)

    val V7_MIGRATION_DDL: List<String> = listOf(
        "ALTER TABLE profiles ADD COLUMN emoji TEXT NOT NULL DEFAULT ''",
    )

    val V8_CREATE_STATEMENTS: List<String> = V7_CREATE_STATEMENTS + listOf(
        "CREATE TABLE IF NOT EXISTS web_apps (id TEXT PRIMARY KEY, " +
            "profile_id TEXT NOT NULL DEFAULT 'default', name TEXT NOT NULL, " +
            "short_name TEXT NOT NULL, start_url TEXT NOT NULL, scope TEXT NOT NULL, " +
            "origin TEXT NOT NULL, display TEXT NOT NULL DEFAULT 'standalone', " +
            "orientation TEXT NOT NULL DEFAULT 'any', theme_color INTEGER, " +
            "background_color INTEGER, icon_path TEXT NOT NULL DEFAULT '', " +
            "created_at INTEGER NOT NULL DEFAULT 0, last_launched_at INTEGER NOT NULL DEFAULT 0, " +
            "UNIQUE (profile_id, start_url))",
        "CREATE INDEX IF NOT EXISTS idx_web_apps_profile ON web_apps(profile_id, last_launched_at DESC)",
    )

    val V8_MIGRATION_DDL: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS web_apps (id TEXT PRIMARY KEY, " +
            "profile_id TEXT NOT NULL DEFAULT 'default', name TEXT NOT NULL, " +
            "short_name TEXT NOT NULL, start_url TEXT NOT NULL, scope TEXT NOT NULL, " +
            "origin TEXT NOT NULL, display TEXT NOT NULL DEFAULT 'standalone', " +
            "orientation TEXT NOT NULL DEFAULT 'any', theme_color INTEGER, " +
            "background_color INTEGER, icon_path TEXT NOT NULL DEFAULT '', " +
            "created_at INTEGER NOT NULL DEFAULT 0, last_launched_at INTEGER NOT NULL DEFAULT 0, " +
            "UNIQUE (profile_id, start_url))",
        "CREATE INDEX IF NOT EXISTS idx_web_apps_profile ON web_apps(profile_id, last_launched_at DESC)",
    )

    val V9_MIGRATION_DDL: List<String> = listOf(
        "ALTER TABLE web_apps ADD COLUMN is_site_shortcut INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE web_apps ADD COLUMN allowed_domains TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE web_apps ADD COLUMN allow_subdomains INTEGER NOT NULL DEFAULT 1",
    )

    val V9_CREATE_STATEMENTS: List<String> = V7_CREATE_STATEMENTS + listOf(
        "CREATE TABLE IF NOT EXISTS web_apps (id TEXT PRIMARY KEY, " +
            "profile_id TEXT NOT NULL DEFAULT 'default', name TEXT NOT NULL, " +
            "short_name TEXT NOT NULL, start_url TEXT NOT NULL, scope TEXT NOT NULL, " +
            "origin TEXT NOT NULL, display TEXT NOT NULL DEFAULT 'standalone', " +
            "orientation TEXT NOT NULL DEFAULT 'any', theme_color INTEGER, " +
            "background_color INTEGER, icon_path TEXT NOT NULL DEFAULT '', " +
            "created_at INTEGER NOT NULL DEFAULT 0, last_launched_at INTEGER NOT NULL DEFAULT 0, " +
            "is_site_shortcut INTEGER NOT NULL DEFAULT 0, " +
            "allowed_domains TEXT NOT NULL DEFAULT '', " +
            "allow_subdomains INTEGER NOT NULL DEFAULT 1, " +
            "UNIQUE (profile_id, start_url))",
        "CREATE INDEX IF NOT EXISTS idx_web_apps_profile ON web_apps(profile_id, last_launched_at DESC)",
    )

    val V10_MIGRATION_DDL: List<String> = listOf(
        "ALTER TABLE profiles ADD COLUMN locked INTEGER NOT NULL DEFAULT 0",
    )

    val V10_CREATE_STATEMENTS: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS profiles (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
            "context_id TEXT UNIQUE NOT NULL, color_index INTEGER NOT NULL DEFAULT 0, " +
            "icon TEXT NOT NULL DEFAULT 'user', emoji TEXT NOT NULL DEFAULT '', " +
            "is_default INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL DEFAULT 0, " +
            "locked INTEGER NOT NULL DEFAULT 0)",
        "INSERT OR IGNORE INTO profiles (id, name, context_id, color_index, icon, emoji, is_default, created_at, locked) " +
            "VALUES ('default', 'Default', 'default', 0, 'user', '', 1, 0, 0)",
    ) + V9_CREATE_STATEMENTS.drop(2)
}
