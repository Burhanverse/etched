// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldableLayoutRulesTest {

    @Test
    fun `resolves fold postures accurately`() {
        assertEquals(FoldPosture.TABLETOP, FoldableLayoutRules.resolvePosture(isHalfOpened = true, isFlat = false, isVerticalHinge = false))
        assertEquals(FoldPosture.BOOK, FoldableLayoutRules.resolvePosture(isHalfOpened = true, isFlat = false, isVerticalHinge = true))
        assertEquals(FoldPosture.FLAT, FoldableLayoutRules.resolvePosture(isHalfOpened = false, isFlat = true, isVerticalHinge = true))
        assertEquals(FoldPosture.NONE, FoldableLayoutRules.resolvePosture(isHalfOpened = false, isFlat = false, isVerticalHinge = false))
    }

    @Test
    fun `book posture snaps split view panes strictly clear of vertical hinge`() {
        val hinge = HingeBoundsDp(left = 330, top = 0, right = 343, bottom = 841, isVertical = true, isSeparating = true)
        val state = FoldableState(posture = FoldPosture.BOOK, hinge = hinge)
        val panes = FoldableLayoutRules.resolveSplitPanes(
            containerWidthDp = 673f,
            containerHeightDp = 841f,
            defaultRatio = 0.5f,
            defaultDividerGapDp = 14f,
            foldable = state,
        )
        assertTrue(panes.hingeLocked)
        assertTrue(panes.sideBySide)
        assertEquals(330, panes.primary.width)
        assertEquals(343, panes.secondary.left)
        assertEquals(330, panes.secondary.width)
        assertEquals(343, FoldableLayoutRules.hingeAvoidanceStartOffsetDp(673, state))
    }

    @Test
    fun `tabletop posture snaps split view and video strictly above horizontal hinge`() {
        val hinge = HingeBoundsDp(left = 0, top = 390, right = 1280, bottom = 410, isVertical = false, isSeparating = true)
        val state = FoldableState(posture = FoldPosture.TABLETOP, hinge = hinge)
        val panes = FoldableLayoutRules.resolveSplitPanes(
            containerWidthDp = 1280f,
            containerHeightDp = 800f,
            defaultRatio = 0.5f,
            defaultDividerGapDp = 14f,
            foldable = state,
        )
        assertTrue(panes.hingeLocked)
        assertFalse(panes.sideBySide)
        assertEquals(390, panes.primary.height)
        assertEquals(410, panes.secondary.top)
        assertEquals(390, panes.secondary.height)

        assertEquals(390, FoldableLayoutRules.tabletopVideoHeightDp(800, state, videoActive = true))
        assertNull(FoldableLayoutRules.tabletopVideoHeightDp(800, state, videoActive = false))
        assertNull(FoldableLayoutRules.hingeAvoidanceStartOffsetDp(1280, state))
    }

    @Test
    fun `non-foldable viewports keep standard split geometry without hinge offsets`() {
        val flat = FoldableState(posture = FoldPosture.NONE, hinge = null)
        val portrait = FoldableLayoutRules.resolveSplitPanes(360f, 800f, 0.5f, 14f, flat)
        assertFalse(portrait.hingeLocked)
        assertFalse(portrait.sideBySide)
        assertNotNull(portrait.primary)

        val landscape = FoldableLayoutRules.resolveSplitPanes(800f, 360f, 0.5f, 14f, flat)
        assertFalse(landscape.hingeLocked)
        assertTrue(landscape.sideBySide)

        assertNull(FoldableLayoutRules.tabletopVideoHeightDp(360, flat, videoActive = true))
        assertNull(FoldableLayoutRules.hingeAvoidanceStartOffsetDp(800, flat))
    }
}
