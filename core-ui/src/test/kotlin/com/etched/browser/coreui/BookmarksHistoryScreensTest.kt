// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.bookmarkFolders
import com.etched.browser.coreui.screens.filterBookmarks
import com.etched.browser.coreui.screens.filterHistory
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarksHistoryScreensTest {

    private val bookmarks = listOf(
        BookmarkRecord(url = "https://alpha.example/docs", title = "Alpha Docs", createdAtEpochMs = 1L, folder = "Work"),
        BookmarkRecord(url = "https://beta.example/news", title = "Beta News", createdAtEpochMs = 2L, folder = ""),
        BookmarkRecord(url = "https://gamma.example/read", title = "Gamma Article", createdAtEpochMs = 3L, folder = "Reading"),
        BookmarkRecord(url = "https://delta.example/api", title = "Delta API", createdAtEpochMs = 4L, folder = "Work"),
    )

    private val history = listOf(
        HistoryRecord(url = "https://one.example", title = "First", visitedAtEpochMs = 10L),
        HistoryRecord(url = "https://two.example", title = "Second Guide", visitedAtEpochMs = 30L),
        HistoryRecord(url = "https://three.example", title = "Third", visitedAtEpochMs = 20L),
    )

    @Test
    fun extractsSortedDistinctNonBlankBookmarkFolders() {
        assertEquals(listOf("Reading", "Work"), bookmarkFolders(bookmarks))
    }

    @Test
    fun filtersBookmarksByFolderAndQuery() {
        assertEquals(4, filterBookmarks(bookmarks, folderFilter = null, query = "").size)
        assertEquals(listOf("https://beta.example/news"), filterBookmarks(bookmarks, folderFilter = "", query = "").map { it.url })
        assertEquals(
            listOf("https://alpha.example/docs", "https://delta.example/api"),
            filterBookmarks(bookmarks, folderFilter = "Work", query = "").map { it.url },
        )
        assertEquals(
            listOf("https://delta.example/api"),
            filterBookmarks(bookmarks, folderFilter = "Work", query = "delta").map { it.url },
        )
        assertTrue(filterBookmarks(bookmarks, folderFilter = "Reading", query = "beta").isEmpty())
    }

    @Test
    fun filtersHistoryNewestFirstByTitleOrUrl() {
        assertEquals(
            listOf("https://two.example", "https://three.example", "https://one.example"),
            filterHistory(history, "").map { it.url },
        )
        assertEquals(
            listOf("https://two.example"),
            filterHistory(history, "GUIDE").map { it.url },
        )
        assertEquals(
            listOf("https://one.example"),
            filterHistory(history, "one.example").map { it.url },
        )
        assertTrue(filterHistory(history, "missing").isEmpty())
    }
}
