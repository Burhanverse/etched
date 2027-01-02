// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.engineapi

enum class DownloadStatus {
    QUEUED,
    CONNECTING,
    DOWNLOADING,
    RETRYING,
    PAUSED,
    FINALIZING,
    COMPLETE,
    FAILED,
    CANCELLED,
    ;

    companion object {
        val TRANSFER_PHASE: Set<DownloadStatus> = setOf(CONNECTING, DOWNLOADING, RETRYING)
        val ACTIVELY_WORKING: Set<DownloadStatus> = TRANSFER_PHASE + FINALIZING
        val RUNNING_OR_QUEUED: Set<DownloadStatus> = ACTIVELY_WORKING + QUEUED
        val NOT_FINISHED: Set<DownloadStatus> = RUNNING_OR_QUEUED + PAUSED
        val TERMINAL: Set<DownloadStatus> = setOf(COMPLETE, FAILED, CANCELLED)
    }
}

enum class DownloadWaitReason {
    NONE,
    USER,
    OFFLINE,
    UNMETERED_ONLY,
    SYSTEM,
}

enum class FailureKind {
    TRANSIENT,
    SERVER_REJECTED,
    DISK_FULL,
    NEEDS_USER_ACTION,
}

data class DownloadFailure(
    val kind: FailureKind,
    val httpStatus: Int? = null,
    val message: String? = null,
)

