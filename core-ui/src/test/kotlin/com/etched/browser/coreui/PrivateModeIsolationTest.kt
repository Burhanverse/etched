// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.browser.ProfileTabRules
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateModeIsolationTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    private fun read(rel: String): String = File(repoRoot(), rel).readText()

    @Test
    fun `initial private filter matches selected tab privacy`() {
        val normal = TabRecord("n1", "https://example.com", "N", 1L, isPrivate = false, profileId = DEFAULT_PROFILE_ID)
        val priv = TabRecord("p1", "https://private.example", "P", 2L, isPrivate = true, profileId = DEFAULT_PROFILE_ID)
        val tabs = listOf(normal, priv)

        assertTrue(ProfileTabRules.initialPrivateFilter(tabs, "p1"))
        assertFalse(ProfileTabRules.initialPrivateFilter(tabs, "n1"))
        assertFalse(ProfileTabRules.initialPrivateFilter(tabs, "missing"))
        assertFalse(ProfileTabRules.initialPrivateFilter(tabs, null))
    }

    @Test
    fun `tab switcher initializes private filter from active tab and avoids stale pointerInput list`() {
        val src = read("core-ui/src/main/kotlin/com/etched/browser/coreui/screens/TabSwitcherScreen.kt")
        assertFalse(
            "privateFilter must not initialize hardcoded to false",
            src.contains("var privateFilter by remember { mutableStateOf(false) }"),
        )
        assertTrue(
            "privateFilter must derive initial state via ProfileTabRules.initialPrivateFilter",
            src.contains("ProfileTabRules.initialPrivateFilter(tabs, selectedTabId)"),
        )
        assertFalse(
            "Cover carousel pointerInput must not key on filtered.size (stale list across same-size mode switches)",
            Regex("""\.pointerInput\(\s*filtered\.size""").containsMatchIn(src),
        )
        assertTrue(
            "Cover carousel must track currentFiltered via rememberUpdatedState",
            src.contains("rememberUpdatedState(filtered)"),
        )
        assertFalse(
            "Overflow menu must not expose normal Recently Closed / Archive inside private mode",
            src.contains(
                """items = buildList {
                add(
                    EtchedMenuOption("recently_closed"""",
            ),
        )
        assertEquals(
            "Tab count helper counts private and normal tabs separately",
            1,
            ProfileTabRules.visibleTabs(
                listOf(
                    TabRecord("n1", "https://a.example", "A", 1L, isPrivate = false),
                    TabRecord("p1", "https://b.example", "B", 2L, isPrivate = true),
                ),
                DEFAULT_PROFILE_ID,
                isPrivate = true,
            ).size,
        )
    }
}
