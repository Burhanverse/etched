// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadDatabase / DownloadPersistence

package com.etched.browser.browser.download

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.DownloadWaitReason
import com.etched.browser.engineapi.FailureKind

/**
 * Pure row mapping for the downloads table. No cookies, no Authorization,
 * no blob:/data: URLs are ever represented here (manager filters via
 * [DownloadPrivacyPolicy.shouldPersist] before calling the store).
 */
object DownloadRowMapper {
    val COLUMNS = listOf(
        "id", "url", "filename", "mime", "total", "downloaded", "status", "wait_reason",
        "failure_kind", "failure_status", "failure_message", "etag", "last_modified",
        "part_map", "completed_mask", "part_offsets", "public_uri", "source_path", "capture_pending",
        "host", "created_at",
        "completed_at", "referer", "user_agent", "is_private", "resumable", "retry_enabled",
        "unmetered_only", "retry_attempt", "retry_delay_sec", "speed_limit", "split_parts",
        "multi_parts", "tab_id", "profile_id",
    )

    fun toRow(item: DownloadItem): Map<String, Any?> = mapOf(
        "id" to item.id,
        "url" to item.url,
        "filename" to item.filename,
        "mime" to item.mimeType,
        "total" to item.totalBytes,
        "downloaded" to item.bytesDownloaded,
        "status" to item.status.name,
        "wait_reason" to item.waitReason.name,
        "failure_kind" to item.failure?.kind?.name,
        "failure_status" to item.failure?.httpStatus,
        "failure_message" to item.failure?.message,
        "etag" to item.etag,
        "last_modified" to item.lastModified,
        "part_map" to item.partMap,
        "completed_mask" to item.completedPartsMask,
        "part_offsets" to item.partOffsets,
        "public_uri" to item.contentUri,
        "source_path" to item.sourceTempPath,
        "capture_pending" to if (item.capturePending) 1 else 0,
        "host" to item.host,
        "created_at" to item.createdAt,
        "completed_at" to item.completedAt,
        "referer" to item.referer,
        "user_agent" to item.userAgent,
        "is_private" to if (item.isPrivate) 1 else 0,
        "resumable" to if (item.resumable) 1 else 0,
        "retry_enabled" to if (item.retryEnabled) 1 else 0,
        "unmetered_only" to if (item.unmeteredOnly) 1 else 0,
        "retry_attempt" to item.retryAttempt,
        "retry_delay_sec" to item.retryDelaySec,
        "speed_limit" to item.speedLimitBytesPerSec,
        "split_parts" to item.splitParts,
        "multi_parts" to item.multithreadingParts,
        "tab_id" to item.tabId,
        "profile_id" to item.profileId,
    )

    fun fromRow(row: Map<String, Any?>): DownloadItem {
        fun s(key: String): String? = row[key] as? String
        fun l(key: String): Long = (row[key] as? Number)?.toLong() ?: 0L
        fun i(key: String): Int = (row[key] as? Number)?.toInt() ?: 0
        fun b(key: String): Boolean = ((row[key] as? Number)?.toInt() ?: 0) != 0
        val status = runCatching { DownloadStatus.valueOf(s("status") ?: DownloadStatus.FAILED.name) }
            .getOrDefault(DownloadStatus.FAILED)
        val wait = runCatching { DownloadWaitReason.valueOf(s("wait_reason") ?: DownloadWaitReason.NONE.name) }
            .getOrDefault(DownloadWaitReason.NONE)
        val failureKind = s("failure_kind")?.let { runCatching { FailureKind.valueOf(it) }.getOrNull() }
        val failureStatus = (row["failure_status"] as? Number)?.toInt()
        val failure = failureKind?.let {
            DownloadFailure(it, failureStatus, s("failure_message"))
        } ?: s("failure_message")?.let { DownloadFailure(FailureKind.TRANSIENT, failureStatus, it) }
        return DownloadItem(
            id = s("id").orEmpty(),
            url = s("url").orEmpty(),
            filename = s("filename") ?: "download",
            mimeType = s("mime"),
            totalBytes = l("total").let { if (it == 0L) -1L else it },
            bytesDownloaded = l("downloaded"),
            status = status,
            waitReason = wait,
            failure = failure,
            etag = s("etag"),
            lastModified = s("last_modified"),
            partMap = s("part_map"),
            completedPartsMask = l("completed_mask"),
            partOffsets = s("part_offsets").orEmpty(),
            contentUri = s("public_uri"),
            sourceTempPath = s("source_path"),
            capturePending = b("capture_pending"),
            host = s("host").orEmpty(),
            createdAt = l("created_at"),
            completedAt = l("completed_at"),
            referer = s("referer"),
            userAgent = s("user_agent"),
            isPrivate = b("is_private"),
            resumable = b("resumable"),
            retryEnabled = b("retry_enabled"),
            unmeteredOnly = b("unmetered_only"),
            retryAttempt = i("retry_attempt"),
            retryDelaySec = l("retry_delay_sec"),
            speedLimitBytesPerSec = l("speed_limit"),
            splitParts = i("split_parts"),
            multithreadingParts = i("multi_parts"),
            tabId = s("tab_id").orEmpty(),
            profileId = s("profile_id")?.trim()?.takeIf { it.isNotEmpty() }
                ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
        )
    }
}

