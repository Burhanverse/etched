// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.data;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.apiext.ArchivedTab;
import com.etched.browser.apiext.TabArchiveApi;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Standalone SQLite archive store for idle tabs (Blueprint §5.3).
 * Private tabs (tab.aerogel == true) are never archived.
 */
public final class TabArchiveDatabase extends SQLiteOpenHelper implements TabArchiveApi {
    private static final String DB_NAME = "etched_archive.db";
    private static final int DB_VERSION = 1;
    private static final String TABLE = "archived_tabs";
    private static final String PREFS = "etched_archive_prefs";
    private static final String KEY_HOURS = "archive_after_hours";

    private final SharedPreferences mPrefs;

    public TabArchiveDatabase(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        mPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE "
                        + TABLE
                        + " ("
                        + "id TEXT PRIMARY KEY,"
                        + "url TEXT NOT NULL,"
                        + "title TEXT NOT NULL,"
                        + "favicon BLOB,"
                        + "scroll_y INTEGER NOT NULL DEFAULT 0,"
                        + "thumbnail BLOB,"
                        + "archived_at INTEGER NOT NULL"
                        + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}

    public void archiveIfEligible(
            TabInfo tab,
            @Nullable byte[] faviconPng,
            int scrollY,
            @Nullable byte[] thumbnailPng) {
        if (tab == null || tab.aerogel) return;
        archive(tab.url, tab.title, faviconPng, scrollY, thumbnailPng);
    }

    @Override
    public List<ArchivedTab> list() {
        List<ArchivedTab> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c =
                db.query(
                        TABLE,
                        new String[] {
                            "id", "url", "title", "favicon", "scroll_y", "thumbnail", "archived_at"
                        },
                        null,
                        null,
                        null,
                        null,
                        "archived_at DESC")) {
            while (c.moveToNext()) {
                out.add(
                        new ArchivedTab(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getBlob(3),
                                c.getInt(4),
                                c.getBlob(5),
                                c.getLong(6)));
            }
        }
        return out;
    }

    @Override
    public void archive(
            String url,
            String title,
            @Nullable byte[] faviconPng,
            int scrollY,
            @Nullable byte[] thumbnailPng) {
        if (url == null || url.isEmpty() || "about:blank".equals(url)) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("id", UUID.randomUUID().toString());
        cv.put("url", url);
        cv.put("title", title == null ? url : title);
        cv.put("favicon", faviconPng);
        cv.put("scroll_y", scrollY);
        cv.put("thumbnail", thumbnailPng);
        cv.put("archived_at", System.currentTimeMillis());
        db.insertWithOnConflict(TABLE, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Override
    public void restore(String archiveId) {
        remove(archiveId);
    }

    @Override
    public void remove(String archiveId) {
        getWritableDatabase().delete(TABLE, "id = ?", new String[] {archiveId});
    }

    @Override
    public void clearAll() {
        getWritableDatabase().delete(TABLE, null, null);
    }

    @Override
    public int getArchiveAfterHours() {
        return mPrefs.getInt(KEY_HOURS, 24);
    }

    @Override
    public void setArchiveAfterHours(int hours) {
        mPrefs.edit().putInt(KEY_HOURS, hours).apply();
    }
}
