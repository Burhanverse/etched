// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Single source of truth and sole animator owner for Cover carousel paging.
 *
 * Owns the fractional scroll position [position] in card-pitch units,
 * manages exclusive mode transitions (IDLE, DRAGGING, SPRING), handles
 * interruption without position jumps, maintains velocity continuity across
 * hand-off, and fires focus-change haptics once per index crossing.
 */
class CoverPagingController(
    val config: CoverPagingConfig = CoverPagingConfig.Default,
) {
    enum class Mode {
        IDLE,
        DRAGGING,
        SPRING,
    }

    data class CoverGestureTrace(
        val startIndex: Int,
        val releaseVelocityPxPerSec: Float,
        val releaseVelocityCardsPerSec: Float,
        val dragDeltaCards: Float,
        val delta: Int,
        val chosenTarget: Int,
        val transitions: List<String>,
        val settleTimeMs: Long,
    )

    var position: Float = 0f
        private set

    var velocityCardsPerSec: Float = 0f
        private set

    var mode: Mode = Mode.IDLE
        private set

    var targetIndex: Int = 0
        private set

    var itemCount: Int = 0
        private set

    var wasAnimatingAtTouchDown: Boolean = false
        private set

    var activeAnimatorGeneration: Int = 0
        private set

    val isAnimating: Boolean
        get() = mode == Mode.SPRING

    val focusedIndex: Int
        get() = nearestIndex(position, itemCount)

    var onFocusedIndexChanged: ((Int) -> Unit)? = null
    var debugTraceLogger: ((CoverGestureTrace) -> Unit)? = null

    private var gestureStartPosition: Float = 0f
    private var gestureStartIndex: Int = 0
    private var lastNotifiedFocusIndex: Int = -1
    private var lastOverscrollPx: Float = 0f
    private var lastDimensionPx: Float = 1f
    private var springOmega: Float = CoverPagingPhysics.baseOmega(config.springResponseSec)
    private var preventOvershoot: Boolean = true

    // Flag-gated trace state (only allocates when debugTraceLogger != null)
    private var traceActive: Boolean = false
    private var traceStartIndex: Int = 0
    private var traceReleaseVelPx: Float = 0f
    private var traceReleaseVelCards: Float = 0f
    private var traceDragDeltaCards: Float = 0f
    private var traceDelta: Int = 0
    private var traceChosenTarget: Int = 0
    private var traceElapsedSec: Float = 0f
    private var traceTransitions: ArrayList<String>? = null

    fun onTouchDown(count: Int) {
        itemCount = count.coerceAtLeast(0)
        val wasRunning = (mode == Mode.SPRING)
        wasAnimatingAtTouchDown = wasRunning
        val previousTarget = targetIndex
        if (wasRunning) {
            recordTransition("SPRING->IDLE(interrupt)")
        }
        // Immediately cancel any running spring and take over at exact current position.
        mode = Mode.IDLE
        velocityCardsPerSec = 0f
        activeAnimatorGeneration++
        gestureStartPosition = position
        // Rapid consecutive swipes advance from the previous gesture's target index.
        gestureStartIndex = if (wasRunning && itemCount > 0) {
            previousTarget.coerceIn(0, itemCount - 1)
        } else {
            nearestIndex(position, itemCount)
        }
        lastOverscrollPx = 0f
        if (debugTraceLogger != null) {
            traceActive = true
            traceStartIndex = gestureStartIndex
            traceReleaseVelPx = 0f
            traceReleaseVelCards = 0f
            traceDragDeltaCards = 0f
            traceDelta = 0
            traceChosenTarget = gestureStartIndex
            traceElapsedSec = 0f
            traceTransitions = ArrayList<String>(4).apply { add("DOWN") }
        } else {
            traceActive = false
            traceTransitions = null
        }
    }

    fun onDragStart() {
        if (mode != Mode.DRAGGING) {
            mode = Mode.DRAGGING
            recordTransition("DRAG_START")
        }
    }

    fun onDragDelta(
        totalDxPx: Float,
        cardPitchPx: Float,
        containerWidthPx: Float,
        rtl: Boolean,
    ) {
        if (mode != Mode.DRAGGING) {
            onDragStart()
        }
        if (itemCount <= 0) {
            position = 0f
            lastOverscrollPx = 0f
            return
        }
        val pitch = cardPitchPx.coerceAtLeast(1f)
        val dim = containerWidthPx.coerceAtLeast(1f)
        val dirSign = if (rtl) 1f else -1f
        val raw = gestureStartPosition + dirSign * (totalDxPx / pitch)
        val maxPos = (itemCount - 1).toFloat()
        lastDimensionPx = dim
        lastOverscrollPx = when {
            raw < 0f -> -raw * pitch
            raw > maxPos -> (raw - maxPos) * pitch
            else -> 0f
        }
        position = CoverPagingPhysics.applyRubberBandPosition(
            rawPos = raw,
            count = itemCount,
            cardPitchPx = pitch,
            dimensionPx = dim,
            coefficient = config.rubberBandCoefficient,
        )
        notifyFocusIfChanged()
    }

    /**
     * Completes a horizontal drag with [velocityXPxPerSec] (in screen px/s) and
     * starts the critically damped spring toward the bounded target index.
     */
    fun onDragEnd(
        velocityXPxPerSec: Float,
        cardPitchPx: Float,
        containerWidthPx: Float,
        density: Float,
        rtl: Boolean,
        reduceMotion: Boolean,
    ): Int {
        if (itemCount <= 0) {
            mode = Mode.IDLE
            velocityCardsPerSec = 0f
            targetIndex = 0
            position = 0f
            return 0
        }
        val dirSign = if (rtl) 1f else -1f
        val signedVelPx = dirSign * velocityXPxPerSec
        val dragDeltaCards = position - gestureStartPosition
        val selection = CoverPagingPhysics.selectTarget(
            dragDeltaCards = dragDeltaCards,
            gestureStartIndex = gestureStartIndex,
            velocityPxPerSec = signedVelPx,
            cardPitchPx = cardPitchPx,
            density = density,
            count = itemCount,
            config = config,
        )
        val derivative = CoverPagingPhysics.rubberBandDerivative(
            overscrollPx = lastOverscrollPx,
            dimensionPx = containerWidthPx.coerceAtLeast(1f),
            coefficient = config.rubberBandCoefficient,
        )
        val handoffVel = selection.velocityCardsPerSec * derivative
        if (traceActive) {
            traceReleaseVelPx = selection.clampedVelocityPxPerSec
            traceReleaseVelCards = handoffVel
            traceDragDeltaCards = selection.dragDeltaCards
            traceDelta = selection.step
            traceChosenTarget = selection.targetIndex
        }
        startSpring(
            target = selection.targetIndex,
            initialVelocityCardsPerSec = handoffVel,
            reduceMotion = reduceMotion,
        )
        return selection.targetIndex
    }

    fun onDragCancel(reduceMotion: Boolean) {
        val target = nearestIndex(position, itemCount)
        startSpring(target = target, initialVelocityCardsPerSec = 0f, reduceMotion = reduceMotion)
    }

    fun shouldOpenOnTap(): Boolean = !wasAnimatingAtTouchDown

    /**
     * When a tap arrests a running animation mid-flight, snap/spring cleanly
     * to the nearest integer card so the carousel never stays between cards.
     */
    fun onTapUpWhileStopping(reduceMotion: Boolean) {
        if (!wasAnimatingAtTouchDown || itemCount <= 0) return
        val nearest = nearestIndex(position, itemCount)
        if (abs(position - nearest.toFloat()) > config.springSettlePositionEps) {
            startSpring(target = nearest, initialVelocityCardsPerSec = 0f, reduceMotion = reduceMotion)
        } else {
            position = nearest.toFloat()
            velocityCardsPerSec = 0f
            targetIndex = nearest
            mode = Mode.IDLE
        }
    }

    /**
     * Advances the active spring by [dtSeconds]. Returns `true` if the spring
     * is still running and needs another frame, `false` once settled on an integer.
     */
    fun stepFrame(dtSeconds: Float): Boolean {
        if (mode != Mode.SPRING) return false
        val dt = dtSeconds.coerceIn(0f, config.springMaxDtSec)
        if (dt <= 0f) return true

        traceElapsedSec += dt
        val targetPos = targetIndex.toFloat()
        val x0 = position - targetPos
        val v0 = velocityCardsPerSec
        val omega = springOmega
        val decay = exp(-omega * dt)
        val c2 = v0 + omega * x0
        var nextP = targetPos + (x0 + c2 * dt) * decay
        var nextV = (v0 - omega * c2 * dt) * decay

        if (preventOvershoot && (x0 * (nextP - targetPos) < 0f)) {
            nextP = targetPos
            nextV = 0f
        }

        position = nextP
        velocityCardsPerSec = nextV
        notifyFocusIfChanged()

        val settled = abs(nextP - targetPos) <= config.springSettlePositionEps &&
            abs(nextV) <= config.springSettleVelocityEps
        if (settled) {
            position = targetPos
            velocityCardsPerSec = 0f
            mode = Mode.IDLE
            notifyFocusIfChanged()
            recordTransition("SETTLE($targetIndex)")
            flushTrace()
            return false
        }
        return true
    }

    fun snapToIndex(index: Int, count: Int) {
        itemCount = count.coerceAtLeast(0)
        val clamped = if (itemCount > 0) index.coerceIn(0, itemCount - 1) else 0
        activeAnimatorGeneration++
        mode = Mode.IDLE
        velocityCardsPerSec = 0f
        targetIndex = clamped
        position = clamped.toFloat()
        lastNotifiedFocusIndex = clamped
        traceActive = false
        traceTransitions = null
    }

    fun animateToIndex(index: Int, count: Int, reduceMotion: Boolean) {
        itemCount = count.coerceAtLeast(0)
        if (itemCount <= 0) {
            snapToIndex(0, 0)
            return
        }
        val clamped = index.coerceIn(0, itemCount - 1)
        startSpring(
            target = clamped,
            initialVelocityCardsPerSec = if (mode == Mode.SPRING) velocityCardsPerSec else 0f,
            reduceMotion = reduceMotion,
        )
    }

    /**
     * Reconciles [position] and active spring target across list mutations
     * (close tab, add tab, search filter, private toggle) without abrupt jumps.
     */
    fun onItemsChanged(
        oldIds: List<String>,
        newIds: List<String>,
        preferredSelectedId: String?,
        reduceMotion: Boolean,
    ) {
        if (newIds.isEmpty()) {
            snapToIndex(0, 0)
            return
        }
        if (oldIds.isEmpty()) {
            val initial = preferredSelectedId?.let { newIds.indexOf(it) }?.takeIf { it >= 0 } ?: 0
            snapToIndex(initial, newIds.size)
            return
        }
        if (oldIds == newIds) {
            itemCount = newIds.size
            return
        }

        // Single-item removal (e.g. swipe-up close or delete key): keep neighbors sliding smoothly.
        if (oldIds.size - newIds.size == 1) {
            val removedIdx = findSingleRemovedIndex(oldIds, newIds)
            if (removedIdx >= 0) {
                val curFocus = nearestIndex(position, oldIds.size)
                itemCount = newIds.size
                when {
                    removedIdx < curFocus -> {
                        val shiftedPos = (position - 1f).coerceIn(0f, (newIds.size - 1).toFloat())
                        val shiftedTarget = (targetIndex - 1).coerceIn(0, newIds.size - 1)
                        if (mode == Mode.SPRING) {
                            position = shiftedPos
                            startSpring(shiftedTarget, velocityCardsPerSec, reduceMotion)
                        } else {
                            snapToIndex(shiftedPos.roundToInt(), newIds.size)
                        }
                    }
                    removedIdx == curFocus -> {
                        val nextTarget = removedIdx.coerceIn(0, newIds.size - 1)
                        if (!reduceMotion) {
                            if (removedIdx < newIds.size) {
                                position = if (removedIdx == 0) -0.8f else (removedIdx - 0.5f)
                            }
                            startSpring(nextTarget, 0f, reduceMotion = false)
                        } else {
                            snapToIndex(nextTarget, newIds.size)
                        }
                    }
                    else -> {
                        val clampedTarget = targetIndex.coerceIn(0, newIds.size - 1)
                        if (mode == Mode.SPRING) {
                            startSpring(clampedTarget, velocityCardsPerSec, reduceMotion)
                        } else {
                            position = position.coerceIn(0f, (newIds.size - 1).toFloat())
                            targetIndex = clampedTarget
                        }
                    }
                }
                return
            }
        }

        // General change (add, search filter, private toggle): preserve focused tab if still present.
        val oldFocusId = oldIds.getOrNull(nearestIndex(position, oldIds.size))
        val targetIdx = oldFocusId?.let { newIds.indexOf(it) }?.takeIf { it >= 0 }
            ?: preferredSelectedId?.let { newIds.indexOf(it) }?.takeIf { it >= 0 }
            ?: nearestIndex(position, newIds.size)
        snapToIndex(targetIdx, newIds.size)
    }

    private fun startSpring(
        target: Int,
        initialVelocityCardsPerSec: Float,
        reduceMotion: Boolean,
    ) {
        val clamped = if (itemCount > 0) target.coerceIn(0, itemCount - 1) else 0
        activeAnimatorGeneration++
        targetIndex = clamped

        if (reduceMotion) {
            position = clamped.toFloat()
            velocityCardsPerSec = 0f
            mode = Mode.IDLE
            notifyFocusIfChanged()
            recordTransition("SNAP($clamped)")
            flushTrace()
            return
        }

        val x0 = position - clamped.toFloat()
        if (abs(x0) <= config.springSettlePositionEps &&
            abs(initialVelocityCardsPerSec) <= config.springSettleVelocityEps
        ) {
            position = clamped.toFloat()
            velocityCardsPerSec = 0f
            mode = Mode.IDLE
            notifyFocusIfChanged()
            recordTransition("SETTLE($clamped)")
            flushTrace()
            return
        }

        val isEndBounce = (clamped == 0 && position < 0f) ||
            (clamped == itemCount - 1 && position > (itemCount - 1).toFloat())
        preventOvershoot = !isEndBounce
        springOmega = if (isEndBounce) {
            CoverPagingPhysics.baseOmega(config.springResponseSec)
        } else {
            CoverPagingPhysics.computeNoOvershootOmega(x0, initialVelocityCardsPerSec, config)
        }
        velocityCardsPerSec = initialVelocityCardsPerSec
        mode = Mode.SPRING
        traceElapsedSec = 0f
        recordTransition("SPRING($clamped)")
    }

    private fun notifyFocusIfChanged() {
        if (itemCount <= 0) return
        val currentFocus = nearestIndex(position, itemCount)
        if (currentFocus != lastNotifiedFocusIndex) {
            val hadPrevious = lastNotifiedFocusIndex >= 0
            lastNotifiedFocusIndex = currentFocus
            if (hadPrevious) {
                onFocusedIndexChanged?.invoke(currentFocus)
            }
        }
    }

    private fun recordTransition(label: String) {
        if (traceActive) {
            traceTransitions?.add(label)
        }
    }

    private fun flushTrace() {
        val logger = debugTraceLogger
        if (!traceActive || logger == null) return
        val transitions = traceTransitions ?: emptyList()
        logger(
            CoverGestureTrace(
                startIndex = traceStartIndex,
                releaseVelocityPxPerSec = traceReleaseVelPx,
                releaseVelocityCardsPerSec = traceReleaseVelCards,
                dragDeltaCards = traceDragDeltaCards,
                delta = traceDelta,
                chosenTarget = traceChosenTarget,
                transitions = transitions,
                settleTimeMs = (traceElapsedSec * 1000f).roundToInt().toLong(),
            ),
        )
        traceActive = false
        traceTransitions = null
    }

    companion object {
        fun nearestIndex(position: Float, count: Int): Int {
            if (count <= 0) return 0
            return position.roundToInt().coerceIn(0, count - 1)
        }

        private fun findSingleRemovedIndex(oldIds: List<String>, newIds: List<String>): Int {
            var removed = -1
            var i = 0
            var j = 0
            while (i < oldIds.size && j < newIds.size) {
                if (oldIds[i] == newIds[j]) {
                    i++
                    j++
                } else if (removed == -1) {
                    removed = i
                    i++
                } else {
                    return -1
                }
            }
            if (removed == -1 && i == oldIds.size - 1) {
                removed = i
            }
            return removed
        }
    }
}
