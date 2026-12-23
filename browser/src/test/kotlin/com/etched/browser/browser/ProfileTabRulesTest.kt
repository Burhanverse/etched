// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileTabRulesTest {
    private fun tab(
        id: String,
        profileId: String = DEFAULT_PROFILE_ID,
        isPrivate: Boolean = false,
        lastActive: Long = 1L,
    ) = TabRecord(
        id = id,
        url = "https://example.com/$id",
        title = id,
        lastActiveEpochMs = lastActive,
        isPrivate = isPrivate,
        profileId = profileId,
    )

    @Test
    fun visibleTabsIsolateProfilesAndPrivateMode() {
        val tabs = listOf(
            tab("d1", DEFAULT_PROFILE_ID),
            tab("w1", "work"),
            tab("w2", "work"),
            tab("p1", DEFAULT_PROFILE_ID, isPrivate = true),
        )
        assertEquals(listOf("d1"), ProfileTabRules.visibleTabs(tabs, DEFAULT_PROFILE_ID, isPrivate = false).map { it.id })
        assertEquals(listOf("w1", "w2"), ProfileTabRules.visibleTabs(tabs, "work", isPrivate = false).map { it.id })
        assertEquals(listOf("p1"), ProfileTabRules.visibleTabs(tabs, "work", isPrivate = true).map { it.id })
    }

    @Test
    fun closingLastTabInProfileReturnsNullInsteadOfJumpingToOtherProfile() {
        val defaultTab = tab("d1", DEFAULT_PROFILE_ID)
        val privateTab = tab("p1", DEFAULT_PROFILE_ID, isPrivate = true)
        val workTab = tab("w1", "work")

        // Closing the only Work tab must return null so a new blank Work tab opens.
        assertNull(ProfileTabRules.nextTabAfterClose(listOf(defaultTab, privateTab), workTab))

        // Closing one of two Work tabs stays within Work.
        val workTab2 = tab("w2", "work")
        assertEquals("w2", ProfileTabRules.nextTabAfterClose(listOf(defaultTab, workTab2), workTab)?.id)

        // Closing the only private tab never falls back to a regular profile tab.
        assertNull(ProfileTabRules.nextTabAfterClose(listOf(defaultTab, workTab), privateTab))
    }

    @Test
    fun closeAllTabsTargetsOnlyActiveProfileOrPrivate() {
        val tabs = listOf(
            tab("d1", DEFAULT_PROFILE_ID),
            tab("w1", "work"),
            tab("w2", "work"),
            tab("p1", DEFAULT_PROFILE_ID, isPrivate = true),
        )
        assertEquals(listOf("w1", "w2"), ProfileTabRules.tabsToCloseAll(tabs, "work", isPrivate = false))
        assertEquals(listOf("d1"), ProfileTabRules.tabsToCloseAll(tabs, DEFAULT_PROFILE_ID, isPrivate = false))
        assertEquals(listOf("p1"), ProfileTabRules.tabsToCloseAll(tabs, "work", isPrivate = true))
    }

    @Test
    fun countsAndSwitchTargetIgnorePrivateAndOtherProfiles() {
        val tabs = listOf(
            tab("d1", DEFAULT_PROFILE_ID, lastActive = 10L),
            tab("d2", DEFAULT_PROFILE_ID, lastActive = 50L),
            tab("w1", "work", lastActive = 100L),
            tab("p1", DEFAULT_PROFILE_ID, isPrivate = true, lastActive = 999L),
        )
        assertEquals(mapOf(DEFAULT_PROFILE_ID to 2, "work" to 1), ProfileTabRules.nonPrivateCountsByProfile(tabs))
        assertEquals(1, ProfileTabRules.privateTabCount(tabs))
        assertEquals("d2", ProfileTabRules.targetTabForProfileSwitch(tabs, DEFAULT_PROFILE_ID)?.id)
        assertEquals("w1", ProfileTabRules.targetTabForProfileSwitch(tabs, "work")?.id)
        assertNull(ProfileTabRules.targetTabForProfileSwitch(tabs, "empty"))
    }

    @Test
    fun closedAndArchivedTabsAreStrictlyScopedPerProfile() {
        val closed = listOf(
            ClosedTabRecord(tab("cd1", DEFAULT_PROFILE_ID), null, 1L),
            ClosedTabRecord(tab("cw1", "work"), null, 2L),
            ClosedTabRecord(tab("cp1", DEFAULT_PROFILE_ID, isPrivate = true), null, 3L),
        )
        assertEquals(listOf("cd1"), ProfileTabRules.visibleClosedTabs(closed, DEFAULT_PROFILE_ID).map { it.record.id })
        assertEquals(listOf("cw1"), ProfileTabRules.visibleClosedTabs(closed, "work").map { it.record.id })
        assertEquals("cd1", ProfileTabRules.closedTabToReopen(closed, DEFAULT_PROFILE_ID)?.record?.id)
        assertNull(ProfileTabRules.closedTabToReopen(closed, DEFAULT_PROFILE_ID, "cw1"))
        assertNull(ProfileTabRules.closedTabToReopen(closed, "work", "cp1"))

        val archived = listOf(
            ArchivedTabRecord("ad1", "https://d.example", "D", 1L, profileId = DEFAULT_PROFILE_ID),
            ArchivedTabRecord("aw1", "https://w.example", "W", 2L, profileId = "work"),
        )
        assertEquals(listOf("ad1"), ProfileTabRules.visibleArchivedTabs(archived, DEFAULT_PROFILE_ID).map { it.id })
        assertEquals(listOf("aw1"), ProfileTabRules.visibleArchivedTabs(archived, "work").map { it.id })
    }
}
