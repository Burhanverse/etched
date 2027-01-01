// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs

/**
 * Pure motion math for the right-edge panels drawer.
 *
 * Positions run from `0f` (closed, browser covers the screen) to `1f` (open).
 * Translations and velocities are in pixels and pixels/second, positive toward open
 * (swiping left from the right edge).
 */
object DrawerMotion {
    /** Share of the screen width the browser card moves aside. */
    const val WidthShare = 0.88f

    /** Maximum drawer travel on wide screens and tablets. */
    val MaxTravel: Dp = 560.dp

    /** Flick threshold (px/s) that decides the settle direction on its own. */
    val FlickVelocity: Dp = 400.dp

    /** Fraction of travel past which a slow release commits to changing state. */
    const val CommitFraction = 0.35f

    /** Maximum scrim dim applied over the shifted browser card when fully open. */
    const val MaxDim = 0.47f

    /** Overscroll distance past the leading drawer page that closes on release. */
    val OverscrollClose: Dp = 60.dp

    fun travel(widthPx: Float, maxTravelPx: Float): Float =
        minOf(widthPx * WidthShare, maxTravelPx).coerceAtLeast(0f)

    fun closesFromOverscroll(
        overscrollPx: Float,
        closeDistancePx: Float,
        closingVelocityPx: Float,
        flickVelocityPx: Float,
    ): Boolean = overscrollPx >= closeDistancePx || closingVelocityPx >= flickVelocityPx

    fun progress(restingOpen: Boolean, translationPx: Float, travelPx: Float): Float =
        progress(if (restingOpen) 1f else 0f, translationPx, travelPx)

    fun progress(start: Float, translationPx: Float, travelPx: Float): Float =
        if (travelPx <= 0f) start else (start + translationPx / travelPx).coerceIn(0f, 1f)

    fun settlesOpen(
        restingOpen: Boolean,
        progress: Float,
        velocityPx: Float,
        flickVelocityPx: Float,
    ): Boolean {
        if (abs(velocityPx) >= flickVelocityPx) return velocityPx > 0f
        return if (restingOpen) progress > 1f - CommitFraction else progress > CommitFraction
    }

    fun startVelocity(velocityPx: Float, travelPx: Float, towardOpen: Boolean): Float {
        if (travelPx <= 0f) return 0f
        val travels = velocityPx / travelPx
        return if (towardOpen) travels.coerceIn(0f, 8f) else travels.coerceIn(-8f, 0f)
    }

    internal fun springStiffnessForResponse(responseSeconds: Double): Float {
        val omega = (2.0 * PI) / responseSeconds
        return (omega * omega).toFloat()
    }
}

/**
 * State holder for the panels drawer shared via [LocalPanelsDrawer].
 * Reads of [progress] belong inside layout/draw lambdas so swipes never recompose root chrome.
 */
@Stable
class PanelsDrawerState internal constructor(
    initiallyOpen: Boolean,
    private val scope: CoroutineScope,
    private val onStateChange: () -> Unit,
    private val onCrossing: () -> Unit = {},
) {
    private var releaseOpens: Boolean? = null
    private var trackingStart = 0f
    private var settleJob: Job? = null
    private val positionState = mutableFloatStateOf(if (initiallyOpen) 1f else 0f)

    var isOpen by mutableStateOf(initiallyOpen)
        private set

    var isTracking by mutableStateOf(false)
        private set

    val progress: Float
        get() = positionState.floatValue

    var travelPx: Float = 1f
    var flickVelocityPx: Float = 1000f
    var reduceMotion: Boolean = false

    fun track(translationPx: Float) {
        if (!isTracking) {
            settleJob?.cancel()
            settleJob = null
            releaseOpens = isOpen
            trackingStart = progress
        }
        isTracking = true
        val target = DrawerMotion.progress(trackingStart, translationPx, travelPx)
        val opens = DrawerMotion.settlesOpen(isOpen, target, 0f, flickVelocityPx)
        if (opens != releaseOpens) {
            releaseOpens = opens
            onCrossing()
        }
        positionState.floatValue = target
    }

    fun endTracking(velocityPx: Float) {
        if (!isTracking) return
        val open = DrawerMotion.settlesOpen(isOpen, progress, velocityPx, flickVelocityPx)
        settle(open, velocityPx)
    }

    fun open() = settle(open = true)

    fun close() = settle(open = false)

    fun closeImmediate() {
        settleJob?.cancel()
        settleJob = null
        isOpen = false
        isTracking = false
        releaseOpens = null
        positionState.floatValue = 0f
    }

    private fun settle(open: Boolean, velocityPx: Float = 0f) {
        settleJob?.cancel()
        if (open != isOpen) onStateChange()
        isOpen = open
        isTracking = false
        releaseOpens = null
        val target = if (open) 1f else 0f
        val start = positionState.floatValue
        if (abs(start - target) < 0.0005f) {
            positionState.floatValue = target
            return
        }
        settleJob = scope.launch {
            if (reduceMotion) {
                animate(
                    initialValue = start,
                    targetValue = target,
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                ) { value, _ ->
                    positionState.floatValue = value.coerceIn(0f, 1f)
                }
            } else {
                animate(
                    initialValue = start,
                    targetValue = target,
                    initialVelocity = DrawerMotion.startVelocity(velocityPx, travelPx, towardOpen = open),
                    animationSpec = spring(
                        dampingRatio = 1f,
                        stiffness = DrawerMotion.springStiffnessForResponse(0.5),
                        visibilityThreshold = 0.0005f,
                    ),
                ) { value, _ ->
                    positionState.floatValue = value.coerceIn(0f, 1f)
                }
            }
            positionState.floatValue = target
        }
    }
}

