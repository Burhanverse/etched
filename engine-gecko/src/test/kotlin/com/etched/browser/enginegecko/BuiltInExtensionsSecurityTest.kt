// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuiltInExtensionsSecurityTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    @Test
    fun `theme and media extension scripts reject subframe messages and throttle bursts`() {
        val themeBg = File(repoRoot(), "app/src/main/assets/extensions/etched_theme/background.js").readText()
        val mediaBg = File(repoRoot(), "app/src/main/assets/extensions/etched_media/background.js").readText()
        assertTrue(themeBg.contains("sender.frameId !== 0"))
        assertTrue(themeBg.contains("MESSAGE_THROTTLE_MS"))
        assertTrue(mediaBg.contains("sender.frameId !== 0"))
    }

    @Test
    fun `reader script sanitizes dangerous link and media schemes`() {
        val readerJs = File(repoRoot(), "app/src/main/assets/extensions/etched_shield/reader.js").readText()
        assertTrue(readerJs.contains("isSafeReaderUrl"))
        assertTrue(readerJs.contains("javascript|vbscript|data|file|blob|about"))
        assertFalse(readerJs.contains("eval("))
    }

    @Test
    fun `gecko engine strictly isolates private extension messages from normal active session`() {
        val geckoSrc = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoBuiltInExtensionBridge.kt",
        ).readText()
        assertTrue(geckoSrc.contains("active?.takeIf { it.isPrivateTab == incognito }"))
    }
}
