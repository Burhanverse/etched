// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.FilterRuleConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AutoconsentConfigTest {

    @Test
    fun filterRuleConfigDefaultsAutoconsentEnabled() {
        val cfg = FilterRuleConfig()
        assertTrue(cfg.autoconsentEnabled)
        assertFalse(cfg.copy(autoconsentEnabled = false).autoconsentEnabled)
    }

    @Test
    fun bundledAutoconsentScriptHasValidHeaderAndNoUpstreamAppGlobals() {
        val candidates = listOf(
            File("app/src/main/assets/extensions/etched_shield/autoconsent.js"),
            File("../app/src/main/assets/extensions/etched_shield/autoconsent.js"),
        )
        val scriptFile = candidates.firstOrNull { it.isFile }
            ?: error("autoconsent.js asset not found")
        val text = scriptFile.readText(Charsets.UTF_8)
        assertTrue(text.contains("MPL-2.0"))
        assertTrue(text.contains("__etchedAutoconsent"))
        assertTrue(text.contains("""autoAction:e?"optIn":"optOut""""))
        assertFalse(text.contains("taraClick"))
        assertFalse(text.contains("__taraAutoconsent"))
        assertFalse(text.contains("taraCookieMode"))

        val bgCandidates = listOf(
            File("app/src/main/assets/extensions/etched_shield/background.js"),
            File("../app/src/main/assets/extensions/etched_shield/background.js"),
        )
        val bgText = (bgCandidates.firstOrNull { it.isFile } ?: error("background.js not found"))
            .readText(Charsets.UTF_8)
        assertTrue(bgText.contains("cookieModePrelude"))
        assertTrue(bgText.contains("etchedCookieMode"))
        assertTrue(bgText.contains("cookie_banner_click"))
        assertTrue(bgText.contains("isCookieBannerOffUrl"))
        assertFalse(bgText.contains("taraCookieMode"))
        assertFalse(bgText.contains("insertCSS"))
        assertTrue(bgText.contains("hostPortOf"))
    }
}
