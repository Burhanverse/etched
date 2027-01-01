// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pages hosted inside the right-edge panels drawer.
 */
enum class PanelsDrawerPage(val id: String, val label: String) {
    BOOKMARKS("bookmarks", "Bookmarks"),
    SPACES("spaces", "Essentials & Spaces"),
    HISTORY("history", "History"),
    DOWNLOADS("downloads", "Downloads"),
    ;

    companion object {
        fun fromId(id: String?): PanelsDrawerPage? =
            entries.firstOrNull { it.id == id }
    }
}

/**
 * Persisted ordering, visibility, and last viewed page for the panels drawer.
 * At least one page always stays visible.
 */
data class PanelsDrawerConfig(
    val order: List<PanelsDrawerPage> = PanelsDrawerPage.entries,
    val hidden: Set<PanelsDrawerPage> = emptySet(),
    val lastPage: PanelsDrawerPage = PanelsDrawerPage.SPACES,
) {
    val visiblePages: List<PanelsDrawerPage>
        get() = order.filter { it !in hidden }.ifEmpty {
            listOf(order.firstOrNull() ?: PanelsDrawerPage.SPACES)
        }

    fun resolvedInitialPage(): PanelsDrawerPage {
        val visible = visiblePages
        return if (lastPage in visible) lastPage else visible.first()
    }

    fun isVisible(page: PanelsDrawerPage): Boolean = page in visiblePages

    fun canHide(page: PanelsDrawerPage): Boolean =
        isVisible(page) && visiblePages.size > 1

    fun move(page: PanelsDrawerPage, delta: Int): PanelsDrawerConfig {
        val idx = order.indexOf(page)
        val target = idx + delta
        if (idx < 0 || target !in order.indices) return this
        val next = order.toMutableList()
        next.add(target, next.removeAt(idx))
        return copy(order = next)
    }

    fun setVisible(page: PanelsDrawerPage, visible: Boolean): PanelsDrawerConfig {
        if (visible) {
            return copy(hidden = hidden - page)
        }
        if (!canHide(page)) return this
        val nextHidden = hidden + page
        val nextVisible = order.filter { it !in nextHidden }
        val nextLast = if (lastPage in nextVisible) lastPage else nextVisible.first()
        return copy(hidden = nextHidden, lastPage = nextLast)
    }

    fun encodeOrder(): String = order.joinToString(",") { it.id }

    fun encodeHidden(): String =
        order.filter { it in hidden }.joinToString(",") { it.id }

    companion object {
        val DEFAULT_ORDER: String = PanelsDrawerPage.entries.joinToString(",") { it.id }

        fun decodeOrder(raw: String?): List<PanelsDrawerPage> {
            val seen = LinkedHashSet<PanelsDrawerPage>()
            raw.orEmpty()
                .split(',')
                .mapNotNull { PanelsDrawerPage.fromId(it.trim()) }
                .forEach { seen.add(it) }
            PanelsDrawerPage.entries.forEach { seen.add(it) }
            return seen.toList()
        }

        fun decodeHidden(raw: String?, order: List<PanelsDrawerPage>): Set<PanelsDrawerPage> {
            val hidden = raw.orEmpty()
                .split(',')
                .mapNotNull { PanelsDrawerPage.fromId(it.trim()) }
                .toMutableSet()
            if (order.all { it in hidden }) {
                hidden.remove(order.firstOrNull() ?: PanelsDrawerPage.SPACES)
            }
            return hidden
        }

        fun decode(orderRaw: String?, hiddenRaw: String?, lastPageRaw: String?): PanelsDrawerConfig {
            val order = decodeOrder(orderRaw)
            val hidden = decodeHidden(hiddenRaw, order)
            val visible = order.filter { it !in hidden }.ifEmpty { listOf(order.first()) }
            val last = PanelsDrawerPage.fromId(lastPageRaw)?.takeIf { it in visible } ?: visible.first()
            return PanelsDrawerConfig(order = order, hidden = hidden, lastPage = last)
        }

        fun isValidOrderValue(raw: String): Boolean {
            if (raw.length > 128) return false
            if (raw.isEmpty()) return true
            return raw.split(',').all { it.isNotEmpty() && PanelsDrawerPage.fromId(it.trim()) != null }
        }

        fun isValidHiddenValue(raw: String): Boolean {
            if (raw.length > 128) return false
            if (raw.isEmpty()) return true
            return raw.split(',').all { it.isNotEmpty() && PanelsDrawerPage.fromId(it.trim()) != null }
        }
    }
}
