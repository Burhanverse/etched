// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure geometry for mapping a captured tab thumbnail onto a Cover/Grid/List card.
 *
 * Rules:
 * - Scale the thumbnail uniformly to the card width (preserving aspect ratio, never stretching).
 * - Align to the TOP-LEFT of the card `(0, 0)`.
 * - Never crop horizontally.
 * - If the scaled thumbnail is taller than the card, crop only at the bottom.
 * - If the scaled thumbnail is shorter than the card, leave the remaining bottom
 *   area uncovered so the caller fills it with the page background / surface role.
 */
object ThumbnailFit {

    data class RectF(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    data class FitResult(
        val scale: Float,
        val destRect: RectF,
        val croppedBottomPx: Float,
        val uncoveredBottomPx: Float,
        val croppedHorizontally: Boolean,
    )

    fun computeFit(
        thumbWidth: Float,
        thumbHeight: Float,
        cardWidth: Float,
        cardHeight: Float,
    ): FitResult {
        val tw = thumbWidth.coerceAtLeast(1f)
        val th = thumbHeight.coerceAtLeast(1f)
        val cw = cardWidth.coerceAtLeast(1f)
        val ch = cardHeight.coerceAtLeast(1f)

        val scale = cw / tw
        val scaledH = th * scale
        return FitResult(
            scale = scale,
            destRect = RectF(left = 0f, top = 0f, right = cw, bottom = scaledH),
            croppedBottomPx = (scaledH - ch).coerceAtLeast(0f),
            uncoveredBottomPx = (ch - scaledH).coerceAtLeast(0f),
            croppedHorizontally = false,
        )
    }
}
