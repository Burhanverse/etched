// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Parity guard: floating and docked must share ONE row layout. The docked
 * mode may only change the container surface behind the row — a second
 * row, duplicated element sizes, or docked-only row dimens fail here.
 */
class DockedRowParityTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    private fun read(rel: String): String = File(repoRoot(), rel).readText()

    @Test
    fun `exactly one control row with one spacing owner`() {
        val pill = read(
            "core-ui/src/main/kotlin/com/etched/browser/coreui/components/FloatingPillBar.kt",
        )
        // One spaced row arrangement for the four controls; a docked copy
        // would introduce a second spacedBy row.
        assertEquals(1, Regex("""Arrangement\.spacedBy\(""").findAll(pill).count())
        // Row horizontal margins come from the shared geometry owner.
        assertTrue(pill.contains("DockedBarGeometry.sideMarginDp"))
        // Vertical row offsets come from the shared geometry functions.
        assertTrue(pill.contains("DockedBarGeometry.bottomPaddingDp"))
        assertTrue(pill.contains("DockedBarGeometry.externalBottomSpacerDp"))
        assertTrue(pill.contains("DockedBarGeometry.topPaddingDp"))
    }

    @Test
    fun `element sizes stay the shared pill literals`() {
        val pill = read(
            "core-ui/src/main/kotlin/com/etched/browser/coreui/components/FloatingPillBar.kt",
        )
        // Plus, tab-counter and menu buttons share the control height token;
        // the center capsule matches.
        val circleSizes = Regex("""Modifier\.size\(EtchedUiTokens\.ControlHeight\)""").findAll(pill).count()
        assertTrue("expected >=3 shared ControlHeight circles, found $circleSizes", circleSizes >= 3)
        assertTrue(pill.contains(".height(EtchedUiTokens.ControlHeight)"))
    }

    @Test
    fun `dock surface has no corner radius dimen`() {
        val geometry = read(
            "browser/src/main/kotlin/com/etched/browser/browser/DockedBarGeometry.kt",
        )
        // The dock is a perfect rectangle: no top-radius dimen may return.
        assertFalse(geometry.contains("TOP_CORNER_DP"))
        assertTrue(geometry.contains("PILL_CORNER_DP * (1f - f)"))
    }

    @Test
    fun `no docked-only bottom padding dimen exists`() {
        val geometry = read(
            "browser/src/main/kotlin/com/etched/browser/browser/DockedBarGeometry.kt",
        )
        // The row bottom offset has ONE source dimen (the pill margin);
        // a docked-only bottom pad would let the modes diverge again.
        assertFalse(geometry.contains("BOTTOM_PADDING_DP"))
        assertTrue(geometry.contains("BOTTOM_MARGIN_DP"))
        assertTrue(geometry.contains("fun rowBottomOffsetDp"))
    }
}
