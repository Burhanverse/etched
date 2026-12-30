// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ZenSyncPolicyAndManagerTests {
    @Test
    fun writeOwnershipBlocksOverlapWithWebDavAndDefaultsOff() {
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenSpaces(false, false, false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenSpaces(true, true, true).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenSpaces(true, true, false).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenSpaces(true, false, true).allowed)

        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(false, true, false, false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, false, false, false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true, true, true).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true, true, false).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true, false, true).allowed)
    }

    @Test
    fun sendTabPolicyBlocksPrivateAndNonHttp() {
        assertFalse(SyncWriteOwnershipPolicy.canSendTab("https://example.com", isPrivate = true).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canSendTab("javascript:alert(1)", isPrivate = false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canSendTab("about:blank", isPrivate = false).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canSendTab("https://example.com", isPrivate = false).allowed)
    }

    @Test
    fun retryPolicyBacksOffAndRespectsOfflineAndDebounce() {
        assertEquals(30_000L, ZenSyncRetryPolicy.backoffDelayMs(1))
        assertEquals(60_000L, ZenSyncRetryPolicy.backoffDelayMs(2))
        assertEquals(5L * 60_000L, ZenSyncRetryPolicy.backoffDelayMs(3))
        assertEquals(15L * 60_000L, ZenSyncRetryPolicy.backoffDelayMs(4))
        assertEquals(15L * 60_000L, ZenSyncRetryPolicy.backoffDelayMs(99))

        assertFalse(ZenSyncRetryPolicy.shouldRunAutoSync(true, true, online = false, nowMs = 999_999L, lastSuccessMs = 0L, nextRetryAfterMs = 0L))
        assertFalse(ZenSyncRetryPolicy.shouldRunAutoSync(true, false, online = true, nowMs = 999_999L, lastSuccessMs = 0L, nextRetryAfterMs = 0L))
        assertFalse(ZenSyncRetryPolicy.shouldRunAutoSync(true, true, online = true, nowMs = 10_000L, lastSuccessMs = 0L, nextRetryAfterMs = 0L))
        assertFalse(ZenSyncRetryPolicy.shouldRunAutoSync(true, true, online = true, nowMs = 200_000L, lastSuccessMs = 0L, nextRetryAfterMs = 250_000L))
        assertTrue(ZenSyncRetryPolicy.shouldRunAutoSync(true, true, online = true, nowMs = 300_000L, lastSuccessMs = 0L, nextRetryAfterMs = 250_000L))
    }

    @Test
    fun errorMessagesNeverLeakUrlsTokensOrRawServerBodies() {
        val secret = "https://secret.example/path?token=supersecret123"
        val authErr = ZenSyncErrors.messageFor(SyncError.Auth("server body $secret", sessionInvalid = false))
        assertFalse(authErr.contains("secret"))
        val netErr = ZenSyncErrors.messageFor(SyncError.Network("HTTP 500 $secret"))
        assertFalse(netErr.contains("secret"))
        assertTrue(ZenSyncErrors.isTransient(IOException("offline")))
        assertFalse(ZenSyncErrors.isTransient(SyncError.Network("insecure sync endpoint")))
    }
}
