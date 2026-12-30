// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import android.content.SharedPreferences
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.SpacesStore
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThemeMode
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.engineapi.AppLinksMode
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.EssentialRecord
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
import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TabFolderRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupArchiveAndRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun archiveRoundTripsAllDataAndChunksUnlimitedHistory() = runBlocking {
        val vaultId = "vault-full-1"
        val (_, masterKey) = SyncCrypto.createVaultMeta(
            "Strong-Backup-Pass-99!".toCharArray(),
            vaultId,
            1_000L,
            iterations = 100_000,
        )

        val historyList = (0 until 2_550).map { idx ->
            BackupHistoryEntry(
                profileId = if (idx % 3 == 0) "work" else DEFAULT_PROFILE_ID,
                url = "https://site$idx.example/path",
                title = "Site $idx",
                visitedAtMs = 1_700_000_000_000L + idx,
                visitCount = (idx % 5) + 1,
            )
        }

        val payload = FullBackupPayload(
            backupId = "bk001122",
            vaultId = vaultId,
            createdAtMs = 1_700_000_123_456L,
            deviceName = "Pixel Backup",
            deviceSnapshot = DeviceBackupSnapshot(
                vaultId = vaultId,
                deviceId = "dev-1",
                backedUpAtMs = 1_700_000_123_456L,
                activeProfileId = "work",
                profiles = listOf(
                    ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, 0, "user", "", true, 100L),
                    ProfileInfo("work", "Work", "work", 2, "briefcase", "💼", false, 200L),
                ),
                openTabs = listOf(
                    BackupTabEntry("https://one.example/", "One", DEFAULT_PROFILE_ID, 0, pinned = true, desktopMode = true, isActive = false, spaceId = "sp1", folderId = "f1"),
                    BackupTabEntry("https://two.example/", "Two", "work", 1, pinned = false, desktopMode = false, isActive = true),
                    BackupTabEntry("javascript:alert(1)", "Evil", "work", 2),
                ),
                closedTabs = listOf(
                    BackupClosedTabEntry("c1", "https://closed.example/", "Closed", "work", 500L),
                ),
                settings = mapOf(
                    "themeMode" to "DARK",
                    "appLinksMode" to AppLinksMode.ALWAYS.name,
                    "fxaSessionToken" to "SECRET_TOKEN_MUST_BE_STRIPPED",
                    "webdav_password" to "SECRET_PASS",
                    "onboardingCompleted" to "true",
                ),
                sitePermissions = listOf(
                    BackupSitePermission("work", "https://cam.example", SitePermissionType.CAMERA.name, true),
                ),
                translationLanguageSettings = mapOf("es" to "ALWAYS"),
                translationNeverSites = listOf("news.example"),
                webApps = listOf(
                    BackupWebAppEntry("wa1", "work", "App", "App", "https://app.example/", "https://app.example/", "https://app.example", "standalone", "any"),
                ),
                extensions = listOf(
                    SyncExtensionEntry("ublock@test", "uBlock", "https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"),
                    SyncExtensionEntry("evil@test", "Evil", "https://evil.example/addon/bad/"),
                ),
                spaces = listOf(
                    SpaceRecord("sp1", DEFAULT_PROFILE_ID, "Research", "globe", "#112233", 1, false),
                ),
                spaceFolders = listOf(
                    TabFolderRecord("f1", DEFAULT_PROFILE_ID, "sp1", null, "Docs", null, true, 0),
                ),
                essentials = listOf(
                    EssentialRecord("e1", DEFAULT_PROFILE_ID, "https://ess.example/", "Ess", null, 0),
                ),
                activeSpaceByProfile = mapOf(DEFAULT_PROFILE_ID to "sp1"),
            ),
            places = BackupPlacesData(
                folders = listOf(
                    BackupBookmarkFolder("work", "fld1", "Work Links", null, "a0"),
                ),
                bookmarks = listOf(
                    BackupBookmark("work", "https://bm.example/", "BM", "Work Links", "fld1", "a0", 123L),
                ),
                shortcuts = listOf(
                    BackupShortcut(DEFAULT_PROFILE_ID, "sc1", "https://sc.example/", "SC", -1, 0, "a0", 124L),
                ),
                history = historyList,
                historyClears = listOf(BackupHistoryClear("hc1", 1_000L, "1000:0:dev-1")),
            ),
        )

        val encoded = BackupArchiveCodec.encode(payload, masterKey)
        val decodedRes = BackupArchiveCodec.decodeAndValidate(
            bytes = encoded,
            expectedVaultId = vaultId,
            masterKey = masterKey,
            expectedFileName = "backup-${payload.createdAtMs}-${payload.backupId}.esync",
        )
        assertTrue(decodedRes.isSuccess)
        val decoded = decodedRes.getOrThrow()
        assertEquals(2_550, decoded.places.history.size)
        assertEquals(1, decoded.places.bookmarks.size)
        assertEquals("work", decoded.places.bookmarks[0].profileId)
        assertEquals(1, decoded.places.folders.size)
        assertEquals(1, decoded.places.shortcuts.size)
        assertEquals(1, decoded.places.historyClears.size)
        assertEquals(2, decoded.deviceSnapshot.profiles.size)
        assertEquals(2, decoded.deviceSnapshot.openTabs.size)
        assertEquals(1, decoded.deviceSnapshot.extensions.size)
        assertEquals(1, decoded.deviceSnapshot.spaces.size)
        assertEquals(AppLinksMode.ALWAYS.name, decoded.deviceSnapshot.settings["appLinksMode"])
        assertFalse(decoded.deviceSnapshot.settings.containsKey("fxaSessionToken"))
        assertFalse(decoded.deviceSnapshot.settings.containsKey("webdav_password"))
        assertFalse(decoded.deviceSnapshot.settings.containsKey("onboardingCompleted"))
    }

    @Test
    fun corruptTruncatedTamperedAndWrongKeyBackupsFailValidation() {
        val vaultId = "vault-corrupt"
        val (_, key1) = SyncCrypto.createVaultMeta("Pass-One-99!".toCharArray(), vaultId, 1_000L, iterations = 100_000)
        val (_, wrongKey) = SyncCrypto.createVaultMeta("Pass-Two-99!".toCharArray(), vaultId, 1_000L, iterations = 100_000)
        val payload = FullBackupPayload(
            backupId = "bk9999",
            vaultId = vaultId,
            createdAtMs = 5_000L,
            deviceName = "Phone",
            deviceSnapshot = DeviceBackupSnapshot(vaultId = vaultId, deviceId = "d1", backedUpAtMs = 5_000L),
            places = BackupPlacesData(
                bookmarks = listOf(BackupBookmark(DEFAULT_PROFILE_ID, "https://example.com/", "Example")),
            ),
        )
        val valid = BackupArchiveCodec.encode(payload, key1)

        // Wrong key
        assertTrue(BackupArchiveCodec.decodeAndValidate(valid, vaultId, wrongKey).isFailure)
        // Truncated
        assertTrue(BackupArchiveCodec.decodeAndValidate(valid.copyOf(valid.size / 2), vaultId, key1).isFailure)
        // Trailing garbage
        assertTrue(BackupArchiveCodec.decodeAndValidate(valid + byteArrayOf(1, 2, 3), vaultId, key1).isFailure)
        // Bit-flip inside ciphertext
        val flipped = valid.copyOf().apply { this[size - 10] = (this[size - 10].toInt() xor 0xFF).toByte() }
        assertTrue(BackupArchiveCodec.decodeAndValidate(flipped, vaultId, key1).isFailure)
        // Filename mismatch
        assertTrue(
            BackupArchiveCodec.decodeAndValidate(
                valid,
                vaultId,
                key1,
                expectedFileName = "backup-9999-bk9999.esync",
            ).isFailure,
        )
    }

    @Test
    fun storageWritesAtomicallyPrunesToKeepLastNAndPreservesLegacyDevices() = runBlocking {
        val backend = InMemorySyncFolderBackend("MyBackups")
        val storage = SyncVaultStorage(backend)
        val (meta, masterKey) = storage.openOrCreateVault("Pass-Keep-Last-99!".toCharArray(), 1_000L, iterations = 100_000)!!

        // Seed legacy devices/<id>/ files that must NEVER be deleted by backup pruning.
        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = "legacy-dev",
            deviceName = "Old Phone",
            seq = 1L,
            nowMs = 2_000L,
            snapshot = SyncLocalSnapshot(
                bookmarks = listOf(
                    SyncBookmark("b1", "https://legacy.example/", "Legacy", null, "a0", 1L, HlcTimestamp(2_000L, 0, "legacy-dev")),
                ),
            ),
            includeHistory = true,
            includeTabs = false,
        )

        // Write 6 backups with keepLastN = 3
        for (i in 1..6) {
            val ts = 10_000L + i * 1_000L
            storage.writeVersionedBackup(
                vaultId = meta.vaultId,
                masterKey = masterKey,
                payload = FullBackupPayload(
                    backupId = "bk000$i",
                    vaultId = meta.vaultId,
                    createdAtMs = ts,
                    deviceName = "Phone",
                    deviceSnapshot = DeviceBackupSnapshot(vaultId = meta.vaultId, deviceId = "dev1", backedUpAtMs = ts),
                    places = BackupPlacesData(),
                ),
                keepLastN = 3,
            )
        }

        val listed = storage.listVersionedBackups(SyncBackendKind.FOLDER)
        assertEquals(3, listed.size)
        assertEquals(16_000L, listed[0].createdAtMs)
        assertEquals(15_000L, listed[1].createdAtMs)
        assertEquals(14_000L, listed[2].createdAtMs)

        // Legacy device manifest & data remain completely intact and restorable!
        val legacyCandidates = storage.scanDeviceCandidates(meta.vaultId, masterKey)
        assertEquals(1, legacyCandidates.size)
        val legacyItem = AvailableBackupItem(
            id = "legacy-legacy-dev",
            backendKind = SyncBackendKind.FOLDER,
            fileName = "legacy-dev",
            createdAtMs = legacyCandidates[0].lastSeenMs,
            sizeBytes = 0L,
            label = "Old Phone (Legacy sync)",
            isLegacySync = true,
            legacyDeviceId = "legacy-dev",
        )
        val legacyPreview = storage.readAndValidateBackup(legacyItem, meta.vaultId, masterKey).getOrThrow()
        assertEquals(1, legacyPreview.counts.bookmarks)
        assertEquals("https://legacy.example/", legacyPreview.payload.places.bookmarks[0].url)

        // Failed write must NOT prune existing 3 backups!
        backend.failOnWritePredicate = { path -> path.endsWith(".tmp") }
        val failed = runCatching {
            storage.writeVersionedBackup(
                vaultId = meta.vaultId,
                masterKey = masterKey,
                payload = FullBackupPayload(
                    backupId = "bk0007",
                    vaultId = meta.vaultId,
                    createdAtMs = 17_000L,
                    deviceName = "Phone",
                    deviceSnapshot = DeviceBackupSnapshot(vaultId = meta.vaultId, deviceId = "dev1", backedUpAtMs = 17_000L),
                    places = BackupPlacesData(),
                ),
                keepLastN = 3,
            )
        }
        assertTrue(failed.isFailure)
        assertEquals(3, storage.listVersionedBackups(SyncBackendKind.FOLDER).size)
    }

    @Test
    fun preRestoreSnapshotStoreSavesVerifiesAndPrunes() {
        val dir = tempFolder.newFolder("files")
        val store = LocalPreRestoreSnapshotStore(dir, keepLastN = 2)
        for (i in 1..4) {
            store.saveSnapshot(
                FullBackupPayload(
                    backupId = "snap$i",
                    vaultId = "v1",
                    createdAtMs = 1_000L * i,
                    deviceName = "Phone",
                    deviceSnapshot = DeviceBackupSnapshot(vaultId = "v1", deviceId = "d1", backedUpAtMs = 1_000L * i),
                    places = BackupPlacesData(
                        bookmarks = listOf(BackupBookmark(DEFAULT_PROFILE_ID, "https://s$i.example/", "S$i")),
                    ),
                ),
            )
        }
        val snaps = store.listSnapshots()
        assertEquals(2, snaps.size)
        val newest = store.readSnapshot(snaps[0])
        assertNotNull(newest)
        assertEquals("snap4", newest!!.backupId)
    }

    @Test
    fun replaceModePreservesPrivateTabsAndLocalSettingsFlags() {
        val filesDir = tempFolder.newFolder("tabs")
        val engine = FakeMinimalEngine()
        val tabManager = TabManager(
            engine,
            TabStore(filesDir),
            ThumbnailStore(filesDir),
            BrowserSettingsStore(MemoryPrefs()),
        )
        tabManager.openNewTab("https://old-regular.example/", isPrivate = false)
        val privateTabId = tabManager.openNewTab("https://secret-private.example/", isPrivate = true)

        val restoredCount = tabManager.restoreFullTabsSnapshot(
            tabsToRestore = listOf(
                BackupTabEntry("https://restored-one.example/", "Restored", DEFAULT_PROFILE_ID, 0, isActive = true),
            ),
            knownProfileIds = setOf(DEFAULT_PROFILE_ID),
            restoredActiveProfileId = DEFAULT_PROFILE_ID,
            replaceMode = true,
        )
        assertEquals(1, restoredCount)
        val tabs = tabManager.tabs.value
        assertTrue(tabs.any { it.id == privateTabId && it.isPrivate })
        assertTrue(tabs.any { !it.isPrivate && it.url == "https://restored-one.example/" })
        assertFalse(tabs.any { !it.isPrivate && it.url == "https://old-regular.example/" })

        val prefs = MemoryPrefs()
        val settingsStore = BrowserSettingsStore(prefs)
        settingsStore.update {
            it.copy(
                onboardingCompleted = true,
                lockedProfileIds = setOf(DEFAULT_PROFILE_ID),
                themeMode = ThemeMode.BLACK,
                tabLayout = TabLayoutMode.GRID,
            )
        }
        settingsStore.applyRestoredSnapshotSettings(
            values = mapOf("themeMode" to "LIGHT"),
            replaceMode = true,
        )
        val updated = settingsStore.state.value
        assertEquals(ThemeMode.LIGHT, updated.themeMode)
        assertEquals(TabLayoutMode.COVER_FLOW, updated.tabLayout)
        assertTrue(updated.onboardingCompleted)
        assertTrue(DEFAULT_PROFILE_ID in updated.lockedProfileIds)

        val spacesStore = SpacesStore(filesDir, writeExecutor = { it.run() })
        spacesStore.createSpace(DEFAULT_PROFILE_ID, "LocalOnlySpace")
        spacesStore.replaceRestoredSpaces(
            spaces = listOf(SpaceRecord("sp_r", DEFAULT_PROFILE_ID, "RestoredSpace", "globe", null, 1, false)),
            folders = emptyList(),
            essentials = emptyList(),
            activeByProfile = mapOf(DEFAULT_PROFILE_ID to "sp_r"),
            knownProfileIds = setOf(DEFAULT_PROFILE_ID),
        )
        val loadedSpaces = spacesStore.spacesForProfile(DEFAULT_PROFILE_ID)
        assertFalse(loadedSpaces.any { it.name == "LocalOnlySpace" })
        assertTrue(loadedSpaces.any { it.name == "RestoredSpace" })
    }

    @Test
    fun upgradeMigrationCarriesOverFolderWebDavAndVaultWhileStoppingAutoSync() {
        val prefs = MemoryPrefs()
        prefs.edit()
            .putBoolean(EtchedSyncManager.KEY_ENABLED, true)
            .putBoolean("b_folder_enabled", true)
            .putString(EtchedSyncManager.KEY_TREE_URI, "content://tree/etched")
            .putString("b_folder_folder_name", "EtchedSync")
            .putBoolean("b_webdav_enabled", true)
            .putString("b_webdav_folder_name", "Nextcloud")
            .putString(EtchedSyncManager.KEY_VAULT_ID, "v-upgrade")
            .putString(EtchedSyncManager.KEY_DEVICE_ID, "dev-upgrade")
            .putBoolean(EtchedSyncManager.KEY_AUTO_SYNC, true)
            .putLong("b_folder_last_sync_ms", 12_345L)
            .commit()

        assertTrue(BackupUpgradeMigration.migrate(prefs))
        assertEquals("content://tree/etched", prefs.getString(EtchedSyncManager.KEY_TREE_URI, null))
        assertTrue(prefs.getBoolean("b_folder_enabled", false))
        assertTrue(prefs.getBoolean("b_webdav_enabled", false))
        assertEquals("EtchedSync", prefs.getString("b_folder_folder_name", null))
        assertEquals("Nextcloud", prefs.getString("b_webdav_folder_name", null))
        assertEquals("v-upgrade", prefs.getString(EtchedSyncManager.KEY_VAULT_ID, null))
        assertEquals("dev-upgrade", prefs.getString(EtchedSyncManager.KEY_DEVICE_ID, null))
        assertEquals(BackupSchedule.MANUAL.name, prefs.getString(EtchedSyncManager.KEY_BACKUP_SCHEDULE, null))
        assertEquals(EtchedSyncManager.DEFAULT_KEEP_LAST_N, prefs.getInt(EtchedSyncManager.KEY_KEEP_LAST_N, 0))
        assertFalse(prefs.getBoolean(EtchedSyncManager.KEY_AUTO_SYNC, true))
        assertEquals(12_345L, prefs.getLong(EtchedSyncManager.KEY_LAST_BACKUP_MS, 0L))
        assertNotNull(prefs.getString(EtchedSyncManager.KEY_UPGRADE_NOTICE, null))

        // Re-running migration does not overwrite a user's later schedule choice.
        prefs.edit().putString(EtchedSyncManager.KEY_BACKUP_SCHEDULE, BackupSchedule.DAILY.name).apply()
        assertFalse(BackupUpgradeMigration.migrate(prefs))
        assertEquals(BackupSchedule.DAILY.name, prefs.getString(EtchedSyncManager.KEY_BACKUP_SCHEDULE, null))
    }

    @Test
    fun corruptLegacyVaultFailsValidationWithoutPartialDecode() = runBlocking {
        val backend = InMemorySyncFolderBackend("LegacyCorrupt")
        val storage = SyncVaultStorage(backend)
        val (meta, masterKey) = storage.openOrCreateVault("Pass-Legacy-99!".toCharArray(), 1_000L, iterations = 100_000)!!
        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = "legacy-dev",
            deviceName = "Old Phone",
            seq = 1L,
            nowMs = 2_000L,
            snapshot = SyncLocalSnapshot(
                bookmarks = listOf(
                    SyncBookmark("b1", "https://legacy.example/", "Legacy", null, "a0", 1L, HlcTimestamp(2_000L, 0, "legacy-dev")),
                ),
            ),
            includeHistory = false,
            includeTabs = false,
        )
        backend.writeBytes("EtchedSync/devices/legacy-dev/bookmarks.1.esync", byteArrayOf(1, 2, 3, 4))
        val legacyItem = AvailableBackupItem(
            id = "legacy-legacy-dev",
            backendKind = SyncBackendKind.FOLDER,
            fileName = "legacy-dev",
            createdAtMs = 2_000L,
            sizeBytes = 0L,
            label = "Old Phone",
            isLegacySync = true,
            legacyDeviceId = "legacy-dev",
        )
        assertTrue(storage.readAndValidateBackup(legacyItem, meta.vaultId, masterKey).isFailure)
    }

    private class MemoryPrefs : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()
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
            private val removals = HashSet<String>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals.add(key) }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) map.clear()
                removals.forEach { map.remove(it) }
                map.putAll(pending)
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    private class FakeMinimalEngine : BrowserEngine {
        override var isStarted: Boolean = false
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
            override fun setTrackingProtection(level: com.etched.browser.engineapi.TrackingProtectionLevel) {}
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
            return object : EngineTabSession {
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
        }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }
}
