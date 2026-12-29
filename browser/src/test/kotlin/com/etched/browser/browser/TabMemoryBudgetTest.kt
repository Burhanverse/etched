// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabMemoryBudgetTest {

    @Test
    fun `memory profile scales with device ram and low ram flag`() {
        assertEquals("compact", MemoryProfile.forDevice(lowRam = true, ramMiB = 8192L, memoryClass = 512).name)
        assertEquals("compact", MemoryProfile.forDevice(lowRam = false, ramMiB = 2048L, memoryClass = 256).name)
        assertEquals("balanced", MemoryProfile.forDevice(lowRam = false, ramMiB = 4096L, memoryClass = 256).name)
        assertEquals("large", MemoryProfile.forDevice(lowRam = false, ramMiB = 6144L, memoryClass = 512).name)
    }

    @Test
    fun `policy enforces foreground limit, background zero, and trim cooldown`() {
        var now = 1_000L
        val policy = MemoryBudgetPolicy(MemoryProfile("balanced", foreground = 4, background = 0)) { now }

        assertEquals(4, policy.limit)

        policy.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(1, policy.limit)

        now += MemoryBudgetPolicy.PRESSURE_COOLDOWN_MS + 1L
        assertEquals(4, policy.limit)

        policy.setVisible(false)
        assertEquals(0, policy.limit)

        policy.setVisible(true)
        assertEquals(4, policy.limit)
    }

    @Test
    fun `shouldClearBrowserMemory matches low and background trim levels`() {
        assertTrue(MemoryBudgetPolicy.shouldClearBrowserMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(MemoryBudgetPolicy.shouldClearBrowserMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(MemoryBudgetPolicy.shouldClearBrowserMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertFalse(MemoryBudgetPolicy.shouldClearBrowserMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
    }

    @Test
    fun `selectTabsToSuspend evicts oldest unprotected tabs only`() {
        val toSuspend = MemoryBudgetPolicy.selectTabsToSuspend(
            liveTabIds = listOf("a", "b", "c", "d", "e"),
            lastActiveByTabId = mapOf("a" to 10L, "b" to 30L, "c" to 20L, "d" to 40L, "e" to 50L),
            protectedIds = setOf("a", "e"),
            maxLive = 3,
        )
        assertEquals(listOf("c", "b"), toSuspend)
    }

    @Test
    fun `protectedForSuspension keeps active, split, private, loading, media, drain, and closing tabs`() {
        val protected = MemoryBudgetPolicy.protectedForSuspension(
            selectedTabId = "sel",
            splitSecondaryTabId = "split",
            privateTabIds = setOf("priv"),
            loadingTabIds = setOf("load"),
            mediaPlayingTabIds = setOf("media"),
            inlineDrainTabIds = setOf("drain"),
            pendingCloseTabIds = setOf("closing"),
            extraProtectedIds = setOf("extra"),
            engineProtectedTabIds = setOf("prompt", "perm", "pip"),
            popupPairTabIds = setOf("oauth_opener", "oauth_child"),
            formDataTabIds = setOf("form"),
        )
        assertEquals(
            setOf(
                "sel", "split", "priv", "load", "media", "drain", "closing", "extra",
                "prompt", "perm", "pip", "oauth_opener", "oauth_child", "form",
            ),
            protected,
        )
        val toSuspend = MemoryBudgetPolicy.selectTabsToSuspend(
            liveTabIds = listOf(
                "sel", "split", "priv", "load", "media", "drain", "closing",
                "prompt", "perm", "pip", "oauth_opener", "oauth_child", "form",
                "old", "newer",
            ),
            lastActiveByTabId = mapOf("old" to 1L, "newer" to 2L),
            protectedIds = protected,
            maxLive = 1,
        )
        assertEquals(listOf("old", "newer"), toSuspend)
    }
}
