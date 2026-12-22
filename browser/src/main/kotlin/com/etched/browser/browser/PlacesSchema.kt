// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * SQLite schema & v4 -> v5 migration definitions for [HistoryBookmarkDb],
 * shared between the runtime database helper and real-SQLite migration tests.
 */
object PlacesSchema {
    const val SCHEMA_VERSION = 5
    const val ACTIVE_FILTER = "deleted = 0"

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
}
