// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.MOCK_H
import com.etched.browser.coreui.screens.MOCK_W
import com.etched.browser.coreui.screens.OnboardingDemoFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnboardingDemosTest {

    @Test
    fun mockPhoneGeometryAndFeatureHighlightsMatchExpectedAppCapabilities() {
        assertEquals(400f, MOCK_W, 0.01f)
        assertEquals(620f, MOCK_H, 0.01f)
        assertEquals(
            listOf("Panels drawer", "Link peek", "Essentials", "Gestures"),
            OnboardingDemoFeature.entries.map { it.label },
        )
    }

    @Test
    fun demosHaveZeroTaraBrandingPhotosOrOutlinesAndPauseWhenInactive() {
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: return
        val demos = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/OnboardingDemos.kt").readText()
        assertFalse(demos.contains("onboarding_aurora"))
        assertFalse(demos.contains("onboarding_cafe"))
        assertFalse(demos.contains("onboarding_bike"))
        val codeOnly = demos.lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertFalse(codeOnly.contains("tara", ignoreCase = true))
        assertFalse(demos.contains(".border("))
        assertTrue(demos.contains("if (!active) return@LaunchedEffect"))
        assertTrue(demos.contains("if (!animationsEnabled)"))
        assertTrue(demos.contains("Bookmarks"))
        assertTrue(demos.contains("Spaces"))
        assertTrue(demos.contains("History"))
        assertTrue(demos.contains("Downloads"))
    }
}
