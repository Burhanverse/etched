// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Characterization tests locking existing download store, download settings,
 * and TabManager download/long-press forwarding before migrating off Android DownloadManager.
 */
class DownloadCharacterizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class MemoryPrefs : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") ((data[key] as? Set<String>)?.toMutableSet() ?: defValues)
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val updates = LinkedHashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) updates[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) updates[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) updates[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) updates[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) updates[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) updates[key] = value }
            override fun remove(key: String?) = apply { if (key != null) updates[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                for ((k, v) in updates) if (v == null) data.remove(k) else data[k] = v
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    private class StubSession(override val tabId: String) : EngineTabSession {
        var closed = false
        override fun load(url: String, allowDataUri: Boolean) {}
        override fun restoreState(serializedState: String) {}
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {}
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {return true
        }
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() { closed = true }
    }

    private class StubEngine : BrowserEngine {
        override var isStarted = true
        val listeners = mutableMapOf<String, EngineSessionListener>()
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
            override fun setPermission(origin: String, type: com.etched.browser.engineapi.SitePermissionType, allowed: Boolean) {}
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
        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession {
            listeners[tabId] = listener
            return StubSession(tabId)
        }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }

    @Test
    fun downloadStoreRoundTripCapsAtHundredAndHandlesCorruptJson() {
        val dir = tempFolder.newFolder("dl-store")
        val store = DownloadStore(dir)
        assertTrue(store.readDownloads().isEmpty())

        val records = (1..120).map { i ->
            DownloadRecord(
                id = "id-$i",
                fileName = "file-$i.bin",
                url = "https://example.org/file-$i.bin",
                bytesTotal = i * 1024L,
                completed = i % 2 == 0,
            )
        }
        store.writeDownloads(records)
        val loaded = store.readDownloads()
        assertEquals(100, loaded.size)
        assertEquals("id-21", loaded.first().id)
        assertEquals("id-120", loaded.last().id)

        File(dir, "downloads.json").writeText("{not-json", Charsets.UTF_8)
        assertTrue(store.readDownloads().isEmpty())
    }

    @Test
    fun browserSettingsStorePersistsExistingDownloadSettings() {
        val prefs = MemoryPrefs()
        val store1 = BrowserSettingsStore(prefs)
        assertEquals("Downloads", store1.state.value.downloadLocation)
        assertFalse(store1.state.value.downloadAskEachTime)

        store1.update { it.copy(downloadLocation = "Downloads/Etched", downloadAskEachTime = true) }

        val store2 = BrowserSettingsStore(prefs)
        assertEquals("Downloads/Etched", store2.state.value.downloadLocation)
        assertTrue(store2.state.value.downloadAskEachTime)
    }

    @Test
    fun tabManagerForwardsDownloadRequestAndRespectsPrivateTabIsolation() {
        val dir = tempFolder.newFolder("tabs-dl")
        val prefs = MemoryPrefs()
        val settings = BrowserSettingsStore(prefs)
        val engine = StubEngine()
        val receivedDownloads = mutableListOf<Triple<String, String, Long>>()
        val tabManager = TabManager(
            engine = engine,
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = settings,
            onDownload = { url, name, bytes -> receivedDownloads += Triple(url, name, bytes) },
        )

        val normalId = tabManager.openNewTab("https://example.org", isPrivate = false)
        val privateId = tabManager.openNewTab("https://private.example.org", isPrivate = true)

        tabManager.onDownloadRequested("https://example.org/archive.zip", "archive.zip", 4096L)
        assertEquals(listOf(Triple("https://example.org/archive.zip", "archive.zip", 4096L)), receivedDownloads)

        // Private tabs must never serialize session state to disk.
        engine.listeners[privateId]?.onSessionStateSerialized(privateId, "{\"secret\":true}")
        assertFalse(File(dir, "$privateId.state").exists())
        assertTrue(tabManager.tabs.value.any { it.id == normalId })
    }
}
