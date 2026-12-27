// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PillProgressRingGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PillProgressRingGeometryTest {

    @Test
    fun `segmentFraction follows actual load progress without minimum floor`() {
        assertEquals(0f, PillProgressRingGeometry.segmentFraction(0f, isFinishing = false), 0.0001f)
        val f25 = PillProgressRingGeometry.segmentFraction(0.25f, isFinishing = false)
        val f50 = PillProgressRingGeometry.segmentFraction(0.50f, isFinishing = false)
        val f85 = PillProgressRingGeometry.segmentFraction(0.85f, isFinishing = false)
        val fDone = PillProgressRingGeometry.segmentFraction(0.50f, isFinishing = true)

        assertEquals(0.25f, f25, 0.0001f)
        assertEquals(0.50f, f50, 0.0001f)
        assertEquals(0.85f, f85, 0.0001f)
        assertEquals(1f, fDone, 0.0001f)
        assertEquals(1f, PillProgressRingGeometry.segmentFraction(1f, isFinishing = false), 0.0001f)
    }

    @Test
    fun `computePerimeterSegments anchors at top center, grows by progress, and splits wrap-around`() {
        val totalLen = 600f
        assertTrue(
            PillProgressRingGeometry.computePerimeterSegments(
                totalLength = totalLen,
                width = 240f,
                height = 48f,
                progress = 0f,
                isFinishing = false,
                isRtl = false,
            ).isEmpty(),
        )

        val origin = PillProgressRingGeometry.topCenterOffset(240f, 48f, totalLen)
        val segs = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.90f,
            isFinishing = false,
            isRtl = false,
        )
        val drawn = segs.sumOf { (it.end - it.start).toDouble() }.toFloat()
        assertEquals(totalLen * 0.90f, drawn, 0.5f)
        assertEquals(origin, segs.first().start, 0.01f)
        assertTrue(segs.all { it.start >= 0f && it.end <= totalLen && it.end > it.start })
        assertEquals(2, segs.size)
    }

    @Test
    fun `rtl mirrors perimeter segment direction relative to ltr`() {
        val totalLen = 600f
        val origin = PillProgressRingGeometry.topCenterOffset(240f, 48f, totalLen)
        val ltr = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.1f,
            isFinishing = false,
            isRtl = false,
        ).first()
        val rtl = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.1f,
            isFinishing = false,
            isRtl = true,
        ).first()
        assertEquals(origin, ltr.start, 0.01f)
        assertEquals(origin, rtl.end, 0.01f)
    }

    @Test
    fun `docked edge draws single progress fill in ltr and rtl`() {
        val empty = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0f,
            isFinishing = false,
            isRtl = false,
        )
        assertEquals(0f, empty.fillStart, 0.01f)
        assertEquals(0f, empty.fillEnd, 0.01f)

        val ltr = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0.5f,
            isFinishing = false,
            isRtl = false,
        )
        assertEquals(0f, ltr.fillStart, 0.01f)
        assertEquals(200f, ltr.fillEnd, 0.01f)

        val rtl = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0.5f,
            isFinishing = false,
            isRtl = true,
        )
        assertEquals(200f, rtl.fillStart, 0.01f)
        assertEquals(400f, rtl.fillEnd, 0.01f)
    }

    @Test
    fun `sweepStopForTip maps clockwise ltr and mirrored rtl tips monotonically`() {
        val rightLtr = PillProgressRingGeometry.sweepStopForTip(dx = 100f, dy = 0f, progressFraction = 0.25f, isRtl = false)
        val bottomLtr = PillProgressRingGeometry.sweepStopForTip(dx = 0f, dy = 24f, progressFraction = 0.50f, isRtl = false)
        val leftLtr = PillProgressRingGeometry.sweepStopForTip(dx = -100f, dy = 0f, progressFraction = 0.75f, isRtl = false)
        assertEquals(0.25f, rightLtr, 0.01f)
        assertEquals(0.50f, bottomLtr, 0.01f)
        assertEquals(0.75f, leftLtr, 0.01f)

        val leftRtl = PillProgressRingGeometry.sweepStopForTip(dx = -100f, dy = 0f, progressFraction = 0.25f, isRtl = true)
        assertEquals(0.25f, leftRtl, 0.01f)
        assertEquals(1f, PillProgressRingGeometry.sweepStopForTip(dx = 0f, dy = -24f, progressFraction = 1f, isRtl = false), 0.001f)
    }

    @Test
    fun `floating and docked ring alphas are mutually exclusive at endpoints and crossfade`() {
        assertEquals(1f, PillProgressRingGeometry.floatingRingAlpha(0f, 1f), 0.001f)
        assertEquals(0f, PillProgressRingGeometry.dockedRingAlpha(0f, 1f), 0.001f)
        assertEquals(0f, PillProgressRingGeometry.floatingRingAlpha(1f, 1f), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.dockedRingAlpha(1f, 1f), 0.001f)
        for (step in 0..10) {
            val f = step / 10f
            val sum = PillProgressRingGeometry.floatingRingAlpha(f, 1f) +
                PillProgressRingGeometry.dockedRingAlpha(f, 1f)
            assertEquals("Alpha sum must stay 1.0 at morph=$f", 1f, sum, 0.001f)
        }
    }

    @Test
    fun `resolveIndicatorMode selects one indicator for the active bar mode`() {
        assertEquals(
            PillProgressRingGeometry.PillProgressIndicatorMode.FLOATING_RING,
            PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar = false, morphFraction = 0f),
        )
        assertEquals(
            PillProgressRingGeometry.PillProgressIndicatorMode.FLOATING_RING,
            PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar = false, morphFraction = 0.49f),
        )
        assertEquals(
            PillProgressRingGeometry.PillProgressIndicatorMode.DOCKED_EDGE,
            PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar = false, morphFraction = 0.5f),
        )
        assertEquals(
            PillProgressRingGeometry.PillProgressIndicatorMode.DOCKED_EDGE,
            PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar = false, morphFraction = 1f),
        )
        assertEquals(
            PillProgressRingGeometry.PillProgressIndicatorMode.FLOATING_RING,
            PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar = true, morphFraction = 1f),
        )
    }
}
