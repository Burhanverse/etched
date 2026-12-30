// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.PlacesSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class SyncStatusKind {
    OFF,
    READY,
    SYNCING,
    NEEDS_PASSPHRASE,
    FOLDER_ACCESS_LOST,
    STILL_SYNCING,
    ERROR,
}

data class SyncRemoteDevice(
    val deviceId: String,
    val name: String,
    val lastSeenMs: Long,
    val openTabs: List<SyncOpenTab> = emptyList(),
)

data class SyncFolderInspectResult(
    val folderName: String,
    val hasExistingVault: Boolean,
    val stillSyncing: Boolean = false,
    val error: String? = null,
    val vaultId: String? = null,
    val isDifferentVault: Boolean = false,
)

data class SyncUiState(
    val enabled: Boolean = false,
    val backendKind: SyncBackendKind = SyncBackendKind.FOLDER,
    val status: SyncStatusKind = SyncStatusKind.OFF,
    val folderName: String? = null,
    val deviceId: String = "",
    val deviceName: String = "",
    val syncing: Boolean = false,
    val lastSyncMs: Long = 0L,
    val lastBackupMs: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val syncBookmarks: Boolean = true,
    val syncShortcuts: Boolean = true,
    val syncSettings: Boolean = true,
    val syncHistory: Boolean = false,
    val syncOpenTabs: Boolean = false,
    val autoSync: Boolean = true,
    val devices: List<SyncRemoteDevice> = emptyList(),
    val incomingTabs: List<SyncSentTab> = emptyList(),
    val backends: Map<SyncBackendKind, BackendSyncState> = mapOf(
        SyncBackendKind.FOLDER to BackendSyncState(SyncBackendKind.FOLDER),
        SyncBackendKind.WEBDAV to BackendSyncState(SyncBackendKind.WEBDAV),
    ),
    val differentVaultPrompt: DifferentVaultPrompt? = null,
    val restorePrompt: RestoreDevicePrompt? = null,
    val extensionRestorePrompt: List<SyncExtensionEntry> = emptyList(),
    val shortcutRestorePrompt: List<BackupWebAppEntry> = emptyList(),
    val restoreSummary: RestoreSummary? = null,
    val noticeMessage: String? = null,
    val backupSchedule: BackupSchedule = BackupSchedule.MANUAL,
    val keepLastN: Int = 5,
    val availableBackups: List<AvailableBackupItem> = emptyList(),
    val loadingBackups: Boolean = false,
    val validatedRestorePreview: ValidatedBackupPreview? = null,
    val restoring: Boolean = false,
) {
    fun backendState(kind: SyncBackendKind): BackendSyncState =
        backends[kind] ?: BackendSyncState(kind)

    val anyEnabled: Boolean
        get() = enabled || backends.values.any { it.enabled }
}

private data class PendingDifferentVault(
    val targetKind: SyncBackendKind,
    val treeUri: Uri?,
    val folderName: String,
    val otherMeta: VaultMeta,
    val unlockedSnapshot: SyncLocalSnapshot? = null,
)

private data class PendingRestoreJoin(
    val targetKind: SyncBackendKind,
    val treeUri: Uri?,
    val folderName: String,
    val meta: VaultMeta,
    val masterKey: ByteArray,
    val candidates: List<RestoreDeviceCandidate>,
)

private data class PendingValidatedRestore(
    val preview: ValidatedBackupPreview,
    val kind: SyncBackendKind,
    val treeUri: Uri?,
    val folderName: String,
    val meta: VaultMeta,
    val masterKey: ByteArray,
)

private data class BackendPullOutcome(
    val kind: SyncBackendKind,
    val backend: SyncFolderBackend,
    val storage: SyncVaultStorage,
    val peers: List<PeerReadResult>,
    val updatedCursors: MutableMap<String, PeerCursor>,
    val rollbackDetected: Boolean = false,
    val corruptSkipped: Boolean = false,
    val partialOrStillSyncing: Boolean = false,
    val wasStale: Boolean = false,
    val hadPendingMeta: Boolean = false,
)

/**
 * Coordinates Etched Sync lifecycle, triggers, single-flight execution, and dual-backend
 * replication (Folder and WebDAV sharing one vault identity, master key, and device ID).
 * Never logs URLs, titles, passphrases, or folder paths.
 */
