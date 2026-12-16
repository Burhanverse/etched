// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/** A user-owned homepage shortcut. Private-tab pages can never become one. */
data class ShortcutRecord(
    val id: String,
    val title: String,
    val url: String,
    /** Optional custom tile color (ARGB); null = favicon or host-hash letter tile. */
    val colorArgb: Int? = null,
    val position: Int = 0,
    val createdAtMs: Long = 0L,
) {
    companion object {
        fun create(title: String, url: String, nowMs: Long, id: String = UUID.randomUUID().toString()): ShortcutRecord =
            ShortcutRecord(
                id = id,
                title = title.trim().ifBlank { UrlParser.displayHost(url) },
                url = url,
                position = 0,
                createdAtMs = nowMs,
            )
    }
}

object ShortcutRules {

    private val BLOCKED_SCHEMES = setOf("javascript", "data", "file", "blob", "content", "about", "intent", "vbscript")

    /**
     * Normalizes user-entered shortcut URLs: http/https only (a bare host gets
     * https://), fragment stripped, scheme/host lowercased, default port and
     * trailing slash removed for dedupe stability. Null when invalid/blocked.
     */
    fun normalizeUrl(raw: String): String? {
        var candidate = raw.trim()
        if (candidate.isBlank() || candidate.contains('\n')) return null
        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(candidate)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            if (scheme in BLOCKED_SCHEMES) return null
            if (scheme != "http" && scheme != "https") return null
        } else {
            if (candidate.startsWith("//")) candidate = "https:$candidate"
            else candidate = "https://$candidate"
        }
        val withoutFragment = candidate.substringBefore('#')
        val schemeEnd = withoutFragment.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = withoutFragment.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return null
        val rest = withoutFragment.substring(schemeEnd + 3)
        val authority = rest.substringBefore('/').substringBefore('?')
        if (authority.isBlank() || authority.contains('@') || authority.contains(' ')) return null
        val host = authority.substringBefore(':').lowercase()
        if (host.isBlank()) return null
        val port = authority.substringAfter(':', "").toIntOrNull()
        val defaultPort = if (scheme == "https") 443 else 80
        val portPart = if (port != null && port != defaultPort) ":$port" else ""
        val pathAndQuery = rest.substring(authority.length)
        val path = pathAndQuery.substringBefore('?').trimEnd('/')
        val query = pathAndQuery.substringAfter('?', "").let { if (it.isBlank()) "" else "?$it" }
        return "$scheme://$host$portPart$path$query"
    }

    /** Dedupes by normalized URL, keeping the first (highest precedence) entry. */
    fun dedupe(items: List<ShortcutRecord>): List<ShortcutRecord> {
        val seen = mutableSetOf<String>()
        return items.filter { seen.add(normalizeUrl(it.url) ?: it.url.lowercase()) }
    }

    fun containsUrl(items: List<ShortcutRecord>, url: String): Boolean {
        val target = normalizeUrl(url) ?: return false
        return items.any { normalizeUrl(it.url) == target }
    }

    /** Moves the shortcut at [fromIndex] to [toIndex], renumbering positions from 0. */
    fun reorder(items: List<ShortcutRecord>, fromIndex: Int, toIndex: Int): List<ShortcutRecord> {
        if (items.isEmpty() || fromIndex !in items.indices) return items
        val target = toIndex.coerceIn(items.indices)
        if (target == fromIndex) return renumber(items)
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(target, moved)
        return renumber(mutable)
    }

    fun renumber(items: List<ShortcutRecord>): List<ShortcutRecord> =
        items.mapIndexed { index, item -> item.copy(position = index) }

    fun sorted(items: List<ShortcutRecord>): List<ShortcutRecord> =
        items.sortedWith(compareBy<ShortcutRecord> { it.position }.thenBy { it.createdAtMs })

    /**
     * Drag-end target index for a tile dragged by ([dxDp], [dyDp]) in a grid with
     * [columns] columns and roughly square cells of [cellDp] dp.
     */
    fun dropIndex(startIndex: Int, dxDp: Float, dyDp: Float, columns: Int, cellDp: Float, count: Int): Int {
        if (cellDp <= 0f || count <= 0) return startIndex
        val colDelta = (dxDp / cellDp).roundToInt()
        val rowDelta = (dyDp / cellDp).roundToInt()
        val startCol = startIndex % columns
        val startRow = startIndex / columns
        val newCol = (startCol + colDelta).coerceIn(0, columns - 1)
        val newRow = startRow + rowDelta
        return (newRow * columns + newCol).coerceIn(0, count - 1)
    }

    /**
     * Fills remaining capacity with most-visited history URLs (frecency order as
     * given), one per host, never overriding or duplicating user shortcuts.
     * Fill entries are synthetic records with position after the user list.
     */
    fun fillWithMostVisited(
        user: List<ShortcutRecord>,
        historyUrlsInFrecencyOrder: List<String>,
        capacity: Int,
    ): List<ShortcutRecord> {
        if (capacity <= user.size) return user.take(capacity)
        val seenHosts = user.map { UrlParser.displayHost(it.url).lowercase() }.toMutableSet()
        val seenUrls = user.mapNotNull { normalizeUrl(it.url) }.toMutableSet()
        val out = user.toMutableList()
        for (raw in historyUrlsInFrecencyOrder) {
            if (out.size >= capacity) break
            val normalized = normalizeUrl(raw) ?: continue
            val host = UrlParser.displayHost(normalized).lowercase()
            if (host in seenHosts || normalized in seenUrls) continue
            seenHosts += host
            seenUrls += normalized
            out += ShortcutRecord(
                id = "fill:$normalized",
                title = host,
                url = normalized,
                position = out.size,
                createdAtMs = 0L,
            )
        }
        return out
    }

    /** First letter/digit for the fallback tile. */
    fun letterFor(title: String, url: String): String {
        val source = title.ifBlank { UrlParser.displayHost(url) }
        return source.firstOrNull { it.isLetterOrDigit() }?.uppercase()
            ?: UrlParser.displayHost(url).firstOrNull()?.uppercase()
            ?: "?"
    }

    /** Stable small index (0..modulus-1) derived from the host for tile colors. */
    fun hostColorIndex(url: String, modulus: Int): Int {
        if (modulus <= 0) return 0
        val host = UrlParser.displayHost(url).lowercase()
        return abs(host.hashCode()) % modulus
    }
}
