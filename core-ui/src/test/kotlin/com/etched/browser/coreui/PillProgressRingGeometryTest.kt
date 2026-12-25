// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PillProgressRingGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PillProgressRingGeometryTest {

    @Test
    fun `segmentFraction is monotonic and completes loop on finish`() {
        val f0 = PillProgressRingGeometry.segmentFraction(0f, isFinishing = false)
        val f25 = PillProgressRingGeometry.segmentFraction(0.25f, isFinishing = false)
        val f50 = PillProgressRingGeometry.segmentFraction(0.50f, isFinishing = false)
        val f85 = PillProgressRingGeometry.segmentFraction(0.85f, isFinishing = false)
        val fDone = PillProgressRingGeometry.segmentFraction(0.50f, isFinishing = true)

        assertEquals(PillProgressRingGeometry.MIN_COMET_FRACTION, f0, 0.0001f)
        assertTrue(f25 > f0 && f50 > f25 && f85 > f50)
        assertEquals(1f, fDone, 0.0001f)
        assertEquals(1f, PillProgressRingGeometry.segmentFraction(1f, isFinishing = false), 0.0001f)
    }

    @Test
    fun `computePerimeterSegments preserves total arc length and splits wrap-around`() {
        val totalLen = 600f
        val segs = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.5f,
            revolutionFraction = 0.8f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = true,
        )
        val drawn = segs.sumOf { (it.end - it.start).toDouble() }.toFloat()
        val expected = totalLen * PillProgressRingGeometry.segmentFraction(0.5f, isFinishing = false)
        assertEquals(expected, drawn, 0.5f)
        assertTrue(segs.all { it.start >= 0f && it.end <= totalLen && it.end > it.start })
        assertEquals(2, segs.size)
    }

    @Test
    fun `rtl mirrors direction relative to ltr and reduced motion stays anchored`() {
        val totalLen = 600f
        val ltr = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.2f,
            revolutionFraction = 0.1f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = true,
        ).first()
        val rtl = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.2f,
            revolutionFraction = 0.1f,
            isFinishing = false,
            isRtl = true,
            animationsEnabled = true,
        ).first()
        val origin = PillProgressRingGeometry.topCenterOffset(240f, 48f, totalLen)
        assertTrue(ltr.start > origin)
        assertTrue(rtl.end < origin || rtl.start > origin)

        val staticA = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.4f,
            revolutionFraction = 0.1f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = false,
        )
        val staticB = PillProgressRingGeometry.computePerimeterSegments(
            totalLength = totalLen,
            width = 240f,
            height = 48f,
            progress = 0.4f,
            revolutionFraction = 0.7f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = false,
        )
        assertEquals(staticA, staticB)
    }

    @Test
    fun `docked edge mirrors ltr and rtl and handles animations off`() {
        val ltr = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0.5f,
            revolutionFraction = 0.5f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = true,
        )
        assertEquals(0f, ltr.fillStart, 0.01f)
        assertEquals(200f, ltr.fillEnd, 0.01f)

        val rtl = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0.5f,
            revolutionFraction = 0.5f,
            isFinishing = false,
            isRtl = true,
            animationsEnabled = true,
        )
        assertEquals(200f, rtl.fillStart, 0.01f)
        assertEquals(400f, rtl.fillEnd, 0.01f)

        val reduced = PillProgressRingGeometry.computeDockedEdge(
            width = 400f,
            progress = 0.6f,
            revolutionFraction = 0.3f,
            isFinishing = false,
            isRtl = false,
            animationsEnabled = false,
        )
        assertEquals(reduced.fillStart, reduced.headStart, 0.01f)
        assertEquals(reduced.fillEnd, reduced.headEnd, 0.01f)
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
