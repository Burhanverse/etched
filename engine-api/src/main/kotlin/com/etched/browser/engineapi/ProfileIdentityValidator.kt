// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Pure-Kotlin validator for single-grapheme profile emojis.
 *
 * Implements explicit emoji sequence parsing rather than relying solely on JVM BreakIterator so
 * skin tones, ZWJ sequences, keycaps, variation selectors, and regional-indicator flags behave
 * identically across JVM unit tests and Android runtimes.
 */
object ProfileIdentityValidator {
    /** Built-in profile icon keys (ordered for the picker UI). */
    val BUILT_IN_ICON_KEYS: List<String> = listOf(
        "user",
        "briefcase",
        "home",
        "heart",
        "star",
        "book",
        "globe",
        "shield",
        "moon",
        "letter",
    )

    /** Returns trimmed [raw] if it is strictly one emoji grapheme cluster, else `""`. */
    fun sanitizeEmoji(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (isSingleEmoji(trimmed)) trimmed else ""
    }

    /** Returns true iff [input] (trimmed) is exactly one valid emoji grapheme cluster. */
    fun isSingleEmoji(input: String): Boolean {
        val s = input.trim()
        if (s.isEmpty() || s.length > 32) return false
        val cps = codePoints(s)
        if (cps.isEmpty()) return false
        val consumed = consumeEmojiCluster(cps, 0)
        return consumed == cps.size
    }

    /**
     * Extracts the last valid single emoji cluster from [newValue] when the user types/picks an
     * emoji from the system keyboard, or returns `""` if cleared or no emoji is present.
     */
    fun pickSingleEmojiFromInput(newValue: String): String {
        val trimmed = newValue.trim()
        if (trimmed.isEmpty()) return ""
        if (isSingleEmoji(trimmed)) return trimmed
        val cps = codePoints(trimmed)
        var i = 0
        var lastValid = ""
        while (i < cps.size) {
            val len = consumeEmojiCluster(cps, i)
            if (len > 0) {
                lastValid = String(cps, i, len)
                i += len
            } else {
                i++
            }
        }
        return lastValid
    }

    private fun codePoints(s: String): IntArray {
        val out = IntArray(s.codePointCount(0, s.length))
        var i = 0
        var j = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            out[j++] = cp
            i += Character.charCount(cp)
        }
        return out
    }

    /**
     * Returns number of code points consumed for one emoji grapheme cluster starting at [start],
     * or 0 if [cps][start] does not begin a valid emoji cluster.
     */
    private fun consumeEmojiCluster(cps: IntArray, start: Int): Int {
        if (start >= cps.size) return 0
        val first = cps[start]

        // Regional indicator flag pair (e.g. 🇺🇸, 🇮🇳)
        if (isRegionalIndicator(first)) {
            return if (start + 1 < cps.size && isRegionalIndicator(cps[start + 1])) 2 else 0
        }

        // Keycap sequence: [0-9#*] + optional FE0F + 20E3
        if (isKeycapBase(first)) {
            var idx = start + 1
            if (idx < cps.size && cps[idx] == 0xFE0F) idx++
            return if (idx < cps.size && cps[idx] == 0x20E3) idx - start + 1 else 0
        }

        // Standard emoji base, optionally chained via ZWJ (U+200D)
        var idx = consumeEmojiAtom(cps, start)
        if (idx == 0) return 0
        while (start + idx < cps.size && cps[start + idx] == 0x200D) {
            val next = consumeEmojiAtom(cps, start + idx + 1)
            if (next == 0) break
            idx += 1 + next
        }
        return idx
    }

    /** Consumes one emoji base + optional variation selector / skin tone / tag sequence. */
    private fun consumeEmojiAtom(cps: IntArray, start: Int): Int {
        if (start >= cps.size) return 0
        val cp = cps[start]
        if (!isEmojiBase(cp)) return 0
        var idx = start + 1

        // Subdivision flag tag sequence (e.g. England / Scotland / Wales): base + tags + E007F
        if (cp == 0x1F3F4 && idx < cps.size && isTagChar(cps[idx])) {
            while (idx < cps.size && isTagChar(cps[idx])) idx++
            if (idx < cps.size && cps[idx] == 0xE007F) return idx - start + 1
            return 0
        }

        // Text/emoji presentation selector
        if (idx < cps.size && (cps[idx] == 0xFE0F || cps[idx] == 0xFE0E)) {
            idx++
        }
        // Optional skin tone modifier (Fitzpatrick scale)
        if (idx < cps.size && isSkinTone(cps[idx])) {
            idx++
        }
        // Require FE0F or skin tone for ambiguous BMP symbols that are normally plain text?
        // Common emoji BMP chars (heart, star, sun, check, etc.) are allowed standalone here.
        return idx - start
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isSkinTone(cp: Int): Boolean = cp in 0x1F3FB..0x1F3FF

    private fun isTagChar(cp: Int): Boolean = cp in 0xE0020..0xE007E

    private fun isKeycapBase(cp: Int): Boolean =
        cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code

    private fun isEmojiBase(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF || // Emoticons, Pictographs, Symbols & Pictographs Extended-A, etc.
            cp in 0x2600..0x27BF || // Misc symbols & Dingbats (☀, ❤, ★, ✈, ☕, etc.)
            cp in 0x2300..0x23FF || // Misc technical (⌚, ⌛, ⏰, etc.)
            cp in 0x2B00..0x2BFF || // Misc arrows/stars (⭐, ⭕, etc.)
            cp in 0x2194..0x21AA ||
            cp in 0x25AA..0x25FE ||
            cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 ||
            cp == 0x2122 || cp == 0x2139 || cp == 0x24C2 || cp == 0x3030 ||
            cp == 0x303D || cp == 0x3297 || cp == 0x3299
}
