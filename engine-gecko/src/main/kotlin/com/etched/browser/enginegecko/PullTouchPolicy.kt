// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.PullRefreshConfig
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
 * panning) with both SCROLLABLE_FLAG_TOP and OVERSCROLL_FLAG_VERTICAL means
 * the page and any inner scroller under the finger are at the top and the
 * page does not handle or opt out of overscroll.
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

    /**
     * DOWN-time eligibility gate:
     * - not in the system edge back zone;
     * - page scroll offset was already 0 when the finger went down;
     * - not inside the mid-fling / post-scroll cooldown window;
     * - UI gate (tab, homepage, overlay, pill drag, settings toggle) allows PTR.
     */
    fun canStartOnDown(
        inEdge: Boolean,
        scrollYAtDown: Int,
        nowMs: Long,
        lastActiveScrollAtMs: Long,
        cooldownMs: Long = PullRefreshConfig.FLING_COOLDOWN_MS,
        gateAllowed: Boolean,
    ): Boolean {
        if (inEdge || !gateAllowed) return false
        if (scrollYAtDown != 0) return false
        if (lastActiveScrollAtMs > 0L && (nowMs - lastActiveScrollAtMs) < cooldownMs) return false
        return true
    }

    /**
     * Returns true when a PanZoom detail result explicitly vetoes PTR
     * (page/content owns the touch, inner scroller can still scroll up, or
     * site opted out via overscroll-behavior).
     */
    fun isDetailVetoed(
        handledResult: Int?,
        scrollableDirections: Int?,
        overscrollDirections: Int?,
    ): Boolean {
        if (handledResult == null) return false
        if (handledResult != PanZoomController.INPUT_RESULT_HANDLED) return true
        if (scrollableDirections != null &&
            (scrollableDirections and PanZoomController.SCROLLABLE_FLAG_TOP) == 0
        ) {
            return true
        }
        if (overscrollDirections != null &&
            (overscrollDirections and PanZoomController.OVERSCROLL_FLAG_VERTICAL) == 0
        ) {
            return true
        }
        return false
    }

    /**
     * Full confirmation decision. Requires:
     * - downward-dominant beyond touchSlop + deadZonePx (~2:1 vertical intent);
     * - page scroll offset 0 both at DOWN and now;
     * - a non-null PanZoom MOVE detail confirming INPUT_RESULT_HANDLED,
     *   SCROLLABLE_FLAG_TOP, and OVERSCROLL_FLAG_VERTICAL.
     */
    fun canConfirmPull(
        dyFromDown: Float,
        dxFromDown: Float,
        deadZonePx: Float,
        handledResult: Int?,
        scrollableDirections: Int?,
        overscrollDirections: Int?,
        scrollYAtDown: Int,
        currentScrollY: Int,
    ): Boolean {
        if (!shouldConfirmPull(dyFromDown, dxFromDown, deadZonePx)) return false
        if (scrollYAtDown != 0 || currentScrollY != 0) return false
        if (handledResult == null) return false
        return !isDetailVetoed(handledResult, scrollableDirections, overscrollDirections) &&
            scrollableDirections != null &&
            overscrollDirections != null
    }

    /** Downward-dominant beyond dead zone: the pull may take over the stream. */
    fun shouldConfirmPull(
        dyFromDown: Float,
        dxFromDown: Float,
        deadZonePx: Float,
        verticalIntentRatio: Float = PullRefreshConfig.VERTICAL_INTENT_RATIO,
    ): Boolean = dyFromDown > deadZonePx && dyFromDown > abs(dxFromDown) * verticalIntentRatio

    /** User reversed back past the start point: hand the stream to the engine. */
    fun shouldHandBack(dyFromDown: Float): Boolean = dyFromDown <= 0f

    /** Horizontal-dominant or upward start: the page keeps this gesture. */
    fun isPageOwnedStart(
        dyFromDown: Float,
        dxFromDown: Float,
        touchSlopPx: Float,
        verticalIntentRatio: Float = PullRefreshConfig.VERTICAL_INTENT_RATIO,
    ): Boolean =
        dyFromDown < -touchSlopPx ||
            (abs(dxFromDown) > touchSlopPx &&
                abs(dxFromDown) * verticalIntentRatio >= dyFromDown.coerceAtLeast(0f))
}
