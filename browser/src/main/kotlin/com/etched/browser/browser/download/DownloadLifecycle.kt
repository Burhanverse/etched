// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.DownloadWaitReason
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Idempotent state-machine transitions; stale (id, generation) callbacks are rejected. */
object DownloadLifecycle {

    private val ALLOWED: Map<DownloadStatus, Set<DownloadStatus>> = mapOf(
        DownloadStatus.QUEUED to setOf(
            DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED,
            DownloadStatus.FAILED, DownloadStatus.CANCELLED,
        ),
        DownloadStatus.CONNECTING to setOf(
            DownloadStatus.DOWNLOADING, DownloadStatus.RETRYING, DownloadStatus.PAUSED,
            DownloadStatus.FINALIZING, DownloadStatus.FAILED, DownloadStatus.CANCELLED,
        ),
        DownloadStatus.DOWNLOADING to setOf(
            DownloadStatus.RETRYING, DownloadStatus.PAUSED, DownloadStatus.FINALIZING,
            DownloadStatus.COMPLETE, DownloadStatus.FAILED, DownloadStatus.CANCELLED,
        ),
        DownloadStatus.RETRYING to setOf(
            DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED,
            DownloadStatus.FAILED, DownloadStatus.CANCELLED,
        ),
        DownloadStatus.PAUSED to setOf(
            DownloadStatus.QUEUED, DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING,
            DownloadStatus.CANCELLED, DownloadStatus.FAILED,
        ),
        DownloadStatus.FINALIZING to setOf(
            DownloadStatus.COMPLETE, DownloadStatus.FAILED, DownloadStatus.CANCELLED,
        ),
        DownloadStatus.COMPLETE to emptySet(),
        DownloadStatus.FAILED to setOf(DownloadStatus.QUEUED, DownloadStatus.CANCELLED),
        DownloadStatus.CANCELLED to setOf(DownloadStatus.QUEUED),
    )

    fun canTransition(from: DownloadStatus, to: DownloadStatus): Boolean =
        from == to || ALLOWED[from]?.contains(to) == true

    /** Returns the item moved to [to] with a bumped generation, or null if the transition is illegal/stale. */
    fun transition(item: DownloadItem, to: DownloadStatus, expectedGeneration: Long): DownloadItem? {
        if (item.generation != expectedGeneration) return null
        if (!canTransition(item.status, to)) return null
        return item.copy(
            status = to,
            generation = item.generation + 1,
            waitReason = if (to == DownloadStatus.PAUSED) item.waitReason else DownloadWaitReason.NONE,
        )
    }

    fun pause(item: DownloadItem, reason: DownloadWaitReason): DownloadItem? =
        transition(item, DownloadStatus.PAUSED, item.generation)?.copy(waitReason = reason)

    /**
     * Explicit user resume (DL-01): consent to proceed now — clears the unmetered-only
     * preference for this item so the transfer does not immediately re-park on a
     * metered network. System auto-resume must NOT use this (it goes through waitIsOver).
     */
    fun userResume(item: DownloadItem): DownloadItem = item.copy(
        status = DownloadStatus.QUEUED,
        waitReason = DownloadWaitReason.NONE,
        unmeteredOnly = false,
    )

    fun isActive(item: DownloadItem): Boolean = item.status in DownloadStatus.NOT_FINISHED

    /** A system wait (offline/unmetered) is over when [networkAvailable] and metering allows. */
    fun waitIsOver(item: DownloadItem, networkAvailable: Boolean, isMetered: Boolean): Boolean =
        item.status != DownloadStatus.PAUSED || when (item.waitReason) {
            DownloadWaitReason.USER -> false
            DownloadWaitReason.OFFLINE -> networkAvailable
            DownloadWaitReason.UNMETERED_ONLY -> networkAvailable && !isMetered
            else -> networkAvailable
        }

    /**
     * Startup recovery for items persisted in the broken parked state:
     * PAUSED at 0 B by a system wait (never a user pause) is re-queued with
     * the unmetered-only flag cleared, so it dispatches on the next start.
     * Returns null when the item must stay exactly as persisted.
     */
    fun recoverParkedAtInit(item: DownloadItem): DownloadItem? {
        if (item.status != DownloadStatus.PAUSED) return null
        if (item.waitReason == DownloadWaitReason.USER) return null
        if (item.bytesDownloaded > 0L) return null
        return item.copy(
            status = DownloadStatus.QUEUED,
            waitReason = DownloadWaitReason.NONE,
            unmeteredOnly = false,
            failure = null,
            speedBytesPerSec = 0L,
        )
    }

    /**
     * Probe-fallback decision: a fresh (non-resumable, 0 B) download whose
     * probe/range request was rejected falls back to a plain single-stream
     * GET instead of failing — the first tap must work on real sites.
     */
    fun shouldFallBackToSingle(probeFailed: Boolean, bytesDownloaded: Long, resumable: Boolean): Boolean =
        probeFailed && bytesDownloaded <= 0L && !resumable

    /** Watchdog: QUEUED/CONNECTING at 0 B for over [limitMs] is stalled. */
    fun isStalled(status: DownloadStatus, bytesDownloaded: Long, elapsedMs: Long, limitMs: Long = 20_000L): Boolean =
        (status == DownloadStatus.QUEUED || status == DownloadStatus.CONNECTING) &&
            bytesDownloaded <= 0L && elapsedMs > limitMs
}

