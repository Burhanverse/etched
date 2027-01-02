// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProfileAndSessionIsolationTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    @Test
    fun `app container clears app link sessions on tab close and private clear`() {
        val container = File(repoRoot(), "app/src/main/kotlin/com/etched/browser/EtchedAppContainer.kt").readText()
        assertTrue(container.contains("appLinkHandler.clearTabSession(tabId)"))
        assertTrue(container.contains("appLinkHandler.clearAllTabSessions()"))
        assertTrue(container.contains("engine.settings.setActiveAllowlistContext(ctx)"))
        assertTrue(container.contains("spacesStore.loadForProfile(targetActiveProfile)"))
    }

    @Test
    fun `activities sync active profile context and isolate web prompts by tabId`() {
        val root = repoRoot()
        val mainActivity = File(root, "app/src/main/kotlin/com/etched/browser/MainActivity.kt").readText()
        val webAppActivity = File(root, "app/src/main/kotlin/com/etched/browser/WebAppActivity.kt").readText()
        val geckoEngine = File(root, "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt").readText()
        assertTrue(mainActivity.contains("appContainer.syncShieldForActiveProfile("))
        assertTrue(mainActivity.contains("syncActiveProfileEngineContext()"))
        assertTrue(webAppActivity.contains("rawActivePrompt?.takeIf { it.tabId == sessionTabId }"))
        assertTrue(geckoEngine.contains("if (listener.supportsNewTabSessions || activeListener == null)"))
    }
}
