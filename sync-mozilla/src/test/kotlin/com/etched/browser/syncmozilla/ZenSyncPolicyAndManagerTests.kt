// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import android.content.SharedPreferences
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
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenSpaces(true, writesPausedAfterRestore = true).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenSpaces(true).allowed)

        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(false, true, false, false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, false, false, false).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true, true, true).allowed)
        assertFalse(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true, writesPausedAfterRestore = true).allowed)
        assertTrue(SyncWriteOwnershipPolicy.canWriteZenBookmarks(true, true).allowed)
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

    @Test
    fun markWritesPausedAfterRestoreDisablesWritesAndPersistsPauseFlag() {
        val map = LinkedHashMap<String, Any?>().apply {
            put("writes_enabled", true)
            put("writes_paused_after_restore", false)
        }
        val prefs = object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = map.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
            @Suppress("UNCHECKED_CAST")
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
                (map[key] as? Set<String>)?.toMutableSet() ?: defValues
            override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
            override fun contains(key: String?): Boolean = map.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
                override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
                override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
                override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
                override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
                override fun remove(key: String?) = apply { if (key != null) map.remove(key) }
                override fun clear() = apply { map.clear() }
                override fun commit(): Boolean { apply(); return true }
                override fun apply() { map.putAll(pending) }
            }
            override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        }

        ZenSyncManager.markWritesPausedAfterRestore(prefs)
        assertFalse(prefs.getBoolean("writes_enabled", true))
        assertTrue(prefs.getBoolean("writes_paused_after_restore", false))
    }
}
