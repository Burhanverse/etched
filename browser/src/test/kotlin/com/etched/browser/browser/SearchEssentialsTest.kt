// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.EssentialRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEssentialsTest {

    private fun custom(id: String, url: String = "https://$id.example", title: String = id) =
        SearchEssentialItem.ofCustom(EssentialRecord(id = id, profileId = "default", url = url, title = title))

    private fun zen(id: String, url: String = "https://$id.example", title: String = id) =
        SearchEssentialItem.ofZen(tabId = id, url = url, title = title)

    @Test
    fun columnsKeepAtMostFiveAndEvenRows() {
        val expected = mapOf(
            0 to 1, 1 to 1, 4 to 4, 5 to 5,
            6 to 3, 7 to 4, 8 to 4, 9 to 5,
            10 to 5, 11 to 4, 15 to 5, 20 to 5,
        )
        for ((count, columns) in expected) {
            assertEquals("$count items", columns, SearchEssentialsRules.columnCount(count))
        }
    }

    @Test
    fun signedOutAlwaysShowsCustom() {
        assertEquals(
            SearchEssentialsSource.CUSTOM,
            SearchEssentialsRules.effectiveSource(SearchEssentialsSource.ZEN, signedIn = false),
        )
        assertEquals(
            SearchEssentialsSource.ZEN,
            SearchEssentialsRules.effectiveSource(SearchEssentialsSource.ZEN, signedIn = true),
        )
    }

    @Test
    fun signedInDefaultsToZen() {
        assertEquals(
            SearchEssentialsSource.ZEN,
            SearchEssentialsRules.effectiveSource(storedSource = null, signedIn = true),
        )
        assertEquals(
            SearchEssentialsSource.CUSTOM,
            SearchEssentialsRules.effectiveSource(storedSource = null, signedIn = false),
        )
    }

    @Test
    fun hiddenWhenDisabledPrivateLockedOrTyping() {
        assertFalse(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = false, isPrivateTab = false, isProfileLocked = false,
                addressTrimmed = "", initialAddressTrimmed = "", itemCount = 3,
            ),
        )
        assertFalse(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = true, isPrivateTab = true, isProfileLocked = false,
                addressTrimmed = "", initialAddressTrimmed = "", itemCount = 3,
            ),
        )
        assertFalse(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = true, isPrivateTab = false, isProfileLocked = true,
                addressTrimmed = "", initialAddressTrimmed = "", itemCount = 3,
            ),
        )
        assertFalse(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = true, isPrivateTab = false, isProfileLocked = false,
                addressTrimmed = "news", initialAddressTrimmed = "https://example.com", itemCount = 3,
            ),
        )
        assertTrue(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = true, isPrivateTab = false, isProfileLocked = false,
                addressTrimmed = "https://example.com", initialAddressTrimmed = "https://example.com", itemCount = 3,
            ),
        )
        assertTrue(
            SearchEssentialsRules.shouldShowInOmnibox(
                enabled = true, isPrivateTab = false, isProfileLocked = false,
                addressTrimmed = "", initialAddressTrimmed = "https://example.com", itemCount = 3,
            ),
        )
    }

    @Test
    fun resolveItemsRespectsPrivacyAndLock() {
        val c = listOf(custom("a"))
        val z = listOf(zen("z"))
        assertTrue(SearchEssentialsRules.resolveItems(false, null, true, false, false, c, z).isEmpty())
        assertTrue(SearchEssentialsRules.resolveItems(true, null, true, true, false, c, z).isEmpty())
        assertTrue(SearchEssentialsRules.resolveItems(true, null, true, false, true, c, z).isEmpty())
        assertEquals(listOf("https://z.example"), SearchEssentialsRules.resolveItems(true, null, true, false, false, c, z).map { it.url })
        assertEquals(listOf("https://a.example"), SearchEssentialsRules.resolveItems(true, null, false, false, false, c, z).map { it.url })
    }

    @Test
    fun matchKeyAndHostHandleEdgeCases() {
        val items = listOf(custom("ex", url = "https://www.example.com/", title = ""))
        assertTrue(SearchEssentialsRules.containsUrl(items, "http://example.com#top"))
        assertTrue(SearchEssentialsRules.containsUrl(items, "https://example.com"))
        assertFalse(SearchEssentialsRules.containsUrl(items, "https://example.com/other"))
        assertEquals("fonts.example.com/css?family=a|b", SearchEssentialsRules.matchKey("https://fonts.example.com/css?family=a|b"))
        assertEquals("a_b.example.com", SearchEssentialsRules.hostOf("https://user@a_b.example.com:8080/x?y#z"))
    }

    @Test
    fun tileInitialUsesTitleOrHostWithoutWww() {
        assertEquals("W", custom("1", url = "https://www.example.com", title = "wiki").initial)
        assertEquals("E", custom("2", url = "https://www.example.com", title = "").initial)
    }

    @Test
    fun normalizeTypedUrlRejectsNonWebSchemes() {
        assertEquals("https://example.com", SearchEssentialsRules.normalizeTypedUrl("example.com"))
        assertEquals("http://sub.example.org/a", SearchEssentialsRules.normalizeTypedUrl("http://sub.example.org/a"))
        assertNull(SearchEssentialsRules.normalizeTypedUrl("javascript:alert(1)"))
        assertNull(SearchEssentialsRules.normalizeTypedUrl("data:text/html,hi"))
        assertNull(SearchEssentialsRules.normalizeTypedUrl("file:///etc/passwd"))
        assertNull(SearchEssentialsRules.normalizeTypedUrl("not a url"))
    }
}
