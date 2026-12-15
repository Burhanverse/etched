// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Prevents infinite enable/disable restart loops when GeckoView fires onReady/onInstalled/list
 * after setAllowedInPrivateBrowsing, or if GeckoView does not flip allowedInPrivateBrowsing
 * immediately on a built-in extension.
 */
class ExtensionPrivateSyncGuard {
    private val attemptedIds = HashSet<String>()

    fun shouldSyncPrivateBrowsing(
        id: String,
        desiredAllowed: Boolean,
        currentAllowed: Boolean,
    ): Boolean {
        if (desiredAllowed == currentAllowed) return false
        return attemptedIds.add(id)
    }

    fun resetForUserToggle(id: String) {
        attemptedIds.remove(id)
    }
}
