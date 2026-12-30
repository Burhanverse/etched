// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.etched.browser.browser.ProviderAvailability
import com.etched.browser.browser.TranslationSession
import com.etched.browser.coreui.ShellTranslationCallbacks
import com.etched.browser.coreui.ShellTranslationState
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

interface TranslationTabPort {
    val selectedTabId: StateFlow<String?>
    fun currentState(): TabRuntimeState?
}

interface TranslationEnginePort {
    val tabStates: StateFlow<Map<String, TranslationSession>>
    val isOnDeviceSupported: StateFlow<Boolean>
    val onDeviceLanguages: StateFlow<TranslationLanguageSupport>
    val models: StateFlow<List<TranslationModel>>
    val languageSettings: StateFlow<Map<String, TranslationLanguageSetting>>
    val neverTranslateSites: StateFlow<List<String>>
    fun defaultProvider(): TranslationProvider
    fun defaultTargetLanguage(): String
    fun providerAvailability(
        provider: TranslationProvider,
        isPrivate: Boolean,
        pageUrl: String,
    ): ProviderAvailability
    fun translate(tabId: String, provider: TranslationProvider, fromLang: String, toLang: String)
    fun cancelTranslation(tabId: String)
    fun restoreOriginal(tabId: String)
    fun dismissOffer(tabId: String)
    fun confirmConsent(tabId: String, allowAlways: Boolean)
    fun cancelConsent(tabId: String)
    fun confirmMeteredDownload(tabId: String)
    fun cancelMeteredDownload(tabId: String)
    fun setOfferEnabled(enabled: Boolean)
    fun setProviderConsent(provider: TranslationProvider, allowed: Boolean)
    fun downloadModel(code: String)
    fun deleteModel(code: String)
    fun deleteAllModels()
    fun setLanguageSetting(code: String, setting: TranslationLanguageSetting)
    fun setNeverTranslateSite(tabId: String, never: Boolean)
    fun removeNeverTranslateSite(host: String)
    fun refreshModels()
    fun refreshSettingsLists()
    fun refreshRuntimeSupport()
}

/**
 * Owns translation UI state and tab-scoped translation events. All engine/session instances
 * remain in the process-scoped engine layer behind [TranslationEnginePort].
 */
