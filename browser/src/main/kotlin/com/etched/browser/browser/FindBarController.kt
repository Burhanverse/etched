// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/** UI state of the find bar for one tab (in memory only, never persisted). */
data class FindBarUiState(
    val isOpen: Boolean = false,
    val query: String = "",
    val lastWrapped: Boolean = false,
)

/**
 * Pure per-tab find-bar state machine. The Shell owns one controller per
 * tab (in-memory map), debounces typing by ~150ms before calling the
 * engine finder, and clears engine highlights on every close path.
 */
class FindBarController {

    var uiState: FindBarUiState = FindBarUiState()
        private set

    val isOpen: Boolean get() = uiState.isOpen

    fun open(prefill: String = ""): FindBarUiState {
        uiState = uiState.copy(
            isOpen = true,
            query = if (prefill.isNotBlank()) prefill else uiState.query,
            lastWrapped = false,
        )
        return uiState
    }

    /** Closes the bar. Query is retained in memory for reopening this tab. */
    fun close(): FindBarUiState {
        uiState = uiState.copy(isOpen = false, lastWrapped = false)
        return uiState
    }

    /** Returns true when the effective query changed (caller should search). */
    fun onQueryChange(query: String): Boolean {
        if (query == uiState.query) return false
        uiState = uiState.copy(query = query, lastWrapped = false)
        return true
    }

    /** Records the engine result of the last next/prev (wrap feedback). */
    fun onResult(wrapped: Boolean): FindBarUiState {
        uiState = uiState.copy(lastWrapped = wrapped)
        return uiState
    }

    fun nextQuery(): String? = uiState.query.takeIf { it.isNotBlank() }

    fun prevQuery(): String? = uiState.query.takeIf { it.isNotBlank() }

    /**
     * Navigation policy: a generation change (different page) closes the
     * bar; same-document changes keep it. Returns true when it closed.
     */
    fun onNavigationGenerationChanged(): Boolean {
        if (!uiState.isOpen) return false
        close()
        return true
    }

    companion object {
        /** Debounce applied by the caller between typing and searching. */
        const val SEARCH_DEBOUNCE_MS = 150L

        fun counterText(current: Int, total: Int): String = "$current/$total"

        fun semanticsText(current: Int, total: Int, wrapped: Boolean): String = when {
            total <= 0 -> "No matches"
            wrapped -> "Search wrapped, $current of $total"
            else -> "$current of $total"
        }

        fun canNavigate(total: Int): Boolean = total > 0

        /** Error-role counter applies only to an active fruitless search. */
        fun isNoMatches(query: String, total: Int): Boolean = query.isNotBlank() && total <= 0
    }
}
