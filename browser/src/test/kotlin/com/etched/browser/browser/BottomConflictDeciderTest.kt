// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BottomBarReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomConflictDeciderTest {

    private fun qualified(
        widthRatio: Float = 1f,
        heightCssPx: Float = 56f,
        bottomGapCssPx: Float = 0f,
        positionKind: String = "fixed",
        conflict: Boolean = true,
        isFullscreen: Boolean = false,
    ) = BottomBarReport(
        url = "https://m.youtube.com/",
        conflict = conflict,
        widthRatio = widthRatio,
        heightCssPx = heightCssPx,
        bottomGapCssPx = bottomGapCssPx,
        viewportWidthCssPx = 412f,
        viewportHeightCssPx = 915f,
        positionKind = positionKind,
        isFullscreen = isFullscreen,
    )

    private fun absent() = qualified(conflict = false, widthRatio = 0f, heightCssPx = 0f,
        bottomGapCssPx = Float.MAX_VALUE, positionKind = "")

    private fun dockAfterSustain(d: BottomConflictDecider, atMs: Long, key: String = "tab|url") {
        d.onReport(qualified(), atMs, key)
        val decision = d.onReport(qualified(), atMs + 300L, key)
        assertTrue(decision.docked)
    }

    @Test
    fun `qualified youtube-like bar enters after sustain window`() {
        val d = BottomConflictDecider()
        val first = d.onReport(qualified(), 0L, "t|u")
        assertFalse(first.docked)
        assertTrue(first.pendingEnter)
        val early = d.onReport(qualified(), 299L, "t|u")
        assertFalse(early.docked)
        val confirmed = d.onReport(qualified(), 300L, "t|u")
        assertTrue(confirmed.docked)
        assertFalse(confirmed.pendingEnter)
    }

    @Test
    fun `single report plus tick confirms after window`() {
        val d = BottomConflictDecider()
        d.onReport(qualified(), 1_000L, "t|u")
        assertFalse(d.onTick(1_250L, "t|u").docked)
        assertTrue(d.onTick(1_300L, "t|u").docked)
    }

    @Test
    fun `chat bubble and small elements never qualify`() {
        // Narrow floating button, short bar, tall sheet, lifted bar, wrong kind.
        assertFalse(BottomConflictDecider.qualifies(qualified(widthRatio = 0.18f, heightCssPx = 48f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 32f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 121f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(bottomGapCssPx = 25f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(positionKind = "absolute")))
        assertFalse(BottomConflictDecider.qualifies(qualified(conflict = false)))
        val d = BottomConflictDecider()
        assertFalse(d.onReport(qualified(widthRatio = 0.18f), 0L, "t|u").docked)
        assertFalse(d.onReport(qualified(widthRatio = 0.18f), 5_000L, "t|u").docked)
    }

    @Test
    fun `threshold boundaries are inclusive`() {
        assertTrue(BottomConflictDecider.qualifies(qualified(widthRatio = 0.60f, heightCssPx = 40f, bottomGapCssPx = 24f)))
        assertTrue(BottomConflictDecider.qualifies(qualified(heightCssPx = 120f, positionKind = "sticky")))
        assertFalse(BottomConflictDecider.qualifies(qualified(widthRatio = 0.599f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 39.9f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(bottomGapCssPx = 24.1f)))
    }

    @Test
    fun `sticky footer qualifies and fullscreen never does`() {
        val d = BottomConflictDecider()
        d.onReport(qualified(positionKind = "sticky"), 0L, "t|u")
        assertTrue(d.onReport(qualified(positionKind = "sticky"), 300L, "t|u").docked)
        val fs = BottomConflictDecider()
        fs.onReport(qualified(isFullscreen = true), 0L, "t|u")
        assertFalse(fs.onReport(qualified(isFullscreen = true), 1_000L, "t|u").docked)
    }

    @Test
    fun `leave requires continuous absence`() {
        val d = BottomConflictDecider()
        dockAfterSustain(d, 0L)
        assertTrue(d.onReport(absent(), 400L, "tab|url").docked)
        assertTrue(d.onReport(absent(), 1_500L, "tab|url").docked)
        assertFalse(d.onReport(absent(), 1_600L, "tab|url").docked)
    }

    @Test
    fun `brief absence during scroll never flaps`() {
        val d = BottomConflictDecider()
        dockAfterSustain(d, 0L)
        // Cookie-style flicker: absent 500ms, back, absent 800ms, back.
        assertTrue(d.onReport(absent(), 1_000L, "tab|url").docked)
        assertTrue(d.onReport(qualified(), 1_500L, "tab|url").docked)
        assertTrue(d.onReport(absent(), 2_000L, "tab|url").docked)
        assertTrue(d.onReport(qualified(), 2_800L, "tab|url").docked)
    }

    @Test
    fun `cookie banner appearing later docks and dismissal releases`() {
        val d = BottomConflictDecider()
        assertFalse(d.onReport(absent(), 0L, "t|u").docked)
        d.onReport(qualified(), 2_000L, "t|u")
        assertTrue(d.onReport(qualified(), 2_300L, "t|u").docked)
        d.onReport(absent(), 5_000L, "t|u")
        assertFalse(d.onReport(absent(), 6_200L, "t|u").docked)
    }

    @Test
    fun `navigation generation change resets stickiness immediately`() {
        val d = BottomConflictDecider()
        dockAfterSustain(d, 0L, "tab|https://m.youtube.com/")
        val next = d.onReport(absent(), 400L, "tab|https://example.com/")
        assertFalse(next.docked)
        assertFalse(d.isDocked)
    }

    @Test
    fun `pixel signal counts only while DOM is unavailable`() {
        val d = BottomConflictDecider()
        d.onPixelConflict(true, 0L, "t|u")
        assertTrue(d.onPixelConflict(true, 300L, "t|u").docked)
        // Once DOM reports arrive, pixel input is ignored.
        val dom = BottomConflictDecider()
        dom.onReport(absent(), 0L, "t|u")
        assertFalse(dom.onPixelConflict(true, 100L, "t|u").docked)
        assertFalse(dom.onPixelConflict(true, 1_000L, "t|u").docked)
        assertTrue(dom.hasDomSignal)
    }

    @Test
    fun `setting overrides and suppression resolve the target`() {
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.FLOATING, true, false, false))
        assertTrue(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, false, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, false, true))
        assertTrue(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, true, false, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, true, true, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, false, false, false))
        assertEquals(BottomBarStyle.AUTO, BottomBarStyle.valueOf("AUTO"))
    }

    @Test
    fun `report store is in memory per tab`() {
        val store = BottomBarProbeStore()
        store.onReport("a", qualified())
        store.onReport("b", absent())
        assertEquals(2, store.reports.value.size)
        assertTrue(store.reports.value.getValue("a").conflict)
        store.onTabClosed("a")
        assertEquals(1, store.reports.value.size)
        assertFalse(store.reports.value.containsKey("a"))
    }

    @Test
    fun `sustain constants match the spec`() {
        assertEquals(300L, BottomConflictDecider.ENTER_SUSTAIN_MS)
        assertEquals(1_200L, BottomConflictDecider.LEAVE_SUSTAIN_MS)
        assertEquals(24f, BottomConflictDecider.MAX_BOTTOM_GAP_CSS_PX)
        assertEquals(0.60f, BottomConflictDecider.MIN_WIDTH_RATIO)
    }
}

