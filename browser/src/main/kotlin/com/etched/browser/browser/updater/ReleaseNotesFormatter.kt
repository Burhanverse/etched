// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

object ReleaseNotesFormatter {
    private val MD_LINK = Regex("""\[([^\]]+)\]\([^)]+\)""")
    private val BARE_URL = Regex("""https?://\S+""")
    private val HTML_TAG = Regex("""<[^>]+>""")
    private val COMMIT_HASH = Regex("""\b[0-9a-f]{7,40}\b""")
    private val PR_REF = Regex("""\s*\(#\d+\)""")
    private val MENTION = Regex("""@[A-Za-z0-9_-]+""")
    private val FULL_CHANGELOG_LINE = Regex("""^\*\*Full Changelog\*\*:.*$""", RegexOption.IGNORE_CASE)

    fun format(rawBody: String?): String {
        if (rawBody.isNullOrBlank()) return ""
        val out = ArrayList<String>()
        var inCodeBlock = false
        for (rawLine in rawBody.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                continue
            }
            if (inCodeBlock || trimmed.isEmpty()) continue
            if (FULL_CHANGELOG_LINE.matches(trimmed)) continue

            val cleaned = cleanInline(trimmed)
            if (cleaned.isEmpty()) continue

            when {
                cleaned.startsWith("#") -> {
                    val heading = cleaned.trimStart('#').trim()
                    if (heading.isNotEmpty()) {
                        if (out.isNotEmpty()) out.add("")
                        out.add("## $heading")
                    }
                }
                cleaned.startsWith("- ") || cleaned.startsWith("* ") -> {
                    val item = cleaned.substring(2).trim()
                    if (item.isNotEmpty()) out.add("- $item")
                }
                else -> out.add(cleaned)
            }
        }
        return out.joinToString("\n").trim()
    }

    private fun cleanInline(line: String): String {
        var s = line
        s = MD_LINK.replace(s, "$1")
        s = BARE_URL.replace(s, "")
        s = HTML_TAG.replace(s, "")
        s = PR_REF.replace(s, "")
        s = COMMIT_HASH.replace(s, "")
        s = MENTION.replace(s, "")
        s = s.replace("**", "").replace("__", "").replace("`", "")
        s = s.replace(Regex("""\s{2,}"""), " ").trim()
        s = s.trimEnd(':', '-', '—', '·').trim()
        return s
    }
}
