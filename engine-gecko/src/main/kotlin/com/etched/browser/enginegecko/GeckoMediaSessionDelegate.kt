// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.UrlParser
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession

internal fun buildGeckoMediaSessionDelegate(
    host: GeckoSessionWrapper,
): MediaSession.Delegate = object : MediaSession.Delegate {
    private fun sanitizeOriginHost(): String {
        if (host.isPrivate) return ""
        return UrlParser.displayHost(host.lastUrl).lowercase().take(80)
    }

    private fun ownsMediaSession(geckoSession: GeckoSession, ms: MediaSession): Boolean {
        if (host.isClosed || geckoSession !== host.session) return false
        return host.activeMediaSessionRef === ms || host.deactivatedMediaSessionRef === ms
    }

    private fun acceptMediaCallback(
        geckoSession: GeckoSession,
        ms: MediaSession,
        bindIfUnbound: Boolean = false,
    ): Long? {
        if (host.isClosed || geckoSession !== host.session) return null
        val gen = host.navigationGeneration
        if (host.activeMediaSessionRef == null && host.deactivatedMediaSessionRef == null && bindIfUnbound) {
            host.activeMediaSessionRef = ms
            host.boundMediaGeneration = gen
        }
        val currentMs = host.activeMediaSessionRef ?: host.deactivatedMediaSessionRef
        if (currentMs != null && currentMs !== ms) {
            if (!bindIfUnbound) return null
            host.activeMediaSessionRef = ms
            host.deactivatedMediaSessionRef = null
            host.boundMediaGeneration = gen
        } else if (host.deactivatedMediaSessionRef === ms && bindIfUnbound) {
            host.activeMediaSessionRef = ms
            host.deactivatedMediaSessionRef = null
        }
        if (host.boundMediaGeneration > 0L && host.boundMediaGeneration != gen) return null
        return gen
    }

    override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
        host.activeMediaSessionRef = mediaSession
        host.deactivatedMediaSessionRef = null
        val gen = host.navigationGeneration
        host.boundMediaGeneration = gen
        if (host.isPrivate) {
            // Observe private tabs strictly for local cleanup only
            host.setKeepMediaActive(false)
            return
        }
        val originHost = sanitizeOriginHost()
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(
                tabId = host.tabId,
                profileId = host.contextId?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                sessionToken = host.sessionToken,
                viewToken = host.viewTokenProvider(),
                navigationGeneration = gen,
                isPrivate = false,
                origin = originHost,
                isActive = true,
                title = it.title.ifBlank { originHost.ifBlank { "Playing media" } },
            )
        }
    }

    override fun onMetadata(
        session: GeckoSession,
        mediaSession: MediaSession,
        meta: MediaSession.Metadata,
    ) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
        if (host.isPrivate) return
        host.hasMediaSignals = true
        val originHost = sanitizeOriginHost()
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(
                tabId = host.tabId,
                profileId = host.contextId?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                sessionToken = host.sessionToken,
                viewToken = host.viewTokenProvider(),
                navigationGeneration = gen,
                isPrivate = false,
                origin = originHost,
                isActive = true,
                title = meta.title?.takeIf { t -> t.isNotBlank() }?.take(120) ?: it.title,
                artist = meta.artist.orEmpty().take(80),
                album = meta.album.orEmpty().take(80),
            )
        }
    }

    override fun onFeatures(session: GeckoSession, mediaSession: MediaSession, features: Long) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
        if (host.isPrivate) return
        host.mediaFeaturesMask = features
        host.hasMediaSignals = true
        val seekSupported = (features and MediaSession.Feature.SEEK_TO) != 0L
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(
                navigationGeneration = gen,
                canSeek = it.durationMs > 0L && (features == 0L || seekSupported),
            )
        }
    }

    override fun onPositionState(
        session: GeckoSession,
        mediaSession: MediaSession,
        state: MediaSession.PositionState,
    ) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = false) ?: return
        if (host.isPrivate) return
        val durMs = if (state.duration.isFinite() && state.duration > 0.0) {
            (state.duration * 1000.0).toLong().coerceAtLeast(-1L)
        } else {
            -1L
        }
        val posMs = if (state.position.isFinite() && state.position >= 0.0) {
            val rawPos = (state.position * 1000.0).toLong()
            if (durMs > 0L) rawPos.coerceAtMost(durMs) else rawPos
        } else {
            -1L
        }
        val rate = if (state.playbackRate.isFinite() && state.playbackRate > 0.0) {
            state.playbackRate.toFloat().coerceIn(0.25f, 4f)
        } else {
            1f
        }
        host.lastDurationMs = durMs
        host.lastPositionMs = posMs
        host.lastPlaybackRate = rate
        val seekSupported = durMs > 0L &&
            (host.mediaFeaturesMask == 0L || (host.mediaFeaturesMask and MediaSession.Feature.SEEK_TO) != 0L)
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(
                navigationGeneration = gen,
                positionMs = posMs,
                durationMs = durMs,
                playbackRate = if (it.isPlaying) rate else 0f,
                canSeek = seekSupported,
            )
        }
    }

    override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
        if (host.isPrivate) {
            host.setKeepMediaActive(false)
            host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = true) }
            return
        }
        host.setKeepMediaActive(host.isBackgroundAudioEnabled() || host.shouldKeepPipPlayback())
        host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = true) }
        val originHost = sanitizeOriginHost()
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(
                tabId = host.tabId,
                profileId = host.contextId?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                sessionToken = host.sessionToken,
                viewToken = host.viewTokenProvider(),
                navigationGeneration = gen,
                isPrivate = false,
                origin = originHost,
                isActive = true,
                isPlaying = true,
                playbackRate = host.lastPlaybackRate,
                title = it.title.ifBlank { originHost.ifBlank { "Playing media" } },
            )
        }
    }

    override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = false) ?: return
        if (host.isPrivate) {
            host.setKeepMediaActive(false)
            host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = false) }
            return
        }
        if (host.shouldIgnoreTransientPause()) {
            host.setKeepMediaActive(true)
            session.setActive(true)
            host.wrapperMainHandler.post {
                if (host.shouldIgnoreTransientPause() && ownsMediaSession(session, mediaSession)) {
                    mediaSession.play()
                }
            }
            return
        }
        if (host.shouldKeepPipPlayback()) {
            host.setKeepMediaActive(true)
            session.setActive(true)
        } else {
            host.setKeepMediaActive(false)
        }
        host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = false) }
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            it.copy(isPlaying = false, playbackRate = 0f)
        }
    }

    override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
        val gen = host.navigationGeneration
        if (!ownsMediaSession(session, mediaSession)) return
        host.hasMediaSignals = false
        host.activeMediaSessionRef = null
        host.deactivatedMediaSessionRef = null
        host.boundMediaGeneration = 0L
        host.setKeepMediaActive(false)
        host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = false) }
        if (!host.isPrivate) {
            host.onMediaDeactivated(host.sessionToken, gen, mediaSession)
        }
    }

    override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
        val gen = host.navigationGeneration
        if (host.isClosed || session !== host.session) return
        if (host.activeMediaSessionRef !== mediaSession) return
        // A delegate deactivation is a paused handoff, not proof that media ended.
        // Retain deactivatedMediaSessionRef so PiP/notification Play still reaches Gecko.
        host.activeMediaSessionRef = null
        host.deactivatedMediaSessionRef = mediaSession
        host.listener.onStateChanged(host.tabId) { it.copy(isMediaPlaying = false) }
        if (!host.isPrivate && gen == host.boundMediaGeneration) {
            host.onMediaEvent(host.sessionToken, gen, mediaSession) { cur ->
                cur.takeIf { it.isActive }?.copy(isPlaying = false, playbackRate = 0f) ?: cur
            }
        }
    }

    override fun onFullscreen(
        session: GeckoSession,
        mediaSession: MediaSession,
        enabled: Boolean,
        meta: MediaSession.ElementMetadata?,
    ) {
        val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
        if (host.isPrivate) {
            if (!enabled) host.setKeepMediaActive(false)
            return
        }
        val trackCount = (meta?.videoTrackCount ?: 0).coerceAtLeast(0)
        val w = (meta?.width ?: 0L).toInt().coerceAtLeast(0)
        val h = (meta?.height ?: 0L).toInt().coerceAtLeast(0)
        val hasVid = trackCount > 0 || (w > 0 && h > 0)
        if (hasVid || host.mediaFeaturesMask != 0L) {
            host.hasMediaSignals = true
        }
        val durFromMeta = if (meta != null && meta.duration.isFinite() && meta.duration > 0.0) {
            (meta.duration * 1000.0).toLong()
        } else {
            -1L
        }
        host.onMediaEvent(host.sessionToken, gen, mediaSession) {
            val effectiveTracks = if (trackCount > 0) trackCount else it.videoTrackCount
            val effectiveHasVideo = it.hasVideo || hasVid
            val effectiveDur = if (durFromMeta > 0L) durFromMeta else it.durationMs
            it.copy(
                navigationGeneration = gen,
                hasVideo = effectiveHasVideo,
                videoTrackCount = effectiveTracks,
                videoWidth = if (w > 0) w else it.videoWidth,
                videoHeight = if (h > 0) h else it.videoHeight,
                durationMs = effectiveDur,
                canSeek = effectiveDur > 0L &&
                    (host.mediaFeaturesMask == 0L || (host.mediaFeaturesMask and MediaSession.Feature.SEEK_TO) != 0L),
            )
        }
    }
}
