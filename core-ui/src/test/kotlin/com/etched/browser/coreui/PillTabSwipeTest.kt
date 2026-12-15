// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PillTabSwipeAction
import com.etched.browser.coreui.components.resolvePillTabSwipe
import org.junit.Assert.assertEquals
import org.junit.Test

class PillTabSwipeTest {

    @Test
    fun `swipe right selects previous tab and stops at first tab without wrapping`() {
        val tabs = listOf("t1", "t2", "t3")

        assertEquals(PillTabSwipeAction.SelectTab("t2"), resolvePillTabSwipe(tabs, "t3", -1))
        assertEquals(PillTabSwipeAction.SelectTab("t1"), resolvePillTabSwipe(tabs, "t2", -1))
        assertEquals(PillTabSwipeAction.None, resolvePillTabSwipe(tabs, "t1", -1))
    }

    @Test
    fun `swipe left advances to next tab and opens new tab past the last tab`() {
        val tabs = listOf("t1", "t2", "t3")

        assertEquals(PillTabSwipeAction.SelectTab("t2"), resolvePillTabSwipe(tabs, "t1", 1))
        assertEquals(PillTabSwipeAction.SelectTab("t3"), resolvePillTabSwipe(tabs, "t2", 1))
        assertEquals(PillTabSwipeAction.OpenNewTab, resolvePillTabSwipe(tabs, "t3", 1))
    }

    @Test
    fun `single tab and empty list handle directional swipes without wrapping`() {
        assertEquals(PillTabSwipeAction.None, resolvePillTabSwipe(listOf("only"), "only", -1))
        assertEquals(PillTabSwipeAction.OpenNewTab, resolvePillTabSwipe(listOf("only"), "only", 1))

        assertEquals(PillTabSwipeAction.None, resolvePillTabSwipe(emptyList(), null, -1))
        assertEquals(PillTabSwipeAction.OpenNewTab, resolvePillTabSwipe(emptyList(), null, 1))
        assertEquals(PillTabSwipeAction.None, resolvePillTabSwipe(listOf("a", "b"), "a", 0))
    }
}
