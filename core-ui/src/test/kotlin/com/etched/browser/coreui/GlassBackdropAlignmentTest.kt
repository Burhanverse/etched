// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.computeSnapshotLayerGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBackdropAlignmentTest {
    @Test
    fun croppedBottomPillControlsAlignAcrossFullStripWidth() {
        val rootW = 1080f
        val rootH = 2400f
        val stripH = rootH * 0.16f // 384px, stripTop = 2016px

        val leftBtn = computeSnapshotLayerGeometry(
            isCroppedBackdrop = true,
            posInRootX = 36f,
            posInRootY = 2200f,
            selfWidthPx = 144f,
            selfHeightPx = 144f,
            rootWidthPx = rootW,
            rootHeightPx = rootH,
            statusTopPx = 90f,
        )
        assertEquals(rootW, leftBtn.widthPx, 0.1f)
        assertEquals(stripH, leftBtn.heightPx, 0.1f)
        assertEquals(-36f, leftBtn.translationXPx, 0.1f)
        assertEquals(-(2200f - 2016f), leftBtn.translationYPx, 0.1f)

        val rightBtn = computeSnapshotLayerGeometry(
            isCroppedBackdrop = true,
            posInRootX = 900f,
            posInRootY = 2200f,
            selfWidthPx = 144f,
            selfHeightPx = 144f,
            rootWidthPx = rootW,
            rootHeightPx = rootH,
            statusTopPx = 90f,
        )
        assertEquals(-900f, rightBtn.translationXPx, 0.1f)
        assertTrue(rightBtn.translationXPx + rightBtn.widthPx >= 144f)
    }

    @Test
    fun croppedTopToolbarAndFullScreenAlignCleanly() {
        val topBar = computeSnapshotLayerGeometry(
            isCroppedBackdrop = true,
            posInRootX = 36f,
            posInRootY = 110f,
            selfWidthPx = 800f,
            selfHeightPx = 144f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
            statusTopPx = 90f,
        )
        assertEquals(-36f, topBar.translationXPx, 0.1f)
        assertEquals(-110f, topBar.translationYPx, 0.1f)

        val sheet = computeSnapshotLayerGeometry(
            isCroppedBackdrop = false,
            posInRootX = 0f,
            posInRootY = 1200f,
            selfWidthPx = 1080f,
            selfHeightPx = 1100f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
            statusTopPx = 90f,
        )
        assertEquals(1080f, sheet.widthPx, 0.1f)
        assertEquals(2310f, sheet.heightPx, 0.1f)
        assertEquals(-(1200f - 90f), sheet.translationYPx, 0.1f)
    }
}
