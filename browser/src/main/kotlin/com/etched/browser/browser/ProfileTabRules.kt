// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord

/**
 * Pure-Kotlin tab filtering and selection rules scoped by profile and privacy mode.
 * Shared across `TabManager` and UI so tab counts, switching, and close-last-tab never cross
 * profile boundaries.
 */
object ProfileTabRules {
    /** Whether TabSwitcher should open showing private tabs based on the active tab. */
    fun initialPrivateFilter(
        tabs: List<TabRecord>,
        selectedTabId: String?,
    ): Boolean = selectedTabId != null && tabs.firstOrNull { it.id == selectedTabId }?.isPrivate == true

    /** Tabs visible for the given [activeProfileId] and [isPrivate] filter. */
    fun visibleTabs(
        tabs: List<TabRecord>,
        activeProfileId: String,
        isPrivate: Boolean,
    ): List<TabRecord> = if (isPrivate) {
        tabs.filter { it.isPrivate }
    } else {
        tabs.filter { !it.isPrivate && it.profileId == activeProfileId }
    }

    /**
     * Next tab to select after closing [closedTab], strictly staying within the same privacy mode
     * and (for non-private tabs) the same profile. Returns `null` when [closedTab] was the last
     * tab in that space so the caller opens a fresh blank tab in that same space.
     */
    fun nextTabAfterClose(
        remainingTabs: List<TabRecord>,
        closedTab: TabRecord,
    ): TabRecord? = remainingTabs.lastOrNull { candidate ->
        candidate.isPrivate == closedTab.isPrivate &&
            (closedTab.isPrivate || candidate.profileId == closedTab.profileId)
    }

    /** Tab IDs targeted by "Close All Tabs" for the current profile/privacy view. */
    fun tabsToCloseAll(
        tabs: List<TabRecord>,
        activeProfileId: String,
        isPrivate: Boolean,
    ): List<String> = visibleTabs(tabs, activeProfileId, isPrivate).map { it.id }

    /** Count of open non-private tabs per profile ID. */
    fun nonPrivateCountsByProfile(tabs: List<TabRecord>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (t in tabs) {
            if (!t.isPrivate) {
                counts[t.profileId] = (counts[t.profileId] ?: 0) + 1
            }
        }
        return counts
    }

    /** Most recently active tab for [profileId], or `null` if that profile has no open tabs. */
    fun targetTabForProfileSwitch(
        tabs: List<TabRecord>,
        profileId: String,
    ): TabRecord? = tabs
        .filter { !it.isPrivate && it.profileId == profileId }
        .maxByOrNull { it.lastActiveEpochMs }

    /** Count of open private tabs. */
    fun privateTabCount(tabs: List<TabRecord>): Int = tabs.count { it.isPrivate }

    /** Recently closed non-private tabs belonging strictly to [profileId]. */
    fun visibleClosedTabs(
        closedTabs: List<ClosedTabRecord>,
        profileId: String,
    ): List<ClosedTabRecord> = closedTabs.filter { !it.record.isPrivate && it.record.profileId == profileId }

    /** Closed tab eligible to reopen inside [profileId] (optional [closedId] match). */
    fun closedTabToReopen(
        closedTabs: List<ClosedTabRecord>,
        profileId: String,
        closedId: String? = null,
    ): ClosedTabRecord? = if (closedId != null) {
        closedTabs.lastOrNull { !it.record.isPrivate && it.record.profileId == profileId && it.record.id == closedId }
    } else {
        closedTabs.lastOrNull { !it.record.isPrivate && it.record.profileId == profileId }
    }

    /** Archived tabs belonging strictly to [profileId]. */
    fun visibleArchivedTabs(
        archivedTabs: List<ArchivedTabRecord>,
        profileId: String,
    ): List<ArchivedTabRecord> = archivedTabs.filter { it.profileId == profileId }

    /**
     * Most recently active tab in the same [activeProfileId] + [isPrivate] scope when closing
     * [currentTabId] via system Back, or `null` when no sibling exists in that scope.
     */
    fun backNavigationTargetTab(
        tabs: List<TabRecord>,
        currentTabId: String,
        activeProfileId: String,
        isPrivate: Boolean,
    ): TabRecord? = visibleTabs(tabs, activeProfileId, isPrivate)
        .filter { it.id != currentTabId }
        .maxByOrNull { it.lastActiveEpochMs }
}
