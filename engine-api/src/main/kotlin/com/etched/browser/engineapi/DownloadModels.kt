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
) {
    init {
        require(id.isNotBlank()) { "id must not be blank" }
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
 * [drainedTempPath] is set when an inline (blob:/data:) body was already drained to a
 * private cache temp file by the engine. Headers never contain Cookie/Authorization.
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
    val source: ExternalDownloadSource = ExternalDownloadSource.HTTP_RESPONSE,
) {
    val isHttp: Boolean get() =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

enum class DownloadRoute { DRAIN_INLINE, REFETCH_HTTP, EXTENSION_INSTALL, IGNORE }

/** Routing policy shared by the Gecko adapter (engine-gecko) and the manager (:browser). */
object DownloadRouting {
    fun route(request: ExternalDownloadRequest): DownloadRoute {
        val uri = request.url
        val mime = request.mimeType?.lowercase()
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
        if (request.isHttp) return DownloadRoute.REFETCH_HTTP
        return DownloadRoute.IGNORE
    }

    fun isInlineScheme(url: String): Boolean =
        url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)
}
