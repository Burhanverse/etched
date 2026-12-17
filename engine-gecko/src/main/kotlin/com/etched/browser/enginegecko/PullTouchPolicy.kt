// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.mozilla.geckoview.PanZoomController
import kotlin.math.abs

/**
 * Pure pull-to-refresh touch decisions, parametrized by GeckoView's
 * PanZoomController detail result (javap-verified against pinned GV 162:
 * INPUT_RESULT_HANDLED=1, HANDLED_CONTENT=2, SCROLLABLE_FLAG_TOP=1,
 * OVERSCROLL_FLAG_VERTICAL=2).
 *
 * Semantics (PanZoomController docs): the SCROLLABLE flags name directions
 * the container CANNOT scroll to — TOP set means "already at the top, cannot
 * scroll further up". Only INPUT_RESULT_HANDLED (consumed by PanZoom for
 * panning) with vertical overscroll available means the website does not
 * expect to receive the touch (no page-owned PTR/scroller/selection) and
 * the browser may pull. UNHANDLED and HANDLED_CONTENT both mean the page
 * owns the touch.
 */
object PullTouchPolicy {

    const val MODE_UNDECIDED = 0
    const val MODE_CONSUMED = 1
    const val MODE_PASSED = 2

    fun pageCannotScrollUp(
        handledResult: Int,
        scrollableDirections: Int,
        overscrollDirections: Int,
    ): Boolean =
        handledResult == PanZoomController.INPUT_RESULT_HANDLED &&
            (scrollableDirections and PanZoomController.SCROLLABLE_FLAG_TOP) != 0 &&
            (overscrollDirections and PanZoomController.OVERSCROLL_FLAG_VERTICAL) != 0

    /** Downward-dominant beyond touch slop: the pull may take over the stream. */
    fun shouldConfirmPull(dyFromDown: Float, dxFromDown: Float, touchSlopPx: Float): Boolean =
        dyFromDown > touchSlopPx && dyFromDown > abs(dxFromDown) * 1.5f

    /** User reversed back past the start point: hand the stream to the engine. */
    fun shouldHandBack(dyFromDown: Float): Boolean = dyFromDown <= 0f

    /** Horizontal-dominant or upward start: the page keeps this gesture. */
    fun isPageOwnedStart(dyFromDown: Float, dxFromDown: Float, touchSlopPx: Float): Boolean =
        dyFromDown < -touchSlopPx ||
            (abs(dxFromDown) > touchSlopPx && abs(dxFromDown) * 1.5f >= dyFromDown.coerceAtLeast(0f))
}
