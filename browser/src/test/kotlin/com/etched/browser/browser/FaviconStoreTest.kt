// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.FaviconCandidateSelector
import com.etched.browser.engineapi.FaviconFetchResult
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor

class FaviconStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val directExecutor = Executor { it.run() }

    @Test
    fun `cachedOnly never triggers network fetch`() {
        val cacheDir = tempFolder.newFolder("cache-only")
        var fetchCalls = 0
        val store = FaviconStore(
            cacheDir = cacheDir,
            fetcher = { _, _, _ ->
                fetchCalls++
                null
            },
            ioExecutor = directExecutor,
        )
        assertEquals(FaviconLoadState.None, store.cachedOnly("https://example.com/page"))
        assertEquals(0, fetchCalls)
    }

    @Test
    fun `negative cache uses hashed filenames and prevents immediate refetch`() {
        val cacheDir = tempFolder.newFolder("neg-cache")
        var nowMs = 1_000_000L
        var fetchCalls = 0
        val store = FaviconStore(
            cacheDir = cacheDir,
            fetcher = { _, _, _ ->
                fetchCalls++
                null
            },
            clock = { nowMs },
            ioExecutor = directExecutor,
        )

        store.get("https://secret-host.example/page", isPrivate = false)
        assertEquals(1, fetchCalls)

        // Within 24h TTL: no second network request
        store.get("https://secret-host.example/other", isPrivate = false)
        assertEquals(1, fetchCalls)

        // Disk cache files never contain raw hostname
        val v2Dir = File(cacheDir, FaviconStore.CACHE_DIR_NAME)
        val names = v2Dir.list()?.toList().orEmpty()
        assertTrue(names.isNotEmpty())
        assertTrue(names.none { it.contains("secret-host", ignoreCase = true) })

        // After 24h TTL expires: retries
        nowMs += FaviconStore.NEGATIVE_TTL_MS + 10_000L
        store.get("https://secret-host.example/page", isPrivate = false)
        assertEquals(2, fetchCalls)
    }

    @Test
    fun `private mode passes isPrivate flag never writes to disk and clears on clearPrivate`() {
        val cacheDir = tempFolder.newFolder("private-mode")
        val seenPrivateFlags = mutableListOf<Boolean>()
        val store = FaviconStore(
            cacheDir = cacheDir,
            fetcher = { _, _, isPrivate ->
                seenPrivateFlags += isPrivate
                null
            },
            ioExecutor = directExecutor,
        )

        store.get("https://private-only.example/", isPrivate = true)
        assertEquals(listOf(true), seenPrivateFlags)

        // Nothing written to disk for private tabs
        val v2Dir = File(cacheDir, FaviconStore.CACHE_DIR_NAME)
        assertTrue(v2Dir.listFiles().isNullOrEmpty())

        store.clearPrivate()
        assertTrue(store.privateStates.value.isEmpty())

        // After clearPrivate, private negative cache is also cleared
        store.get("https://private-only.example/", isPrivate = true)
        assertEquals(2, seenPrivateFlags.size)
    }

    @Test
    fun `clearAll removes disk cache files including legacy dir`() {
        val cacheDir = tempFolder.newFolder("clear-all")
        val legacy = File(cacheDir, "favicons").apply { mkdirs() }
        File(legacy, "old.png").writeBytes(byteArrayOf(1, 2, 3))
        val v2 = File(cacheDir, FaviconStore.CACHE_DIR_NAME).apply { mkdirs() }
        File(v2, "abc.neg").writeBytes(byteArrayOf())

        val store = FaviconStore(cacheDir = cacheDir, ioExecutor = directExecutor)
        store.clearAll()
        assertFalse(legacy.exists())
        assertTrue(v2.listFiles().isNullOrEmpty())
    }

    @Test
    fun `ico multi-frame extractor selects largest embedded png and rejects oversize payload`() {
        val png16 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4, 5)
        val png48 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 9, 8, 7, 6, 5, 4)
        val headerSize = 6 + 2 * 16
        val off1 = headerSize
        val off2 = headerSize + png16.size
        val ico = ByteArray(headerSize + png16.size + png48.size)
        // ICONDIR: 0,0, 1,0, 2,0
        ico[2] = 1
        ico[4] = 2
        // Entry 0: 16x16
        ico[6] = 16
        ico[7] = 16
        writeLeInt(ico, 6 + 8, png16.size)
        writeLeInt(ico, 6 + 12, off1)
        // Entry 1: 48x48
        ico[22] = 48
        ico[23] = 48
        writeLeInt(ico, 22 + 8, png48.size)
        writeLeInt(ico, 22 + 12, off2)
        png16.copyInto(ico, off1)
        png48.copyInto(ico, off2)

        val picked = FaviconStore.extractBestIcoFrame(ico)
        assertNotNull(picked)
        assertArrayEquals(png48, picked)

        val oversized = ByteArray(FaviconCandidateSelector.MAX_ICON_BYTES + 1)
        assertNull(FaviconStore.decodeFaviconBytes(oversized))
    }

    @Test
    fun `closing last private tab in TabManager wipes private favicon cache`() {
        val dir = tempFolder.newFolder("tab-private-wipe")
        val cacheDir = tempFolder.newFolder("tab-private-cache")
        var fetchCount = 0
        val store = FaviconStore(
            cacheDir = cacheDir,
            fetcher = { _, _, _ ->
                fetchCount++
                null
            },
            ioExecutor = directExecutor,
        )
        val mgr = TabManager(
            engine = MinimalEngine(),
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = BrowserSettingsStore(memoryPrefs()),
            faviconStore = store,
        )
        mgr.openNewTab("https://example.com/", isPrivate = false)
        val privId = mgr.openNewTab("https://private-site.example/", isPrivate = true)
        mgr.onFaviconCandidates(
            tabId = privId,
            pageUrl = "https://private-site.example/",
            isPrivate = true,
            candidates = listOf(FaviconCandidate("https://private-site.example/icon.png")),
        )
        assertTrue(fetchCount > 0)
        assertTrue(File(cacheDir, FaviconStore.CACHE_DIR_NAME).listFiles().isNullOrEmpty())

        mgr.closeTab(privId)
        assertTrue(store.privateStates.value.isEmpty())

        val priv2 = mgr.openNewTab("https://private-two.example/", isPrivate = true)
        mgr.onFaviconCandidates(
            tabId = priv2,
            pageUrl = "https://private-two.example/",
            isPrivate = true,
            candidates = listOf(FaviconCandidate("https://private-two.example/icon.png")),
        )
        mgr.closeAllTabs(isPrivate = true)
        assertTrue(store.privateStates.value.isEmpty())
    }

    private fun writeLeInt(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v ushr 8) and 0xFF).toByte()
        buf[off + 2] = ((v ushr 16) and 0xFF).toByte()
        buf[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private class MinimalEngine : BrowserEngine {
        override val isStarted: Boolean = true
        override val extensions = object : ExtensionsController {
            override val extensions: StateFlow<List<ExtensionInfo>> = MutableStateFlow(emptyList())
            override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = MutableStateFlow(null)
            override val activePopupTitle: StateFlow<String?> = MutableStateFlow(null)
            override fun refresh() {}
            override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {}
            override fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) {}
            override fun setEnabled(id: String, enabled: Boolean) {}
            override fun setAllowedInPrivate(id: String, allowed: Boolean) {}
            override fun setPinned(id: String, pinned: Boolean) {}
            override fun uninstall(id: String) {}
            override fun update(id: String) {}
            override fun openOptions(id: String) {}
            override fun triggerAction(id: String) {}
            override fun dismissPopup() {}
        }
        override val storage = object : StorageClearController {
            override fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit) = onComplete()
        }
        override val settings = object : EngineSettingsController {
            override fun setTrackingProtection(level: TrackingProtectionLevel) {}
            override fun setHttpsOnly(enabled: Boolean) {}
            override fun setGlobalPrivacyControl(enabled: Boolean) {}
            override fun setDarkThemePreference(dark: Boolean?) {}
            override fun setTextZoomPercent(percent: Int) {}
        }
        override val sitePermissions = object : SitePermissionsController {
            override val pendingPrompt: StateFlow<SitePermissionPrompt?> = MutableStateFlow(null)
            override val permissions: StateFlow<List<SitePermissionRecord>> = MutableStateFlow(emptyList())
            override fun refresh() {}
            override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {}
        }
        override val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>> = MutableStateFlow(emptyMap())
        override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = MutableStateFlow(emptyList())
        override val media = object : MediaPlaybackController {
            override val state: StateFlow<MediaPlaybackState?> = MutableStateFlow(null)
            override fun play() {}
            override fun pause() {}
            override fun stop() {}
            override fun nextTrack() {}
            override fun previousTrack() {}
            override fun toggleMute() {}
        }
        override fun start(onReady: () -> Unit) = onReady()
        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession =
            object : EngineTabSession {
                override val tabId: String = tabId
                override fun load(url: String, allowDataUri: Boolean) {}
                override fun restoreState(serializedState: String) {}
                override fun goBack() {}
                override fun goForward() {}
                override fun reload() {}
                override fun stop() {}
                override fun setActive(active: Boolean) {}
                override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean = true
                override fun findInPage(query: String, forward: Boolean) {}
                override fun clearFind() {}
                override fun close() {}
            }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }

    private fun memoryPrefs(): SharedPreferences {
        val backing = HashMap<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = backing.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = (backing[key] as? String) ?: defValue
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String?, defValue: Int): Int = (backing[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (backing[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (backing[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (backing[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = backing.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(k: String?, v: String?) = apply { if (k != null) backing[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) backing[k] = v }
                override fun putInt(k: String?, v: Int) = apply { if (k != null) backing[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) backing[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) backing[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) backing[k] = v }
                override fun remove(k: String?) = apply { backing.remove(k) }
                override fun clear() = apply { backing.clear() }
                override fun commit(): Boolean = true
                override fun apply() {}
            }
            override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        }
    }
}
