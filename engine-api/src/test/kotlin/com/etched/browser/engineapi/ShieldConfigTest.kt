// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldConfigTest {

    @Test
    fun shieldStatusReflectsOnPartialAndOffAccurately() {
        val allOn = FilterRuleConfig()
        assertEquals(ShieldStatus.ON, allOn.shieldStatus(linkCleaningEnabled = true, popupBlockingEnabled = true))
        assertEquals(ShieldStatus.PARTIAL, allOn.shieldStatus(linkCleaningEnabled = false, popupBlockingEnabled = true))
        assertEquals(ShieldStatus.PARTIAL, allOn.copy(easyPrivacyEnabled = false).shieldStatus(true, true))

        val allOff = allOn.copy(
            easyListEnabled = false,
            easyPrivacyEnabled = false,
            cosmeticFiltersEnabled = false,
            autoconsentEnabled = false,
            cookieBannerMode = CookieBannerMode.OFF,
            customRulesEnabled = false,
        )
        assertEquals(ShieldStatus.OFF, allOff.shieldStatus(linkCleaningEnabled = false, popupBlockingEnabled = false))
        assertEquals(
            ShieldStatus.OFF,
            allOn.copy(masterEnabled = false).shieldStatus(linkCleaningEnabled = true, popupBlockingEnabled = true),
        )
    }

    @Test
    fun masterToggleOffSnapshotsAndOnRestoresExactPreviousChoices() {
        val initial = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            cosmeticFiltersEnabled = true,
            autoconsentEnabled = true,
            cookieBannerMode = CookieBannerMode.ACCEPT,
            customRulesEnabled = true,
            customRules = listOf("||example.test^"),
            allowlistedSites = listOf("kept.example"),
            remoteLists = listOf(
                RemoteFilterList(id = "r1", name = "List 1", url = "https://example.org/1.txt", enabled = true),
                RemoteFilterList(id = "r2", name = "List 2", url = "https://example.org/2.txt", enabled = false),
            ),
        )

        val (offCfg, offFlags) = initial.toggleMaster(
            enabled = false,
            currentLinkCleaning = false,
            currentPopupBlocking = true,
        )
        assertFalse(offCfg.masterEnabled)
        assertFalse(offCfg.easyListEnabled)
        assertFalse(offCfg.easyPrivacyEnabled)
        assertFalse(offCfg.cosmeticFiltersEnabled)
        assertFalse(offCfg.autoconsentEnabled)
        assertEquals(CookieBannerMode.OFF, offCfg.cookieBannerMode)
        assertFalse(offCfg.customRulesEnabled)
        assertTrue(offCfg.remoteLists.none { it.enabled })
        assertEquals(listOf("||example.test^"), offCfg.customRules)
        assertEquals(listOf("kept.example"), offCfg.allowlistedSites)
        assertEquals(false to false, offFlags)
        assertEquals(ShieldStatus.OFF, offCfg.shieldStatus(offFlags.first, offFlags.second))

        val (restoredCfg, restoredFlags) = offCfg.toggleMaster(
            enabled = true,
            currentLinkCleaning = false,
            currentPopupBlocking = false,
        )
        assertTrue(restoredCfg.masterEnabled)
        assertTrue(restoredCfg.easyListEnabled)
        assertFalse(restoredCfg.easyPrivacyEnabled)
        assertTrue(restoredCfg.cosmeticFiltersEnabled)
        assertTrue(restoredCfg.autoconsentEnabled)
        assertEquals(CookieBannerMode.ACCEPT, restoredCfg.cookieBannerMode)
        assertTrue(restoredCfg.customRulesEnabled)
        assertEquals(listOf(true, false), restoredCfg.remoteLists.map { it.enabled })
        assertEquals(false to true, restoredFlags)
        assertNull(restoredCfg.savedSnapshot)
        assertEquals(ShieldStatus.PARTIAL, restoredCfg.shieldStatus(restoredFlags.first, restoredFlags.second))
    }

    @Test
    fun masterToggleOnWithoutSnapshotRestoresSensibleDefaults() {
        val manualOff = FilterRuleConfig(
            masterEnabled = false,
            easyListEnabled = false,
            easyPrivacyEnabled = false,
            cosmeticFiltersEnabled = false,
            autoconsentEnabled = false,
            cookieBannerMode = CookieBannerMode.OFF,
            customRulesEnabled = false,
            savedSnapshot = null,
        )
        val (restored, flags) = manualOff.toggleMaster(
            enabled = true,
            currentLinkCleaning = false,
            currentPopupBlocking = false,
        )
        assertTrue(restored.masterEnabled)
        assertTrue(restored.easyListEnabled)
        assertTrue(restored.easyPrivacyEnabled)
        assertTrue(restored.cosmeticFiltersEnabled)
        assertEquals(CookieBannerMode.DECLINE, restored.cookieBannerMode)
        assertTrue(restored.customRulesEnabled)
        assertEquals(true to true, flags)
        assertEquals(ShieldStatus.ON, restored.shieldStatus(flags.first, flags.second))
    }

    @Test
    fun wakingSingleFeatureClearsMasterOffAndStaleSnapshot() {
        val (offCfg, _) = FilterRuleConfig().toggleMaster(false, currentLinkCleaning = true, currentPopupBlocking = true)
        val woke = offCfg.withFeatureActive().copy(easyListEnabled = true)
        assertTrue(woke.masterEnabled)
        assertNull(woke.savedSnapshot)
        assertEquals(ShieldStatus.PARTIAL, woke.shieldStatus(linkCleaningEnabled = false, popupBlockingEnabled = false))
    }
}
