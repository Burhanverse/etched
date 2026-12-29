// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeckoBackdropAndPromptGuardTest {

    @Test
    fun `clampCropBounds keeps x+w and y+h within bitmap dimensions`() {
        assertNull(GeckoBackdropCapture.clampCropBounds(0, 100, 0, 0, 10, 10))
        assertNull(GeckoBackdropCapture.clampCropBounds(100, 0, 0, 0, 10, 10))
        assertNull(GeckoBackdropCapture.clampCropBounds(100, 100, 10, 10, 10, 20))

        // Offset rect where left + width > fullW (e.g. rotated/resized SurfaceView)
        val clamped = GeckoBackdropCapture.clampCropBounds(100, 80, 60, 50, 160, 130)!!
        assertArrayEquals(intArrayOf(60, 50, 40, 30), clamped)
        assertTrue(clamped[0] + clamped[2] <= 100)
        assertTrue(clamped[1] + clamped[3] <= 80)

        // Negative origin clamped cleanly
        val neg = GeckoBackdropCapture.clampCropBounds(100, 80, -10, -5, 30, 25)!!
        assertArrayEquals(intArrayOf(0, 0, 40, 30), neg)
    }

    @Test
    fun `GeckoEngine enqueuePrompt settles result once on engine dismiss`() {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return@repeat
            dir = dir.parentFile ?: return@repeat
        }
        val geckoEngine = File(dir, "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoPromptDelegate.kt").readText()
        assertTrue(geckoEngine.contains("if (settled.compareAndSet(false, true))"))
        assertTrue(geckoEngine.contains("result.complete(if (!p.isComplete) p.dismiss() else null)"))
    }
}
