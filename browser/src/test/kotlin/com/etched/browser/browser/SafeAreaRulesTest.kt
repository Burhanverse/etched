// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeAreaRulesTest {

    private val portrait = SystemInsetsPx(
        statusTopPx = 80,
        navigationBottomPx = 48,
        cutoutTopPx = 110,
        cutoutBottomPx = 0,
        cutoutLeftPx = 0,
        cutoutRightPx = 0,
    )
    private val landscape = SystemInsetsPx(
        statusTopPx = 60,
        navigationBottomPx = 48,
        cutoutTopPx = 0,
        cutoutLeftPx = 90,
        cutoutRightPx = 90,
    )

    @Test
    fun safeAreaTopUsesMaxOfStatusBarAndCutout() {
        val plan = SafeAreaRules.compute(portrait, globalEdgeToEdge = false)
        assertEquals(110, plan.topMarginPx)
        assertTrue(plan.showStatusBackdrop)
        assertEquals(0, plan.forwardedTopPx)
    }

    @Test
    fun safeAreaLandscapeRespectsSideCutouts() {
        val plan = SafeAreaRules.compute(landscape, globalEdgeToEdge = false)
        assertEquals(60, plan.topMarginPx)
        assertEquals(90, plan.leftMarginPx)
        assertEquals(90, plan.rightMarginPx)
    }

    @Test
    fun edgeToEdgeForwardsRealInsetsAndNoMargins() {
        val plan = SafeAreaRules.compute(portrait, globalEdgeToEdge = true)
        assertEquals(0, plan.topMarginPx)
        assertEquals(110, plan.forwardedTopPx)
        assertEquals(48, plan.forwardedBottomPx)
        assertFalse(plan.showStatusBackdrop)
    }

    @Test
    fun perSiteOverrideWinsOverGlobal() {
        assertTrue(SafeAreaRules.edgeToEdgeEffective(globalEdgeToEdge = false, perSiteOverride = true))
        assertFalse(SafeAreaRules.edgeToEdgeEffective(globalEdgeToEdge = true, perSiteOverride = false))
        assertTrue(SafeAreaRules.edgeToEdgeEffective(globalEdgeToEdge = true, perSiteOverride = null))
        val forced = SafeAreaRules.compute(portrait, globalEdgeToEdge = false, perSiteOverride = true)
        assertEquals(0, forced.topMarginPx)
        val forcedSafe = SafeAreaRules.compute(portrait, globalEdgeToEdge = true, perSiteOverride = false)
        assertEquals(110, forcedSafe.topMarginPx)
    }

    @Test
    fun fullscreenIsTrulyEdgeToEdgeRegardlessOfSettings() {
        val plan = SafeAreaRules.compute(
            portrait,
            globalEdgeToEdge = false,
            perSiteOverride = false,
            fullscreen = true,
            pillRegionPx = 200,
        )
        assertEquals(0, plan.topMarginPx)
        assertEquals(110, plan.forwardedTopPx)
        assertEquals(48, plan.forwardedBottomPx)
        assertEquals(0, plan.pillReservationPx)
        assertEquals(0, plan.pillClippingPx)
        assertFalse(plan.showStatusBackdrop)
    }

    @Test
    fun pillRegionSumsHeightMarginAndNavInset() {
        assertEquals(200 + 48 + 16, SafeAreaRules.pillRegionPx(200, 16, 48))
        assertEquals(16, SafeAreaRules.pillRegionPx(0, 16, 0))
    }

    @Test
    fun pillViewportFollowsPillVisibilityToScreenBottomByDefault() {
        val visible = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224, pillHiddenFraction = 0f,
        )
        assertEquals(224, visible.pillReservationPx)
        assertEquals(224, visible.pillClippingPx)
        assertEquals(0, visible.forwardedBottomPx)

        val mid = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224, pillHiddenFraction = 0.5f,
        )
        assertEquals(224, mid.pillReservationPx)
        assertEquals(112, mid.pillClippingPx)
        assertEquals(0, mid.forwardedBottomPx)

        // When hidden in PILL_ONLY, footer settles flush at screen bottom (clipping=0), and
        // env(safe-area-inset-bottom) forwards the nav/gesture bar height (48px) for inner padding.
        val hiddenPillOnly = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224, pillHiddenFraction = 1f,
        )
        assertEquals(224, hiddenPillOnly.pillReservationPx)
        assertEquals(0, hiddenPillOnly.pillClippingPx)
        assertEquals(48, hiddenPillOnly.forwardedBottomPx)

        // Near-endpoint settle snaps cleanly to exact 0/reservation without 1px drift
        val almostHidden = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224, pillHiddenFraction = 0.995f,
        )
        assertEquals(0, almostHidden.pillClippingPx)
        assertEquals(48, almostHidden.forwardedBottomPx)
        val almostVisible = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224, pillHiddenFraction = 0.005f,
        )
        assertEquals(224, almostVisible.pillClippingPx)
        assertEquals(0, almostVisible.forwardedBottomPx)

        // When system bars also hide (PILL_AND_BARS), clipping=0 and forwardedBottomPx=0
        val hiddenBarsAlso = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 224,
            pillHiddenFraction = 1f, systemBarsHidden = true,
        )
        assertEquals(0, hiddenBarsAlso.pillClippingPx)
        assertEquals(0, hiddenBarsAlso.forwardedBottomPx)
    }

    @Test
    fun edgeToEdgeStillReservesAbovePillWhenVisibleAndForwardsNavWhenHidden() {
        val visible = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = true, pillRegionPx = 224, pillHiddenFraction = 0f,
        )
        assertEquals(224, visible.pillClippingPx)
        assertEquals(0, visible.forwardedBottomPx)
        assertEquals(110, visible.forwardedTopPx)

        val hidden = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = true, pillRegionPx = 224, pillHiddenFraction = 1f,
        )
        assertEquals(0, hidden.pillClippingPx)
        assertEquals(48, hidden.forwardedBottomPx)
    }

    @Test
    fun rotationLandscapeAndFullscreenPipReturnRestoreExactReservation() {
        val landscapeRot = SafeAreaRules.compute(
            landscape.copy(cutoutTopPx = 0), globalEdgeToEdge = false, pillRegionPx = 196, pillHiddenFraction = 0f,
        )
        assertEquals(196, landscapeRot.pillClippingPx)
        assertEquals(90, landscapeRot.leftMarginPx)

        val inPip = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, fullscreen = true, pillRegionPx = 0,
        )
        assertEquals(0, inPip.pillClippingPx)
        val afterPipReturn = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, fullscreen = false, pillRegionPx = 224, pillHiddenFraction = 0f,
        )
        assertEquals(224, afterPipReturn.pillClippingPx)
        assertEquals(0, afterPipReturn.forwardedBottomPx)
    }

    @Test
    fun pageExtendsUnderPillAlwaysUsesFullHeight() {
        val visible = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 264,
            pillHiddenFraction = 0f, pageExtendsUnderPill = true,
        )
        assertEquals(0, visible.pillReservationPx)
        assertEquals(0, visible.pillClippingPx)
        assertEquals(48, visible.forwardedBottomPx)

        val hidden = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 264,
            pillHiddenFraction = 1f, pageExtendsUnderPill = true,
        )
        assertEquals(0, hidden.pillReservationPx)
        assertEquals(0, hidden.pillClippingPx)
        assertEquals(48, hidden.forwardedBottomPx)
    }

    @Test
    fun imeZeroesReservationToAvoidDoubleInset() {
        val plan = SafeAreaRules.compute(
            portrait.copy(imeBottomPx = 600),
            globalEdgeToEdge = false,
            pillRegionPx = 264,
        )
        assertEquals(0, plan.pillReservationPx)
        assertEquals(0, plan.pillClippingPx)
        assertEquals(600, plan.bottomMarginPx)
        assertEquals(0, plan.forwardedBottomPx)
    }

    @Test
    fun effectiveBottomInsetTakesMaxNotSum() {
        assertEquals(600, SafeAreaRules.effectiveBottomInsetPx(48, 600))
        assertEquals(48, SafeAreaRules.effectiveBottomInsetPx(48, 0))
        assertEquals(552, SafeAreaRules.effectiveBottomInsetPx(48, 552))
    }

    @Test
    fun noReservationOnStartPageOrTopToolbar() {
        val plan = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 264, reservePill = false,
        )
        assertEquals(0, plan.pillReservationPx)
        assertEquals(0, plan.pillClippingPx)
        assertEquals(48, plan.forwardedBottomPx)
    }

    @Test
    fun marginChangeDetection() {
        val a = SafeAreaRules.compute(portrait, globalEdgeToEdge = false)
        val b = SafeAreaRules.compute(portrait, globalEdgeToEdge = true)
        assertTrue(a.hasNativeMarginChange(b))
        assertFalse(a.hasNativeMarginChange(a.copy(pillClippingPx = 999)))
    }

    @Test
    fun dockedRegionMatchesFloatingReservationSoMorphNeedsNoViewportChange() {
        // DockedBarGeometry keeps glass + external spacer constant, so the
        // reservation fed to SafeAreaRules is identical in both modes.
        val regionPx = 264
        val visible = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = regionPx, pillHiddenFraction = 0f,
        )
        assertEquals(regionPx, visible.pillReservationPx)
        assertEquals(regionPx, visible.pillClippingPx)
        assertEquals(0, visible.forwardedBottomPx)
    }

    @Test
    fun dockedBarHiddenFooterSettlesAtNavFloorWithNoReservedGap() {
        val regionPx = 264
        val hidden = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = regionPx, pillHiddenFraction = 1f,
        )
        assertEquals(regionPx, hidden.pillReservationPx)
        assertEquals(0, hidden.pillClippingPx)
        assertEquals(48, hidden.forwardedBottomPx)
    }

    @Test
    fun dockedBarMidHideInterpolatesClipping() {
        val plan = SafeAreaRules.compute(
            portrait, globalEdgeToEdge = false, pillRegionPx = 200, pillHiddenFraction = 0.5f,
        )
        assertEquals(100, plan.pillClippingPx)
        assertEquals(0, plan.forwardedBottomPx)
    }

    @Test
    fun pageExtendsUnderPillDisablesDockedReservationLikeFloating() {
        val plan = SafeAreaRules.compute(
            portrait,
            globalEdgeToEdge = false,
            pillRegionPx = 264,
            pillHiddenFraction = 0f,
            pageExtendsUnderPill = true,
        )
        assertEquals(0, plan.pillReservationPx)
        assertEquals(0, plan.pillClippingPx)
    }

    @Test
    fun chromeOwnedImePreservesPillReservation() {
        val plan = SafeAreaRules.compute(
            portrait.copy(imeBottomPx = 720),
            globalEdgeToEdge = false,
            pillRegionPx = 220,
            chromeOwnsIme = true,
        )
        assertEquals(220, plan.pillReservationPx)
        assertEquals(220, plan.pillClippingPx)
        assertEquals(0, plan.bottomMarginPx)
        assertEquals(0, plan.forwardedBottomPx)
    }
}
