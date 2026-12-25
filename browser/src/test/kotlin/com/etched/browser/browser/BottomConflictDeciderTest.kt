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
        interactiveChildren: Int = 3,
        opacity: Float = 1f,
        role: String = "navigation",
        tagName: String = "NAV",
        candidateId: String = "body>nav|navigation",
        candidateKind: String = "nav",
        isAnimating: Boolean = false,
        inIframe: Boolean = false,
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
        interactiveChildren = interactiveChildren,
        opacity = opacity,
        role = role,
        tagName = tagName,
        candidateId = candidateId,
        candidateKind = candidateKind,
        isAnimating = isAnimating,
        inIframe = inIframe,
    )

    private fun absent() = qualified(
        conflict = false, widthRatio = 0f, heightCssPx = 0f,
        bottomGapCssPx = Float.MAX_VALUE, positionKind = "", interactiveChildren = 0,
        role = "", tagName = "", candidateId = "", candidateKind = "",
    )

    /** Two idle confirmations of the same nav candidate, >=400ms apart. */
    private fun dock(d: BottomConflictDecider, atMs: Long, key: String = "tab|url") {
        val first = d.onReport(qualified(), atMs, key)
        assertFalse("first confirmation must pend", first.docked)
        val decision = d.onReport(qualified(), atMs + 400L, key)
        assertTrue("expected docked, got ${decision.reason}", decision.docked)
    }

    @Test
    fun `nav bar enters only after two consecutive idle confirmations`() {
        val d = BottomConflictDecider()
        assertFalse(d.onReport(qualified(), 0L, "t|u").docked)
        assertTrue(d.pendingEnter)
        // Too soon: span < 400ms.
        assertFalse(d.onReport(qualified(), 399L, "t|u").docked)
        assertTrue(d.onReport(qualified(), 400L, "t|u").docked)
    }

    @Test
    fun `single report never docks`() {
        val d = BottomConflictDecider()
        d.onReport(qualified(), 0L, "t|u")
        assertFalse(d.isDocked)
        // A tick alone (no second evaluation) also cannot dock: the tick
        // re-evaluates the stored signal but counts as the same sighting
        // until a second report arrives... tick at +400ms DOES count as
        // the second idle evaluation by design in the Shell flow.
        val d2 = BottomConflictDecider()
        d2.onReport(qualified(), 0L, "t|u")
        assertFalse(d2.isDocked)
    }

    @Test
    fun `different candidate resets confirmation count`() {
        val d = BottomConflictDecider()
        d.onReport(qualified(), 0L, "t|u")
        d.onReport(qualified(candidateId = "body>div|", candidateKind = "cta",
            role = "", tagName = "DIV", interactiveChildren = 2), 500L, "t|u")
        // CTA kind needs 1500ms sustain from its own first sighting.
        assertFalse(d.onReport(qualified(candidateId = "body>div|", candidateKind = "cta",
            role = "", tagName = "DIV", interactiveChildren = 2), 1_000L, "t|u").docked)
        assertTrue(d.onReport(qualified(candidateId = "body>div|", candidateKind = "cta",
            role = "", tagName = "DIV", interactiveChildren = 2), 2_000L, "t|u").docked)
    }

    @Test
    fun `chat bubble fab toast and promo strip never qualify`() {
        assertFalse(BottomConflictDecider.qualifies(qualified(widthRatio = 0.18f, interactiveChildren = 1, role = "", tagName = "BUTTON")))
        assertFalse(BottomConflictDecider.qualifies(qualified(widthRatio = 0.80f, interactiveChildren = 3)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 32f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 97f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(bottomGapCssPx = 9f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(positionKind = "absolute")))
        assertFalse(BottomConflictDecider.qualifies(qualified(conflict = false)))
        assertFalse(BottomConflictDecider.qualifies(qualified(opacity = 0.4f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(isAnimating = true)))
        assertFalse(BottomConflictDecider.qualifies(qualified(inIframe = true)))
        // Pure text strip: full width but no interactive children, no nav role.
        assertFalse(BottomConflictDecider.qualifies(qualified(interactiveChildren = 0, role = "", tagName = "DIV")))
        // Tall relative to viewport (>15%).
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 96f).copy(viewportHeightCssPx = 500f)))
    }

    @Test
    fun `threshold boundaries are inclusive and mandatory rules gate the score`() {
        assertTrue(BottomConflictDecider.qualifies(qualified(widthRatio = 0.90f, heightCssPx = 40f, bottomGapCssPx = 8f)))
        assertTrue(BottomConflictDecider.qualifies(qualified(heightCssPx = 96f, positionKind = "sticky")))
        assertFalse(BottomConflictDecider.qualifies(qualified(widthRatio = 0.899f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(heightCssPx = 39.9f)))
        assertFalse(BottomConflictDecider.qualifies(qualified(bottomGapCssPx = 8.1f)))
        // Score alone cannot rescue a mandatory failure.
        assertTrue(BottomConflictDecider.score(qualified()) >= BottomBarConfig.SCORE_THRESHOLD)
    }

    @Test
    fun `sticky stuck bar qualifies and fullscreen never does`() {
        val d = BottomConflictDecider()
        d.onReport(qualified(positionKind = "sticky"), 0L, "t|u")
        assertTrue(d.onReport(qualified(positionKind = "sticky"), 400L, "t|u").docked)
        val fs = BottomConflictDecider()
        fs.onReport(qualified(isFullscreen = true), 0L, "t|u")
        assertFalse(fs.onReport(qualified(isFullscreen = true), 1_000L, "t|u").docked)
    }

    @Test
    fun `busy evaluations are deferred and never counted`() {
        val d = BottomConflictDecider()
        val deferred = d.onReport(qualified(), 0L, "t|u", idle = false)
        assertFalse(deferred.docked)
        assertEquals("deferred_not_idle", deferred.reason)
        assertFalse(d.onReport(qualified(), 10_000L, "t|u", idle = false).docked)
        // First idle evaluation still needs its confirmation partner.
        assertFalse(d.onReport(qualified(), 10_400L, "t|u", idle = true).docked)
        assertTrue(d.onReport(qualified(), 10_800L, "t|u", idle = true).docked)
    }

    @Test
    fun `docked is sticky through absence scroll-style gaps and recreation`() {
        val d = BottomConflictDecider()
        dock(d, 0L)
        // Transient absence (page hides its bar while scrolling): holds.
        assertTrue(d.onReport(absent(), 1_000L, "tab|url").docked)
        assertTrue(d.onReport(absent(), 2_000L, "tab|url").docked)
        // Recreated node (same identity) back again: still docked.
        assertTrue(d.onReport(qualified(), 2_500L, "tab|url").docked)
        // Geometry-tolerated recreation (same kind, height within 12dp).
        assertTrue(d.onReport(qualified(candidateId = "body>div:nth-of-type(3)>nav|navigation",
            heightCssPx = 60f), 3_000L, "tab|url").docked)
    }

    @Test
    fun `release needs sustained absence across two idle evaluations and dwell`() {
        val d = BottomConflictDecider()
        dock(d, 0L)
        // Absent #1 at 1000ms.
        assertTrue(d.onReport(absent(), 1_000L, "tab|url").docked)
        // Absent #2 at 3999ms: only 2999ms span (and dwell) — hold.
        assertTrue(d.onReport(absent(), 3_999L, "tab|url").docked)
        // At 4000ms span is 3000ms but dwell since dock (400ms) is <5s: hold.
        assertTrue(d.onReport(absent(), 4_000L, "tab|url").docked)
        // Past dwell (docked at 400ms): release.
        assertFalse(d.onReport(absent(), 5_400L, "tab|url").docked)
    }

    @Test
    fun `cookie cta appearing later docks after persist window and releases on dismissal`() {
        val d = BottomConflictDecider()
        val cookie = qualified(candidateKind = "cta", role = "", tagName = "DIV",
            candidateId = "body>div:nth-of-type(5)|", interactiveChildren = 2)
        assertFalse(d.onReport(cookie, 2_000L, "t|u").docked)
        assertFalse(d.onReport(cookie, 3_400L, "t|u").docked) // 1400ms < 1500ms
        assertTrue(d.onReport(cookie, 3_500L, "t|u").docked)
        // Dismissed: release after absent span + dwell.
        d.onReport(absent(), 4_000L, "t|u")
        assertFalse(d.onReport(absent(), 8_500L, "t|u").docked)
    }

    @Test
    fun `navigation generation change resets immediately`() {
        val d = BottomConflictDecider()
        dock(d, 0L, "tab|https://m.youtube.com/")
        val next = d.onReport(absent(), 500L, "tab|https://example.com/")
        assertFalse(next.docked)
        assertFalse(d.isDocked)
    }

    @Test
    fun `pixel signal needs three confirmations and never fires with DOM`() {
        val d = BottomConflictDecider()
        assertFalse(d.onPixelConflict(true, 0L, "t|u").docked)
        assertFalse(d.onPixelConflict(true, 450L, "t|u").docked)
        assertTrue(d.onPixelConflict(true, 900L, "t|u").docked)
        val dom = BottomConflictDecider()
        dom.onReport(absent(), 0L, "t|u")
        assertFalse(dom.onPixelConflict(true, 100L, "t|u").docked)
        assertFalse(dom.onPixelConflict(true, 5_000L, "t|u").docked)
        assertTrue(dom.hasDomSignal)
    }

    @Test
    fun `setting overrides and suppression resolve the target`() {
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.FLOATING, true, false, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.FLOATING, true, false, false, isTopToolbar = false))
        assertTrue(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, false, false))
        assertTrue(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, suppressed = true, chromeHidden = false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, false, true))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.DOCKED, false, false, false, isTopToolbar = true))
        assertTrue(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, true, false, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, true, true, false))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, true, false, false, isTopToolbar = true))
        assertFalse(DockedBarRules.resolveTarget(BottomBarStyle.AUTO, false, false, false))
        assertTrue(DockedBarRules.shouldApplyTarget(BottomBarStyle.DOCKED, busy = true))
        assertTrue(DockedBarRules.shouldApplyTarget(BottomBarStyle.FLOATING, busy = true))
        assertFalse(DockedBarRules.shouldApplyTarget(BottomBarStyle.AUTO, busy = true))
        assertTrue(DockedBarRules.shouldApplyTarget(BottomBarStyle.AUTO, busy = false))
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
    fun `config constants match the hardened spec`() {
        assertEquals(8f, BottomBarConfig.MAX_BOTTOM_GAP_DP)
        assertEquals(0.90f, BottomBarConfig.MIN_WIDTH_RATIO)
        assertEquals(40f, BottomBarConfig.MIN_HEIGHT_DP)
        assertEquals(96f, BottomBarConfig.MAX_HEIGHT_DP)
        assertEquals(0.5f, BottomBarConfig.MIN_OPACITY)
        assertEquals(2, BottomBarConfig.MIN_INTERACTIVE_CHILDREN)
        assertEquals(2, BottomBarConfig.ENTER_CONFIRMATIONS)
        assertEquals(400L, BottomBarConfig.ENTER_MIN_SPAN_MS)
        assertEquals(1_500L, BottomBarConfig.NONNAV_SUSTAIN_MS)
        assertEquals(3_000L, BottomBarConfig.RELEASE_ABSENT_MS)
        assertEquals(5_000L, BottomBarConfig.MIN_DWELL_MS)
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
