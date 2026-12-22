// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

/**
 * Lexicographic fractional ordering keys (base-62) for deterministic, conflict-free
 * ordering of bookmarks, folders, and shortcuts across devices.
 */
object FractionalOrderKey {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val BASE = ALPHABET.length
    private const val MAX_KEY_LEN = 128

    fun initial(index: Int): String {
        val safe = index.coerceAtLeast(0)
        // Fixed 4-char base-62 value prefixed with 'V' so keys sort cleanly before/after.
        val chars = CharArray(5)
        chars[0] = 'V'
        var n = safe
        for (i in 4 downTo 1) {
            chars[i] = ALPHABET[n % BASE]
            n /= BASE
        }
        return String(chars)
    }

    fun between(before: String?, after: String?): String {
        val a = before?.takeIf { it.isNotEmpty() }
        val b = after?.takeIf { it.isNotEmpty() }
        if (a != null && b != null && a >= b) {
            // Degenerate bounds: extend slightly after 'a'.
            return appendMid(a)
        }
        if (a == null && b == null) return initial(0)
        if (a == null) {
            val firstIdx = ALPHABET.indexOf(b!![0]).coerceAtLeast(0)
            if (firstIdx > 1) {
                return ALPHABET[firstIdx / 2].toString()
            }
            return "0" + between(null, b.drop(1).ifEmpty { null })
        }
        if (b == null) {
            val lastChar = a.last()
            val idx = ALPHABET.indexOf(lastChar).coerceAtLeast(0)
            return if (idx + 1 < BASE - 1) {
                a.dropLast(1) + ALPHABET[(idx + BASE) / 2]
            } else {
                appendMid(a)
            }
        }

        val maxLen = minOf(maxOf(a.length, b.length) + 2, MAX_KEY_LEN)
        val out = StringBuilder()
        var i = 0
        while (i < maxLen) {
            val ca = if (i < a.length) ALPHABET.indexOf(a[i]).coerceAtLeast(0) else 0
            val cb = if (i < b.length) ALPHABET.indexOf(b[i]).coerceAtLeast(0) else BASE - 1
            if (ca == cb) {
                out.append(ALPHABET[ca])
                i++
                continue
            }
            if (cb - ca > 1) {
                out.append(ALPHABET[(ca + cb) / 2])
                return out.toString()
            }
            // Adjacent digits: emit ca and continue with suffix strictly > a.substring(i+1).
            out.append(ALPHABET[ca])
            val tailA = if (i + 1 < a.length) a.substring(i + 1) else null
            out.append(between(tailA, null))
            return out.toString().take(MAX_KEY_LEN)
        }
        return appendMid(a)
    }

    private fun appendMid(prefix: String): String =
        if (prefix.length < MAX_KEY_LEN) "${prefix}V" else prefix

    fun compareOrdered(orderA: String, idA: String, orderB: String, idB: String): Int {
        val c = orderA.compareTo(orderB)
        return if (c != 0) c else idA.compareTo(idB)
    }
}
