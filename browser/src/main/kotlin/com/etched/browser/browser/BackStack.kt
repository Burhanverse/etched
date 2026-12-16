// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Back priorities in dispatch order (spec order):
 * address editing/suggestions first, then popups/sheets/dialogs/menus,
 * fullscreen & PiP, find/selection/drag, tab overview, full-screen pages.
 * Web history, owner-tab and last-tab handling are Shell fallbacks after
 * the stack, not entries.
 */
enum class BackPriority {
    ADDRESS_EDITING,
    POPUP,
    FULLSCREEN,
    FIND_SELECTION,
    TAB_OVERVIEW,
    PAGE,
}

/**
 * Central back-dispatch stack. Surfaces register handlers with a priority and
 * a live enabled supplier; [dispatch] invokes the highest-priority enabled
 * entry (most recently registered wins ties) and reports consumption.
 * Enabled state is evaluated at dispatch time, never cached.
 */
class BackStack {

    class Entry internal constructor(
        val priority: BackPriority,
        private val isEnabled: () -> Boolean,
        private val action: () -> Unit,
    ) {
        internal fun enabledNow(): Boolean = runCatching { isEnabled() }.getOrDefault(false)
        internal fun invoke() = action()
    }

    private val entries = mutableListOf<Entry>()

    fun register(priority: BackPriority, isEnabled: () -> Boolean, action: () -> Unit): Entry {
        val entry = Entry(priority, isEnabled, action)
        synchronized(entries) { entries.add(entry) }
        return entry
    }

    fun unregister(entry: Entry) {
        synchronized(entries) { entries.remove(entry) }
    }

    /**
     * Highest-priority enabled entry, or null. Lower ordinal = higher
     * precedence; within one priority the latest registration wins.
     */
    fun peek(): Entry? = synchronized(entries) {
        var best: Entry? = null
        for (candidate in entries) {
            if (!candidate.enabledNow()) continue
            val current = best
            if (current == null || candidate.priority.ordinal <= current.priority.ordinal) {
                best = candidate
            }
        }
        best
    }

    /** Invokes the winning entry; true when a handler consumed the back press. */
    fun dispatch(): Boolean {
        val winner = peek() ?: return false
        winner.invoke()
        return true
    }

    fun hasEnabled(): Boolean = synchronized(entries) { entries.any { it.enabledNow() } }

    fun size(): Int = synchronized(entries) { entries.size }
}
