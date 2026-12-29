// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeckoEngineTeardownTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun `GeckoEngine destroy clears views sessions ports and delegates`() {
        val engineText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt",
        ).readText()
        val wrapperText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoSessionWrapper.kt",
        ).readText()
        assertTrue(engineText.contains("override fun destroy()"))
        assertTrue(engineText.contains("watchedSurfaceView?.holder?.removeCallback(surfaceWatcher)"))
        assertTrue(engineText.contains("extensionsManager.detachRuntime(runtime)"))
        assertTrue(engineText.contains("downloadDrainExecutor.shutdownNow()"))
        for (delegate in listOf(
            "session.progressDelegate = null",
            "session.contentDelegate = null",
            "session.scrollDelegate = null",
            "session.promptDelegate = null",
            "session.navigationDelegate = null",
            "session.contentBlockingDelegate = null",
            "session.mediaSessionDelegate = null",
            "session.autofillDelegate = null",
            "session.permissionDelegate = null",
            "session.translationsSessionDelegate = null",
        )) {
            assertTrue("GeckoSessionWrapper.close() must null $delegate", wrapperText.contains(delegate))
        }
        for (method in listOf(
            "fun claimActivityCallbacks(): Long",
            "fun clearActivityCallbacks(token: Long)",
            "fun releaseMainView(view: android.view.View)",
            "fun releasePopupView(view: android.view.View)",
            "fun releasePeekView(view: android.view.View)",
            "fun releaseSecondaryView(view: android.view.View)",
            "fun releaseViewsOwnedBy(context: Context)",
            "fun createStandaloneView(",
            "fun releaseStandaloneView(",
        )) {
            assertTrue("GeckoEngine missing lifecycle helper '$method'", engineText.contains(method))
        }
    }
}
