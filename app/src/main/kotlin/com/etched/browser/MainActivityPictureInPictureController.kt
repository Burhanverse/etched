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
import android.os.SystemClock
import android.util.Rational
import android.view.View
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import com.etched.browser.browser.PipRestorationGate
import com.etched.browser.browser.PipRules
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PipPolicy
import com.etched.browser.enginegecko.GeckoEngine

/**
 * Coordinates Android Picture-in-Picture capability checks, strict in-app PiP eligibility,
 * API 35 auto-enter vs API <=34 explicit entry on minimize, RemoteActions, entry-only
 * sourceRectHint, and generation-gated return sequence (cover -> compositor -> layout -> ack -> readback -> draw).
 */
internal class MainActivityPictureInPictureController(
    private val activity: MainActivity,
    private val engine: GeckoEngine,
    private val isInAppPip: () -> Boolean,
    private val isVideoOnlyPresentation: () -> Boolean,
    private val setVideoOnlyPresentation: (Boolean) -> Unit,
    private val onRestorationCoverChanged: (Boolean) -> Unit,
    private val onPipActiveChanged: (Boolean) -> Unit = {},
    private val onExitedSystemPip: () -> Unit = {},
    private val togglePlayAction: String,
    private val nextTrackAction: String,
) {
    private var videoBounds: Rect? = null
    private var returnLayoutListener: View.OnLayoutChangeListener? = null
    private var returnLayoutTimeoutRunnable: Runnable? = null
    private var returnInProgress = false
    private var modeEntered = false
    private var entryRequestGeneration = 0
    private val restorationGate = PipRestorationGate(deadlineMs = PipRestorationGate.DEFAULT_DEADLINE_MS)
    private var deadlineRunnable: Runnable? = null
    private var activeDrawWaitCancel: (() -> Unit)? = null
    private var lastAutoEnterEnabled: Boolean? = null
    private var lastIsPlaying: Boolean? = null
    private var lastIsInAppPip: Boolean? = null
    private var lastAspectRatio: Rational? = null
    private var lastOwnerTabId: String? = null
    private var lastOwnerNavGen: Long? = null

    fun supportsPictureInPicture(): Boolean =
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun onVideoBoundsChanged(bounds: Rect) {
        if (activity.isInPictureInPictureMode || returnInProgress || bounds.isEmpty) return
        videoBounds = Rect(bounds)
    }

    fun isAutoPipEligible(
        ms: MediaPlaybackState?,
        selectedTabId: String?,
    ): Boolean {
        if (ms == null) return false
        val tracks = if (ms.videoTrackCount > 0) ms.videoTrackCount else if (ms.hasVideo) 1 else 0
        return PipRules.isEligibleForPip(
            PipRules.PipEligibilityInput(
                isSelectedRegularTab = !ms.isPrivate && ms.tabId.isNotBlank() && ms.tabId == selectedTabId,
                isPrivate = ms.isPrivate,
                sessionActive = ms.isActive,
                navigationGeneration = ms.navigationGeneration,
                expectedNavigationGeneration = ms.navigationGeneration,
                isInAppPip = isInAppPip(),
                isPlaying = ms.isPlaying,
                videoTrackCount = tracks,
                videoWidth = ms.videoWidth,
                videoHeight = ms.videoHeight,
                isInPipMode = activity.isInPictureInPictureMode,
                supportsPip = supportsPictureInPicture(),
            ),
        )
    }

    fun requestPictureInPicture(
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
        switchToTab: (String) -> Unit,
    ): Boolean {
        if (!supportsPictureInPicture()) return false
        if (mediaState == null || mediaState.isPrivate || !mediaState.isActive) return false
        if (!mediaState.hasVideo) return false
        val expectPlayback = mediaState.isPlaying
        val targetTabId = mediaState.tabId.takeIf { it.isNotBlank() } ?: return false
        val needsTabSwitch = targetTabId != selectedTabId

        restorationGate.cancelForNewPipEntry()
        cancelReturnCallbacks()
        onRestorationCoverChanged(false)
        returnInProgress = false
        setVideoOnlyPresentation(true)

        if (needsTabSwitch) {
            switchToTab(targetTabId)
        }
        engine.prepareForPictureInPicture(targetTabId, expectPlayback)

        val gen = ++entryRequestGeneration
        val delayMs = if (needsTabSwitch) TAB_SWITCH_PIP_HANDOFF_MS else 0L
        val enterTask = Runnable {
            if (gen != entryRequestGeneration || activity.isInPictureInPictureMode) return@Runnable
            val latest = engine.media.state.value ?: mediaState
            if (latest.isPrivate) {
                cancelTransition(selectedTabId)
                return@Runnable
            }
            val entered = runCatching {
                activity.enterPictureInPictureMode(
                    buildParams(
                        ms = latest,
                        autoEnterEnabled = false,
                        includeSourceRect = isInAppPip(),
                    ),
                )
            }.getOrDefault(false)
            if (!entered) {
                cancelTransition(selectedTabId)
            }
        }
        if (delayMs > 0L) {
            activity.window.decorView.postDelayed(enterTask, delayMs)
        } else {
            activity.window.decorView.post(enterTask)
        }
        return true
    }

    fun onPictureInPictureRequested(
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
        switchToTab: (String) -> Unit,
    ): Boolean {
        if (!isAutoPipEligible(mediaState, selectedTabId)) return false
        return requestPictureInPicture(mediaState, selectedTabId, switchToTab)
    }

    fun prepareAutomaticEntry(
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
    ): Boolean {
        if (!isAutoPipEligible(mediaState, selectedTabId)) {
            return false
        }
        val playing = mediaState ?: return false
        val policy = PipRules.entryPolicyForSdk(Build.VERSION.SDK_INT, supportsPictureInPicture())
        if (policy.path == PipRules.PipEntryPath.UNSUPPORTED) return false

        restorationGate.cancelForNewPipEntry()
        cancelReturnCallbacks()
        onRestorationCoverChanged(false)
        returnInProgress = false
        setVideoOnlyPresentation(true)
        engine.prepareForPictureInPicture(playing.tabId, expectPlayback = true)
        updateParams(playing, selectedTabId)

        if (policy.enterExplicitlyOnLeaveHint) {
            val entered = runCatching {
                activity.enterPictureInPictureMode(
                    buildParams(
                        ms = playing,
                        autoEnterEnabled = false,
                        includeSourceRect = true,
                    ),
                )
            }.getOrDefault(false)
            if (!entered) {
                cancelTransition(selectedTabId)
                return false
            }
        }
        return true
    }

    fun onModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
        selectedTabId: String?,
    ) {
        if (isInPictureInPictureMode) {
            restorationGate.cancelForNewPipEntry()
            cancelReturnCallbacks()
            onRestorationCoverChanged(false)
            returnInProgress = false
            modeEntered = true
            setVideoOnlyPresentation(true)
            onPipActiveChanged(true)
            engine.onPictureInPictureModeChanged(true)
        } else {
            returnInProgress = true
            onExitedSystemPip()
            onPipActiveChanged(false)
            engine.onPictureInPictureModeChanged(false)
            runReturnRestorationSequence(newConfig, selectedTabId)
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
            if (ms != null && isAutoPipEligible(ms, selectedTabId)) {
                restorationGate.cancelForNewPipEntry()
                cancelReturnCallbacks()
                onRestorationCoverChanged(false)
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
        restorationGate.cancelForNewPipEntry()
        cancelReturnCallbacks()
        onRestorationCoverChanged(false)
        returnInProgress = false
        modeEntered = false
        setVideoOnlyPresentation(false)
        engine.cancelPictureInPictureTransition()
        ViewCompat.requestApplyInsets(activity.window.decorView)
        lastAutoEnterEnabled = null
        updateParams(engine.media.state.value, selectedTabId)
    }

    fun updateParams(ms: MediaPlaybackState?, selectedTabId: String?) {
        if (!supportsPictureInPicture() || returnInProgress) return
        val policy = PipRules.entryPolicyForSdk(Build.VERSION.SDK_INT, supportsPip = true)
        val inAppPipNow = isInAppPip()
        val autoEnter = policy.useAutoEnterParam && isAutoPipEligible(ms, selectedTabId)
        val aspect = computeAspectRatio(ms)
        val playing = ms?.isPlaying == true && ms.isPrivate != true
        val ownerTab = ms?.takeUnless { it.isPrivate }?.tabId
        val ownerGen = ms?.navigationGeneration ?: 0L
        if (lastAutoEnterEnabled == autoEnter &&
            lastIsPlaying == playing &&
            lastIsInAppPip == inAppPipNow &&
            lastAspectRatio == aspect &&
            lastOwnerTabId == ownerTab &&
            lastOwnerNavGen == ownerGen
        ) {
            return
        }
        lastAutoEnterEnabled = autoEnter
        lastIsPlaying = playing
        lastIsInAppPip = inAppPipNow
        lastAspectRatio = aspect
        lastOwnerTabId = ownerTab
        lastOwnerNavGen = ownerGen
        runCatching {
            activity.setPictureInPictureParams(
                buildParams(
                    ms = ms,
                    autoEnterEnabled = autoEnter,
                    includeSourceRect = autoEnter && inAppPipNow && !activity.isInPictureInPictureMode,
                ),
            )
        }
    }

    fun onDestroy() {
        entryRequestGeneration++
        restorationGate.cancelForNewPipEntry()
        cancelReturnCallbacks()
    }

    private fun runReturnRestorationSequence(
        configuration: Configuration,
        selectedTabId: String?,
    ) {
        cancelReturnCallbacks()
        val decorView = activity.window.decorView
        val gen = restorationGate.beginReturn(SystemClock.elapsedRealtime())

        // 1. Mount restoration cover BEFORE un-isolating/signaling compositor
        onRestorationCoverChanged(true)
        setVideoOnlyPresentation(false)
        ViewCompat.requestApplyInsets(decorView)

        // 2. Forward CompositorController.onPipModeChanged(false) ONCE for this return
        if (restorationGate.consumeCompositorExitSignal(gen, isPreparing = false)) {
            engine.dispatchCompositorExitPip()
        }

        // 3. Hard 2s deadline releasing ONLY this return's cover
        val deadlineTask = Runnable {
            if (restorationGate.checkDeadline(SystemClock.elapsedRealtime(), gen) &&
                !activity.isInPictureInPictureMode
            ) {
                finalizeReturnCleanup(gen, selectedTabId)
            }
        }
        deadlineRunnable = deadlineTask
        decorView.postDelayed(deadlineTask, PipRestorationGate.DEFAULT_DEADLINE_MS)

        fun maybeLiftCover() {
            if (gen != restorationGate.generation || activity.isInPictureInPictureMode) return
            if (!restorationGate.coverActive) {
                finalizeReturnCleanup(gen, selectedTabId)
            }
        }

        // 4. Signal chain: inset/host layout -> content restoration ack -> pixel readback -> host frame drawn
        waitForExpandedLayout(configuration) {
            if (!restorationGate.markLayoutReady(gen) || gen != restorationGate.generation) return@waitForExpandedLayout
            maybeLiftCover()
            engine.requestVideoLayoutRestore { _ ->
                decorView.post {
                    if (!restorationGate.markContentRestored(gen) || gen != restorationGate.generation) return@post
                    maybeLiftCover()
                    engine.captureReadbackAndRecycle {
                        decorView.post {
                            if (!restorationGate.markPixelReadbackDone(gen) || gen != restorationGate.generation) {
                                return@post
                            }
                            maybeLiftCover()
                            activeDrawWaitCancel = engine.awaitNextHostFrameDrawn {
                                if (restorationGate.markHostFrameDrawn(gen)) {
                                    maybeLiftCover()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun waitForExpandedLayout(
        configuration: Configuration,
        onReady: () -> Unit,
    ) {
        val decorView = activity.window.decorView
        val density = activity.resources.displayMetrics.density
        val targetWidth = (configuration.screenWidthDp * density).toInt()
        val targetHeight = (configuration.screenHeightDp * density).toInt()
        val tolerance = (RETURN_LAYOUT_TOLERANCE_DP * density).toInt()

        fun isExpandedLayout(width: Int, height: Int): Boolean =
            width > 0 && height > 0 && targetWidth > 0 && targetHeight > 0 &&
                width >= targetWidth - tolerance && height >= targetHeight - tolerance

        if (isExpandedLayout(decorView.width, decorView.height)) {
            decorView.post(onReady)
            return
        }

        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View?,
                left: Int,
                top: Int,
                right: Int,
                bottom: Int,
                oldLeft: Int,
                oldTop: Int,
                oldRight: Int,
                oldBottom: Int,
            ) {
                if (!activity.isInPictureInPictureMode && isExpandedLayout(right - left, bottom - top)) {
                    cancelReturnLayoutWait()
                    onReady()
                }
            }
        }
        returnLayoutListener = listener
        decorView.addOnLayoutChangeListener(listener)
        val timeout = Runnable {
            if (returnLayoutListener === listener && !activity.isInPictureInPictureMode) {
                cancelReturnLayoutWait()
                onReady()
            }
        }
        returnLayoutTimeoutRunnable = timeout
        decorView.postDelayed(timeout, RETURN_LAYOUT_TIMEOUT_MS)
    }

    private fun finalizeReturnCleanup(gen: Long, selectedTabId: String?) {
        if (gen != restorationGate.generation || activity.isInPictureInPictureMode) return
        cancelReturnCallbacks()
        onRestorationCoverChanged(false)
        returnInProgress = false
        modeEntered = false
        val isForegroundStarted = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        engine.completePictureInPictureReturn(
            resumeIfExpected = PipPolicy.shouldResumePlaybackOnPipReturn(
                playbackExpected = engine.isPipPlaybackExpected(),
                isActivityStarted = isForegroundStarted,
            ),
        )
        lastAutoEnterEnabled = null
        updateParams(engine.media.state.value, selectedTabId)
    }

    private fun cancelReturnCallbacks() {
        cancelReturnLayoutWait()
        deadlineRunnable?.let { activity.window.decorView.removeCallbacks(it) }
        deadlineRunnable = null
        activeDrawWaitCancel?.invoke()
        activeDrawWaitCancel = null
    }

    private fun cancelReturnLayoutWait() {
        returnLayoutTimeoutRunnable?.let { activity.window.decorView.removeCallbacks(it) }
        returnLayoutTimeoutRunnable = null
        val listener = returnLayoutListener ?: return
        activity.window.decorView.removeOnLayoutChangeListener(listener)
        returnLayoutListener = null
    }

    private fun computeAspectRatio(ms: MediaPlaybackState?): Rational {
        val frac = PipRules.computeAspectRatio(ms?.videoWidth ?: 0, ms?.videoHeight ?: 0)
        return Rational(frac.numerator, frac.denominator)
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
