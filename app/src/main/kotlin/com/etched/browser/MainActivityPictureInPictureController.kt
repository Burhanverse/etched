// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import android.view.View
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PipPolicy
import com.etched.browser.enginegecko.GeckoEngine

/**
 * Coordinates Android Picture-in-Picture transitions, RemoteActions, sourceRectHint,
 * tab-switch handoff, and post-PiP layout restoration (modeled on candy-browser).
 */
internal class MainActivityPictureInPictureController(
    private val activity: MainActivity,
    private val engine: GeckoEngine,
    private val isVideoOnlyPresentation: () -> Boolean,
    private val setVideoOnlyPresentation: (Boolean) -> Unit,
    private val togglePlayAction: String,
    private val nextTrackAction: String,
) {
    private var videoBounds: Rect? = null
    private var returnLayoutListener: View.OnLayoutChangeListener? = null
    private var returnInProgress = false
    private var returnRestorationPending = false
    private var returnRestorationGeneration = 0
    private var modeEntered = false
    private var entryRequestGeneration = 0
    private var lastAutoEnterEnabled: Boolean? = null
    private var lastIsPlaying: Boolean? = null
    private var lastIsFullscreen: Boolean? = null
    private var lastAspectRatio: Rational? = null

    fun supportsPictureInPicture(): Boolean =
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun onVideoBoundsChanged(bounds: Rect) {
        if (!bounds.isEmpty) {
            videoBounds = Rect(bounds)
        }
    }

    fun requestPictureInPicture(
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
        switchToTab: (String) -> Unit,
    ): Boolean {
        if (!supportsPictureInPicture()) return false
        val expectPlayback = mediaState?.isPlaying == true
        val targetTabId = mediaState?.tabId?.takeIf { it.isNotBlank() }
        val needsTabSwitch = targetTabId != null && targetTabId != selectedTabId

        returnRestorationGeneration++
        returnRestorationPending = false
        setVideoOnlyPresentation(true)

        if (needsTabSwitch && targetTabId != null) {
            switchToTab(targetTabId)
        }
        engine.prepareForPictureInPicture(targetTabId ?: selectedTabId, expectPlayback)

        val gen = ++entryRequestGeneration
        val delayMs = if (needsTabSwitch) TAB_SWITCH_PIP_HANDOFF_MS else 0L
        val enterTask = Runnable {
            if (gen != entryRequestGeneration || activity.isInPictureInPictureMode) return@Runnable
            val latest = engine.media.state.value ?: mediaState
            val entered = runCatching {
                activity.enterPictureInPictureMode(
                    buildParams(
                        ms = latest,
                        autoEnterEnabled = false,
                        includeSourceRect = engine.isFullscreen.value,
                    ),
                )
            }.getOrDefault(false)
            if (!entered) {
                cancelTransition()
            }
        }
        if (delayMs > 0L) {
            activity.window.decorView.postDelayed(enterTask, delayMs)
        } else {
            activity.window.decorView.post(enterTask)
        }
        return true
    }

    fun prepareAutomaticEntry(
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
    ): Boolean {
        if (!PipPolicy.shouldAutoEnterPip(supportsPictureInPicture(), activity.isInPictureInPictureMode, mediaState, selectedTabId)) {
            return false
        }
        val playing = mediaState ?: return false
        returnRestorationGeneration++
        returnRestorationPending = false
        setVideoOnlyPresentation(true)
        engine.prepareForPictureInPicture(playing.tabId, expectPlayback = true)
        updateParams(playing, selectedTabId)
        return true
    }

    fun onModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
        selectedTabId: String?,
    ) {
        if (isInPictureInPictureMode) {
            returnRestorationGeneration++
            returnRestorationPending = false
            returnInProgress = false
            modeEntered = true
            cancelReturnLayoutWait()
            setVideoOnlyPresentation(true)
            engine.onPictureInPictureModeChanged(true)
        } else {
            returnInProgress = true
            engine.onPictureInPictureModeChanged(false)
            completeReturnAfterLayout(newConfig, selectedTabId)
        }
        lastAutoEnterEnabled = null
        updateParams(engine.media.state.value, selectedTabId)
    }

    fun onUiStateChanged(
        pipState: PictureInPictureUiState,
        selectedTabId: String?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && pipState.isTransitioningToPip) {
            val ms = engine.media.state.value
            if (ms != null && ms.isPlaying && ms.tabId == selectedTabId) {
                setVideoOnlyPresentation(true)
                engine.prepareForPictureInPicture(ms.tabId, expectPlayback = true)
            }
        }
    }

    fun reconcileOnResume(selectedTabId: String?) {
        if (!activity.isInPictureInPictureMode && !modeEntered && !returnInProgress && isVideoOnlyPresentation()) {
            cancelTransition(selectedTabId)
        }
    }

    fun cancelTransition(selectedTabId: String? = null) {
        entryRequestGeneration++
        returnRestorationGeneration++
        returnRestorationPending = false
        returnInProgress = false
        modeEntered = false
        cancelReturnLayoutWait()
        setVideoOnlyPresentation(false)
        engine.cancelPictureInPictureTransition()
        ViewCompat.requestApplyInsets(activity.window.decorView)
        lastAutoEnterEnabled = null
        updateParams(engine.media.state.value, selectedTabId)
    }

    fun updateParams(ms: MediaPlaybackState?, selectedTabId: String?) {
        if (!supportsPictureInPicture() || returnInProgress) return
        val autoEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            PipPolicy.shouldAutoEnterPip(
                supportsPip = true,
                isInPipMode = activity.isInPictureInPictureMode,
                mediaState = ms,
                selectedTabId = selectedTabId,
            )
        val aspect = computeAspectRatio(ms)
        val playing = ms?.isPlaying == true
        val fullscreen = engine.isFullscreen.value
        if (lastAutoEnterEnabled == autoEnter &&
            lastIsPlaying == playing &&
            lastIsFullscreen == fullscreen &&
            lastAspectRatio == aspect
        ) {
            return
        }
        lastAutoEnterEnabled = autoEnter
        lastIsPlaying = playing
        lastIsFullscreen = fullscreen
        lastAspectRatio = aspect
        runCatching {
            activity.setPictureInPictureParams(
                buildParams(
                    ms = ms,
                    autoEnterEnabled = autoEnter,
                    includeSourceRect = autoEnter && fullscreen && !activity.isInPictureInPictureMode,
                ),
            )
        }
    }

    fun onDestroy() {
        entryRequestGeneration++
        returnRestorationGeneration++
        cancelReturnLayoutWait()
    }

    private fun completeReturnAfterLayout(
        configuration: Configuration,
        selectedTabId: String?,
    ) {
        cancelReturnLayoutWait()
        val decorView = activity.window.decorView
        val density = activity.resources.displayMetrics.density
        val targetWidth = (configuration.screenWidthDp * density).toInt()
        val targetHeight = (configuration.screenHeightDp * density).toInt()
        val tolerance = (RETURN_LAYOUT_TOLERANCE_DP * density).toInt()

        fun isExpandedLayout(width: Int, height: Int): Boolean =
            width > 0 && height > 0 && targetWidth > 0 && targetHeight > 0 &&
                width >= targetWidth - tolerance && height >= targetHeight - tolerance

        if (isExpandedLayout(decorView.width, decorView.height)) {
            finishReturn(selectedTabId)
            return
        }

        val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            if (!activity.isInPictureInPictureMode && isExpandedLayout(right - left, bottom - top)) {
                cancelReturnLayoutWait()
                finishReturn(selectedTabId)
            }
        }
        returnLayoutListener = listener
        decorView.addOnLayoutChangeListener(listener)
        decorView.postDelayed(
            {
                if (returnLayoutListener === listener && !activity.isInPictureInPictureMode) {
                    cancelReturnLayoutWait()
                    finishReturn(selectedTabId)
                }
            },
            RETURN_LAYOUT_TIMEOUT_MS,
        )
    }

    private fun finishReturn(selectedTabId: String?) {
        if (!returnInProgress || returnRestorationPending) return
        returnRestorationPending = true
        val gen = ++returnRestorationGeneration
        setVideoOnlyPresentation(false)
        ViewCompat.requestApplyInsets(activity.window.decorView)
        activity.window.decorView.post {
            if (gen != returnRestorationGeneration || activity.isInPictureInPictureMode) return@post
            returnRestorationPending = false
            returnInProgress = false
            modeEntered = false
            val isForegroundStarted = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            engine.completePictureInPictureReturn(
                resumeIfExpected = PipPolicy.shouldResumePlaybackOnPipReturn(
                    playbackExpected = true,
                    isActivityStarted = isForegroundStarted,
                ),
            )
            lastAutoEnterEnabled = null
            updateParams(engine.media.state.value, selectedTabId)
        }
    }

    private fun cancelReturnLayoutWait() {
        val listener = returnLayoutListener ?: return
        activity.window.decorView.removeOnLayoutChangeListener(listener)
        returnLayoutListener = null
    }

    private fun computeAspectRatio(ms: MediaPlaybackState?): Rational {
        if (ms != null && ms.videoWidth > 0 && ms.videoHeight > 0) {
            val raw = ms.videoWidth.toFloat() / ms.videoHeight.toFloat()
            val clamped = raw.coerceIn(0.45f, 2.35f)
            return Rational((clamped * 1000f).toInt(), 1000)
        }
        return Rational(16, 9)
    }

    private fun computeSourceRectHint(aspectRatio: Rational): Rect? {
        val bounds = videoBounds?.takeIf { !it.isEmpty } ?: run {
            val r = Rect()
            if (activity.window.decorView.getGlobalVisibleRect(r) && !r.isEmpty) r else return null
        }
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return null
        val aw = aspectRatio.numerator.coerceAtLeast(1)
        val ah = aspectRatio.denominator.coerceAtLeast(1)
        val fitsByWidth = w.toLong() * ah <= h.toLong() * aw
        val sw: Int
        val sh: Int
        if (fitsByWidth) {
            sw = w
            sh = (w.toLong() * ah / aw).toInt().coerceAtLeast(1)
        } else {
            sh = h
            sw = (h.toLong() * aw / ah).toInt().coerceAtLeast(1)
        }
        val left = bounds.left + (w - sw) / 2
        val top = bounds.top + (h - sh) / 2
        return Rect(left, top, left + sw, top + sh)
    }

    private fun buildParams(
        ms: MediaPlaybackState?,
        autoEnterEnabled: Boolean,
        includeSourceRect: Boolean,
    ): PictureInPictureParams {
        val ratio = computeAspectRatio(ms)
        val isPlaying = ms?.isPlaying == true
        val togglePi = PendingIntent.getBroadcast(
            activity,
            101,
            Intent(togglePlayAction).setPackage(activity.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val nextPi = PendingIntent.getBroadcast(
            activity,
            102,
            Intent(nextTrackAction).setPackage(activity.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleIcon = Icon.createWithResource(
            activity,
            if (isPlaying) com.etched.browser.coreui.R.drawable.ic_solar_pause
            else com.etched.browser.coreui.R.drawable.ic_solar_play,
        )
        val nextIcon = Icon.createWithResource(
            activity,
            com.etched.browser.coreui.R.drawable.ic_solar_skip_next,
        )
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(
                listOf(
                    RemoteAction(
                        toggleIcon,
                        if (isPlaying) "Pause" else "Play",
                        if (isPlaying) "Pause media" else "Play media",
                        togglePi,
                    ),
                    RemoteAction(
                        nextIcon,
                        "Next",
                        "Next track",
                        nextPi,
                    ),
                ),
            )
            .setSeamlessResizeEnabled(true)
        if (includeSourceRect) {
            computeSourceRectHint(ratio)?.let { builder.setSourceRectHint(it) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
        }
        return builder.build()
    }

    private companion object {
        const val TAB_SWITCH_PIP_HANDOFF_MS = 380L
        const val RETURN_LAYOUT_TOLERANCE_DP = 8
        const val RETURN_LAYOUT_TIMEOUT_MS = 1_500L
    }
}
