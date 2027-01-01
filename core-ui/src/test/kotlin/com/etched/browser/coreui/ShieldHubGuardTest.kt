// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.SettingsDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShieldHubGuardTest {

    private fun repoRoot(): File =
        generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun privacyPageHasSingleShieldEntryAndMovedControlsLiveInEtchedShield() {
        val root = repoRoot()
        val settingsSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SettingsScreen.kt").readText()
        val privacyStart = settingsSrc.indexOf("private fun PrivacyPage(")
        val privacyEnd = settingsSrc.indexOf("\n@Composable\n", startIndex = privacyStart + 1)
        val privacySlice = settingsSrc.substring(privacyStart, privacyEnd)

        val shieldEntries = Regex("""title\s*=\s*"Etched Shield"""").findAll(privacySlice).count()
        assertEquals("PrivacyPage must have exactly one Etched Shield entry", 1, shieldEntries)
        assertFalse(privacySlice.contains(""""Website blocker""""))
        assertFalse(privacySlice.contains(""""Clean tracking links""""))
        assertFalse(privacySlice.contains(""""Block popups & redirects""""))
        assertFalse(privacySlice.contains("onOpenWebsiteBlocker"))

        val protectionSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/ProtectionScreens.kt").readText()
        assertTrue(protectionSrc.contains(""""Ads & trackers""""))
        assertTrue(protectionSrc.contains(""""Annoyances""""))
        assertTrue(protectionSrc.contains(""""Links""""))
        assertTrue(protectionSrc.contains(""""Website blocker""""))
        assertTrue(protectionSrc.contains(""""Clean tracking links""""))
        assertTrue(protectionSrc.contains(""""Block popups & redirects""""))
        assertTrue(protectionSrc.contains("never disable Website blocker"))
        assertFalse(protectionSrc.contains(".border("))

        assertTrue(SettingsDestination.ETCHED_SHIELD in SettingsDestination.entries)
        assertTrue(SettingsDestination.SHIELD_LISTS in SettingsDestination.entries)
        assertTrue(SettingsDestination.SHIELD_RULES in SettingsDestination.entries)
        assertTrue(SettingsDestination.SHIELD_ALLOWLIST in SettingsDestination.entries)
        assertTrue(SettingsDestination.WEBSITE_BLOCKER in SettingsDestination.entries)
    }

    @Test
    fun engineAndProfileSwitchKeepShieldTogglesLiveAndWebsiteBlockerIndependent() {
        val root = repoRoot()
        val mainSrc = File(root, "app/src/main/kotlin/com/etched/browser/MainActivity.kt").readText()
        assertTrue(mainSrc.contains("engine.settings.setTrackingProtection(s.trackingProtection)"))
        assertTrue(mainSrc.contains("engine.settings.setLinkCleaningEnabled(s.linkCleaningEnabled)"))
        assertTrue(mainSrc.contains("engine.settings.setPopupBlockingEnabled(s.popupBlockingEnabled)"))
        assertTrue(mainSrc.contains("appContainer.syncShieldForActiveProfile(target.id, target.contextId)"))
        assertTrue(mainSrc.contains("appContainer.syncShieldForActiveProfile(profileId, ctx)"))

        val containerSrc = File(root, "app/src/main/kotlin/com/etched/browser/EtchedAppContainer.kt").readText()
        val syncStart = containerSrc.indexOf("internal fun syncShieldForActiveProfile(")
        val syncEnd = containerSrc.indexOf("internal fun pushCompiledFilters(", startIndex = syncStart)
        val syncSlice = containerSrc.substring(syncStart, syncEnd)
        assertTrue(syncSlice.contains("setActiveAllowlistContext(ctx)"))
        assertTrue(syncSlice.contains("setCookieBannerConfig("))
        assertTrue(syncSlice.contains("setCosmeticHostResolver"))

        val tabMgrSrc = File(root, "browser/src/main/kotlin/com/etched/browser/browser/TabManager.kt").readText()
        val navStart = tabMgrSrc.indexOf("override fun shouldAllowTopLevelNavigation(")
        val navEnd = tabMgrSrc.indexOf("\n    override fun ", startIndex = navStart + 1)
        val navSlice = tabMgrSrc.substring(navStart, navEnd)
        assertTrue(tabMgrSrc.contains("isWebsiteBlocked(url, profileId)"))
        assertFalse(navSlice.contains("allowlist"))
        assertFalse(navSlice.contains("masterEnabled"))
    }

    @Test
    fun shieldAndSettingsShareOneRowComponentSwitchAndEqualWidthSegments() {
        val root = repoRoot()
        val protectionSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/ProtectionScreens.kt").readText()
        assertTrue(protectionSrc.contains(""""Block ads""""))
        assertTrue(protectionSrc.contains(""""Block trackers""""))
        assertFalse(protectionSrc.contains("EasyList Core (Ads)"))
        assertFalse(protectionSrc.contains("EasyPrivacy Core (Trackers)"))
        assertFalse(protectionSrc.contains("Active · "))
        assertFalse(Regex("""\bSwitch\(""").containsMatchIn(protectionSrc))

        val designSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SettingsDesignComponents.kt").readText()
        assertTrue(designSrc.contains("= EtchedListRow("))
        assertFalse(designSrc.contains("1.55f"))
        assertFalse(Regex("""\bSwitch\(""").containsMatchIn(designSrc))

        val kitSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/components/EtchedPageKit.kt").readText()
        assertTrue(kitSrc.contains("object EtchedRowMetrics"))
        assertTrue(kitSrc.contains("fun EtchedSwitch("))
        assertTrue(kitSrc.contains("fun EtchedListRow("))
    }
}
