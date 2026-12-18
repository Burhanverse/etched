// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPagingControllerTest {

    private val density = 3f
    private val containerW = 1080f
    private val cardW = 700f
    private val pitch = CoverCarouselLayout.cardPitchPx(cardW)

    private fun runSpringToRest(controller: CoverPagingController, maxSteps: Int = 240): Int {
        var steps = 0
        while (controller.isAnimating && steps < maxSteps) {
            controller.stepFrame(1f / 60f)
            steps++
        }
        return steps
    }

    @Test
    fun animatorExclusivityAndGenerationIncrement() {
        val c = CoverPagingController()
        c.snapToIndex(2, 10)
        val gen0 = c.activeAnimatorGeneration
        assertEquals(CoverPagingController.Mode.IDLE, c.mode)

        c.onTouchDown(10)
        val gen1 = c.activeAnimatorGeneration
        assertTrue(gen1 > gen0)
        c.onDragStart()
        assertEquals(CoverPagingController.Mode.DRAGGING, c.mode)

        c.onDragDelta(totalDxPx = -200f, cardPitchPx = pitch, containerWidthPx = containerW, rtl = false)
        c.onDragEnd(
            velocityXPxPerSec = -1200f,
            cardPitchPx = pitch,
            containerWidthPx = containerW,
            density = density,
            rtl = false,
            reduceMotion = false,
        )
        assertEquals(CoverPagingController.Mode.SPRING, c.mode)
        assertTrue(c.activeAnimatorGeneration > gen1)
    }

    @Test
    fun springSettlesOnExactIntegerWithoutOvershootAndPreservesVelocityHandoff() {
        val c = CoverPagingController()
        c.snapToIndex(2, 10)
        c.onTouchDown(10)
        c.onDragDelta(-120f, pitch, containerW, rtl = false)
        val releaseVelPx = -1500f
        val target = c.onDragEnd(releaseVelPx, pitch, containerW, density, rtl = false, reduceMotion = false)
        assertEquals(3, target)
        assertEquals(1500f / pitch, c.velocityCardsPerSec, 0.01f)

        while (c.isAnimating) {
            c.stepFrame(1f / 60f)
            assertTrue("overshot target=$target: pos=${c.position}", c.position <= target.toFloat() + 0.0001f)
        }
        assertEquals(target.toFloat(), c.position, 0.0f)
        assertEquals(0f, c.velocityCardsPerSec, 0.0f)
        assertEquals(CoverPagingController.Mode.IDLE, c.mode)
    }

    @Test
    fun interruptionMidSpringStopsAtExactPositionAndTapDoesNotOpen() {
        val c = CoverPagingController()
        c.snapToIndex(1, 10)
        c.animateToIndex(4, 10, reduceMotion = false)
        assertTrue(c.isAnimating)

        repeat(4) { c.stepFrame(1f / 60f) }
        val posBeforeTouch = c.position
        assertTrue(posBeforeTouch > 1f && posBeforeTouch < 4f)

        c.onTouchDown(10)
        assertFalse(c.isAnimating)
        assertEquals(posBeforeTouch, c.position, 0.0f)
        assertFalse(c.shouldOpenOnTap())

        c.onTapUpWhileStopping(reduceMotion = false)
        runSpringToRest(c)
        assertEquals(c.focusedIndex.toFloat(), c.position, 0.0f)
    }

    @Test
    fun rapidConsecutiveSwipesStartFromPreviousTargetIndex() {
        val c = CoverPagingController()
        c.snapToIndex(2, 10)
        // First flick: 2 -> 3
        c.onTouchDown(10)
        c.onDragDelta(-120f, pitch, containerW, rtl = false)
        val t1 = c.onDragEnd(-2500f, pitch, containerW, density, rtl = false, reduceMotion = false)
        assertEquals(3, t1)
        // Step only 1 frame (position is still ~2.1, nearestIndex would be 2)
        c.stepFrame(1f / 60f)
        assertTrue(c.position < 2.5f)
        // Second quick flick interrupting spring: must start from previous target (3) -> 4
        c.onTouchDown(10)
        c.onDragDelta(-120f, pitch, containerW, rtl = false)
        val t2 = c.onDragEnd(-2500f, pitch, containerW, density, rtl = false, reduceMotion = false)
        assertEquals(4, t2)
        runSpringToRest(c)
        assertEquals(4f, c.position, 0.0f)
    }

    @Test
    fun endOfListPullRubberBandsAndBouncesBackToEndpoint() {
        val c = CoverPagingController()
        c.snapToIndex(0, 5)
        c.onTouchDown(5)
        c.onDragDelta(totalDxPx = 450f, cardPitchPx = pitch, containerWidthPx = containerW, rtl = false)
        assertTrue("expected negative rubber-band pos, got ${c.position}", c.position < 0f)
        val target = c.onDragEnd(800f, pitch, containerW, density, rtl = false, reduceMotion = false)
        assertEquals(0, target)
        runSpringToRest(c)
        assertEquals(0f, c.position, 0.0f)

        c.snapToIndex(4, 5)
        c.onTouchDown(5)
        c.onDragDelta(totalDxPx = -450f, cardPitchPx = pitch, containerWidthPx = containerW, rtl = false)
        assertTrue("expected >4 rubber-band pos, got ${c.position}", c.position > 4f)
        val endTarget = c.onDragEnd(-800f, pitch, containerW, density, rtl = false, reduceMotion = false)
        assertEquals(4, endTarget)
        runSpringToRest(c)
        assertEquals(4f, c.position, 0.0f)
    }

    @Test
    fun hapticsFireOncePerFocusCrossingDuringDragAndSettle() {
        val c = CoverPagingController()
        val crossings = mutableListOf<Int>()
        c.onFocusedIndexChanged = { crossings.add(it) }
        c.snapToIndex(0, 10)
        assertTrue(crossings.isEmpty())

        c.onTouchDown(10)
        c.onDragDelta(-pitch * 0.6f, pitch, containerW, rtl = false)
        c.onDragDelta(-pitch * 0.7f, pitch, containerW, rtl = false)
        c.onDragDelta(-pitch * 1.6f, pitch, containerW, rtl = false)
        assertEquals(listOf(1, 2), crossings)
    }

    @Test
    fun closeMiddleLastAndFilterPreserveConsistentFocus() {
        val c = CoverPagingController()
        val ids = listOf("a", "b", "c", "d")
        c.onItemsChanged(emptyList(), ids, preferredSelectedId = "b", reduceMotion = false)
        assertEquals(1, c.focusedIndex)

        c.onItemsChanged(ids, listOf("a", "c", "d"), preferredSelectedId = "c", reduceMotion = false)
        assertTrue(c.isAnimating)
        runSpringToRest(c)
        assertEquals(1, c.focusedIndex)
        assertEquals(1f, c.position, 0.0f)

        c.onItemsChanged(listOf("a", "c", "d"), listOf("c", "d"), preferredSelectedId = "c", reduceMotion = false)
        assertEquals(0, c.focusedIndex)
    }
}
