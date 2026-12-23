// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import kotlin.math.roundToInt

data class AnchoredRectPx(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class AnchoredMenuPlacement(
    val xPx: Int,
    val yPx: Int,
    val maxHeightPx: Int,
    val openedAbove: Boolean,
    val pivotXFraction: Float,
    val pivotYFraction: Float,
)

/**
 * Pure-Kotlin placement calculator for anchored frosted drop-down menus:
 * opens below or above the anchor, flips when space is insufficient, and clamps within the safe
 * viewport margins (RTL-aware horizontal alignment).
 */
object AnchoredMenuGeometry {
    fun computePlacement(
        anchor: AnchoredRectPx,
        menuWidthPx: Float,
        estimatedMenuHeightPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        preferAbove: Boolean,
        alignEndOfAnchor: Boolean,
        isRtl: Boolean,
        marginPx: Float,
        gapPx: Float,
        topInsetPx: Float,
        bottomInsetPx: Float,
        maxCapHeightPx: Float,
    ): AnchoredMenuPlacement {
        val safeTop = topInsetPx + marginPx
        val safeBottom = (viewportHeightPx - bottomInsetPx - marginPx).coerceAtLeast(safeTop + 1f)
        val safeLeft = marginPx
        val safeRight = (viewportWidthPx - marginPx).coerceAtLeast(safeLeft + 1f)

        val spaceBelow = (safeBottom - (anchor.bottom + gapPx)).coerceAtLeast(0f)
        val spaceAbove = ((anchor.top - gapPx) - safeTop).coerceAtLeast(0f)

        val openAbove = if (preferAbove) {
            spaceAbove >= estimatedMenuHeightPx || spaceAbove >= spaceBelow
        } else {
            !(spaceBelow >= estimatedMenuHeightPx || spaceBelow >= spaceAbove)
        }

        val availableHeight = (if (openAbove) spaceAbove else spaceBelow)
            .coerceAtMost(maxCapHeightPx)
            .coerceAtLeast(96f.coerceAtMost(safeBottom - safeTop))
        val effectiveHeight = estimatedMenuHeightPx.coerceAtMost(availableHeight)

        val rawY = if (openAbove) {
            anchor.top - gapPx - effectiveHeight
        } else {
            anchor.bottom + gapPx
        }
        val maxY = (safeBottom - effectiveHeight).coerceAtLeast(safeTop)
        val clampedY = rawY.coerceIn(safeTop, maxY)

        val effectiveAlignEnd = if (isRtl) !alignEndOfAnchor else alignEndOfAnchor
        val rawX = if (effectiveAlignEnd) anchor.right - menuWidthPx else anchor.left
        val maxX = (safeRight - menuWidthPx).coerceAtLeast(safeLeft)
        val clampedX = rawX.coerceIn(safeLeft, maxX)

        val anchorCenterX = (anchor.left + anchor.right) * 0.5f
        val pivotX = if (menuWidthPx > 0f) {
            ((anchorCenterX - clampedX) / menuWidthPx).coerceIn(0.08f, 0.92f)
        } else {
            0.5f
        }
        val pivotY = if (openAbove) 1f else 0f

        return AnchoredMenuPlacement(
            xPx = clampedX.roundToInt(),
            yPx = clampedY.roundToInt(),
            maxHeightPx = availableHeight.roundToInt(),
            openedAbove = openAbove,
            pivotXFraction = pivotX,
            pivotYFraction = pivotY,
        )
    }
}
