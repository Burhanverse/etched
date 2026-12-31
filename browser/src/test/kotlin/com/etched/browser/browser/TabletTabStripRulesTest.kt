// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.TabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletTabStripRulesTest {

    private val workSpace = SpaceRecord(id = "work", profileId = "default", name = "Work", isDefault = true)
    private val personalSpace = SpaceRecord(id = "personal", profileId = "default", name = "Personal", isDefault = false)

    @Test
    fun `filters tabs by profile, private mode, and space with pinned tabs first`() {
        val tabs = listOf(
            TabRecord(id = "t1", url = "https://a.example", title = "A", lastActiveEpochMs = 1L, profileId = "default", spaceId = "work"),
            TabRecord(id = "t2", url = "https://p.example", title = "P", lastActiveEpochMs = 2L, pinned = true, profileId = "default", spaceId = "work"),
            TabRecord(id = "t3", url = "https://other-space.example", title = "Other", lastActiveEpochMs = 3L, profileId = "default", spaceId = "personal"),
            TabRecord(id = "t4", url = "https://other-prof.example", title = "Prof", lastActiveEpochMs = 4L, profileId = "profile_2", spaceId = "work"),
            TabRecord(id = "t5", url = "https://priv.example", title = "Priv", lastActiveEpochMs = 5L, isPrivate = true, profileId = "default"),
        )

        val normal = TabletTabStripRules.visibleTabsForStrip(
            tabs = tabs,
            activeProfileId = "default",
            isPrivate = false,
            spaces = listOf(workSpace, personalSpace),
            activeSpaceId = "work",
        )
        assertEquals(listOf("t2", "t1"), normal.map { it.id })

        val priv = TabletTabStripRules.visibleTabsForStrip(
            tabs = tabs,
            activeProfileId = "default",
            isPrivate = true,
            spaces = listOf(workSpace, personalSpace),
            activeSpaceId = "work",
        )
        assertEquals(listOf("t5"), priv.map { it.id })

        val otherProf = TabletTabStripRules.visibleTabsForStrip(
            tabs = tabs,
            activeProfileId = "profile_2",
            isPrivate = false,
            spaces = listOf(workSpace),
            activeSpaceId = "work",
        )
        assertEquals(listOf("t4"), otherProf.map { it.id })
    }

    @Test
    fun `strip shows only on expanded width when enabled and unobstructed`() {
        val phone = EtchedWindowMetrics.fromDp(360, 800)
        val landscape = EtchedWindowMetrics.fromDp(800, 360)
        val foldable = EtchedWindowMetrics.fromDp(673, 841)
        val tablet = EtchedWindowMetrics.fromDp(1280, 800)

        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(phone.widthClass, true, false, false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(landscape.widthClass, true, false, false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(foldable.widthClass, true, false, false))
        assertTrue(EtchedAdaptiveLayout.shouldShowTabStrip(tablet.widthClass, true, false, false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(tablet.widthClass, false, false, false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(tablet.widthClass, true, true, false))
        assertFalse(EtchedAdaptiveLayout.shouldShowTabStrip(tablet.widthClass, true, false, true))
    }
}
