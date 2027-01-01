// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.FilterRuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingModelTest {

    @Test
    fun pathIncludesAllSupportedStepsAndSkipsDefaultBrowserWhenAlreadySet() {
        val full = onboardingPath(offersDefaultBrowser = true)
        assertEquals(
            listOf(
                OnboardingStep.WELCOME,
                OnboardingStep.SEARCH,
                OnboardingStep.PRIVACY,
                OnboardingStep.SYNC_RESTORE,
                OnboardingStep.DEFAULT_BROWSER,
                OnboardingStep.START,
                OnboardingStep.MORE,
            ),
            full,
        )
        val withoutDefault = onboardingPath(offersDefaultBrowser = false)
        assertFalse(OnboardingStep.DEFAULT_BROWSER in withoutDefault)
        assertEquals(full - OnboardingStep.DEFAULT_BROWSER, withoutDefault)
    }

    @Test
    fun skipTargetsJumpToSyncOrMore() {
        val path = onboardingPath(offersDefaultBrowser = true)
        assertEquals(OnboardingStep.SYNC_RESTORE, OnboardingStep.SEARCH.skipTarget(path))
        assertEquals(OnboardingStep.SYNC_RESTORE, OnboardingStep.PRIVACY.skipTarget(path))
        assertEquals(OnboardingStep.MORE, OnboardingStep.START.skipTarget(path))
    }

    @Test
    fun unchangedChoicesLeaveFilterAndSettingsUntouched() {
        // Independent state: trackers off, ads on -> initial combined toggle reads false.
        // Leaving it untouched must NOT disable ads.
        val savedFilters = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            cookieBannerMode = CookieBannerMode.ACCEPT,
        )
        val savedSettings = BrowserSettings(searchEngineId = "brave", newTabBehavior = NewTabBehavior.BLANK)
        val initial = OnboardingChoices.fromCurrent(savedSettings, savedFilters)

        assertFalse(initial.blocksAdsAndTrackers)
        assertEquals(savedFilters, initial.applyFilterChanges(savedFilters, initial))
        assertEquals(savedSettings, initial.applySettingsChanges(savedSettings, initial))
    }

    @Test
    fun changedChoicesApplyOnlyDeltas() {
        val savedSettings = BrowserSettings(searchEngineId = "ddg", newTabBehavior = NewTabBehavior.START_PAGE)
        val savedFilters = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = true,
            cookieBannerMode = CookieBannerMode.DECLINE,
        )
        val initial = OnboardingChoices.fromCurrent(savedSettings, savedFilters)
        val changed = initial.copy(
            searchEngineId = "kagi",
            blocksAdsAndTrackers = false,
            cookies = CookieBannerMode.OFF,
            newTabBehavior = NewTabBehavior.BLANK,
        )

        val nextSettings = changed.applySettingsChanges(savedSettings, initial)
        assertEquals("kagi", nextSettings.searchEngineId)
        assertEquals(NewTabBehavior.BLANK, nextSettings.newTabBehavior)

        val nextFilters = changed.applyFilterChanges(savedFilters, initial)
        assertFalse(nextFilters.easyListEnabled)
        assertFalse(nextFilters.easyPrivacyEnabled)
        assertEquals(CookieBannerMode.OFF, nextFilters.cookieBannerMode)
        assertFalse(nextFilters.autoconsentEnabled)

        val reEnabled = changed.copy(blocksAdsAndTrackers = true)
            .applyFilterChanges(nextFilters, changed)
        assertTrue(reEnabled.easyListEnabled && reEnabled.easyPrivacyEnabled)
        assertEquals(CookieBannerMode.OFF, reEnabled.cookieBannerMode)
    }
}
