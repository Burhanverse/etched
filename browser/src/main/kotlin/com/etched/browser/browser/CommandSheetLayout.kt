// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-Kotlin registry and persisted paged layout model for `CommandSheet`.
 *
 * Invariants:
 * - Fixed 4 columns x 2 rows = 8 tiles per page, max 4 pages.
 * - `settings` is pinned/protected and can never be removed or lost.
 * - Unknown IDs in stored JSON are ignored safely.
 * - Newly introduced tile IDs appear in [availableIds] without rearranging the user's layout.
 */
data class CommandSheetLayout(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val pages: List<List<String>> = DEFAULT_PAGES,
) {
    /** Tiles known to the registry that are not currently placed on any page. */
    fun availableIds(knownIds: List<String> = ALL_KNOWN_IDS): List<String> {
        val placed = pages.flatten().toSet()
        return knownIds.filter { it !in placed }
    }

    /** Moves [tileId] from its current page/index to [targetPage]/[targetIndex] (clamped). */
    fun moveTile(tileId: String, targetPage: Int, targetIndex: Int): CommandSheetLayout {
        if (tileId !in ALL_KNOWN_IDS) return this
        val mutable = pages.map { it.toMutableList() }.toMutableList()
        if (mutable.isEmpty()) return defaultLayout()

        val safeTargetPage = targetPage.coerceIn(0, mutable.lastIndex)
        var removedFromPage = -1
        for (i in mutable.indices) {
            if (mutable[i].remove(tileId)) {
                removedFromPage = i
                break
            }
        }
        if (removedFromPage == -1) return this

        val dst = mutable[safeTargetPage]
        if (dst.size >= TILES_PER_PAGE && safeTargetPage != removedFromPage) {
            // Swap the last tile of destination back to the source page to keep pages full & clean.
            val displaced = dst.removeAt(dst.lastIndex)
            mutable[removedFromPage].add(displaced)
        }
        val insertIdx = targetIndex.coerceIn(0, dst.size)
        dst.add(insertIdx, tileId)
        return copy(pages = mutable.map { it.toList() })
    }

    /** Shifts [tileId] one step left (-1) or right (+1), crossing page boundaries cleanly. */
    fun shiftTile(tileId: String, delta: Int): CommandSheetLayout {
        if (delta == 0) return this
        val loc = locate(tileId) ?: return this
        val (p, idx) = loc
        return if (delta < 0) {
            if (idx > 0) {
                moveTile(tileId, p, idx - 1)
            } else if (p > 0) {
                moveTile(tileId, p - 1, (pages[p - 1].size - 1).coerceAtLeast(0))
            } else {
                this
            }
        } else {
            if (idx < pages[p].lastIndex) {
                moveTile(tileId, p, idx + 1)
            } else if (p < pages.lastIndex) {
                moveTile(tileId, p + 1, 0)
            } else {
                this
            }
        }
    }

    /** Removes [tileId] into Available. Protected tiles (e.g. `settings`) cannot be removed. */
    fun removeTile(tileId: String): CommandSheetLayout {
        if (tileId in PROTECTED_IDS) return this
        val nextPages = pages.map { page -> page.filterNot { it == tileId } }
        return copy(pages = nextPages)
    }

    /** Adds [tileId] from Available onto [preferredPage] (or the first page with room, or a new page up to [MAX_PAGES]). */
    fun addTile(tileId: String, preferredPage: Int = 0): CommandSheetLayout {
        if (tileId !in ALL_KNOWN_IDS) return this
        if (pages.any { tileId in it }) return this
        val mutable = pages.map { it.toMutableList() }.toMutableList()
        val start = preferredPage.coerceIn(0, (mutable.size - 1).coerceAtLeast(0))
        if (mutable.isEmpty()) {
            return copy(pages = listOf(listOf(tileId)))
        }
        if (mutable[start].size < TILES_PER_PAGE) {
            mutable[start].add(tileId)
            return copy(pages = mutable.map { it.toList() })
        }
        for (i in mutable.indices) {
            if (mutable[i].size < TILES_PER_PAGE) {
                mutable[i].add(tileId)
                return copy(pages = mutable.map { it.toList() })
            }
        }
        if (mutable.size < MAX_PAGES) {
            mutable.add(mutableListOf(tileId))
            return copy(pages = mutable.map { it.toList() })
        }
        return this
    }

    /** Adds an empty page up to [MAX_PAGES]. */
    fun addPage(): CommandSheetLayout {
        if (pages.size >= MAX_PAGES) return this
        return copy(pages = pages + listOf(emptyList()))
    }

    /** Deletes [pageIndex] only when it is empty and more than 1 page remains. */
    fun deleteEmptyPage(pageIndex: Int): CommandSheetLayout {
        if (pages.size <= 1 || pageIndex !in pages.indices) return this
        if (pages[pageIndex].isNotEmpty()) return this
        return copy(pages = pages.filterIndexed { i, _ -> i != pageIndex })
    }

    fun locate(tileId: String): Pair<Int, Int>? {
        pages.forEachIndexed { pi, page ->
            val ti = page.indexOf(tileId)
            if (ti >= 0) return pi to ti
        }
        return null
    }

    fun encode(): String {
        val root = JSONObject()
        root.put("v", CURRENT_SCHEMA_VERSION)
        val pagesArr = JSONArray()
        for (page in pages.take(MAX_PAGES)) {
            val arr = JSONArray()
            page.take(TILES_PER_PAGE).forEach { arr.put(it) }
            pagesArr.put(arr)
        }
        root.put("pages", pagesArr)
        return root.toString()
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val COLUMNS = 4
        const val ROWS = 2
        const val TILES_PER_PAGE = COLUMNS * ROWS
        const val MAX_PAGES = 4
        const val ID_SETTINGS = "settings"

        val PROTECTED_IDS: Set<String> = setOf(ID_SETTINGS)

        val DEFAULT_PAGES: List<List<String>> = listOf(
            listOf("find", "reopen", "bookmarks", "history", "downloads", "desktop", "translate", "settings"),
            listOf("install_app", "site_shortcut", "reader", "shortcut", "shield", "extensions", "send_device", "copy_url"),
        )

        val ALL_KNOWN_IDS: List<String> = DEFAULT_PAGES.flatten()

        fun defaultLayout(): CommandSheetLayout = CommandSheetLayout(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            pages = DEFAULT_PAGES.map { it.toList() },
        )

        /**
         * Decodes a persisted layout JSON string safely:
         * - Blank or corrupt JSON falls back to [defaultLayout].
         * - Unknown IDs and duplicates are dropped without crashing.
         * - Protected IDs (`settings`) are guaranteed to remain placed.
         * - Existing user page order is preserved; newly added IDs automatically appear in [availableIds].
         */
        fun decode(
            raw: String?,
            knownIds: Set<String> = ALL_KNOWN_IDS.toSet(),
        ): CommandSheetLayout {
            if (raw.isNullOrBlank()) return defaultLayout()
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return defaultLayout()
            val version = obj.optInt("v", -1)
            if (version < 1) return defaultLayout()
            val pagesArr = obj.optJSONArray("pages") ?: return defaultLayout()
            if (pagesArr.length() == 0) return defaultLayout()

            val seen = LinkedHashSet<String>()
            val decodedPages = ArrayList<MutableList<String>>(minOf(pagesArr.length(), MAX_PAGES))
            for (i in 0 until minOf(pagesArr.length(), MAX_PAGES)) {
                val arr = pagesArr.optJSONArray(i) ?: continue
                val page = ArrayList<String>(TILES_PER_PAGE)
                for (j in 0 until arr.length()) {
                    val id = arr.optString(j, "").trim()
                    if (id.isEmpty() || id !in knownIds || !seen.add(id)) continue
                    if (page.size < TILES_PER_PAGE) {
                        page.add(id)
                    }
                }
                decodedPages.add(page)
            }
            if (decodedPages.isEmpty()) return defaultLayout()

            // Guarantee protected tiles (Settings) can never be lost even if hand-edited or corrupted.
            for (pid in PROTECTED_IDS) {
                if (pid !in seen) {
                    val target = decodedPages.firstOrNull { it.size < TILES_PER_PAGE }
                    if (target != null) {
                        target.add(pid)
                    } else if (decodedPages.size < MAX_PAGES) {
                        decodedPages.add(mutableListOf(pid))
                    } else {
                        val lastPage = decodedPages.last()
                        if (lastPage.size >= TILES_PER_PAGE) lastPage.removeAt(lastPage.lastIndex)
                        lastPage.add(pid)
                    }
                }
            }
            return CommandSheetLayout(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                pages = decodedPages.map { it.toList() },
            )
        }
    }
}
