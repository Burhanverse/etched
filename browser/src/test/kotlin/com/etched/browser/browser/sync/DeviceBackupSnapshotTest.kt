// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import android.content.SharedPreferences
import com.etched.browser.browser.BottomBarStyle
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.ImmersiveScrollingMode
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThemeMode
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.browser.updater.UpdateChannel
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.ProfileInfo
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeviceBackupSnapshotTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun codecRoundTripsFullSnapshotAndFiltersHostileEntries() {
        val snap = DeviceBackupSnapshot(
            vaultId = "vault-1",
            deviceId = "dev-1",
            backedUpAtMs = 1_700_000_000_000L,
            activeProfileId = "work",
            profiles = listOf(
                ProfileInfo(DEFAULT_PROFILE_ID, "Personal", DEFAULT_PROFILE_ID, 0, "user", "", true, 100L),
                ProfileInfo("work", "Work", "work", 3, "briefcase", "💼", false, 200L),
            ),
            openTabs = listOf(
                BackupTabEntry("https://one.example/", "One", DEFAULT_PROFILE_ID, 0, pinned = true, desktopMode = true, isActive = false, lastActiveMs = 10L),
                BackupTabEntry("https://two.example/", "Two", "work", 1, pinned = false, desktopMode = false, isActive = true, lastActiveMs = 20L),
                BackupTabEntry("javascript:alert(1)", "Bad", "work", 2),
                BackupTabEntry("file:///etc/passwd", "Bad2", "work", 3),
            ),
            closedTabs = listOf(
                BackupClosedTabEntry("c1", "https://closed.example/", "Closed", "work", 500L),
                BackupClosedTabEntry("c2", "javascript:x()", "BadClosed", "work", 501L),
            ),
            settings = mapOf("themeMode" to "DARK", "textZoomPercent" to "115"),
            sitePermissions = listOf(
                BackupSitePermission("work", "https://cam.example", SitePermissionType.CAMERA.name, true),
                BackupSitePermission("work", "https://bad.example", "NOT_A_PERMISSION", true),
            ),
            translationLanguageSettings = mapOf("fr" to "NEVER", "de" to "BOGUS"),
            translationNeverSites = listOf("example.org", "bad/path host"),
            webApps = listOf(
                BackupWebAppEntry(
                    id = "wa1",
                    profileId = "work",
                    name = "Mail",
                    shortName = "Mail",
                    startUrl = "https://mail.example/",
                    scope = "https://mail.example/",
                    origin = "https://mail.example",
                    display = "standalone",
                    orientation = "portrait",
                    themeColor = -16777216,
                    backgroundColor = -1,
                    createdAtMs = 300L,
                    lastLaunchedAtMs = 400L,
                ),
            ),
            extensions = listOf(
                SyncExtensionEntry("ublock@raymondhill.net", "uBlock Origin", "https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"),
                SyncExtensionEntry("evil@example", "Evil", "https://evil.example/addon/x/"),
            ),
            syncToggles = SyncToggles(bookmarks = true, shortcuts = true, settings = true, history = true, openTabs = false, autoSync = true),
        )

        val encoded = DeviceBackupCodec.encode(snap)
        val decoded = DeviceBackupCodec.decode(encoded)
        assertNotNull(decoded)
        decoded!!

        assertEquals("vault-1", decoded.vaultId)
        assertEquals("dev-1", decoded.deviceId)
        assertEquals("work", decoded.activeProfileId)
        assertEquals(2, decoded.profiles.size)
        assertEquals("💼", decoded.profiles[1].emoji)
        assertEquals(2, decoded.openTabs.size)
        assertTrue(decoded.openTabs[0].pinned)
        assertTrue(decoded.openTabs[0].desktopMode)
        assertTrue(decoded.openTabs[1].isActive)
        assertEquals(1, decoded.closedTabs.size)
        assertEquals("DARK", decoded.settings["themeMode"])
        assertEquals("115", decoded.settings["textZoomPercent"])
        assertEquals(1, decoded.sitePermissions.size)
        assertEquals(mapOf("fr" to "NEVER"), decoded.translationLanguageSettings)
        assertEquals(listOf("example.org"), decoded.translationNeverSites)
        assertEquals(1, decoded.webApps.size)
        assertEquals(1, decoded.extensions.size)
        assertTrue(decoded.syncToggles.history)
        assertFalse(decoded.syncToggles.openTabs)

        // Wrong schema version or truncated JSON returns null.
        assertNull(DeviceBackupCodec.decode("""{"schemaVersion":99,"vaultId":"v","deviceId":"d"}""".toByteArray()))
        assertNull(DeviceBackupCodec.decode(byteArrayOf()))
    }

    @Test
    fun spacesAndTabSpaceMetadataRoundTripAndLegacyBackupsDecodeCleanly() {
        val snap = DeviceBackupSnapshot(
            vaultId = "v1",
            deviceId = "d1",
            backedUpAtMs = 100L,
            openTabs = listOf(
                BackupTabEntry(
                    url = "https://zen.example/",
                    title = "Zen",
                    profileId = DEFAULT_PROFILE_ID,
                    order = 0,
                    spaceId = "sp_zen",
                    folderId = "fld_read",
                ),
            ),
            spaces = listOf(
                com.etched.browser.engineapi.SpaceRecord(
                    id = "sp_zen",
                    profileId = DEFAULT_PROFILE_ID,
                    name = "Zen",
                    icon = "globe",
                    sortOrder = 1,
                    isDefault = false,
                ),
            ),
            spaceFolders = listOf(
                com.etched.browser.engineapi.TabFolderRecord(
                    id = "fld_read",
                    profileId = DEFAULT_PROFILE_ID,
                    spaceId = "sp_zen",
                    name = "Reading",
                    sortOrder = 0,
                ),
            ),
            essentials = listOf(
                com.etched.browser.engineapi.EssentialRecord(
                    id = "ess_1",
                    profileId = DEFAULT_PROFILE_ID,
                    url = "https://github.com",
                    title = "GitHub",
                    sortOrder = 0,
                ),
            ),
            activeSpaceByProfile = mapOf(DEFAULT_PROFILE_ID to "sp_zen"),
        )
        assertTrue(snap.hasMeaningfulData())

        val decoded = DeviceBackupCodec.decode(DeviceBackupCodec.encode(snap))!!
        assertEquals("sp_zen", decoded.openTabs.single().spaceId)
        assertEquals("fld_read", decoded.openTabs.single().folderId)
        assertEquals(listOf("Zen"), decoded.spaces.map { it.name })
        assertEquals(listOf("Reading"), decoded.spaceFolders.map { it.name })
        assertEquals(listOf("https://github.com"), decoded.essentials.map { it.url })
        assertEquals(mapOf(DEFAULT_PROFILE_ID to "sp_zen"), decoded.activeSpaceByProfile)

        val legacyJson = """{"schemaVersion":1,"vaultId":"v1","deviceId":"d1","backedUpAtMs":50}"""
        val legacyDecoded = DeviceBackupCodec.decode(legacyJson.toByteArray())!!
        assertTrue(legacyDecoded.spaces.isEmpty())
        assertTrue(legacyDecoded.spaceFolders.isEmpty())
        assertTrue(legacyDecoded.essentials.isEmpty())
        assertTrue(legacyDecoded.activeSpaceByProfile.isEmpty())
    }

    @Test
    fun emptyFreshLocalNeverClobbersRemoteBackup() {
        val remote = DeviceBackupSnapshot(
            vaultId = "v",
            deviceId = "d",
            backedUpAtMs = 1000L,
            openTabs = listOf(BackupTabEntry("https://keep.example/", "Keep", DEFAULT_PROFILE_ID, 0)),
        )
        val freshEmpty = DeviceBackupSnapshot(
            vaultId = "v",
            deviceId = "d",
            backedUpAtMs = 2000L,
            openTabs = listOf(BackupTabEntry("about:blank", "New Tab", DEFAULT_PROFILE_ID, 0)),
        )
        assertTrue(DeviceBackupSnapshot.wouldClobberBackup(remote, freshEmpty))
        assertFalse(DeviceBackupSnapshot.wouldClobberBackup(null, freshEmpty))
        assertFalse(DeviceBackupSnapshot.wouldClobberBackup(remote, remote))
    }

    @Test
    fun storageWritesBackupWithoutDeletionOnCommitAndFallsBackForOldVaults() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta, masterKey) = storage.openOrCreateVault("StrongPass123!".toCharArray(), 1000L, iterations = 1_000)!!
        val devId = "dev-a"

        // Old vault commit with no backup.esync: readDeviceBackup returns null and scanDeviceCandidates falls back to manifest.
        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = devId,
            deviceName = "Phone A",
            seq = 1L,
            nowMs = 1000L,
            snapshot = SyncLocalSnapshot(openTabs = listOf(SyncOpenTab("https://legacy.example/", "Legacy", 900L))),
            includeHistory = false,
            includeTabs = true,
        )
        assertNull(storage.readDeviceBackup(meta.vaultId, masterKey, devId))
        val legacyCandidates = storage.scanDeviceCandidates(meta.vaultId, masterKey)
        assertEquals(1, legacyCandidates.size)
        assertFalse(legacyCandidates[0].hasFullBackup)
        assertEquals(listOf("https://legacy.example/"), legacyCandidates[0].lastTabs.map { it.url })

        // Write full backup snapshot, then perform a subsequent commit (seq=2); backup.esync must survive!
        val snap = DeviceBackupSnapshot(
            vaultId = meta.vaultId,
            deviceId = devId,
            backedUpAtMs = 2000L,
            profiles = listOf(ProfileInfo("work", "Work", "work", 2, "briefcase", "", false, 1500L)),
            openTabs = listOf(
                BackupTabEntry("https://p1.example/", "P1", DEFAULT_PROFILE_ID, 0, pinned = true),
                BackupTabEntry("https://p2.example/", "P2", "work", 1, isActive = true),
            ),
        )
        storage.writeDeviceBackup(meta.vaultId, masterKey, snap)
        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = devId,
            deviceName = "Phone A",
            seq = 2L,
            nowMs = 2500L,
            snapshot = SyncLocalSnapshot(),
            includeHistory = false,
            includeTabs = false,
        )
        val reread = storage.readDeviceBackup(meta.vaultId, masterKey, devId)
        assertNotNull(reread)
        assertEquals(2, reread!!.openTabs.size)
        val candidates = storage.scanDeviceCandidates(meta.vaultId, masterKey)
        assertTrue(candidates[0].hasFullBackup)
        assertEquals(2000L, candidates[0].backedUpAtMs)
        assertEquals(2, candidates[0].lastTabs.size)
    }

    @Test
    fun settingsSnapshotRoundTripsAllPreferencesWhilePreservingLocalFields() {
        val store = BrowserSettingsStore(memoryPrefs())
        store.update {
            it.copy(
                themeMode = ThemeMode.BLACK,
                glassEnabled = false,
                toolbarPosition = ToolbarPosition.TOP,
                tabLayout = TabLayoutMode.GRID,
                tabLayoutExplicit = true,
                bottomBarStyle = BottomBarStyle.DOCKED,
                immersiveScrolling = ImmersiveScrollingMode.PILL_AND_BARS,
                textZoomPercent = 125,
                homepageShortcutsRows = 3,
                homepageFillMostVisited = true,
                edgeToEdgeSiteOverrides = mapOf("news.example" to true),
                trackingProtection = TrackingProtectionLevel.STRICT,
                cookieBlockingPolicy = CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY,
                dohMode = DohMode.STRICT,
                updaterChannel = UpdateChannel.BETA,
                singleProfileMode = false,
                searchEngineId = "custom",
                customSearchName = "MySearch",
                customSearchUrlTemplate = "https://search.example/?q={searchTerms}",
                onboardingCompleted = true,
                activeProfileId = "work",
                downloadLocation = "/custom/local",
                showDebugOverlay = true,
                translationYandexConsent = true,
            )
        }
        val exported = store.exportAllSettingsForBackup()
        assertEquals("DARK", exported["themeMode"])
        assertEquals("true", exported["amoledBlack"])
        assertFalse(exported.containsKey("glassIntensity"))
        assertFalse(exported.containsKey("onboardingCompleted"))
        assertFalse(exported.containsKey("activeProfileId"))
        assertFalse(exported.containsKey("downloadLocation"))
        assertFalse(exported.containsKey("showDebugOverlay"))
        assertFalse(exported.containsKey("translationYandexConsent"))

        val fresh = BrowserSettingsStore(memoryPrefs())
        fresh.update {
            it.copy(
                onboardingCompleted = false,
                activeProfileId = DEFAULT_PROFILE_ID,
                downloadLocation = "Downloads",
                showDebugOverlay = false,
                translationYandexConsent = false,
            )
        }
        val withLegacy = exported + ("glassIntensity" to "0.42")
        val count = fresh.applyRestoredSnapshotSettings(withLegacy)
        assertTrue(count >= 40)
        val s = fresh.state.value
        assertEquals(ThemeMode.BLACK, s.themeMode)
        assertFalse(s.glassEnabled)
        assertEquals(ToolbarPosition.TOP, s.toolbarPosition)
        assertEquals(TabLayoutMode.GRID, s.tabLayout)
        assertTrue(s.tabLayoutExplicit)
        assertEquals(BottomBarStyle.DOCKED, s.bottomBarStyle)
        assertEquals(ImmersiveScrollingMode.PILL_AND_BARS, s.immersiveScrolling)
        assertEquals(125, s.textZoomPercent)
        assertEquals(3, s.homepageShortcutsRows)
        assertTrue(s.homepageFillMostVisited)
        assertEquals(true, s.edgeToEdgeSiteOverrides["news.example"])
        assertEquals(TrackingProtectionLevel.STRICT, s.trackingProtection)
        assertEquals(CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY, s.cookieBlockingPolicy)
        assertEquals(DohMode.STRICT, s.dohMode)
        assertEquals(UpdateChannel.BETA, s.updaterChannel)
        assertFalse(s.singleProfileMode)
        assertEquals("custom", s.searchEngineId)
        assertEquals("MySearch", s.customSearchName)
        // Local-only fields untouched.
        assertFalse(s.onboardingCompleted)
        assertEquals(DEFAULT_PROFILE_ID, s.activeProfileId)
        assertEquals("Downloads", s.downloadLocation)
        assertFalse(s.showDebugOverlay)
        assertFalse(s.translationYandexConsent)
    }

    @Test
    fun tabManagerRestoresOrderPinnedActiveDesktopModeAndClosedTabsPerProfileLazily() {
        val dir = tempFolder.newFolder("full-tab-restore")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        mgr.openNewTab("about:blank", isPrivate = false)

        val entries = listOf(
            BackupTabEntry("https://d1.example/", "D1", DEFAULT_PROFILE_ID, 0, pinned = true, desktopMode = true, isActive = false, lastActiveMs = 1L),
            BackupTabEntry("https://d2.example/", "D2", DEFAULT_PROFILE_ID, 1, pinned = false, desktopMode = false, isActive = false, lastActiveMs = 2L),
            BackupTabEntry("https://w1.example/", "W1", "work", 2, pinned = true, desktopMode = false, isActive = false, lastActiveMs = 3L),
            BackupTabEntry("https://w2.example/", "W2", "work", 3, pinned = false, desktopMode = true, isActive = true, lastActiveMs = 4L),
            // Same URL in different profile is allowed (not deduped across profiles).
            BackupTabEntry("https://d1.example/", "D1 in Work", "work", 4, pinned = false, desktopMode = false, isActive = false, lastActiveMs = 5L),
        )
        val restoredCount = mgr.restoreFullTabsSnapshot(
            tabsToRestore = entries,
            knownProfileIds = setOf(DEFAULT_PROFILE_ID, "work"),
            restoredActiveProfileId = "work",
        )
        assertEquals(5, restoredCount)
        assertEquals(listOf("https://d1.example/", "https://d2.example/", "https://w1.example/", "https://w2.example/", "https://d1.example/"), mgr.tabs.value.map { it.url })
        assertTrue(mgr.tabs.value[0].pinned)
        assertTrue(mgr.tabs.value[0].desktopMode)
        assertEquals("work", mgr.tabs.value[2].profileId)
        assertEquals("https://w2.example/", mgr.tabs.value.first { it.id == mgr.selectedTabId.value }.url)
        // Lazy: no live GeckoSession created for any restored tab during snapshot restore.
        assertEquals(0, engine.createdSessionCount)

        val closedCount = mgr.restoreClosedTabsSnapshot(
            items = listOf(
                BackupClosedTabEntry("cl1", "https://cl-d.example/", "CL D", DEFAULT_PROFILE_ID, 100L),
                BackupClosedTabEntry("cl2", "https://cl-w.example/", "CL W", "work", 200L),
            ),
            knownProfileIds = setOf(DEFAULT_PROFILE_ID, "work"),
        )
        assertEquals(2, closedCount)
        assertEquals(1, mgr.closedTabs.value.count { it.record.profileId == DEFAULT_PROFILE_ID })
        assertEquals(1, mgr.closedTabs.value.count { it.record.profileId == "work" })
    }

    private class FakeSession(override val tabId: String) : EngineTabSession {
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

    private class FakeEngine : BrowserEngine {
        override var isStarted: Boolean = false
        var createdSessionCount: Int = 0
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
        override fun start(onReady: () -> Unit) { isStarted = true; onReady() }
        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession {
            createdSessionCount++
            return FakeSession(tabId)
        }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }

    @Test
    fun backupCodecPreservesProfileLockAndUpgradesLegacyPrivateLockNotice() {
        val snap = DeviceBackupSnapshot(
            vaultId = "v1",
            deviceId = "d1",
            backedUpAtMs = 1_700_000_000_000L,
            activeProfileId = "work",
            profiles = listOf(
                ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, isDefault = true, locked = true),
                ProfileInfo("work", "Work", "work", colorIndex = 2, icon = "briefcase", isDefault = false, locked = false),
            ),
        )
        val decoded = DeviceBackupCodec.decode(DeviceBackupCodec.encode(snap))!!
        assertTrue(decoded.profiles.first { it.id == DEFAULT_PROFILE_ID }.locked)
        assertFalse(decoded.profiles.first { it.id == "work" }.locked)

        val prefs = memoryPrefs()
        prefs.edit().putBoolean("private_tab_lock_enabled", true).apply()
        val store = BrowserSettingsStore(prefs)
        assertTrue(store.state.value.legacyPrivateLockRemovedNoticePending)
        store.update { it.copy(legacyPrivateLockRemovedNoticePending = false) }
        assertFalse(prefs.contains("private_tab_lock_enabled"))
        assertFalse(store.state.value.legacyPrivateLockRemovedNoticePending)
    }

    private fun memoryPrefs(): SharedPreferences {
        val backing = HashMap<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = backing.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = (backing[key] as? String) ?: defValue
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
                @Suppress("UNCHECKED_CAST") ((backing[key] as? Set<String>)?.toMutableSet() ?: defValues)
            override fun getInt(key: String?, defValue: Int): Int = (backing[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (backing[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (backing[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (backing[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = backing.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(k: String?, v: String?) = apply { if (k != null) backing[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) backing[k] = v?.toSet() }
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
