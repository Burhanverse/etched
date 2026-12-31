// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/** Fold posture derived from `androidx.window.layout.FoldingFeature`. */
enum class FoldPosture {
    NONE,
    FLAT,
    TABLETOP,
    BOOK,
}

/** Hinge/fold bounds in current-window dp coordinates. */
data class HingeBoundsDp(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val isVertical: Boolean,
    val isSeparating: Boolean,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/** Current foldable state for the active window. */
data class FoldableState(
    val posture: FoldPosture = FoldPosture.NONE,
    val hinge: HingeBoundsDp? = null,
)

data class PaneRectDp(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

data class SplitPaneGeometryDp(
    val primary: PaneRectDp,
    val secondary: PaneRectDp,
    val dividerCenterDp: Float,
    val dividerGapDp: Float,
    val sideBySide: Boolean,
    val hingeLocked: Boolean,
)

/** Pure foldable layout math keeping panes, video, and overlays clear of the hinge. */
object FoldableLayoutRules {

    fun resolvePosture(
        isHalfOpened: Boolean,
        isFlat: Boolean,
        isVerticalHinge: Boolean,
    ): FoldPosture = when {
        isHalfOpened && !isVerticalHinge -> FoldPosture.TABLETOP
        isHalfOpened && isVerticalHinge -> FoldPosture.BOOK
        isFlat -> FoldPosture.FLAT
        else -> FoldPosture.NONE
    }

    /**
     * Resolves split-view panes. In TABLETOP or BOOK posture with a matching hinge inside the
     * container, panes snap strictly to either side of the hinge so no content sits underneath.
     */
    fun resolveSplitPanes(
        containerWidthDp: Float,
        containerHeightDp: Float,
        defaultRatio: Float,
        defaultDividerGapDp: Float,
        foldable: FoldableState,
    ): SplitPaneGeometryDp {
        val w = containerWidthDp.coerceAtLeast(2f)
        val h = containerHeightDp.coerceAtLeast(2f)
        val hinge = foldable.hinge

        if (foldable.posture == FoldPosture.TABLETOP &&
            hinge != null &&
            !hinge.isVertical &&
            hinge.top > 0 &&
            hinge.bottom < h
        ) {
            val primaryH = hinge.top.toFloat().coerceAtLeast(1f)
            val secondaryTop = hinge.bottom.toFloat().coerceAtLeast(primaryH)
            val secondaryH = (h - secondaryTop).coerceAtLeast(1f)
            val gap = (secondaryTop - primaryH).coerceAtLeast(defaultDividerGapDp)
            val center = primaryH + (secondaryTop - primaryH) / 2f
            return SplitPaneGeometryDp(
                primary = PaneRectDp(0, 0, w.toInt(), primaryH.toInt()),
                secondary = PaneRectDp(0, secondaryTop.toInt(), w.toInt(), secondaryH.toInt()),
                dividerCenterDp = center,
                dividerGapDp = gap,
                sideBySide = false,
                hingeLocked = true,
            )
        }

        if (foldable.posture == FoldPosture.BOOK &&
            hinge != null &&
            hinge.isVertical &&
            hinge.left > 0 &&
            hinge.right < w
        ) {
            val primaryW = hinge.left.toFloat().coerceAtLeast(1f)
            val secondaryLeft = hinge.right.toFloat().coerceAtLeast(primaryW)
            val secondaryW = (w - secondaryLeft).coerceAtLeast(1f)
            val gap = (secondaryLeft - primaryW).coerceAtLeast(defaultDividerGapDp)
            val center = primaryW + (secondaryLeft - primaryW) / 2f
            return SplitPaneGeometryDp(
                primary = PaneRectDp(0, 0, primaryW.toInt(), h.toInt()),
                secondary = PaneRectDp(secondaryLeft.toInt(), 0, secondaryW.toInt(), h.toInt()),
                dividerCenterDp = center,
                dividerGapDp = gap,
                sideBySide = true,
                hingeLocked = true,
            )
        }

        val sideBySide = w > h
        val ratio = defaultRatio.coerceIn(0.2f, 0.8f)
        val usableW = (w - defaultDividerGapDp).coerceAtLeast(2f)
        val usableH = (h - defaultDividerGapDp).coerceAtLeast(2f)
        return if (sideBySide) {
            val primaryW = (usableW * ratio).coerceAtLeast(1f)
            val secondaryLeft = primaryW + defaultDividerGapDp
            val secondaryW = (usableW * (1f - ratio)).coerceAtLeast(1f)
            SplitPaneGeometryDp(
                primary = PaneRectDp(0, 0, primaryW.toInt(), h.toInt()),
                secondary = PaneRectDp(secondaryLeft.toInt(), 0, secondaryW.toInt(), h.toInt()),
                dividerCenterDp = primaryW + defaultDividerGapDp / 2f,
                dividerGapDp = defaultDividerGapDp,
                sideBySide = true,
                hingeLocked = false,
            )
        } else {
            val primaryH = (usableH * ratio).coerceAtLeast(1f)
            val secondaryTop = primaryH + defaultDividerGapDp
            val secondaryH = (usableH * (1f - ratio)).coerceAtLeast(1f)
            SplitPaneGeometryDp(
                primary = PaneRectDp(0, 0, w.toInt(), primaryH.toInt()),
                secondary = PaneRectDp(0, secondaryTop.toInt(), w.toInt(), secondaryH.toInt()),
                dividerCenterDp = primaryH + defaultDividerGapDp / 2f,
                dividerGapDp = defaultDividerGapDp,
                sideBySide = false,
                hingeLocked = false,
            )
        }
    }

    /**
     * Returns the upper-pane height in dp when video should sit above a horizontal hinge
     * in tabletop posture, or null when no tabletop adjustment applies.
     */
    fun tabletopVideoHeightDp(
        containerHeightDp: Int,
        foldable: FoldableState,
        videoActive: Boolean,
    ): Int? {
        if (!videoActive || foldable.posture != FoldPosture.TABLETOP) return null
        val hinge = foldable.hinge ?: return null
        if (hinge.isVertical) return null
        if (hinge.top <= 0 || hinge.bottom >= containerHeightDp) return null
        return hinge.top
    }

    /**
     * When a separating vertical hinge bisects the window, returns the left start padding
     * in dp so dialogs/sheets render wholly inside the unobstructed trailing pane.
     */
    fun hingeAvoidanceStartOffsetDp(
        containerWidthDp: Int,
        foldable: FoldableState,
    ): Int? {
        val hinge = foldable.hinge ?: return null
        if (!hinge.isSeparating || !hinge.isVertical) return null
        if (hinge.right <= 0 || hinge.right >= containerWidthDp) return null
        return hinge.right
    }
}
