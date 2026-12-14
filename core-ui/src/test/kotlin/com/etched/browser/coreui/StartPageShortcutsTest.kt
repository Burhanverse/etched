// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.startPageShortcuts
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class StartPageShortcutsTest {
    @Test
    fun bookmarksFirstOnePerHostSkipsNonHttp() {
        val out = startPageShortcuts(
            bookmarks = listOf(BookmarkRecord("https://b.example/x", "B", 0L)),
            history = listOf(
                HistoryRecord("https://www.a.example/1", "A1", 0L),
                HistoryRecord("https://a.example/2", "A2", 0L),
                HistoryRecord("https://b.example/y", "B2", 0L),
                HistoryRecord("about:config", "C", 0L),
            ),
        )
        assertEquals(listOf("b.example", "a.example"), out.map { it.second })
    }

    @Test
    fun pinnedFirstAndRemovedHostsSkipped() {
        val out = startPageShortcuts(
            bookmarks = listOf(BookmarkRecord("https://b.example/", "B", 0L)),
            history = listOf(
                HistoryRecord("https://a.example/", "A", 0L),
                HistoryRecord("https://c.example/", "C", 0L),
            ),
            pinned = listOf("https://c.example/"),
            hiddenHosts = setOf("b.example"),
        )
        assertEquals(listOf("c.example", "a.example"), out.map { it.second })
    }
}
