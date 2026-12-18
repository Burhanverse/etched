// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Deterministic MotionEvent-style replay harness + full invariant suite for
 * [CoverPagingController] and [CoverPagingPhysics]. Runs purely on JVM.
 */
class CoverGestureReplayTest {

    private enum class Action { DOWN, MOVE, UP, CANCEL }

    private data class ReplayEvent(
        val action: Action,
        val xPx: Float,
        val yPx: Float,
        val timeMs: Long,
    )

    private class Harness(
        val count: Int,
        initialIndex: Int = 0,
        val rtl: Boolean = false,
        val reduceMotion: Boolean = false,
        val density: Float = 3f,
        val containerWPx: Float = 1080f,
        val cardWPx: Float = 700f,
        val controller: CoverPagingController = CoverPagingController(),
    ) {
        val pitchPx = CoverCarouselLayout.cardPitchPx(cardWPx, controller.config)
        val traces = mutableListOf<CoverPagingController.CoverGestureTrace>()
        val focusChanges = mutableListOf<Int>()

        init {
            controller.snapToIndex(initialIndex, count)
            controller.onFocusedIndexChanged = { focusChanges.add(it) }
            controller.debugTraceLogger = { traces.add(it) }
        }

        fun replay(events: List<ReplayEvent>, stepSpringAfter: Boolean = true): Float {
            var startX = 0f
            var startY = 0f
            var axis = 0
            val samples = ArrayList<Pair<Long, Float>>()
            var lastVelocityX = 0f

            for (ev in events) {
                when (ev.action) {
                    Action.DOWN -> {
                        controller.onTouchDown(count)
                        startX = ev.xPx
                        startY = ev.yPx
                        axis = 0
                        samples.clear()
                        samples.add(ev.timeMs to ev.xPx)
                    }
                    Action.MOVE -> {
                        samples.add(ev.timeMs to ev.xPx)
                        if (samples.size > 6) samples.removeAt(0)
                        val dx = ev.xPx - startX
                        val dy = ev.yPx - startY
                        if (axis == 0 && (abs(dx) > 24f || abs(dy) > 24f)) {
                            axis = if (abs(dx) >= abs(dy) * controller.config.axisLockBias) {
                                controller.onDragStart()
                                1
                            } else {
                                -1
                            }
                        }
                        if (axis == 1) {
                            controller.onDragDelta(dx, pitchPx, containerWPx, rtl)
                        }
                    }
                    Action.UP -> {
                        samples.add(ev.timeMs to ev.xPx)
                        lastVelocityX = computeVelocityPxPerSec(samples)
                        when (axis) {
                            1 -> controller.onDragEnd(lastVelocityX, pitchPx, containerWPx, density, rtl, reduceMotion)
                            0 -> if (!controller.shouldOpenOnTap()) {
                                controller.onTapUpWhileStopping(reduceMotion)
                            }
                        }
                    }
                    Action.CANCEL -> {
                        if (axis == 1) controller.onDragCancel(reduceMotion)
                    }
                }
            }
            if (stepSpringAfter) {
                stepUntilRest()
            }
            return lastVelocityX
        }

        fun stepUntilRest(maxFrames: Int = 300) {
            var frames = 0
            while (controller.isAnimating && frames < maxFrames) {
                controller.stepFrame(1f / 60f)
                frames++
            }
        }

        private fun computeVelocityPxPerSec(samples: List<Pair<Long, Float>>): Float {
            if (samples.size < 2) return 0f
            val first = samples.first()
            val last = samples.last()
            val dtMs = (last.first - first.first).coerceAtLeast(1L)
            return (last.second - first.second) / (dtMs / 1000f)
        }
    }

    private fun buildSwipeEvents(
        startX: Float,
        endX: Float,
        durationMs: Long,
        steps: Int = 8,
        yPx: Float = 1000f,
    ): List<ReplayEvent> {
        val list = ArrayList<ReplayEvent>(steps + 2)
        list.add(ReplayEvent(Action.DOWN, startX, yPx, 0L))
        for (i in 1..steps) {
            val t = (durationMs * i) / steps
            val x = startX + (endX - startX) * (i.toFloat() / steps)
            list.add(ReplayEvent(Action.MOVE, x, yPx, t))
        }
        list.add(ReplayEvent(Action.UP, endX, yPx, durationMs))
        return list
    }

    @Test
    fun slowDragThresholdAndOneTabHardRule() {
        val h = Harness(count = 20, initialIndex = 5)
        // Slow drag < 22% -> returns to 5
        h.replay(buildSwipeEvents(600f, 600f - h.pitchPx * 0.15f, durationMs = 600L))
        assertEquals(5f, h.controller.position, 0.0f)

        // Slow drag > 22% -> advances exactly +1 to 6
        h.replay(buildSwipeEvents(600f, 600f - h.pitchPx * 0.30f, durationMs = 900L))
        assertEquals(6f, h.controller.position, 0.0f)

        // Hard flick (>12000 px/s) -> advances EXACTLY +1 to 7 (never skips)
        h.replay(buildSwipeEvents(950f, 100f, durationMs = 60L))
        assertEquals(7f, h.controller.position, 0.0f)
        val lastTrace = h.traces.last()
        assertEquals(1, lastTrace.delta)
        assertTrue(lastTrace.transitions.contains("DOWN"))
    }