class TranslationViewModel(
    private val translation: TranslationEnginePort,
    private val tabPort: TranslationTabPort,
    private val settingsStore: SettingsStorePort,
    collectorDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    private val _state = MutableStateFlow(ShellTranslationState())
    val state: StateFlow<ShellTranslationState> = _state.asStateFlow()

    init {
        val coreState = combine(
            settingsStore.state
                .map { it.translationDefaultProvider to it.translationTargetLanguage }
                .distinctUntilChanged(),
            tabPort.selectedTabId,
            translation.tabStates,
            translation.isOnDeviceSupported,
        ) { _, selectedId, tabStates, onDeviceSupported ->
            TranslationCoreSnapshot(
                selectedTabId = selectedId,
                tabStates = tabStates,
                isOnDeviceSupported = onDeviceSupported,
            )
        }
        val modelState = combine(
            translation.onDeviceLanguages,
            translation.models,
            translation.languageSettings,
            translation.neverTranslateSites,
        ) { onDeviceLanguages, models, languageSettings, neverTranslateSites ->
            TranslationModelSnapshot(
                onDeviceLanguages = onDeviceLanguages,
                models = models,
                languageSettings = languageSettings,
                neverTranslateSites = neverTranslateSites,
            )
        }
        viewModelScope.launch(collectorDispatcher) {
            combine(coreState, modelState) { core, model ->
                val current = tabPort.currentState() ?: TabRuntimeState(tabId = "init")
                val tabState = core.selectedTabId?.let { core.tabStates[it] }
                    ?: TranslationSession(
                        isPrivate = current.isPrivate,
                        originalUrl = current.url,
                        pageUrl = current.url,
                    )
                ShellTranslationState(
                    tabState = tabState,
                    isOnDeviceSupported = core.isOnDeviceSupported,
                    defaultProvider = translation.defaultProvider(),
                    defaultTargetLang = translation.defaultTargetLanguage(),
                    onDeviceLanguages = model.onDeviceLanguages,
                    models = model.models,
                    languageSettings = model.languageSettings,
                    neverTranslateSites = model.neverTranslateSites,
                )
            }.collect { _state.value = it }
        }
    }

    private data class TranslationCoreSnapshot(
        val selectedTabId: String?,
        val tabStates: Map<String, TranslationSession>,
        val isOnDeviceSupported: Boolean,
    )

    private data class TranslationModelSnapshot(
        val onDeviceLanguages: TranslationLanguageSupport,
        val models: List<TranslationModel>,
        val languageSettings: Map<String, TranslationLanguageSetting>,
        val neverTranslateSites: List<String>,
    )

    fun providerAvailability(provider: TranslationProvider): ProviderAvailability {
        val s = state.value
        val current = tabPort.currentState()
        return translation.providerAvailability(
            provider = provider,
            isPrivate = current?.isPrivate ?: s.tabState.isPrivate,
            pageUrl = s.tabState.originalUrl.ifBlank { current?.url.orEmpty() },
        )
    }

    fun onTranslate(provider: TranslationProvider, fromLang: String, toLang: String) {
        tabPort.selectedTabId.value?.let { translation.translate(it, provider, fromLang, toLang) }
    }

    fun onCancelTranslation() {
        tabPort.selectedTabId.value?.let(translation::cancelTranslation)
    }

    fun onShowOriginal() {
        tabPort.selectedTabId.value?.let(translation::restoreOriginal)
    }

    fun onDismissOffer() {
        tabPort.selectedTabId.value?.let(translation::dismissOffer)
    }

    fun onConfirmConsent(allowAlways: Boolean) {
        tabPort.selectedTabId.value?.let { translation.confirmConsent(it, allowAlways) }
    }

    fun onCancelConsent() {
        tabPort.selectedTabId.value?.let(translation::cancelConsent)
    }

    fun onConfirmMeteredDownload() {
        tabPort.selectedTabId.value?.let(translation::confirmMeteredDownload)
    }

    fun onCancelMeteredDownload() {
        tabPort.selectedTabId.value?.let(translation::cancelMeteredDownload)
    }

    fun onSetOfferEnabled(enabled: Boolean) = translation.setOfferEnabled(enabled)

    fun onSetDefaultProvider(provider: TranslationProvider) =
        settingsStore.update { it.copy(translationDefaultProvider = provider.id) }

    fun onSetTargetLanguage(code: String) =
        settingsStore.update { it.copy(translationTargetLanguage = code) }

    fun onSetWifiOnly(wifiOnly: Boolean) =
        settingsStore.update { it.copy(translationWifiOnlyModels = wifiOnly) }

    fun onSetYandexConsent(allowed: Boolean) =
        translation.setProviderConsent(TranslationProvider.YANDEX, allowed)

    fun onDownloadModel(code: String) = translation.downloadModel(code)

    fun onDeleteModel(code: String) = translation.deleteModel(code)

    fun onDeleteAllModels() = translation.deleteAllModels()

    fun onSetAlwaysLanguage(code: String, always: Boolean) = translation.setLanguageSetting(
        code,
        if (always) TranslationLanguageSetting.ALWAYS else TranslationLanguageSetting.OFFER,
    )

    fun onSetNeverLanguage(code: String, never: Boolean) = translation.setLanguageSetting(
        code,
        if (never) TranslationLanguageSetting.NEVER else TranslationLanguageSetting.OFFER,
    )

    fun onClearLanguageSetting(code: String) =
        translation.setLanguageSetting(code, TranslationLanguageSetting.OFFER)

    fun onSetNeverSite(never: Boolean) {
        tabPort.selectedTabId.value?.let { translation.setNeverTranslateSite(it, never) }
    }

    fun onRemoveNeverSite(host: String) = translation.removeNeverTranslateSite(host)

    fun onRefreshSettings() {
        translation.refreshModels()
        translation.refreshSettingsLists()
    }

    fun onRefreshRuntimeSupport() = translation.refreshRuntimeSupport()

    fun translationCallbacks(): ShellTranslationCallbacks = ShellTranslationCallbacks(
        providerAvailability = ::providerAvailability,
        onTranslate = ::onTranslate,
        onCancelTranslation = ::onCancelTranslation,
        onShowOriginal = ::onShowOriginal,
        onDismissOffer = ::onDismissOffer,
        onConfirmConsent = ::onConfirmConsent,
        onCancelConsent = ::onCancelConsent,
        onConfirmMeteredDownload = ::onConfirmMeteredDownload,
        onCancelMeteredDownload = ::onCancelMeteredDownload,
        onSetOfferEnabled = ::onSetOfferEnabled,
        onSetDefaultProvider = ::onSetDefaultProvider,
        onSetTargetLanguage = ::onSetTargetLanguage,
        onSetWifiOnly = ::onSetWifiOnly,
        onSetYandexConsent = ::onSetYandexConsent,
        onDownloadModel = ::onDownloadModel,
        onDeleteModel = ::onDeleteModel,
        onDeleteAllModels = ::onDeleteAllModels,
        onSetAlwaysLanguage = ::onSetAlwaysLanguage,
        onSetNeverLanguage = ::onSetNeverLanguage,
        onClearLanguageSetting = ::onClearLanguageSetting,
        onSetNeverSite = ::onSetNeverSite,
        onRemoveNeverSite = ::onRemoveNeverSite,
        onRefreshSettings = ::onRefreshSettings,
    )
}
