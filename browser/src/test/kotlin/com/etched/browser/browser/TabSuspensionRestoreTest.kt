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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TabSuspensionRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSession(
        override val tabId: String,
    ) : EngineTabSession {
        var closed = false
        var flushed = 0
        var loadingNow = false
        var hasFormData = false
        var lastPriorityHigh: Boolean? = null
        var pendingFormCallback: ((Boolean) -> Unit)? = null
        val restoredStates = mutableListOf<String>()
        val loadedUrls = mutableListOf<String>()

        override fun load(url: String, allowDataUri: Boolean) { loadedUrls += url }
        override fun restoreState(serializedState: String) { restoredStates += serializedState }
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {}
        override fun setPriorityHigh(high: Boolean) { lastPriorityHigh = high }
        override fun flushSessionState() { flushed++ }
        override fun isLoadingNow(): Boolean = loadingNow
        override fun checkContainsFormData(onResult: (Boolean) -> Unit) {
            pendingFormCallback = onResult
        }
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean = true
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() { closed = true }
    }

    private class FakeEngine : BrowserEngine {
        override var isStarted: Boolean = true
        override val isMainViewReady: Boolean = true
        val sessionsByTab = LinkedHashMap<String, MutableList<FakeSession>>()
        var protectedIds: Set<String> = emptySet()
        var inlineDrains: Set<String> = emptySet()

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
            FakeSession(tabId).also { sessionsByTab.getOrPut(tabId) { mutableListOf() }.add(it) }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
        override fun hasActiveInlineDrain(tabId: String): Boolean = tabId in inlineDrains
        override fun protectedSessionTabIds(): Set<String> = protectedIds
    }

    private fun memoryPrefs(): SharedPreferences {
        val backing = HashMap<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = backing.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = backing[key] as? String ?: defValue
            @Suppress("UNCHECKED_CAST")
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
                backing[key] as? MutableSet<String> ?: defValues
            override fun getInt(key: String?, defValue: Int): Int = backing[key] as? Int ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = backing[key] as? Long ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = backing[key] as? Float ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = backing[key] as? Boolean ?: defValue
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

    private fun newManager(engine: FakeEngine): TabManager {
        val dir = tempFolder.newFolder()
        val tabStore = TabStore(dir)
        val settingsStore = BrowserSettingsStore(memoryPrefs())
        val thumbStore = ThumbnailStore(dir)
        return TabManager(
            engine = engine,
            store = tabStore,
            thumbnails = thumbStore,
            settings = settingsStore,
            onVisitRecorded = { _, _, _ -> },
            onFirstContentPaint = {},
        )
    }

    @Test
    fun `protects form data, engine-protected, popup pair, and active loads`() {
        val engine = FakeEngine()
        val tm = newManager(engine)
        val tForm = tm.openNewTab("https://form.example", isPrivate = false)
        val tPrompt = tm.openNewTab("https://prompt.example", isPrivate = false)
        engine.protectedIds = setOf(tPrompt)
        val tLoading = tm.openNewTab("https://upload.example", isPrivate = false)
        engine.sessionsByTab[tLoading]!!.first().loadingNow = true
        val tOpener = tm.openNewTab("https://opener.example", isPrivate = false)
        val tChild = FakeSession("child_oauth")
        tm.onNewTabSession("https://oauth.example", isPrivate = false, parentTabId = tOpener, session = tChild)
        val tIdle = tm.openNewTab("https://idle.example", isPrivate = false)
        val tCurrent = tm.openNewTab("https://current.example", isPrivate = false)
        tm.selectTab(tCurrent)

        tm.suspendIdleBackgroundTabs(maxLiveOverride = 1)

        // Prompt, loading, opener, child, current must not even start form-data checks.
        assertEquals(null, engine.sessionsByTab[tPrompt]!!.first().pendingFormCallback)
        assertEquals(null, engine.sessionsByTab[tLoading]!!.first().pendingFormCallback)
        assertEquals(null, engine.sessionsByTab[tOpener]!!.first().pendingFormCallback)
        assertEquals(null, tChild.pendingFormCallback)
        assertEquals(null, engine.sessionsByTab[tCurrent]!!.first().pendingFormCallback)

        // Form tab reports hasFormData = true -> protected and elevated to HIGH priority.
        val formSession = engine.sessionsByTab[tForm]!!.first()
        formSession.pendingFormCallback!!.invoke(true)
        assertFalse(formSession.closed)
        assertEquals(true, formSession.lastPriorityHigh)

        // Idle tab reports hasFormData = false -> flushes state first, stays open until serialized!
        val idleSession = engine.sessionsByTab[tIdle]!!.first()
        idleSession.pendingFormCallback!!.invoke(false)
        assertEquals(1, idleSession.flushed)
        assertFalse("Idle tab must stay open until onSessionStateSerialized completes", idleSession.closed)

        val flushedPayload = """{"url":"https://idle.example","history":["https://a.example","https://idle.example"],"scrollY":640}"""
        tm.onSessionStateSerialized(tIdle, flushedPayload)
        assertTrue("Idle tab must close after flushed state arrives", idleSession.closed)

        // Re-selecting the suspended tab restores the exact flushed state on a new session.
        tm.selectTab(tIdle)
        val restoredSession = engine.sessionsByTab[tIdle]!!.last()
        assertTrue(restoredSession !== idleSession)
        assertEquals(listOf(flushedPayload), restoredSession.restoredStates)
    }

    @Test
    fun `selecting tab mid-flush cancels pending suspension`() {
        val engine = FakeEngine()
        val tm = newManager(engine)
        val tIdle = tm.openNewTab("https://idle.example", isPrivate = false)
        val tCurrent = tm.openNewTab("https://current.example", isPrivate = false)
        tm.selectTab(tCurrent)

        tm.suspendIdleBackgroundTabs(maxLiveOverride = 1)
        val idleSession = engine.sessionsByTab[tIdle]!!.first()
        idleSession.pendingFormCallback!!.invoke(false)
        assertEquals(1, idleSession.flushed)
        assertFalse(idleSession.closed)

        tm.selectTab(tIdle)
        tm.onSessionStateSerialized(tIdle, """{"state":"late"}""")
        assertFalse("Selecting mid-flush must cancel suspension", idleSession.closed)
    }
}
