// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.net.URI
import kotlin.math.roundToLong

/**
 * Identity key binding media state and callbacks to a concrete tab, profile,
 * session/view instance, and navigation generation.
 */
data class MediaOwnerKey(
    val tabId: String,
    val profileId: String = PROFILE_REGULAR,
    val sessionToken: Long = 0L,
    val viewToken: Long = 0L,
    val navigationGeneration: Long = 0L,
    val isPrivate: Boolean = false,
) {
    val isValid: Boolean
        get() = tabId.isNotBlank() && sessionToken > 0L && navigationGeneration > 0L

    fun matches(other: MediaOwnerKey?): Boolean = other != null && this == other

    companion object {
        const val PROFILE_REGULAR = "regular"
        const val PROFILE_PRIVATE = "private"

        fun profileFor(isPrivate: Boolean): String =
            if (isPrivate) PROFILE_PRIVATE else PROFILE_REGULAR
    }
}

/**
 * Memory-only bounded snapshot published to external media surfaces (system MediaSession,
 * notification, mini-player). Never persisted and never created for private tabs.
 */
data class BoundedMediaSnapshot(
    val owner: MediaOwnerKey,
    val title: String,
    val origin: String,
    val positionMs: Long,
    val durationMs: Long,
    val playbackRate: Float,
    val isPlaying: Boolean,
    val canSeek: Boolean,
    val hasVideo: Boolean,
    val videoWidth: Int,
    val videoHeight: Int,
)

/**
 * Pure ownership and privacy validation rules for media callbacks and commands.
 */
object MediaIdentityRules {

    const val MAX_TITLE_CHARS = 120
    const val MAX_ORIGIN_CHARS = 80
    private const val UNKNOWN_DURATION_MS = -1L

    fun canExposeExternally(isPrivate: Boolean): Boolean = !isPrivate

    fun isStaleCallback(
        expectedOwner: MediaOwnerKey?,
        callbackTabId: String,
        callbackProfileId: String,
        callbackSessionToken: Long,
        callbackViewToken: Long,
        callbackNavigationGeneration: Long,
    ): Boolean {
        if (callbackTabId.isBlank() || callbackSessionToken <= 0L || callbackNavigationGeneration <= 0L) {
            return true
        }
        val expected = expectedOwner ?: return false
        return expected.tabId != callbackTabId ||
            expected.profileId != callbackProfileId ||
            expected.sessionToken != callbackSessionToken ||
            (expected.viewToken > 0L && callbackViewToken > 0L && expected.viewToken != callbackViewToken) ||
            expected.navigationGeneration != callbackNavigationGeneration
    }

    fun isOwnerStillValid(
        captured: MediaOwnerKey?,
        live: MediaOwnerKey?,
        sessionReplaced: Boolean,
        mediaEnded: Boolean,
    ): Boolean {
        if (captured == null || live == null) return false
        if (captured.isPrivate || live.isPrivate) return false
        if (sessionReplaced || mediaEnded) return false
        return captured.isValid && captured == live
    }

    fun sanitizeTitle(rawTitle: String?, originFallback: String): String {
        val cleaned = rawTitle
            ?.replace(Regex("[\\p{Cntrl}\\r\\n\\t]+"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: originFallback.takeIf { it.isNotBlank() }
            ?: "Playing media"
        return if (cleaned.length <= MAX_TITLE_CHARS) cleaned else cleaned.take(MAX_TITLE_CHARS)
    }

    fun sanitizeOrigin(rawUrl: String?, isPrivate: Boolean): String {
        if (isPrivate || rawUrl.isNullOrBlank()) return ""
        val trimmed = rawUrl.trim()
        val extracted = runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.trim()?.lowercase()
            when {
                !host.isNullOrBlank() && (scheme == "http" || scheme == "https") -> host
                !host.isNullOrBlank() -> host
                else -> ""
            }
        }.getOrDefault("")
        return if (extracted.length <= MAX_ORIGIN_CHARS) extracted else extracted.take(MAX_ORIGIN_CHARS)
    }

    fun normalizeDurationMs(durationSeconds: Double): Long {
        if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return UNKNOWN_DURATION_MS
        val ms = (durationSeconds * 1000.0).roundToLong()
        return if (ms > 0L) ms else UNKNOWN_DURATION_MS
    }

    fun normalizePositionMs(positionSeconds: Double, durationMs: Long): Long {
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return UNKNOWN_DURATION_MS
        val ms = (positionSeconds * 1000.0).roundToLong().coerceAtLeast(0L)
        return if (durationMs > 0L) ms.coerceAtMost(durationMs) else ms
    }

    fun normalizePlaybackRate(rate: Double, isPlaying: Boolean): Float {
        if (!isPlaying) return 0f
        if (!rate.isFinite() || rate <= 0.0) return 1f
        return rate.toFloat().coerceIn(0.25f, 4.0f)
    }

    fun buildBoundedSnapshot(
        owner: MediaOwnerKey,
        rawTitle: String?,
        rawUrl: String?,
        positionSeconds: Double,
        durationSeconds: Double,
        playbackRate: Double,
        isPlaying: Boolean,
        hasVideo: Boolean,
        videoWidth: Int,
        videoHeight: Int,
    ): BoundedMediaSnapshot? {
        if (owner.isPrivate || !owner.isValid) return null
        val origin = sanitizeOrigin(rawUrl, isPrivate = false)
        val title = sanitizeTitle(rawTitle, origin)
        val durationMs = normalizeDurationMs(durationSeconds)
        val positionMs = normalizePositionMs(positionSeconds, durationMs)
        val canSeek = durationMs > 0L
        return BoundedMediaSnapshot(
            owner = owner,
            title = title,
            origin = origin,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackRate = normalizePlaybackRate(playbackRate, isPlaying),
            isPlaying = isPlaying,
            canSeek = canSeek,
            hasVideo = hasVideo,
            videoWidth = videoWidth.coerceAtLeast(0),
            videoHeight = videoHeight.coerceAtLeast(0),
        )
    }
}

/**
 * Arbitration between an explicit PiP media owner and a background-audio owner.
 * Explicit PiP temporarily takes precedence; on PiP exit the captured background owner
 * is restored only if it is still live and non-private.
 */
class MediaOwnerArbiter {
    var backgroundOwner: MediaOwnerKey? = null
        private set

