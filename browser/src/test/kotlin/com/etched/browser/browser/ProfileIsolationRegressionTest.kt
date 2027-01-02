// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.browser.sync.BackupClosedTabEntry
import com.etched.browser.browser.sync.BackupTabEntry
import com.etched.browser.browser.sync.SyncOpenTab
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
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ProfileIsolationRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSession(
        override val tabId: String,
        override val contextId: String? = null,
    ) : EngineTabSession {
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

    private fun memoryPrefs(initialActiveProfileId: String = DEFAULT_PROFILE_ID): SharedPreferences {
        val backing = HashMap<String, Any?>().apply {
            put("active_profile_id", initialActiveProfileId)
        }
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

    private fun newManager(
        dir: File = tempFolder.newFolder(),
        initialActiveProfileId: String = DEFAULT_PROFILE_ID,
    ): TabManager {
        val settings = BrowserSettingsStore(memoryPrefs(initialActiveProfileId))
        return TabManager(
            engine = FakeEngine(),
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = settings,
        )
    }

    @Test
    fun restoreTabsLazilyScopesDeduplicationToTargetProfile() {
        val mgr = newManager()
        mgr.activeProfileId = "work"
        mgr.openNewTab("https://shared.example", isPrivate = false)

        // Default profile does NOT have https://shared.example yet, so restoring into Default must add it.
        val added = mgr.restoreTabsLazily(
            listOf(SyncOpenTab(url = "https://shared.example", title = "Shared", lastActiveMs = 100L)),
            DEFAULT_PROFILE_ID,
        )
        assertEquals(1, added)
        assertEquals(1, mgr.tabs.value.count { it.profileId == DEFAULT_PROFILE_ID && it.url == "https://shared.example" })
    }

    @Test
    fun restoreFullTabsSnapshotAndClosedSnapshotNeverMergeUnknownProfileIntoDefault() {
        val mgr = newManager()
        val restoredOpen = mgr.restoreFullTabsSnapshot(
            tabsToRestore = listOf(
                BackupTabEntry(
                    url = "https://unknown-profile.example",
                    title = "Unknown",
                    profileId = "unknown_p",
                    order = 0,
                    isActive = true,
                ),
            ),
            knownProfileIds = setOf(DEFAULT_PROFILE_ID),
            restoredActiveProfileId = DEFAULT_PROFILE_ID,
            replaceMode = false,
        )
        assertEquals(0, restoredOpen)
        assertTrue(mgr.tabs.value.none { it.url == "https://unknown-profile.example" })

        val restoredClosed = mgr.restoreClosedTabsSnapshot(
            items = listOf(
                BackupClosedTabEntry(
                    id = "c-unk",
                    url = "https://closed-unknown.example",
                    title = "Closed Unknown",
                    profileId = "unknown_p",
                    closedAtMs = 10L,
                ),
            ),
            knownProfileIds = setOf(DEFAULT_PROFILE_ID),
            replaceMode = false,
        )
        assertEquals(0, restoredClosed)
        assertTrue(mgr.closedTabs.value.none { it.record.url == "https://closed-unknown.example" })
    }

    @Test
    fun tabStoreSkipsExplicitBlankOrNullProfileIdInsteadOfDefaultingToDefault() {
        val dir = tempFolder.newFolder("blank-profile")
        File(dir, "tabs.json").writeText(
            """{"selectedId":"t1","tabs":[{"id":"t1","url":"https://blank-prof.example","title":"B","lastActive":1,"profileId":""},{"id":"t2","url":"https://null-prof.example","title":"N","lastActive":2,"profileId":null}]}""",
            Charsets.UTF_8,
        )
        File(dir, "closed.json").writeText(
            """[{"id":"c1","url":"https://closed-blank.example","title":"CB","lastActive":1,"closedAt":2,"profileId":""}]""",
            Charsets.UTF_8,
        )
        File(dir, "archive.json").writeText(
            """[{"id":"a1","url":"https://arch-blank.example","title":"AB","archivedAt":2,"profileId":""}]""",
            Charsets.UTF_8,
        )
        val snap = TabStore(dir).readSnapshot()
        assertEquals(0, snap.tabs.size)
        assertEquals(0, snap.closed.size)
        assertEquals(0, snap.archived.size)
    }

    @Test
    fun tabManagerInitializesActiveProfileFromSettingsAndBlocksCrossProfileSelectTab() {
        val mgr = newManager(initialActiveProfileId = "work")
        assertEquals("work", mgr.activeProfileId)

        val workTab = mgr.openNewTab("https://work.example", isPrivate = false)
        mgr.activeProfileId = DEFAULT_PROFILE_ID
        val defaultTab = mgr.openNewTab("https://default.example", isPrivate = false)

        // While Default is active, selectTab(workTab) must be rejected.
        mgr.selectTab(workTab)
        assertEquals(defaultTab, mgr.selectedTabId.value)
        assertNotEquals(workTab, mgr.selectedTabId.value)
    }

    @Test
    fun extensionNewTabSessionUsesSessionContextProfileRatherThanActiveProfile() {
        val mgr = newManager()
        mgr.activeProfileId = DEFAULT_PROFILE_ID
        val extSession = FakeSession("ext-work-1", contextId = "work")
        // Verify when active profile is default, an extension tab created in "work" context
        // must belong to "work", not DEFAULT_PROFILE_ID.
        val latch = CountDownLatch(1)
        mgr.onExtensionNewTabSession(
            url = "https://ext.example",
            isPrivate = false,
            active = true,
            pinned = false,
            session = extSession,
        )
        latch.await(100, TimeUnit.MILLISECONDS)
        val rec = mgr.tabs.value.firstOrNull { it.id == "ext-work-1" }
        assertTrue("Expected extension tab to be recorded", rec != null)
        assertEquals("work", rec!!.profileId)
        assertNotEquals("ext-work-1", mgr.selectedTabId.value)
    }

    @Test
    fun openDirectUrlReuseBlankCurrentNeverCrossesProfiles() {
        val mgr = newManager(initialActiveProfileId = DEFAULT_PROFILE_ID)
        val defaultBlank = mgr.openNewTab("about:blank", isPrivate = false, profileId = DEFAULT_PROFILE_ID)
        val workId = mgr.openDirectUrl(
            url = "https://work.example",
            isPrivate = false,
            reuseBlankCurrent = true,
            profileId = "work",
        )
        assertNotEquals(defaultBlank, workId)
        assertEquals("work", mgr.tabs.value.first { it.id == workId }.profileId)
        assertEquals(DEFAULT_PROFILE_ID, mgr.tabs.value.first { it.id == defaultBlank }.profileId)
    }

    @Test
    fun backNavigationTargetTabNeverCrossesProfilesOrPrivateMode() {
        val d1 = TabRecord("d1", "https://d1.example", "D1", 10L, isPrivate = false, profileId = DEFAULT_PROFILE_ID)
        val w1 = TabRecord("w1", "https://w1.example", "W1", 100L, isPrivate = false, profileId = "work")
        val p1 = TabRecord("p1", "https://p1.example", "P1", 200L, isPrivate = true, profileId = DEFAULT_PROFILE_ID)

        val tabs = listOf(d1, w1, p1)
        assertEquals(
            null,
            ProfileTabRules.backNavigationTargetTab(tabs, "d1", DEFAULT_PROFILE_ID, isPrivate = false),
        )
        assertEquals(
            null,
            ProfileTabRules.backNavigationTargetTab(tabs, "p1", DEFAULT_PROFILE_ID, isPrivate = true),
        )
        val d2 = TabRecord("d2", "https://d2.example", "D2", 50L, isPrivate = false, profileId = DEFAULT_PROFILE_ID)
        assertEquals(
            "d2",
            ProfileTabRules.backNavigationTargetTab(tabs + d2, "d1", DEFAULT_PROFILE_ID, isPrivate = false)?.id,
        )
    }

    @Test
    fun loadInitialSnapshotAsyncSelectsOnlyActiveProfileTab() {
        val dir = tempFolder.newFolder("cold-start-profile")
        val store = TabStore(dir)
        store.writeTabs(
            listOf(
                TabRecord("d1", "https://default.example", "Default", 1000L, profileId = DEFAULT_PROFILE_ID),
                TabRecord("w1", "https://work.example", "Work", 500L, profileId = "work"),
            ),
            selectedTabId = "d1",
        )
        val mgr = newManager(dir = dir, initialActiveProfileId = "work")
        val latch = CountDownLatch(1)
        var selectedOnReady: TabRecord? = null
        mgr.loadInitialSnapshotAsync { rec ->
            selectedOnReady = rec
            latch.countDown()
        }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        assertEquals("w1", selectedOnReady?.id)
        assertEquals("work", selectedOnReady?.profileId)
    }

    @Test
    fun loadInitialSnapshotAsyncCreatesBlankTabWhenActiveProfileHasZeroTabs() {
        val dir = tempFolder.newFolder("cold-start-empty-profile")
        val store = TabStore(dir)
        store.writeTabs(
            listOf(
                TabRecord("d1", "https://default.example", "Default", 1000L, profileId = DEFAULT_PROFILE_ID),
            ),
            selectedTabId = "d1",
        )
        val mgr = newManager(dir = dir, initialActiveProfileId = "work")
        val latch = CountDownLatch(1)
        var selectedOnReady: TabRecord? = null
        mgr.loadInitialSnapshotAsync { rec ->
            selectedOnReady = rec
            latch.countDown()
        }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        assertEquals("work", selectedOnReady?.profileId)
        assertNotEquals("d1", selectedOnReady?.id)
    }

    @Test
    fun faviconStoreIsolatesAndClearsSecondaryProfile() {
        val dir = tempFolder.newFolder("favicons-iso")
        var fetchCalls = 0
        val store = FaviconStore(
            cacheDir = dir,
            canFetch = { true },
            fetcher = { _, _, _ ->
                fetchCalls++
                null
            },
            ioExecutor = java.util.concurrent.Executor { it.run() },
        )
        store.get("https://work-only.example", isPrivate = false, profileId = "work")
        assertEquals(1, fetchCalls)
        assertEquals(FaviconLoadState.None, store.cachedOnly("https://work-only.example", isPrivate = false, profileId = "work"))
        // Negative cache for "work" must not block Default from fetching the same origin.
        store.get("https://work-only.example", isPrivate = false, profileId = DEFAULT_PROFILE_ID)
        assertEquals(2, fetchCalls)
        assertEquals(FaviconLoadState.None, store.cachedOnly("https://work-only.example", isPrivate = false, profileId = DEFAULT_PROFILE_ID))

        val workSubdirsBefore = dir.walkTopDown().count { it.isDirectory && it.name.startsWith("p_") }
        assertEquals(1, workSubdirsBefore)

        store.clearProfile("work")
        val workSubdirsAfter = dir.walkTopDown().count { it.isDirectory && it.name.startsWith("p_") }
        assertEquals(0, workSubdirsAfter)
        // Default's .neg file in root favicon dir must remain intact.
        assertTrue(dir.walkTopDown().count { it.isFile && it.name.endsWith(".neg") } >= 1)
    }

    @Test
    fun downloadRowMapperPersistsAndRestoresProfileId() {
        val item = com.etched.browser.engineapi.DownloadItem(
            id = "dl-1",
            url = "https://work.example/file.pdf",
            filename = "file.pdf",
            profileId = "work",
        )
        val row = com.etched.browser.browser.download.DownloadRowMapper.toRow(item)
        assertEquals("work", row["profile_id"])
        val decoded = com.etched.browser.browser.download.DownloadRowMapper.fromRow(row)
        assertEquals("work", decoded.profileId)

        val legacyDecoded = com.etched.browser.browser.download.DownloadRowMapper.fromRow(
            row.toMutableMap().apply { remove("profile_id") },
        )
        assertEquals(DEFAULT_PROFILE_ID, legacyDecoded.profileId)
    }
}