val LocalPanelsDrawer = staticCompositionLocalOf<PanelsDrawerState?> { null }

internal fun PointerEvent.isSystemCancel(): Boolean =
    motionEvent == null && changes.all { !it.pressed }

enum class DrawerOpenPanDecision {
    WAIT,
    CLAIM,
    CANCEL,
}

/**
 * Axis-locked gesture decision for opening the panels drawer from StartPage content.
 * Strictly requires a leftward horizontal drag clearly exceeding vertical movement so
 * taps, long-presses, vertical scroll, pull gestures, and rightward back swipes never conflict.
 */
object DrawerOpenPanPolicy {
    const val HorizontalIntentRatio = 1.5f

    fun decide(
        dx: Float,
        dy: Float,
        touchSlop: Float,
        alreadyConsumed: Boolean,
        pressedPointerCount: Int,
        isDrawerOpen: Boolean,
    ): DrawerOpenPanDecision {
        if (isDrawerOpen || alreadyConsumed || pressedPointerCount != 1) {
            return DrawerOpenPanDecision.CANCEL
        }
        val distSq = dx * dx + dy * dy
        if (distSq <= touchSlop * touchSlop) {
            return DrawerOpenPanDecision.WAIT
        }
        return if (dx < 0f && abs(dx) > abs(dy) * HorizontalIntentRatio) {
            DrawerOpenPanDecision.CLAIM
        } else {
            DrawerOpenPanDecision.CANCEL
        }
    }
}

/**
 * Leftward horizontal pan anywhere on its host surface (e.g. StartPage or lock cover)
 * that drags the browser card aside 1:1 with the finger using root coordinates.
 */
@Composable
fun Modifier.drawerOpenPan(
    drawer: PanelsDrawerState,
    enabled: Boolean,
): Modifier {
    if (!enabled) return this
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val enabledNow by rememberUpdatedState(enabled)
    return this
        .onPlaced { coordinates = it }
        .pointerInput(drawer) {
            fun rootX(position: Offset): Float =
                coordinates?.localToRoot(position)?.x ?: position.x
            try {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                    )
                    if (!enabledNow || drawer.isOpen) return@awaitEachGesture
                    val startRootX = rootX(down.position)
                    val tracker = VelocityTracker()
                    var claimed = false
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent(
                            pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                        )
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (event.isSystemCancel() || change == null || !enabledNow) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) break
                        val pressedCount = event.changes.count { it.pressed }
                        val curRootX = rootX(change.position)
                        val dx = curRootX - startRootX
                        val dy = change.position.y - down.position.y
                        if (!claimed) {
                            when (
                                DrawerOpenPanPolicy.decide(
                                    dx = dx,
                                    dy = dy,
                                    touchSlop = viewConfiguration.touchSlop,
                                    alreadyConsumed = change.isConsumed,
                                    pressedPointerCount = pressedCount,
                                    isDrawerOpen = drawer.isOpen,
                                )
                            ) {
                                DrawerOpenPanDecision.WAIT -> continue
                                DrawerOpenPanDecision.CANCEL -> {
                                    cancelled = true
                                    break
                                }
                                DrawerOpenPanDecision.CLAIM -> {
                                    claimed = true
                                    tracker.addPosition(down.uptimeMillis, Offset(startRootX, 0f))
                                }
                            }
                        } else if (pressedCount != 1) {
                            cancelled = true
                            break
                        }
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, Offset(curRootX, 0f))
                        drawer.track((startRootX - curRootX).coerceAtLeast(0f))
                    }
                    if (claimed) {
                        drawer.endTracking(if (cancelled) 0f else -tracker.calculateVelocity().x)
                    }
                }
            } finally {
                if (drawer.isTracking) drawer.endTracking(0f)
            }
        }
}

