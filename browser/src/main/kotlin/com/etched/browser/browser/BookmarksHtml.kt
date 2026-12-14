// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BookmarkRecord

/**
 * Netscape bookmark file format (bookmarks.html), the format Firefox, Chrome and
 * Safari import and export. Folders are flat (one level), matching [BookmarkRecord.folder].
 */
object BookmarksHtml {

    fun export(bookmarks: List<BookmarkRecord>): String = buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        bookmarks.groupBy { it.folder.trim() }.toSortedMap().forEach { (folder, items) ->
            val indent = if (folder.isEmpty()) "    " else "        "
            if (folder.isNotEmpty()) append("    <DT><H3>").append(escape(folder)).append("</H3>\n    <DL><p>\n")
            items.forEach { b ->
                append(indent).append("<DT><A HREF=\"").append(escape(b.url)).append("\" ADD_DATE=\"")
                    .append(b.createdAtEpochMs / 1000).append("\">").append(escape(b.title)).append("</A>\n")
            }
            if (folder.isNotEmpty()) append("    </DL><p>\n")
        }
        append("</DL><p>\n")
    }

    private val token = Regex(
        "<H3[^>]*>(.*?)</H3>|<A\\s[^>]*?HREF=\"([^\"]*)\"([^>]*)>(.*?)</A>|</DL>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val addDate = Regex("ADD_DATE=\"(\\d+)\"", RegexOption.IGNORE_CASE)

    /**
     * Parses http(s) links. Nested folders are flattened to their innermost name
     * (top-level browser roots such as "Bookmarks bar" count as folders too).
     */
    fun parse(html: String): List<BookmarkRecord> {
        val folders = ArrayDeque<String>()
        val out = ArrayList<BookmarkRecord>()
        token.findAll(html).forEach { m ->
            when {
                m.value.startsWith("<H3", ignoreCase = true) -> folders.addLast(unescape(m.groupValues[1]).trim())
                m.value.equals("</DL>", ignoreCase = true) -> folders.removeLastOrNull()
                else -> {
                    val url = unescape(m.groupValues[2]).trim()
                    if (!url.startsWith("http://") && !url.startsWith("https://")) return@forEach
                    val secs = addDate.find(m.groupValues[3])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    out.add(
                        BookmarkRecord(
                            url = url,
                            title = unescape(m.groupValues[4].replace(Regex("<[^>]+>"), "")).trim().ifEmpty { url },
                            createdAtEpochMs = secs * 1000,
                            folder = folders.lastOrNull().orEmpty(),
                        ),
                    )
                }
            }
        }
        return out.distinctBy { it.url }
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun unescape(s: String) =
        s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}
