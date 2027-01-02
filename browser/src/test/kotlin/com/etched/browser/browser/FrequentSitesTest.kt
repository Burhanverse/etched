// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.HistoryRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrequentSitesTest {

    private val now = 1_770_000_000_000L

    @Test
    fun ranksByVisitCountWithRecencyAndDeduplicatesPerSite() {
        val history = listOf(
            HistoryRecord("https://www.github.com/a", "Repo A", now - 3_600_000L, visitCount = 4),
            HistoryRecord("https://github.com/b", "Repo B", now - 60_000L, visitCount = 5),
            HistoryRecord("https://news.ycombinator.com/", "HN", now - 120_000L, visitCount = 3),
            HistoryRecord("https://old.example/", "Old", now - 90L * 86_400_000L, visitCount = 8),
        )
        val ranked = FrequentSitesRules.rankFrequentSites(history, nowMs = now)
        assertEquals(3, ranked.size)
        assertEquals("github.com", ranked[0].hostKey)
        assertEquals(9, ranked[0].visitCount)
        assertEquals("https://github.com/b", ranked[0].url)
        assertEquals("news.ycombinator.com", ranked[1].hostKey)
        assertEquals("old.example", ranked[2].hostKey)
    }

    @Test
    fun hiddenHostsExcludedWithoutDeletingHistoryAndPrivateOrLockedStayEmpty() {
        val history = listOf(
            HistoryRecord("https://www.github.com/", "GitHub", now - 1_000L, visitCount = 10),
            HistoryRecord("https://kotlinlang.org/", "Kotlin", now - 2_000L, visitCount = 4),
        )
        val visible = FrequentSitesRules.rankFrequentSites(
            history = history,
            hiddenHosts = setOf("github.com"),
            nowMs = now,
        )
        assertEquals(listOf("kotlinlang.org"), visible.map { it.hostKey })

        assertTrue(
            FrequentSitesRules.rankFrequentSites(history, isPrivateTab = true, nowMs = now).isEmpty(),
        )
        assertTrue(
            FrequentSitesRules.rankFrequentSites(history, isProfileLocked = true, nowMs = now).isEmpty(),
        )
        assertFalse(
            FrequentSitesRules.shouldShowInOmnibox(
                isPrivateTab = true,
                isProfileLocked = false,
                addressTrimmed = "",
                initialAddressTrimmed = "",
                itemCount = 2,
            ),
        )
        assertFalse(
            FrequentSitesRules.shouldShowInOmnibox(
                isPrivateTab = false,
                isProfileLocked = true,
                addressTrimmed = "",
                initialAddressTrimmed = "",
                itemCount = 2,
            ),
        )
        assertTrue(
            FrequentSitesRules.shouldShowInOmnibox(
                isPrivateTab = false,
                isProfileLocked = false,
                addressTrimmed = "",
                initialAddressTrimmed = "https://example.com",
                itemCount = 2,
            ),
        )
    }
}
