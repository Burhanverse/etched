// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The window must never pan for the keyboard: every activity declares
 * adjustNothing and IME insets are handled by the app (single inset
 * owner). adjustPan/adjustUnspecified/absent all let the system
 * translate the window, shifting the page and every overlay.
 */
class WindowPanGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun everyActivityDisablesSystemWindowPanning() {
        val manifest = File(repoRoot(), "app/src/main/AndroidManifest.xml").readText()
        val activities = Regex("""<activity\b[^>]*>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest).map { it.value }.toList()
        assertTrue("expected at least one activity", activities.isNotEmpty())
        for (activity in activities) {
            assertTrue(
                "activity must declare adjustNothing: $activity",
                activity.contains("android:windowSoftInputMode=\"adjustNothing\""),
            )
            assertFalse(activity.contains("adjustPan"))
            assertFalse(activity.contains("adjustUnspecified"))
            assertFalse(activity.contains("adjustResize"))
        }
    }
}
