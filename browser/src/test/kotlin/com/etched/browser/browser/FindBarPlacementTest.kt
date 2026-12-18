// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindBarPlacementTest {

    private val nav = 72 // px (gesture nav)
    private val margin = 27 // px (10dp @ ~2.7x)
    private val pad = 22 // px (8dp)

    private fun rowOffset(ime: Int, docked: Boolean): Int =
        FindBarPlacement.rowBottomOffsetPx(ime, nav, docked, margin, pad)

    @Test
    fun keyboardClosedRowOffsetMatchesPillInBothModes() {
        // Pill parity: row bottom = pill margin + nav inset, both modes.
        assertEquals(margin + nav, rowOffset(ime = 0, docked = false))
        assertEquals(margin + nav, rowOffset(ime = 0, docked = true))
    }

    @Test
    fun keyboardOpenFloatingKeepsPillMarginAboveKeyboard() {
        val ime = 800
        assertEquals(ime + margin, rowOffset(ime = ime, docked = false))
        assertEquals(ime + margin - pad, FindBarPlacement.bottomOffsetPx(ime, nav, false, margin, pad))
    }

    @Test
    fun keyboardOpenDockedTouchesKeyboardTop() {
        val ime = 800
        assertEquals(ime, rowOffset(ime = ime, docked = true))
        assertEquals(0, FindBarPlacement.insideGlassBottomPadPx(ime, nav, true, margin, pad))
    }

    @Test
    fun imeAnimationIsContinuousAndNeverNegative() {
        // Sweeping the IME inset must move the row monotonically and the
        // inside-glass pad must shrink smoothly to zero (no jump).
        var prevFloating = -1
        var prevDocked = -1
        for (ime in listOf(0, 50, 99, 100, 150, 400, 800)) {
            val f = rowOffset(ime, docked = false)
            val d = rowOffset(ime, docked = true)
            assertTrue("floating must not move up at ime=$ime", f >= prevFloating)
            assertTrue("docked must not move up at ime=$ime", d >= prevDocked)
            prevFloating = f
            prevDocked = d
            assertTrue(FindBarPlacement.bottomOffsetPx(ime, nav, false, margin, pad) >= 0)
            assertTrue(FindBarPlacement.bottomOffsetPx(ime, nav, true, margin, pad) >= 0)
        }
        // Docked: stationary while ime < margin+nav (keyboard rising into
        // the already-glass nav strip), then follows the keyboard.
        assertEquals(margin + nav, rowOffset(ime = 50, docked = true))
        assertEquals(margin + nav, rowOffset(ime = margin + nav, docked = true))
    }

    @Test
    fun interruptedImeSequencesAlwaysLandOnRestOffsets() {
        // Hide -> show -> hide -> show with intermediate animation values:
        // every sampled frame must be a pure function of the current ime
        // (no memory of previous frames), ending exactly at the targets.
        val sequence = listOf(800, 400, 0, 200, 800, 0)
        for (ime in sequence) {
            assertEquals(
                "floating ime=$ime",
                maxOf(ime, nav) + margin,
                rowOffset(ime, docked = false),
            )
            assertEquals(
                "docked ime=$ime",
                maxOf(ime, margin + nav),
                rowOffset(ime, docked = true),
            )
        }
        // Rest states after the sequence: closed keyboard parity, open flush.
        assertEquals(margin + nav, rowOffset(ime = 0, docked = false))
        assertEquals(margin + nav, rowOffset(ime = 0, docked = true))
        assertEquals(800, rowOffset(ime = 800, docked = true))
        assertEquals(800 + margin, rowOffset(ime = 800, docked = false))
    }

    @Test
    fun dockedInsidePadShootsToZeroExactlyWhenKeyboardCoversMargin() {
        assertEquals(margin + nav, FindBarPlacement.insideGlassBottomPadPx(0, nav, true, margin, pad))
        assertEquals(0, FindBarPlacement.insideGlassBottomPadPx(margin + nav, nav, true, margin, pad))
        assertEquals(0, FindBarPlacement.insideGlassBottomPadPx(800, nav, true, margin, pad))
    }

    @Test
    fun threeButtonNavLargerInsetStillParity() {
        val nav3 = 144
        val floating = FindBarPlacement.rowBottomOffsetPx(0, nav3, false, margin, pad)
        val docked = FindBarPlacement.rowBottomOffsetPx(0, nav3, true, margin, pad)
        assertEquals(margin + nav3, floating)
        assertEquals(floating, docked)
    }
}
