// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EtchedWindowClassTest {

    @Test
    fun `classifies target phone, landscape, foldable, and tablet viewports`() {
        val phone = EtchedWindowMetrics.fromDp(widthDp = 360, heightDp = 800)
        assertEquals(WindowWidthClass.COMPACT, phone.widthClass)
        assertEquals(WindowHeightClass.MEDIUM, phone.heightClass)
        assertFalse(phone.isLandscape)
        assertFalse(phone.isShortHeight)
        assertTrue(phone.isCompactPhonePortrait)

        val landscape = EtchedWindowMetrics.fromDp(widthDp = 800, heightDp = 360)
        assertEquals(WindowWidthClass.MEDIUM, landscape.widthClass)
        assertEquals(WindowHeightClass.COMPACT, landscape.heightClass)
        assertTrue(landscape.isLandscape)
        assertTrue(landscape.isShortHeight)
        assertFalse(landscape.isCompactPhonePortrait)

        val foldable = EtchedWindowMetrics.fromDp(widthDp = 673, heightDp = 841)
        assertEquals(WindowWidthClass.MEDIUM, foldable.widthClass)
        assertEquals(WindowHeightClass.MEDIUM, foldable.heightClass)
        assertFalse(foldable.isLandscape)
        assertFalse(foldable.isExpandedWidth)
        assertTrue(foldable.isMediumOrWider)

        val tablet = EtchedWindowMetrics.fromDp(widthDp = 1280, heightDp = 800)
        assertEquals(WindowWidthClass.EXPANDED, tablet.widthClass)
        assertEquals(WindowHeightClass.MEDIUM, tablet.heightClass)
        assertTrue(tablet.isLandscape)
        assertTrue(tablet.isExpandedWidth)
    }

    @Test
    fun `enforces exact width and height class boundaries`() {
        assertEquals(WindowWidthClass.COMPACT, EtchedWindowMetrics.widthClassFor(599))
        assertEquals(WindowWidthClass.MEDIUM, EtchedWindowMetrics.widthClassFor(600))
        assertEquals(WindowWidthClass.MEDIUM, EtchedWindowMetrics.widthClassFor(839))
        assertEquals(WindowWidthClass.EXPANDED, EtchedWindowMetrics.widthClassFor(840))

        assertEquals(WindowHeightClass.COMPACT, EtchedWindowMetrics.heightClassFor(479))
        assertEquals(WindowHeightClass.MEDIUM, EtchedWindowMetrics.heightClassFor(480))
        assertEquals(WindowHeightClass.MEDIUM, EtchedWindowMetrics.heightClassFor(899))
        assertEquals(WindowHeightClass.EXPANDED, EtchedWindowMetrics.heightClassFor(900))
    }

    @Test
    fun `adaptive layout helpers match target breakpoints`() {
        assertEquals(2, EtchedAdaptiveLayout.adaptiveColumns(availableWidthDp = 328))
        assertEquals(4, EtchedAdaptiveLayout.adaptiveColumns(availableWidthDp = 641))
        assertEquals(4, EtchedAdaptiveLayout.adaptiveColumns(availableWidthDp = 768))
        assertEquals(7, EtchedAdaptiveLayout.adaptiveColumns(availableWidthDp = 1248))

        assertFalse(EtchedAdaptiveLayout.desktopSiteByDefault(719))
        assertTrue(EtchedAdaptiveLayout.desktopSiteByDefault(720))
        assertFalse(EtchedAdaptiveLayout.effectiveDesktopByDefault(userSet = true, storedValue = false, smallestScreenWidthDp = 800))
        assertTrue(EtchedAdaptiveLayout.effectiveDesktopByDefault(userSet = true, storedValue = true, smallestScreenWidthDp = 360))
        assertTrue(EtchedAdaptiveLayout.effectiveDesktopByDefault(userSet = false, storedValue = false, smallestScreenWidthDp = 720))
        assertFalse(EtchedAdaptiveLayout.effectiveDesktopByDefault(userSet = false, storedValue = true, smallestScreenWidthDp = 360))

        assertEquals(640, EtchedAdaptiveLayout.maxOverlayHeightDp(windowHeightDp = 800, defaultFraction = 0.80f, isShortHeight = false))
        assertEquals(338, EtchedAdaptiveLayout.maxOverlayHeightDp(windowHeightDp = 360, defaultFraction = 0.80f, isShortHeight = true))

        assertFalse(EtchedAdaptiveLayout.shouldUseAnchoredCommandMenu(WindowWidthClass.COMPACT))
        assertFalse(EtchedAdaptiveLayout.shouldUseAnchoredCommandMenu(WindowWidthClass.MEDIUM))
        assertTrue(EtchedAdaptiveLayout.shouldUseAnchoredCommandMenu(WindowWidthClass.EXPANDED))

        assertFalse(EtchedAdaptiveLayout.shouldUseSettingsListDetail(WindowWidthClass.MEDIUM))
        assertTrue(EtchedAdaptiveLayout.shouldUseSettingsListDetail(WindowWidthClass.EXPANDED))

        assertTrue(EtchedAdaptiveLayout.shouldShowTabStrip(WindowWidthClass.EXPANDED, settingEnabled = true, hideChrome = false, isOverlayOpen = false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(WindowWidthClass.MEDIUM, settingEnabled = true, hideChrome = false, isOverlayOpen = false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(WindowWidthClass.EXPANDED, settingEnabled = false, hideChrome = false, isOverlayOpen = false))
    }

    @Test
    fun `core-ui contains no scattered screenWidthDp or screenHeightDp reads`() {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        val root = dir ?: error("Could not locate repo root")
        val uiDir = File(root, "core-ui/src/main/kotlin")
        val hits = mutableListOf<String>()
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("//") && !trimmed.startsWith("*") &&
                        (trimmed.contains("screenWidthDp") || trimmed.contains("screenHeightDp"))
                    ) {
                        hits += "${file.relativeTo(root)}:${idx + 1}: $trimmed"
                    }
                }
            }
        assertTrue("Expected zero scattered screenWidthDp/screenHeightDp reads:\n${hits.joinToString("\n")}", hits.isEmpty())
    }
}