class EtchedSyncManager(
    context: Context,
    private val placesDb: HistoryBookmarkDb,
    private val settingsStore: BrowserSettingsStore,
    private val keyVault: MasterKeyVault = AndroidKeyStoreMasterKeyVault(context),
    private val openTabsProvider: () -> List<SyncOpenTab> = { emptyList() },
    private val onPlacesUpdated: () -> Unit = {},
    private val onSettingsUpdated: () -> Unit = {},
    private val onSchedulePeriodic: (enabled: Boolean) -> Unit = {},
    private val onScheduleBackends: ((folderEnabled: Boolean, webDavEnabled: Boolean) -> Unit)? = null,
    private val onRestoreSummary: (String) -> Unit = {},
    private val backendFactory: (Uri) -> SyncFolderBackend = { uri -> SafSyncFolderBackend(context, uri) },
    private val onlineBackendFactory: (() -> SyncFolderBackend?)? = null,
    private val hasNetwork: () -> Boolean = { true },
    private val onClearOnlineCredentials: () -> Unit = {},
    private val androidIdProvider: () -> String? = { null },
    private val extensionsProvider: () -> List<SyncExtensionEntry> = { emptyList() },
    private val installedExtensionIdsProvider: () -> Set<String> = { emptySet() },
    private val onRestoreTabsLazily: (List<SyncOpenTab>) -> Unit = {},
    private val backupSnapshotBuilder: ((vaultId: String, deviceId: String, nowMs: Long, toggles: SyncToggles) -> DeviceBackupSnapshot)? = null,
    private val onApplyFullBackup: ((DeviceBackupSnapshot) -> Pair<List<String>, List<String>>)? = null,
    private val onApplyBackupPayload: ((FullBackupPayload, RestoreMode) -> Pair<List<String>, List<String>>)? = null,
    private val onBackupRestoredPauseZen: (() -> Unit)? = null,
    private val preRestoreSnapshotDir: File? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
    prefsName: String = PREFS_NAME,
    private val pbkdf2Iterations: Int = SyncCrypto.PBKDF2_ITERATIONS,
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun close() {
        scope.cancel()
    }
    private val mutex = Mutex()
    @Volatile private var clock = HybridLogicalClock(deviceId(), nowMs)

    private val rerunLock = Any()
    private var isSyncRunning = false
    private var rerunRequested = false
    private var rerunOnlyKind: SyncBackendKind? = null
    private val pendingDoneCallbacks = ArrayList<() -> Unit>()
    @Volatile private var debounceJob: Job? = null
    @Volatile private var activeJobSync: Job? = null
    @Volatile private var initialized = false
    @Volatile private var pendingDifferentVault: PendingDifferentVault? = null
    @Volatile private var pendingRestoreJoin: PendingRestoreJoin? = null
    @Volatile private var pendingTabsToRestore: List<SyncOpenTab> = emptyList()
    @Volatile private var suppressBackupOverwrite: Boolean = false
    @Volatile private var backupDebounceJob: Job? = null
    @Volatile private var pendingValidatedRestore: PendingValidatedRestore? = null
    @Volatile private var pendingRestoreBackendMeta: Triple<SyncBackendKind, Uri?, Pair<VaultMeta, ByteArray>>? = null
    private val preRestoreStore by lazy {
        LocalPreRestoreSnapshotStore(preRestoreSnapshotDir ?: appContext.filesDir)
    }

    private val _uiState = MutableStateFlow(readInitialState())
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    val isEnabledFast: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false) ||
            SyncBackendKind.entries.any { prefs.getBoolean(bKey(it, "enabled"), false) }

    fun deviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun installId(): String {
        val existing = prefs.getString(KEY_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, created).apply()
        return created
    }

    private fun computeLocalDeviceIdHash(vaultId: String, masterKey: ByteArray): String? {
        val raw = runCatching { androidIdProvider()?.trim() }.getOrNull() ?: return null
        if (raw.isEmpty()) return null
        return runCatching { SyncCrypto.computeDeviceIdHmac(masterKey, vaultId, raw) }.getOrNull()
    }

    private fun currentSyncToggles(st: SyncUiState = _uiState.value): SyncToggles = SyncToggles(
        bookmarks = st.syncBookmarks,
        shortcuts = st.syncShortcuts,
        settings = st.syncSettings,
        history = st.syncHistory,
        openTabs = st.syncOpenTabs,
        autoSync = st.autoSync,
    )

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device"
        return "Etched on $model".take(SyncConstants.MAX_DEVICE_NAME_LEN)
    }

    private fun bKey(kind: SyncBackendKind, field: String): String =
        "b_${kind.name.lowercase()}_$field"

    private fun migrateLegacyPrefsIfNeeded() {
        if (prefs.getBoolean(KEY_DUAL_MIGRATED, false)) return
        val editor = prefs.edit().putBoolean(KEY_DUAL_MIGRATED, true)
        val legacyEnabled = prefs.getBoolean(KEY_ENABLED, false)
        if (legacyEnabled) {
            val legacyKind = runCatching {
                SyncBackendKind.valueOf(
                    prefs.getString(KEY_BACKEND_KIND, SyncBackendKind.FOLDER.name) ?: SyncBackendKind.FOLDER.name,
                )
            }.getOrDefault(SyncBackendKind.FOLDER)
            editor.putBoolean(bKey(legacyKind, "enabled"), true)
            prefs.getString(KEY_FOLDER_NAME, null)?.let { editor.putString(bKey(legacyKind, "folder_name"), it) }
            editor.putLong(bKey(legacyKind, "local_seq"), prefs.getLong(KEY_LOCAL_SEQ, 0L))
            editor.putLong(bKey(legacyKind, "last_sync_ms"), prefs.getLong(KEY_LAST_SYNC_MS, 0L))
            prefs.getString(KEY_PEER_CURSORS, null)?.let { editor.putString(bKey(legacyKind, "peer_cursors"), it) }
        }
        editor.apply()
    }

    private fun migrateSyncToBackupIfNeeded() {
        BackupUpgradeMigration.migrate(prefs)
    }

    private fun loadBackupSchedule(): BackupSchedule {
        val raw = prefs.getString(KEY_BACKUP_SCHEDULE, null) ?: return BackupSchedule.MANUAL
        return runCatching { BackupSchedule.valueOf(raw) }.getOrDefault(BackupSchedule.MANUAL)
    }

    private fun loadKeepLastN(): Int =
        prefs.getInt(KEY_KEEP_LAST_N, DEFAULT_KEEP_LAST_N).coerceIn(1, 50)

    private fun loadBackendState(kind: SyncBackendKind, syncing: Boolean = false): BackendSyncState {
        val enabled = prefs.getBoolean(bKey(kind, "enabled"), false)
        val folderName = prefs.getString(bKey(kind, "folder_name"), null)
        val configured = when (kind) {
            SyncBackendKind.FOLDER -> treeUri() != null
            SyncBackendKind.WEBDAV -> enabled || !folderName.isNullOrBlank()
        }
        val statusName = prefs.getString(bKey(kind, "status"), null)
        val storedStatus = runCatching { statusName?.let { SyncStatusKind.valueOf(it) } }.getOrNull()
        val lastSyncMs = prefs.getLong(bKey(kind, "last_sync_ms"), 0L)
        val status = when {
            !enabled -> SyncStatusKind.OFF
            syncing -> SyncStatusKind.SYNCING
            storedStatus != null && storedStatus != SyncStatusKind.OFF && storedStatus != SyncStatusKind.SYNCING -> storedStatus
            else -> SyncStatusKind.READY
        }
        return BackendSyncState(
            kind = kind,
            enabled = enabled,
            configured = configured,
            folderName = folderName,
            status = status,
            lastSyncMs = lastSyncMs,
            localSeq = prefs.getLong(bKey(kind, "local_seq"), 0L),
            pendingLocalChanges = prefs.getBoolean(bKey(kind, "pending_changes"), false),
            pendingPassphraseUpdate = !prefs.getString(bKey(kind, "pending_meta_json"), null).isNullOrBlank(),
            staleNeedsPullFirst = enabled && (
                prefs.getBoolean(bKey(kind, "stale_pull_first"), false) ||
                    DualSyncPolicy.isStale(lastSyncMs, nowMs())
                ),
            statusMessage = prefs.getString(bKey(kind, "status_msg"), null),
            errorMessage = prefs.getString(bKey(kind, "error_msg"), null),
        )
    }

    private fun allBackendStates(syncingKinds: Set<SyncBackendKind> = emptySet()): Map<SyncBackendKind, BackendSyncState> =
        SyncBackendKind.entries.associateWith { loadBackendState(it, syncing = it in syncingKinds) }

    private fun deriveUiState(
        syncing: Boolean = false,
        syncingKinds: Set<SyncBackendKind> = emptySet(),
        overrideStatusMessage: String? = null,
        overrideErrorMessage: String? = null,
    ): SyncUiState {
        val backends = allBackendStates(syncingKinds)
        val enabledBackends = backends.values.filter { it.enabled }
        val anyEnabled = enabledBackends.isNotEmpty()
        val preferredKind = when {
            enabledBackends.any { it.kind == SyncBackendKind.FOLDER } -> SyncBackendKind.FOLDER
            enabledBackends.any { it.kind == SyncBackendKind.WEBDAV } -> SyncBackendKind.WEBDAV
            else -> runCatching {
                SyncBackendKind.valueOf(
                    prefs.getString(KEY_BACKEND_KIND, SyncBackendKind.FOLDER.name) ?: SyncBackendKind.FOLDER.name,
                )
            }.getOrDefault(SyncBackendKind.FOLDER)
        }
        val combinedStatus = when {
            !anyEnabled -> SyncStatusKind.OFF
            syncing || syncingKinds.isNotEmpty() -> SyncStatusKind.SYNCING
            enabledBackends.any { it.status == SyncStatusKind.NEEDS_PASSPHRASE } -> SyncStatusKind.NEEDS_PASSPHRASE
            enabledBackends.any { it.status == SyncStatusKind.FOLDER_ACCESS_LOST } -> SyncStatusKind.FOLDER_ACCESS_LOST
            enabledBackends.any { it.status == SyncStatusKind.ERROR } &&
                enabledBackends.none { it.status == SyncStatusKind.READY } -> SyncStatusKind.ERROR
            enabledBackends.any { it.status == SyncStatusKind.STILL_SYNCING } &&
                enabledBackends.none { it.status == SyncStatusKind.READY } -> SyncStatusKind.STILL_SYNCING
            else -> SyncStatusKind.READY
        }
        val latestSync = enabledBackends.maxOfOrNull { it.lastSyncMs } ?: 0L
        val statusMsg = overrideStatusMessage ?: enabledBackends.firstNotNullOfOrNull { it.statusMessage }
        val errMsg = overrideErrorMessage ?: enabledBackends.firstNotNullOfOrNull { it.errorMessage }
        val folderName = backends[preferredKind]?.folderName
        return SyncUiState(
            enabled = anyEnabled,
            backendKind = preferredKind,
            status = combinedStatus,
            folderName = folderName,
            deviceId = deviceId(),
            deviceName = prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            syncing = syncing || syncingKinds.isNotEmpty(),
            lastSyncMs = latestSync,
            lastBackupMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
            statusMessage = statusMsg,
            errorMessage = errMsg,
            syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
            syncShortcuts = prefs.getBoolean(KEY_SYNC_SHORTCUTS, true),
            syncSettings = prefs.getBoolean(KEY_SYNC_SETTINGS, true),
            syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, false),
            syncOpenTabs = prefs.getBoolean(KEY_SYNC_TABS, false),
            autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
            devices = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null)),
            incomingTabs = parseInbox(prefs.getString(KEY_INCOMING_TABS, null)),
            backends = backends,
            differentVaultPrompt = _uiStateOrNull()?.differentVaultPrompt,
            restorePrompt = _uiStateOrNull()?.restorePrompt,
            extensionRestorePrompt = _uiStateOrNull()?.extensionRestorePrompt.orEmpty(),
            shortcutRestorePrompt = _uiStateOrNull()?.shortcutRestorePrompt.orEmpty(),
            restoreSummary = _uiStateOrNull()?.restoreSummary,
            noticeMessage = _uiStateOrNull()?.noticeMessage,
            backupSchedule = loadBackupSchedule(),
            keepLastN = loadKeepLastN(),
            availableBackups = _uiStateOrNull()?.availableBackups.orEmpty(),
            loadingBackups = _uiStateOrNull()?.loadingBackups ?: false,
            validatedRestorePreview = _uiStateOrNull()?.validatedRestorePreview,
            restoring = _uiStateOrNull()?.restoring ?: false,
        )
    }

    private fun _uiStateOrNull(): SyncUiState? = runCatching { _uiState.value }.getOrNull()

    private fun readInitialState(): SyncUiState {
        migrateLegacyPrefsIfNeeded()
        migrateSyncToBackupIfNeeded()
        val backends = allBackendStates()
        val enabledBackends = backends.values.filter { it.enabled }
        val anyEnabled = enabledBackends.isNotEmpty()
        val preferredKind = when {
            enabledBackends.any { it.kind == SyncBackendKind.FOLDER } -> SyncBackendKind.FOLDER
            enabledBackends.any { it.kind == SyncBackendKind.WEBDAV } -> SyncBackendKind.WEBDAV
            else -> runCatching {
                SyncBackendKind.valueOf(
                    prefs.getString(KEY_BACKEND_KIND, SyncBackendKind.FOLDER.name) ?: SyncBackendKind.FOLDER.name,
                )
            }.getOrDefault(SyncBackendKind.FOLDER)
        }
        val combinedStatus = when {
            !anyEnabled -> SyncStatusKind.OFF
            enabledBackends.any { it.status == SyncStatusKind.NEEDS_PASSPHRASE } -> SyncStatusKind.NEEDS_PASSPHRASE
            enabledBackends.any { it.status == SyncStatusKind.FOLDER_ACCESS_LOST } -> SyncStatusKind.FOLDER_ACCESS_LOST
            else -> SyncStatusKind.READY
        }
        return SyncUiState(
            enabled = anyEnabled,
            backendKind = preferredKind,
            status = combinedStatus,
            folderName = backends[preferredKind]?.folderName,
            deviceId = deviceId(),
            deviceName = prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            lastSyncMs = enabledBackends.maxOfOrNull { it.lastSyncMs } ?: 0L,
            lastBackupMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
            syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
            syncShortcuts = prefs.getBoolean(KEY_SYNC_SHORTCUTS, true),
            syncSettings = prefs.getBoolean(KEY_SYNC_SETTINGS, true),
            syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, false),
            syncOpenTabs = prefs.getBoolean(KEY_SYNC_TABS, false),
            autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
            devices = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null)),
            incomingTabs = parseInbox(prefs.getString(KEY_INCOMING_TABS, null)),
            backends = backends,
            backupSchedule = loadBackupSchedule(),
            keepLastN = loadKeepLastN(),
            noticeMessage = prefs.getString(KEY_UPGRADE_NOTICE, null),
        )
    }

    private fun refreshSchedule() {
        val schedule = loadBackupSchedule()
        val enabled = schedule != BackupSchedule.MANUAL
        val folderOn = enabled && prefs.getBoolean(bKey(SyncBackendKind.FOLDER, "enabled"), false)
        val webDavOn = enabled && prefs.getBoolean(bKey(SyncBackendKind.WEBDAV, "enabled"), false)
        if (onScheduleBackends != null) {
            onScheduleBackends.invoke(folderOn, webDavOn)
        } else {
            onSchedulePeriodic(folderOn || webDavOn)
        }
    }

    private fun setBackendUiStatus(
        kind: SyncBackendKind,
        status: SyncStatusKind,
        statusMessage: String? = null,
        errorMessage: String? = null,
    ) {
        prefs.edit()
            .putString(bKey(kind, "status"), status.name)
            .apply {
                if (statusMessage != null) putString(bKey(kind, "status_msg"), statusMessage) else remove(bKey(kind, "status_msg"))
                if (errorMessage != null) putString(bKey(kind, "error_msg"), errorMessage) else remove(bKey(kind, "error_msg"))
            }
            .apply()
    }

    fun enabledBackendKinds(): List<SyncBackendKind> =
        SyncBackendKind.entries.filter { prefs.getBoolean(bKey(it, "enabled"), false) }

    fun initIfEnabled() {
        placesDb.syncEnabled = false
        placesDb.syncVaultId = null
        if (!isEnabledFast) {
            refreshSchedule()
            return
        }
        if (initialized) return
        initialized = true
        val keyLoad = keyVault.loadMasterKey()
        if (keyLoad.status == KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE) {
            for (kind in enabledBackendKinds()) {
                setBackendUiStatus(
                    kind,
                    SyncStatusKind.NEEDS_PASSPHRASE,
                    errorMessage = "Backup key was cleared after a restore. Enter your passphrase to resume.",
                )
            }
            _uiState.value = deriveUiState()
            if (onScheduleBackends != null) {
                onScheduleBackends.invoke(false, false)
            } else {
                onSchedulePeriodic(false)
            }
            return
        }
        refreshSchedule()
    }

    /** Automatic two-way live sync on app start is disabled; Mozilla sync is the only live sync. */
    fun onAppStart() = Unit

    /** Automatic two-way live sync on app background is disabled. */
    fun onAppBackground(@Suppress("UNUSED_PARAMETER") clearOnExitEnabled: Boolean) = Unit

    /** Automatic two-way live sync on state change is disabled. */
    fun onBackupStateChanged() = Unit

    /** Automatic two-way live sync on local edits is disabled. */
    fun onLocalDataChanged() = Unit

    /** Automatic two-way live sync on settings changes is disabled. */
    fun onUserSettingsChanged(@Suppress("UNUSED_PARAMETER") changedKeys: Set<String>) = Unit

    private fun scheduleDebouncedSync() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(SyncTriggerPolicy.CHANGE_DEBOUNCE_MS)
            runSyncInternal()
        }
    }

    fun syncNow(onDone: (() -> Unit)? = null) {
        backupNow(onlyKind = null) { onDone?.invoke() }
    }

    fun syncBackendNow(kind: SyncBackendKind, onDone: (() -> Unit)? = null) {
        backupNow(onlyKind = kind) { onDone?.invoke() }
    }

    fun syncFromJob(onDone: () -> Unit) {
        runScheduledBackupFromJob(kind = null, onDone = onDone)
    }

    fun syncFromJob(kind: SyncBackendKind?, onDone: () -> Unit) {
        runScheduledBackupFromJob(kind = kind, onDone = onDone)
    }

    fun runScheduledBackupFromJob(kind: SyncBackendKind?, onDone: () -> Unit) {
        val schedule = loadBackupSchedule()
        if (!isEnabledFast || schedule == BackupSchedule.MANUAL) {
            refreshSchedule()
            onDone()
            return
        }
        initIfEnabled()
        activeJobSync?.cancel()
        activeJobSync = scope.launch {
            val targets = if (kind != null) {
                listOf(kind).filter { prefs.getBoolean(bKey(it, "enabled"), false) }
            } else {
                enabledBackendKinds()
            }
            if (targets.isNotEmpty() && keyVault.hasStoredKey()) {
                val res = backupNowSuspend(onlyKind = kind)
                if (res.isFailure) {
                    // Keep status updated; JobService finishes cleanly.
                }
            }
            onDone()
        }
    }

    fun setBackupSchedule(schedule: BackupSchedule) {
        prefs.edit().putString(KEY_BACKUP_SCHEDULE, schedule.name).apply()
        _uiState.value = deriveUiState()
        refreshSchedule()
    }

    fun setKeepLastN(count: Int) {
        val clamped = count.coerceIn(1, 50)
        prefs.edit().putInt(KEY_KEEP_LAST_N, clamped).apply()
        _uiState.value = deriveUiState()
    }

    fun backupNow(
        onlyKind: SyncBackendKind? = null,
        onDone: ((Result<List<AvailableBackupItem>>) -> Unit)? = null,
    ) {
        if (!isEnabledFast) {
            onDone?.invoke(Result.failure(IllegalStateException("Configure a backup destination first.")))
            return
        }
        initIfEnabled()
        scope.launch {
            val res = backupNowSuspend(onlyKind)
            onDone?.invoke(res)
        }
    }

    private suspend fun backupNowSuspend(onlyKind: SyncBackendKind? = null): Result<List<AvailableBackupItem>> {
        if (!mutex.tryLock()) {
            return Result.failure(IllegalStateException("A backup or restore is already running."))
        }
        try {
            val targets = if (onlyKind != null) {
                listOf(onlyKind).filter { prefs.getBoolean(bKey(it, "enabled"), false) }
            } else {
                enabledBackendKinds()
            }
            if (targets.isEmpty()) {
                return Result.failure(IllegalStateException("No backup destination enabled."))
            }
            val loaded = keyVault.loadMasterKey()
            if (loaded.status != KeyVaultLoadResult.OK || loaded.masterKey == null || loaded.vaultId.isNullOrBlank()) {
                for (kind in targets) {
                    setBackendUiStatus(
                        kind,
                        SyncStatusKind.NEEDS_PASSPHRASE,
                        errorMessage = "Enter your backup passphrase to resume.",
                    )
                }
                _uiState.value = deriveUiState()
                return Result.failure(IllegalStateException("Enter your backup passphrase first."))
            }

            _uiState.value = deriveUiState(syncing = true, syncingKinds = targets.toSet())
            val now = nowMs()
            val payload = captureFullBackupPayload(loaded.vaultId, deviceId(), now)
            val keepLastN = loadKeepLastN()
            val createdItems = ArrayList<AvailableBackupItem>()
            var lastError: Exception? = null

            for (kind in targets) {
                val backend = resolveBackend(kind)
                if (backend == null) {
                    val msg = if (kind == SyncBackendKind.WEBDAV) "Reconnect WebDAV." else "Choose a backup folder again."
                    setBackendUiStatus(kind, SyncStatusKind.FOLDER_ACCESS_LOST, errorMessage = msg)
                    lastError = SyncStorageException.PermissionLost(msg)
                    continue
                }
                if (backend.requiresNetwork && !hasNetwork()) {
                    (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                    setBackendUiStatus(kind, SyncStatusKind.READY, statusMessage = "Offline — backup skipped")
                    lastError = IllegalStateException("No internet connection.")
                    continue
                }
                try {
                    withBackend(backend) { b ->
                        b.ping()
                        val storage = SyncVaultStorage(b)
                        var remoteMeta = storage.readVaultMeta()
                            ?: throw SyncStorageException.FolderUnavailable("Backup vault metadata missing.")

                        val pendingMetaRaw = prefs.getString(bKey(kind, "pending_meta_json"), null)
                        val pendingMeta = pendingMetaRaw?.let { runCatching { VaultMeta.fromJson(JSONObject(it)) }.getOrNull() }
                        if (pendingMeta != null && pendingMeta.vaultId == loaded.vaultId) {
                            if (!SyncCrypto.verifyMasterKey(remoteMeta, loaded.masterKey)) {
                                if (pendingMeta.createdAtMs >= remoteMeta.createdAtMs) {
                                    storage.replaceVaultMetaAtomic(pendingMeta)
                                    remoteMeta = pendingMeta
                                    prefs.edit().remove(bKey(kind, "pending_meta_json")).apply()
                                }
                            } else {
                                prefs.edit().remove(bKey(kind, "pending_meta_json")).apply()
                            }
                        }

                        if (remoteMeta.vaultId != loaded.vaultId || !SyncCrypto.verifyMasterKey(remoteMeta, loaded.masterKey)) {
                            setBackendUiStatus(
                                kind,
                                SyncStatusKind.NEEDS_PASSPHRASE,
                                errorMessage = "Passphrase changed on this destination. Enter the current passphrase.",
                            )
                            throw IllegalStateException("Passphrase mismatch.")
                        }
                        prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, remoteMeta.toJson().toString()).apply()

                        val written = storage.writeVersionedBackup(
                            vaultId = loaded.vaultId,
                            masterKey = loaded.masterKey,
                            payload = payload,
                            keepLastN = keepLastN,
                        ).copy(backendKind = kind)
                        createdItems.add(written)
                        prefs.edit()
                            .putLong(bKey(kind, "last_sync_ms"), now)
                            .putLong(KEY_LAST_BACKUP_MS, now)
                            .apply()
                        setBackendUiStatus(kind, SyncStatusKind.READY, statusMessage = "Backed up")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SyncStorageException.PermissionLost) {
                    setBackendUiStatus(kind, SyncStatusKind.FOLDER_ACCESS_LOST, errorMessage = e.message)
                    lastError = e
                } catch (e: Exception) {
                    setBackendUiStatus(kind, SyncStatusKind.ERROR, errorMessage = e.message ?: "Backup failed")
                    lastError = e
                }
            }

            _uiState.value = deriveUiState(
                overrideStatusMessage = if (createdItems.isNotEmpty()) "Backup saved" else null,
            )
            refreshAvailableBackupsInternal(loaded.vaultId)
            return if (createdItems.isNotEmpty() || lastError == null) {
                Result.success(createdItems)
            } else {
                Result.failure(lastError)
            }
        } finally {
            mutex.unlock()
        }
    }

    fun refreshAvailableBackups(onlyKind: SyncBackendKind? = null) {
        scope.launch {
            val loaded = keyVault.loadMasterKey()
            val vaultId = loaded.vaultId ?: prefs.getString(KEY_VAULT_ID, null) ?: return@launch
            _uiState.value = _uiState.value.copy(loadingBackups = true)
            refreshAvailableBackupsInternal(vaultId, onlyKind)
        }
    }

    private suspend fun refreshAvailableBackupsInternal(vaultId: String, onlyKind: SyncBackendKind? = null) {
        val loaded = keyVault.loadMasterKey()
        val masterKey = loaded.masterKey
        val targets = if (onlyKind != null) {
            listOf(onlyKind).filter { prefs.getBoolean(bKey(it, "enabled"), false) }
        } else {
            enabledBackendKinds()
        }
        val collected = ArrayList<AvailableBackupItem>()
        for (kind in targets) {
            val backend = resolveBackend(kind) ?: continue
            if (backend.requiresNetwork && !hasNetwork()) {
                (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                continue
            }
            runCatching {
                withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    collected.addAll(storage.listVersionedBackups(kind))
                    if (masterKey != null) {
                        val legacy = storage.scanDeviceCandidates(vaultId, masterKey, null)
                        for (cand in legacy) {
                            collected.add(
                                AvailableBackupItem(
                                    id = "legacy-${cand.deviceId}",
                                    backendKind = kind,
                                    fileName = cand.deviceId,
                                    createdAtMs = maxOf(cand.backedUpAtMs, cand.lastSeenMs),
                                    sizeBytes = 0L,
                                    label = "${cand.deviceName} (Legacy sync)",
                                    isLegacySync = true,
                                    legacyDeviceId = cand.deviceId,
                                ),
                            )
                        }
                    }
                }
            }
        }
        val sorted = collected.sortedByDescending { it.createdAtMs }
        _uiState.value = _uiState.value.copy(
            availableBackups = sorted,
            loadingBackups = false,
        )
    }

    /**
     * Strictly read-only inspection of a folder or WebDAV server for restoring a backup.
     * Never creates a vault or writes remote files. Lists both versioned `backups/` and legacy `devices/`.
     */
    fun inspectBackupsForRestore(
        kind: SyncBackendKind,
        treeUri: Uri? = null,
        passphrase: String,
        onResult: (Result<List<AvailableBackupItem>>) -> Unit,
    ) {
        scope.launch {
            if (kind == SyncBackendKind.WEBDAV && !hasNetwork()) {
                onResult(Result.failure(IllegalStateException("No internet connection. Connect and try again.")))
                return@launch
            }
            val backend = when (kind) {
                SyncBackendKind.FOLDER -> treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
            }
            if (backend == null) {
                val msg = if (kind == SyncBackendKind.WEBDAV) "Test your WebDAV connection first." else "Pick a backup folder first."
                onResult(Result.failure(IllegalStateException(msg)))
                return@launch
            }
            try {
                val (meta, masterKey, items) = withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    val res = storage.resolution()
                    if (res.kind == VaultFolderKind.INVALID_SUBFOLDER) {
                        throw SyncStorageException.FolderUnavailable(
                            res.error ?: "Choose the EtchedSync folder or its parent folder.",
                        )
                    }
                    if (!res.hasExistingVault) {
                        throw SyncStorageException.FolderUnavailable("No existing backup vault found here.")
                    }
                    val verified = storage.verifyExistingVault(passphrase.toCharArray())
                        ?: throw IllegalArgumentException("Incorrect passphrase for this backup vault.")
                    val (m, key) = verified
                    val list = ArrayList<AvailableBackupItem>()
                    list.addAll(storage.listVersionedBackups(kind))
                    val legacy = storage.scanDeviceCandidates(m.vaultId, key, null)
                    for (cand in legacy) {
                        list.add(
                            AvailableBackupItem(
                                id = "legacy-${cand.deviceId}",
                                backendKind = kind,
                                fileName = cand.deviceId,
                                createdAtMs = maxOf(cand.backedUpAtMs, cand.lastSeenMs),
                                sizeBytes = 0L,
                                label = "${cand.deviceName} (Legacy sync)",
                                isLegacySync = true,
                                legacyDeviceId = cand.deviceId,
                            ),
                        )
                    }
                    val sorted = list.sortedByDescending { it.createdAtMs }
                    if (sorted.isEmpty()) {
                        throw SyncStorageException.FolderUnavailable("No backups found in this vault.")
                    }
                    Triple(m, key, sorted)
                }
                pendingRestoreBackendMeta = Triple(kind, treeUri, meta to masterKey)
                _uiState.value = _uiState.value.copy(availableBackups = items)
                onResult(Result.success(items))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    /**
     * Strictly read-only validation of [item] before showing preview counts or allowing restore.
     * Any corrupt, truncated, tampered, or undecryptable file fails cleanly with zero local mutation.
     */
    fun validateBackupForPreview(
        item: AvailableBackupItem,
        onResult: (Result<ValidatedBackupPreview>) -> Unit,
    ) {
        scope.launch {
            val pendingCreds = pendingRestoreBackendMeta
            val loaded = keyVault.loadMasterKey()
            val vaultId: String
            val masterKey: ByteArray
            val treeUri: Uri?
            if (pendingCreds != null && pendingCreds.first == item.backendKind) {
                vaultId = pendingCreds.third.first.vaultId
                masterKey = pendingCreds.third.second
                treeUri = pendingCreds.second
            } else if (loaded.status == KeyVaultLoadResult.OK && loaded.masterKey != null && !loaded.vaultId.isNullOrBlank()) {
                vaultId = loaded.vaultId
                masterKey = loaded.masterKey
                treeUri = if (item.backendKind == SyncBackendKind.FOLDER) treeUri() else null
            } else {
                onResult(Result.failure(IllegalStateException("Enter your backup passphrase first.")))
                return@launch
            }

            val backend = when (item.backendKind) {
                SyncBackendKind.FOLDER -> treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
            }
            if (backend == null) {
                onResult(Result.failure(IllegalStateException("Backup destination is unavailable.")))
                return@launch
            }
            if (backend.requiresNetwork && !hasNetwork()) {
                (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                onResult(Result.failure(IllegalStateException("No internet connection.")))
                return@launch
            }
            try {
                val preview = withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    val res = storage.readAndValidateBackup(item, vaultId, masterKey)
                    res.getOrThrow()
                }
                val meta = pendingCreds?.third?.first ?: resolveCurrentVaultMeta(vaultId, enabledBackendKinds())
                    ?: VaultMeta(
                        format = SyncCrypto.FORMAT_MAGIC,
                        vaultId = vaultId,
                        schemaVersion = SyncConstants.SCHEMA_VERSION,
                        kdf = SyncCrypto.KDF_NAME,
                        iterations = SyncCrypto.PBKDF2_ITERATIONS,
                        saltBase64 = "",
                        keyCheckBlobBase64 = "",
                        createdAtMs = 0L,
                    )
                pendingValidatedRestore = PendingValidatedRestore(
                    preview = preview,
                    kind = item.backendKind,
                    treeUri = treeUri,
                    folderName = preview.item.label,
                    meta = meta,
                    masterKey = masterKey,
                )
                _uiState.value = _uiState.value.copy(validatedRestorePreview = preview)
                onResult(Result.success(preview))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    fun cancelValidatedRestore() {
        pendingValidatedRestore = null
        pendingRestoreBackendMeta = null
        _uiState.value = _uiState.value.copy(validatedRestorePreview = null)
    }

    /**
     * Applies a previously validated backup with an automatic pre-restore local snapshot first.
     * Pauses Mozilla/Zen sync writes so restored data/deletions are never pushed to Mozilla Sync.
     */
    fun confirmApplyValidatedRestore(
        mode: RestoreMode,
        linkDestinationIfUnconfigured: Boolean = false,
        onResult: (Result<RestoreSummary>) -> Unit,
    ) {
        scope.launch {
            val pending = pendingValidatedRestore
            if (pending == null) {
                onResult(Result.failure(IllegalStateException("Validate a backup before restoring.")))
                return@launch
            }
            if (!mutex.tryLock()) {
                onResult(Result.failure(IllegalStateException("Another backup or restore operation is running.")))
                return@launch
            }
            _uiState.value = _uiState.value.copy(restoring = true)
            try {
                // 1. Automatic pre-restore safety snapshot of current local data (aborts if write/verify fails).
                val currentSnapshot = captureFullBackupPayload(
                    vaultId = pending.meta.vaultId,
                    deviceId = deviceId(),
                    now = nowMs(),
                )
                preRestoreStore.saveSnapshot(currentSnapshot)

                // 2. Apply validated backup payload.
                val payload = pending.preview.payload
                val restoredItems = ArrayList<String>()
                val skippedItems = ArrayList<String>()
                val applier = onApplyBackupPayload
                if (applier != null) {
                    val (r, s) = applier(payload, mode)
                    restoredItems.addAll(r)
                    skippedItems.addAll(s)
                } else {
                    val counts = placesDb.applyBackupPlaces(
                        profiles = payload.deviceSnapshot.profiles,
                        places = payload.places,
                        webApps = payload.deviceSnapshot.webApps.map { it.toRecord() },
                        mode = mode,
                    )
                    val settingsCount = settingsStore.applyRestoredSnapshotSettings(
                        payload.deviceSnapshot.settings,
                        replaceMode = (mode == RestoreMode.REPLACE),
                    )
                    if (counts.bookmarks > 0) restoredItems.add("${counts.bookmarks} bookmarks")
                    if (counts.history > 0) restoredItems.add("${counts.history} history")
                    if (counts.shortcuts > 0) restoredItems.add("${counts.shortcuts} shortcuts")
                    if (settingsCount > 0) restoredItems.add("$settingsCount settings")
                    onPlacesUpdated()
                    onSettingsUpdated()
                }
                restoredItems.add(0, "Pre-restore safety backup saved locally")

                // 3. Always pause Mozilla/Zen sync writes on restore.
                onBackupRestoredPauseZen?.invoke()

                // 4. Optionally link the destination in MANUAL mode without writing anything remotely.
                if (linkDestinationIfUnconfigured && !prefs.getBoolean(bKey(pending.kind, "enabled"), false)) {
                    val ed = prefs.edit()
                        .putBoolean(KEY_DUAL_MIGRATED, true)
                        .putBoolean(KEY_BACKUP_MODE_MIGRATED, true)
                        .putBoolean(KEY_ENABLED, true)
                        .putString(KEY_BACKEND_KIND, pending.kind.name)
                        .putString(KEY_VAULT_ID, pending.meta.vaultId)
                        .putBoolean(KEY_AUTO_SYNC, false)
                        .putString(KEY_BACKUP_SCHEDULE, loadBackupSchedule().name)
                        .putInt(KEY_KEEP_LAST_N, loadKeepLastN())
                        .putBoolean(bKey(pending.kind, "enabled"), true)
                        .putString(bKey(pending.kind, "folder_name"), pending.folderName)
                        .putString(bKey(pending.kind, "status"), SyncStatusKind.READY.name)
                        .putString(bKey(pending.kind, "status_msg"), "Restored")
                        .remove(bKey(pending.kind, "error_msg"))
                    if (pending.meta.saltBase64.isNotBlank()) {
                        ed.putString(KEY_CURRENT_VAULT_META_JSON, pending.meta.toJson().toString())
                    }
                    if (pending.kind == SyncBackendKind.FOLDER && pending.treeUri != null) {
                        ed.putString(KEY_TREE_URI, pending.treeUri.toString())
                    }
                    ed.apply()
                    keyVault.saveMasterKey(pending.meta.vaultId, pending.masterKey)
                    initialized = true
                    refreshSchedule()
                }

                val installedIds = runCatching { installedExtensionIdsProvider() }.getOrDefault(emptySet())
                val missingExts = payload.deviceSnapshot.extensions.filter {
                    SyncAmoPolicy.isAllowedAmoListingUrl(it.amoListingUrl) && it.id !in installedIds
                }
                val summary = RestoreSummary(
                    usedFullSnapshot = !pending.preview.item.isLegacySync || payload.deviceSnapshot.profiles.isNotEmpty(),
                    restoredItems = restoredItems,
                    skippedItems = skippedItems,
                )
                pendingValidatedRestore = null
                pendingRestoreBackendMeta = null
                _uiState.value = deriveUiState(overrideStatusMessage = "Backup restored").copy(
                    restoring = false,
                    validatedRestorePreview = null,
                    restoreSummary = summary,
                    extensionRestorePrompt = missingExts,
                    shortcutRestorePrompt = payload.deviceSnapshot.webApps,
                )
                onResult(Result.success(summary))
            } catch (e: CancellationException) {
                _uiState.value = _uiState.value.copy(restoring = false)
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(restoring = false)
                onResult(Result.failure(e))
            } finally {
                mutex.unlock()
            }
        }
    }

    private fun captureFullBackupPayload(vaultId: String, deviceId: String, now: Long): FullBackupPayload {
        val st = _uiState.value
        val devSnap = backupSnapshotBuilder?.invoke(vaultId, deviceId, now, currentSyncToggles(st))
            ?: DeviceBackupSnapshot(
                vaultId = vaultId,
                deviceId = deviceId,
                backedUpAtMs = now,
                settings = settingsStore.exportAllSettingsForBackup(),
            )
        val places = placesDb.exportAllPlacesForBackup()
        val id = UUID.randomUUID().toString().replace("-", "").take(8)
        return FullBackupPayload(
            schemaVersion = BackupArchiveCodec.SCHEMA_VERSION,
            backupId = id,
            vaultId = vaultId,
            createdAtMs = now,
            deviceName = st.deviceName,
            deviceSnapshot = devSnap,
            places = places,
        )
    }

    fun cancelJobSync() {
        activeJobSync?.cancel()
        activeJobSync = null
    }

    fun activeBackendKind(): SyncBackendKind = _uiState.value.backendKind

    fun setBackendKind(kind: SyncBackendKind) {
        prefs.edit().putString(KEY_BACKEND_KIND, kind.name).apply()
        _uiState.value = _uiState.value.copy(backendKind = kind)
    }

    private fun resolveBackend(kind: SyncBackendKind): SyncFolderBackend? = when (kind) {
        SyncBackendKind.FOLDER -> treeUri()?.let(backendFactory)
        SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
    }

    private inline fun <T> withBackend(backend: SyncFolderBackend, block: (SyncFolderBackend) -> T): T =
        try {
            block(backend)
        } finally {
            (backend as? AutoCloseable)?.let { runCatching { it.close() } }
        }

    fun inspectFolder(treeUri: Uri, onResult: (SyncFolderInspectResult) -> Unit) {
        scope.launch {
            val currentVaultId = activeVaultIdIfReady()
            val res = try {
                val backend = backendFactory(treeUri)
                withBackend(backend) { b ->
                    val name = b.folderDisplayName() ?: "Sync folder"
                    val resolved = SyncVaultStorage.resolveFolder(b)
                    val meta = if (resolved.hasExistingVault) {
                        runCatching { SyncVaultStorage(b).readVaultMeta() }.getOrNull()
                    } else {
                        null
                    }
                    val otherId = meta?.vaultId
                    SyncFolderInspectResult(
                        folderName = name,
                        hasExistingVault = resolved.hasExistingVault,
                        stillSyncing = resolved.stillSyncing,
                        error = resolved.error,
                        vaultId = otherId,
                        isDifferentVault = currentVaultId != null && otherId != null && otherId != currentVaultId,
                    )
                }
            } catch (e: CancellationException) {
            throw e
        } catch (e: SyncStorageException) {
                SyncFolderInspectResult("Sync folder", hasExistingVault = false, error = e.message)
            } catch (_: Exception) {
                SyncFolderInspectResult("Sync folder", hasExistingVault = false, error = "Couldn't inspect the selected folder.")
            }
            onResult(res)
        }
    }

    private fun activeVaultIdIfReady(): String? {
        if (enabledBackendKinds().isEmpty()) return null
        val vid = prefs.getString(KEY_VAULT_ID, null) ?: return null
        val loaded = keyVault.loadMasterKey()
        return if (loaded.status == KeyVaultLoadResult.OK && loaded.vaultId == vid) vid else null
    }

    fun completeOnlineSetup(
        passphrase: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        scope.launch {
            if (!hasNetwork()) {
                onResult(Result.failure(IllegalStateException("No internet connection. Connect and try again.")))
                return@launch
            }
            val backend = onlineBackendFactory?.invoke()
            if (backend == null) {
                onResult(Result.failure(IllegalStateException("Test your WebDAV connection first.")))
                return@launch
            }
            setupBackendInternal(
                kind = SyncBackendKind.WEBDAV,
                backend = backend,
                treeUri = null,
                passphrase = passphrase,
                onResult = onResult,
            )
        }
    }

    fun completeSetup(
        treeUri: Uri,
        passphrase: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        scope.launch {
            val backend = try {
                backendFactory(treeUri)
            } catch (e: Exception) {
                onResult(Result.failure(e))
                return@launch
            }
            setupBackendInternal(
                kind = SyncBackendKind.FOLDER,
                backend = backend,
                treeUri = treeUri,
                passphrase = passphrase,
                onResult = onResult,
            )
        }
    }

    /**
     * Attaches a second backend directly when an active vault is already unlocked (no passphrase
     * needed for empty or same-vault targets). If the target holds a different vault, sets
     * [SyncUiState.differentVaultPrompt] without modifying either vault.
     */
    fun attachAdditionalBackend(
        kind: SyncBackendKind,
        treeUri: Uri? = null,
        onResult: (Result<Boolean>) -> Unit,
    ) {
        scope.launch {
            if (kind == SyncBackendKind.WEBDAV && !hasNetwork()) {
                onResult(Result.failure(IllegalStateException("No internet connection. Connect and try again.")))
                return@launch
            }
            val backend = when (kind) {
                SyncBackendKind.FOLDER -> treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
            }
            if (backend == null) {
                val msg = if (kind == SyncBackendKind.WEBDAV) "Test your WebDAV connection first." else "Pick a sync folder first."
                onResult(Result.failure(IllegalStateException(msg)))
                return@launch
            }
            var openedPrompt = false
            setupBackendInternal(
                kind = kind,
                backend = backend,
                treeUri = treeUri,
                passphrase = null,
            ) { res ->
                if (res.isSuccess) {
                    openedPrompt = _uiState.value.differentVaultPrompt != null
                    onResult(Result.success(openedPrompt))
                } else {
                    onResult(Result.failure(res.exceptionOrNull() ?: IllegalStateException("Setup failed.")))
                }
            }
        }
    }

    private suspend fun setupBackendInternal(
        kind: SyncBackendKind,
        backend: SyncFolderBackend,
        treeUri: Uri?,
        passphrase: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val otherEnabled = enabledBackendKinds().filter { it != kind }
        val loadedKey = if (otherEnabled.isNotEmpty()) keyVault.loadMasterKey() else null
        val hasActiveVault = otherEnabled.isNotEmpty() &&
            loadedKey != null &&
            loadedKey.status == KeyVaultLoadResult.OK &&
            loadedKey.masterKey != null &&
            !loadedKey.vaultId.isNullOrBlank()

        if (!hasActiveVault && passphrase != null) {
            val check = SyncCrypto.evaluatePassphrase(passphrase.toCharArray())
            if (!check.valid) {
                (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                onResult(Result.failure(IllegalArgumentException(check.hint)))
                return
            }
        }

        try {
            var refreshVaultId: String? = null
            withBackend(backend) { b ->
                val storage = SyncVaultStorage(b)
                val resolution = storage.resolution()
                if (resolution.kind == VaultFolderKind.INVALID_SUBFOLDER) {
                    throw SyncStorageException.FolderUnavailable(
                        resolution.error ?: "Choose the EtchedSync folder or its parent folder.",
                    )
                }
                val folderName = b.folderDisplayName() ?: if (kind == SyncBackendKind.WEBDAV) "WebDAV" else "Backup folder"

                if (!hasActiveVault) {
                    val pass = passphrase
                        ?: throw IllegalArgumentException("Enter a passphrase to set up Backup & restore.")
                    val check = SyncCrypto.evaluatePassphrase(pass.toCharArray())
                    if (!check.valid) throw IllegalArgumentException(check.hint)

                    val existedBefore = resolution.hasExistingVault
                    val opened = storage.openOrCreateVault(pass.toCharArray(), nowMs(), pbkdf2Iterations)
                        ?: throw IllegalArgumentException("Incorrect passphrase for this backup vault.")
                    val (meta, masterKey) = opened
                    finalizeInitialVaultJoin(
                        kind = kind,
                        treeUri = treeUri,
                        folderName = folderName,
                        meta = meta,
                        masterKey = masterKey,
                        existedBefore = existedBefore,
                        restoredCandidate = null,
                        remoteMaxSeq = 0L,
                    )
                    if (existedBefore) {
                        refreshVaultId = meta.vaultId
                    }
                } else {
                    val currentVaultId = loadedKey.vaultId
                    val currentKey = loadedKey.masterKey
                    val existingMeta = storage.readVaultMeta()
                    if (existingMeta == null) {
                        val currentMeta = resolveCurrentVaultMeta(currentVaultId, otherEnabled)
                            ?: throw IllegalStateException("Sync vault metadata is unavailable. Sync your existing backend first.")
                        val created = storage.createVaultWithExistingMeta(currentMeta)
                        if (!created) {
                            val raced = storage.readVaultMeta()
                                ?: throw SyncStorageException.WriteFailed("Could not verify newly created vault metadata.")
                            if (raced.vaultId != currentVaultId) {
                                openDifferentVaultPrompt(kind, treeUri, folderName, raced)
                                return@withBackend
                            }
                            if (!SyncCrypto.verifyMasterKey(raced, currentKey)) {
                                throw IllegalArgumentException("Vault passphrase does not match your active vault.")
                            }
                        }
                        prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, currentMeta.toJson().toString()).apply()
                    } else if (existingMeta.vaultId == currentVaultId) {
                        if (!SyncCrypto.verifyMasterKey(existingMeta, currentKey)) {
                            val passOk = passphrase != null && SyncCrypto.verifyPassphrase(existingMeta, passphrase.toCharArray()) != null
                            if (!passOk) {
                                throw IllegalArgumentException("Passphrase changed on this vault. Enter the current passphrase.")
                            }
                        }
                        prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, existingMeta.toJson().toString()).apply()
                    } else {
                        // Different vault — never overwrite or delete silently; prompt user to unlock & preview.
                        openDifferentVaultPrompt(kind, treeUri, folderName, existingMeta)
                        return@withBackend
                    }

                    val editor = prefs.edit()
                        .putBoolean(KEY_DUAL_MIGRATED, true)
                        .putBoolean(KEY_BACKUP_MODE_MIGRATED, true)
                        .putBoolean(KEY_ENABLED, true)
                        .putBoolean(bKey(kind, "enabled"), true)
                        .putString(bKey(kind, "folder_name"), folderName)
                        .putString(bKey(kind, "status"), SyncStatusKind.READY.name)
                        .putString(bKey(kind, "status_msg"), "Backup & restore ready")
                        .remove(bKey(kind, "error_msg"))
                        .remove(bKey(kind, "peer_cursors"))
                        .remove(bKey(kind, "pending_meta_json"))
                        .remove(bKey(kind, "stale_pull_first"))
                        .remove(bKey(kind, "pending_changes"))
                    if (kind == SyncBackendKind.FOLDER && treeUri != null) {
                        editor.putString(KEY_TREE_URI, treeUri.toString())
                    }
                    editor.apply()
                    initialized = true
                    _uiState.value = deriveUiState()
                    refreshSchedule()
                    refreshVaultId = currentVaultId
                }
            }
            refreshVaultId?.let { vid ->
                refreshAvailableBackupsInternal(vid)
            }
            onResult(Result.success(Unit))
        } catch (e: CancellationException) {
            throw e
        } catch (e: SyncStorageException) {
            onResult(Result.failure(e))
        } catch (e: IllegalArgumentException) {
            onResult(Result.failure(e))
        } catch (e: IllegalStateException) {
            onResult(Result.failure(e))
        } catch (_: Exception) {
            onResult(Result.failure(IllegalStateException("Couldn't set up Sync.")))
        }
    }

    private fun finalizeInitialVaultJoin(
        kind: SyncBackendKind,
        treeUri: Uri?,
        folderName: String,
        meta: VaultMeta,
        masterKey: ByteArray,
        existedBefore: Boolean,
        restoredCandidate: RestoreDeviceCandidate?,
        remoteMaxSeq: Long,
    ) {
        val editor = prefs.edit()
            .putBoolean(KEY_DUAL_MIGRATED, true)
            .putBoolean(KEY_BACKUP_MODE_MIGRATED, true)
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_BACKEND_KIND, kind.name)
            .putString(KEY_VAULT_ID, meta.vaultId)
            .putString(KEY_CURRENT_VAULT_META_JSON, meta.toJson().toString())
            .putBoolean(KEY_AUTO_SYNC, false)
            .putString(KEY_BACKUP_SCHEDULE, loadBackupSchedule().name)
            .putInt(KEY_KEEP_LAST_N, loadKeepLastN())
            .putBoolean(bKey(kind, "enabled"), true)
            .putString(bKey(kind, "folder_name"), folderName)
            .putString(bKey(kind, "status"), SyncStatusKind.READY.name)
            .putString(bKey(kind, "status_msg"), if (existedBefore) "Existing backup vault linked" else "Backup & restore ready")
            .remove(bKey(kind, "error_msg"))
            .remove(bKey(kind, "peer_cursors"))
            .remove(bKey(kind, "pending_meta_json"))
            .remove(bKey(kind, "stale_pull_first"))
            .remove(bKey(kind, "pending_changes"))
            .putString(KEY_INSTALL_ID, installId())
        if (kind == SyncBackendKind.FOLDER && treeUri != null) {
            editor.putString(KEY_TREE_URI, treeUri.toString())
        }

        var notice: String? = null
        var missingExts: List<SyncExtensionEntry> = emptyList()
        val reuseIdentity = restoredCandidate != null && restoredCandidate.isCurrentPhoneMatch
        if (restoredCandidate != null) {
            if (reuseIdentity) {
                editor.putString(KEY_DEVICE_ID, restoredCandidate.deviceId)
                editor.putString(KEY_DEVICE_NAME, restoredCandidate.deviceName)
                editor.putLong(bKey(kind, "local_seq"), maxOf(restoredCandidate.maxSeq, remoteMaxSeq))
                // Drop the restored device from cached peer devices so it never shows as a ghost "other device".
                val filteredPeers = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null))
                    .filterNot { it.deviceId == restoredCandidate.deviceId }
                editor.putString(KEY_DEVICES_CACHE, encodeCachedDevicesJson(filteredPeers))
                clock = HybridLogicalClock(restoredCandidate.deviceId, nowMs)
            } else {
                // Brand-new phone restoring everything from another device keeps a brand-new device identity.
                val freshId = UUID.randomUUID().toString()
                editor.putString(KEY_DEVICE_ID, freshId)
                editor.putLong(bKey(kind, "local_seq"), 0L)
                clock = HybridLogicalClock(freshId, nowMs)
            }
            restoredCandidate.syncToggles?.let { t ->
                editor.putBoolean(KEY_SYNC_BOOKMARKS, t.bookmarks)
                    .putBoolean(KEY_SYNC_SHORTCUTS, t.shortcuts)
                    .putBoolean(KEY_SYNC_SETTINGS, t.settings)
                    .putBoolean(KEY_SYNC_HISTORY, t.history)
                    .putBoolean(KEY_SYNC_TABS, t.openTabs)
                    .putBoolean(KEY_AUTO_SYNC, t.autoSync)
            }
            if (!restoredCandidate.hasFullBackup && restoredCandidate.syncToggles?.openTabs == false) {
                notice = "Open-tab sync was off on this older backup, so tabs couldn't be restored."
                pendingTabsToRestore = emptyList()
            } else if (restoredCandidate.lastTabs.isNotEmpty()) {
                pendingTabsToRestore = restoredCandidate.lastTabs
            }
            val installedIds = runCatching { installedExtensionIdsProvider() }.getOrDefault(emptySet())
            missingExts = restoredCandidate.extensions.filter {
                SyncAmoPolicy.isAllowedAmoListingUrl(it.amoListingUrl) && it.id !in installedIds
            }
        } else {
            val freshId = UUID.randomUUID().toString()
            editor.putString(KEY_DEVICE_ID, freshId)
            editor.putLong(bKey(kind, "local_seq"), 0L)
            clock = HybridLogicalClock(freshId, nowMs)
        }
        editor.apply()

        keyVault.saveMasterKey(meta.vaultId, masterKey)
        placesDb.syncEnabled = false
        placesDb.syncVaultId = null
        initialized = true
        _uiState.value = deriveUiState().copy(
            restorePrompt = null,
            extensionRestorePrompt = missingExts,
            noticeMessage = notice,
        )
        refreshSchedule()
    }

    /**
     * Strictly read-only existing-vault check used by onboarding restore.
     * Never creates a new vault, never modifies remote files, and rejects wrong passphrases
     * before reading any device manifests or collections.
     */
    fun previewExistingVaultForRestore(
        kind: SyncBackendKind,
        treeUri: Uri? = null,
        passphrase: String,
        onResult: (Result<RestoreDevicePrompt>) -> Unit,
    ) {
        scope.launch {
            if (kind == SyncBackendKind.WEBDAV && !hasNetwork()) {
                onResult(Result.failure(IllegalStateException("No internet connection. Connect and try again.")))
                return@launch
            }
            val backend = when (kind) {
                SyncBackendKind.FOLDER -> treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
            }
            if (backend == null) {
                val msg = if (kind == SyncBackendKind.WEBDAV) "Test your WebDAV connection first." else "Pick a sync folder first."
                onResult(Result.failure(IllegalStateException(msg)))
                return@launch
            }
            try {
                val prompt = withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    val res = storage.resolution()
                    if (res.kind == VaultFolderKind.INVALID_SUBFOLDER) {
                        throw SyncStorageException.FolderUnavailable(
                            res.error ?: "Choose the EtchedSync folder or its parent folder.",
                        )
                    }
                    if (!res.hasExistingVault) {
                        throw SyncStorageException.FolderUnavailable("No existing sync data found here.")
                    }
                    val folderName = b.folderDisplayName() ?: if (kind == SyncBackendKind.WEBDAV) "WebDAV" else "Sync folder"
                    val verified = storage.verifyExistingVault(passphrase.toCharArray())
                        ?: throw IllegalArgumentException("Incorrect passphrase for this sync vault.")
                    val (meta, masterKey) = verified
                    val localHash = computeLocalDeviceIdHash(meta.vaultId, masterKey)
                    val candidates = storage.scanDeviceCandidates(meta.vaultId, masterKey, localHash)
                    val matched = candidates.firstOrNull { it.isCurrentPhoneMatch }
                    val peers = storage.readPeers(meta.vaultId, masterKey, ownDeviceId = "", peerCursors = emptyMap())
                    val remotes = peers.mapNotNull { if (it.status == PeerReadStatus.OK) it.data?.snapshot else null }
                    val previewMerged = SyncMergeEngine.mergeAll(SyncLocalSnapshot(), remotes, SyncMergeState(), nowMs()).merged
                    val tabCount = when {
                        matched != null -> matched.lastTabs.size
                        candidates.isNotEmpty() -> candidates.first().lastTabs.size
                        else -> previewMerged.openTabs.size
                    }
                    val lastSync = candidates.maxOfOrNull { it.lastSeenMs } ?: 0L
                    pendingRestoreJoin = PendingRestoreJoin(
                        targetKind = kind,
                        treeUri = treeUri,
                        folderName = folderName,
                        meta = meta,
                        masterKey = masterKey,
                        candidates = candidates,
                    )
                    val primaryCandidate = matched ?: candidates.firstOrNull()
                    RestoreDevicePrompt(
                        vaultId = meta.vaultId,
                        folderName = folderName,
                        matchedCandidate = matched,
                        candidates = candidates,
                        bookmarkCount = previewMerged.bookmarks.count { !it.deleted },
                        historyCount = previewMerged.history.count { !it.deleted },
                        tabCount = tabCount,
                        lastSyncMs = lastSync,
                        hasFullBackup = primaryCandidate?.hasFullBackup == true,
                        backedUpAtMs = primaryCandidate?.backedUpAtMs ?: 0L,
                    )
                }
                _uiState.value = _uiState.value.copy(restorePrompt = prompt)
                onResult(Result.success(prompt))
            } catch (e: CancellationException) {
            throw e
        } catch (e: SyncStorageException) {
                onResult(Result.failure(e))
            } catch (e: IllegalArgumentException) {
                onResult(Result.failure(e))
            } catch (e: IllegalStateException) {
                onResult(Result.failure(e))
            } catch (_: Exception) {
                onResult(Result.failure(IllegalStateException("Could not read sync data.")))
            }
        }
    }

    fun confirmRestoreDevice(selectedDeviceId: String?, onResult: (Result<Unit>) -> Unit) {
        scope.launch {
            val pending = pendingRestoreJoin
            if (pending == null) {
                onResult(Result.failure(IllegalStateException("No pending restore choice.")))
                return@launch
            }
            val candidate = selectedDeviceId?.let { id -> pending.candidates.firstOrNull { it.deviceId == id } }
            var remoteMaxSeq = candidate?.maxSeq ?: 0L
            var remoteBackup: DeviceBackupSnapshot? = null
            if (candidate != null) {
                suppressBackupOverwrite = true
                val backend = when (pending.targetKind) {
                    SyncBackendKind.FOLDER -> pending.treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                    SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
                }
                if (backend != null) {
                    runCatching {
                        withBackend(backend) { b ->
                            val storage = SyncVaultStorage(b)
                            remoteMaxSeq = maxOf(remoteMaxSeq, storage.highestSeqForDevice(candidate.deviceId))
                            remoteBackup = storage.readDeviceBackup(pending.meta.vaultId, pending.masterKey, candidate.deviceId)
                        }
                    }
                }
            }
            pendingRestoreJoin = null
            val savedRemoteBackup = remoteBackup
            try {
                finalizeInitialVaultJoin(
                    kind = pending.targetKind,
                    treeUri = pending.treeUri,
                    folderName = pending.folderName,
                    meta = pending.meta,
                    masterKey = pending.masterKey,
                    existedBefore = true,
                    restoredCandidate = candidate,
                    remoteMaxSeq = remoteMaxSeq,
                )
                // Pull and merge ALL devices (including our own restored device directory when reusing identity!) before pushing anything.
                val reuseIdentity = candidate != null && candidate.isCurrentPhoneMatch
                runSyncInternal(
                    isInitialJoin = true,
                    onlyKind = pending.targetKind,
                    includeOwnDeviceOnPull = reuseIdentity,
                )

                val restoredItems = ArrayList<String>()
                val skippedItems = ArrayList<String>()
                val usedFullSnapshot = savedRemoteBackup != null
                if (savedRemoteBackup != null) {
                    val applier = onApplyFullBackup
                    if (applier != null) {
                        val (r, s) = applier(savedRemoteBackup)
                        restoredItems.addAll(r)
                        skippedItems.addAll(s)
                    } else if (savedRemoteBackup.openTabs.isNotEmpty()) {
                        onRestoreTabsLazily(savedRemoteBackup.openTabs.map { SyncOpenTab(it.url, it.title, it.lastActiveMs) })
                        restoredItems.add("${savedRemoteBackup.openTabs.size} open tabs")
                    }
                    if (savedRemoteBackup.backedUpAtMs > 0L) {
                        prefs.edit().putLong(KEY_LAST_BACKUP_MS, savedRemoteBackup.backedUpAtMs).apply()
                    }
                } else {
                    val tabs = pendingTabsToRestore
                    if (tabs.isNotEmpty()) {
                        onRestoreTabsLazily(tabs)
                        restoredItems.add("${tabs.size} open ${if (tabs.size == 1) "tab" else "tabs"} (legacy manifest)")
                    } else if (candidate?.syncToggles?.openTabs == false) {
                        skippedItems.add("Open tabs (open-tab sync was off and no full backup snapshot was found)")
                    } else if (candidate != null) {
                        skippedItems.add("Profiles, full settings, permissions & closed tabs (older vault has no backup snapshot)")
                    }
                }
                pendingTabsToRestore = emptyList()
                onBackupRestoredPauseZen?.invoke()
                val summary = if (candidate != null) {
                    RestoreSummary(
                        usedFullSnapshot = usedFullSnapshot,
                        restoredItems = restoredItems,
                        skippedItems = skippedItems,
                    )
                } else {
                    null
                }
                val restoredShortcutsToPin = savedRemoteBackup?.webApps.orEmpty()
                _uiState.value = deriveUiState().copy(
                    restoreSummary = summary,
                    shortcutRestorePrompt = restoredShortcutsToPin,
                )
            } finally {
                suppressBackupOverwrite = false
            }
            onResult(Result.success(Unit))
        }
    }

    fun clearRestoreSummary() {
        _uiState.value = _uiState.value.copy(restoreSummary = null)
    }

    fun clearShortcutRestorePrompt() {
        _uiState.value = _uiState.value.copy(shortcutRestorePrompt = emptyList())
    }

    fun cancelRestoreJoin() {
        pendingRestoreJoin = null
        pendingTabsToRestore = emptyList()
        _uiState.value = _uiState.value.copy(restorePrompt = null)
    }

    fun clearExtensionRestorePrompt() {
        _uiState.value = _uiState.value.copy(extensionRestorePrompt = emptyList())
    }

    fun clearNoticeMessage() {
        prefs.edit().remove(KEY_UPGRADE_NOTICE).apply()
        _uiState.value = _uiState.value.copy(noticeMessage = null)
    }

    fun removeDevice(targetDeviceId: String, onDone: (Result<Unit>) -> Unit) {
        scope.launch {
            if (targetDeviceId.isBlank() || targetDeviceId == deviceId()) {
                onDone(Result.failure(IllegalArgumentException("Cannot remove this active device.")))
                return@launch
            }
            var anyDeleted = false
            var lastError: Exception? = null
            for (kind in enabledBackendKinds()) {
                val backend = resolveBackend(kind) ?: continue
                if (backend.requiresNetwork && !hasNetwork()) {
                    (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                    continue
                }
                try {
                    withBackend(backend) { b -> SyncVaultStorage(b).deleteDeviceDirectory(targetDeviceId) }
                    val cursors = loadPeerCursors(kind).toMutableMap()
                    if (cursors.remove(targetDeviceId) != null) savePeerCursors(kind, cursors)
                    anyDeleted = true
                } catch (e: Exception) {
                    lastError = e
                }
            }
            val remainingPeers = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null))
                .filterNot { it.deviceId == targetDeviceId }
            saveCachedDevices(remainingPeers)
            _uiState.value = deriveUiState()
            if (anyDeleted || lastError == null) {
                onDone(Result.success(Unit))
            } else {
                onDone(Result.failure(lastError))
            }
        }
    }

    private suspend fun resolveCurrentVaultMeta(currentVaultId: String, activeKinds: List<SyncBackendKind>): VaultMeta? {
        prefs.getString(KEY_CURRENT_VAULT_META_JSON, null)?.let { raw ->
            val parsed = runCatching { VaultMeta.fromJson(JSONObject(raw)) }.getOrNull()
            if (parsed != null && parsed.vaultId == currentVaultId) return parsed
        }
        for (kind in activeKinds) {
            val b = resolveBackend(kind) ?: continue
            val meta = runCatching {
                withBackend(b) { SyncVaultStorage(it).readVaultMeta() }
            }.getOrNull()
            if (meta != null && meta.vaultId == currentVaultId) {
                prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, meta.toJson().toString()).apply()
                return meta
            }
        }
        return null
    }

    private fun openDifferentVaultPrompt(
        targetKind: SyncBackendKind,
        treeUri: Uri?,
        folderName: String,
        otherMeta: VaultMeta,
    ) {
        pendingDifferentVault = PendingDifferentVault(
            targetKind = targetKind,
            treeUri = treeUri,
            folderName = folderName,
            otherMeta = otherMeta,
        )
        _uiState.value = _uiState.value.copy(
            differentVaultPrompt = DifferentVaultPrompt(
                targetKind = targetKind,
                otherVaultId = otherMeta.vaultId,
                folderName = folderName,
            ),
        )
    }

    fun unlockDifferentVault(passphrase: String, onResult: (Result<DifferentVaultPrompt>) -> Unit) {
        scope.launch {
            val pending = pendingDifferentVault
            if (pending == null) {
                onResult(Result.failure(IllegalStateException("No pending vault to unlock.")))
                return@launch
            }
            val otherKey = SyncCrypto.verifyPassphrase(pending.otherMeta, passphrase.toCharArray())
            if (otherKey == null) {
                val updated = DifferentVaultPrompt(
                    targetKind = pending.targetKind,
                    otherVaultId = pending.otherMeta.vaultId,
                    folderName = pending.folderName,
                    error = "Incorrect passphrase for that vault.",
                )
                _uiState.value = _uiState.value.copy(differentVaultPrompt = updated)
                onResult(Result.failure(IllegalArgumentException("Incorrect passphrase for that vault.")))
                return@launch
            }
            val backend = when (pending.targetKind) {
                SyncBackendKind.FOLDER -> pending.treeUri?.let { runCatching { backendFactory(it) }.getOrNull() }
                SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
            }
            if (backend == null) {
                onResult(Result.failure(IllegalStateException("Could not reopen the selected backend.")))
                return@launch
            }
            try {
                val snapshot = withBackend(backend) { b ->
                    val peers = SyncVaultStorage(b).readPeers(
                        vaultId = pending.otherMeta.vaultId,
                        masterKey = otherKey,
                        ownDeviceId = "",
                        peerCursors = emptyMap(),
                    )
                    val remotes = peers.mapNotNull { if (it.status == PeerReadStatus.OK) it.data?.snapshot else null }
                    SyncMergeEngine.mergeAll(SyncLocalSnapshot(), remotes, SyncMergeState(), nowMs()).merged
                }
                pendingDifferentVault = pending.copy(unlockedSnapshot = snapshot)
                val prompt = DifferentVaultPrompt(
                    targetKind = pending.targetKind,
                    otherVaultId = pending.otherMeta.vaultId,
                    folderName = pending.folderName,
                    unlocked = true,
                    bookmarkCount = snapshot.bookmarks.count { !it.deleted },
                    folderCount = snapshot.folders.count { !it.deleted },
                    shortcutCount = snapshot.shortcuts.count { !it.deleted },
                    historyCount = snapshot.history.count { !it.deleted },
                )
                _uiState.value = _uiState.value.copy(differentVaultPrompt = prompt)
                onResult(Result.success(prompt))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    fun confirmMergeDifferentVault(onResult: (Result<Unit>) -> Unit) {
        scope.launch {
            val pending = pendingDifferentVault
            val otherSnapshot = pending?.unlockedSnapshot
            if (pending == null || otherSnapshot == null) {
                onResult(Result.failure(IllegalStateException("Unlock the other vault first.")))
                return@launch
            }
            val currentVaultId = prefs.getString(KEY_VAULT_ID, null)
            if (currentVaultId.isNullOrBlank()) {
                onResult(Result.failure(IllegalStateException("No active vault.")))
                return@launch
            }
            if (!mutex.tryLock()) {
                onResult(Result.failure(IllegalStateException("A sync is already running.")))
                return@launch
            }
            try {
                val now = nowMs()
                val rekeyed = DualSyncPolicy.rekeySnapshotToVault(otherSnapshot, currentVaultId)
                val st = _uiState.value
                val localSnapshot = captureLocalSnapshot(currentVaultId, st, now)
                val mergeResult = SyncMergeEngine.mergeAll(localSnapshot, listOf(rekeyed), loadMergeState(), now)
                val (bmAdded, scAdded, histAdded) = applyMergedToLocal(mergeResult.merged, st, now)
                saveMergeState(mergeResult.nextState)
                pendingDifferentVault = null
                _uiState.value = _uiState.value.copy(differentVaultPrompt = null)
                val summary = formatRestoreSummary(true, bmAdded, scAdded, histAdded)
                if (summary != null) onRestoreSummary(summary)
                onResult(Result.success(Unit))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            } finally {
                mutex.unlock()
            }
            runSyncInternal()
        }
    }

    fun cancelDifferentVault() {
        pendingDifferentVault = null
        _uiState.value = _uiState.value.copy(differentVaultPrompt = null)
    }

    fun unlockWithPassphrase(passphrase: String, onResult: (Result<Unit>) -> Unit) {
        scope.launch {
            val enabled = enabledBackendKinds()
            if (enabled.isEmpty()) {
                onResult(Result.failure(IllegalStateException("Enable a sync backend first.")))
                return@launch
            }
            var verified: Pair<VaultMeta, ByteArray>? = null
            var lastError: Exception? = null
            for (kind in enabled) {
                val backend = resolveBackend(kind) ?: continue
                if (backend.requiresNetwork && !hasNetwork()) {
                    (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                    continue
                }
                try {
                    val v = withBackend(backend) { b ->
                        SyncVaultStorage(b).verifyExistingVault(passphrase.toCharArray())
                    }
                    if (v != null) {
                        verified = v
                        break
                    } else {
                        lastError = IllegalArgumentException("Incorrect passphrase.")
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }
            if (verified == null) {
                onResult(Result.failure(lastError ?: IllegalArgumentException("Incorrect passphrase.")))
                return@launch
            }
            val (meta, masterKey) = verified
            val prevVaultId = prefs.getString(KEY_VAULT_ID, null)
            keyVault.saveMasterKey(meta.vaultId, masterKey)
            if (prevVaultId != meta.vaultId) {
                placesDb.rekeySyncIdsForVault(meta.vaultId)
            }
            val editor = prefs.edit()
                .putString(KEY_VAULT_ID, meta.vaultId)
                .putString(KEY_CURRENT_VAULT_META_JSON, meta.toJson().toString())
            for (kind in enabled) {
                editor.remove(bKey(kind, "peer_cursors"))
                editor.putString(bKey(kind, "status"), SyncStatusKind.READY.name)
                editor.remove(bKey(kind, "error_msg"))
                editor.putString(bKey(kind, "status_msg"), "Passphrase verified")
            }
            editor.apply()
            placesDb.syncEnabled = true
            placesDb.syncVaultId = meta.vaultId
            _uiState.value = deriveUiState()
            refreshSchedule()
            refreshAvailableBackupsInternal(meta.vaultId)
            onResult(Result.success(Unit))
        }
    }

    /**
     * Changes the vault passphrase across all enabled backends.
     * Any unreachable backend records [pending_meta_json] and catches up automatically later
     * (including across app restarts) without locking the user out.
     */
    fun changePassphrase(oldPass: String, newPass: String, onResult: (Result<Unit>) -> Unit) {
        scope.launch {
            val check = SyncCrypto.evaluatePassphrase(newPass.toCharArray())
            if (!check.valid) {
                onResult(Result.failure(IllegalArgumentException(check.hint)))
                return@launch
            }
            if (!mutex.tryLock()) {
                onResult(Result.failure(IllegalStateException("A sync is already running.")))
                return@launch
            }
            try {
                val enabled = enabledBackendKinds()
                if (enabled.isEmpty()) throw IllegalStateException("No sync backend is enabled.")

                val currentVaultId = prefs.getString(KEY_VAULT_ID, null)
                var verifiedOldMeta: VaultMeta? = null
                for (kind in enabled) {
                    val backend = resolveBackend(kind) ?: continue
                    if (backend.requiresNetwork && !hasNetwork()) {
                        (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                        continue
                    }
                    val v = runCatching {
                        withBackend(backend) { SyncVaultStorage(it).verifyExistingVault(oldPass.toCharArray()) }
                    }.getOrNull()
                    if (v != null) {
                        verifiedOldMeta = v.first
                        break
                    }
                }
                if (verifiedOldMeta == null) {
                    // Fallback check against cached metadata when all remotes are momentarily unreachable.
                    val cached = currentVaultId?.let { prefs.getString(KEY_CURRENT_VAULT_META_JSON, null) }
                        ?.let { runCatching { VaultMeta.fromJson(JSONObject(it)) }.getOrNull() }
                    if (cached != null && SyncCrypto.verifyPassphrase(cached, oldPass.toCharArray()) != null) {
                        verifiedOldMeta = cached
                    }
                }
                val oldMeta = verifiedOldMeta
                    ?: throw IllegalArgumentException("Current passphrase is incorrect.")

                val (newMeta, newKey) = SyncCrypto.createVaultMeta(newPass.toCharArray(), oldMeta.vaultId, nowMs(), pbkdf2Iterations)
                val newMetaJson = newMeta.toJson().toString()
                val updatedKinds = ArrayList<SyncBackendKind>()
                val pendingKinds = ArrayList<SyncBackendKind>()

                for (kind in enabled) {
                    val backend = resolveBackend(kind)
                    if (backend == null || (backend.requiresNetwork && !hasNetwork())) {
                        (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                        prefs.edit().putString(bKey(kind, "pending_meta_json"), newMetaJson).apply()
                        setBackendUiStatus(
                            kind,
                            SyncStatusKind.READY,
                            statusMessage = "Passphrase update pending until reachable",
                        )
                        pendingKinds.add(kind)
                        continue
                    }
                    val ok = runCatching {
                        withBackend(backend) { SyncVaultStorage(it).replaceVaultMetaAtomic(newMeta) }
                    }.isSuccess
                    if (ok) {
                        prefs.edit()
                            .remove(bKey(kind, "pending_meta_json"))
                            .remove(bKey(kind, "peer_cursors"))
                            .apply()
                        setBackendUiStatus(kind, SyncStatusKind.READY, statusMessage = "Passphrase updated")
                        updatedKinds.add(kind)
                    } else {
                        prefs.edit().putString(bKey(kind, "pending_meta_json"), newMetaJson).apply()
                        setBackendUiStatus(
                            kind,
                            SyncStatusKind.READY,
                            statusMessage = "Passphrase update pending until reachable",
                        )
                        pendingKinds.add(kind)
                    }
                }

                // Always persist the new master key locally once created so user isn't locked out.
                keyVault.saveMasterKey(newMeta.vaultId, newKey)
                prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, newMetaJson).apply()
                val msg = if (pendingKinds.isEmpty()) {
                    "Passphrase updated. Enter the new passphrase on your other devices."
                } else {
                    "Passphrase updated. ${pendingKinds.joinToString { it.displayName() }} will update when reachable."
                }
                _uiState.value = deriveUiState(overrideStatusMessage = msg)
                onResult(Result.success(Unit))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            } finally {
                mutex.unlock()
            }
        }
    }

    fun setDeviceName(name: String) {
        val clean = name.trim().take(SyncConstants.MAX_DEVICE_NAME_LEN).ifBlank { defaultDeviceName() }
        prefs.edit().putString(KEY_DEVICE_NAME, clean).apply()
        _uiState.value = _uiState.value.copy(deviceName = clean)
        onLocalDataChanged()
    }

    fun setToggle(key: String, value: Boolean) {
        val editor = prefs.edit().putBoolean(key, value)
        val isDataCollectionToggle = key in DATA_COLLECTION_KEYS
        if (value && isDataCollectionToggle) {
            // Re-read peers on every enabled backend so newly enabled collections (e.g. history) restore immediately.
            for (kind in SyncBackendKind.entries) {
                editor.remove(bKey(kind, "peer_cursors"))
            }
            editor.remove(KEY_PEER_CURSORS)
        }
        editor.apply()
        _uiState.value = deriveUiState()
        if (key == KEY_AUTO_SYNC) {
            refreshSchedule()
        }
        if (value && isDataCollectionToggle && _uiState.value.enabled && keyVault.hasStoredKey()) {
            syncNow()
        }
    }

    fun sendTabToDevice(targetDeviceId: String, url: String, title: String) {
        if (!isEnabledFast || !SyncIds.isAllowedSyncUrl(url)) return
        val now = nowMs()
        val item = SyncSentTab(
            id = UUID.randomUUID().toString(),
            targetDeviceId = targetDeviceId,
            fromDeviceId = deviceId(),
            fromDeviceName = _uiState.value.deviceName,
            url = url.take(SyncConstants.MAX_URL_LEN),
            title = title.trim().take(SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) },
            sentAtMs = now,
            expiresAtMs = now + SyncConstants.INBOX_RETENTION_MS,
        )
        val outbox = loadOutbox().filter { it.expiresAtMs > now } + item
        saveOutbox(outbox)
        syncNow()
    }

    fun consumeIncomingTab(id: String): SyncSentTab? {
        val current = _uiState.value.incomingTabs
        val target = current.firstOrNull { it.id == id } ?: return null
        val remaining = current.filterNot { it.id == id }
        saveInbox(remaining)
        _uiState.value = _uiState.value.copy(incomingTabs = remaining)
        return target
    }

    fun dismissIncomingTab(id: String) {
        consumeIncomingTab(id)
    }

    fun disconnectBackend(
        kind: SyncBackendKind,
        deleteRemote: Boolean,
        onDone: ((Result<Unit>) -> Unit)? = null,
    ) {
        scope.launch {
            var remoteError: Exception? = null
            if (deleteRemote) {
                val backend = resolveBackend(kind)
                if (backend != null) {
                    runCatching {
                        withBackend(backend) { SyncVaultStorage(it).deleteAllVaultData() }
                    }.onFailure { if (it is Exception) remoteError = it }
                }
            }
            val editor = prefs.edit()
                .putBoolean(bKey(kind, "enabled"), false)
                .remove(bKey(kind, "folder_name"))
                .remove(bKey(kind, "local_seq"))
                .remove(bKey(kind, "last_sync_ms"))
                .remove(bKey(kind, "peer_cursors"))
                .remove(bKey(kind, "pending_changes"))
                .remove(bKey(kind, "pending_meta_json"))
                .remove(bKey(kind, "status"))
                .remove(bKey(kind, "status_msg"))
                .remove(bKey(kind, "error_msg"))
                .remove(bKey(kind, "stale_pull_first"))
            if (kind == SyncBackendKind.FOLDER) {
                editor.remove(KEY_TREE_URI)
            } else {
                onClearOnlineCredentials()
            }
            editor.apply()

            val remaining = enabledBackendKinds()
            if (remaining.isEmpty()) {
                debounceJob?.cancel()
                keyVault.clear()
                placesDb.syncEnabled = false
                placesDb.syncVaultId = null
                placesDb.clearAllSyncMetadata()
                val preservedBackend = kind.name
                prefs.edit()
                    .clear()
                    .putBoolean(KEY_DUAL_MIGRATED, true)
                    .putString(KEY_BACKEND_KIND, preservedBackend)
                    .apply()
                initialized = false
            } else {
                prefs.edit().putBoolean(KEY_ENABLED, true).apply()
            }
            refreshSchedule()
            _uiState.value = if (remaining.isEmpty()) readInitialState() else deriveUiState()
            val err = remoteError
            if (err != null) {
                onDone?.invoke(Result.failure(err))
            } else {
                onDone?.invoke(Result.success(Unit))
            }
        }
    }

    fun turnOff(deleteRemote: Boolean, onDone: ((Result<Unit>) -> Unit)? = null) {
        scope.launch {
            debounceJob?.cancel()
            val enabled = enabledBackendKinds()
            var remoteError: Exception? = null
            if (deleteRemote) {
                for (kind in enabled) {
                    val backend = resolveBackend(kind) ?: continue
                    runCatching {
                        withBackend(backend) { SyncVaultStorage(it).deleteAllVaultData() }
                    }.onFailure { if (it is Exception) remoteError = it }
                }
            }
            val currentKind = _uiState.value.backendKind
            keyVault.clear()
            if (SyncBackendKind.WEBDAV in enabled || currentKind == SyncBackendKind.WEBDAV) {
                onClearOnlineCredentials()
            }
            placesDb.syncEnabled = false
            placesDb.syncVaultId = null
            placesDb.clearAllSyncMetadata()
            prefs.edit()
                .clear()
                .putBoolean(KEY_DUAL_MIGRATED, true)
                .putString(KEY_BACKEND_KIND, currentKind.name)
                .apply()
            initialized = false
            refreshSchedule()
            _uiState.value = readInitialState()
            val err = remoteError
            if (err != null) {
                onDone?.invoke(Result.failure(err))
            } else {
                onDone?.invoke(Result.success(Unit))
            }
        }
    }

    private suspend fun runSyncInternal(
        isInitialJoin: Boolean = false,
        onlyKind: SyncBackendKind? = null,
        includeOwnDeviceOnPull: Boolean = false,
        onDone: (() -> Unit)? = null,
    ) {
        synchronized(rerunLock) {
            if (isSyncRunning) {
                rerunRequested = true
                rerunOnlyKind = when {
                    rerunOnlyKind == null || onlyKind == null -> null
                    rerunOnlyKind == onlyKind -> onlyKind
                    else -> null
                }
                if (onDone != null) pendingDoneCallbacks.add(onDone)
                return
            }
            isSyncRunning = true
            if (onDone != null) pendingDoneCallbacks.add(onDone)
        }
        if (!mutex.tryLock()) {
            val toFire: List<() -> Unit>
            synchronized(rerunLock) {
                rerunRequested = true
                isSyncRunning = false
                toFire = pendingDoneCallbacks.toList()
                pendingDoneCallbacks.clear()
            }
            toFire.forEach { it() }
            return
        }

        var activeOnlyKind = onlyKind
        var activeInitialJoin = isInitialJoin
        while (true) {
            val targets = if (activeOnlyKind != null) {
                listOf(activeOnlyKind).filter { prefs.getBoolean(bKey(it, "enabled"), false) }
            } else {
                enabledBackendKinds()
            }
            if (targets.isEmpty()) break

            val loaded = keyVault.loadMasterKey()
            if (loaded.status != KeyVaultLoadResult.OK || loaded.masterKey == null || loaded.vaultId.isNullOrBlank()) {
                for (kind in targets) {
                    setBackendUiStatus(
                        kind,
                        SyncStatusKind.NEEDS_PASSPHRASE,
                        errorMessage = "Enter your sync passphrase to resume.",
                    )
                }
                _uiState.value = deriveUiState()
                break
            }

            runSyncCycle(targets, loaded.vaultId, loaded.masterKey, activeInitialJoin, includeOwnDeviceOnPull && activeInitialJoin)

            val next = synchronized(rerunLock) {
                if (rerunRequested) {
                    rerunRequested = false
                    val k = rerunOnlyKind
                    rerunOnlyKind = null
                    k to true
                } else {
                    null
                }
            } ?: break
            activeOnlyKind = next.first
            activeInitialJoin = false
        }

        val toFire: List<() -> Unit>
        synchronized(rerunLock) {
            isSyncRunning = false
            rerunRequested = false
            rerunOnlyKind = null
            toFire = pendingDoneCallbacks.toList()
            pendingDoneCallbacks.clear()
        }
        mutex.unlock()
        toFire.forEach { it() }
    }

    private suspend fun runSyncCycle(
        targets: List<SyncBackendKind>,
        vaultId: String,
        masterKey: ByteArray,
        isInitialJoin: Boolean,
        includeOwnDeviceOnPull: Boolean = false,
    ) {
        val pullOutcomes = ArrayList<BackendPullOutcome>()
        try {
            val now = nowMs()
            var devId = deviceId()
            val myInstallId = installId()
            val localDeviceIdHash = computeLocalDeviceIdHash(vaultId, masterKey)
            var cloneReregistered = false
            var maxObservedOwnSeq = 0L

            _uiState.value = deriveUiState(syncing = true, syncingKinds = targets.toSet())

            // Phase 1: Pull independently from every targeted enabled backend.
            for (kind in targets) {
                val backend = resolveBackend(kind)
                if (backend == null) {
                    setBackendUiStatus(
                        kind,
                        SyncStatusKind.FOLDER_ACCESS_LOST,
                        errorMessage = if (kind == SyncBackendKind.WEBDAV) "Reconnect WebDAV." else "Choose a sync folder again.",
                    )
                    continue
                }
                if (backend.requiresNetwork && !hasNetwork()) {
                    (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                    setBackendUiStatus(
                        kind,
                        SyncStatusKind.READY,
                        statusMessage = "Offline — will sync when connected",
                    )
                    continue
                }

                var keptOpen = false
                try {
                    // Wake remote providers that hibernate or sleep between syncs (no-op for local folders).
                    backend.ping()
                    val storage = SyncVaultStorage(backend)
                    var remoteMeta = storage.readVaultMeta()
                    if (remoteMeta == null) {
                        setBackendUiStatus(
                            kind,
                            SyncStatusKind.ERROR,
                            errorMessage = "Sync vault was removed from ${kind.displayName()}.",
                        )
                        continue
                    }

                    // Finish any deferred passphrase rotation on this backend before verifying.
                    val pendingMetaRaw = prefs.getString(bKey(kind, "pending_meta_json"), null)
                    val pendingMeta = pendingMetaRaw?.let { runCatching { VaultMeta.fromJson(JSONObject(it)) }.getOrNull() }
                    var hadPendingMeta = false
                    if (pendingMeta != null && pendingMeta.vaultId == vaultId) {
                        if (remoteMeta.vaultId == vaultId && !SyncCrypto.verifyMasterKey(remoteMeta, masterKey)) {
                            if (pendingMeta.createdAtMs >= remoteMeta.createdAtMs) {
                                storage.replaceVaultMetaAtomic(pendingMeta)
                                remoteMeta = pendingMeta
                                prefs.edit()
                                    .remove(bKey(kind, "pending_meta_json"))
                                    .remove(bKey(kind, "peer_cursors"))
                                    .apply()
                                hadPendingMeta = true
                            } else {
                                prefs.edit().remove(bKey(kind, "pending_meta_json")).apply()
                            }
                        } else if (SyncCrypto.verifyMasterKey(remoteMeta, masterKey)) {
                            prefs.edit().remove(bKey(kind, "pending_meta_json")).apply()
                        }
                    }

                    if (remoteMeta.vaultId != vaultId || !SyncCrypto.verifyMasterKey(remoteMeta, masterKey)) {
                        setBackendUiStatus(
                            kind,
                            SyncStatusKind.NEEDS_PASSPHRASE,
                            errorMessage = "Passphrase changed on another device. Enter the new passphrase to resume.",
                        )
                        refreshSchedule()
                        continue
                    }

                    prefs.edit().putString(KEY_CURRENT_VAULT_META_JSON, remoteMeta.toJson().toString()).apply()

                    // Clone safety: if our deviceId was claimed by a newer installId, re-register as new without losing data.
                    val ownRemote = storage.readDeviceManifest(vaultId, masterKey, devId)
                    val localLastSync = prefs.getLong(bKey(kind, "last_sync_ms"), 0L)
                    if (!cloneReregistered &&
                        ownRemote != null &&
                        !ownRemote.installId.isNullOrBlank() &&
                        ownRemote.installId != myInstallId &&
                        ownRemote.updatedAtMs >= localLastSync
                    ) {
                        val newDevId = UUID.randomUUID().toString()
                        val resetEditor = prefs.edit().putString(KEY_DEVICE_ID, newDevId)
                        for (k in SyncBackendKind.entries) {
                            resetEditor.putLong(bKey(k, "local_seq"), 0L)
                            resetEditor.remove(bKey(k, "peer_cursors"))
                        }
                        resetEditor.apply()
                        clock = HybridLogicalClock(newDevId, nowMs)
                        devId = newDevId
                        cloneReregistered = true
                        maxObservedOwnSeq = 0L
                        _uiState.value = _uiState.value.copy(
                            noticeMessage = "This install was re-registered as a new device to avoid conflicts.",
                        )
                    } else if (!cloneReregistered) {
                        maxObservedOwnSeq = maxOf(maxObservedOwnSeq, storage.highestSeqForDevice(devId))
                    }

                    val lastSyncMs = prefs.getLong(bKey(kind, "last_sync_ms"), 0L)
                    val isStale = DualSyncPolicy.isStale(lastSyncMs, now) ||
                        prefs.getBoolean(bKey(kind, "stale_pull_first"), false)
                    val cursors = loadPeerCursors(kind).toMutableMap()
                    val skipIdOnPull = if (includeOwnDeviceOnPull) "" else devId
                    val peerResults = storage.readPeers(vaultId, masterKey, skipIdOnPull, if (includeOwnDeviceOnPull) emptyMap() else cursors)

                    var rollback = false
                    var corrupt = false
                    var partial = false
                    for (peer in peerResults) {
                        when (peer.status) {
                            PeerReadStatus.OK -> {
                                val data = peer.data ?: continue
                                if (peer.deviceId != devId) {
                                    cursors[peer.deviceId] = PeerCursor(data.seq, data.manifestSha256)
                                }
                            }
                            PeerReadStatus.ROLLBACK_DETECTED -> rollback = true
                            PeerReadStatus.CORRUPT_SKIPPED -> corrupt = true
                            PeerReadStatus.STILL_SYNCING, PeerReadStatus.PARTIAL_RETRY_LATER -> partial = true
                            PeerReadStatus.UNCHANGED_SKIPPED -> Unit
                        }
                    }
                    pullOutcomes.add(
                        BackendPullOutcome(
                            kind = kind,
                            backend = backend,
                            storage = storage,
                            peers = peerResults,
                            updatedCursors = cursors,
                            rollbackDetected = rollback,
                            corruptSkipped = corrupt,
                            partialOrStillSyncing = partial,
                            wasStale = isStale,
                            hadPendingMeta = hadPendingMeta,
                        ),
                    )
                    keptOpen = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SyncStorageException.PermissionLost) {
                    setBackendUiStatus(kind, SyncStatusKind.FOLDER_ACCESS_LOST, errorMessage = e.message)
                } catch (e: SyncStorageException.StillSyncing) {
                    setBackendUiStatus(kind, SyncStatusKind.STILL_SYNCING, errorMessage = e.message)
                } catch (e: Exception) {
                    setBackendUiStatus(kind, SyncStatusKind.ERROR, errorMessage = e.message ?: "Sync failed")
                } finally {
                    if (!keptOpen) {
                        (backend as? AutoCloseable)?.let { runCatching { it.close() } }
                    }
                }
            }

            if (pullOutcomes.isEmpty()) {
                _uiState.value = deriveUiState()
                return
            }

            // Phase 2: Merge ONCE across all pulled backends (dedup Send-to-device globally).
            val cachedPeers = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null))
                .associateBy { it.deviceId }
                .toMutableMap()
            val seenInboxIds = loadSeenInboxIds().toMutableSet()
            val allPeerResults = pullOutcomes.flatMap { it.peers }
            val (remoteSnapshots, incomingNew) = DualSyncPolicy.collectPeerData(
                peerResults = allPeerResults,
                ownDeviceId = devId,
                nowMs = now,
                seenInboxIds = seenInboxIds,
            )
            for (peer in allPeerResults) {
                if (peer.status != PeerReadStatus.OK || peer.deviceId == devId) continue
                val data = peer.data ?: continue
                val existing = cachedPeers[peer.deviceId]
                if (existing == null || data.device.lastSeenMs >= existing.lastSeenMs) {
                    cachedPeers[peer.deviceId] = SyncRemoteDevice(
                        deviceId = peer.deviceId,
                        name = data.device.deviceName,
                        lastSeenMs = data.device.lastSeenMs,
                        openTabs = data.openTabs,
                    )
                }
            }
            cachedPeers.entries.removeAll { (_, d) -> now - d.lastSeenMs > SyncConstants.DEVICE_RETENTION_MS }
            val newInbox = ArrayList<SyncSentTab>(_uiState.value.incomingTabs).apply { addAll(incomingNew) }

            val st = _uiState.value
            val localSnapshot = captureLocalSnapshot(vaultId, st, now)
            val rawMergeState = loadMergeState()
            val effectiveMergeState = if (pullOutcomes.any { it.wasStale }) {
                val oldestStale = pullOutcomes
                    .filter { it.wasStale }
                    .mapNotNull { outcome -> prefs.getLong(bKey(outcome.kind, "last_sync_ms"), 0L).takeIf { it > 0L } }
                    .minOrNull() ?: rawMergeState.lastSyncEpochMs
                rawMergeState.copy(hasEverSynced = true, lastSyncEpochMs = oldestStale)
            } else {
                rawMergeState
            }
            val mergeResult = SyncMergeEngine.mergeAll(localSnapshot, remoteSnapshots, effectiveMergeState, now)
            val merged = mergeResult.merged

            val (restoredBm, restoredSc, restoredHist) = applyMergedToLocal(merged, st, now)

            // Phase 3: Push independently to every backend that pulled cleanly.
            var anyPushed = false
            for (outcome in pullOutcomes) {
                try {
                    if (outcome.wasStale && outcome.partialOrStillSyncing) {
                        // Do not clear stale flag or overwrite peer state until a clean pull finishes.
                        prefs.edit().putBoolean(bKey(outcome.kind, "stale_pull_first"), true).apply()
                        setBackendUiStatus(
                            outcome.kind,
                            SyncStatusKind.STILL_SYNCING,
                            statusMessage = "Waiting for full pull before pushing",
                        )
                        continue
                    }
                    val localSeq = prefs.getLong(bKey(outcome.kind, "local_seq"), 0L)
                    val nextSeq = maxOf(localSeq, maxObservedOwnSeq) + 1L
                    val allowedExtensions = runCatching { extensionsProvider() }.getOrDefault(emptyList())
                        .filter { SyncAmoPolicy.isAllowedAmoListingUrl(it.amoListingUrl) }
                        .take(SyncConstants.MAX_EXTENSIONS)
                    outcome.storage.writeDeviceCommit(
                        vaultId = vaultId,
                        masterKey = masterKey,
                        deviceId = devId,
                        deviceName = st.deviceName,
                        seq = nextSeq,
                        nowMs = now,
                        snapshot = merged,
                        includeHistory = st.syncHistory,
                        includeTabs = st.syncOpenTabs,
                        deviceIdHash = localDeviceIdHash,
                        installId = myInstallId,
                        syncToggles = currentSyncToggles(st),
                        extensions = allowedExtensions,
                    )
                    val bBuilder = backupSnapshotBuilder
                    if (bBuilder != null && !suppressBackupOverwrite) {
                        val localBackup = runCatching {
                            bBuilder(vaultId, devId, now, currentSyncToggles(st))
                        }.getOrNull()
                        if (localBackup != null) {
                            val hasBackedUpBefore = prefs.getLong(KEY_LAST_BACKUP_MS, 0L) > 0L
                            val safeToWrite = if (hasBackedUpBefore) {
                                true
                            } else {
                                val existingRemote = outcome.storage.readDeviceBackup(vaultId, masterKey, devId)
                                !DeviceBackupSnapshot.wouldClobberBackup(existingRemote, localBackup)
                            }
                            if (safeToWrite) {
                                runCatching {
                                    outcome.storage.writeDeviceBackup(vaultId, masterKey, localBackup)
                                    prefs.edit().putLong(KEY_LAST_BACKUP_MS, now).apply()
                                }
                            }
                        }
                    }
                    savePeerCursors(outcome.kind, outcome.updatedCursors)
                    prefs.edit()
                        .putLong(bKey(outcome.kind, "local_seq"), nextSeq)
                        .putLong(bKey(outcome.kind, "last_sync_ms"), now)
                        .putBoolean(bKey(outcome.kind, "pending_changes"), false)
                        .putBoolean(bKey(outcome.kind, "stale_pull_first"), false)
                        .apply()
                    val statusMsg = when {
                        outcome.rollbackDetected -> "Synced (peer rollback ignored)"
                        outcome.corruptSkipped -> "Synced (corrupt peer skipped)"
                        outcome.partialOrStillSyncing -> "Synced (peer still uploading)"
                        mergeResult.massDeletionGuardedCategories.isNotEmpty() ->
                            "Synced (large local deletion skipped for safety)"
                        outcome.hadPendingMeta -> "Synced & passphrase updated"
                        else -> "Up to date"
                    }
                    setBackendUiStatus(outcome.kind, SyncStatusKind.READY, statusMessage = statusMsg)
                    anyPushed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SyncStorageException.PermissionLost) {
                    setBackendUiStatus(outcome.kind, SyncStatusKind.FOLDER_ACCESS_LOST, errorMessage = e.message)
                } catch (e: SyncStorageException.StillSyncing) {
                    setBackendUiStatus(outcome.kind, SyncStatusKind.STILL_SYNCING, errorMessage = e.message)
                } catch (e: Exception) {
                    setBackendUiStatus(outcome.kind, SyncStatusKind.ERROR, errorMessage = e.message ?: "Sync failed")
                }
            }

            if (anyPushed) {
                saveMergeState(mergeResult.nextState)
                saveCachedDevices(cachedPeers.values.toList())
                saveInbox(newInbox)
                saveSeenInboxIds(seenInboxIds)
                prefs.edit()
                    .putLong(KEY_LAST_SYNC_MS, now)
                    .putString(KEY_LAST_HLC, clock.tick().encode())
                    .apply()
            }

            val restoreSummary = formatRestoreSummary(
                isInitialJoin = isInitialJoin,
                bookmarks = restoredBm,
                shortcuts = restoredSc,
                history = restoredHist,
            )
            if (restoreSummary != null && (restoredBm > 0 || restoredSc > 0 || restoredHist > 0)) {
                onRestoreSummary(restoreSummary)
            }
            _uiState.value = deriveUiState(
                overrideStatusMessage = when {
                    restoreSummary != null && anyPushed -> restoreSummary
                    mergeResult.massDeletionGuardedCategories.isNotEmpty() && anyPushed ->
                        "Synced (large local deletion skipped for safety)"
                    else -> null
                },
            )
        } finally {
            for (outcome in pullOutcomes) {
                (outcome.backend as? AutoCloseable)?.let { runCatching { it.close() } }
            }
        }
    }

    private fun captureLocalSnapshot(vaultId: String, st: SyncUiState, now: Long): SyncLocalSnapshot {
        val fallbackHlc = clock.current()
        val localSettings = if (st.syncSettings) {
            SyncSettingsPolicy.extractChangedSettings(settingsStore.state.value, loadSettingClocks())
        } else {
            emptyMap()
        }
        return SyncLocalSnapshot(
            folders = if (st.syncBookmarks) placesDb.listFoldersForSync(fallbackHlc) else emptyList(),
            bookmarks = if (st.syncBookmarks) placesDb.listBookmarksForSync(vaultId, fallbackHlc) else emptyList(),
            shortcuts = if (st.syncShortcuts) placesDb.listShortcutsForSync(vaultId, fallbackHlc) else emptyList(),
            history = if (st.syncHistory) placesDb.listHistoryForSync(vaultId, fallbackHlc) else emptyList(),
            historyClears = if (st.syncHistory) placesDb.listHistoryClearsForSync(fallbackHlc) else emptyList(),
            settings = localSettings,
            openTabs = if (st.syncOpenTabs) openTabsProvider().take(SyncConstants.MAX_OPEN_TABS) else emptyList(),
            outbox = loadOutbox().filter { it.expiresAtMs > now },
        )
    }

    private fun applyMergedToLocal(merged: SyncLocalSnapshot, st: SyncUiState, now: Long): Triple<Int, Int, Int> {
        val beforeBmCount = if (st.syncBookmarks) placesDb.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size else 0
        val beforeScCount = if (st.syncShortcuts) placesDb.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID).size else 0
        val beforeHistCount = if (st.syncHistory) placesDb.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, Int.MAX_VALUE).size else 0

        val enabledLastSync = enabledBackendKinds().map { prefs.getLong(bKey(it, "last_sync_ms"), 0L) }
        val tombstoneCutoff = DualSyncPolicy.safeTombstoneCutoffMs(enabledLastSync, now)
        placesDb.applySyncedState(
            folders = if (st.syncBookmarks) merged.folders else null,
            bookmarks = if (st.syncBookmarks) merged.bookmarks else null,
            shortcuts = if (st.syncShortcuts) merged.shortcuts else null,
            history = if (st.syncHistory) merged.history else null,
            historyClears = if (st.syncHistory) merged.historyClears else null,
            tombstoneCutoffWallMs = tombstoneCutoff,
        )
        if (st.syncBookmarks || st.syncShortcuts || st.syncHistory) {
            onPlacesUpdated()
        }
        val restoredBm = if (st.syncBookmarks) (placesDb.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size - beforeBmCount).coerceAtLeast(0) else 0
        val restoredSc = if (st.syncShortcuts) (placesDb.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID).size - beforeScCount).coerceAtLeast(0) else 0
        val restoredHist = if (st.syncHistory) (placesDb.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, Int.MAX_VALUE).size - beforeHistCount).coerceAtLeast(0) else 0

        if (st.syncSettings && merged.settings.isNotEmpty()) {
            val updatedSettings = SyncSettingsPolicy.applyMergedSettings(settingsStore.state.value, merged.settings)
            if (updatedSettings != settingsStore.state.value) {
                settingsStore.applySyncedSettings(updatedSettings)
                onSettingsUpdated()
            }
            saveSettingClocks(merged.settings.mapValues { it.value.updatedAt })
        }
        return Triple(restoredBm, restoredSc, restoredHist)
    }

    private fun SyncBackendKind.displayName(): String = when (this) {
        SyncBackendKind.FOLDER -> "Folder"
        SyncBackendKind.WEBDAV -> "WebDAV"
    }

    private fun treeUri(): Uri? =
        prefs.getString(KEY_TREE_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    private fun loadPeerCursors(kind: SyncBackendKind): Map<String, PeerCursor> {
        val raw = prefs.getString(bKey(kind, "peer_cursors"), null) ?: return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, PeerCursor>()
        val it = obj.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = obj.optJSONObject(k) ?: continue
            val seq = v.optLong("seq", 0L)
            val sha = v.optString("sha", "")
            if (seq > 0L && sha.length == 64) out[k] = PeerCursor(seq, sha)
        }
        return out
    }

    private fun savePeerCursors(kind: SyncBackendKind, cursors: Map<String, PeerCursor>) {
        val obj = JSONObject()
        for ((k, v) in cursors) {
            obj.put(k, JSONObject().put("seq", v.lastSeq).put("sha", v.manifestSha256))
        }
        prefs.edit().putString(bKey(kind, "peer_cursors"), obj.toString()).apply()
    }

    private fun loadMergeState(): SyncMergeState {
        val raw = prefs.getString(KEY_MERGE_STATE, null) ?: return SyncMergeState()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return SyncMergeState()
        fun arrSet(key: String): Set<String> {
            val a = obj.optJSONArray(key) ?: return emptySet()
            return (0 until a.length()).mapNotNullTo(LinkedHashSet()) { a.optString(it).takeIf { s -> s.isNotEmpty() } }
        }
        return SyncMergeState(
            hasEverSynced = obj.optBoolean("ever", false),
            lastSyncEpochMs = obj.optLong("lastMs", 0L),
            lastSyncedBookmarkIds = arrSet("bm"),
            lastSyncedFolderIds = arrSet("fld"),
            lastSyncedShortcutIds = arrSet("sc"),
            lastSyncedHistoryUrls = arrSet("hist"),
        )
    }

    private fun saveMergeState(st: SyncMergeState) {
        val obj = JSONObject()
            .put("ever", st.hasEverSynced)
            .put("lastMs", st.lastSyncEpochMs)
            .put("bm", JSONArray(st.lastSyncedBookmarkIds.toList()))
            .put("fld", JSONArray(st.lastSyncedFolderIds.toList()))
            .put("sc", JSONArray(st.lastSyncedShortcutIds.toList()))
            .put("hist", JSONArray(st.lastSyncedHistoryUrls.toList()))
        prefs.edit().putString(KEY_MERGE_STATE, obj.toString()).apply()
    }

    private fun loadSettingClocks(): Map<String, HlcTimestamp> {
        val raw = prefs.getString(KEY_SETTING_CLOCKS, null) ?: return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, HlcTimestamp>()
        val it = obj.keys()
        while (it.hasNext()) {
            val k = it.next()
            val ts = HlcTimestamp.parse(obj.optString(k)) ?: continue
            out[k] = ts
        }
        return out
    }

    private fun saveSettingClocks(clocks: Map<String, HlcTimestamp>) {
        val obj = JSONObject()
        for ((k, v) in clocks) obj.put(k, v.encode())
        prefs.edit().putString(KEY_SETTING_CLOCKS, obj.toString()).apply()
    }

    private fun loadOutbox(): List<SyncSentTab> {
        val raw = prefs.getString(KEY_OUTBOX, null) ?: return emptyList()
        return SyncSerializer.decodeOutboxPayload(raw.toByteArray(Charsets.UTF_8)).orEmpty()
    }

    private fun saveOutbox(items: List<SyncSentTab>) {
        prefs.edit().putString(KEY_OUTBOX, SyncSerializer.encodeOutboxPayload(items).toString(Charsets.UTF_8)).apply()
    }

    private fun saveInbox(items: List<SyncSentTab>) {
        prefs.edit().putString(KEY_INCOMING_TABS, SyncSerializer.encodeOutboxPayload(items).toString(Charsets.UTF_8)).apply()
    }

    private fun parseInbox(raw: String?): List<SyncSentTab> {
        if (raw.isNullOrBlank()) return emptyList()
        return SyncSerializer.decodeOutboxPayload(raw.toByteArray(Charsets.UTF_8)).orEmpty()
    }

    private fun loadSeenInboxIds(): Set<String> =
        prefs.getStringSet(KEY_SEEN_INBOX_IDS, emptySet()).orEmpty()

    private fun saveSeenInboxIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_SEEN_INBOX_IDS, ids.toList().takeLast(500).toSet()).apply()
    }

    private fun encodeCachedDevicesJson(devices: List<SyncRemoteDevice>): String {
        val arr = JSONArray()
        for (d in devices) {
            val tabsArr = JSONArray()
            for (t in d.openTabs.take(SyncConstants.MAX_OPEN_TABS)) {
                tabsArr.put(JSONObject().put("u", t.url).put("t", t.title).put("a", t.lastActiveMs))
            }
            arr.put(
                JSONObject()
                    .put("id", d.deviceId)
                    .put("name", d.name)
                    .put("seen", d.lastSeenMs)
                    .put("tabs", tabsArr),
            )
        }
        return arr.toString()
    }

    private fun saveCachedDevices(devices: List<SyncRemoteDevice>) {
        prefs.edit().putString(KEY_DEVICES_CACHE, encodeCachedDevicesJson(devices)).apply()
    }

    private fun parseCachedDevices(raw: String?): List<SyncRemoteDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<SyncRemoteDevice>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            val name = o.optString("name", "")
            if (id.isBlank() || name.isBlank()) continue
            val tabsArr = o.optJSONArray("tabs") ?: JSONArray()
            val tabs = ArrayList<SyncOpenTab>(tabsArr.length())
            for (j in 0 until tabsArr.length()) {
                val to = tabsArr.optJSONObject(j) ?: continue
                val u = to.optString("u", "")
                if (SyncIds.isAllowedSyncUrl(u)) {
                    tabs.add(SyncOpenTab(u, to.optString("t", ""), to.optLong("a", 0L)))
                }
            }
            out.add(SyncRemoteDevice(id, name, o.optLong("seen", 0L), tabs))
        }
        return out
    }

    companion object {
        const val PREFS_NAME = "etched_sync"
        const val KEY_DUAL_MIGRATED = "sync_dual_migrated"
        const val KEY_ENABLED = "sync_enabled"
        const val KEY_BACKEND_KIND = "sync_backend"
        const val KEY_TREE_URI = "sync_tree_uri"
        const val KEY_FOLDER_NAME = "sync_folder_name"
        const val KEY_VAULT_ID = "sync_vault_id"
        const val KEY_CURRENT_VAULT_META_JSON = "sync_current_vault_meta_json"
        const val KEY_DEVICE_ID = "sync_device_id"
        const val KEY_INSTALL_ID = "sync_install_id"
        const val KEY_DEVICE_NAME = "sync_device_name"
        const val KEY_LAST_SYNC_MS = "sync_last_sync_ms"
        const val KEY_LAST_BACKUP_MS = "sync_last_backup_ms"
        const val KEY_HISTORY_BACKFILL_V1 = "sync_history_backfill_v1"
        const val KEY_LAST_HLC = "sync_last_hlc"
        const val KEY_LOCAL_SEQ = "sync_local_seq"
        const val KEY_PEER_CURSORS = "sync_peer_cursors"
        const val KEY_MERGE_STATE = "sync_merge_state"
        const val KEY_SETTING_CLOCKS = "sync_setting_clocks"
        const val KEY_DEVICES_CACHE = "sync_devices_cache"
        const val KEY_INCOMING_TABS = "sync_incoming_tabs"
        const val KEY_SEEN_INBOX_IDS = "sync_seen_inbox_ids"
        const val KEY_OUTBOX = "sync_outbox"
        const val KEY_SYNC_BOOKMARKS = "sync_bookmarks"
        const val KEY_SYNC_SHORTCUTS = "sync_shortcuts"
        const val KEY_SYNC_SETTINGS = "sync_settings"
        const val KEY_SYNC_HISTORY = "sync_history"
        const val KEY_SYNC_TABS = "sync_open_tabs"
        const val KEY_AUTO_SYNC = "sync_auto"
        const val KEY_BACKUP_MODE_MIGRATED = "backup_mode_v1_migrated"
        const val KEY_BACKUP_SCHEDULE = "backup_schedule"
        const val KEY_KEEP_LAST_N = "backup_keep_last_n"
        const val KEY_UPGRADE_NOTICE = "backup_upgrade_notice"
        const val DEFAULT_KEEP_LAST_N = 5

        private val DATA_COLLECTION_KEYS = setOf(
            KEY_SYNC_BOOKMARKS,
            KEY_SYNC_SHORTCUTS,
            KEY_SYNC_SETTINGS,
            KEY_SYNC_HISTORY,
            KEY_SYNC_TABS,
        )

        internal fun formatRestoreSummary(
            isInitialJoin: Boolean,
            bookmarks: Int,
            shortcuts: Int,
            history: Int,
        ): String? {
            if (!isInitialJoin && bookmarks <= 0 && shortcuts <= 0 && history <= 0) return null
            if (bookmarks == 0 && shortcuts == 0 && history == 0) {
                return if (isInitialJoin) "Restored 0 bookmarks" else null
            }
            val parts = ArrayList<String>(3)
            if (bookmarks > 0 || isInitialJoin) {
                parts.add("$bookmarks ${if (bookmarks == 1) "bookmark" else "bookmarks"}")
            }
            if (shortcuts > 0) {
                parts.add("$shortcuts ${if (shortcuts == 1) "shortcut" else "shortcuts"}")
            }
            if (history > 0) {
                parts.add("$history history")
            }
            return "Restored " + parts.joinToString(", ")
        }
    }
}

