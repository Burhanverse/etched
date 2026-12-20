/*
 * Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, (c) jhaiian, GPL-3.0).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.etched.browser.browser

import com.etched.browser.engineapi.PageTranslationController
import com.etched.browser.engineapi.PageTranslationState
import com.etched.browser.engineapi.TranslationEngine
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationLanguages
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ProviderAvailability(
    val available: Boolean,
    val needsConsent: Boolean = false,
    val disabledReason: String? = null,
)

data class PendingWebConsent(
    val tabId: String,
    val provider: TranslationProvider,
    val fromLang: String,
    val toLang: String,
)

data class PendingModelDownload(
    val tabId: String,
    val fromLang: String,
    val toLang: String,
    val sizeBytes: Long,
)

data class TabTranslationUiState(
    val activeProvider: TranslationProvider? = null,
    val isTranslated: Boolean = false,
    val isTranslating: Boolean = false,
    val fromLang: String? = null,
    val toLang: String? = null,
    val detectedLang: String? = null,
    val isDocLangSupported: Boolean = false,
    val originalUrl: String? = null,
    val proxyOriginHost: String? = null,
    val offerVisible: Boolean = false,
    val error: String? = null,
    val isNeverTranslateSite: Boolean = false,
    val pendingConsent: PendingWebConsent? = null,
    val pendingModelDownload: PendingModelDownload? = null,
    val isPrivate: Boolean = false,
    val pageUrl: String = "",
)

object TranslationLogic {
    fun resolveProviderAvailability(
        provider: TranslationProvider,
        onDeviceSupported: Boolean,
        isPrivate: Boolean,
        pageUrl: String,
        hasConsent: Boolean,
    ): ProviderAvailability {
        return when (provider) {
            TranslationProvider.ON_DEVICE -> {
                if (!onDeviceSupported) {
                    ProviderAvailability(available = false, disabledReason = "On-device engine unsupported")
                } else if (!TranslationUrlPolicy.isEligibleForTranslation(pageUrl)) {
                    ProviderAvailability(available = false, disabledReason = "Page cannot be translated")
                } else {
                    ProviderAvailability(available = true)
                }
            }
            TranslationProvider.YANDEX -> {
                if (isPrivate) {
                    ProviderAvailability(available = false, disabledReason = "Unavailable in private tabs")
                } else if (!TranslationUrlPolicy.isEligibleForWebTranslation(pageUrl)) {
                    ProviderAvailability(available = false, disabledReason = "Page cannot be sent to web translators")
                } else {
                    ProviderAvailability(available = true, needsConsent = !hasConsent)
                }
            }
        }
    }

    fun shouldShowOffer(
        offerEnabled: Boolean,
        defaultProvider: TranslationProvider,
        onDeviceSupported: Boolean,
        hasDefaultProviderConsent: Boolean,
        isPrivate: Boolean,
        pageUrl: String,
        docLang: String?,
        targetLang: String?,
        isDocLangSupported: Boolean,
        isTranslated: Boolean,
        isNeverTranslateSite: Boolean,
        languageSetting: TranslationLanguageSetting,
        dismissedUrls: Set<String>,
        chromeOverlayOpen: Boolean,
    ): Boolean {
        if (!offerEnabled || chromeOverlayOpen || isTranslated || isNeverTranslateSite) return false
        if (pageUrl.isBlank() || pageUrl in dismissedUrls) return false
        if (languageSetting == TranslationLanguageSetting.NEVER) return false
        if (docLang.isNullOrBlank() || targetLang.isNullOrBlank()) return false
        if (TranslationLanguages.sameLanguage(docLang, targetLang)) return false

        val availability = resolveProviderAvailability(
            provider = defaultProvider,
            onDeviceSupported = onDeviceSupported,
            isPrivate = isPrivate,
            pageUrl = pageUrl,
            hasConsent = hasDefaultProviderConsent,
        )
        if (!availability.available || availability.needsConsent) return false

        return when (defaultProvider) {
            TranslationProvider.ON_DEVICE -> isDocLangSupported
            TranslationProvider.YANDEX -> !isPrivate
        }
    }

    fun resolveDefaultTargetLanguage(
        configuredTarget: String,
        preferredEngineLangs: List<String>,
        systemLocale: Locale = Locale.getDefault(),
    ): String {
        val explicit = configuredTarget.trim()
        if (explicit.isNotEmpty()) return explicit
        val engineFirst = preferredEngineLangs.firstOrNull { it.isNotBlank() }
        if (!engineFirst.isNullOrBlank()) return engineFirst
        return systemLocale.language.takeIf { it.isNotBlank() } ?: "en"
    }

    fun extractProxyOriginalHost(url: String, trackedOriginalUrl: String?): String? {
        if (!trackedOriginalUrl.isNullOrBlank() && TranslationUrlPolicy.isWebProxyUrl(url)) {
            val host = UrlParser.displayHost(trackedOriginalUrl)
            if (host.isNotBlank()) return host
        }
        return null
    }
}

class TranslationController(
    private val engine: TranslationEngine,
    private val settingsStore: BrowserSettingsStore,
    private val sessionPageTranslation: (tabId: String) -> PageTranslationController?,
    private val navigateReplacingHistory: (tabId: String, url: String) -> Unit,
    private val isNetworkMetered: () -> Boolean,
    private val onToast: (String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _tabStates = MutableStateFlow<Map<String, TabTranslationUiState>>(emptyMap())
    val tabStates: StateFlow<Map<String, TabTranslationUiState>> = _tabStates.asStateFlow()

    private val _isOnDeviceSupported = MutableStateFlow(false)
    val isOnDeviceSupported: StateFlow<Boolean> = _isOnDeviceSupported.asStateFlow()

    private val _onDeviceLanguages = MutableStateFlow(TranslationLanguageSupport())
    val onDeviceLanguages: StateFlow<TranslationLanguageSupport> = _onDeviceLanguages.asStateFlow()

    private val _models = MutableStateFlow<List<TranslationModel>>(emptyList())
    val models: StateFlow<List<TranslationModel>> = _models.asStateFlow()

    private val _languageSettings = MutableStateFlow<Map<String, TranslationLanguageSetting>>(emptyMap())
    val languageSettings: StateFlow<Map<String, TranslationLanguageSetting>> = _languageSettings.asStateFlow()

    private val _neverTranslateSites = MutableStateFlow<List<String>>(emptyList())
    val neverTranslateSites: StateFlow<List<String>> = _neverTranslateSites.asStateFlow()

    private val _preferredLanguages = MutableStateFlow<List<String>>(emptyList())
    val preferredLanguages: StateFlow<List<String>> = _preferredLanguages.asStateFlow()

    private val dismissedUrlsPerTab = ConcurrentHashMap<String, MutableSet<String>>()
    private val offeredUrlsPerTab = ConcurrentHashMap<String, MutableSet<String>>()

    @Volatile
    private var runtimeRefreshed = false

    fun refreshRuntimeSupport() {
        scope.launch {
            engine.setOfferAutomatically(settingsStore.state.value.translationOfferEnabled)
            val supported = engine.isSupported()
            _isOnDeviceSupported.value = supported
            if (supported) {
                runtimeRefreshed = true
                _preferredLanguages.value = engine.preferredLanguages()
                _onDeviceLanguages.value = engine.supportedLanguages()
                _models.value = engine.listModels()
                _languageSettings.value = engine.getLanguageSettings()
                _neverTranslateSites.value = engine.getNeverTranslateSites()
            }
        }
    }

    fun refreshModels() {
        scope.launch {
            if (_isOnDeviceSupported.value) {
                _models.value = engine.listModels()
            }
        }
    }

    fun refreshSettingsLists() {
        scope.launch {
            if (_isOnDeviceSupported.value) {
                _languageSettings.value = engine.getLanguageSettings()
                _neverTranslateSites.value = engine.getNeverTranslateSites()
            }
        }
    }

    fun defaultProvider(): TranslationProvider {
        val configured = TranslationProvider.fromId(settingsStore.state.value.translationDefaultProvider)
        if (configured == TranslationProvider.ON_DEVICE && !_isOnDeviceSupported.value) {
            return TranslationProvider.YANDEX
        }
        return configured
    }

    fun defaultTargetLanguage(): String = TranslationLogic.resolveDefaultTargetLanguage(
        configuredTarget = settingsStore.state.value.translationTargetLanguage,
        preferredEngineLangs = _preferredLanguages.value,
    )

    fun hasConsent(provider: TranslationProvider): Boolean = when (provider) {
        TranslationProvider.ON_DEVICE -> true
        TranslationProvider.YANDEX -> settingsStore.state.value.translationYandexConsent
    }

    fun providerAvailability(provider: TranslationProvider, isPrivate: Boolean, pageUrl: String): ProviderAvailability =
        TranslationLogic.resolveProviderAvailability(
            provider = provider,
            onDeviceSupported = _isOnDeviceSupported.value,
            isPrivate = isPrivate,
            pageUrl = pageUrl,
            hasConsent = hasConsent(provider),
        )

    fun setOfferEnabled(enabled: Boolean) {
        settingsStore.update { it.copy(translationOfferEnabled = enabled) }
        engine.setOfferAutomatically(enabled)
    }

    fun setProviderConsent(provider: TranslationProvider, allowed: Boolean) {
        when (provider) {
            TranslationProvider.YANDEX -> settingsStore.update { it.copy(translationYandexConsent = allowed) }
            TranslationProvider.ON_DEVICE -> Unit
        }
    }

    fun onTabNavigated(tabId: String, url: String, isPrivate: Boolean) {
        val current = _tabStates.value[tabId]
        val isProxy = TranslationUrlPolicy.isWebProxyUrl(url)
        val trackedOriginal = current?.originalUrl
        if (current != null && current.activeProvider == TranslationProvider.YANDEX && isProxy && trackedOriginal != null) {
            val proxyHost = runCatching { URI(url).host }.getOrNull()
            updateTabState(tabId) {
                it.copy(
                    pageUrl = url,
                    proxyOriginHost = proxyHost,
                    isPrivate = isPrivate,
                    offerVisible = false,
                )
            }
            return
        }
        updateTabState(tabId) {
            TabTranslationUiState(
                isPrivate = isPrivate,
                pageUrl = url,
            )
        }
    }

    fun onTabEngineOffer(tabId: String) {
        val tab = _tabStates.value[tabId] ?: return
        val s = settingsStore.state.value
        val provider = defaultProvider()
        val dismissed = dismissedUrlsPerTab[tabId].orEmpty()
        val offered = offeredUrlsPerTab.getOrPut(tabId) { mutableSetOf() }
        if (tab.pageUrl in offered) return
        val docLang = tab.detectedLang
        val langSetting = docLang?.let { _languageSettings.value[it] } ?: TranslationLanguageSetting.OFFER
        val show = TranslationLogic.shouldShowOffer(
            offerEnabled = s.translationOfferEnabled,
            defaultProvider = provider,
            onDeviceSupported = _isOnDeviceSupported.value,
            hasDefaultProviderConsent = hasConsent(provider),
            isPrivate = tab.isPrivate,
            pageUrl = tab.pageUrl,
            docLang = docLang,
            targetLang = defaultTargetLanguage(),
            isDocLangSupported = tab.isDocLangSupported,
            isTranslated = tab.isTranslated,
            isNeverTranslateSite = tab.isNeverTranslateSite,
            languageSetting = langSetting,
            dismissedUrls = dismissed,
            chromeOverlayOpen = false,
        )
        if (show) {
            offered.add(tab.pageUrl)
            updateTabState(tabId) { it.copy(offerVisible = true) }
        }
    }

    fun onTabEngineStateChanged(tabId: String, engineState: PageTranslationState) {
        val existing = _tabStates.value[tabId] ?: TabTranslationUiState()
        // Keep web translation state intact if a web proxy page is active.
        if (existing.activeProvider == TranslationProvider.YANDEX && existing.isTranslated) {
            return
        }
        updateTabState(tabId) { prev ->
            prev.copy(
                activeProvider = if (engineState.hasVisibleChange || engineState.isTranslating) TranslationProvider.ON_DEVICE else prev.activeProvider,
                isTranslated = engineState.isTranslated,
                isTranslating = engineState.isTranslating,
                fromLang = engineState.requestedFromLang ?: prev.fromLang,
                toLang = engineState.requestedToLang ?: prev.toLang,
                detectedLang = engineState.docLangTag ?: prev.detectedLang,
                isDocLangSupported = engineState.isDocLangSupported,
                isNeverTranslateSite = engineState.isNeverTranslateSite,
                error = engineState.errorMessage,
                offerVisible = if (engineState.isTranslated || engineState.isNeverTranslateSite) false else prev.offerVisible,
            )
        }
    }

    fun onTabClosed(tabId: String) {
        dismissedUrlsPerTab.remove(tabId)
        offeredUrlsPerTab.remove(tabId)
        _tabStates.value = _tabStates.value - tabId
    }

    fun dismissOffer(tabId: String) {
        val url = _tabStates.value[tabId]?.pageUrl.orEmpty()
        if (url.isNotBlank()) {
            dismissedUrlsPerTab.getOrPut(tabId) { mutableSetOf() }.add(url)
        }
        sessionPageTranslation(tabId)?.dismissOffer()
        updateTabState(tabId) { it.copy(offerVisible = false) }
    }

    fun translate(
        tabId: String,
        provider: TranslationProvider,
        fromLang: String,
        toLang: String,
        bypassWifiWarning: Boolean = false,
    ) {
        val tab = _tabStates.value[tabId] ?: return
        val availability = providerAvailability(provider, tab.isPrivate, tab.pageUrl)
        if (!availability.available) {
            updateTabState(tabId) { it.copy(error = availability.disabledReason ?: "Translation unavailable") }
            return
        }

        if (provider == TranslationProvider.ON_DEVICE) {
            val source = fromLang.takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
                ?: tab.detectedLang
                ?: return
            scope.launch {
                if (!bypassWifiWarning && settingsStore.state.value.translationWifiOnlyModels && isNetworkMetered()) {
                    val size = engine.checkPairDownloadSize(source, toLang) ?: 0L
                    if (size > 0L) {
                        updateTabState(tabId) {
                            it.copy(
                                pendingModelDownload = PendingModelDownload(
                                    tabId = tabId,
                                    fromLang = source,
                                    toLang = toLang,
                                    sizeBytes = size,
                                ),
                            )
                        }
                        return@launch
                    }
                }
                executeOnDeviceTranslate(tabId, source, toLang)
            }
            return
        }

        // Web provider (Yandex)
        if (availability.needsConsent) {
            updateTabState(tabId) {
                it.copy(
                    pendingConsent = PendingWebConsent(
                        tabId = tabId,
                        provider = provider,
                        fromLang = fromLang,
                        toLang = toLang,
                    ),
                )
            }
            return
        }
        executeWebTranslate(tabId, provider, fromLang, toLang)
    }

    fun confirmConsent(tabId: String, allowAlways: Boolean) {
        val pending = _tabStates.value[tabId]?.pendingConsent ?: return
        updateTabState(tabId) { it.copy(pendingConsent = null) }
        if (allowAlways) {
            setProviderConsent(pending.provider, true)
        }
        executeWebTranslate(pending.tabId, pending.provider, pending.fromLang, pending.toLang)
    }

    fun cancelConsent(tabId: String) {
        updateTabState(tabId) { it.copy(pendingConsent = null) }
    }

    fun confirmMeteredDownload(tabId: String) {
        val pending = _tabStates.value[tabId]?.pendingModelDownload ?: return
        updateTabState(tabId) { it.copy(pendingModelDownload = null) }
        executeOnDeviceTranslate(pending.tabId, pending.fromLang, pending.toLang)
    }

    fun cancelMeteredDownload(tabId: String) {
        updateTabState(tabId) { it.copy(pendingModelDownload = null) }
    }

    private fun executeOnDeviceTranslate(tabId: String, fromLang: String, toLang: String) {
        val controller = sessionPageTranslation(tabId) ?: run {
            onToast("Translation failed")
            return
        }
        updateTabState(tabId) { it.copy(isTranslating = true, error = null, offerVisible = false) }
        controller.translate(fromLang, toLang, downloadModel = true) { result ->
            if (result.isFailure) {
                onToast("Translation failed")
            } else {
                refreshModels()
            }
        }
    }

    private fun executeWebTranslate(
        tabId: String,
        provider: TranslationProvider,
        fromLang: String,
        toLang: String,
    ) {
        val tab = _tabStates.value[tabId] ?: return
        val sourceUrl = tab.originalUrl ?: tab.pageUrl
        val proxyUrl = WebTranslationUrlBuilder.buildUrl(
            provider = provider,
            pageUrl = sourceUrl,
            sourceLang = fromLang,
            targetLang = toLang,
        ) ?: run {
            updateTabState(tabId) { it.copy(error = "Cannot translate this address with ${provider.displayName}") }
            return
        }
        val proxyHost = runCatching { URI(proxyUrl).host }.getOrNull()
        updateTabState(tabId) {
            it.copy(
                activeProvider = provider,
                isTranslated = true,
                isTranslating = false,
                fromLang = fromLang,
                toLang = toLang,
                originalUrl = sourceUrl,
                proxyOriginHost = proxyHost,
                offerVisible = false,
                error = null,
            )
        }
        navigateReplacingHistory(tabId, proxyUrl)
    }

    fun restoreOriginal(tabId: String) {
        val tab = _tabStates.value[tabId] ?: return
        val provider = tab.activeProvider
        if (provider == TranslationProvider.YANDEX) {
            val orig = tab.originalUrl ?: return
            updateTabState(tabId) {
                it.copy(
                    activeProvider = null,
                    isTranslated = false,
                    fromLang = null,
                    toLang = null,
                    originalUrl = null,
                    proxyOriginHost = null,
                    error = null,
                )
            }
            navigateReplacingHistory(tabId, orig)
            onToast("Showing original")
            return
        }
        sessionPageTranslation(tabId)?.restoreOriginal { result ->
            if (result.isSuccess) {
                onToast("Showing original")
            } else {
                onToast("Translation failed")
            }
        }
    }

    fun setNeverTranslateSite(tabId: String, never: Boolean) {
        val tab = _tabStates.value[tabId] ?: return
        sessionPageTranslation(tabId)?.setNeverTranslateSite(never) {
            if (!tab.isPrivate) refreshSettingsLists()
        }
        updateTabState(tabId) { it.copy(isNeverTranslateSite = never, offerVisible = if (never) false else it.offerVisible) }
    }

    fun setLanguageSetting(code: String, setting: TranslationLanguageSetting) {
        scope.launch {
            engine.setLanguageSetting(code, setting)
            refreshSettingsLists()
        }
    }

    fun removeNeverTranslateSite(host: String) {
        scope.launch {
            engine.setNeverTranslateSite(host, false)
            refreshSettingsLists()
        }
    }

    fun downloadModel(code: String) {
        scope.launch {
            engine.downloadLanguageModel(code)
            refreshModels()
        }
    }

    fun deleteModel(code: String) {
        scope.launch {
            engine.deleteLanguageModel(code)
            refreshModels()
        }
    }

    fun deleteAllModels() {
        scope.launch {
            engine.deleteAllModels()
            refreshModels()
        }
    }

    private inline fun updateTabState(tabId: String, transform: (TabTranslationUiState) -> TabTranslationUiState) {
        val map = _tabStates.value
        val updated = transform(map[tabId] ?: TabTranslationUiState())
        _tabStates.value = map + (tabId to updated)
    }
}
