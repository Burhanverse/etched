// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ProviderAvailability
import com.etched.browser.browser.TranslationSession
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationViewModelTest {

    private class FakeSettingsStore : SettingsStorePort {
        override val state = MutableStateFlow(BrowserSettings())
        override fun update(transform: (BrowserSettings) -> BrowserSettings) {
            state.value = transform(state.value)
        }
    }

    private class FakeTabPort : TranslationTabPort {
        override val selectedTabId = MutableStateFlow<String?>("tab-1")
        var current = TabRuntimeState(tabId = "tab-1", url = "https://example.org", isPrivate = true)
        override fun currentState(): TabRuntimeState = current
    }

    private class FakeTranslation : TranslationEnginePort {
        override val tabStates = MutableStateFlow<Map<String, TranslationSession>>(emptyMap())
        override val isOnDeviceSupported = MutableStateFlow(true)
        override val onDeviceLanguages = MutableStateFlow(TranslationLanguageSupport())
        override val models = MutableStateFlow<List<TranslationModel>>(emptyList())
        override val languageSettings = MutableStateFlow<Map<String, TranslationLanguageSetting>>(emptyMap())
        override val neverTranslateSites = MutableStateFlow<List<String>>(emptyList())
        var events = mutableListOf<String>()
        override fun defaultProvider(): TranslationProvider = TranslationProvider.ON_DEVICE
        override fun defaultTargetLanguage(): String = "de"
        override fun providerAvailability(
            provider: TranslationProvider,
            isPrivate: Boolean,
            pageUrl: String,
        ): ProviderAvailability = ProviderAvailability(available = !isPrivate)

        override fun translate(tabId: String, provider: TranslationProvider, fromLang: String, toLang: String) {
            events += "translate:$tabId:$provider:$fromLang:$toLang"
        }
        override fun cancelTranslation(tabId: String) { events += "cancel:$tabId" }
        override fun restoreOriginal(tabId: String) { events += "restore:$tabId" }
        override fun dismissOffer(tabId: String) { events += "dismissOffer:$tabId" }
        override fun confirmConsent(tabId: String, allowAlways: Boolean) {
            events += "consent:$tabId:$allowAlways"
        }
        override fun cancelConsent(tabId: String) { events += "cancelConsent:$tabId" }
        override fun confirmMeteredDownload(tabId: String) { events += "confirmMetered:$tabId" }
        override fun cancelMeteredDownload(tabId: String) { events += "cancelMetered:$tabId" }
        override fun setOfferEnabled(enabled: Boolean) { events += "offer:$enabled" }
        override fun setProviderConsent(provider: TranslationProvider, allowed: Boolean) {
            events += "providerConsent:$provider:$allowed"
        }
        override fun downloadModel(code: String) { events += "download:$code" }
        override fun deleteModel(code: String) { events += "delete:$code" }
        override fun deleteAllModels() { events += "deleteAll" }
        override fun setLanguageSetting(code: String, setting: TranslationLanguageSetting) {
            events += "lang:$code:$setting"
        }
        override fun setNeverTranslateSite(tabId: String, never: Boolean) {
            events += "neverSite:$tabId:$never"
        }
        override fun removeNeverTranslateSite(host: String) { events += "removeNeverSite:$host" }
        override fun refreshModels() { events += "refreshModels" }
        override fun refreshSettingsLists() { events += "refreshSettings" }
        override fun refreshRuntimeSupport() { events += "refreshRuntime" }
    }

    private fun create(
        translation: FakeTranslation = FakeTranslation(),
        tabPort: FakeTabPort = FakeTabPort(),
        settingsStore: FakeSettingsStore = FakeSettingsStore(),
    ) = TranslationViewModel(translation, tabPort, settingsStore, Dispatchers.Unconfined)

    @Test
    fun initialStateFallsBackToCurrentTabSession() {
        val vm = create()
        val s = vm.state.value
        assertTrue(s.isOnDeviceSupported)
        assertEquals(TranslationProvider.ON_DEVICE, s.defaultProvider)
        assertEquals("de", s.defaultTargetLang)
        assertEquals("https://example.org", s.tabState.originalUrl)
        assertEquals("https://example.org", s.tabState.pageUrl)
        assertTrue(s.tabState.isPrivate)
    }

    @Test
    fun repositoryFlowsUpdateState() {
        val translation = FakeTranslation()
        val vm = create(translation)
        val session = TranslationSession(originalUrl = "https://example.org", pageUrl = "https://proxy.example", isPrivate = false)
        translation.tabStates.value = mapOf("tab-1" to session)
        translation.isOnDeviceSupported.value = false
        translation.neverTranslateSites.value = listOf("example.org")
        assertEquals(session, vm.state.value.tabState)
        assertFalse(vm.state.value.isOnDeviceSupported)
        assertEquals(listOf("example.org"), vm.state.value.neverTranslateSites)
    }

    @Test
    fun tabScopedEventsRouteThroughSelectedTab() {
        val translation = FakeTranslation()
        val tabs = FakeTabPort()
        val vm = create(translation, tabs)
        val cb = vm.translationCallbacks()
        cb.onTranslate(TranslationProvider.YANDEX, "en", "de")
        cb.onCancelTranslation()
        cb.onShowOriginal()
        cb.onDismissOffer()
        cb.onConfirmConsent(true)
        cb.onCancelConsent()
        cb.onConfirmMeteredDownload()
        cb.onCancelMeteredDownload()
        cb.onSetNeverSite(true)
        assertEquals(
            listOf(
                "translate:tab-1:YANDEX:en:de", "cancel:tab-1", "restore:tab-1",
                "dismissOffer:tab-1", "consent:tab-1:true", "cancelConsent:tab-1",
                "confirmMetered:tab-1", "cancelMetered:tab-1", "neverSite:tab-1:true",
            ),
            translation.events,
        )
        tabs.selectedTabId.value = null
        vm.onCancelTranslation()
        assertEquals(9, translation.events.size)
    }

    @Test
    fun settingsAndModelEventsDelegate() {
        val translation = FakeTranslation()
        val settings = FakeSettingsStore()
        val vm = create(translation, settingsStore = settings)
        val cb = vm.translationCallbacks()
        cb.onSetOfferEnabled(false)
        cb.onSetDefaultProvider(TranslationProvider.YANDEX)
        cb.onSetTargetLanguage("fr")
        cb.onSetWifiOnly(true)
        cb.onSetYandexConsent(true)
        cb.onDownloadModel("de")
        cb.onDeleteModel("de")
        cb.onDeleteAllModels()
        cb.onSetAlwaysLanguage("en", true)
        cb.onSetNeverLanguage("es", true)
        cb.onClearLanguageSetting("es")
        cb.onRemoveNeverSite("example.org")
        cb.onRefreshSettings()
        vm.onRefreshRuntimeSupport()
        assertEquals(TranslationProvider.YANDEX.id, settings.state.value.translationDefaultProvider)
        assertEquals("fr", settings.state.value.translationTargetLanguage)
        assertTrue(settings.state.value.translationWifiOnlyModels)
        assertEquals(
            listOf(
                "offer:false", "providerConsent:YANDEX:true", "download:de", "delete:de",
                "deleteAll", "lang:en:ALWAYS", "lang:es:NEVER", "lang:es:OFFER",
                "removeNeverSite:example.org", "refreshModels", "refreshSettings", "refreshRuntime",
            ),
            translation.events,
        )
    }

    @Test
    fun providerAvailabilityUsesCurrentTabState() {
        val vm = create()
        assertFalse(vm.providerAvailability(TranslationProvider.YANDEX).available)
    }
}
