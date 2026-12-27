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
        if (a == null && b == null) return initial(0)
        if (a == null) return beforeKey(b ?: return initial(0))
        if (b == null) return afterKey(a)
        if (a >= b) {
            // Degenerate bounds: extend slightly after 'a'.
            return afterKey(a)
        }
        if (b.startsWith(a)) {
            val suffix = b.substring(a.length)
            if (suffix == "0") return a
            return (a + beforeKey(suffix)).take(MAX_KEY_LEN)
        }
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[i] == b[i]) {
            i++
        }
        if (i >= limit) return appendMid(a)
        val ca = ALPHABET.indexOf(a[i]).coerceAtLeast(0)
        val cb = ALPHABET.indexOf(b[i]).coerceAtLeast(0)
        val prefix = a.substring(0, i)
        if (cb - ca > 1) {
            return (prefix + ALPHABET[(ca + cb) / 2]).take(MAX_KEY_LEN)
        }
        val tailA = a.substring(i + 1)
        val nextTail = if (tailA.isEmpty()) "V" else afterKey(tailA)
        return (prefix + a[i] + nextTail).take(MAX_KEY_LEN)
    }

    private fun beforeKey(b: String): String {
        for (j in b.indices) {
            val c = ALPHABET.indexOf(b[j]).coerceAtLeast(0)
            if (c > 0) {
                val tail = if (c > 1) ALPHABET[c / 2].toString() else "0V"
                return ("0".repeat(j) + tail).take(MAX_KEY_LEN)
            }
        }
        return if (b.length >= 2) "0".repeat(b.length / 2) else "0"
    }

    private fun afterKey(a: String): String {
        val idx = ALPHABET.indexOf(a.last()).coerceAtLeast(0)
        return if (idx + 1 < BASE - 1) {
            (a.dropLast(1) + ALPHABET[(idx + BASE) / 2]).take(MAX_KEY_LEN)
        } else {
            appendMid(a)
        }
    }

    private fun appendMid(prefix: String): String =
        if (prefix.length < MAX_KEY_LEN) "${prefix}V" else prefix

    fun compareOrdered(orderA: String, idA: String, orderB: String, idB: String): Int {
        val c = orderA.compareTo(orderB)
        return if (c != 0) c else idA.compareTo(idB)
    }
}
