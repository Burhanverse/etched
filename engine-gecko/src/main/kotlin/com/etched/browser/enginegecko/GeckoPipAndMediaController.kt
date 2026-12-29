// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.os.Handler
import android.os.SystemClock
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.VideoLayoutProtocolTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebExtension
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

internal data class InlineVideoDimensions(
    val width: Int,
    val height: Int,
    val navGeneration: Long,
)

internal class GeckoPipAndMediaController(
    private val mainHandler: Handler,
    private val runtimeProvider: () -> GeckoRuntime?,
    private val liveSessions: CopyOnWriteArrayList<GeckoSessionWrapper>,
    private val activeSessionProvider: () -> GeckoSessionWrapper?,
    private val geckoViewProvider: () -> GeckoView?,
    private val bindGeckoSessionToView: (GeckoView, GeckoSession?) -> Unit,
    private val mediaPortProvider: () -> WebExtension.Port?,
    private val resumePictureInPicturePlayback: () -> Unit,
    private val backgroundAudioEnabledProvider: () -> Boolean,
) : MediaPlaybackController {

    val pipPlayRetryDelaysMs = longArrayOf(80L, 220L, 500L, 1_000L, 1_800L)
    var inPictureInPicture = false
    var miniPlayerActive = false
    var miniPlayerTransitionAtMs = 0L
    var miniPlayerOwnerTabId: String? = null
    var pictureInPicturePlaybackExpected = false
    var explicitUserPaused = false
    var pipTransitionStartedAtMs = 0L
    var pipPlayRetryGeneration = 0
    var pipOwnerTabId: String? = null
    var pipOwnerSessionToken: Long = 0L
    var pipOwnerNavGen: Long = 0L
    private var pipCompositorSession: GeckoSession? = null
    val videoLayoutTracker = VideoLayoutProtocolTracker()
    var pendingRestoreAckCallback: ((Boolean) -> Unit)? = null
    var pipRestoreTimeoutRunnable: Runnable? = null

    val mediaStatesByTab = ConcurrentHashMap<String, MediaPlaybackState>()
    val inlineVideoMetaByTab = ConcurrentHashMap<String, InlineVideoDimensions>()

    @Volatile
    var activeMediaSession: MediaSession? = null
    val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)

    override val state: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

    fun isTransitionWindowActive(): Boolean =
        pictureInPicturePlaybackExpected && !explicitUserPaused &&
            pipTransitionStartedAtMs > 0L &&
            (SystemClock.elapsedRealtime() - pipTransitionStartedAtMs) <= 5_000L

    fun isMiniPlayerTransitionWindowActive(): Boolean =
        miniPlayerTransitionAtMs > 0L &&
            (SystemClock.elapsedRealtime() - miniPlayerTransitionAtMs) <= 2_500L

    fun shouldIgnoreTransientGeckoPause(): Boolean =
        pictureInPicturePlaybackExpected && !explicitUserPaused &&
            (inPictureInPicture || isTransitionWindowActive() || (miniPlayerActive && isMiniPlayerTransitionWindowActive()))

    fun protectedTabIds(): Set<String> = buildSet {
        if (inPictureInPicture || isTransitionWindowActive()) {
            pipOwnerTabId?.let { add(it) }
        }
        if (miniPlayerActive) {
            miniPlayerOwnerTabId?.let { add(it) }
        }
        mediaStatesByTab.forEach { (tabId, state) ->
            if (state.isPlaying) add(tabId)
        }
    }

    fun mediaSessionForCommand(tabId: String? = null): MediaSession? {
        val targetId = tabId ?: _mediaState.value?.tabId ?: pipOwnerTabId ?: activeSessionProvider()?.tabId
        if (targetId != null) {
            liveSessions.firstOrNull { !it.isPrivateTab && it.tabId == targetId }
                ?.currentCommandMediaSession()
                ?.let { return it }
        }
        return activeMediaSession
    }

    private fun resolvePublishedMediaState(): MediaPlaybackState? {
        val pipId = pipOwnerTabId?.takeIf { inPictureInPicture || isTransitionWindowActive() }
        if (pipId != null) {
            mediaStatesByTab[pipId]?.takeIf { !it.isPrivate && it.isActive }?.let { return it }
        }
        activeSessionProvider()?.takeUnless { it.isPrivateTab }?.let { active ->
            mediaStatesByTab[active.tabId]?.takeIf { !it.isPrivate && it.isActive }?.let { return it }
        }
        return mediaStatesByTab.values.firstOrNull { !it.isPrivate && it.isActive && it.isPlaying }
            ?: mediaStatesByTab.values.firstOrNull { !it.isPrivate && it.isActive }
    }

    fun publishResolvedMediaState() {
        _mediaState.value = resolvePublishedMediaState()
    }

    override fun play() {
        val cur = _mediaState.value
        if (cur?.isPrivate == true) return
        explicitUserPaused = false
        sendPipControl("play")
        if (inPictureInPicture || isTransitionWindowActive()) {
            pictureInPicturePlaybackExpected = true
            resumePictureInPicturePlayback()
        } else {
            mediaSessionForCommand(cur?.tabId)?.play()
        }
    }

    override fun pause() {
        val cur = _mediaState.value
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = true
        pipPlayRetryGeneration++
        sendPipControl("pause")
        val targetTabId = cur?.tabId
        if (inPictureInPicture) {
            mainHandler.postDelayed(
                {
                    if (!pictureInPicturePlaybackExpected) {
                        runCatching { mediaSessionForCommand(targetTabId)?.pause() }
                    }
                },
                80L,
            )
        } else {
            runCatching { mediaSessionForCommand(targetTabId)?.pause() }
        }
        if (cur != null) {
            val updated = cur.copy(isPlaying = false, playbackRate = 0f)
            mediaStatesByTab[cur.tabId] = updated
            publishResolvedMediaState()
        }
    }

    override fun stop() {
        val cur = _mediaState.value
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = false
        pipPlayRetryGeneration++
        sendPipControl("pause")
        mediaSessionForCommand(cur?.tabId)?.stop()
        if (cur != null) {
            mediaStatesByTab.remove(cur.tabId)
        } else {
            mediaStatesByTab.clear()
        }
        activeMediaSession = null
        liveSessions.forEach { it.setKeepMediaActive(false) }
        publishResolvedMediaState()
    }

    override fun nextTrack() {
        val cur = _mediaState.value
        if (cur?.isPrivate == true) return
        mediaSessionForCommand(cur?.tabId)?.nextTrack()
    }

    override fun previousTrack() {
        val cur = _mediaState.value
        if (cur?.isPrivate == true) return
        mediaSessionForCommand(cur?.tabId)?.previousTrack()
    }

    override fun seekTo(positionMs: Long) {
        val cur = _mediaState.value ?: return
        if (cur.isPrivate || !cur.canSeek || cur.durationMs <= 0L) return
        val clamped = positionMs.coerceIn(0L, cur.durationMs)
        mediaSessionForCommand(cur.tabId)?.seekTo(clamped / 1000.0, true)
        mediaStatesByTab[cur.tabId] = cur.copy(positionMs = clamped)
        publishResolvedMediaState()
    }

    override fun seekBy(deltaMs: Long) {
        val cur = _mediaState.value ?: return
        if (cur.isPrivate) return
        val targetSession = mediaSessionForCommand(cur.tabId)
        if (cur.durationMs > 0L && cur.canSeek && cur.positionMs >= 0L) {
            seekTo(cur.positionMs + deltaMs)
        } else if (deltaMs >= 0L) {
            targetSession?.seekForward()
        } else {
            targetSession?.seekBackward()
        }
    }

    override fun toggleMute() {
        val cur = _mediaState.value ?: return
        val nextMuted = !cur.isMuted
        mediaSessionForCommand(cur.tabId)?.muteAudio(nextMuted)
        mediaStatesByTab[cur.tabId] = cur.copy(isMuted = nextMuted)
        publishResolvedMediaState()
    }

    fun findPipOwnerWrapper(): GeckoSessionWrapper? {
        val targetId = pipOwnerTabId ?: _mediaState.value?.tabId ?: activeSessionProvider()?.tabId
        return liveSessions.firstOrNull {
            !it.isPrivateTab && it.tabId == targetId && (pipOwnerSessionToken == 0L || it.sessionToken == pipOwnerSessionToken)
        } ?: activeSessionProvider()?.takeUnless { it.isPrivateTab }
    }

    fun reconcileKeepMediaActive() {
        val media = _mediaState.value
        val backgroundAudioEnabled = backgroundAudioEnabledProvider()
        val playingTabId = if (backgroundAudioEnabled && media != null && !media.isPrivate && media.isPlaying) {
            media.tabId
        } else {
            null
        }
        val pipKeepTabId = if (inPictureInPicture || isTransitionWindowActive() || miniPlayerActive) {
            pipOwnerTabId ?: miniPlayerOwnerTabId ?: media?.takeUnless { it.isPrivate }?.tabId
        } else {
            null
        }
        liveSessions.forEach { wrapper ->
            if (wrapper.isPrivateTab) {
                wrapper.session.settings.suspendMediaWhenInactive = true
                wrapper.setKeepMediaActive(false)
                return@forEach
            }
            wrapper.session.settings.suspendMediaWhenInactive = !backgroundAudioEnabled
            val keep = wrapper.tabId == playingTabId || wrapper.tabId == pipKeepTabId
            wrapper.setKeepMediaActive(keep)
        }
    }

    fun prepareForPictureInPicture(mediaTabId: String?, expectPlayback: Boolean) {
        val targetId = mediaTabId?.takeIf { it.isNotBlank() } ?: _mediaState.value?.tabId ?: activeSessionProvider()?.tabId
        val candidate = liveSessions.firstOrNull { it.tabId == targetId } ?: activeSessionProvider()
        if (candidate == null || candidate.isPrivateTab) return
        pipOwnerTabId = candidate.tabId
        pipOwnerSessionToken = candidate.sessionToken
        pipOwnerNavGen = candidate.navigationGeneration
        pictureInPicturePlaybackExpected = expectPlayback
        explicitUserPaused = !expectPlayback
        pipTransitionStartedAtMs = SystemClock.elapsedRealtime()
        setSuspendBackgroundVideoPref(suspendEnabled = false)
        candidate.setKeepMediaActive(true)
        candidate.session.setActive(true)
        sendPipVideoIsolation(true)
    }

    fun onPictureInPictureModeChanged(inPip: Boolean) {
        inPictureInPicture = inPip
        val wrapper = findPipOwnerWrapper()
        val view = geckoViewProvider()
        if (inPip) {
            if (wrapper == null || wrapper.isPrivateTab) return
            if (pipOwnerTabId == null) {
                pipOwnerTabId = wrapper.tabId
                pipOwnerSessionToken = wrapper.sessionToken
                pipOwnerNavGen = wrapper.navigationGeneration
            }
            if (!explicitUserPaused && mediaStatesByTab[wrapper.tabId]?.isPlaying == true) {
                pictureInPicturePlaybackExpected = true
            }
            setSuspendBackgroundVideoPref(suspendEnabled = false)
            wrapper.setKeepMediaActive(true)
            wrapper.session.setActive(true)
            val gecko = wrapper.session
            if (pipCompositorSession !== gecko) {
                pipCompositorSession?.compositorController?.onPipModeChanged(false)
                runCatching { gecko.compositorController.onPipModeChanged(true) }
                pipCompositorSession = gecko
            }
            view?.post { view.requestLayout() }
            sendPipVideoIsolation(true)
            if (pictureInPicturePlaybackExpected && !explicitUserPaused) {
                resumePictureInPicturePlayback()
            }
        } else {
            view?.post { view.requestLayout() }
            pipPlayRetryGeneration++
        }
    }

    fun requestVideoLayoutRestore(onAck: (Boolean) -> Unit) {
        sendPipVideoIsolation(expected = false, onRestoreAck = onAck)
    }

    fun dispatchCompositorExitPip() {
        val target = pipCompositorSession ?: findPipOwnerWrapper()?.session
        if (target != null) {
            runCatching { target.compositorController.onPipModeChanged(false) }
        }
        pipCompositorSession = null
    }

    fun awaitNextHostFrameDrawn(onDrawn: () -> Unit): () -> Unit {
        val view = geckoViewProvider()
        val compositor = findPipOwnerWrapper()?.session?.compositorController
            ?: activeSessionProvider()?.session?.compositorController
        var completed = false
        var drawCb: Runnable? = null
        val finish = {
            if (!completed) {
                completed = true
                drawCb?.let { cb -> runCatching { compositor?.removeDrawCallback(cb) } }
                onDrawn()
            }
        }
        if (compositor != null) {
            val cb = Runnable { mainHandler.post { finish() } }
            drawCb = cb
            runCatching { compositor.addDrawCallback(cb) }
        }
        view?.postOnAnimation {
            view.post { finish() }
        } ?: mainHandler.post(finish)
        return {
            completed = true
            drawCb?.let { cb -> runCatching { compositor?.removeDrawCallback(cb) } }
        }
    }

    fun completePictureInPictureReturn(resumeIfExpected: Boolean) {
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = null
        setSuspendBackgroundVideoPref(suspendEnabled = null)
        if (pictureInPicturePlaybackExpected && !explicitUserPaused && resumeIfExpected) {
            mediaSessionForCommand(pipOwnerTabId)?.play()
        }
        miniPlayerActive = false
        miniPlayerOwnerTabId = null
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = false
        pipTransitionStartedAtMs = 0L
        pipOwnerTabId = null
        pipOwnerSessionToken = 0L
        pipOwnerNavGen = 0L
        pipPlayRetryGeneration++
        reconcileKeepMediaActive()
        publishResolvedMediaState()
    }

    fun isPipPlaybackExpected(): Boolean = pictureInPicturePlaybackExpected && !explicitUserPaused

    fun cancelPictureInPictureTransition() {
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = null
        sendPipVideoIsolation(false)
        setSuspendBackgroundVideoPref(suspendEnabled = null)
        inPictureInPicture = false
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = false
        pipTransitionStartedAtMs = 0L
        pipOwnerTabId = null
        pipOwnerSessionToken = 0L
        pipOwnerNavGen = 0L
        pipPlayRetryGeneration++
        dispatchCompositorExitPip()
        reconcileKeepMediaActive()
        publishResolvedMediaState()
    }

    private fun setSuspendBackgroundVideoPref(suspendEnabled: Boolean?) {
        if (runtimeProvider() == null) return
        runCatching {
            if (suspendEnabled == null) {
                GeckoPreferenceController.clearGeckoUserPref(PREF_SUSPEND_BACKGROUND_VIDEO)
            } else {
                GeckoPreferenceController.setGeckoPref(
                    PREF_SUSPEND_BACKGROUND_VIDEO,
                    suspendEnabled,
                    GeckoPreferenceController.PREF_BRANCH_USER,
                )
            }
        }
    }

    fun currentOwnerNavigationGeneration(): Long =
        findPipOwnerWrapper()?.navigationGeneration ?: _mediaState.value?.navigationGeneration ?: 1L

    fun sendPipVideoIsolation(
        expected: Boolean,
        onRestoreAck: ((Boolean) -> Unit)? = null,
    ) {
        val navGen = currentOwnerNavigationGeneration()
        val req = videoLayoutTracker.issueRequest(navigationGeneration = navGen, expected = expected)
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = if (!expected) onRestoreAck else null
        val port = mediaPortProvider()
        if (port == null) {
            if (!expected) {
                pendingRestoreAckCallback = null
                onRestoreAck?.invoke(true)
            }
            return
        }
        if (!expected && onRestoreAck != null) {
            val timeout = Runnable {
                if (pendingRestoreAckCallback === onRestoreAck) {
                    pendingRestoreAckCallback = null
                    pipRestoreTimeoutRunnable = null
                    onRestoreAck.invoke(false)
                }
            }
            pipRestoreTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 1_200L)
        }
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("type", "pip_video")
                    .put("requestId", req.requestId)
                    .put("nonce", req.nonce)
                    .put("navigationGeneration", req.navigationGeneration)
                    .put("expected", req.expected),
            )
        }.onFailure {
            if (!expected) {
                pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
                pipRestoreTimeoutRunnable = null
                pendingRestoreAckCallback = null
                onRestoreAck?.invoke(false)
            }
        }
    }

    private fun sendPipControl(action: String) {
        runCatching {
            mediaPortProvider()?.postMessage(
                JSONObject().put("type", "pip_control").put("action", action),
            )
        }
    }

    fun setMiniPlayerMode(enabled: Boolean, mediaTabId: String?) {
        if (miniPlayerActive == enabled && (!enabled || miniPlayerOwnerTabId == mediaTabId)) return
        miniPlayerActive = enabled
        if (enabled) {
            val targetId = mediaTabId?.takeIf { it.isNotBlank() } ?: _mediaState.value?.tabId ?: activeSessionProvider()?.tabId
            val wrapper = liveSessions.firstOrNull { !it.isPrivateTab && it.tabId == targetId }
                ?: activeSessionProvider()?.takeUnless { it.isPrivateTab }
            if (wrapper == null) {
                miniPlayerActive = false
                miniPlayerOwnerTabId = null
                return
            }
            miniPlayerOwnerTabId = wrapper.tabId
            miniPlayerTransitionAtMs = SystemClock.elapsedRealtime()
            if (pipOwnerTabId == null) {
                pipOwnerTabId = wrapper.tabId
                pipOwnerSessionToken = wrapper.sessionToken
                pipOwnerNavGen = wrapper.navigationGeneration
            }
            val wasPlaying = mediaStatesByTab[wrapper.tabId]?.isPlaying == true || _mediaState.value?.isPlaying == true
            pictureInPicturePlaybackExpected = wasPlaying
            explicitUserPaused = !wasPlaying
            setSuspendBackgroundVideoPref(suspendEnabled = false)
            wrapper.setKeepMediaActive(true)
            wrapper.session.setActive(true)
            geckoViewProvider()?.let { view ->
                bindGeckoSessionToView(view, wrapper.session)
            }
            sendPipVideoIsolation(true)
            reconcileKeepMediaActive()
        } else {
            miniPlayerOwnerTabId = null
            if (!inPictureInPicture && !isTransitionWindowActive()) {
                miniPlayerTransitionAtMs = SystemClock.elapsedRealtime()
                if (pendingRestoreAckCallback == null) {
                    sendPipVideoIsolation(false)
                }
                if (!pictureInPicturePlaybackExpected) {
                    setSuspendBackgroundVideoPref(suspendEnabled = null)
                }
                pipOwnerTabId = null
                pipOwnerSessionToken = 0L
                pipOwnerNavGen = 0L
                reconcileKeepMediaActive()
                geckoViewProvider()?.let { view ->
                    bindGeckoSessionToView(view, activeSessionProvider()?.session)
                }
            }
        }
    }

    private companion object {
        const val PREF_SUSPEND_BACKGROUND_VIDEO = "media.suspend-background-video.enabled"
    }
}