internal object BackupUpgradeMigration {
    fun migrate(prefs: SharedPreferences): Boolean {
        if (prefs.getBoolean(EtchedSyncManager.KEY_BACKUP_MODE_MIGRATED, false)) return false
        val hadEnabled = SyncBackendKind.entries.any {
            prefs.getBoolean("b_${it.name.lowercase()}_enabled", false)
        } || prefs.getBoolean(EtchedSyncManager.KEY_ENABLED, false)
        val editor = prefs.edit()
            .putBoolean(EtchedSyncManager.KEY_BACKUP_MODE_MIGRATED, true)
            .putBoolean(EtchedSyncManager.KEY_AUTO_SYNC, false)
        if (!prefs.contains(EtchedSyncManager.KEY_BACKUP_SCHEDULE)) {
            editor.putString(EtchedSyncManager.KEY_BACKUP_SCHEDULE, BackupSchedule.MANUAL.name)
        }
        if (!prefs.contains(EtchedSyncManager.KEY_KEEP_LAST_N)) {
            editor.putInt(EtchedSyncManager.KEY_KEEP_LAST_N, EtchedSyncManager.DEFAULT_KEEP_LAST_N)
        }
        for (kind in SyncBackendKind.entries) {
            val prefix = "b_${kind.name.lowercase()}_"
            editor.remove("${prefix}pending_changes")
            editor.remove("${prefix}stale_pull_first")
            if (prefs.getBoolean("${prefix}enabled", false)) {
                val lastMs = prefs.getLong("${prefix}last_sync_ms", 0L)
                if (lastMs > 0L && prefs.getLong(EtchedSyncManager.KEY_LAST_BACKUP_MS, 0L) == 0L) {
                    editor.putLong(EtchedSyncManager.KEY_LAST_BACKUP_MS, lastMs)
                }
                editor.putString("${prefix}status_msg", "Backup & restore ready")
            }
        }
        if (hadEnabled) {
            editor.putString(
                EtchedSyncManager.KEY_UPGRADE_NOTICE,
                "Local and WebDAV sync are now Backup & restore. Your folder, server, keys, and previous data were kept.",
            )
        }
        editor.apply()
        return true
    }
}
