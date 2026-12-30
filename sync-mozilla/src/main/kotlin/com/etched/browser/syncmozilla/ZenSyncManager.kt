// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import android.content.Context
import android.content.SharedPreferences
import com.etched.browser.browser.SpacesStore
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ZenSyncState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val syncing: Boolean = false,
    val lastSyncMs: Long = 0L,
    val lastBackupMs: Long = 0L,
    val writesEnabled: Boolean = false,
    val writesPausedAfterRestore: Boolean = false,
    val syncBookmarks: Boolean = true,
    val autoSync: Boolean = true,
    val webDavBookmarkConflict: Boolean = false,
    val webDavTabConflict: Boolean = false,
    val snapshot: ZenSpaces.ZenSnapshot? = null,
    val bookmarkTree: List<BookmarkNode> = emptyList(),
    val bookmarksWritable: Boolean = false,
    val sendTabDevices: List<SendTabDevice> = emptyList(),
    val incomingTabs: List<ReceivedTab> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val sessionExpiredNotice: Boolean = false,
)

data class WebDavSyncFlags(
    val enabled: Boolean,
    val syncBookmarks: Boolean,
    val syncOpenTabs: Boolean,
)

/**
 * Process-scoped coordinator for experimental Mozilla Accounts / Zen Sync.
 * Never holds an Activity or View, defaults writes to OFF, enforces single-writer ownership
 * against WebDAV sync, and never touches Private tabs.
 */
