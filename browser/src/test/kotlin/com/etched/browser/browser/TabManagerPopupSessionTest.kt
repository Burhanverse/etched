// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TabManagerPopupSessionTest {
    private class FakeSession(override val tabId: String) : EngineTabSession {
        var closed = false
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
        override fun close() { closed = true }
    }

    private class FakeEngine : BrowserEngine {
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
            FakeSession(tabId)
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

    private fun newManager(): TabManager {
        val dir = Files.createTempDirectory("tab-popup-test").toFile()
        val settings = BrowserSettingsStore(memoryPrefs())
        return TabManager(
            engine = FakeEngine(),
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = settings,
        )
    }

    @Test
    fun popupSessionInheritsProfileAndPrivateMode() {
        val mgr = newManager()
        mgr.activeProfileId = "work"
        val parentId = mgr.openNewTab("https://example.com", isPrivate = false)

        val childSession = FakeSession("child-1")
        assertTrue(mgr.onNewTabSession("about:blank", isPrivate = false, parentTabId = parentId, session = childSession))
        val childRec = mgr.tabs.value.first { it.id == "child-1" }
        assertEquals("work", childRec.profileId)
        assertFalse(childRec.isPrivate)
        assertTrue(mgr.isUncommittedPopupTab("child-1"))
        assertEquals(parentId, mgr.popupParentTabId("child-1"))

        val privSession = FakeSession("child-priv")
        assertTrue(mgr.onNewTabSession("about:blank", isPrivate = true, parentTabId = parentId, session = privSession))
        val privRec = mgr.tabs.value.first { it.id == "child-priv" }
        assertEquals(DEFAULT_PROFILE_ID, privRec.profileId)
        assertTrue(privRec.isPrivate)
    }

    @Test
    fun committedPopupIsNotClosedAsTransientAndNewTabIsProtected() {
        val mgr = newManager()
        val parentId = mgr.openNewTab("https://example.com", isPrivate = false)
        val userNewTabId = mgr.openNewTab("about:blank", isPrivate = false)

        val popupSession = FakeSession("popup-1")
        mgr.onNewTabSession("about:blank", isPrivate = false, parentTabId = parentId, session = popupSession)
        assertTrue(mgr.isUncommittedPopupTab("popup-1"))

        // Once committed to a real URL, it must no longer be treated as transient.
        mgr.onPageNavigationCommitted("popup-1", "https://example.com/landing")
        assertFalse(mgr.isUncommittedPopupTab("popup-1"))
        mgr.closeTransientPopupTab("popup-1")
        assertTrue(mgr.tabs.value.any { it.id == "popup-1" })
        assertFalse(popupSession.closed)

        // User-created New Tab must never be closed by closeTransientPopupTab.
        mgr.closeTransientPopupTab(userNewTabId)
        assertTrue(mgr.tabs.value.any { it.id == userNewTabId })
    }

    @Test
    fun closeTransientPopupRestoresParentWithoutUndoOrClosedHistory() {
        val mgr = newManager()
        val parentId = mgr.openNewTab("https://example.com", isPrivate = false)
        val popupSession = FakeSession("popup-transient")
        mgr.onNewTabSession("about:blank", isPrivate = false, parentTabId = parentId, session = popupSession)
        assertEquals("popup-transient", mgr.selectedTabId.value)

        mgr.closeTransientPopupTab("popup-transient")
        assertTrue(popupSession.closed)
        assertFalse(mgr.tabs.value.any { it.id == "popup-transient" })
        assertEquals(parentId, mgr.selectedTabId.value)
        assertNull(mgr.undoBannerTab.value)
        assertTrue(mgr.closedTabs.value.isEmpty())
    }

    @Test
    fun onTabCloseRequestedClosesCommittedOAuthPopupAndRestoresParent() {
        val mgr = newManager()
        val parentId = mgr.openNewTab("https://app.example.com/login", isPrivate = false)
        val popupSession = FakeSession("popup-oauth")
        mgr.onNewTabSession("about:blank", isPrivate = false, parentTabId = parentId, session = popupSession)
        mgr.onPageNavigationCommitted("popup-oauth", "https://accounts.example.com/oauth")
        assertEquals("popup-oauth", mgr.selectedTabId.value)

        // Window.close() on the committed OAuth popup returns to the opener tab.
        mgr.onTabCloseRequested("popup-oauth")
        assertTrue(popupSession.closed)
        assertFalse(mgr.tabs.value.any { it.id == "popup-oauth" })
        assertEquals(parentId, mgr.selectedTabId.value)

        // Normal non-popup tabs must ignore onTabCloseRequested.
        mgr.onTabCloseRequested(parentId)
        assertTrue(mgr.tabs.value.any { it.id == parentId })
    }
}
