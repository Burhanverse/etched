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
 * Semantics (PanZoomController docs & Mozilla InputResultDetail.canOverscrollTop,
 * verified against GV 162):
 * - SCROLLABLE_FLAG_TOP set (!= 0) means the container CAN still scroll
 *   toward the top (i.e. NOT at top). Unset (== 0) means at top.
 * - OVERSCROLL_FLAG_VERTICAL set (!= 0) means vertical overscroll is allowed
 *   (not disabled by overscroll-behavior: none/contain).
 * - INPUT_RESULT_HANDLED_CONTENT (2) means the page's own JS/content owns
 *   the touch (maps, canvases, inner scrollers). Both INPUT_RESULT_HANDLED (1)
 *   and INPUT_RESULT_UNHANDLED (0, e.g. short non-scrollable pages) allow
 *   browser PTR when at top with vertical overscroll available.
 */
object PullTouchPolicy {

    const val MODE_UNDECIDED = 0
    const val MODE_CONSUMED = 1
    const val MODE_PASSED = 2

    /**
     * Matches Mozilla's InputResultDetail.canOverscrollTop():
     * not handled by content, TOP not scrollable, vertical overscroll allowed.
     */
    fun canOverscrollTop(
        handledResult: Int,
        scrollableDirections: Int,
        overscrollDirections: Int,
    ): Boolean =
        handledResult != PanZoomController.INPUT_RESULT_HANDLED_CONTENT &&
            handledResult != PanZoomController.INPUT_RESULT_IGNORED &&
            (scrollableDirections and PanZoomController.SCROLLABLE_FLAG_TOP) == 0 &&
            (overscrollDirections and PanZoomController.OVERSCROLL_FLAG_VERTICAL) != 0

    fun pageCannotScrollUp(
        handledResult: Int,
        scrollableDirections: Int,
        overscrollDirections: Int,
    ): Boolean = canOverscrollTop(handledResult, scrollableDirections, overscrollDirections)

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
     * (page/content owns the touch, container/inner scroller can still scroll
     * up, or site opted out via overscroll-behavior).
     * Returns false while detail is null (pending) so async arrival never
     * prematurely cancels the gesture.
     */
    fun isDetailVetoed(
        handledResult: Int?,
        scrollableDirections: Int?,
        overscrollDirections: Int?,
    ): Boolean {
        if (handledResult == null) return false
        if (handledResult == PanZoomController.INPUT_RESULT_HANDLED_CONTENT ||
            handledResult == PanZoomController.INPUT_RESULT_IGNORED
        ) {
            return true
        }
        if (scrollableDirections != null &&
            (scrollableDirections and PanZoomController.SCROLLABLE_FLAG_TOP) != 0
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
     * - a non-null PanZoom detail satisfying [canOverscrollTop].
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
        if (handledResult == null || scrollableDirections == null || overscrollDirections == null) {
            return false
        }
        return canOverscrollTop(handledResult, scrollableDirections, overscrollDirections)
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
