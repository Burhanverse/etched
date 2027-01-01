// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.DrawerMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerMotionTest {
    private val eps = 0.0001f
    private val phoneTravel = 950.4f

    @Test
    fun travelTakesTheWidthShare() {
        assertEquals(950.4f, DrawerMotion.travel(1080f, 1540f), 0.01f)
    }

    @Test
    fun travelIsCappedOnAWideScreen() {
        assertEquals(1540f, DrawerMotion.travel(2000f, 1540f), eps)
    }

    @Test
    fun travelOfAZeroWidthScreenIsZero() {
        assertEquals(0f, DrawerMotion.travel(0f, 1540f), 0f)
    }

    @Test
    fun progressClosedFollowsTheFinger() {
        assertEquals(0f, DrawerMotion.progress(restingOpen = false, translationPx = 0f, travelPx = phoneTravel), eps)
        assertEquals(0.5f, DrawerMotion.progress(restingOpen = false, translationPx = 475.2f, travelPx = phoneTravel), eps)
        assertEquals(1f, DrawerMotion.progress(restingOpen = false, translationPx = phoneTravel, travelPx = phoneTravel), eps)
    }

    @Test
    fun progressClosedClampsOvershoot() {
        assertEquals(1f, DrawerMotion.progress(restingOpen = false, translationPx = 2000f, travelPx = phoneTravel), eps)
        assertEquals(0f, DrawerMotion.progress(restingOpen = false, translationPx = -200f, travelPx = phoneTravel), eps)
    }

    @Test
    fun progressOpenFollowsTheFingerBack() {
        assertEquals(1f, DrawerMotion.progress(restingOpen = true, translationPx = 0f, travelPx = phoneTravel), eps)
        assertEquals(0.5f, DrawerMotion.progress(restingOpen = true, translationPx = -475.2f, travelPx = phoneTravel), eps)
        assertEquals(0f, DrawerMotion.progress(restingOpen = true, translationPx = -phoneTravel, travelPx = phoneTravel), eps)
    }

    @Test
    fun progressOpenClampsOvershoot() {
        assertEquals(1f, DrawerMotion.progress(restingOpen = true, translationPx = 500f, travelPx = phoneTravel), eps)
        assertEquals(0f, DrawerMotion.progress(restingOpen = true, translationPx = -2000f, travelPx = phoneTravel), eps)
    }

    @Test
    fun progressWithNoTravelStaysAtRest() {
        assertEquals(0f, DrawerMotion.progress(restingOpen = false, translationPx = 300f, travelPx = 0f), 0f)
        assertEquals(1f, DrawerMotion.progress(restingOpen = true, translationPx = -300f, travelPx = 0f), 0f)
    }

    @Test
    fun closedSettlesOpenJustAboveTheCommitFraction() {
        assertFalse(DrawerMotion.settlesOpen(false, 0.34f, 0f, 1000f))
        assertFalse(DrawerMotion.settlesOpen(false, 0.35f, 0f, 1000f))
        assertTrue(DrawerMotion.settlesOpen(false, 0.36f, 0f, 1000f))
    }

    @Test
    fun openSettlesOpenJustAboveTheMirroredFraction() {
        assertFalse(DrawerMotion.settlesOpen(true, 0.64f, 0f, 1000f))
        assertTrue(DrawerMotion.settlesOpen(true, 0.66f, 0f, 1000f))
    }

    @Test
    fun openSettlesClosedAtTheCommitFraction() {
        assertFalse(DrawerMotion.settlesOpen(true, 0.35f, 0f, 1000f))
    }

    @Test
    fun flickTowardOpenOverridesPosition() {
        assertTrue(DrawerMotion.settlesOpen(false, 0.05f, 1000f, 1000f))
        assertTrue(DrawerMotion.settlesOpen(true, 0.05f, 1000f, 1000f))
    }

    @Test
    fun flickTowardClosedOverridesPosition() {
        assertFalse(DrawerMotion.settlesOpen(false, 0.95f, -1000f, 1000f))
        assertFalse(DrawerMotion.settlesOpen(true, 0.95f, -1000f, 1000f))
    }

    @Test
    fun slowReleaseUsesPositionNotSpeed() {
        assertTrue(DrawerMotion.settlesOpen(false, 0.9f, 999f, 1000f))
        assertFalse(DrawerMotion.settlesOpen(false, 0.1f, -999f, 1000f))
    }

    @Test
    fun startVelocityTowardOpenCarriesTheFingerSpeed() {
        assertEquals(0.5f, DrawerMotion.startVelocity(500f, 1000f, towardOpen = true), eps)
    }

    @Test
    fun startVelocityTowardClosedCarriesTheFingerSpeed() {
        assertEquals(-0.5f, DrawerMotion.startVelocity(-500f, 1000f, towardOpen = false), eps)
    }

    @Test
    fun startVelocityInTheWrongDirectionIsZero() {
        assertEquals(0f, DrawerMotion.startVelocity(-500f, 1000f, towardOpen = true), eps)
        assertEquals(0f, DrawerMotion.startVelocity(500f, 1000f, towardOpen = false), eps)
    }

    @Test
    fun startVelocityIsClampedToEightTravelsPerSecond() {
        assertEquals(8f, DrawerMotion.startVelocity(20000f, 1000f, towardOpen = true), eps)
        assertEquals(-8f, DrawerMotion.startVelocity(-20000f, 1000f, towardOpen = false), eps)
    }

    @Test
    fun startVelocityWithNoTravelIsZero() {
        assertEquals(0f, DrawerMotion.startVelocity(500f, 0f, towardOpen = true), 0f)
        assertEquals(0f, DrawerMotion.startVelocity(-500f, 0f, towardOpen = false), 0f)
    }

    @Test
    fun overscrollThresholdIsSixtyDp() {
        assertEquals(60f, DrawerMotion.OverscrollClose.value, eps)
    }

    @Test
    fun overscrollClosesOncePastTheDistance() {
        assertFalse(DrawerMotion.closesFromOverscroll(179f, 180f, closingVelocityPx = 0f, flickVelocityPx = 1200f))
        assertTrue(DrawerMotion.closesFromOverscroll(180f, 180f, closingVelocityPx = 0f, flickVelocityPx = 1200f))
        assertTrue(DrawerMotion.closesFromOverscroll(400f, 180f, closingVelocityPx = 0f, flickVelocityPx = 1200f))
    }

    @Test
    fun aFlickPastTheEndClosesEvenWhenShort() {
        assertTrue(DrawerMotion.closesFromOverscroll(10f, 180f, closingVelocityPx = 1200f, flickVelocityPx = 1200f))
        assertFalse(DrawerMotion.closesFromOverscroll(10f, 180f, closingVelocityPx = 1199f, flickVelocityPx = 1200f))
        assertFalse(DrawerMotion.closesFromOverscroll(10f, 180f, closingVelocityPx = -2000f, flickVelocityPx = 1200f))
    }

    @Test
    fun maxConstantsMatchReference() {
        assertEquals(0.88f, DrawerMotion.WidthShare, eps)
        assertEquals(560f, DrawerMotion.MaxTravel.value, eps)
        assertEquals(400f, DrawerMotion.FlickVelocity.value, eps)
        assertEquals(0.35f, DrawerMotion.CommitFraction, eps)
        assertEquals(0.47f, DrawerMotion.MaxDim, eps)
    }
}
