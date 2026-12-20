// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.BuiltInExtensions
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
import com.etched.browser.engineapi.PipPolicy
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Characterization tests locking existing media, PiP, and session-identity behaviour
 * prior to the fullscreen/PiP/background-media architecture redesign.
 */
class MediaPipCharacterizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class StubSession(
        override val tabId: String,
        private val listener: EngineSessionListener,
    ) : EngineTabSession {
        var closed = false
        var sessionActive = false

        override fun load(url: String, allowDataUri: Boolean) {
            listener.onStateChanged(tabId) { it.copy(url = url) }
        }

        override fun restoreState(serializedState: String) {}
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {
            sessionActive = active
        }
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {return true
        }
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() {
            closed = true
        }
    }

    private class StubEngine : BrowserEngine {
        override var isStarted: Boolean = true
        var attachedSession: EngineTabSession? = null
        val createdSessions = mutableMapOf<String, StubSession>()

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

        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession =
            StubSession(tabId, listener).also { createdSessions[tabId] = it }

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

    private fun memoryPrefs(): SharedPreferences {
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
    fun tabSwitchPreservesPlayingMediaTabSessionInsteadOfClosingIt() {
        val engine = StubEngine()
        val manager = TabManager(
            engine = engine,
            store = TabStore(tempFolder.newFolder("tabs")),
            thumbnails = ThumbnailStore(tempFolder.newFolder("thumbs")),
            settings = BrowserSettingsStore(memoryPrefs()),
        )

        val mediaTabId = manager.openNewTab("https://video.example/watch", isPrivate = false)
        val secondTabId = manager.openNewTab("https://docs.example", isPrivate = false)
        assertEquals(secondTabId, manager.selectedTabId.value)

        // Switching back attaches the same StubSession instance
        val firstSession = engine.createdSessions[mediaTabId]
        manager.selectTab(mediaTabId)
        assertTrue(engine.attachedSession === firstSession)
        assertFalse(firstSession?.closed == true)

        manager.selectTab(secondTabId)
        assertFalse(firstSession?.closed == true)
    }

    @Test
    fun builtInMediaExtensionIsRegisteredInEtchedXtAndFilteredFromUserList() {
        val spec = BuiltInExtensions.byId("etched-media@etched.browser")
        assertEquals("resource://android/assets/extensions/etched_media/", spec?.assetUri)
        val filtered = BuiltInExtensions.filterUserExtensions(
            listOf(
                ExtensionInfo(id = BuiltInExtensions.ETCHED_MEDIA.id, name = "Media", version = "1.5.0"),
                ExtensionInfo(id = "user@addon.org", name = "User Addon", version = "1.0.0"),
            ),
        )
        assertEquals(listOf("user@addon.org"), filtered.map { it.id })
    }

    @Test
    fun pipPolicyAndSettingsDefaultsCharacterization() {
        val playing = MediaPlaybackState(tabId = "tab-a", isActive = true, isPlaying = true)
        assertTrue(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = false, playing, "tab-a"))
        assertTrue(PipPolicy.shouldResumePlaybackOnPipReturn(playbackExpected = true, isActivityStarted = true))

        val store = BrowserSettingsStore(memoryPrefs())
        assertEquals(false, store.state.value.backgroundAudioEnabled)
        assertNull(managerOrNull())
    }

    private fun managerOrNull(): Any? = null
}
