// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TranslationModelsTest {
    @Test
    fun pageTranslationStateComputedProperties() {
        val idle = PageTranslationState()
        assertFalse(idle.isTranslated)
        assertFalse(idle.isReadyForManualTranslate)

        val ready = PageTranslationState(
            isEngineReady = true,
            isDocLangSupported = true,
            docLangTag = "es",
            userLangTag = "en",
        )
        assertFalse(ready.isTranslated)
        assertTrue(ready.isReadyForManualTranslate)

        val translated = ready.copy(
            requestedFromLang = "es",
            requestedToLang = "en",
            hasVisibleChange = true,
        )
        assertTrue(translated.isTranslated)
    }

    @Test
    fun languageMatchingAndScriptDistinction() {
        assertEquals("es-mx", TranslationLanguages.normalizeTag(" ES_MX "))
        assertTrue(TranslationLanguages.sameLanguage("en-US", "en-GB"))
        assertTrue(TranslationLanguages.sameLanguage("es", "es-419"))
        assertFalse(TranslationLanguages.sameLanguage("fr", "de"))
        // Distinct Chinese scripts remain distinct
        assertFalse(TranslationLanguages.sameLanguage("zh-Hans", "zh-Hant"))
        assertTrue(TranslationLanguages.sameLanguage("zh-Hans", "zh-Hans"))
    }

    @Test
    fun findCompatibleMatchesExactOrBaseLanguage() {
        val available = listOf(
            TranslationLanguage("en", "English"),
            TranslationLanguage("pt-BR", "Portuguese (Brazil)"),
            TranslationLanguage("fr", "French"),
        )
        assertEquals("pt-BR", TranslationLanguages.findCompatible("pt-BR", available)?.code)
        assertEquals("pt-BR", TranslationLanguages.findCompatible("pt-PT", available)?.code)
        assertEquals("fr", TranslationLanguages.findCompatible("fr-CA", available)?.code)
        assertNull(TranslationLanguages.findCompatible("ja", available))
    }

    @Test
    fun displayNameAndProviderFromId() {
        assertEquals("Auto-detect", TranslationLanguages.displayName("auto", Locale.ENGLISH))
        assertEquals("French", TranslationLanguages.displayName("fr", Locale.ENGLISH))
        assertEquals(TranslationProvider.ON_DEVICE, TranslationProvider.fromId(null))
        assertEquals(TranslationProvider.ON_DEVICE, TranslationProvider.fromId("unknown"))
        assertEquals(TranslationProvider.ON_DEVICE, TranslationProvider.fromId("google"))
        assertEquals(TranslationProvider.YANDEX, TranslationProvider.fromId("yandex"))
    }
}
