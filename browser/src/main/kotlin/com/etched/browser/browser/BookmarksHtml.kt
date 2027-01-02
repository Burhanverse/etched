// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BookmarkRecord

/**
 * Netscape bookmark file format (bookmarks.html), the format Firefox, Chrome and
 * Safari import and export. Nested folders use `/` paths matching `bookmark_folders`.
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
            val segments = folder.split('/').map { it.trim() }.filter { it.isNotEmpty() }
            if (segments.isNotEmpty()) {
                segments.forEachIndexed { idx, seg ->
                    val pad = "    ".repeat(idx + 1)
                    append(pad).append("<DT><H3>").append(escape(seg)).append("</H3>\n")
                    append(pad).append("<DL><p>\n")
                }
            }
            val itemIndent = "    ".repeat(segments.size + 1)
            items.forEach { b ->
                append(itemIndent).append("<DT><A HREF=\"").append(escape(b.url)).append("\" ADD_DATE=\"")
                    .append(b.createdAtEpochMs / 1000).append("\">").append(escape(b.title)).append("</A>\n")
            }
            if (segments.isNotEmpty()) {
                for (idx in segments.lastIndex downTo 0) {
                    val pad = "    ".repeat(idx + 1)
                    append(pad).append("</DL><p>\n")
                }
            }
        }
        append("</DL><p>\n")
    }

    private val token = Regex(
        "<H3[^>]*>(.*?)</H3>|<DL\\b[^>]*>|</DL>|<A\\s+([^>]*)>(.*?)</A>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val hrefAttr = Regex("""\bHREF\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val addDateAttr = Regex("""\bADD_DATE\s*=\s*(?:"(\d+)"|'(\d+)')""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("<[^>]+>")

    /**
     * Parses http(s) links from Chrome/Firefox Netscape bookmark exports.
     * Nested `<H3>` + `<DL>` folders are joined with `/` (capped at [MAX_FOLDER_LENGTH]).
     */
    fun parse(html: String): List<BookmarkRecord> {
        val folderStack = ArrayDeque<String>()
        var pendingFolder: String? = null
        val out = ArrayList<BookmarkRecord>()
        for (m in token.findAll(html)) {
            if (out.size >= MAX_BOOKMARKS) break
            val raw = m.value
            when {
                raw.startsWith("<H3", ignoreCase = true) -> {
                    pendingFolder = sanitizeText(unescape(m.groupValues[1]), MAX_FOLDER_LENGTH)
                }
                raw.startsWith("<DL", ignoreCase = true) -> {
                    folderStack.addLast(pendingFolder.orEmpty())
                    pendingFolder = null
                }
                raw.equals("</DL>", ignoreCase = true) -> {
                    folderStack.removeLastOrNull()
                    pendingFolder = null
                }
                else -> {
                    val attrs = m.groupValues[2]
                    val hrefMatch = hrefAttr.find(attrs) ?: continue
                    val rawHref = hrefMatch.groupValues[1].ifEmpty { hrefMatch.groupValues[2] }
                    val url = unescape(rawHref).trim()
                    if (url.length > MAX_URL_LENGTH || url.any { it < ' ' || it == '\u007F' }) continue
                    val lower = url.lowercase()
                    if (!lower.startsWith("http://") && !lower.startsWith("https://")) continue
                    val dateMatch = addDateAttr.find(attrs)
                    val secs = (dateMatch?.groupValues?.get(1)?.ifEmpty { dateMatch.groupValues[2] })?.toLongOrNull() ?: 0L
                    val title = sanitizeText(
                        unescape(m.groupValues[3].replace(htmlTagRegex, "")),
                        MAX_TITLE_LENGTH,
                    ).ifEmpty { url.take(MAX_TITLE_LENGTH) }
                    val folderPath = folderStack
                        .filter { it.isNotEmpty() }
                        .joinToString("/")
                        .take(MAX_FOLDER_LENGTH)
                    out.add(
                        BookmarkRecord(
                            url = url,
                            title = title,
                            createdAtEpochMs = secs * 1000,
                            folder = folderPath,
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
        s.replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&amp;", "&")
}
