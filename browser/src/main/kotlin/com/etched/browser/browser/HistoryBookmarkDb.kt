// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord

/**
 * Lazy SQLite store for bookmarks and history. Never opened during cold start.
 */
class HistoryBookmarkDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "etched_places.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE bookmarks (url TEXT PRIMARY KEY, title TEXT NOT NULL, created_at INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE history (url TEXT PRIMARY KEY, title TEXT NOT NULL, visited_at INTEGER NOT NULL)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun addBookmark(url: String, title: String) {
        if (url.isBlank() || url == "about:blank") return
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeBookmark(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    fun updateBookmarkTitle(url: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val cv = ContentValues().apply { put("title", clean) }
        writableDatabase.update("bookmarks", cv, "url = ?", arrayOf(url))
    }

    fun isBookmarked(url: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ? LIMIT 1", arrayOf(url)).use {
            return it.moveToFirst()
        }
    }

    fun listBookmarks(): List<BookmarkRecord> {
        val out = ArrayList<BookmarkRecord>()
        readableDatabase.query("bookmarks", null, null, null, null, null, "created_at DESC").use { c ->
            while (c.moveToNext()) {
                out.add(BookmarkRecord(c.getString(0), c.getString(1), c.getLong(2)))
            }
        }
        return out
    }

    fun recordVisit(url: String, title: String) {
        if (url.isBlank() || url == "about:blank") return
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("visited_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listHistory(limit: Int = 50): List<HistoryRecord> {
        val out = ArrayList<HistoryRecord>()
        readableDatabase.query("history", null, null, null, null, null, "visited_at DESC", "$limit")
            .use { c ->
                while (c.moveToNext()) {
                    out.add(HistoryRecord(c.getString(0), c.getString(1), c.getLong(2)))
                }
            }
        return out
    }

    fun deleteHistory(url: String) {
        writableDatabase.delete("history", "url = ?", arrayOf(url))
    }

    fun clearHistorySince(cutoffEpochMs: Long) {
        writableDatabase.delete("history", "visited_at >= ?", arrayOf(cutoffEpochMs.toString()))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }
}
