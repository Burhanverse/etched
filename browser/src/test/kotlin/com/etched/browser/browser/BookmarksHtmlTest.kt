// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BookmarkRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BookmarksHtmlTest {

    @Test(expected = IllegalArgumentException::class)
    fun `readBoundedUtf8 rejects files exceeding max byte limit`() {
        val stream = ByteArrayInputStream(ByteArray(1024) { 'a'.code.toByte() })
        BookmarksHtml.readBoundedUtf8(stream, maxBytes = 512)
    }

    @Test
    fun `parse enforces scheme, length, and metadata sanitization`() {
        val longTitle = "A".repeat(400)
        val html = """
            <DL><p>
            <DT><H3>Work${"\u202E"}Folder</H3>
            <DL><p>
            <DT><A HREF="https://example.com/ok">$longTitle${"\u200B"}</A>
            <DT><A HREF="javascript:alert(1)">BadJS</A>
            <DT><A HREF="file:///etc/passwd">BadFile</A>
            </DL><p>
        """.trimIndent()
        val parsed = BookmarksHtml.parse(html)
        assertEquals(1, parsed.size)
        assertEquals("https://example.com/ok", parsed[0].url)
        assertEquals(BookmarksHtml.MAX_TITLE_LENGTH, parsed[0].title.length)
        assertFalse(parsed[0].title.contains("\u200B"))
        assertEquals("WorkFolder", parsed[0].folder)
    }

    @Test
    fun `chrome nested folders and attributes round trip cleanly`() {
        val chromeHtml = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">
            <TITLE>Bookmarks</TITLE>
            <H1>Bookmarks</H1>
            <DL><p>
                <DT><H3 ADD_DATE="1700000000" LAST_MODIFIED="1700000001" PERSONAL_TOOLBAR_FOLDER="true">Bookmarks bar</H3>
                <DL><p>
                    <DT><A HREF="https://news.ycombinator.com/" ADD_DATE="1700000100" ICON="data:image/png;base64,AAA">Hacker News &amp; Tech</A>
                    <DT><H3 ADD_DATE="1700000200">Work</H3>
                    <DL><p>
                        <DT><H3>Docs</H3>
                        <DL><p>
                            <DT><A HREF="https://kotlinlang.org/docs/home.html" ADD_DATE="1700000300">Kotlin Docs</A>
                        </DL><p>
                    </DL><p>
                </DL><p>
            </DL><p>
        """.trimIndent()

        val parsed = BookmarksHtml.parse(chromeHtml)
        assertEquals(2, parsed.size)
        assertEquals("Bookmarks bar", parsed[0].folder)
        assertEquals("Hacker News & Tech", parsed[0].title)
        assertEquals(1700000100_000L, parsed[0].createdAtEpochMs)
        assertEquals("Bookmarks bar/Work/Docs", parsed[1].folder)
        assertEquals("Kotlin Docs", parsed[1].title)

        val exported = BookmarksHtml.export(parsed)
        val reimported = BookmarksHtml.parse(exported)
        assertEquals(parsed, reimported)
    }

    @Test
    fun `firefox attribute order, single quotes, and duplicates handled cleanly`() {
        val firefoxHtml = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <DL><p>
                <DT><H3 ADD_DATE="1700000000">Bookmarks Menu</H3>
                <DL><p>
                    <DT><A ADD_DATE="1700000400" ICON_URI="https://mozilla.org/fav.ico" HREF='https://www.mozilla.org/' TAGS="web,privacy">Mozilla &apos;Home&apos;</A>
                    <DT><A HREF="https://www.mozilla.org/">Duplicate Mozilla</A>
                </DL><p>
                <DT><A HREF="https://etched.example/root">Root Link</A>
            </DL><p>
        """.trimIndent()

        val parsed = BookmarksHtml.parse(firefoxHtml)
        assertEquals(2, parsed.size)
        assertEquals("https://www.mozilla.org/", parsed[0].url)
        assertEquals("Mozilla 'Home'", parsed[0].title)
        assertEquals(1700000400_000L, parsed[0].createdAtEpochMs)
        assertEquals("Bookmarks Menu", parsed[0].folder)
        assertEquals("https://etched.example/root", parsed[1].url)
        assertEquals("", parsed[1].folder)

        val reimported = BookmarksHtml.parse(BookmarksHtml.export(parsed))
        assertEquals(parsed.toSet(), reimported.toSet())
    }

    @Test
    fun `large export and parse round trip 5000 bookmarks and reject malformed content`() {
        val large = (1..5_000).map { idx ->
            BookmarkRecord(
                url = "https://example.com/item/$idx",
                title = "Bookmark $idx",
                createdAtEpochMs = 1700000000_000L + idx * 1000L,
                folder = "Folder ${idx % 20}/Sub ${idx % 5}",
            )
        }
        val html = BookmarksHtml.export(large)
        val parsed = BookmarksHtml.parse(html)
        assertEquals(5_000, parsed.size)
        assertEquals(large.toSet(), parsed.toSet())

        val malformed = "not html at all \u0000 <A HREF=>broken</A> </DL></DL><H3>Unclosed"
        assertTrue(BookmarksHtml.parse(malformed).isEmpty())
    }

    @Test
    fun `parse caps total bookmarks at MAX_BOOKMARKS`() {
        val sb = StringBuilder("<DL><p>\n")
        for (i in 0..(BookmarksHtml.MAX_BOOKMARKS + 50)) {
            sb.append("<DT><A HREF=\"https://example.com/$i\">Item $i</A>\n")
        }
        sb.append("</DL><p>\n")
        val parsed = BookmarksHtml.parse(sb.toString())
        assertEquals(BookmarksHtml.MAX_BOOKMARKS, parsed.size)
    }
}
