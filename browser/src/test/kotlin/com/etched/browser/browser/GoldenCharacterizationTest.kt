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
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GoldenCharacterizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSession(
        override val tabId: String,
        private val listener: EngineSessionListener,
    ) : EngineTabSession {
        val loadedUrls = mutableListOf<String>()
        var closed = false
        var isSessionActive = false

        override fun load(url: String, allowDataUri: Boolean) {
            loadedUrls.add(url)
            listener.onStateChanged(tabId) { it.copy(url = url, isLoading = false, progress = 100) }
        }
        override fun restoreState(serializedState: String) {}
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) { this.isSessionActive = active }
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {return true
        }
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() { closed = true }
    }

    private class FakeEngine : BrowserEngine {
        override var isStarted: Boolean = true
        var attachedSession: EngineTabSession? = null
        val sessions = mutableMapOf<String, FakeSession>()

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

        override fun start(onReady: () -> Unit) {
            isStarted = true
            onReady()
        }

        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession {
            return FakeSession(tabId, listener).also { sessions[tabId] = it }
        }

        override fun attachSession(session: EngineTabSession?) {
            attachedSession = session
        }

        override fun detachSession(): EngineTabSession? {
            val prev = attachedSession
            attachedSession = null
            return prev
        }

        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }

    private fun newInMemoryPrefs(): SharedPreferences {
        val map = LinkedHashMap<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = HashMap(map)
            override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
            @Suppress("UNCHECKED_CAST")
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
                (map[key] as? Set<String>)?.toMutableSet() ?: defValues
            override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = map.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                private var cleared = false
                override fun putString(k: String?, v: String?) = apply { if (k != null) pending[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) pending[k] = v?.toSet() }
                override fun putInt(k: String?, v: Int) = apply { if (k != null) pending[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) pending[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) pending[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) pending[k] = v }
                override fun remove(k: String?) = apply { if (k != null) pending[k] = null }
                override fun clear() = apply { cleared = true }
                override fun commit(): Boolean { apply(); return true }
                override fun apply() {
                    if (cleared) map.clear()
                    pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                }
            }
            override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        }
    }

    @Test
    fun tabOpenNavigatePinTier1UndoAndTier2ReopenBehavior() {
        val engine = FakeEngine()
        val settingsStore = BrowserSettingsStore(newInMemoryPrefs())
        val manager = TabManager(
            engine = engine,
            store = TabStore(tempFolder.newFolder("tabs")),
            thumbnails = ThumbnailStore(tempFolder.newFolder("thumbs")),
            settings = settingsStore,
        )

        val firstId = manager.openNewTab("https://example.org", isPrivate = false)
        val secondId = manager.openNewTab("https://mozilla.org", isPrivate = false)
        assertEquals(2, manager.tabs.value.size)
        assertEquals(secondId, manager.selectedTabId.value)

        manager.navigateCurrent("https://developer.mozilla.org")
        assertEquals("https://developer.mozilla.org", manager.currentState()?.url)

        manager.togglePinTab(firstId)
        assertTrue(manager.tabs.value.first().pinned)
        assertEquals(firstId, manager.tabs.value.first().id)

        // Tier 1 close + Undo
        manager.closeTab(secondId)
        assertEquals(1, manager.tabs.value.size)
        assertEquals(secondId, manager.undoBannerTab.value?.id)
        manager.undoLastClose()
        assertEquals(2, manager.tabs.value.size)
        assertNull(manager.undoBannerTab.value)
        assertEquals(secondId, manager.selectedTabId.value)

        // Tier 2 finalize + Reopen
        manager.closeTab(secondId)
        manager.finalizeAllPendingCloses()
        assertEquals(1, manager.tabs.value.size)
        assertEquals(1, manager.closedTabs.value.size)
        assertEquals(secondId, manager.closedTabs.value.first().record.id)

        manager.reopenClosedTab(secondId)
        assertEquals(2, manager.tabs.value.size)
        assertEquals(0, manager.closedTabs.value.size)
        assertEquals(secondId, manager.selectedTabId.value)

        // Private tab never enters Undo or Closed ring buffer
        val privId = manager.openNewTab("https://private.test", isPrivate = true)
        manager.closeTab(privId)
        assertNull(manager.undoBannerTab.value)
        assertTrue(manager.closedTabs.value.none { it.record.id == privId })
    }

    @Test
    fun searchAndUrlHandlingCharacterization() {
        val ddg = SearchEngine.resolve("ddg", "", "")
        assertEquals("https://example.com", UrlParser.parseOrSearch("example.com", ddg))
        assertEquals("https://mozilla.org/en-US", UrlParser.parseOrSearch("https://mozilla.org/en-US", ddg))
        assertEquals("https://duckduckgo.com/?q=etched+browser", UrlParser.parseOrSearch("etched browser", ddg))

        val custom = SearchEngine.resolve("custom", "Kagi Custom", "https://kagi.com/search?q={q}")
        assertEquals("https://kagi.com/search?q=kotlin", UrlParser.parseOrSearch("kotlin", custom))

        assertTrue(UrlParser.isSafeNavigationUrl("https://example.org"))
        assertFalse(UrlParser.isSafeNavigationUrl("javascript:alert(1)"))
        assertFalse(UrlParser.isSafeNavigationUrl("intent://foo", fromUserGesture = false))
    }

    @Test
    fun settingsApplyLiveCharacterization() {
        val store = BrowserSettingsStore(newInMemoryPrefs())
        assertTrue(store.state.value.pullToRefreshEnabled)
        store.update { it.copy(pullToRefreshEnabled = false, textZoomPercent = 125) }
        assertFalse(store.state.value.pullToRefreshEnabled)
        assertEquals(125, store.state.value.textZoomPercent)
        assertNotNull(store.state.value)
    }
}
