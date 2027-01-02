// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchEssentialsTest {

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
    fun matchKeyNormalizesSchemeWwwTrailingSlashAndFragment() {
        assertEquals(
            SearchEssentialsRules.matchKey("http://www.Example.COM/path/#sec"),
            SearchEssentialsRules.matchKey("https://example.com/path"),
        )
        assertNull(SearchEssentialsRules.normalizeTypedUrl("javascript:alert(1)"))
        assertEquals("https://example.com", SearchEssentialsRules.normalizeTypedUrl("example.com"))
    }
}