/**
 * Rightward horizontal pan that closes the drawer when dragging directly on a non-scrolling
 * panel surface (such as the locked-profile placeholder inside the drawer).
 */
@Composable
fun Modifier.drawerClosePanDirect(drawer: PanelsDrawerState): Modifier {
    return this.pointerInput(drawer) {
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!drawer.isOpen) return@awaitEachGesture
                val tracker = VelocityTracker()
                var claimed = false
                var cancelled = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (event.isSystemCancel() || change == null) {
                        cancelled = true
                        break
                    }
                    if (!change.pressed) break
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (!claimed) {
                        if (dx * dx + dy * dy <= viewConfiguration.touchSlop * viewConfiguration.touchSlop) {
                            continue
                        }
                        if (dx <= 0f || abs(dx) <= abs(dy) * DrawerOpenPanPolicy.HorizontalIntentRatio) {
                            cancelled = true
                            break
                        }
                        claimed = true
                        tracker.addPosition(down.uptimeMillis, down.position)
                    }
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    drawer.track(-dx.coerceAtLeast(0f))
                }
                if (claimed) {
                    drawer.endTracking(if (cancelled) 0f else -tracker.calculateVelocity().x)
                }
            }
        } finally {
            if (drawer.isTracking) drawer.endTracking(0f)
        }
    }
}

@Composable
fun rememberPanelsDrawerState(initiallyOpen: Boolean): PanelsDrawerState {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val animationsEnabled = rememberAnimationsEnabled()
    var savedOpen by rememberSaveable { mutableStateOf(initiallyOpen) }
    val state = remember {
        PanelsDrawerState(
            initiallyOpen = savedOpen,
            scope = scope,
            onStateChange = { haptics.performHapticFeedback(HapticFeedbackType.Confirm) },
            onCrossing = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
        )
    }
    savedOpen = state.isOpen
    state.flickVelocityPx = with(density) { DrawerMotion.FlickVelocity.toPx() }
    state.reduceMotion = !animationsEnabled
    return state
}

@Composable
fun rememberDisplayCornerRadius(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view) {
        val px = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
        } else {
            null
        }
        if (px != null && px > 0) with(density) { px.toDp() } else 28.dp
    }
}

fun Modifier.drawerBackLayer(drawer: PanelsDrawerState): Modifier =
    this
        .graphicsLayer { alpha = if (drawer.progress > 0f) 1f else 0f }
        .then(if (drawer.isOpen) Modifier else Modifier.clearAndSetSemantics { })

@Composable
fun Modifier.drawerCard(drawer: PanelsDrawerState, cornerRadius: Dp): Modifier {
    val scrimColor = MaterialTheme.colorScheme.scrim
    return this
        .then(if (drawer.isOpen) Modifier.clearAndSetSemantics { } else Modifier)
        .graphicsLayer {
            val progress = drawer.progress
            val moving = progress > 0.001f
            translationX = -drawer.travelPx * progress
            shape = if (moving) RoundedCornerShape(cornerRadius) else RectangleShape
            clip = moving
            shadowElevation = if (moving) 18.dp.toPx() else 0f
        }
        .drawWithContent {
            drawContent()
            val dim = DrawerMotion.MaxDim * drawer.progress
            if (dim > 0f) drawRect(scrimColor.copy(alpha = dim))
        }
}

@Composable
fun DrawerReturnStrip(
    drawer: PanelsDrawerState,
    stripWidth: Dp,
    modifier: Modifier = Modifier,
) {
    if (!drawer.isOpen) return
    Box(
        modifier
            .fillMaxHeight()
            .width(stripWidth)
            .systemGestureExclusion()
            .pointerInput(drawer) {
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker()
                        var claimed = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (event.isSystemCancel() || change == null) {
                                cancelled = true
                                break
                            }
                            if (!change.pressed) break
                            val moved = change.position - down.position
                            if (!claimed) {
                                if (moved.getDistance() <= viewConfiguration.touchSlop) continue
                                if (abs(moved.x) <= abs(moved.y)) {
                                    cancelled = true
                                    break
                                }
                                claimed = true
                                tracker.addPosition(down.uptimeMillis, down.position)
                            }
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            drawer.track(-(change.position.x - down.position.x).coerceAtLeast(0f))
                        }
                        if (claimed) {
                            drawer.endTracking(if (cancelled) 0f else -tracker.calculateVelocity().x)
                        } else if (!cancelled) {
                            drawer.close()
                        }
                    }
                } finally {
                    if (drawer.isTracking) drawer.endTracking(0f)
                }
            }
            .semantics {
                contentDescription = "Back to browser"
                role = Role.Button
                onClick {
                    drawer.close()
                    true
                }
            },
    )
}

