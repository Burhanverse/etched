// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BookmarkRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarksHtmlTest {
    @Test
    fun exportThenParseRoundTrips() {
        val input = listOf(
            BookmarkRecord("https://a.example/?x=1&y=2", "A & \"quotes\"", 1_000_000L, ""),
            BookmarkRecord("https://b.example/", "B", 2_000_000L, "Work"),
        )
        val parsed = BookmarksHtml.parse(BookmarksHtml.export(input))
        assertEquals(input.sortedBy { it.url }, parsed.sortedBy { it.url })
    }

    @Test
    fun parsesFirefoxStyleNestingAndSkipsNonHttp() {
        val html = """
            <DL><p>
              <DT><H3 ADD_DATE="1">Bookmarks Toolbar</H3>
              <DL><p>
                <DT><A HREF="https://t.example/" ADD_DATE="5">Toolbar link</A>
                <DT><H3>News</H3>
                <DL><p><DT><A HREF="https://n.example/">News link</A></DL><p>
                <DT><A HREF="place:sort=8">Smart</A>
              </DL><p>
              <DT><A HREF="https://root.example/">Root</A>
            </DL><p>
        """.trimIndent()
        val parsed = BookmarksHtml.parse(html).associate { it.url to it.folder }
        assertEquals(
            mapOf(
                "https://t.example/" to "Bookmarks Toolbar",
                "https://n.example/" to "News",
                "https://root.example/" to "",
            ),
            parsed,
        )
    }
}