    var explicitPipOwner: MediaOwnerKey? = null
        private set

    fun captureBackgroundOwner(owner: MediaOwnerKey?) {
        if (owner == null || owner.isPrivate || !owner.isValid) {
            backgroundOwner = null
            return
        }
        backgroundOwner = owner
    }

    fun enterExplicitPip(owner: MediaOwnerKey?): MediaOwnerKey? {
        if (owner == null || owner.isPrivate || !owner.isValid) return effectiveOwner()
        explicitPipOwner = owner
        return owner
    }

    fun exitExplicitPip(isStillLive: (MediaOwnerKey) -> Boolean): MediaOwnerKey? {
        explicitPipOwner = null
        val bg = backgroundOwner
        if (bg != null && !bg.isPrivate && bg.isValid && isStillLive(bg)) {
            return bg
        }
        backgroundOwner = null
        return null
    }

    fun invalidateTabOrGeneration(tabId: String, navigationGeneration: Long? = null) {
        if (backgroundOwner?.tabId == tabId &&
            (navigationGeneration == null || backgroundOwner?.navigationGeneration != navigationGeneration)
        ) {
            backgroundOwner = null
        }
        if (explicitPipOwner?.tabId == tabId &&
            (navigationGeneration == null || explicitPipOwner?.navigationGeneration != navigationGeneration)
        ) {
            explicitPipOwner = null
        }
    }

    fun clearAll() {
        backgroundOwner = null
        explicitPipOwner = null
    }

    fun effectiveOwner(): MediaOwnerKey? = explicitPipOwner ?: backgroundOwner
}

/**
 * Pure owner-validated publication & command gateway shared by MainActivity and MediaPlaybackService.
 */
class MediaCommandGateway(
    val arbiter: MediaOwnerArbiter = MediaOwnerArbiter(),
) {
    var publishedSnapshot: BoundedMediaSnapshot? = null
        private set

    fun publishOrClear(
        snapshot: BoundedMediaSnapshot?,
        backgroundEnabled: Boolean,
        isPipActive: Boolean,
    ): BoundedMediaSnapshot? {
        if (snapshot == null || snapshot.owner.isPrivate || !snapshot.owner.isValid) {
            arbiter.clearAll()
            publishedSnapshot = null
            return null
        }
        if (isPipActive) {
            arbiter.enterExplicitPip(snapshot.owner)
        } else {
            arbiter.captureBackgroundOwner(snapshot.owner)
        }
        if (!backgroundEnabled && !isPipActive) {
            publishedSnapshot = null
            return null
        }
        publishedSnapshot = snapshot
        return snapshot
    }

    fun canDispatchCommand(
        capturedOwner: MediaOwnerKey?,
        liveOwner: MediaOwnerKey?,
        isLiveActive: Boolean,
    ): Boolean {
        val targetOwner = capturedOwner ?: arbiter.effectiveOwner() ?: return false
        return MediaIdentityRules.isOwnerStillValid(
            captured = targetOwner,
            live = liveOwner,
            sessionReplaced = false,
            mediaEnded = !isLiveActive,
        )
    }

    fun validateSeekTargetMs(
        capturedOwner: MediaOwnerKey?,
        liveOwner: MediaOwnerKey?,
        isLiveActive: Boolean,
        requestedPosMs: Long,
    ): Long? {
        if (!canDispatchCommand(capturedOwner, liveOwner, isLiveActive)) return null
        val snap = publishedSnapshot ?: return null
        if (!snap.canSeek || snap.durationMs <= 0L) return null
        return requestedPosMs.coerceIn(0L, snap.durationMs)
    }

    fun clearOnTeardown() {
        publishedSnapshot = null
        arbiter.clearAll()
    }
}