data class DownloadItem(
    val id: String,
    val url: String,
    val filename: String,
    val mimeType: String? = null,
    val totalBytes: Long = -1L,
    val bytesDownloaded: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val waitReason: DownloadWaitReason = DownloadWaitReason.NONE,
    val failure: DownloadFailure? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val partMap: String? = null,
    val completedPartsMask: Long = 0L,
    val partOffsets: String = "",
    val contentUri: String? = null,
    val sourceTempPath: String? = null,
    val capturePending: Boolean = false,
    val host: String = "",
    val createdAt: Long = 0L,
    val completedAt: Long = 0L,
    val activeElapsedMs: Long = 0L,
    val referer: String? = null,
    val userAgent: String? = null,
    val isPrivate: Boolean = false,
    val resumable: Boolean = false,
    val retryEnabled: Boolean = true,
    val unmeteredOnly: Boolean = false,
    val retryAttempt: Int = 0,
    val retryDelaySec: Long = 0L,
    val speedLimitBytesPerSec: Long = 0L,
    val splitParts: Int = 0,
    val multithreadingParts: Int = 0,
    val finalizingProgress: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val generation: Long = 0L,
    val partProgress: List<Float> = emptyList(),
    /** Owning tab (for cancel-on-close / eviction protection); not persisted for private items. */
    val tabId: String = "",
    /** Owning profile ID (defaults to DEFAULT_PROFILE_ID for legacy DB rows). */
    val profileId: String = DEFAULT_PROFILE_ID,
) {
    init {
        require(id.isNotBlank()) { "id must not be blank" }
        require(profileId.isNotBlank()) { "profileId must not be blank" }
        require(bytesDownloaded >= 0L) { "bytesDownloaded must be >= 0" }
        require(retryAttempt >= 0) { "retryAttempt must be >= 0" }
        require(retryDelaySec >= 0L) { "retryDelaySec must be >= 0" }
        require(speedLimitBytesPerSec >= 0L) { "speedLimitBytesPerSec must be >= 0" }
        require(splitParts >= 0) { "splitParts must be >= 0" }
        require(multithreadingParts >= 0) { "multithreadingParts must be >= 0" }
        require(finalizingProgress in 0..100) { "finalizingProgress must be in 0..100" }
        require(speedBytesPerSec >= 0L) { "speedBytesPerSec must be >= 0" }
        require(generation >= 0L) { "generation must be >= 0" }
    }

    val progressPercent: Int
        get() = if (totalBytes > 0L) {
            ((bytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            -1
        }
}

enum class ExternalDownloadSource { HTTP_RESPONSE, INLINE_DRAIN, CONTEXT_MENU }

/**
 * One pipeline entry for every download trigger (onExternalResponse + long-press menu).
 * [drainedTempPath] is set when the engine captured the browser's actual response body
 * to an app-private staging file. Headers never contain Cookie/Authorization.
 */
data class ExternalDownloadRequest(
    val requestId: String,
    val tabId: String,
    val url: String,
    val filename: String,
    val mimeType: String? = null,
    val totalBytes: Long = -1L,
    val statusCode: Int = 0,
    val isPrivate: Boolean = false,
    val userAgent: String? = null,
    val referer: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val drainedTempPath: String? = null,
    val captureError: String? = null,
    val captureState: DownloadResponseCapture? = null,
    val source: ExternalDownloadSource = ExternalDownloadSource.HTTP_RESPONSE,
    val profileId: String = DEFAULT_PROFILE_ID,
) {
    val isHttp: Boolean get() =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

class DownloadResponseCapture(val expectedBytes: Long) {
    private val monitor = java.lang.Object()
    @Volatile private var paused = false
    @Volatile private var cancelled = false
    @Volatile private var registered = false
    @Volatile var bytesCopied: Long = 0L
        private set
    @Volatile var isFinished: Boolean = false
        private set
    @Volatile var error: String? = null
        private set
    @Volatile private var cancelAction: (() -> Unit)? = null

    fun setCancelAction(action: () -> Unit) {
        cancelAction = action
        if (cancelled) runCatching { action() }
    }

    fun beforeRead() {
        synchronized(monitor) {
            while (paused && !cancelled && error == null) monitor.wait()
        }
        check(!cancelled) { "Download capture cancelled" }
        check(error == null) { error ?: "Download capture failed" }
    }

    fun reportBytes(bytes: Long) {
        beforeRead()
        bytesCopied = bytes
    }

    fun pause() {
        synchronized(monitor) { paused = true }
    }

    fun resume() {
        synchronized(monitor) {
            paused = false
            monitor.notifyAll()
        }
    }

    fun markPersisted() {
        synchronized(monitor) {
            registered = true
            monitor.notifyAll()
        }
    }

    fun awaitFinished() {
        synchronized(monitor) {
            while (!isFinished) monitor.wait()
        }
    }

    fun cancel() {
        synchronized(monitor) {
            cancelled = true
            registered = true
            paused = false
            isFinished = true
            monitor.notifyAll()
        }
        runCatching { cancelAction?.invoke() }
    }

    fun complete() {
        synchronized(monitor) {
            isFinished = true
            registered = true
            monitor.notifyAll()
        }
    }

    fun fail(message: String) {
        synchronized(monitor) {
            if (error == null) error = message
            isFinished = true
            registered = true
            monitor.notifyAll()
        }
    }
}

enum class DownloadRoute {
    DRAIN_INLINE,
    CAPTURE_HTTP_RESPONSE,
    CAPTURED_RESPONSE,
    CAPTURE_ERROR,
    REFETCH_HTTP,
    EXTENSION_INSTALL,
    IGNORE,
}

/** Routing policy shared by the Gecko adapter (engine-gecko) and the manager (:browser). */
object DownloadRouting {
    fun route(request: ExternalDownloadRequest): DownloadRoute {
        val uri = request.url
        val mime = request.mimeType?.lowercase()
        if (request.captureError != null) return DownloadRoute.CAPTURE_ERROR
        val isXpi = uri.substringBefore('?').endsWith(".xpi", ignoreCase = true) ||
            mime == "application/x-xpinstall" || mime == "application/x-mozilla-xpinstall"
        if (isXpi) {
            return if (AmoOriginPolicy.isAmoOrigin(uri)) {
                DownloadRoute.EXTENSION_INSTALL
            } else {
                DownloadRoute.IGNORE
            }
        }
        if (uri.startsWith("blob:", ignoreCase = true) || uri.startsWith("data:", ignoreCase = true)) {
            return DownloadRoute.DRAIN_INLINE
        }
        if (request.statusCode == 0 && request.drainedTempPath != null) return DownloadRoute.DRAIN_INLINE
        if (request.drainedTempPath != null) return DownloadRoute.CAPTURED_RESPONSE
        if (request.source == ExternalDownloadSource.HTTP_RESPONSE && request.isHttp) {
            return DownloadRoute.CAPTURE_HTTP_RESPONSE
        }
        if (request.isHttp) return DownloadRoute.REFETCH_HTTP
        return DownloadRoute.IGNORE
    }

    fun isInlineScheme(url: String): Boolean =
        url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)
}