/** Per-id monotonic generations so late worker callbacks for a superseded run are dropped. */
class DownloadGenerations {
    private val generations = ConcurrentHashMap<String, AtomicLong>()

    fun next(id: String): Long =
        generations.computeIfAbsent(id) { AtomicLong(0L) }.incrementAndGet()

    fun current(id: String): Long = generations[id]?.get() ?: 0L

    fun isCurrent(id: String, generation: Long): Boolean =
        generation != 0L && current(id) == generation

    fun forget(id: String) {
        generations.remove(id)
    }
}

/** Resume-across-restart eligibility: strong validator + known length + plain HTTP(S) + non-private or same-process private. */
object ResumeEligibility {
    fun hasStrongValidator(etag: String?, lastModified: String?): Boolean =
        !etag.isNullOrBlank() && !etag.startsWith("W/") || !lastModified.isNullOrBlank()

    fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /**
     * @param sameProcess true when resuming without a process restart (private items allowed only then).
     */
    fun canResume(
        item: DownloadItem,
        sameProcess: Boolean,
    ): Boolean {
        if (!isHttpUrl(item.url)) return false
        if (item.totalBytes <= 0L) return false
        if (item.isPrivate && !sameProcess) return false
        if (item.bytesDownloaded <= 0L) return true // nothing appended yet; fresh start is trivially safe
        return hasStrongValidator(item.etag, item.lastModified)
    }

    /** After process death, a private/interrupted row with a plain HTTP(S) source may be retried fresh. */
    fun canRetryFreshAfterInterrupt(item: DownloadItem): Boolean =
        item.isPrivate && isHttpUrl(item.url)
}

/** Privacy persistence rule: private rows, blob/data sources, cookies and auth headers are never persisted. */
object DownloadPrivacyPolicy {
    fun shouldPersist(item: DownloadItem): Boolean =
        !item.isPrivate && ResumeEligibility.isHttpUrl(item.url)

    /** Headers safe to store: drops Cookie/Authorization (case-insensitive) unconditionally. */
    fun persistableHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { key ->
            !key.equals("Cookie", ignoreCase = true) &&
                !key.equals("Authorization", ignoreCase = true)
        }

    fun notificationTitle(item: DownloadItem): String =
        if (item.isPrivate) "Downloading file" else item.filename

    fun notificationText(item: DownloadItem): String? =
        if (item.isPrivate) null else item.host.takeIf { it.isNotBlank() }
}

enum class DuplicateAction { OPEN_EXISTING, DOWNLOAD_AGAIN, CANCEL }

/**
 * Same-source policy (Chrome-like): while a download of the same normalized
 * URL (same private session) is queued/running, a second user action must
 * not start another transfer. After completion the filename duplicate
 * prompt applies instead.
 */
object ActiveDownloadPolicy {

    val ACTIVE_STATUSES: Set<DownloadStatus> = setOf(
        DownloadStatus.QUEUED, DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING,
        DownloadStatus.RETRYING, DownloadStatus.FINALIZING,
    )

    fun normalizeUrl(url: String): String {
        val noFragment = url.substringBefore('#')
        val schemeEnd = noFragment.indexOf("://")
        if (schemeEnd < 0) return noFragment
        val scheme = noFragment.substring(0, schemeEnd).lowercase()
        val rest = noFragment.substring(schemeEnd + 3)
        val tailStart = rest.indexOfFirst { it == '/' || it == '?' }
        val authority = if (tailStart < 0) rest else rest.substring(0, tailStart)
        val tail = if (tailStart < 0) "" else rest.substring(tailStart)
        return "$scheme://${authority.lowercase()}$tail"
    }

    fun activeKey(url: String, isPrivate: Boolean): String =
        (if (isPrivate) "p|" else "n|") + normalizeUrl(url)

    fun findActive(
        items: Collection<DownloadItem>,
        url: String,
        isPrivate: Boolean,
    ): DownloadItem? {
        val key = activeKey(url, isPrivate)
        return items.firstOrNull {
            it.status in ACTIVE_STATUSES && activeKey(it.url, it.isPrivate) == key
        }
    }
}

/**
 * Intercept-level idempotency: the same response delivered twice within
 * [windowMs] (redirect hops, reload, session re-attach, concurrent drains
 * before the first item exists) is consumed once. Once the matching item
 * COMPLETES, [allowIfCompleted] reopens the gate so the normal
 * duplicate-file prompt decides instead of a silent drop.
 */
class InterceptTokenSet(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val seen = ConcurrentHashMap<String, Long>()

    fun tryConsume(key: String, allowIfCompleted: () -> Boolean): Boolean {
        val now = clock()
        // Prune expired entries opportunistically (map stays tiny).
        seen.entries.removeAll { now - it.value >= windowMs }
        val prev = seen[key]
        if (prev != null && now - prev < windowMs && !allowIfCompleted()) return false
        seen[key] = now
        return true
    }

    fun reset() = seen.clear()

    companion object {
        const val DEFAULT_WINDOW_MS = 10_000L
    }
}

object DuplicatePolicy {
    /** Exact-name match among finished files in the same destination folder (case-insensitive). */
    fun findDuplicate(filename: String, existingNames: Collection<String>): String? =
        existingNames.firstOrNull { it.equals(filename, ignoreCase = true) }
}
