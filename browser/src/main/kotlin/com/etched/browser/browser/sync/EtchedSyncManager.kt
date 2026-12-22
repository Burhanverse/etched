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
import kotlinx.coroutines.CoroutineScope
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
import java.util.UUID

enum class SyncBackendKind {
    FOLDER,
    WEBDAV,
}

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
)

/**
 * Coordinates Etched Sync lifecycle, triggers, single-flight execution, and local persistence.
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
    private val onRestoreSummary: (String) -> Unit = {},
    private val backendFactory: (Uri) -> SyncFolderBackend = { uri -> SafSyncFolderBackend(context, uri) },
    private val onlineBackendFactory: (() -> SyncFolderBackend?)? = null,
    private val hasNetwork: () -> Boolean = { true },
    private val onClearOnlineCredentials: () -> Unit = {},
    private val nowMs: () -> Long = System::currentTimeMillis,
    prefsName: String = PREFS_NAME,
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val clock = HybridLogicalClock(deviceId(), nowMs)

    @Volatile private var rerunRequested = false
    @Volatile private var debounceJob: Job? = null
    @Volatile private var initialized = false
    @Volatile private var dirtyLocalChanges = false

    private val _uiState = MutableStateFlow(readInitialState())
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    val isEnabledFast: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)

    fun deviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device"
        return "Etched on $model".take(SyncConstants.MAX_DEVICE_NAME_LEN)
    }

    private fun readInitialState(): SyncUiState {
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val kind = runCatching {
            SyncBackendKind.valueOf(prefs.getString(KEY_BACKEND_KIND, SyncBackendKind.FOLDER.name) ?: SyncBackendKind.FOLDER.name)
        }.getOrDefault(SyncBackendKind.FOLDER)
        return SyncUiState(
            enabled = enabled,
            backendKind = kind,
            status = if (enabled) SyncStatusKind.READY else SyncStatusKind.OFF,
            folderName = prefs.getString(KEY_FOLDER_NAME, null),
            deviceId = deviceId(),
            deviceName = prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            lastSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L),
            syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
            syncShortcuts = prefs.getBoolean(KEY_SYNC_SHORTCUTS, true),
            syncSettings = prefs.getBoolean(KEY_SYNC_SETTINGS, true),
            syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, false),
            syncOpenTabs = prefs.getBoolean(KEY_SYNC_TABS, false),
            autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
            devices = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null)),
            incomingTabs = parseInbox(prefs.getString(KEY_INCOMING_TABS, null)),
        )
    }

    fun initIfEnabled() {
        if (!isEnabledFast) {
            placesDb.syncEnabled = false
            placesDb.syncVaultId = null
            onSchedulePeriodic(false)
            return
        }
        if (initialized) return
        initialized = true
        val vaultId = prefs.getString(KEY_VAULT_ID, null)
        placesDb.syncEnabled = true
        placesDb.syncVaultId = vaultId
        placesDb.hlcProvider = { clock.tick().encode() }
        HlcTimestamp.parse(prefs.getString(KEY_LAST_HLC, null))?.let { clock.restore(it) }

        val keyLoad = keyVault.loadMasterKey()
        if (keyLoad.status == KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE) {
            _uiState.value = _uiState.value.copy(
                status = SyncStatusKind.NEEDS_PASSPHRASE,
                errorMessage = "Sync key was cleared after a restore. Enter your passphrase to resume.",
            )
            onSchedulePeriodic(false)
            return
        }
        onSchedulePeriodic(SyncTriggerPolicy.shouldSchedulePeriodic(true, _uiState.value.autoSync))
    }

    fun onAppStart() {
        if (!isEnabledFast) return
        initIfEnabled()
        val st = _uiState.value
        if (SyncTriggerPolicy.shouldSyncOnAppStart(
                configured = st.enabled && keyVault.hasStoredKey(),
                autoSync = st.autoSync,
                needsPassphrase = st.status == SyncStatusKind.NEEDS_PASSPHRASE,
                lastSyncMs = st.lastSyncMs,
                nowMs = nowMs(),
            )
        ) {
            syncNow()
        }
    }

    fun onAppBackground(clearOnExitEnabled: Boolean) {
        if (!isEnabledFast) return
        initIfEnabled()
        val st = _uiState.value
        val canSync = st.enabled && keyVault.hasStoredKey() && st.status != SyncStatusKind.NEEDS_PASSPHRASE
        if (!canSync || clearOnExitEnabled) return
        val scheduledDue = SyncTriggerPolicy.shouldSyncOnBackground(
            configured = true,
            autoSync = st.autoSync,
            needsPassphrase = false,
            clearOnExitEnabled = false,
            lastSyncMs = st.lastSyncMs,
            nowMs = nowMs(),
        )
        if (scheduledDue || (st.autoSync && dirtyLocalChanges)) {
            debounceJob?.cancel()
            syncNow()
        }
    }

    fun onLocalDataChanged() {
        if (!isEnabledFast) return
        dirtyLocalChanges = true
        if (!_uiState.value.autoSync) return
        scheduleDebouncedSync()
    }

    fun onUserSettingsChanged(changedKeys: Set<String>) {
        if (!isEnabledFast || !_uiState.value.syncSettings) return
        val map = loadSettingClocks().toMutableMap()
        val ts = clock.tick()
        var anyAllowed = false
        for (k in changedKeys) {
            if (SyncSettingsPolicy.isAllowedKey(k)) {
                map[k] = ts
                anyAllowed = true
            }
        }
        if (anyAllowed) {
            saveSettingClocks(map)
            dirtyLocalChanges = true
            if (_uiState.value.autoSync) {
                scheduleDebouncedSync()
            }
        }
    }

    private fun scheduleDebouncedSync() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(SyncTriggerPolicy.CHANGE_DEBOUNCE_MS)
            runSyncInternal()
        }
    }

    fun syncNow(onDone: (() -> Unit)? = null) {
        if (!isEnabledFast) {
            onDone?.invoke()
            return
        }
        initIfEnabled()
        scope.launch {
            runSyncInternal()
            onDone?.invoke()
        }
    }

    fun syncFromJob(onDone: () -> Unit) {
        if (!isEnabledFast) {
            onDone()
            return
        }
        initIfEnabled()
        scope.launch {
            if (_uiState.value.enabled && _uiState.value.autoSync && keyVault.hasStoredKey()) {
                runSyncInternal()
            }
            onDone()
        }
    }

    fun activeBackendKind(): SyncBackendKind = _uiState.value.backendKind

    fun setBackendKind(kind: SyncBackendKind) {
        if (_uiState.value.backendKind == kind) return
        if (_uiState.value.enabled) {
            // Switching backends never deletes remote data.
            turnOff(deleteRemote = false) {
                prefs.edit().putString(KEY_BACKEND_KIND, kind.name).apply()
                _uiState.value = _uiState.value.copy(backendKind = kind)
            }
        } else {
            prefs.edit().putString(KEY_BACKEND_KIND, kind.name).apply()
            _uiState.value = _uiState.value.copy(backendKind = kind)
        }
    }

    private fun resolveActiveBackend(): SyncFolderBackend? = when (_uiState.value.backendKind) {
        SyncBackendKind.FOLDER -> treeUri()?.let(backendFactory)
        SyncBackendKind.WEBDAV -> onlineBackendFactory?.invoke()
    }

    private inline fun <T> withBackend(backend: SyncFolderBackend, block: (SyncFolderBackend) -> T): T =
        try {
            block(backend)
        } finally {
            (backend as? AutoCloseable)?.let { runCatching { it.close() } }
        }

    fun completeOnlineSetup(
        passphrase: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        scope.launch {
            val check = SyncCrypto.evaluatePassphrase(passphrase.toCharArray())
            if (!check.valid) {
                onResult(Result.failure(IllegalArgumentException(check.hint)))
                return@launch
            }
            if (!hasNetwork()) {
                onResult(Result.failure(IllegalStateException("No internet connection. Connect and try again.")))
                return@launch
            }
            val backend = onlineBackendFactory?.invoke()
            if (backend == null) {
                onResult(Result.failure(IllegalStateException("Test your WebDAV connection first.")))
                return@launch
            }
            try {
                withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    val existedBefore = storage.resolution().hasExistingVault
                    val folderName = b.folderDisplayName() ?: "WebDAV"
                    val opened = storage.openOrCreateVault(passphrase.toCharArray(), nowMs())
                    if (opened == null) {
                        onResult(Result.failure(IllegalArgumentException("Incorrect passphrase for this sync vault.")))
                        return@launch
                    }
                    val (meta, masterKey) = opened
                    keyVault.saveMasterKey(meta.vaultId, masterKey)
                    placesDb.rekeySyncIdsForVault(meta.vaultId)
                    placesDb.syncEnabled = true
                    placesDb.syncVaultId = meta.vaultId
                    placesDb.hlcProvider = { clock.tick().encode() }
                    prefs.edit()
                        .putBoolean(KEY_ENABLED, true)
                        .putString(KEY_BACKEND_KIND, SyncBackendKind.WEBDAV.name)
                        .putString(KEY_FOLDER_NAME, folderName)
                        .putString(KEY_VAULT_ID, meta.vaultId)
                        .remove(KEY_PEER_CURSORS)
                        .apply()
                    initialized = true
                    _uiState.value = _uiState.value.copy(
                        enabled = true,
                        backendKind = SyncBackendKind.WEBDAV,
                        status = SyncStatusKind.READY,
                        folderName = folderName,
                        errorMessage = null,
                        statusMessage = if (existedBefore) "Restoring sync data…" else "Sync enabled",
                    )
                    onSchedulePeriodic(SyncTriggerPolicy.shouldSchedulePeriodic(true, _uiState.value.autoSync))
                }
                runSyncInternal(isInitialJoin = true)
                onResult(Result.success(Unit))
            } catch (e: SyncStorageException) {
                onResult(Result.failure(e))
            } catch (_: Exception) {
                onResult(Result.failure(IllegalStateException("Couldn't set up WebDAV Sync.")))
            }
        }
    }

    fun inspectFolder(treeUri: Uri, onResult: (SyncFolderInspectResult) -> Unit) {
        scope.launch {
            val res = try {
                val backend = backendFactory(treeUri)
                val name = backend.folderDisplayName() ?: "Sync folder"
                val resolved = SyncVaultStorage.resolveFolder(backend)
                SyncFolderInspectResult(
                    folderName = name,
                    hasExistingVault = resolved.hasExistingVault,
                    stillSyncing = resolved.stillSyncing,
                    error = resolved.error,
                )
            } catch (e: SyncStorageException) {
                SyncFolderInspectResult("Sync folder", hasExistingVault = false, error = e.message)
            } catch (_: Exception) {
                SyncFolderInspectResult("Sync folder", hasExistingVault = false, error = "Couldn't inspect the selected folder.")
            }
            onResult(res)
        }
    }

    fun completeSetup(
        treeUri: Uri,
        passphrase: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        scope.launch {
            val check = SyncCrypto.evaluatePassphrase(passphrase.toCharArray())
            if (!check.valid) {
                onResult(Result.failure(IllegalArgumentException(check.hint)))
                return@launch
            }
            try {
                val backend = backendFactory(treeUri)
                val storage = SyncVaultStorage(backend)
                val existedBefore = storage.resolution().hasExistingVault
                val folderName = backend.folderDisplayName() ?: "Sync folder"
                val opened = storage.openOrCreateVault(passphrase.toCharArray(), nowMs())
                if (opened == null) {
                    onResult(Result.failure(IllegalArgumentException("Incorrect passphrase for this sync vault.")))
                    return@launch
                }
                val (meta, masterKey) = opened
                keyVault.saveMasterKey(meta.vaultId, masterKey)
                placesDb.rekeySyncIdsForVault(meta.vaultId)
                placesDb.syncEnabled = true
                placesDb.syncVaultId = meta.vaultId
                placesDb.hlcProvider = { clock.tick().encode() }
                prefs.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putString(KEY_TREE_URI, treeUri.toString())
                    .putString(KEY_FOLDER_NAME, folderName)
                    .putString(KEY_VAULT_ID, meta.vaultId)
                    .remove(KEY_PEER_CURSORS)
                    .apply()
                initialized = true
                _uiState.value = _uiState.value.copy(
                    enabled = true,
                    status = SyncStatusKind.READY,
                    folderName = folderName,
                    errorMessage = null,
                    statusMessage = if (existedBefore) "Restoring sync data…" else "Sync enabled",
                )
                onSchedulePeriodic(SyncTriggerPolicy.shouldSchedulePeriodic(true, _uiState.value.autoSync))
                runSyncInternal(isInitialJoin = existedBefore)
                onResult(Result.success(Unit))
            } catch (e: SyncStorageException) {
                onResult(Result.failure(e))
            } catch (e: Exception) {
                onResult(Result.failure(IllegalStateException("Couldn't set up Sync.")))
            }
        }
    }

    fun unlockWithPassphrase(passphrase: String, onResult: (Result<Unit>) -> Unit) {
        scope.launch {
            val backend = resolveActiveBackend()
            if (backend == null) {
                val hint = if (_uiState.value.backendKind == SyncBackendKind.WEBDAV) {
                    "Configure WebDAV first."
                } else {
                    "Choose a sync folder first."
                }
                onResult(Result.failure(IllegalStateException(hint)))
                return@launch
            }
            try {
                val verified = withBackend(backend) { b ->
                    SyncVaultStorage(b).verifyExistingVault(passphrase.toCharArray())
                }
                if (verified == null) {
                    onResult(Result.failure(IllegalArgumentException("Incorrect passphrase.")))
                    return@launch
                }
                val (meta, masterKey) = verified
                val prevVaultId = prefs.getString(KEY_VAULT_ID, null)
                keyVault.saveMasterKey(meta.vaultId, masterKey)
                if (prevVaultId != meta.vaultId) {
                    placesDb.rekeySyncIdsForVault(meta.vaultId)
                }
                prefs.edit()
                    .putString(KEY_VAULT_ID, meta.vaultId)
                    .remove(KEY_PEER_CURSORS)
                    .apply()
                placesDb.syncEnabled = true
                placesDb.syncVaultId = meta.vaultId
                _uiState.value = _uiState.value.copy(
                    status = SyncStatusKind.READY,
                    errorMessage = null,
                    statusMessage = "Passphrase verified",
                )
                onSchedulePeriodic(SyncTriggerPolicy.shouldSchedulePeriodic(true, _uiState.value.autoSync))
                runSyncInternal()
                onResult(Result.success(Unit))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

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
                val backend = resolveActiveBackend()
                    ?: throw IllegalStateException(
                        if (_uiState.value.backendKind == SyncBackendKind.WEBDAV) {
                            "Configure WebDAV first."
                        } else {
                            "Choose a sync folder first."
                        },
                    )
                withBackend(backend) { b ->
                    val storage = SyncVaultStorage(b)
                    val verified = storage.verifyExistingVault(oldPass.toCharArray())
                        ?: throw IllegalArgumentException("Current passphrase is incorrect.")
                    val oldMeta = verified.first
                    val (newMeta, newKey) = SyncCrypto.createVaultMeta(newPass.toCharArray(), oldMeta.vaultId, nowMs())
                    storage.replaceVaultMetaAtomic(newMeta)
                    keyVault.saveMasterKey(newMeta.vaultId, newKey)
                    prefs.edit().remove(KEY_PEER_CURSORS).apply()
                    _uiState.value = _uiState.value.copy(
                        status = SyncStatusKind.READY,
                        errorMessage = null,
                        statusMessage = "Passphrase updated. Enter the new passphrase on your other devices.",
                    )
                }
                onResult(Result.success(Unit))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            } finally {
                mutex.unlock()
            }
            if (_uiState.value.enabled) runSyncInternal()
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
            // Force peers to be re-read so previously skipped collections (e.g. history) restore immediately.
            editor.remove(KEY_PEER_CURSORS)
        }
        editor.apply()
        _uiState.value = _uiState.value.copy(
            syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
            syncShortcuts = prefs.getBoolean(KEY_SYNC_SHORTCUTS, true),
            syncSettings = prefs.getBoolean(KEY_SYNC_SETTINGS, true),
            syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, false),
            syncOpenTabs = prefs.getBoolean(KEY_SYNC_TABS, false),
            autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
        )
        if (key == KEY_AUTO_SYNC) {
            onSchedulePeriodic(SyncTriggerPolicy.shouldSchedulePeriodic(_uiState.value.enabled, value))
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

    fun turnOff(deleteRemote: Boolean, onDone: ((Result<Unit>) -> Unit)? = null) {
        scope.launch {
            debounceJob?.cancel()
            val activeBackend = if (deleteRemote) resolveActiveBackend() else null
            var remoteError: Exception? = null
            if (deleteRemote && activeBackend != null) {
                runCatching {
                    withBackend(activeBackend) { b -> SyncVaultStorage(b).deleteAllVaultData() }
                }.onFailure { if (it is Exception) remoteError = it }
            }
            val currentKind = _uiState.value.backendKind
            keyVault.clear()
            if (currentKind == SyncBackendKind.WEBDAV) {
                onClearOnlineCredentials()
            }
            placesDb.syncEnabled = false
            placesDb.syncVaultId = null
            placesDb.clearAllSyncMetadata()
            prefs.edit().clear().putString(KEY_BACKEND_KIND, currentKind.name).apply()
            initialized = false
            onSchedulePeriodic(false)
            _uiState.value = readInitialState()
            if (remoteError != null) {
                onDone?.invoke(Result.failure(remoteError))
            } else {
                onDone?.invoke(Result.success(Unit))
            }
        }
    }

    private suspend fun runSyncInternal(isInitialJoin: Boolean = false) {
        if (!mutex.tryLock()) {
            rerunRequested = true
            return
        }
        val activeBackend = resolveActiveBackend()
        if (activeBackend == null) {
            mutex.unlock()
            return
        }
        try {
            if (activeBackend.requiresNetwork && !hasNetwork()) {
                _uiState.value = _uiState.value.copy(
                    syncing = false,
                    status = SyncStatusKind.READY,
                    statusMessage = "Offline — will sync when connected",
                    errorMessage = null,
                )
                return
            }
            val loaded = keyVault.loadMasterKey()
            if (loaded.status != KeyVaultLoadResult.OK || loaded.masterKey == null || loaded.vaultId.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    syncing = false,
                    status = SyncStatusKind.NEEDS_PASSPHRASE,
                    errorMessage = "Enter your sync passphrase to resume.",
                )
                return
            }
            _uiState.value = _uiState.value.copy(
                syncing = true,
                status = SyncStatusKind.SYNCING,
                errorMessage = null,
            )

            val now = nowMs()
            val vaultId = loaded.vaultId
            val masterKey = loaded.masterKey
            val storage = SyncVaultStorage(activeBackend)
            val remoteMeta = storage.readVaultMeta()
            if (remoteMeta == null) {
                _uiState.value = _uiState.value.copy(
                    syncing = false,
                    status = SyncStatusKind.ERROR,
                    errorMessage = "Sync vault was removed from this folder. Turn Sync off or choose another folder.",
                )
                return
            }
            if (remoteMeta.vaultId != vaultId || !SyncCrypto.verifyMasterKey(remoteMeta, masterKey)) {
                _uiState.value = _uiState.value.copy(
                    syncing = false,
                    status = SyncStatusKind.NEEDS_PASSPHRASE,
                    errorMessage = "Passphrase changed on another device. Enter the new passphrase to resume.",
                )
                onSchedulePeriodic(false)
                return
            }
            val devId = deviceId()
            val cursors = loadPeerCursors().toMutableMap()
            val peerResults = storage.readPeers(vaultId, masterKey, devId, cursors)

            val cachedPeers = parseCachedDevices(prefs.getString(KEY_DEVICES_CACHE, null)).associateBy { it.deviceId }.toMutableMap()
            val remoteSnapshots = ArrayList<SyncLocalSnapshot>()
            val seenInboxIds = loadSeenInboxIds().toMutableSet()
            val newInbox = ArrayList<SyncSentTab>(_uiState.value.incomingTabs)

            for (peer in peerResults) {
                when (peer.status) {
                    PeerReadStatus.OK -> {
                        val data = peer.data ?: continue
                        remoteSnapshots.add(data.snapshot)
                        cursors[peer.deviceId] = PeerCursor(data.seq, data.manifestSha256)
                        cachedPeers[peer.deviceId] = SyncRemoteDevice(
                            deviceId = peer.deviceId,
                            name = data.device.deviceName,
                            lastSeenMs = data.device.lastSeenMs,
                            openTabs = data.openTabs,
                        )
                        for (sent in data.incomingSentTabs) {
                            if (sent.targetDeviceId == devId &&
                                sent.expiresAtMs > now &&
                                sent.id !in seenInboxIds
                            ) {
                                seenInboxIds.add(sent.id)
                                newInbox.add(sent)
                            }
                        }
                    }
                    PeerReadStatus.UNCHANGED_SKIPPED -> Unit
                    PeerReadStatus.STILL_SYNCING,
                    PeerReadStatus.PARTIAL_RETRY_LATER,
                    -> Unit
                    PeerReadStatus.ROLLBACK_DETECTED,
                    PeerReadStatus.CORRUPT_SKIPPED,
                    -> Unit
                }
            }
            cachedPeers.entries.removeAll { (_, d) -> now - d.lastSeenMs > SyncConstants.DEVICE_RETENTION_MS }

            val st = _uiState.value
            val fallbackHlc = clock.current()
            val localSettings = if (st.syncSettings) {
                SyncSettingsPolicy.extractChangedSettings(settingsStore.state.value, loadSettingClocks())
            } else {
                emptyMap()
            }
            val localSnapshot = SyncLocalSnapshot(
                folders = if (st.syncBookmarks) placesDb.listFoldersForSync(fallbackHlc) else emptyList(),
                bookmarks = if (st.syncBookmarks) placesDb.listBookmarksForSync(vaultId, fallbackHlc) else emptyList(),
                shortcuts = if (st.syncShortcuts) placesDb.listShortcutsForSync(vaultId, fallbackHlc) else emptyList(),
                history = if (st.syncHistory) placesDb.listHistoryForSync(vaultId, fallbackHlc) else emptyList(),
                historyClears = if (st.syncHistory) placesDb.listHistoryClearsForSync(fallbackHlc) else emptyList(),
                settings = localSettings,
                openTabs = if (st.syncOpenTabs) openTabsProvider().take(SyncConstants.MAX_OPEN_TABS) else emptyList(),
                outbox = loadOutbox().filter { it.expiresAtMs > now },
            )

            val mergeState = loadMergeState()
            val mergeResult = SyncMergeEngine.mergeAll(localSnapshot, remoteSnapshots, mergeState, now)
            val merged = mergeResult.merged

            val beforeBmCount = if (st.syncBookmarks) placesDb.listBookmarks().size else 0
            val beforeScCount = if (st.syncShortcuts) placesDb.listShortcuts().size else 0
            val beforeHistCount = if (st.syncHistory) placesDb.listHistory(Int.MAX_VALUE).size else 0

            val tombstoneCutoff = now - SyncConstants.TOMBSTONE_RETENTION_MS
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
            val restoredBm = if (st.syncBookmarks) (placesDb.listBookmarks().size - beforeBmCount).coerceAtLeast(0) else 0
            val restoredSc = if (st.syncShortcuts) (placesDb.listShortcuts().size - beforeScCount).coerceAtLeast(0) else 0
            val restoredHist = if (st.syncHistory) (placesDb.listHistory(Int.MAX_VALUE).size - beforeHistCount).coerceAtLeast(0) else 0

            if (st.syncSettings && merged.settings.isNotEmpty()) {
                val updatedSettings = SyncSettingsPolicy.applyMergedSettings(settingsStore.state.value, merged.settings)
                if (updatedSettings != settingsStore.state.value) {
                    settingsStore.applySyncedSettings(updatedSettings)
                    onSettingsUpdated()
                }
                val newClocks = merged.settings.mapValues { it.value.updatedAt }
                saveSettingClocks(newClocks)
            }

            val nextSeq = prefs.getLong(KEY_LOCAL_SEQ, 0L) + 1L
            storage.writeDeviceCommit(
                vaultId = vaultId,
                masterKey = masterKey,
                deviceId = devId,
                deviceName = st.deviceName,
                seq = nextSeq,
                nowMs = now,
                snapshot = merged,
                includeHistory = st.syncHistory,
                includeTabs = st.syncOpenTabs,
            )
            dirtyLocalChanges = false

            savePeerCursors(cursors)
            saveMergeState(mergeResult.nextState)
            saveCachedDevices(cachedPeers.values.toList())
            saveInbox(newInbox)
            saveSeenInboxIds(seenInboxIds)
            prefs.edit()
                .putLong(KEY_LOCAL_SEQ, nextSeq)
                .putLong(KEY_LAST_SYNC_MS, now)
                .putString(KEY_LAST_HLC, clock.tick().encode())
                .apply()

            val restoreSummary = formatRestoreSummary(
                isInitialJoin = isInitialJoin,
                bookmarks = restoredBm,
                shortcuts = restoredSc,
                history = restoredHist,
            )
            if (restoreSummary != null && (restoredBm > 0 || restoredSc > 0 || restoredHist > 0)) {
                onRestoreSummary(restoreSummary)
            }

            _uiState.value = _uiState.value.copy(
                syncing = false,
                status = SyncStatusKind.READY,
                lastSyncMs = now,
                statusMessage = when {
                    mergeResult.massDeletionGuardedCategories.isNotEmpty() ->
                        "Synced (large local deletion skipped for safety)"
                    restoreSummary != null -> restoreSummary
                    else -> "Up to date"
                },
                errorMessage = null,
                devices = cachedPeers.values.sortedByDescending { it.lastSeenMs },
                incomingTabs = newInbox,
            )
        } catch (e: SyncStorageException.PermissionLost) {
            _uiState.value = _uiState.value.copy(
                syncing = false,
                status = SyncStatusKind.FOLDER_ACCESS_LOST,
                errorMessage = e.message,
            )
        } catch (e: SyncStorageException.StillSyncing) {
            _uiState.value = _uiState.value.copy(
                syncing = false,
                status = SyncStatusKind.STILL_SYNCING,
                errorMessage = e.message,
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                syncing = false,
                status = SyncStatusKind.ERROR,
                errorMessage = e.message ?: "Sync failed",
            )
        } finally {
            (activeBackend as? AutoCloseable)?.let { runCatching { it.close() } }
            mutex.unlock()
        }
        if (rerunRequested) {
            rerunRequested = false
            scope.launch { runSyncInternal() }
        }
    }

    private fun treeUri(): Uri? =
        prefs.getString(KEY_TREE_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    private fun loadPeerCursors(): Map<String, PeerCursor> {
        val raw = prefs.getString(KEY_PEER_CURSORS, null) ?: return emptyMap()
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

    private fun savePeerCursors(cursors: Map<String, PeerCursor>) {
        val obj = JSONObject()
        for ((k, v) in cursors) {
            obj.put(k, JSONObject().put("seq", v.lastSeq).put("sha", v.manifestSha256))
        }
        prefs.edit().putString(KEY_PEER_CURSORS, obj.toString()).apply()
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

    private fun saveCachedDevices(devices: List<SyncRemoteDevice>) {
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
        prefs.edit().putString(KEY_DEVICES_CACHE, arr.toString()).apply()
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
        const val KEY_ENABLED = "sync_enabled"
        const val KEY_BACKEND_KIND = "sync_backend"
        const val KEY_TREE_URI = "sync_tree_uri"
        const val KEY_FOLDER_NAME = "sync_folder_name"
        const val KEY_VAULT_ID = "sync_vault_id"
        const val KEY_DEVICE_ID = "sync_device_id"
        const val KEY_DEVICE_NAME = "sync_device_name"
        const val KEY_LAST_SYNC_MS = "sync_last_sync_ms"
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
