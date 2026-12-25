// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadDbStoreTest {

    private fun sample() = DownloadItem(
        id = "d1",
        url = "https://example.org/file.zip",
        filename = "file.zip",
        mimeType = "application/zip",
        totalBytes = 10_000L,
        bytesDownloaded = 4000L,
        status = DownloadStatus.DOWNLOADING,
        failure = DownloadFailure(FailureKind.TRANSIENT, 503, "Server error 503"),
        etag = "\"v9\"",
        lastModified = "Wed, 01 Jan 2025 00:00:00 GMT",
        partMap = "0-4999:4000;5000-9999:0",
        contentUri = "content://media/external/downloads/42",
        sourceTempPath = "/data/user/0/com.etched/files/download-response-staging/response-1.tmp",
        capturePending = true,
        host = "example.org",
        createdAt = 123L,
        completedAt = 456L,
        referer = "https://example.org/page",
        userAgent = "EtchedTest",
        resumable = true,
        retryAttempt = 2,
        retryDelaySec = 5L,
        speedLimitBytesPerSec = 1024L,
        splitParts = 4,
        multithreadingParts = 2,
        tabId = "tab-1",
    )

    @Test fun rowRoundTripPreservesFields() {
        val item = sample()
        val restored = DownloadRowMapper.fromRow(DownloadRowMapper.toRow(item))
        assertEquals(item.id, restored.id)
        assertEquals(item.url, restored.url)
        assertEquals(item.filename, restored.filename)
        assertEquals(item.mimeType, restored.mimeType)
        assertEquals(item.totalBytes, restored.totalBytes)
        assertEquals(item.bytesDownloaded, restored.bytesDownloaded)
        assertEquals(item.status, restored.status)
        assertEquals(item.failure, restored.failure)
        assertEquals(item.etag, restored.etag)
        assertEquals(item.lastModified, restored.lastModified)
        assertEquals(item.partMap, restored.partMap)
        assertEquals(item.contentUri, restored.contentUri)
        assertEquals(item.sourceTempPath, restored.sourceTempPath)
        assertEquals(item.capturePending, restored.capturePending)
        assertEquals(item.host, restored.host)
        assertEquals(item.createdAt, restored.createdAt)
        assertEquals(item.referer, restored.referer)
        assertEquals(item.userAgent, restored.userAgent)
        assertEquals(item.resumable, restored.resumable)
        assertEquals(item.retryAttempt, restored.retryAttempt)
        assertEquals(item.speedLimitBytesPerSec, restored.speedLimitBytesPerSec)
        assertEquals(item.splitParts, restored.splitParts)
        assertEquals(item.tabId, restored.tabId)
    }

    @Test fun rowNeverContainsCookieOrAuthorization() {
        val row = DownloadRowMapper.toRow(sample())
        assertFalse(row.keys.any { it.contains("cookie", ignoreCase = true) || it.contains("auth", ignoreCase = true) })
        assertFalse(row.values.any { it.toString().contains("Bearer") })
        assertEquals(DownloadRowMapper.COLUMNS.toSet(), row.keys)
    }

    @Test fun inMemoryStoreEnforcesPrivacyRule() {
        val store = InMemoryDownloadItemStore()
        val pub = sample()
        val priv = sample().copy(id = "priv", isPrivate = true)
        val blob = sample().copy(id = "blob", url = "blob:https://example.org/x")
        store.upsert(pub)
        store.upsert(priv)
        store.upsert(blob)
        val loaded = store.loadAll()
        assertEquals(listOf("d1"), loaded.map { it.id })
        store.upsert(pub.copy(status = DownloadStatus.COMPLETE))
        store.clearFinished()
        assertTrue(store.loadAll().isEmpty())
    }

    @Test fun corruptStatusFallsBackToFailed() {
        val row = DownloadRowMapper.toRow(sample()).toMutableMap()
        row["status"] = "BOGUS"
        assertEquals(DownloadStatus.FAILED, DownloadRowMapper.fromRow(row).status)
    }
}