/**
 * Right-edge grip for opening the panels drawer with a leftward swipe or tap.
 * Drawn with tonal fill and soft shadow (no outline/border).
 */
@Composable
fun DrawerGrip(
    drawer: PanelsDrawerState,
    modifier: Modifier = Modifier,
    showsHandle: Boolean = true,
    height: Dp = 120.dp,
    width: Dp = 32.dp,
) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val handleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    Box(
        modifier
            .size(width = width, height = height)
            .onPlaced { coordinates = it }
            .graphicsLayer { alpha = (1f - drawer.progress * 2f).coerceIn(0f, 1f) }
            .systemGestureExclusion()
            .pointerInput(drawer) {
                fun rootX(position: Offset): Float =
                    coordinates?.localToRoot(position)?.x ?: position.x
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (drawer.isOpen) return@awaitEachGesture
                        val startX = rootX(down.position)
                        val tracker = VelocityTracker()
                        var claimed = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (event.isSystemCancel() || change == null) {
                                cancelled = true
                                break
                            }
                            if (!change.pressed) break
                            val moved = change.position - down.position
                            if (!claimed) {
                                if (moved.getDistance() <= viewConfiguration.touchSlop) continue
                                if (abs(moved.x) <= abs(moved.y)) {
                                    cancelled = true
                                    break
                                }
                                claimed = true
                                tracker.addPosition(down.uptimeMillis, Offset(startX, 0f))
                            }
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, Offset(rootX(change.position), 0f))
                            drawer.track((startX - rootX(change.position)).coerceAtLeast(0f))
                        }
                        if (claimed) {
                            drawer.endTracking(if (cancelled) 0f else -tracker.calculateVelocity().x)
                        } else if (!cancelled) {
                            drawer.open()
                        }
                    }
                } finally {
                    if (drawer.isTracking) drawer.endTracking(0f)
                }
            }
            .semantics {
                contentDescription = "Open panels drawer"
                role = Role.Button
                onClick {
                    drawer.open()
                    true
                }
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (showsHandle) {
            Box(
                Modifier
                    .padding(end = 5.dp)
                    .size(width = 5.dp, height = 56.dp)
                    .shadow(3.dp, CircleShape)
                    .background(handleColor, CircleShape),
            )
        }
    }
}

private class DrawerPanTravel {
    var px = 0f
}

/**
 * Rightward overscroll on the leading drawer page brings the browser card back with the finger.
 */
@Composable
fun rememberDrawerClosePan(
    drawer: PanelsDrawerState,
    canStart: Boolean,
): Modifier {
    val canStartNow by rememberUpdatedState(canStart)
    val travel = remember { DrawerPanTravel() }
    val density = LocalDensity.current
    val overscrollClosePx = with(density) { DrawerMotion.OverscrollClose.toPx() }

    val connection = remember(drawer, overscrollClosePx) {
        fun release(closingVelocityPx: Float) {
            val overscroll = travel.px
            travel.px = 0f
            if (
                DrawerMotion.closesFromOverscroll(
                    overscrollPx = overscroll,
                    closeDistancePx = overscrollClosePx,
                    closingVelocityPx = closingVelocityPx,
                    flickVelocityPx = drawer.flickVelocityPx,
                )
            ) {
                drawer.close()
            } else {
                drawer.endTracking(-closingVelocityPx)
            }
        }
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!drawer.isOpen || !drawer.isTracking || available.x >= 0f) return Offset.Zero
                val give = available.x.coerceAtLeast(-travel.px)
                if (give == 0f) return Offset.Zero
                travel.px += give
                drawer.track(-travel.px)
                return Offset(give, 0f)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!drawer.isOpen || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.x <= 0f) return Offset.Zero
                if (!drawer.isTracking && !canStartNow) return Offset.Zero
                travel.px += available.x
                drawer.track(-travel.px)
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!drawer.isTracking) return Velocity.Zero
                release(available.x)
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!drawer.isTracking) return Velocity.Zero
                release(available.x)
                return Velocity.Zero
            }
        }
    }

    return Modifier.nestedScroll(connection)
}
