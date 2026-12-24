// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.engineapi.TabRuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EtchedBrowserShellContractsTest {

    @Test
    fun `visual state defaults stay safe for cold start`() {
        val visual = ShellVisualState()
        assertNull(visual.paletteOverride)
        assertEquals(0, visual.themeRefreshKey)
        assertNull(visual.pageStatusBarColor)
        assertNull(visual.backdropSnapshots.overlaySnapshot)
        assertNull(visual.backdropSnapshots.pillBackdropSnapshot)
        assertEquals(GlassBlurState.READY, visual.pillBackdropState)
        assertTrue(visual.glassDebugLines.isEmpty())
        assertNull(visual.safeModeNotice)
    }

    @Test
    fun `media and prompts state defaults keep overlays inactive`() {
        val state = ShellMediaAndPromptsState()
        assertNull(state.mediaState)
        assertTrue(state.castRoutes.isEmpty())
        assertFalse(state.isInPipMode)
        assertFalse(state.isInAppPip)
        assertNull(state.activeLinkPeek)
        assertEquals("peek", state.peekState.tabId)
        assertNull(state.pendingDownloadConfirm)
        assertNull(state.duplicateDownloadPrompt)
        assertEquals(0, state.openDownloadsNonce)
        assertEquals(0, state.openFindNonce)
        assertNull(state.activeWebPrompt)
    }

    @Test
    fun `EtchedBrowserShell parameter count stays bounded to prevent R8 register spill bugs`() {
        val shellClass = Class.forName("com.etched.browser.coreui.EtchedBrowserShellKt")
        val shellMethods = shellClass.declaredMethods.filter { it.name == "EtchedBrowserShell" }
        assertTrue("EtchedBrowserShell entry method missing", shellMethods.isNotEmpty())
        shellMethods.forEach { method ->
            assertTrue(
                "EtchedBrowserShell JVM parameter count (${method.parameterCount}) exceeded 32",
                method.parameterCount <= 32,
            )
        }
    }

    @Test
    fun `tab state captures current tab runtime state`() {
        val runtime = TabRuntimeState(tabId = "t1", url = "about:blank")
        val tabState = ShellTabState(
            tabs = emptyList(),
            selectedTabId = "t1",
            currentState = runtime,
            closedTabs = emptyList(),
            archivedTabs = emptyList(),
            undoTab = null,
            bookmarks = emptyList(),
            isBookmarked = false,
            history = emptyList(),
            downloads = emptyList(),
        )
        assertEquals("t1", tabState.selectedTabId)
        assertEquals("about:blank", tabState.currentState.url)
    }
}
