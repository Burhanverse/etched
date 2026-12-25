// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.DownloadSort
import com.etched.browser.coreui.screens.sortDownloads
import com.etched.browser.engineapi.DownloadItem
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadsScreenTest {
    private val downloads = listOf(
        DownloadItem(id = "a", url = "https://example.org/z.png", filename = "z.png", totalBytes = 10L, createdAt = 1L),
        DownloadItem(id = "b", url = "https://example.org/a.png", filename = "a.png", totalBytes = 50L, createdAt = 2L),
        DownloadItem(id = "c", url = "https://example.org/u.png", filename = "u.png", totalBytes = -1L, createdAt = 3L),
    )

    @Test fun sortsByNameAndSizeWithUnknownSizesLast() {
        assertEquals(listOf("a", "c", "z"), sortDownloads(downloads, DownloadSort.NAME).map { it.id })
        assertEquals(listOf("b", "a", "c"), sortDownloads(downloads, DownloadSort.LARGEST).map { it.id })
    }

    @Test fun sortsOldestAndNewest() {
        assertEquals(listOf("c", "b", "a"), sortDownloads(downloads, DownloadSort.NEWEST).map { it.id })
        assertEquals(listOf("a", "b", "c"), sortDownloads(downloads, DownloadSort.OLDEST).map { it.id })
    }
}
