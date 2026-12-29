// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeckoSplitAndLifecycleGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun `split layout and shell preserve AndroidView slot identity`() {
        val splitText = File(
            repoRoot(),
            "core-ui/src/main/kotlin/com/etched/browser/coreui/components/SplitViewLayout.kt",
        ).readText()
        assertFalse(
            "SplitViewLayout must not branch Row/Column around SplitPaneBox on rotation",
            splitText.contains("if (isLandscape) {\n            Row("),
        )

        val shellText = File(
            repoRoot(),
            "core-ui/src/main/kotlin/com/etched/browser/coreui/ShellViewportAndChrome.kt",
        ).readText()
        assertTrue(
            "ShellViewportAndChrome must wrap engineContentSlot in movableContentOf",
            shellText.contains("movableContentOf { engineContentSlot() }"),
        )

        val callbacksText = File(
            repoRoot(),
            "app/src/main/kotlin/com/etched/browser/MainActivityCallbacks.kt",
        ).readText()
        assertFalse(
            "buildNavCallbacks must not construct an un-remembered secondary AndroidView",
            callbacksText.contains("engine.createSecondaryView(ctx)"),
        )
    }

    @Test
    fun `main and secondary GeckoView ownership is guarded against stale release and swap`() {
        val engineText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt",
        ).readText()
        assertTrue(engineText.contains("mainViewMountCount"))
        assertTrue(engineText.contains("if (mainViewMountCount > 0) return"))
        assertTrue(engineText.contains("secondaryGeckoView?.let { old ->"))

        val mainActivityText = File(
            repoRoot(),
            "app/src/main/kotlin/com/etched/browser/MainActivity.kt",
        ).readText()
        val swapBlock = mainActivityText.substringAfter("internal fun swapSplitPanes()").substringBefore("internal fun exitSplitView()")
        val detachSecondaryIdx = swapBlock.indexOf("tabManager.attachSplitSecondary(null)")
        val detachPrimaryIdx = swapBlock.indexOf("engine.detachSession()")
        val selectIdx = swapBlock.indexOf("tabManager.selectTab(primaryId)")
        assertTrue(detachSecondaryIdx in 0 until selectIdx)
        assertTrue(detachPrimaryIdx in 0 until selectIdx)
    }

    @Test
    fun `resume and secondary split attach restore sessions safely`() {
        val engineText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt",
        ).readText()
        val resumeBlock = engineText.substringAfter("fun onActivityResume()").substringBefore("companion object")
        assertTrue(resumeBlock.contains("val secView = secondaryGeckoView"))
        assertTrue(resumeBlock.contains("secWrapper.ensureOpen()"))
        assertTrue(resumeBlock.contains("val view = geckoView"))
        assertTrue(resumeBlock.contains("activeSession?.takeIf { !it.isClosed }"))

        val stopBlock = engineText.substringAfter("fun onActivityStop()").substringBefore("fun onActivityResume()")
        assertTrue(stopBlock.contains("val sec = secondarySession"))

        val attachSecBlock = engineText.substringAfter("override fun attachSecondarySession(")
            .substringBefore("override fun destroySecondaryView()")
        assertTrue(attachSecBlock.contains("wrapper.ensureOpen()"))
        assertTrue(attachSecBlock.contains("!wrapper.hasPaintedFirstFrame"))
    }

    @Test
    fun `closed sessions and async disk restores are guarded`() {
        val tabManagerText = File(
            repoRoot(),
            "browser/src/main/kotlin/com/etched/browser/browser/TabManager.kt",
        ).readText()
        assertTrue(tabManagerText.contains("liveSessions[rec.id] !== session"))

        val engineText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt",
        ).readText()
        val onTabClosedBlock = engineText.substringAfter("onTabClosed = { wrapper ->")
            .substringBefore("permissionHandler =")
        assertTrue(onTabClosedBlock.contains("releaseGeckoSessionFromView(geckoView)"))
        assertTrue(onTabClosedBlock.contains("secondaryGeckoView?.releaseSession()"))
    }

    @Test
    fun `reattach and resume guard against background race and reopen failures`() {
        val engineText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt",
        ).readText()
        val resumeBlock = engineText.substringAfter("fun onActivityResume()").substringBefore("companion object")
        assertTrue(resumeBlock.contains("if (wasBackgrounded) return@post"))

        val attachBlock = engineText.substringAfter("override fun onAttachedToWindow()")
            .substringBefore("override fun onLayout(")
        assertTrue(attachBlock.contains("if (geckoView === this && session == null)"))
        assertTrue(attachBlock.contains("cur.ensureOpen()"))

        val wrapperText = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoSessionWrapper.kt",
        ).readText()
        val ensureOpenBlock = wrapperText.substringAfter("fun ensureOpen()")
            .substringBefore("private fun handleCrashOrKill()")
        assertTrue(ensureOpenBlock.contains("hasPaintedFirstFrame = false"))
        assertTrue(ensureOpenBlock.contains("runCatching {"))
    }
}
