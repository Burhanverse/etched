// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — ClintDownloadManager / DownloadsQueue / DownloadLifecycle (dispatch)
// Adapted from Petal (GPL-3.0-or-later)

package com.etched.browser.browser.download

import android.net.Uri
import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadRequest
import com.etched.browser.engineapi.DownloadResponseCapture
import com.etched.browser.engineapi.DownloadRoute
import com.etched.browser.engineapi.DownloadRouting
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.DownloadTransport
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.engineapi.DownloadWaitReason
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.FailureKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DownloadManagerSettings(
    val autoStart: Boolean = true,
    val askEachTime: Boolean = false,
    val unmeteredOnly: Boolean = false,
    val globalSpeedLimitBytesPerSec: Long = 0L,
    val maxRetries: Int = 5,
    val manualParts: Int = 0, // 0 = auto
    val maxConcurrent: Int = 3,
) {
    val needsConfirm: Boolean get() = askEachTime || !autoStart
}

interface DownloadItemStore {
    fun loadAll(): List<DownloadItem>
    fun upsert(item: DownloadItem)
    fun delete(id: String)
    fun clearFinished()
    fun close() {}
}

class InMemoryDownloadItemStore : DownloadItemStore {
    private val rows = ConcurrentHashMap<String, DownloadItem>()
    override fun loadAll(): List<DownloadItem> = rows.values.sortedByDescending { it.createdAt }
    override fun upsert(item: DownloadItem) {
        if (DownloadPrivacyPolicy.shouldPersist(item)) rows[item.id] = item
    }
    override fun delete(id: String) { rows.remove(id) }
    override fun clearFinished() {
        rows.values.filter { it.status in DownloadStatus.TERMINAL }.forEach { rows.remove(it.id) }
    }
}

interface DownloadNotificationSink {
    fun onItem(item: DownloadItem)
    fun remove(id: String)
    fun clearStale()
}

interface DownloadServiceController {
    fun update(activeCount: Int, hasSegmented: Boolean)
}

data class NetworkState(val available: Boolean = true, val metered: Boolean = false)

data class DuplicatePrompt(val request: ExternalDownloadRequest, val existingName: String, val existingUri: String?)

/** Process-wide handle so services/receivers (declared in the app manifest) can reach the lazily-created manager. */
object DownloadHub {
    @Volatile var manager: DownloadManager? = null
}

/**
 * Native download manager: one routing pipeline, queue, lifecycle dispatch,
 * checkpointing (~1/sec), retry integration, privacy rules, lazy init.
 * Created lazily on first download / Downloads page open — cold start untouched.
 */
