// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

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
