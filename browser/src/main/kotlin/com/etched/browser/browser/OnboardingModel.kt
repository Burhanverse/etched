// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.FilterRuleConfig

/** Ordered steps in the paged onboarding flow. */
enum class OnboardingStep {
    WELCOME,
    SEARCH,
    PRIVACY,
    SYNC_RESTORE,
    DEFAULT_BROWSER,
    START,
    MORE,
    ;

    fun skipTarget(path: List<OnboardingStep>): OnboardingStep {
        val tail = path.drop(path.indexOf(this) + 1)
        return when (this) {
            SEARCH, PRIVACY -> tail.firstOrNull { it == SYNC_RESTORE } ?: MORE
            START -> MORE
            else -> tail.firstOrNull() ?: MORE
        }
    }
}

/**
 * Steps shown in order. Default browser sits late so its system prompt never
 * interrupts earlier choices; it is omitted when Etched is already the default.
 */
fun onboardingPath(offersDefaultBrowser: Boolean): List<OnboardingStep> = buildList {
    add(OnboardingStep.WELCOME)
    add(OnboardingStep.SEARCH)
    add(OnboardingStep.PRIVACY)
    add(OnboardingStep.SYNC_RESTORE)
    if (offersDefaultBrowser) add(OnboardingStep.DEFAULT_BROWSER)
    add(OnboardingStep.START)
    add(OnboardingStep.MORE)
}

/**
 * Choices editable during onboarding. Starts from saved values so replays and
 * upgrades preserve existing preferences, and only deltas are written on finish.
 * Intentionally carries no Mozilla sync write toggle so sync stays read-only.
 */
data class OnboardingChoices(
    val searchEngineId: String = "ddg",
    val blocksAdsAndTrackers: Boolean = true,
    val cookies: CookieBannerMode = CookieBannerMode.DECLINE,
    val newTabBehavior: NewTabBehavior = NewTabBehavior.START_PAGE,
) {
    /** Applies only the fields that differ from [initial]. */
    fun applySettingsChanges(settings: BrowserSettings, initial: OnboardingChoices): BrowserSettings {
        var next = settings
        if (searchEngineId != initial.searchEngineId) {
            next = next.copy(searchEngineId = searchEngineId)
        }
        if (newTabBehavior != initial.newTabBehavior) {
            next = next.copy(newTabBehavior = newTabBehavior)
        }
        return next
    }

    /** Applies only filter changes that differ from [initial], preserving independent flags. */
    fun applyFilterChanges(config: FilterRuleConfig, initial: OnboardingChoices): FilterRuleConfig {
        var next = config
        if (blocksAdsAndTrackers != initial.blocksAdsAndTrackers) {
            next = next.copy(
                easyListEnabled = blocksAdsAndTrackers,
                easyPrivacyEnabled = blocksAdsAndTrackers,
            )
        }
        if (cookies != initial.cookies) {
            next = next.withCookieBannerMode(cookies)
        }
        return next
    }

    companion object {
        fun fromCurrent(settings: BrowserSettings, filterConfig: FilterRuleConfig): OnboardingChoices =
            OnboardingChoices(
                searchEngineId = settings.searchEngineId,
                blocksAdsAndTrackers = filterConfig.easyListEnabled && filterConfig.easyPrivacyEnabled,
                cookies = filterConfig.cookieBannerMode,
                newTabBehavior = settings.newTabBehavior,
            )
    }
}
