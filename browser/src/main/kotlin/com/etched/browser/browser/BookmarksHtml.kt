// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BookmarkRecord

/**
 * Netscape bookmark file format (bookmarks.html), the format Firefox, Chrome and
 * Safari import and export. Folders are flat (one level), matching [BookmarkRecord.folder].
 */
object BookmarksHtml {

    const val MAX_IMPORT_BYTES = 10 * 1024 * 1024
    const val MAX_BOOKMARKS = 20_000
    const val MAX_TITLE_LENGTH = 256
    const val MAX_FOLDER_LENGTH = 128
    const val MAX_URL_LENGTH = 4_096

    fun readBoundedUtf8(stream: java.io.InputStream, maxBytes: Int = MAX_IMPORT_BYTES): String {
        val buf = ByteArray(8 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            require(total <= maxBytes) { "Bookmark file exceeds $maxBytes byte limit" }
            out.write(buf, 0, n)
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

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
        for (m in token.findAll(html)) {
            if (out.size >= MAX_BOOKMARKS) break
            when {
                m.value.startsWith("<H3", ignoreCase = true) -> {
                    val folderName = sanitizeText(unescape(m.groupValues[1]), MAX_FOLDER_LENGTH)
                    folders.addLast(folderName)
                }
                m.value.equals("</DL>", ignoreCase = true) -> folders.removeLastOrNull()
                else -> {
                    val url = unescape(m.groupValues[2]).trim()
                    if (url.length > MAX_URL_LENGTH || url.any { it < ' ' || it == '\u007F' }) continue
                    val lower = url.lowercase()
                    if (!lower.startsWith("http://") && !lower.startsWith("https://")) continue
                    val secs = addDate.find(m.groupValues[3])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val title = sanitizeText(
                        unescape(m.groupValues[4].replace(Regex("<[^>]+>"), "")),
                        MAX_TITLE_LENGTH,
                    ).ifEmpty { url.take(MAX_TITLE_LENGTH) }
                    out.add(
                        BookmarkRecord(
                            url = url,
                            title = title,
                            createdAtEpochMs = secs * 1000,
                            folder = folders.lastOrNull().orEmpty(),
                        ),
                    )
                }
            }
        }
        return out.distinctBy { it.url }
    }

    private fun sanitizeText(raw: String, maxLen: Int): String = buildString(minOf(raw.length, maxLen)) {
        for (ch in raw.trim()) {
            if (length >= maxLen) break
            val type = Character.getType(ch)
            if (type != Character.CONTROL.toInt() && type != Character.FORMAT.toInt()) {
                append(ch)
            }
        }
    }.trim()

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun unescape(s: String) =
        s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}