/**
 * Lazy SQLite persistence for non-private rows only. The database file is not
 * opened until the first upsert/load (i.e. lazy manager init), so cold start
 * stays untouched.
 */
class DownloadDbStore(context: Context) : DownloadItemStore {
    private val helper = object : SQLiteOpenHelper(
        context.applicationContext, DB_NAME, null, DB_VERSION,
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE downloads (
                    id TEXT PRIMARY KEY, url TEXT NOT NULL, filename TEXT NOT NULL,
                    mime TEXT, total INTEGER NOT NULL, downloaded INTEGER NOT NULL,
                    status TEXT NOT NULL, wait_reason TEXT,
                    failure_kind TEXT, failure_status INTEGER, failure_message TEXT,
                    etag TEXT, last_modified TEXT, part_map TEXT,
                    completed_mask INTEGER NOT NULL, part_offsets TEXT,
                    public_uri TEXT, source_path TEXT, capture_pending INTEGER NOT NULL DEFAULT 0,
                    host TEXT, created_at INTEGER NOT NULL,
                    completed_at INTEGER, referer TEXT, user_agent TEXT,
                    is_private INTEGER NOT NULL, resumable INTEGER NOT NULL,
                    retry_enabled INTEGER NOT NULL, unmetered_only INTEGER NOT NULL,
                    retry_attempt INTEGER NOT NULL, retry_delay_sec INTEGER NOT NULL,
                    speed_limit INTEGER NOT NULL, split_parts INTEGER NOT NULL,
                    multi_parts INTEGER NOT NULL, tab_id TEXT,
                    profile_id TEXT NOT NULL DEFAULT 'default'
                )"""
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN source_path TEXT")
            }
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN capture_pending INTEGER NOT NULL DEFAULT 0")
            }
            if (oldVersion < 4) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN profile_id TEXT NOT NULL DEFAULT 'default'")
            }
        }
    }

    @Synchronized
    override fun loadAll(): List<DownloadItem> {
        val db = helper.readableDatabase
        val out = ArrayList<DownloadItem>()
        db.query("downloads", null, null, null, null, null, "created_at DESC").use { cursor ->
            val names = cursor.columnNames
            while (cursor.moveToNext()) {
                val row = HashMap<String, Any?>()
                for ((index, name) in names.withIndex()) {
                    row[name] = when (cursor.getType(index)) {
                        android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                        android.database.Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                        android.database.Cursor.FIELD_TYPE_NULL -> null
                        else -> cursor.getString(index)
                    }
                }
                out += DownloadRowMapper.fromRow(row)
            }
        }
        return out
    }

    @Synchronized
    override fun upsert(item: DownloadItem) {
        if (!DownloadPrivacyPolicy.shouldPersist(item)) {
            delete(item.id)
            return
        }
        val values = ContentValues()
        for ((key, value) in DownloadRowMapper.toRow(item)) {
            when (value) {
                null -> values.putNull(key)
                is String -> values.put(key, value)
                is Long -> values.put(key, value)
                is Int -> values.put(key, value)
                is Boolean -> values.put(key, if (value) 1 else 0)
                else -> values.put(key, value.toString())
            }
        }
        helper.writableDatabase.replace("downloads", null, values)
    }

    @Synchronized
    override fun delete(id: String) {
        runCatching {
            helper.writableDatabase.delete("downloads", "id = ?", arrayOf(id))
        }
    }

    @Synchronized
    override fun clearFinished() {
        val terminal = DownloadStatus.TERMINAL.joinToString(",") { "'${it.name}'" }
        runCatching {
            helper.writableDatabase.execSQL("DELETE FROM downloads WHERE status IN ($terminal)")
        }
    }

    @Synchronized
    override fun close() {
        runCatching { helper.close() }
    }

    companion object {
        const val DB_NAME = "etched_downloads.db"
        const val DB_VERSION = 4
    }
}