class DownloadManager(
    private val transportProvider: () -> DownloadTransport,
    private val storage: MediaStoreDownloadStorage,
    private val store: DownloadItemStore,
    private val settingsProvider: () -> DownloadManagerSettings,
    private val notificationSink: DownloadNotificationSink,
    private val serviceController: DownloadServiceController,
    private val networkProvider: () -> NetworkState = { NetworkState() },
    private val onExtensionInstall: (String) -> Unit = {},
    private val onDownloadStarted: (DownloadItem) -> Unit = {},
    private val onDownloadCompleted: (DownloadItem) -> Unit = {},
    private val onDownloadFailed: (DownloadItem) -> Unit = {},
    private val onAlreadyDownloading: (String) -> Unit = {},
    private val isDebug: Boolean = false,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun close() {
        scope.cancel()
    }
    private val itemsMutex = Any()
    private val mutableItems = HashMap<String, DownloadItem>()
    private val controls = ConcurrentHashMap<String, TransferControl>()
    private val jobs = ConcurrentHashMap<String, Job>()
    // Concurrency slots: id -> generation that owns the slot (C3 limit checks
    // this map; generation ownership prevents a dying worker's finally from
    // releasing a slot its replacement already took).
    private val transferSlots = ConcurrentHashMap<String, Long>()
    private val activeParts = ConcurrentHashMap<String, MutableList<PartRange>>()
    private val captureStates = ConcurrentHashMap<String, DownloadResponseCapture>()
    private val generations = DownloadGenerations()
    private val notificationQueue = DownloadNotificationQueue()
    private val interceptTokens = InterceptTokenSet()
    private val confirmLock = Any()
    private val globalLimiter = SpeedLimiter()
    private val hostLimiter = HostConnectionLimiter()
    // Per-host fetch gate: at most this many simultaneous fetches (probe +
    // parts, across all items of the host) enter the transport at once.
    // Excess parts wait cancellably here instead of queueing invisibly
    // inside Gecko's smaller per-host pool and timing out.
    private val hostGates = ConcurrentHashMap<String, kotlinx.coroutines.sync.Semaphore>()

    private fun connectionGateFor(host: String): ConnectionGate {
        if (host.isBlank()) return ConnectionGate.Unbounded
        val sem = hostGates.computeIfAbsent(host) {
            kotlinx.coroutines.sync.Semaphore(PER_HOST_CONNECTION_LIMIT)
        }
        return ConnectionGate {
            sem.acquire()
            val release: () -> Unit = { runCatching { sem.release() } }
            release
        }
    }
    private val stallMonitor = DownloadStallMonitor()
    private val samplers = ConcurrentHashMap<String, SpeedSampler>()
    private val lastCheckpointMs = ConcurrentHashMap<String, Long>()

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    private val _pendingConfirm = MutableStateFlow<ExternalDownloadRequest?>(null)
    val pendingConfirm: StateFlow<ExternalDownloadRequest?> = _pendingConfirm.asStateFlow()

    private val _duplicatePrompt = MutableStateFlow<DuplicatePrompt?>(null)
    val duplicatePrompt: StateFlow<DuplicatePrompt?> = _duplicatePrompt.asStateFlow()

    @Volatile private var initialized = false

    /** Lazy, idempotent init: orphan sweep, DB restore, stale-notification cleanup. Never called at cold start. */
    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
        }
        scope.launch {
            val activePaths = synchronized(itemsMutex) {
                mutableItems.values.mapNotNull { it.sourceTempPath }.toSet()
            }
            storage.sweepStaleParts(activePaths = activePaths)
            val restored = store.loadAll()
            synchronized(itemsMutex) {
                for (row in restored) {
                    val resumed = when {
                        row.capturePending -> {
                            val staged = row.sourceTempPath
                                ?.let { capturedResponseFile(it, row.isPrivate) }
                                ?.takeIf { it.isFile }
                            if (staged != null &&
                                (row.totalBytes <= 0L || staged.length() == row.totalBytes)
                            ) {
                                row.copy(
                                    status = DownloadStatus.QUEUED,
                                    capturePending = false,
                                    bytesDownloaded = staged.length(),
                                    totalBytes = staged.length(),
                                    failure = null,
                                    speedBytesPerSec = 0L,
                                )
                            } else {
                                row.copy(
                                    status = DownloadStatus.FAILED,
                                    capturePending = false,
                                    sourceTempPath = null,
                                    failure = DownloadFailure(
                                        FailureKind.TRANSIENT,
                                        null,
                                        "Interrupted while saving the browser response; start the download again.",
                                    ),
                                    retryEnabled = false,
                                    speedBytesPerSec = 0L,
                                )
                            }
                        }
                        row.status in DownloadStatus.TRANSFER_PHASE ||
                            row.status == DownloadStatus.FINALIZING -> row.copy(
                            status = DownloadStatus.QUEUED,
                            failure = null,
                            speedBytesPerSec = 0L,
                        )
                        else -> row
                    }
                    if (row.capturePending && resumed.status == DownloadStatus.FAILED) {
                        row.sourceTempPath?.let { capturedResponseFile(it, row.isPrivate)?.delete() }
                    }
                    mutableItems[resumed.id] = resumed
                    if (resumed != row) checkpoint(resumed)
                }
            }
            publish()
            notificationSink.clearStale()
            // Recovery: items persisted PAUSED at 0 B by a system wait (the
            // pre-fix unmetered/offline park) are re-queued once here; the
            // transfer re-parks itself only if the wait still genuinely holds.
            synchronized(itemsMutex) { mutableItems.values.toList() }
                .mapNotNull { DownloadLifecycle.recoverParkedAtInit(it) }
                .forEach { recovered ->
                    synchronized(itemsMutex) { mutableItems[recovered.id] = recovered }
                    checkpoint(recovered)
                }
            publish()
            // Restart-resume eligible rows are re-queued automatically.
            synchronized(itemsMutex) { mutableItems.values.toList() }
                .filter { it.status == DownloadStatus.QUEUED }
                .forEach { item -> if (ResumeEligibility.canResume(item, sameProcess = false)) launchTransfer(item.id) }
            resumeWaiting()
            updateService()
            // Periodic orphan reconciler while transfers are active: an item in
            // an active phase without a live job is relaunched; jobs/controls
            // without items (or for paused/terminal items) are cancelled.
            scope.launch {
                while (true) {
                    delay(RECONCILE_INTERVAL_MS)
                    if (activeCount() > 0) reconcile("periodic", relaunchMissing = true)
                }
            }
        }
    }

    /** Called when the Downloads list opens: sync jobs/controls/notifications with items. */
    fun onListOpened() {
        reconcile("list-open", relaunchMissing = true)
    }

    /**
     * Orphan guard: guarantees the invariant "an active item has exactly one
     * live job; a paused/terminal/missing item has none". Never leaves a
     * transfer running invisibly or an active item jobless.
     */
    fun reconcile(reason: String, relaunchMissing: Boolean) {
        val snapshot = synchronized(itemsMutex) { mutableItems.values.toList() }
        val liveIds = snapshot.mapTo(HashSet()) { it.id }
        for (orphanId in jobs.keys.toList()) {
            if (orphanId !in liveIds) {
                android.util.Log.w(TAG, "reconcile($reason): orphan job id=$orphanId cancelled")
                controls[orphanId]?.cancel()
                jobs[orphanId]?.cancel()
                jobs.remove(orphanId)
                controls.remove(orphanId)
                transferSlots.remove(orphanId)
            }
        }
        promoteQueued()
        for (item in snapshot) {
            val jobActive = jobs[item.id]?.isActive == true
            val wantsRun = item.status in DownloadStatus.ACTIVELY_WORKING
            if (wantsRun && !jobActive) {
                if (relaunchMissing) {
                    android.util.Log.w(TAG, "reconcile($reason): active item without job id=${item.id} status=${item.status} relaunched")
                    launchTransfer(item.id, caller = "reconcile", force = true)
                }
            } else if (!wantsRun && jobActive &&
                (item.status == DownloadStatus.PAUSED || item.status in DownloadStatus.TERMINAL)
            ) {
                android.util.Log.w(TAG, "reconcile($reason): stray job for ${item.status} item id=${item.id} cancelled")
                controls[item.id]?.cancel()
                jobs[item.id]?.cancel()
            }
        }
    }

    fun item(id: String): DownloadItem? = synchronized(itemsMutex) { mutableItems[id] }

    fun openUriFor(item: DownloadItem): Uri? =
        item.contentUri?.let { runCatching { Uri.parse(it) }.getOrNull() }

    // ---- Routing (single pipeline) ----

    fun handleExternal(request: ExternalDownloadRequest) {
        ensureInitialized()
        when (DownloadRouting.route(request)) {
            DownloadRoute.EXTENSION_INSTALL -> {
                deleteDrained(request)
                onExtensionInstall(request.url)
                return
            }
            DownloadRoute.IGNORE -> {
                deleteDrained(request)
                return
            }
            DownloadRoute.CAPTURE_HTTP_RESPONSE -> {
                startFromRequest(
                    request.copy(captureError = "The browser response body was not captured."),
                    resolveFilename(request),
                )
                return
            }
            DownloadRoute.CAPTURE_ERROR -> {
                startFromRequest(request, resolveFilename(request))
                return
            }
            else -> Unit
        }
        // Intercept idempotency: a second delivery of the same response
        // within the window (redirect hop, reload, concurrent drains) is
        // dropped unless its item already completed (dup prompt decides).
        val tokenKey = request.tabId + "|" +
            ActiveDownloadPolicy.activeKey(request.url, request.isPrivate) + "|" + request.filename
        val tokenAllowed = interceptTokens.tryConsume(tokenKey) {
            synchronized(itemsMutex) { mutableItems.values }
                .any {
                    ActiveDownloadPolicy.activeKey(it.url, it.isPrivate) ==
                        ActiveDownloadPolicy.activeKey(request.url, request.isPrivate) &&
                        it.status == DownloadStatus.COMPLETE
                }
        }
        if (!tokenAllowed) {
            if (isDebug) android.util.Log.d(TAG, "duplicate intercept delivery ignored tab=${request.tabId}")
            deleteDrained(request)
            return
        }
        // Duplicate check first (off main thread — MediaStore IPC).
        val filename = resolveFilename(request)
        scope.launch {
            val existingNames = storage.existingDisplayNames() + synchronized(itemsMutex) {
                mutableItems.values
                    .filter { it.status == DownloadStatus.COMPLETE && it.isPrivate == request.isPrivate }
                    .map { it.filename }
            }
            val duplicate = DuplicatePolicy.findDuplicate(filename, existingNames)
            if (duplicate != null) {
                _duplicatePrompt.value = DuplicatePrompt(
                    request = request,
                    existingName = duplicate,
                    existingUri = synchronized(itemsMutex) {
                        mutableItems.values.firstOrNull {
                            it.status == DownloadStatus.COMPLETE &&
                                it.isPrivate == request.isPrivate &&
                                it.filename.equals(duplicate, true)
                        }?.contentUri
                    },
                )
                return@launch
            }
            proceedAfterDuplicateCheck(request, filename)
        }
    }

    private fun proceedAfterDuplicateCheck(request: ExternalDownloadRequest, filename: String) {
        val settings = settingsProvider()
        if (settings.needsConfirm) {
            _pendingConfirm.value = request.copy(filename = filename)
        } else {
            startFromRequest(request, filename)
        }
    }

    fun resolveDuplicate(action: DuplicateAction) {
        val prompt = _duplicatePrompt.value ?: return
        _duplicatePrompt.value = null
        when (action) {
            DuplicateAction.OPEN_EXISTING -> deleteDrained(prompt.request)
            DuplicateAction.CANCEL -> deleteDrained(prompt.request)
            DuplicateAction.DOWNLOAD_AGAIN -> {
                val baseName = resolveFilename(prompt.request)
                val deduped = DownloadFilenameResolver.deduplicate(
                    baseName,
                    storage.existingDisplayNames(),
                )
                proceedAfterDuplicateCheck(prompt.request, deduped)
            }
        }
    }

    fun confirmPending(filenameOverride: String? = null) {
        // One-shot: the pending request is consumed atomically so a double
        // tap (or a re-entrant composition) can never start two downloads.
        val request = synchronized(confirmLock) {
            val r = _pendingConfirm.value
            _pendingConfirm.value = null
            r
        } ?: return
        val name = DownloadFilenameResolver.sanitize(filenameOverride ?: request.filename)
        val deduped = DownloadFilenameResolver.deduplicate(name, storage.existingDisplayNames())
        startFromRequest(request, deduped)
    }

    fun cancelPending() {
        val request = synchronized(confirmLock) {
            val r = _pendingConfirm.value
            _pendingConfirm.value = null
            r
        } ?: return
        deleteDrained(request)
    }

    /** Manual URL entry from the Downloads page (no owning tab; non-private). */
    fun enqueueManualUrl(
        url: String,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    ) {
        ensureInitialized()
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        val cleanPid = profileId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
        handleExternal(
            ExternalDownloadRequest(
                requestId = UUID.randomUUID().toString(),
                tabId = "",
                url = trimmed,
                filename = DownloadFilenameResolver.resolve(trimmed, null, null),
                source = com.etched.browser.engineapi.ExternalDownloadSource.CONTEXT_MENU,
                profileId = cleanPid,
            )
        )
    }

    private fun resolveFilename(request: ExternalDownloadRequest): String {
        val cd = request.header("Content-Disposition")
        val mime = request.mimeType ?: request.header("Content-Type")?.substringBefore(';')?.trim()
        val sourceUrl = if (request.isHttp) request.url else ""
        val fromCd = DownloadFilenameResolver.extractContentDispositionFilename(cd)
        return when {
            fromCd != null -> DownloadFilenameResolver.refineForMime(fromCd, mime)
            request.filename.isNotBlank() && request.filename != "download" ->
                DownloadFilenameResolver.refineForMime(request.filename, mime)
            else -> DownloadFilenameResolver.resolve(sourceUrl, cd, mime)
        }
    }

    private fun deleteDrained(request: ExternalDownloadRequest) {
        request.captureState?.cancel()
        val path = request.drainedTempPath ?: return
        val isPrivate = request.isPrivate
        storeWriter.execute {
            runCatching { capturedResponseFile(path, isPrivate)?.delete() }
        }
    }

    private fun deleteCapturedPathAsync(path: String?, isPrivate: Boolean) {
        if (path == null) return
        storeWriter.execute {
            runCatching { capturedResponseFile(path, isPrivate)?.delete() }
        }
    }

    private fun capturedResponseFile(path: String, isPrivate: Boolean): File? = runCatching {
        val root = storage.responseStagingDir(isPrivate).canonicalFile
        val file = File(path).canonicalFile
        file.takeIf { it.parentFile == root }
    }.getOrNull()

    // ---- Lifecycle operations ----

    fun pause(id: String, reason: DownloadWaitReason = DownloadWaitReason.USER) {
        val current = item(id) ?: return
        captureStates[id]?.let { capture ->
            capture.pause()
            val paused = current.copy(status = DownloadStatus.PAUSED, waitReason = reason, speedBytesPerSec = 0L)
            update(paused)
            checkpoint(paused)
            updateService()
            return
        }
        controls[id]?.cancel()
        jobs[id]?.cancel()
        val paused = DownloadLifecycle.pause(current, reason) ?: current.copy(
            status = DownloadStatus.PAUSED, waitReason = reason,
        )
        update(paused.copy(speedBytesPerSec = 0L))
        checkpoint(paused.copy(speedBytesPerSec = 0L))
        updateService()
    }

    fun resume(id: String) {
        val current = item(id) ?: return
        if (current.status in DownloadStatus.RUNNING_OR_QUEUED) {
            if (isDebug) android.util.Log.d(TAG, "resume ignored (already active) id=$id status=${current.status}")
            return
        }
        if (current.status in DownloadStatus.TERMINAL && current.status != DownloadStatus.FAILED) return
        // DL-01: explicit user resume overrides the unmetered-only wait for this item.
        val resumed = DownloadLifecycle.userResume(current)
        captureStates[id]?.resume()
        update(resumed)
        checkpoint(resumed)
        launchTransfer(id)
    }

    fun resumeWaiting() {
        val network = networkProvider()
        synchronized(itemsMutex) { mutableItems.values.toList() }
            .filter { it.status == DownloadStatus.PAUSED && it.waitReason != DownloadWaitReason.USER }
            .filter { DownloadLifecycle.waitIsOver(it, network.available, network.metered) }
            .forEach {
                captureStates[it.id]?.resume()
                launchTransfer(it.id)
            }
    }

    fun cancel(id: String) {
        val current = item(id) ?: return
        controls[id]?.cancel()
        jobs[id]?.cancel()
        captureStates[id]?.cancel()
        val cancelled = current.copy(
            status = DownloadStatus.CANCELLED, waitReason = DownloadWaitReason.NONE,
            speedBytesPerSec = 0L, generation = generations.next(id),
            sourceTempPath = null, capturePending = false,
        )
        cleanupPartial(current, deletePart = true)
        deleteCapturedPathAsync(current.sourceTempPath, current.isPrivate)
        activeParts.remove(id)
        update(cancelled)
        checkpoint(cancelled)
        captureStates.remove(id)
        notificationSink.remove(id)
        notificationQueue.clear(id)
        updateService()
    }

    fun requeue(id: String) {
        val current = item(id) ?: return
        if (current.status == DownloadStatus.COMPLETE) return
        controls[id]?.cancel()
        jobs[id]?.cancel()
        captureStates[id]?.cancel()
        captureStates.remove(id)
        cleanupPartial(current)
        activeParts.remove(id)
        val fresh = current.copy(
            status = DownloadStatus.QUEUED, bytesDownloaded = 0L, retryAttempt = 0,
            failure = null, partMap = null, completedPartsMask = 0L, partOffsets = "",
            speedBytesPerSec = 0L, etag = null, lastModified = null,
        )
        update(fresh)
        checkpoint(fresh)
        launchTransfer(id, caller = "requeue", force = true)
    }

    fun delete(id: String) {
        val current = item(id) ?: return
        controls[id]?.cancel()
        jobs[id]?.cancel()
        captureStates[id]?.cancel()
        captureStates.remove(id)
        cleanupPartial(current, deletePart = true)
        deleteCapturedPathAsync(current.sourceTempPath, current.isPrivate)
        current.contentUri?.let { uriStr ->
            runCatching { Uri.parse(uriStr) }.getOrNull()?.let { uri -> storage.delete(uri) }
        }
        activeParts.remove(id)
        evictTransferMaps(id)
        synchronized(itemsMutex) { mutableItems.remove(id) }
        checkpointDelete(id)
        notificationSink.remove(id)
        notificationQueue.clear(id)
        publish()
        updateService()
    }

    /** Rename a completed file in MediaStore (display name) and in-state. */
    fun rename(id: String, newName: String) {
        val current = item(id) ?: return
        val sanitized = DownloadFilenameResolver.sanitize(newName)
        val actualName = current.contentUri?.let { uriStr ->
            runCatching { Uri.parse(uriStr) }.getOrNull()?.let { storage.rename(it, sanitized) }
        } ?: sanitized
        val resolvedMime = DownloadFilenameResolver.mimeTypeForFilename(actualName)
        val renamed = current.copy(filename = actualName, mimeType = resolvedMime)
        update(renamed)
        checkpoint(renamed)
    }

    fun setSpeedLimit(id: String, bytesPerSec: Long) {
        val current = item(id) ?: return
        update(current.copy(speedLimitBytesPerSec = bytesPerSec.coerceAtLeast(0L)))
    }

    fun setParts(id: String, parts: Int) {
        val current = item(id) ?: return
        update(current.copy(multithreadingParts = parts.coerceAtLeast(0)))
    }

    fun clearFinished() {
        val finishedIds = synchronized(itemsMutex) {
            mutableItems.values.filter { it.status == DownloadStatus.COMPLETE || it.status == DownloadStatus.FAILED }
                .map { it.id }
        }
        finishedIds.forEach { delete(it) }
    }

    fun clearFinishedForProfile(profileId: String) {
        val cleanPid = profileId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
        val finishedIds = synchronized(itemsMutex) {
            mutableItems.values
                .filter {
                    (it.status == DownloadStatus.COMPLETE || it.status == DownloadStatus.FAILED) &&
                        (it.isPrivate || it.profileId == cleanPid)
                }
                .map { it.id }
        }
        finishedIds.forEach { delete(it) }
    }

    fun deleteForProfile(profileId: String) {
        val cleanPid = profileId.trim()
        if (cleanPid.isEmpty() || cleanPid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return
        val ids = synchronized(itemsMutex) {
            mutableItems.values
                .filter { !it.isPrivate && it.profileId == cleanPid }
                .map { it.id }
        }
        ids.forEach { delete(it) }
    }

    /** Explicit tab close cancels its transfers; private items become FAILED("interrupted"). */
    fun cancelTransfersForTab(tabId: String) {
        val affected = synchronized(itemsMutex) { mutableItems.values.filter { it.tabId == tabId } }
        // DL-14: private items are purged on session close regardless of status —
        // completed private downloads must not linger in the list after the tab closes.
        var purgedAny = false
        _pendingConfirm.value?.takeIf { it.isPrivate && it.tabId == tabId }?.let {
            _pendingConfirm.value = null
            deleteDrained(it)
        }
        _duplicatePrompt.value?.takeIf { it.request.isPrivate && it.request.tabId == tabId }?.let {
            _duplicatePrompt.value = null
            deleteDrained(it.request)
        }
        for (item in affected.filter { it.isPrivate }) {
            controls[item.id]?.cancel()
            jobs[item.id]?.cancel()
            captureStates[item.id]?.cancel()
            cleanupPartial(item, deletePart = true)
            deleteCapturedPathAsync(item.sourceTempPath, item.isPrivate)
            captureStates.remove(item.id)
            synchronized(itemsMutex) { mutableItems.remove(item.id) }
            notificationSink.remove(item.id)
            notificationQueue.clear(item.id)
            purgedAny = true
        }
        if (purgedAny) publish()
        for (item in affected.filter { !it.isPrivate }) {
            if (item.status in DownloadStatus.TERMINAL) continue
            captureStates[item.id]?.cancel()
            if (item.capturePending) {
                failCapture(
                    item.id,
                    item,
                    "Interrupted while saving the browser response; start the download again.",
                )
                continue
            }
            controls[item.id]?.cancel()
            jobs[item.id]?.cancel()
            val failed = item.copy(
                status = DownloadStatus.FAILED,
                failure = DownloadFailure(FailureKind.TRANSIENT, null, "interrupted"),
                retryEnabled = ResumeEligibility.isHttpUrl(item.url),
                speedBytesPerSec = 0L,
                generation = generations.next(item.id),
            )
            cleanupPartial(item, deletePart = item.isPrivate)
            update(failed)
            if (!item.isPrivate) checkpoint(failed)
            if (item.isPrivate) {
                synchronized(itemsMutex) { mutableItems.remove(item.id) }
                publish()
            }
        }
        updateService()
    }

    fun pauseAllForTimeout() {
        synchronized(itemsMutex) { mutableItems.values.toList() }
            .filter { it.status in DownloadStatus.RUNNING_OR_QUEUED }
            .forEach { item ->
                val capture = captureStates[item.id]
                if (item.capturePending && capture != null && !capture.isFinished) {
                    capture.cancel()
                    captureStates.remove(item.id)
                    failCapture(
                        item.id,
                        item,
                        "Interrupted by system timeout; start the download again.",
                    )
                    return@forEach
                }
                controls[item.id]?.cancel()
                jobs[item.id]?.cancel()
                capture?.pause()
                val paused = item.copy(
                    status = DownloadStatus.PAUSED,
                    waitReason = DownloadWaitReason.SYSTEM,
                    speedBytesPerSec = 0L,
                    generation = generations.next(item.id),
                )
                update(paused)
                checkpoint(paused)
            }
        updateService()
    }

    fun hasSegmentedActive(): Boolean = synchronized(itemsMutex) {
        mutableItems.values.any { it.splitParts > 1 && it.status in DownloadStatus.ACTIVELY_WORKING }
    }

    fun activeCount(): Int = synchronized(itemsMutex) {
        mutableItems.values.count { it.status in DownloadStatus.RUNNING_OR_QUEUED }
    }

    // ---- Transfer execution ----

    private fun startFromRequest(request: ExternalDownloadRequest, filename: String) {
        val active = ActiveDownloadPolicy.findActive(
            synchronized(itemsMutex) { mutableItems.values.toList() },
            request.url, request.isPrivate,
        )
        if (active != null) {
            if (isDebug) android.util.Log.d(TAG, "already downloading (same source) id=${active.id}")
            deleteDrained(request)
            onAlreadyDownloading(filename)
            return
        }
        val now = System.currentTimeMillis()
        val host = runCatching { Uri.parse(request.url).host }.getOrNull().orEmpty()
        val item = DownloadItem(
            id = UUID.randomUUID().toString(),
            url = if (request.drainedTempPath != null) request.url else request.url,
            filename = filename,
            mimeType = request.mimeType ?: request.header("Content-Type")?.substringBefore(';')?.trim(),
            totalBytes = request.totalBytes,
            status = if (request.captureState?.isFinished == false) DownloadStatus.DOWNLOADING else DownloadStatus.QUEUED,
            etag = request.etag,
            lastModified = request.lastModified,
            host = host,
            createdAt = now,
            referer = request.referer,
            userAgent = request.userAgent,
            isPrivate = request.isPrivate,
            unmeteredOnly = settingsProvider().unmeteredOnly,
            tabId = request.tabId,
            profileId = request.profileId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID },
            sourceTempPath = request.drainedTempPath,
            capturePending = request.captureState?.isFinished == false,
            generation = 0L,
        )
        val captureError = request.captureError ?: request.captureState?.error
        if (captureError != null) {
            request.captureState?.cancel()
            request.drainedTempPath?.let { capturedResponseFile(it, request.isPrivate)?.delete() }
            val failed = item.copy(
                status = DownloadStatus.FAILED,
                sourceTempPath = null,
                capturePending = false,
                failure = DownloadFailure(
                    FailureKind.TRANSIENT,
                    request.statusCode.takeIf { it > 0 },
                    captureError,
                ),
                retryEnabled = false,
            )
            synchronized(itemsMutex) { mutableItems[failed.id] = failed }
            publish()
            checkpoint(failed)
            notificationSink.onItem(failed)
            onDownloadFailed(failed)
            return
        }
        synchronized(itemsMutex) { mutableItems[item.id] = item }
        request.captureState?.takeUnless { it.isFinished }?.let { captureStates[item.id] = it }
        publish()
        val capture = request.captureState?.takeUnless { it.isFinished }
        if (capture != null) checkpointCapture(item, capture) else checkpoint(item)
        launchTransfer(item.id)
        onDownloadStarted(item)
    }

    private val hostWaitAttempts = ConcurrentHashMap<String, Int>()

    // DL-11: item ids that already used their one clean-restart after a validator mismatch.
    private val validatorRestarted: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // DL-05: every pending MediaStore URI created for an item (retries create new ones);
    // terminal cleanup deletes all of them so no .pending file is orphaned.
    private val pendingUris = ConcurrentHashMap<String, MutableSet<String>>()

    private fun trackPendingUri(id: String, uri: Uri) {
        pendingUris.computeIfAbsent(id) { ConcurrentHashMap.newKeySet() }.add(uri.toString())
    }

    /**
     * The ONLY entry point that starts a transfer worker. Single-flight per id:
     * external callers are skipped while a job is already active; internal
     * relaunches (force) first cancel the previous TransferControl — closing
     * its HTTP bodies — so a superseded generation stops transferring instead
     * of running invisibly alongside its replacement.
     */
    /**Admits QUEUED items (oldest first) while concurrency slots are free. */
    private fun promoteQueued() {
        resumeWaiting()
        val limit = settingsProvider().maxConcurrent.coerceAtLeast(1)
        if (transferSlots.size >= limit) return
        val queued = synchronized(itemsMutex) { mutableItems.values.toList() }
            .filter { it.status == DownloadStatus.QUEUED }
            .sortedBy { it.createdAt }
        for (queuedItem in queued) {
            if (transferSlots.size >= limit) break
            if (jobs[queuedItem.id]?.isActive == true) continue
            launchTransfer(queuedItem.id, caller = "promote")
        }
    }

    private fun launchTransfer(id: String, caller: String = "internal", force: Boolean = false) {
        val current = item(id) ?: return
        val existing = jobs[id]
        if (!force && existing != null && existing.isActive) {
            if (isDebug) android.util.Log.d(TAG, "launchTransfer skipped (already running) id=$id caller=$caller")
            return
        }
        // Global concurrency limit: excess items stay QUEUED until a slot
        // frees (promoteQueued runs from worker finally / reconcile).
        val limit = settingsProvider().maxConcurrent.coerceAtLeast(1)
        if (!transferSlots.containsKey(id) && transferSlots.size >= limit) {
            if (isDebug) android.util.Log.d(TAG, "queued (concurrency limit $limit) id=$id caller=$caller")
            return
        }
        if (isDebug) android.util.Log.d(TAG, "launchTransfer id=$id caller=$caller force=$force status=${current.status}")
        controls[id]?.cancel()
        val generation = generations.next(id)
        val control = TransferControl()
        controls[id] = control
        transferSlots[id] = generation
        existing?.cancel()
        jobs[id] = scope.launch {
            // DL-07: foreground service must come up when a transfer starts, not only
            // when one finishes (updateService was previously only called from finally).
            updateService()
            try {
                runTransfer(id, generation, control)
            } catch (e: DownloadCancelledException) {
                // pause/cancel already recorded the terminal/wait state
            } catch (t: Throwable) {
                if (t is ValidatorMismatchException && generations.isCurrent(id, generation) &&
                    validatorRestarted.add(id)
                ) {
                    // DL-11: file changed mid-resume — discard progress and restart clean
                    // as a single-stream download (no ranges/validators to mismatch).
                    val current = item(id)
                    if (current != null) {
                        cleanupPartial(current, deletePart = true)
                        val fresh = current.copy(
                            bytesDownloaded = 0L, partMap = null, completedPartsMask = 0L,
                            partOffsets = "", etag = null, lastModified = null,
                            contentUri = null, splitParts = 0, multithreadingParts = 1,
                        )
                        update(fresh)
                        checkpoint(fresh)
                        launchTransfer(id, caller = "validator-restart", force = true)
                    }
                } else if (generations.isCurrent(id, generation)) {
                    failWithRetry(id, generation, t.toDownloadFailure(), t)
                }
            } finally {
                if (controls[id] === control) controls.remove(id)
                if (transferSlots[id] == generation) transferSlots.remove(id)
                promoteQueued()
                updateService()
            }
        }
    }

    private suspend fun runTransfer(id: String, generation: Long, control: TransferControl) {
        val initial = item(id) ?: return
        if (!generations.isCurrent(id, generation)) {
            if (isDebug) android.util.Log.d(TAG, "runTransfer dropped (stale generation) id=$id")
            return
        }
        ensureInitialized()
        globalLimiter.updateLimit(settingsProvider().globalSpeedLimitBytesPerSec)

        if (initial.capturePending) {
            val capture = captureStates[id]
            if (capture == null) {
                failCapture(
                    id,
                    initial,
                    "Interrupted while saving the browser response; start the download again.",
                )
                return
            }
            var lastSampleAt = System.currentTimeMillis()
            var lastSampleBytes = initial.bytesDownloaded
            var lastCheckpointAt = lastSampleAt
            while (!capture.isFinished) {
                if (control.isCancelled) throw DownloadCancelledException()
                val current = item(id) ?: return
                if (current.status == DownloadStatus.PAUSED) {
                    delay(250L)
                    continue
                }
                val now = System.currentTimeMillis()
                val copied = capture.bytesCopied
                val elapsed = (now - lastSampleAt).coerceAtLeast(1L)
                val speed = if (copied >= lastSampleBytes) ((copied - lastSampleBytes) * 1000L) / elapsed else 0L
                val progressed = current.copy(
                    status = DownloadStatus.DOWNLOADING,
                    bytesDownloaded = copied,
                    totalBytes = capture.expectedBytes.takeIf { it > 0L } ?: current.totalBytes,
                    speedBytesPerSec = speed,
                )
                update(progressed)
                if (now - lastCheckpointAt >= CHECKPOINT_INTERVAL_MS) {
                    checkpoint(progressed)
                    lastCheckpointAt = now
                }
                if (now - lastSampleAt >= 1000L) {
                    lastSampleAt = now
                    lastSampleBytes = copied
                }
                delay(500L)
            }
            if (capture.error != null) {
                failCapture(id, item(id) ?: initial, capture.error!!)
                return
            }
            val captured = (item(id) ?: initial).copy(
                capturePending = false,
                bytesDownloaded = capture.bytesCopied,
                totalBytes = capture.expectedBytes.takeIf { it > 0L } ?: capture.bytesCopied,
                speedBytesPerSec = 0L,
            )
            update(captured)
            checkpoint(captured)
            captureStates.remove(id)
        }

        // Captured browser response: use the exact body received by GeckoView.
        initial.sourceTempPath?.let { path ->
            val file = capturedResponseFile(path, initial.isPrivate)
            if (file?.isFile == true) {
                val latest = item(id) ?: initial
                val headerBytes = FileInputStream(file).use { input ->
                    val buffer = ByteArray(64)
                    val count = input.read(buffer)
                    if (count > 0) buffer.copyOf(count) else ByteArray(0)
                }
                val (correctedName, correctedMime) = DownloadFilenameResolver.resolveFinalFilenameAndMime(
                    latest.filename,
                    latest.mimeType,
                    headerBytes,
                )
                if (correctedName != latest.filename || correctedMime != latest.mimeType) {
                    val refined = latest.copy(filename = correctedName, mimeType = correctedMime)
                    update(refined)
                    checkpoint(refined)
                }
                commitDrained(id, generation, file)
                return
            }
            failTerminal(
                id,
                generation,
                DownloadFailure(FailureKind.TRANSIENT, null, "Captured response is unavailable; start the download again."),
            )
            return
        }

        val settings = settingsProvider()
        val network = networkProvider()
        if (isDebug) {
            android.util.Log.d(
                "etched.download",
                "dispatch available=${network.available} metered=${network.metered} " +
                    "unmeteredOnly=${settings.unmeteredOnly}/${initial.unmeteredOnly}",
            )
        }
        if (!network.available) {
            parkPaused(id, generation, DownloadWaitReason.OFFLINE)
            return
        }
        if (settings.unmeteredOnly && initial.unmeteredOnly && network.metered) {
            parkPaused(id, generation, DownloadWaitReason.UNMETERED_ONLY)
            return
        }
        if (!storage.hasFreeSpace(initial.totalBytes)) {
            failTerminal(id, generation, DownloadFailure(FailureKind.DISK_FULL, null, "Not enough free space"))
            return
        }

        update(initial.copy(status = DownloadStatus.CONNECTING, generation = generation))
        val engine = DownloadTransferEngine(
            transportProvider(), stallMonitor,
            connectionGate = connectionGateFor(initial.host),
        )
        val host = initial.host
        if (!hostLimiter.tryAcquire(host)) {
            // Host saturated: wait briefly in QUEUED rather than failing, but
            // never loop forever invisibly — give up to FAILED after the cap.
            val attempts = (hostWaitAttempts[id] ?: 0) + 1
            hostWaitAttempts[id] = attempts
            if (attempts > HOST_WAIT_MAX_ATTEMPTS) {
                hostWaitAttempts.remove(id)
                failTerminal(
                    id, generation,
                    DownloadFailure(FailureKind.TRANSIENT, null, "Server busy, please retry"),
                )
                return
            }
            update(initial.copy(status = DownloadStatus.QUEUED, generation = generation))
            delay(HOST_RETRY_DELAY_MS)
            if (generations.isCurrent(id, generation)) launchTransfer(id, caller = "host-wait", force = true)
            return
        }
        hostWaitAttempts.remove(id)
        try {
            val request = DownloadRequest(
                url = initial.url,
                referer = initial.referer,
                userAgent = initial.userAgent,
                isPrivate = initial.isPrivate,
            )
            val resumable = ResumeEligibility.canResume(initial, sameProcess = true)
            val startOffset = if (resumable) initial.bytesDownloaded else 0L
            val probe = try {
                kotlinx.coroutines.withTimeoutOrNull(PROBE_WAIT_TIMEOUT_MS) {
                    engine.probe(request.copy(headers = validatorHeaders(initial, resumable)), control = control)
                } ?: throw IllegalStateException("Timed out connecting to server")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (DownloadLifecycle.shouldFallBackToSingle(true, initial.bytesDownloaded, resumable)) {
                    if (isDebug) {
                        android.util.Log.d(
                            "etched.download",
                            "probe failed (${t.javaClass.simpleName}), falling back to single-stream",
                        )
                    }
                    ProbeResult(
                        statusCode = -1,
                        totalBytes = initial.totalBytes,
                        etag = null,
                        lastModified = null,
                        acceptsRanges = false,
                        contentEncoding = null,
                        finalUri = initial.url,
                        contentDisposition = null,
                        contentType = initial.mimeType,
                    )
                } else {
                    throw t
                }
            }
            val total = when {
                probe.totalBytes > 0L -> probe.totalBytes
                initial.totalBytes > 0L -> initial.totalBytes
                else -> -1L
            }
            val validator = probe.etag ?: probe.lastModified
            // DL-13: context-menu/manual downloads start with a crude URL-segment name;
            // refine it from the probe response's Content-Disposition before any file
            // is created, so the saved file gets the server-provided name.
            if (initial.bytesDownloaded <= 0L) {
                val refined = DownloadFilenameResolver.resolve(
                    initial.url, probe.contentDisposition, probe.contentType ?: initial.mimeType,
                )
                val resolvedMime = DownloadFilenameResolver.mimeTypeForFilename(refined)
                if (refined != initial.filename || resolvedMime != initial.mimeType) {
                    val renamed = (item(id) ?: initial).copy(
                        filename = refined,
                        mimeType = resolvedMime,
                    )
                    update(renamed)
                    checkpoint(renamed)
                }
            }
            if (!generations.isCurrent(id, generation)) {
                if (isDebug) android.util.Log.d(TAG, "runTransfer dropped after probe (stale generation) id=$id")
                return
            }
            val manualParts = initial.multithreadingParts
            val parts = if (total > 0L) {
                DownloadAutoTuner.chooseParts(total, if (manualParts > 0) manualParts else settings.manualParts)
            } else 1

            if (probe.acceptsRanges && total > 0L && parts > 1) {
                runSegmented(id, generation, control, engine, request, total, validator, parts, resumable)
            } else {
                runSingle(id, generation, control, engine, request, total, validator, startOffset, resumable)
            }
        } finally {
            hostLimiter.release(host)
            if (jobs[id]?.isActive != true) {
                jobs.remove(id)
            }
        }
    }

    private fun validatorHeaders(item: DownloadItem, resumable: Boolean): Map<String, String> {
        if (!resumable || item.bytesDownloaded <= 0L) return emptyMap()
        val validator = item.etag ?: item.lastModified ?: return emptyMap()
        return mapOf("If-Range" to validator)
    }

    private suspend fun runSingle(
        id: String,
        generation: Long,
        control: TransferControl,
        engine: DownloadTransferEngine,
        request: DownloadRequest,
        total: Long,
        validator: String?,
        startOffset: Long,
        resumable: Boolean,
    ) {
        var current = item(id) ?: return
        val meter = TransferMeter(id, SpeedLimiter(current.speedLimitBytesPerSec), globalLimiter)
        val sampler = samplers.getOrPut(id) { SpeedSampler(initialBytes = startOffset) }

        // Resume into an existing pending item only when its fd is seekable; else fresh.
        val existingUri = current.contentUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val useExisting = resumable && startOffset > 0L && existingUri != null &&
            storage.probeSeekable(existingUri)
        val sinkUri: Uri
        val sink: DownloadSink
        val effectiveOffset: Long
        if (useExisting) {
            sinkUri = existingUri
            sink = checkNotNull(storage.openFdSink(sinkUri)) { "seekable sink vanished" }
            effectiveOffset = startOffset
        } else {
            if (existingUri != null) storage.delete(existingUri)
            val name = DownloadFilenameResolver.deduplicate(current.filename, storage.existingDisplayNames())
            val resolvedMime = DownloadFilenameResolver.mimeTypeForFilename(name)
            sinkUri = checkNotNull(storage.createPending(name, resolvedMime)) { "MediaStore create failed" }
            trackPendingUri(id, sinkUri)
            sink = checkNotNull(storage.openSink(sinkUri)) { "MediaStore open failed" }
            effectiveOffset = 0L
            val pendingName = storage.queryDisplayName(sinkUri) ?: name
            current = current.copy(
                contentUri = sinkUri.toString(),
                filename = pendingName,
                mimeType = DownloadFilenameResolver.mimeTypeForFilename(pendingName),
            )
            update(current)
            checkpoint(current)
        }

        val headers = validatorHeaders(current, resumable && effectiveOffset > 0L)
        update(current.copy(status = DownloadStatus.DOWNLOADING, totalBytes = total, generation = generation))
        try {
            val outcome = engine.downloadSingle(
                request = request.copy(headers = headers),
                sink = sink,
                startOffset = effectiveOffset,
                expectedTotal = total,
                control = control,
                meter = meter,
                transferId = id,
                onProgress = { bytes ->
                    onTransferProgress(id, generation, bytes, total, sampler, null)
                    bytes
                },
            )
            sink.close()
            if (storage.probeSeekable(sinkUri) || true) storage.publish(sinkUri)
            val latestItem = item(id) ?: current
            val actualName = storage.queryDisplayName(sinkUri) ?: latestItem.filename
            val finalMime = DownloadFilenameResolver.mimeTypeForFilename(actualName)
            val done = latestItem.copy(
                status = DownloadStatus.COMPLETE,
                bytesDownloaded = outcome.bytesWritten + effectiveOffset,
                totalBytes = if (total > 0L) total else outcome.bytesWritten + effectiveOffset,
                etag = outcome.etag ?: validator ?: current.etag,
                lastModified = outcome.lastModified ?: current.lastModified,
                contentUri = sinkUri.toString(),
                filename = actualName,
                mimeType = finalMime,
                completedAt = System.currentTimeMillis(),
                speedBytesPerSec = 0L,
                finalizingProgress = 100,
            )
            update(done)
            checkpoint(done)
            onDownloadCompleted(done)
        } catch (e: CancellationException) {
            runCatching { sink.close() }
            throw e
        } catch (t: Throwable) {
            runCatching { sink.close() }
            throw t
        }
    }

    private suspend fun runSegmented(
        id: String,
        generation: Long,
        control: TransferControl,
        engine: DownloadTransferEngine,
        request: DownloadRequest,
        total: Long,
        validator: String?,
        partCount: Int,
        resumable: Boolean,
    ) {
        var current = item(id) ?: return
        val partFile = storage.partFileFor(id)
        val existingParts = if (resumable && partFile.exists()) {
            current.partMap?.let { PartMap.decode(it, total) }
        } else null
        val parts: MutableList<PartRange> = existingParts ?: PartMap.equal(total, partCount).also {
            preallocate(partFile, total)
        }
        activeParts[id] = parts
        val meter = TransferMeter(id, SpeedLimiter(current.speedLimitBytesPerSec), globalLimiter)
        val sampler = samplers.getOrPut(id) { SpeedSampler(initialBytes = parts.sumOf { it.done.get() }) }

        update(
            current.copy(
                status = DownloadStatus.DOWNLOADING, totalBytes = total,
                splitParts = partCount, generation = generation,
                etag = validator ?: current.etag,
            )
        )
        // DL-08: segmented state is only known now; re-evaluate service/job scheduling
        // so the user-initiated data-transfer job engages for long segmented transfers.
        updateService()
        val sink = FilePartSink(partFile)
        try {
            engine.downloadSegmented(
                request = request,
                sink = sink,
                parts = parts,
                totalBytes = total,
                validator = if (resumable) (current.etag ?: current.lastModified) else validator,
                control = control,
                meter = meter,
                transferId = id,
                onProgress = { bytes ->
                    val done = parts.sumOf { it.done.get() }
                    onTransferProgress(id, generation, done, total, sampler, parts)
                },
            )
        } finally {
            runCatching { sink.close() }
        }
        // Verify completeness before publishing anything.
        val downloadedNow = parts.sumOf { it.done.get() }
        if (downloadedNow != total || partFile.length() != total) {
            throw IOException("length mismatch: expected $total got ${partFile.length()}")
        }
        // FINALIZING: commit .part -> MediaStore (probe seekable direct-write is
        // handled by the single-stream path; segmented always commits via copy).
        var fin = (item(id) ?: current).copy(status = DownloadStatus.FINALIZING, generation = generation)
        update(fin)
        val displayName = DownloadFilenameResolver.deduplicate(fin.filename, storage.existingDisplayNames())
        if (!storage.hasFreeSpace(partFile.length())) {
            failTerminal(id, generation, DownloadFailure(FailureKind.DISK_FULL, null, "Not enough free storage"))
            return
        }
        val commitMime = DownloadFilenameResolver.mimeTypeForFilename(displayName)
        val uri = withContext(Dispatchers.IO) {
            storage.commitPartFile(partFile, displayName, commitMime) { pct ->
                val cur = item(id)
                if (cur != null && generations.isCurrent(id, generation)) {
                    update(cur.copy(finalizingProgress = pct))
                }
            }
        } ?: throw IOException("MediaStore commit failed")
        partFile.delete()
        activeParts.remove(id)
        val actualName = storage.queryDisplayName(uri) ?: displayName
        val finalMime = DownloadFilenameResolver.mimeTypeForFilename(actualName)
        val done = (item(id) ?: fin).copy(
            status = DownloadStatus.COMPLETE,
            bytesDownloaded = total,
            contentUri = uri.toString(),
            filename = actualName,
            mimeType = finalMime,
            completedAt = System.currentTimeMillis(),
            speedBytesPerSec = 0L,
            finalizingProgress = 100,
            partMap = PartMap.encode(parts),
        )
        update(done)
        checkpoint(done)
        onDownloadCompleted(done)
    }

    private suspend fun commitDrained(id: String, generation: Long, file: File) {
        val current = item(id) ?: return
        update(current.copy(status = DownloadStatus.FINALIZING, totalBytes = file.length(), generation = generation))
        val displayName = DownloadFilenameResolver.deduplicate(current.filename, storage.existingDisplayNames())
        if (!storage.hasFreeSpace(file.length())) {
            deleteCapturedPathAsync(current.sourceTempPath ?: file.absolutePath, current.isPrivate)
            failTerminal(id, generation, DownloadFailure(FailureKind.DISK_FULL, null, "Not enough free storage"))
            return
        }
        val commitMime = DownloadFilenameResolver.mimeTypeForFilename(displayName)
        val uri = withContext(Dispatchers.IO) {
            storage.commitPartFile(file, displayName, commitMime) { pct ->
                val cur = item(id)
                if (cur != null && generations.isCurrent(id, generation)) {
                    update(cur.copy(finalizingProgress = pct))
                }
            }
        }
        val drainedLength = file.length()
        if (uri == null) {
            failTerminal(id, generation, DownloadFailure(FailureKind.TRANSIENT, null, "commit failed"))
            return
        }
        val actualName = storage.queryDisplayName(uri) ?: displayName
        val finalMime = DownloadFilenameResolver.mimeTypeForFilename(actualName)
        val done = (item(id) ?: current).copy(
            status = DownloadStatus.COMPLETE,
            bytesDownloaded = drainedLength,
            totalBytes = drainedLength,
            contentUri = uri.toString(),
            sourceTempPath = null,
            filename = actualName,
            mimeType = finalMime,
            completedAt = System.currentTimeMillis(),
            finalizingProgress = 100,
        )
        update(done)
        if (DownloadPrivacyPolicy.shouldPersist(done)) {
            storeWriter.execute {
                try {
                    store.upsert(done)
                } catch (e: Throwable) {
                    android.util.Log.e(TAG, "Could not persist completed download row id=$id", e)
                } finally {
                    runCatching { file.delete() }
                }
            }
        } else {
            storeWriter.execute { runCatching { file.delete() } }
        }
        onDownloadCompleted(done)
    }

    private fun failCapture(id: String, current: DownloadItem, message: String) {
        if (current.status == DownloadStatus.FAILED && !current.capturePending) return
        current.sourceTempPath?.let { capturedResponseFile(it, current.isPrivate)?.delete() }
        captureStates.remove(id)
        val failed = current.copy(
            status = DownloadStatus.FAILED,
            capturePending = false,
            sourceTempPath = null,
            failure = DownloadFailure(FailureKind.TRANSIENT, null, message),
            retryEnabled = false,
            speedBytesPerSec = 0L,
        )
        update(failed)
        checkpoint(failed)
        onDownloadFailed(failed)
        updateService()
    }

    private fun onTransferProgress(
        id: String,
        generation: Long,
        bytes: Long,
        total: Long,
        sampler: SpeedSampler,
        parts: List<PartRange>?,
    ) {
        if (!generations.isCurrent(id, generation)) return
        val current = item(id) ?: return
        val speed = sampler.sample(bytes)
        val now = System.currentTimeMillis()
        val updated = current.copy(
            bytesDownloaded = bytes,
            totalBytes = if (total > 0L) total else current.totalBytes,
            speedBytesPerSec = speed,
            partMap = parts?.let { PartMap.encode(it) } ?: current.partMap,
            partProgress = parts?.map { (it.done.get().toDouble() / it.length.toDouble()).toFloat() }
                ?: current.partProgress,
        )
        update(updated)
        if (now - (lastCheckpointMs[id] ?: 0L) >= CHECKPOINT_INTERVAL_MS) {
            lastCheckpointMs[id] = now
            checkpoint(updated)
        }
        for (due in notificationQueue.offerItems(updated, now)) {
            notificationSink.onItem(due)
        }
    }

    private fun parkPaused(id: String, generation: Long, reason: DownloadWaitReason) {
        val current = item(id) ?: return
        if (!generations.isCurrent(id, generation)) return
        val paused = current.copy(
            status = DownloadStatus.PAUSED, waitReason = reason,
            generation = generation, speedBytesPerSec = 0L,
        )
        update(paused)
        checkpoint(paused)
    }

    private suspend fun failWithRetry(id: String, generation: Long, failure: DownloadFailure, cause: Throwable) {
        if (!generations.isCurrent(id, generation)) return
        val current = item(id) ?: return
        if (controlCancelled(id)) return
        val settings = settingsProvider()
        val network = networkProvider()
        val resumable = ResumeEligibility.canResume(current, sameProcess = true)
        val decision = DownloadRetryPolicy.decide(
            failure = failure,
            attempt = current.retryAttempt + 1,
            settings = RetrySettings(maxAttempts = settings.maxRetries),
            networkAvailable = network.available,
            resumable = resumable,
            retryAfterSeconds = (cause as? DownloadTransferEngine.HttpStatusException)?.retryAfterSeconds,
        )
        when (decision) {
            is RetryDecision.WaitForNetwork -> parkPaused(id, generation, DownloadWaitReason.OFFLINE)
            is RetryDecision.RetryAfter -> {
                val retrying = current.copy(
                    status = DownloadStatus.RETRYING,
                    retryAttempt = current.retryAttempt + 1,
                    retryDelaySec = decision.delaySeconds,
                    failure = failure,
                    generation = generation,
                    speedBytesPerSec = 0L,
                )
                update(retrying)
                checkpoint(retrying)
                delay(decision.delaySeconds * 1000L)
                if (generations.isCurrent(id, generation) && !controlCancelled(id)) {
                    val still = item(id)
                    if (still != null && still.status == DownloadStatus.RETRYING) {
                        update(still.copy(retryDelaySec = 0L))
                        launchTransfer(id, caller = "retry-after", force = true)
                    }
                }
            }
            is RetryDecision.GiveUp -> failTerminal(id, generation, failure)
        }
    }

    private fun controlCancelled(id: String): Boolean = controls[id]?.isCancelled == true

    private fun failTerminal(id: String, generation: Long, failure: DownloadFailure) {
        val current = item(id) ?: return
        if (!generations.isCurrent(id, generation)) return
        cleanupPartial(current, deletePart = true)
        evictTransferMaps(id)
        val failed = current.copy(
            status = DownloadStatus.FAILED, failure = failure,
            speedBytesPerSec = 0L, generation = generation,
        )
        update(failed)
        checkpoint(failed)
        updateService()
        onDownloadFailed(failed)
    }

    private fun cleanupPartial(item: DownloadItem, deletePart: Boolean = false) {
        // DL-09: terminal paths (cancel/fail/delete) must also remove the segmented
        // .part file; previously only successful commits deleted it, leaking storage.
        if (deletePart) {
            runCatching { storage.partFileFor(item.id).delete() }
            activeParts.remove(item.id)
        }
        // Pending MediaStore items are invisible; delete them on failure/cancel.
        // Completed items keep their publicUri (delete() handles removal explicitly).
        if (item.status != DownloadStatus.COMPLETE) {
            val targets = mutableSetOf<String>()
            item.contentUri?.let { targets += it }
            pendingUris[item.id]?.let { targets += it }
            if (item.partMap == null || activeParts[item.id] == null) {
                targets.forEach { uriStr ->
                    runCatching { Uri.parse(uriStr) }.getOrNull()?.let { storage.delete(it) }
                }
                pendingUris.remove(item.id)
            }
        }
    }

    private fun update(item: DownloadItem) {
        val previous = synchronized(itemsMutex) { mutableItems.put(item.id, item) }
        if (previous != null &&
            (previous.status != item.status || previous.waitReason != item.waitReason ||
                previous.failure?.kind != item.failure?.kind)
        ) {
            if (isDebug) {
                android.util.Log.d(
                    "etched.download",
                    "state ${previous.status}->${item.status} wait=${item.waitReason} " +
                        "fail=${item.failure?.kind} bytes=${item.bytesDownloaded} " +
                        "host=${if (item.isPrivate) "private" else item.host}",
                )
            }
        }
        publish()
        if (item.status in DownloadStatus.RUNNING_OR_QUEUED || item.status == DownloadStatus.PAUSED) {
            for (due in notificationQueue.offerItems(item, System.currentTimeMillis())) {
                notificationSink.onItem(due)
            }
        } else if (item.status in DownloadStatus.TERMINAL) {
            for (due in notificationQueue.offerItems(item, System.currentTimeMillis())) {
                notificationSink.onItem(due)
            }
        }
    }

    private fun publish() {
        _downloads.value = synchronized(itemsMutex) {
            mutableItems.values.sortedByDescending { it.createdAt }
        }
    }

    // DL-03: checkpoint writes go through a single-thread writer so UI-thread callers
    // (pause/resume/cancel tap handlers) never do disk IO on the main thread, while
    // write order is preserved (FIFO) exactly as if called synchronously.
    private val storeWriter = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "etched-download-store").apply { isDaemon = true }
    }

    private fun checkpoint(item: DownloadItem) {
        if (DownloadPrivacyPolicy.shouldPersist(item)) {
            storeWriter.execute { runCatching { store.upsert(item) } }
        }
    }

    private fun checkpointCapture(item: DownloadItem, capture: DownloadResponseCapture) {
        if (!DownloadPrivacyPolicy.shouldPersist(item)) {
            capture.markPersisted()
            return
        }
        storeWriter.execute {
            runCatching { store.upsert(item) }
                .onSuccess { capture.markPersisted() }
                .onFailure {
                    android.util.Log.e(TAG, "Could not persist response download id=${item.id}", it)
                    capture.fail("Could not save the download state.")
                }
        }
    }

    private fun checkpointDelete(id: String) {
        storeWriter.execute { runCatching { store.delete(id) } }
    }

    private fun updateService() {
        serviceController.update(activeCount(), hasSegmentedActive())
    }

    private fun evictTransferMaps(id: String) {
        jobs.remove(id)
        controls.remove(id)
        samplers.remove(id)
        lastCheckpointMs.remove(id)
        pendingUris.remove(id)
        validatorRestarted.remove(id)
        hostWaitAttempts.remove(id)
        captureStates.remove(id)
        stallMonitor.forget(id)
        generations.forget(id)
    }

    fun shutdown() {
        scope.cancel()
        controls.values.forEach { runCatching { it.cancel() } }
        captureStates.values.forEach { it.cancel() }
        controls.clear()
        jobs.clear()
        samplers.clear()
        lastCheckpointMs.clear()
        pendingUris.clear()
        validatorRestarted.clear()
        hostWaitAttempts.clear()
        activeParts.clear()
        hostGates.clear()
        runCatching { storeWriter.shutdownNow() }
        runCatching { store.close() }
        if (DownloadHub.manager === this) {
            DownloadHub.manager = null
        }
    }

    companion object {
        const val CHECKPOINT_INTERVAL_MS = 1_000L
        const val HOST_RETRY_DELAY_MS = 500L
        const val HOST_WAIT_MAX_ATTEMPTS = 12
        const val RECONCILE_INTERVAL_MS = 15_000L
        const val PER_HOST_CONNECTION_LIMIT = 6
        const val PROBE_WAIT_TIMEOUT_MS = 60_000L
        const val TAG = "etched.download"
    }
}

fun BrowserSettings.toDownloadManagerSettings(): DownloadManagerSettings = DownloadManagerSettings(
    autoStart = downloadAutoStart,
    askEachTime = downloadAskEachTime,
    unmeteredOnly = downloadUnmeteredOnly,
    globalSpeedLimitBytesPerSec = downloadGlobalSpeedLimitBytesPerSec,
    maxRetries = downloadMaxRetries,
    manualParts = downloadManualParts,
    maxConcurrent = maxConcurrentDownloads,
)
