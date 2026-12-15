// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.overlays.OverlayRegistry
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurfaceController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OverlayKitTest {

    @Test
    fun overlayRegistryHasUniqueIdsAndExistingSources() {
        val ids = OverlayRegistry.ALL.map { it.id }
        assertEquals("OverlayRegistry ids must be unique", ids.size, ids.distinct().size)

        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val coreUiRoot = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui")

        OverlayRegistry.ALL.forEach { entry ->
            assertTrue("Overlay id must not be blank", entry.id.isNotBlank())
            assertTrue("Overlay componentName must not be blank", entry.componentName.isNotBlank())
            val src = File(coreUiRoot, entry.sourceFile)
            assertTrue("Missing overlay source file ${entry.sourceFile}", src.isFile)
            val text = src.readText(Charsets.UTF_8)
            assertTrue(
                "Registered overlay ${entry.componentName} must use GlassSurface or SnapshotBlurBackdrop",
                text.contains("GlassSurface(") || text.contains("SnapshotBlurBackdrop(") || text.contains("EtchedDialog("),
            )
        }
    }

    @Test
    fun overlayKitUsesGlassBackdropStateAndNeverDrawsBelowBaseTint() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val kitFile = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/overlays/EtchedOverlayKit.kt")
        val text = kitFile.readText(Charsets.UTF_8)
        assertTrue("EtchedOverlayKit must host overlays via GlassSurface", text.contains("GlassSurface("))

        val ctrl = GlassSurfaceController("overlay")
        val spec = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.72f,
            nowMs = 1_000L,
            hasBitmap = false,
            bitmapRecycled = false,
        )
        assertTrue(spec.useSolidFallback)
        assertTrue(spec.effectiveAlpha >= 0.66f)
        ctrl.onCaptureRequested()
        assertEquals(GlassBlurState.PENDING, ctrl.state)
    }
}
