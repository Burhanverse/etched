// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPagingPhysicsTest {

    private val config = CoverPagingConfig.Default
    private val density = 3f
    private val pitchPx = 560f

    @Test
    fun rubberBandFormulaMatchesIosSamplePoints() {
        val d = 1080f
        val c = 0.55f
        assertEquals(0f, CoverPagingPhysics.rubberBandOffsetPx(0f, d, c), 0.0001f)
        assertEquals(0f, CoverPagingPhysics.rubberBandOffsetPx(-100f, d, c), 0.0001f)
        val atD = CoverPagingPhysics.rubberBandOffsetPx(d, d, c)
        assertEquals((1f - 1f / 1.55f) * d, atD, 0.01f)
        val at10D = CoverPagingPhysics.rubberBandOffsetPx(10f * d, d, c)
        assertEquals((1f - 1f / 6.5f) * d, at10D, 0.01f)
        assertTrue(at10D < d)
        assertTrue(at10D > atD)
        assertEquals(1f, CoverPagingPhysics.rubberBandDerivative(0f, d, c), 0.0001f)
        assertEquals(c, CoverPagingPhysics.rubberBandDerivative(0.0001f, d, c), 0.001f)
    }

    @Test
    fun oneTabPerSwipeAcrossSlowDragMediumAndExtremeFlicks() {
        // Slow drag < 22% -> springs back to start (0)
        val slowStay = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 0.18f,
            gestureStartIndex = 5,
            velocityPxPerSec = 100f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertFalse(slowStay.isFling)
        assertEquals(0, slowStay.step)
        assertEquals(5, slowStay.targetIndex)

        // Slow drag >= 22% -> advances exactly +1
        val slowMove = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 0.25f,
            gestureStartIndex = 5,
            velocityPxPerSec = 100f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertFalse(slowMove.isFling)
        assertEquals(1, slowMove.step)
        assertEquals(6, slowMove.targetIndex)

        // Medium flick -> advances exactly +1
        val medium = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 0.12f,
            gestureStartIndex = 5,
            velocityPxPerSec = 900f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertTrue(medium.isFling)
        assertEquals(1, medium.step)
        assertEquals(6, medium.targetIndex)

        // Extreme flick (> 12000 px/s) -> still advances EXACTLY +1, never more
        val extreme = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 1.8f,
            gestureStartIndex = 5,
            velocityPxPerSec = 18000f,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertTrue(extreme.isFling)
        assertEquals(1, extreme.step)
        assertEquals(6, extreme.targetIndex)

        val extremeNeg = CoverPagingPhysics.selectTarget(
            dragDeltaCards = -1.8f,
            gestureStartIndex = 5,
            velocityPxPerSec = -18000f,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertEquals(-1, extremeNeg.step)
        assertEquals(4, extremeNeg.targetIndex)
    }

    @Test
    fun targetDirectionMatchesVelocitySignAndClampsToEnds() {
        // Dragged slightly forward (+0.15), flicked backward (-900 dp/s): moves -1
        val backward = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 0.15f,
            gestureStartIndex = 5,
            velocityPxPerSec = -900f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 20,
            config = config,
        )
        assertEquals(-1, backward.step)
        assertEquals(4, backward.targetIndex)

        // Clamps to 0 and count - 1 at ends
        val startClamp = CoverPagingPhysics.selectTarget(
            dragDeltaCards = -0.5f,
            gestureStartIndex = 0,
            velocityPxPerSec = -3000f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 5,
            config = config,
        )
        assertEquals(0, startClamp.targetIndex)
        assertEquals(0, startClamp.step)

        val endClamp = CoverPagingPhysics.selectTarget(
            dragDeltaCards = 0.5f,
            gestureStartIndex = 4,
            velocityPxPerSec = 3000f * density,
            cardPitchPx = pitchPx,
            density = density,
            count = 5,
            config = config,
        )
        assertEquals(4, endClamp.targetIndex)
        assertEquals(0, endClamp.step)
    }
}
