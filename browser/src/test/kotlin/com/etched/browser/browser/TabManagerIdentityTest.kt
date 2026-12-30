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
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TabManagerIdentityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingSession(
        override val tabId: String,
    ) : EngineTabSession {
        val loadedUrls = mutableListOf<String>()
        val restoredStates = mutableListOf<String>()
        override fun load(url: String, allowDataUri: Boolean) { loadedUrls += url }
        override fun restoreState(serializedState: String) { restoredStates += serializedState }
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {}
        val desktopCalls = mutableListOf<Pair<Boolean, Boolean>>()
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {
            desktopCalls += enabled to reloadPage
            return true
        }
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() {}
    }

    private class RecordingEngine : BrowserEngine {
        override var isStarted: Boolean = true
        val createdSessions = LinkedHashMap<String, RecordingSession>()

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
        override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = MutableStateFlow(emptyMap<String, Int>().let { emptyList() })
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
            RecordingSession(tabId).also { createdSessions[tabId] = it }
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

    @Test
    fun openNewTabAndNavigateCurrentLoadUrlOnceWithoutBackgroundTabStorms() {
        val dir = tempFolder.newFolder("tabs")
        val store = TabStore(dir)
        // Seed 3 restored tabs on disk before constructing TabManager
        val t1 = TabRecord("t1", "https://github.com/torvalds/linux", "Linux", 100L, false, false)
        val t2 = TabRecord("t2", "https://github.com/mozilla-mobile", "Mozilla", 90L, false, false)
        val t3 = TabRecord("t3", "https://example.org", "Example", 80L, false, false)
        store.writeTabs(listOf(t1, t2, t3), selectedTabId = "t1")

        val engine = RecordingEngine()
        val settings = BrowserSettingsStore(memoryPrefs())
        val mgr = TabManager(engine, store, ThumbnailStore(dir), settings)

        val tabId = mgr.openNewTab("https://github.com/trending")
        val session = engine.createdSessions[tabId]!!
        assertEquals(listOf("https://github.com/trending"), session.loadedUrls)
        assertTrue(session.restoredStates.isEmpty())
        assertEquals(1, engine.createdSessions.size)

        mgr.navigateCurrent("https://github.com/search?q=kotlin")
        assertEquals(
            listOf("https://github.com/trending", "https://github.com/search?q=kotlin"),
            session.loadedUrls,
        )
    }

    @Test
    fun desktopToggleDrivesSessionAndPersistsTabFlag() {
        val dir = tempFolder.newFolder("tabs-desktop")
        val store = TabStore(dir)
        val engine = RecordingEngine()
        val settings = BrowserSettingsStore(memoryPrefs())
        val mgr = TabManager(engine, store, ThumbnailStore(dir), settings)

        val tabId = mgr.openNewTab("https://example.org/")
        val session = engine.createdSessions[tabId]!!
        assertTrue(session.desktopCalls.isEmpty())

        assertTrue(mgr.setTabDesktopMode(tabId, true))
        assertEquals(listOf(true to true), session.desktopCalls)
        assertTrue(mgr.tabs.value.first { it.id == tabId }.desktopMode)

        assertTrue(mgr.setTabDesktopMode(tabId, false))
        assertEquals(listOf(true to true, false to true), session.desktopCalls)
        assertEquals(false, mgr.tabs.value.first { it.id == tabId }.desktopMode)
    }

    @Test
    fun archiveIdleTabsNowSkipsKeepOpenTabs() {
        val dir = tempFolder.newFolder("tabs-archive-keep")
        val store = TabStore(dir)
        val engine = RecordingEngine()
        val settings = BrowserSettingsStore(memoryPrefs())
        settings.update { it.copy(archiveAfterHours = 720) }
        val mgr = TabManager(engine, store, ThumbnailStore(dir), settings)

        val staleId = mgr.openNewTab("https://stale.example")
        val keepId = mgr.openNewTab("https://keep.example")
        val selectedId = mgr.openNewTab("https://selected.example")
        mgr.toggleKeepTabOpen(keepId)
        assertEquals(true, mgr.tabs.value.first { it.id == keepId }.keepOpenFromArchive)

        // Backdate all tabs past the 30-day (720h) threshold.
        val staleTs = System.currentTimeMillis() - 721L * 3_600_000L
        mgr.tabs.value.forEach { it.lastActiveEpochMs = staleTs }

        mgr.archiveIdleTabsNow()

        assertEquals(setOf(selectedId, keepId), mgr.tabs.value.map { it.id }.toSet())
        assertEquals(listOf(staleId), mgr.archivedTabs.value.map { it.id })

        mgr.toggleKeepTabOpen(keepId)
        assertEquals(false, mgr.tabs.value.first { it.id == keepId }.keepOpenFromArchive)
    }

    @Test
    fun importLazyTabsPreservesSpaceFolderAndPinnedMetadata() {
        val dir = tempFolder.newFolder("tabs-import-lazy")
        val store = TabStore(dir)
        val engine = RecordingEngine()
        val settings = BrowserSettingsStore(memoryPrefs())
        val mgr = TabManager(engine, store, ThumbnailStore(dir), settings)

        val incoming = listOf(
            TabRecord(
                id = "zen_1",
                url = "https://pinned.example",
                title = "Pinned",
                lastActiveEpochMs = 100L,
                pinned = true,
                isPrivate = false,
                profileId = "default",
                spaceId = "sp_work",
                folderId = "fld_docs",
            ),
            TabRecord(
                id = "zen_priv",
                url = "https://secret.example",
                title = "Secret",
                lastActiveEpochMs = 101L,
                pinned = false,
                isPrivate = true,
                profileId = "default",
                spaceId = "sp_work",
            ),
        )
        val added = mgr.importLazyTabs(incoming)
        assertEquals(1, added)
        val imported = mgr.tabs.value.first { it.url == "https://pinned.example" }
        assertEquals("sp_work", imported.spaceId)
        assertEquals("fld_docs", imported.folderId)
        assertEquals(true, imported.pinned)
        assertTrue(mgr.tabs.value.none { it.url == "https://secret.example" })
    }
}