class ZenSyncManager(
    context: Context,
    private val spacesStore: SpacesStore,
    private val nonPrivateTabsProvider: () -> List<TabRecord>,
    private val defaultBookmarksProvider: () -> List<BookmarkRecord>,
    private val onImportTabs: (List<TabRecord>) -> Unit,
    private val webDavFlagsProvider: () -> WebDavSyncFlags,
    private val hasNetwork: () -> Boolean,
    private val onSchedulePeriodic: (Boolean) -> Unit,
    private val onWipeSignInWebSession: () -> Unit,
    private val onIncomingTabs: (List<ReceivedTab>) -> Unit = {},
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val filesDir = appContext.filesDir
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val snapshotCache = ZenSnapshotCache(filesDir)
    private val backupStore = ZenLocalBackupStore(filesDir)

    val accountStore: MozillaAccountStore = MozillaAccountStore(
        context = appContext,
        onSessionExpired = { handleSessionExpired() },
    )
    private val sendTabService: SendTabProvider = SendTabService.create(appContext, accountStore)

    @Volatile private var consecutiveFailures = 0
    @Volatile private var nextRetryAfterMs = 0L
    @Volatile private var lastSendTabPollMs = 0L
    @Volatile private var activeJobSync: kotlinx.coroutines.Job? = null

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<ZenSyncState> = _state.asStateFlow()

    init {
        refreshConflictFlags()
    }

    private fun loadInitialState(): ZenSyncState {
        val acc = accountStore.load()
        val cachedSnap = acc?.let { snapshotCache.load(it.uid) }
        val cachedBookmarks = acc?.let { BookmarksSyncService.cachedTree(filesDir, it.uid) }.orEmpty()
        val wd = webDavFlagsProvider()
        val pausedAfterRestore = prefs.getBoolean(KEY_WRITES_PAUSED_AFTER_RESTORE, false)
        return ZenSyncState(
            signedIn = acc != null,
            email = acc?.email,
            lastSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L),
            lastBackupMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
            writesEnabled = if (pausedAfterRestore) false else prefs.getBoolean(KEY_WRITES_ENABLED, false),
            writesPausedAfterRestore = pausedAfterRestore,
            syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
            autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
            webDavBookmarkConflict = wd.enabled && wd.syncBookmarks,
            webDavTabConflict = wd.enabled && wd.syncOpenTabs,
            snapshot = cachedSnap,
            bookmarkTree = cachedBookmarks,
        )
    }

    fun refreshConflictFlags() {
        val wd = webDavFlagsProvider()
        _state.update {
            it.copy(
                webDavBookmarkConflict = wd.enabled && wd.syncBookmarks,
                webDavTabConflict = wd.enabled && wd.syncOpenTabs,
            )
        }
    }

    fun isSignedIn(): Boolean = _state.value.signedIn

    fun clearMessages() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun setWritesEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_WRITES_ENABLED, enabled)
            .apply { if (enabled) putBoolean(KEY_WRITES_PAUSED_AFTER_RESTORE, false) }
            .apply()
        refreshConflictFlags()
        _state.update {
            it.copy(
                writesEnabled = enabled,
                writesPausedAfterRestore = if (enabled) false else it.writesPausedAfterRestore,
                statusMessage = if (enabled) "Writes enabled. Remote changes use conflict checks." else "Read-only mode enabled.",
                errorMessage = null,
            )
        }
    }

    /**
     * Pauses Mozilla sync writes after a backup restore so older restored data or deletions
     * are never pushed to the user's Mozilla account without explicit re-confirmation.
     */
    fun pauseWritesAfterRestore() {
        prefs.edit()
            .putBoolean(KEY_WRITES_ENABLED, false)
            .putBoolean(KEY_WRITES_PAUSED_AFTER_RESTORE, true)
            .apply()
        _state.update {
            it.copy(
                writesEnabled = false,
                writesPausedAfterRestore = true,
                statusMessage = if (it.signedIn) {
                    "Mozilla sync writes paused after backup restore. Review before re-enabling."
                } else {
                    it.statusMessage
                },
                errorMessage = null,
            )
        }
    }

    fun acknowledgeWritesPausedKeepReadOnly() {
        prefs.edit()
            .putBoolean(KEY_WRITES_ENABLED, false)
            .putBoolean(KEY_WRITES_PAUSED_AFTER_RESTORE, false)
            .apply()
        _state.update {
            it.copy(
                writesEnabled = false,
                writesPausedAfterRestore = false,
                statusMessage = "Mozilla sync kept read-only.",
                errorMessage = null,
            )
        }
    }

    fun setSyncBookmarks(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYNC_BOOKMARKS, enabled).apply()
        refreshConflictFlags()
        _state.update { it.copy(syncBookmarks = enabled) }
    }

    fun setAutoSync(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC, enabled).apply()
        _state.update { it.copy(autoSync = enabled) }
        onSchedulePeriodic(enabled && _state.value.signedIn)
    }

    /** Completes sign-in, saves secrets to Keystore, writes a local backup, and runs read-only pull. */
    suspend fun completeSignIn(login: FxAWebLogin): String? {
        return try {
            val fxa = FxAClient()
            val result = fxa.completeWebLogin(
                email = login.email,
                uid = login.uid,
                sessionToken = login.sessionToken,
                keyFetchToken = login.keyFetchToken,
                unwrapBKeyHex = login.unwrapBKey,
            )
            accountStore.save(
                MozillaAccountSnapshot(
                    email = login.email,
                    uid = result.uid,
                    sessionTokenHex = result.session,
                    kBHex = FxACrypto.hex(result.kB),
                ),
            )
            // Always start in read-only mode on a new sign-in.
            prefs.edit().putBoolean(KEY_WRITES_ENABLED, false).apply()
            ensureLocalBackup(force = true)
            refreshConflictFlags()
            _state.update {
                it.copy(
                    signedIn = true,
                    email = login.email,
                    writesEnabled = false,
                    sessionExpiredNotice = false,
                    errorMessage = null,
                    statusMessage = "Signed in. Pulling remote data (read-only)…",
                )
            }
            onSchedulePeriodic(_state.value.autoSync)
            syncNow(manual = true)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            ZenSyncErrors.messageFor(e)
        }
    }

    fun signOut() {
        scope.launch {
            val token = accountStore.load()?.sessionTokenHex
            val sessionHash = token?.let(::sendTabSessionHash)
            if (token != null) {
                runCatching { FxAClient().destroySession(token) }
            }
            accountStore.clear()
            runCatching { sendTabService.reset(sessionHash) }
            snapshotCache.clear()
            BookmarksSyncService.clearCache(filesDir)
            onWipeSignInWebSession()
            onSchedulePeriodic(false)
            prefs.edit()
                .putBoolean(KEY_WRITES_ENABLED, false)
                .putLong(KEY_LAST_SYNC_MS, 0L)
                .apply()
            consecutiveFailures = 0
            nextRetryAfterMs = 0L
            _state.value = ZenSyncState(
                signedIn = false,
                writesEnabled = false,
                syncBookmarks = prefs.getBoolean(KEY_SYNC_BOOKMARKS, true),
                autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
                lastBackupMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
                statusMessage = "Signed out and local Mozilla tokens cleared.",
            )
            refreshConflictFlags()
        }
    }

    private fun handleSessionExpired() {
        accountStore.clear()
        snapshotCache.clear()
        BookmarksSyncService.clearCache(filesDir)
        onWipeSignInWebSession()
        onSchedulePeriodic(false)
        prefs.edit().putBoolean(KEY_WRITES_ENABLED, false).apply()
        _state.update {
            it.copy(
                signedIn = false,
                email = null,
                syncing = false,
                writesEnabled = false,
                snapshot = null,
                bookmarkTree = emptyList(),
                sendTabDevices = emptyList(),
                incomingTabs = emptyList(),
                sessionExpiredNotice = true,
                errorMessage = "Your Mozilla session expired or was revoked. Please sign in again.",
            )
        }
    }

    fun onAppForeground() {
        val current = _state.value
        if (!current.signedIn) return
        refreshConflictFlags()
        val now = nowMs()
        if (ZenSyncRetryPolicy.shouldRunAutoSync(
                signedIn = true,
                autoSyncEnabled = current.autoSync,
                online = hasNetwork(),
                nowMs = now,
                lastSuccessMs = current.lastSyncMs,
                nextRetryAfterMs = nextRetryAfterMs,
            )
        ) {
            syncNow(manual = false)
        } else if (ZenSyncRetryPolicy.shouldPollSendTab(true, hasNetwork(), now, lastSendTabPollMs)) {
            scope.launch { pollSendTabOnly() }
        }
    }

    fun syncFromJob(onComplete: () -> Unit) {
        activeJobSync?.cancel()
        activeJobSync = scope.launch {
            try {
                if (_state.value.signedIn && _state.value.autoSync && hasNetwork()) {
                    performSync(manual = false)
                }
            } finally {
                onComplete()
            }
        }
    }

    fun cancelJobSync() {
        activeJobSync?.cancel()
        activeJobSync = null
    }

    fun syncNow(manual: Boolean = true) {
        scope.launch { performSync(manual = manual) }
    }

    private suspend fun performSync(manual: Boolean) {
        if (!hasNetwork()) {
            if (manual) {
                _state.update { it.copy(errorMessage = "You appear to be offline. Try again when connected.") }
            }
            return
        }
        val account = accountStore.load() ?: return
        if (!syncMutex.tryLock()) return
        try {
            refreshConflictFlags()
            _state.update { it.copy(syncing = true, errorMessage = null, statusMessage = if (manual) "Syncing…" else it.statusMessage) }
            val snapGen = snapshotCache.currentGeneration()
            val bmGen = BookmarksSyncService.currentCacheGeneration()
            val accGen = accountStore.currentGeneration

            var pulledSnapshot: ZenSpaces.ZenSnapshot? = _state.value.snapshot
            var bmResult: BookmarksFetchResult? = null
            var devices = _state.value.sendTabDevices
            var received = _state.value.incomingTabs

            accountStore.withClient { client ->
                val load = SpacesSyncService.loadSnapshotWithStats(client)
                pulledSnapshot = load.snapshot
                if (accountStore.isCurrent(accGen)) {
                    snapshotCache.save(load.snapshot, account.uid, snapGen)
                }
                if (_state.value.syncBookmarks) {
                    bmResult = BookmarksSyncService.fetchTree(
                        client = client,
                        filesDir = filesDir,
                        accountUid = account.uid,
                        capturedGeneration = bmGen,
                    )
                }
            }

            try {
                sendTabService.registerIfNeeded()
                devices = sendTabService.devices()
                sendTabService.receive()
                val hash = sendTabService.currentSessionHash()
                val freshIncoming = sendTabService.drainInbox(hash)
                lastSendTabPollMs = nowMs()
                if (freshIncoming.isNotEmpty()) {
                    received = (received + freshIncoming).distinctBy { it.index }
                    onIncomingTabs(freshIncoming)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Device/Send Tab hiccup must not discard a successful spaces/bookmarks pull.
            }

            if (!accountStore.isCurrent(accGen)) return

            val finishedAt = nowMs()
            prefs.edit().putLong(KEY_LAST_SYNC_MS, finishedAt).apply()
            consecutiveFailures = 0
            nextRetryAfterMs = 0L

            _state.update {
                it.copy(
                    syncing = false,
                    lastSyncMs = finishedAt,
                    snapshot = pulledSnapshot,
                    bookmarkTree = bmResult?.tree ?: it.bookmarkTree,
                    bookmarksWritable = bmResult?.writable ?: it.bookmarksWritable,
                    sendTabDevices = devices,
                    incomingTabs = received,
                    errorMessage = null,
                    statusMessage = "Synced (read-only preview ready).",
                )
            }
        } catch (e: CancellationException) {
            _state.update { it.copy(syncing = false) }
            throw e
        } catch (e: Throwable) {
            if (ZenSyncErrors.isTransient(e)) {
                consecutiveFailures++
                nextRetryAfterMs = nowMs() + ZenSyncRetryPolicy.backoffDelayMs(consecutiveFailures)
            }
            _state.update {
                it.copy(
                    syncing = false,
                    errorMessage = ZenSyncErrors.messageFor(e),
                )
            }
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun pollSendTabOnly() {
        if (!syncMutex.tryLock()) return
        try {
            sendTabService.receive()
            val hash = sendTabService.currentSessionHash()
            val fresh = sendTabService.drainInbox(hash)
            lastSendTabPollMs = nowMs()
            if (fresh.isNotEmpty()) {
                _state.update { it.copy(incomingTabs = (it.incomingTabs + fresh).distinctBy { t -> t.index }) }
                onIncomingTabs(fresh)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            syncMutex.unlock()
        }
    }

    fun applySnapshotToEtched() {
        val snap = _state.value.snapshot ?: run {
            _state.update { it.copy(errorMessage = "Pull remote data first before importing.") }
            return
        }
        scope.launch {
            try {
                ensureLocalBackup(force = true)
                val summary = ZenEtchedMapper.mergeNonDestructive(
                    snapshot = snap,
                    spacesStore = spacesStore,
                    existingTabs = nonPrivateTabsProvider(),
                    profileId = DEFAULT_PROFILE_ID,
                )
                val newTabs = summary.tabsToOpen.map { ZenEtchedMapper.toLazyTabRecord(it, DEFAULT_PROFILE_ID) }
                if (newTabs.isNotEmpty()) {
                    onImportTabs(newTabs)
                }
                _state.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = "Imported ${summary.spacesAdded} space(s), ${summary.foldersAdded} folder(s), ${summary.essentialsAdded} essential(s), ${newTabs.size} tab(s).",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _state.update { it.copy(errorMessage = "Could not import synced spaces locally.") }
            }
        }
    }

    private fun ensureLocalBackup(force: Boolean) {
        if (!force && prefs.getBoolean(KEY_HAS_BACKED_UP, false)) return
        runCatching {
            val now = nowMs()
            backupStore.createBackup(
                tabs = nonPrivateTabsProvider(),
                bookmarks = defaultBookmarksProvider(),
                nowMs = now,
            )
            prefs.edit()
                .putBoolean(KEY_HAS_BACKED_UP, true)
                .putLong(KEY_LAST_BACKUP_MS, now)
                .apply()
            _state.update { it.copy(lastBackupMs = now) }
        }
    }

    // --- Opt-in conflict-safe writes (strictly gated) ---

    fun addTabToSpace(url: String, title: String, spaceId: String, folderId: String? = null, isPrivate: Boolean = false) {
        if (isPrivate) {
            _state.update { it.copy(errorMessage = "Private tabs are never synced.") }
            return
        }
        refreshConflictFlags()
        val wd = webDavFlagsProvider()
        val gate = SyncWriteOwnershipPolicy.canWriteZenSpaces(
            _state.value.writesEnabled,
            wd.enabled,
            wd.syncOpenTabs,
            writesPausedAfterRestore = _state.value.writesPausedAfterRestore,
        )
        if (!gate.allowed) {
            _state.update { it.copy(errorMessage = gate.reason) }
            return
        }
        scope.launch {
            runWrite("Tab added to Zen Sync.") { client ->
                SpacesSyncService.addTab(client, url, title, spaceId, folderId, ZenSaveKind.PINNED)
            }
        }
    }

    fun deleteSyncedTab(tabId: String) {
        refreshConflictFlags()
        val wd = webDavFlagsProvider()
        val gate = SyncWriteOwnershipPolicy.canWriteZenSpaces(
            _state.value.writesEnabled,
            wd.enabled,
            wd.syncOpenTabs,
            writesPausedAfterRestore = _state.value.writesPausedAfterRestore,
        )
        if (!gate.allowed) {
            _state.update { it.copy(errorMessage = gate.reason) }
            return
        }
        scope.launch {
            runWrite("Synced tab removed.") { client -> SpacesSyncService.deleteTab(client, tabId) }
        }
    }

    fun addSyncedBookmark(url: String, title: String, parentId: String? = null, isPrivate: Boolean = false) {
        if (isPrivate) {
            _state.update { it.copy(errorMessage = "Private tabs cannot be saved to synced bookmarks.") }
            return
        }
        refreshConflictFlags()
        val wd = webDavFlagsProvider()
        val gate = SyncWriteOwnershipPolicy.canWriteZenBookmarks(
            _state.value.writesEnabled,
            _state.value.syncBookmarks,
            wd.enabled,
            wd.syncBookmarks,
            writesPausedAfterRestore = _state.value.writesPausedAfterRestore,
        )
        if (!gate.allowed) {
            _state.update { it.copy(errorMessage = gate.reason) }
            return
        }
        scope.launch {
            try {
                val res = accountStore.withRenewingClient { client, renew ->
                    BookmarksSyncService.add(client, url, title, parentId = parentId, renew = renew)
                }
                _state.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = if (res == BookmarkSaveResult.ALREADY_SAVED) "Bookmark already exists remotely." else "Bookmark saved to Mozilla Sync.",
                    )
                }
                performSync(manual = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(errorMessage = ZenSyncErrors.messageFor(e)) }
            }
        }
    }

    fun deleteSyncedBookmark(id: String, expectedUrl: String?) {
        refreshConflictFlags()
        val wd = webDavFlagsProvider()
        val gate = SyncWriteOwnershipPolicy.canWriteZenBookmarks(
            _state.value.writesEnabled,
            _state.value.syncBookmarks,
            wd.enabled,
            wd.syncBookmarks,
            writesPausedAfterRestore = _state.value.writesPausedAfterRestore,
        )
        if (!gate.allowed) {
            _state.update { it.copy(errorMessage = gate.reason) }
            return
        }
        scope.launch {
            try {
                val res = accountStore.withRenewingClient { client, renew ->
                    BookmarksSyncService.delete(client, id, expectedUrl, renew)
                }
                val msg = when (res) {
                    BookmarkDeleteResult.DELETED -> "Bookmark deleted remotely."
                    BookmarkDeleteResult.CHANGED -> "Bookmark URL changed remotely; not deleted."
                    BookmarkDeleteResult.RESTORED -> "Bookmark was restored elsewhere; not deleted."
                }
                _state.update { it.copy(errorMessage = null, statusMessage = msg) }
                performSync(manual = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(errorMessage = ZenSyncErrors.messageFor(e)) }
            }
        }
    }

    private suspend fun runWrite(successMsg: String, block: suspend (SyncClient) -> Unit) {
        try {
            accountStore.withClient(block)
            _state.update { it.copy(errorMessage = null, statusMessage = successMsg) }
            performSync(manual = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update { it.copy(errorMessage = ZenSyncErrors.messageFor(e)) }
        }
    }

    // --- Send Tab ---

    fun sendCurrentTab(deviceId: String, url: String?, title: String, isPrivate: Boolean) {
        val gate = SyncWriteOwnershipPolicy.canSendTab(url, isPrivate)
        if (!gate.allowed) {
            _state.update { it.copy(errorMessage = gate.reason) }
            return
        }
        val target = _state.value.sendTabDevices.firstOrNull { it.id == deviceId } ?: run {
            _state.update { it.copy(errorMessage = "Device not found. Refresh devices and try again.") }
            return
        }
        scope.launch {
            try {
                sendTabService.send(url!!, title, target)
                _state.update { it.copy(errorMessage = null, statusMessage = "Tab sent to ${target.name}.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(errorMessage = ZenSyncErrors.messageFor(e)) }
            }
        }
    }

    fun consumeIncomingTab(index: Long): ReceivedTab? {
        val hit = _state.value.incomingTabs.firstOrNull { it.index == index } ?: return null
        _state.update { it.copy(incomingTabs = it.incomingTabs.filterNot { t -> t.index == index }) }
        return hit
    }

    fun dismissIncomingTab(index: Long) {
        _state.update { it.copy(incomingTabs = it.incomingTabs.filterNot { t -> t.index == index }) }
    }

    companion object {
        private const val PREFS_NAME = "etched_zen_sync_prefs"
        private const val KEY_WRITES_ENABLED = "writes_enabled"
        private const val KEY_WRITES_PAUSED_AFTER_RESTORE = "writes_paused_after_restore"
        private const val KEY_SYNC_BOOKMARKS = "sync_bookmarks"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_HAS_BACKED_UP = "has_backed_up_local"

        fun markWritesPausedAfterRestore(context: Context) {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            markWritesPausedAfterRestore(prefs)
        }

        internal fun markWritesPausedAfterRestore(prefs: SharedPreferences) {
            prefs.edit()
                .putBoolean(KEY_WRITES_ENABLED, false)
                .putBoolean(KEY_WRITES_PAUSED_AFTER_RESTORE, true)
                .apply()
        }
    }
}