class BottomBarPixelSignalTest {

    private fun strip(width: Int, height: Int, fill: (Int, Int) -> Int): IntArray =
        IntArray(width * height) { i -> fill(i % width, i / width) }

    @Test
    fun `uniform strip has no boundary`() {
        val pixels = strip(120, 60) { _, _ -> 0xFF202020.toInt() }
        assertFalse(BottomBarPixelSignal.evaluate(120, 60, pixels))
    }

    @Test
    fun `strong full-width edge in upper third counts`() {
        val pixels = strip(120, 60) { _, y -> if (y < 6) 0xFFFFFFFF.toInt() else 0xFF101010.toInt() }
        assertTrue(BottomBarPixelSignal.evaluate(120, 60, pixels))
    }

    @Test
    fun `edge covering a minority of columns does not count`() {
        val pixels = strip(120, 60) { x, y ->
            if (y >= 6 && x < 24) 0xFFFFFFFF.toInt() else 0xFF101010.toInt()
        }
        assertFalse(BottomBarPixelSignal.evaluate(120, 60, pixels))
    }

    @Test
    fun `edge below the upper third does not count`() {
        val pixels = strip(120, 60) { _, y -> if (y < 40) 0xFFFFFFFF.toInt() else 0xFF101010.toInt() }
        assertFalse(BottomBarPixelSignal.evaluate(120, 60, pixels))
    }

    @Test
    fun `degenerate strips never count`() {
        assertFalse(BottomBarPixelSignal.evaluate(0, 0, IntArray(0)))
        assertFalse(BottomBarPixelSignal.evaluate(120, 60, IntArray(10)))
    }
}
