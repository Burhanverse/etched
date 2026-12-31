// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PillProgressRingGeometry
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.SampleAccentSeed
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.TabLoadProgress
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

    @Test
    fun `theme defines icon-red comet gradient for light, dark, and amoled`() {
        val light = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = false).toEtchedColors()
        val dark = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true).toEtchedColors()
        val amoled = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true).toAmoledBlack()
            .toEtchedColors(amoledBlack = true)

        assertEquals(0xFF270707.toInt(), light.progressCometDeep.hashCode().let {
            (light.progressCometDeep.alpha * 255f).toInt() shl 24 or
                ((light.progressCometDeep.red * 255f).toInt() shl 16) or
                ((light.progressCometDeep.green * 255f).toInt() shl 8) or
                (light.progressCometDeep.blue * 255f).toInt()
        })
        assertEquals(0xFF860000.toInt(), ((light.progressCometBright.alpha * 255f).toInt() shl 24) or
            ((light.progressCometBright.red * 255f).toInt() shl 16) or
            ((light.progressCometBright.green * 255f).toInt() shl 8) or
            (light.progressCometBright.blue * 255f).toInt())

        assertEquals(0xFF7A1F22.toInt(), ((dark.progressCometDeep.alpha * 255f).toInt() shl 24) or
            ((dark.progressCometDeep.red * 255f).toInt() shl 16) or
            ((dark.progressCometDeep.green * 255f).toInt() shl 8) or
            (dark.progressCometDeep.blue * 255f).toInt())
        assertEquals(0xFFD62828.toInt(), ((dark.progressCometBright.alpha * 255f).toInt() shl 24) or
            ((dark.progressCometBright.red * 255f).toInt() shl 16) or
            ((dark.progressCometBright.green * 255f).toInt() shl 8) or
            (dark.progressCometBright.blue * 255f).toInt())

        assertEquals(0xFF8A2226.toInt(), ((amoled.progressCometDeep.alpha * 255f).toInt() shl 24) or
            ((amoled.progressCometDeep.red * 255f).toInt() shl 16) or
            ((amoled.progressCometDeep.green * 255f).toInt() shl 8) or
            (amoled.progressCometDeep.blue * 255f).toInt())
        assertEquals(0xFFE53232.toInt(), ((amoled.progressCometBright.alpha * 255f).toInt() shl 24) or
            ((amoled.progressCometBright.red * 255f).toInt() shl 16) or
            ((amoled.progressCometBright.green * 255f).toInt() shl 8) or
            (amoled.progressCometBright.blue * 255f).toInt())
    }

    @Test
    fun `comet alpha and color position fade tail to zero, peak at head, and close seamlessly at 100 percent`() {
        assertEquals(0f, PillProgressRingGeometry.cometCoreAlpha(0f, 0.5f, isFinishing = false), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.cometCoreAlpha(1f, 0.5f, isFinishing = false), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.cometCoreAlpha(0f, 1f, isFinishing = true), 0.001f)

        assertEquals(0f, PillProgressRingGeometry.cometColorPosition(0f, 0.5f, isFinishing = false), 0.001f)
        assertEquals(0.5f, PillProgressRingGeometry.cometColorPosition(0.5f, 0.5f, isFinishing = false), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.cometColorPosition(1f, 0.5f, isFinishing = false), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.cometColorPosition(0f, 1f, isFinishing = true), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.cometColorPosition(0.5f, 1f, isFinishing = true), 0.001f)
    }

    @Test
    fun `monotonicTargetProgress never moves backwards within one load generation`() {
        assertEquals(0.65f, PillProgressRingGeometry.monotonicTargetProgress(0.65f, 0.40f, isNewGeneration = false), 0.001f)
        assertEquals(0.80f, PillProgressRingGeometry.monotonicTargetProgress(0.65f, 0.80f, isNewGeneration = false), 0.001f)
        assertEquals(0.15f, PillProgressRingGeometry.monotonicTargetProgress(0.65f, 0.15f, isNewGeneration = true), 0.001f)
    }

    @Test
    fun `creepProgress starts fast, eases into slow creep, and caps at 90 percent`() {
        val c0 = PillProgressRingGeometry.creepProgress(0L)
        val c500 = PillProgressRingGeometry.creepProgress(500L)
        val c2000 = PillProgressRingGeometry.creepProgress(2_000L)
        val c60000 = PillProgressRingGeometry.creepProgress(60_000L)
        assertEquals(0.08f, c0, 0.001f)
        assertTrue(c500 > 0.20f)
        assertTrue(c2000 > c500)
        assertTrue(c60000 <= 0.90f)
    }

    @Test
    fun `loadingTargetProgress and stepSmoothProgress stay monotonic and smooth`() {
        val target = PillProgressRingGeometry.loadingTargetProgress(realProgress = 72, elapsedMs = 200L)
        assertEquals(0.72f, target, 0.001f)
        val s1 = PillProgressRingGeometry.stepSmoothProgress(0.20f, 0.72f, 0.016f)
        val s2 = PillProgressRingGeometry.stepSmoothProgress(s1, 0.72f, 0.016f)
        assertTrue(s1 > 0.20f && s2 > s1 && s2 <= 0.72f)
        assertEquals(0.72f, PillProgressRingGeometry.stepSmoothProgress(0.72f, 0.40f, 0.016f), 0.001f)
    }

    @Test
    fun `initialVisualProgress preserves live progress on tab switch and rotation`() {
        val loading = TabLoadProgress(
            phase = LoadProgressPhase.LOADING,
            progress = 64,
            generation = 3L,
            visible = true,
            startedAtMs = 1_000L,
        )
        assertEquals(0.64f, PillProgressRingGeometry.initialVisualProgress(loading, nowMs = 1_200L), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.initialVisualAlpha(loading), 0.001f)

        val cancelling = TabLoadProgress(phase = LoadProgressPhase.CANCELLING, progress = 42, generation = 3L, visible = true)
        assertEquals(0.42f, PillProgressRingGeometry.initialVisualProgress(cancelling, nowMs = 2_000L), 0.001f)
        assertEquals(1f, PillProgressRingGeometry.initialVisualAlpha(cancelling), 0.001f)

        val hiddenRestore = TabLoadProgress(
            phase = LoadProgressPhase.LOADING,
            progress = 32,
            generation = 3L,
            visible = false,
            startedAtMs = 1_000L,
        )
        assertEquals(0f, PillProgressRingGeometry.initialVisualAlpha(hiddenRestore), 0.001f)

        val idle = TabLoadProgress()
        assertEquals(0f, PillProgressRingGeometry.initialVisualProgress(idle, nowMs = 2_000L), 0.001f)
        assertEquals(0f, PillProgressRingGeometry.initialVisualAlpha(idle), 0.001f)
    }
}
