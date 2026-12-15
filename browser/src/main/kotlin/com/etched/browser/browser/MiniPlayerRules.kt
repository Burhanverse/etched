// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.hypot

/**
 * Pure geometry and corner-anchor snapping rules for the draggable in-app glass mini-player.
 */
object MiniPlayerRules {

    enum class Corner {
        TOP_START,
        TOP_END,
        BOTTOM_START,
        BOTTOM_END,
    }

    data class OffsetPx(
        val x: Float,
        val y: Float,
    )

    data class ViewportBounds(
        val viewportWidthPx: Float,
        val viewportHeightPx: Float,
        val miniWidthPx: Float,
        val miniHeightPx: Float,
        val topInsetPx: Float = 0f,
        val bottomInsetPx: Float = 0f,
        val marginPx: Float = 0f,
    ) {
        val minX: Float get() = marginPx.coerceAtLeast(0f)
        val maxX: Float get() = (viewportWidthPx - miniWidthPx - marginPx).coerceAtLeast(minX)
        val minY: Float get() = (topInsetPx + marginPx).coerceAtLeast(0f)
        val maxY: Float get() = (viewportHeightPx - bottomInsetPx - miniHeightPx - marginPx).coerceAtLeast(minY)
    }

    fun clampOffset(offset: OffsetPx, bounds: ViewportBounds): OffsetPx = OffsetPx(
        x = offset.x.coerceIn(bounds.minX, bounds.maxX),
        y = offset.y.coerceIn(bounds.minY, bounds.maxY),
    )

    fun anchorOffset(corner: Corner, bounds: ViewportBounds): OffsetPx = when (corner) {
        Corner.TOP_START -> OffsetPx(bounds.minX, bounds.minY)
        Corner.TOP_END -> OffsetPx(bounds.maxX, bounds.minY)
        Corner.BOTTOM_START -> OffsetPx(bounds.minX, bounds.maxY)
        Corner.BOTTOM_END -> OffsetPx(bounds.maxX, bounds.maxY)
    }

    fun nearestCorner(offset: OffsetPx, bounds: ViewportBounds): Corner {
        val clamped = clampOffset(offset, bounds)
        return Corner.entries.minByOrNull { corner ->
            val target = anchorOffset(corner, bounds)
            hypot((clamped.x - target.x).toDouble(), (clamped.y - target.y).toDouble())
        } ?: Corner.BOTTOM_END
    }

    fun snapToNearestAnchor(offset: OffsetPx, bounds: ViewportBounds): Pair<Corner, OffsetPx> {
        val corner = nearestCorner(offset, bounds)
        return corner to anchorOffset(corner, bounds)
    }
}
