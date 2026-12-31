// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.TabRecord

/** Pure filtering and ordering helpers for the expanded-width tablet tab strip. */
object TabletTabStripRules {

    /**
     * Filters [tabs] to the active profile, privacy mode, and Space (when Spaces exist),
     * placing pinned tabs before regular tabs while preserving relative order.
     */
    fun visibleTabsForStrip(
        tabs: List<TabRecord>,
        activeProfileId: String,
        isPrivate: Boolean,
        spaces: List<SpaceRecord>,
        activeSpaceId: String,
    ): List<TabRecord> {
        val scoped = ProfileTabRules.visibleTabs(tabs, activeProfileId, isPrivate)
        val defaultSpaceId = spaces.firstOrNull { it.isDefault }?.id ?: spaces.firstOrNull()?.id.orEmpty()
        val spaceFiltered = if (isPrivate || spaces.size <= 1) {
            scoped
        } else {
            scoped.filter { tab ->
                val tabSpace = tab.spaceId ?: defaultSpaceId
                tabSpace == activeSpaceId
            }
        }
        val (pinned, regular) = spaceFiltered.partition { it.pinned }
        return pinned + regular
    }
}
