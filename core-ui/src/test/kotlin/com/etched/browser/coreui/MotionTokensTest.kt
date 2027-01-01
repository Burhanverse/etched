// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.EtchedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MotionTokensTest {

    @Test
    fun taraSpringStiffnessAndPressTokensMatchSpec() {
        assertEquals(631.65f, EtchedMotion.StiffnessTilePress, 0.5f)
        assertEquals(438.65f, EtchedMotion.StiffnessSwitchSelect, 0.5f)
        assertEquals(322.27f, EtchedMotion.StiffnessFolderBody, 0.5f)
        assertEquals(1.0f, EtchedMotion.DampingFolderIcon, 0.001f)
        assertEquals(0.95f, EtchedMotion.TilePressScale, 0.001f)
        assertEquals(0.85f, EtchedMotion.TilePressAlpha, 0.001f)
    }

    @Test
    fun pressModifiersReadAnimatedValuesInDrawPhaseAndSkipOffscreenLayer() {
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: return
        val uiKit = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/components/UiKit.kt").readText()
        val pressSection = uiKit.substringAfter("fun Modifier.etchedClickable(").substringBefore("fun Modifier.etchedRipple(")
        assertFalse("Press modifiers should avoid Offscreen compositing allocation", pressSection.contains("CompositingStrategy.Offscreen"))
        assertTrue(pressSection.contains("scaleState.value"))
        assertTrue(pressSection.contains("alphaState.value"))

        val profile = File(repoRoot, "app/src/main/baseline-prof.txt")
        assertTrue("baseline-prof.txt must exist", profile.isFile)
        val txt = profile.readText()
        assertTrue(txt.contains("EtchedApp;->onCreate()V"))
        assertTrue(txt.contains("MainActivity;->onCreate(Landroid/os/Bundle;)V"))
        assertTrue(txt.contains("GeckoView;->onTouchEvent"))
    }
}
