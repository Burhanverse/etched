// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LogRedactionTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    @Test
    fun `release proguard rules strip verbose debug and info logs`() {
        val rules = File(repoRoot(), "app/proguard-rules.pro").readText()
        assertTrue(rules.contains("-assumenosideeffects class android.util.Log"))
        assertTrue(rules.contains("public static int d(...)"))
        assertTrue(rules.contains("public static int i(...)"))
        assertTrue(rules.contains("public static int v(...)"))
    }

    @Test
    fun `download manager does not log raw request urls`() {
        val src = File(
            repoRoot(),
            "browser/src/main/kotlin/com/etched/browser/browser/download/DownloadManager.kt",
        ).readText()
        assertFalse(src.contains("url=\${request.url}"))
    }
}