    @Test
    fun twoQuickInterruptedFlicksMoveAtMostTwoCards() {
        val h = Harness(count = 30, initialIndex = 2)
        h.replay(buildSwipeEvents(900f, 200f, durationMs = 60L), stepSpringAfter = false)
        h.controller.stepFrame(1f / 60f)
        h.replay(buildSwipeEvents(900f, 200f, durationMs = 60L), stepSpringAfter = false)
        h.stepUntilRest()
        assertEquals(4, h.controller.focusedIndex)
        assertEquals(4f, h.controller.position, 0.0f)
        assertEquals(CoverPagingController.Mode.IDLE, h.controller.mode)
    }

    @Test
    fun fiftyRandomizedGesturesAcrossTabCountsNeverExceedDeltaOne() {
        val rng = Random(42)
        for (tabCount in listOf(2, 5, 30, 200)) {
            val h = Harness(count = tabCount, initialIndex = (tabCount / 2).coerceAtLeast(0))
            repeat(50) {
                val startIdx = h.controller.focusedIndex
                val dir = if (rng.nextBoolean()) -1f else 1f
                val dist = rng.nextFloat() * 750f + 40f
                val dur = (rng.nextInt(45, 700)).toLong()
                val vPx = h.replay(buildSwipeEvents(540f, 540f + dir * dist, durationMs = dur))

                // Invariant 1: always rests on an exact integer within [0, tabCount - 1]
                val pos = h.controller.position
                assertFalse(pos.isNaN() || pos.isInfinite())
                val settledIdx = pos.roundToInt()
                assertEquals(settledIdx.toFloat(), pos, 0.0f)
                assertTrue(settledIdx in 0 until tabCount)
                assertEquals(CoverPagingController.Mode.IDLE, h.controller.mode)

                // Invariant 2: per-gesture delta is ALWAYS in {-1, 0, +1}
                val delta = settledIdx - startIdx
                assertTrue("delta $delta must be in -1..1", delta in -1..1)

                // Invariant 3: direction consistent with velocity sign on flings
                val expectedSign = if (dir < 0f) 1 else -1
                if (delta != 0 && abs(vPx) / h.density >= h.controller.config.minFlingVelocityDpPerSec) {
                    assertEquals(expectedSign, if (delta > 0) 1 else -1)
                }
            }
        }
    }

    @Test
    fun rtlMirroringAndReduceMotionBehavePredictably() {
        val rtlHarness = Harness(count = 10, initialIndex = 5, rtl = true)
        rtlHarness.replay(buildSwipeEvents(300f, 300f + rtlHarness.pitchPx * 0.35f, durationMs = 500L))
        assertEquals(6f, rtlHarness.controller.position, 0.0f)

        val rmHarness = Harness(count = 10, initialIndex = 3, reduceMotion = true)
        rmHarness.replay(buildSwipeEvents(800f, 200f, durationMs = 80L), stepSpringAfter = false)
        assertFalse(rmHarness.controller.isAnimating)
        assertEquals(4, rmHarness.controller.focusedIndex)
        assertEquals(4f, rmHarness.controller.position, 0.0f)
    }

    @Test
    fun singleThreeTabsProgrammaticMovesAndCloseAddFilterConsistency() {
        val one = Harness(count = 1, initialIndex = 0)
        one.replay(buildSwipeEvents(800f, 200f, durationMs = 90L))
        assertEquals(0f, one.controller.position, 0.0f)

        val three = Harness(count = 3, initialIndex = 0)
        three.controller.animateToIndex(2, 3, reduceMotion = false)
        three.controller.stepFrame(1f / 60f)
        three.controller.animateToIndex(1, 3, reduceMotion = false)
        three.stepUntilRest()
        assertEquals(1f, three.controller.position, 0.0f)
        three.controller.snapToIndex(99, 3)
        assertEquals(2f, three.controller.position, 0.0f)

        val c = CoverPagingController()
        val ids = listOf("t0", "t1", "t2", "t3")
        c.onItemsChanged(emptyList(), ids, preferredSelectedId = "t0", reduceMotion = false)
        c.onItemsChanged(ids, listOf("t1", "t2", "t3"), preferredSelectedId = "t1", reduceMotion = false)
        var guard = 0
        while (c.isAnimating && guard++ < 240) c.stepFrame(1f / 60f)
        assertEquals(0f, c.position, 0.0f)

        c.snapToIndex(2, 3)
        c.onItemsChanged(listOf("t1", "t2", "t3"), listOf("t1", "t2"), preferredSelectedId = "t2", reduceMotion = false)
        guard = 0
        while (c.isAnimating && guard++ < 240) c.stepFrame(1f / 60f)
        assertEquals(1f, c.position, 0.0f)

        c.onItemsChanged(listOf("t1", "t2"), listOf("t2"), preferredSelectedId = "t2", reduceMotion = false)
        assertEquals(0, c.focusedIndex)
        c.onItemsChanged(listOf("t2"), listOf("t1", "t2", "t4"), preferredSelectedId = "t2", reduceMotion = false)
        assertEquals(1, c.focusedIndex)
    }
}
