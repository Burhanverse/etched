// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.adaptiveSearchLogoMatrixValues
import com.etched.browser.coreui.components.searchEngineLogoRes
import com.etched.browser.coreui.screens.MOCK_H
import com.etched.browser.coreui.screens.MOCK_W
import com.etched.browser.engineapi.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnboardingDemosTest {

    @Test
    fun allBuiltInSearchEnginesHaveLocalLogosAndCustomUsesLetterTile() {
        SearchEngine.BUILT_IN.forEach { engine ->
            assertNotNull("Missing bundled logo for ${engine.id}", searchEngineLogoRes(engine.id))
        }
        assertNull(searchEngineLogoRes("custom"))
        assertNull(searchEngineLogoRes(""))
        // Low-luminance Ecosia and Startpage brighten in dark mode; Kagi adjusts in light mode.
        assertNotNull(adaptiveSearchLogoMatrixValues("ecosia", isDark = true))
        assertNotNull(adaptiveSearchLogoMatrixValues("startpage", isDark = true))
        assertNotNull(adaptiveSearchLogoMatrixValues("kagi", isDark = false))
    }

    @Test
    fun onboardingUsesSingleSharedFrameZeroOutlinesAndNoDecorativeRings() {
        assertEquals(400f, MOCK_W, 0.01f)
        assertEquals(620f, MOCK_H, 0.01f)
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: return
        val demos = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/OnboardingDemos.kt").readText()
        val flow = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/OnboardingFlow.kt").readText()

        assertFalse(demos.contains(".border("))
        assertFalse(demos.contains(".shadow("))
        assertFalse(demos.contains("WelcomeEtchedMark"))
        assertFalse(demos.contains("onboarding_aurora"))
        assertFalse(demos.contains("onboarding_cafe"))
        assertFalse(demos.contains("onboarding_bike"))
        val codeOnly = demos.lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertFalse(codeOnly.contains("tara", ignoreCase = true))

        assertTrue(demos.contains("ETCHED_MARK_PATH"))
        assertTrue(flow.contains("sharedDemoHeight"))
        assertTrue(flow.contains("OnboardingWelcomeDemo"))
        assertTrue(flow.contains("OnboardingSearchDemo"))
        assertTrue(flow.contains("OnboardingPrivacyDemo"))
        assertTrue(flow.contains("OnboardingSyncDemo"))
        assertFalse(flow.contains("OnboardingDefaultBrowserDemo"))
        assertFalse(flow.contains("OnboardingStep.DEFAULT_BROWSER"))
        assertFalse(demos.contains("OnboardingDefaultBrowserDemo"))
        assertFalse(flow.contains("OnboardingStartDemo"))
        assertFalse(flow.contains("OnboardingStep.START"))
        assertTrue(flow.contains("OnboardingPanelsDemo"))
        assertTrue(flow.contains("RecommendedExtensionsListContent"))
        assertTrue(flow.contains("\"Etched\""))
        assertFalse(flow.contains("Zero Telemetry"))
        assertFalse(flow.contains("EtchedStatusChip"))
    }
}
