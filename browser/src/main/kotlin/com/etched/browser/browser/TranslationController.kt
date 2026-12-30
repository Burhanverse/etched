// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class TranslationStatus {
    IDLE,
    DOWNLOADING,
    TRANSLATING,
    TRANSLATED,
    ERROR,
}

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
    val requestId: Long,
)

data class PendingOnDeviceTransition(
    val fromLang: String,
    val toLang: String,
    val requestId: Long,
    val pageLoaded: Boolean = false,
)

data class TranslateSheetActionState(
    val showTranslateButton: Boolean,
    val translateEnabled: Boolean,
    val translateLabel: String,
    val showCancelButton: Boolean,
    val showOriginalButton: Boolean,
)

data class TranslationSession(
    val originalUrl: String = "",
    val pageUrl: String = "",
    val activeProvider: TranslationProvider? = null,
    val status: TranslationStatus = TranslationStatus.IDLE,
    val fromLang: String? = null,
    val toLang: String? = null,
    val detectedLang: String? = null,
    val isDocLangSupported: Boolean = false,
    val proxyOriginHost: String? = null,
    val offerVisible: Boolean = false,
    val error: String? = null,
    val isNeverTranslateSite: Boolean = false,
    val pendingConsent: PendingWebConsent? = null,
    val pendingModelDownload: PendingModelDownload? = null,
    val pendingOnDeviceAfterRestore: PendingOnDeviceTransition? = null,
    val isPrivate: Boolean = false,
    val activeRequestId: Long = 0L,
) {
    val isTranslated: Boolean
        get() = status == TranslationStatus.TRANSLATED

    val isTranslating: Boolean
        get() = status == TranslationStatus.TRANSLATING || status == TranslationStatus.DOWNLOADING
}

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

object TranslationSessionReducer {
    fun resolveSheetActions(
        session: TranslationSession,
        selectedProvider: TranslationProvider,
        selectedFromLang: String,
        selectedToLang: String,
        defaultProvider: TranslationProvider,
        availability: ProviderAvailability,
    ): TranslateSheetActionState {
        val inFlight = session.isTranslating
        val showCancel = inFlight
        val showOriginal = session.status == TranslationStatus.TRANSLATED
        val providerChanged = session.activeProvider != null && selectedProvider != session.activeProvider
        val fromNorm = TranslationLanguages.normalizeTag(selectedFromLang)
        val activeFromNorm = TranslationLanguages.normalizeTag(session.fromLang)
        val toNorm = TranslationLanguages.normalizeTag(selectedToLang)
        val activeToNorm = TranslationLanguages.normalizeTag(session.toLang)
        val languageChanged = session.status == TranslationStatus.TRANSLATED && (
            (toNorm.isNotEmpty() && activeToNorm.isNotEmpty() && toNorm != activeToNorm) ||
                (fromNorm.isNotEmpty() && activeFromNorm.isNotEmpty() && fromNorm != "auto" && activeFromNorm != "auto" && fromNorm != activeFromNorm)
            )
        val showTranslate = !inFlight && (
            session.status != TranslationStatus.TRANSLATED ||
                providerChanged ||
                languageChanged
            )
        val hasSourceForOnDevice = selectedFromLang.isNotBlank() && !selectedFromLang.equals("auto", ignoreCase = true) ||
            !session.detectedLang.isNullOrBlank() ||
            session.activeProvider == TranslationProvider.YANDEX
        val translateEnabled = showTranslate &&
            availability.available &&
            (selectedProvider != TranslationProvider.ON_DEVICE || hasSourceForOnDevice)
        val label = when {
            session.status == TranslationStatus.ERROR -> "Retry"
            selectedProvider == TranslationProvider.YANDEX && selectedProvider != defaultProvider ->
                "Translate with Yandex"
            selectedProvider == TranslationProvider.ON_DEVICE && selectedProvider != defaultProvider ->
                "Translate on device"
            else -> "Translate"
        }
        return TranslateSheetActionState(
            showTranslateButton = showTranslate,
            translateEnabled = translateEnabled,
            translateLabel = label,
            showCancelButton = showCancel,
            showOriginalButton = showOriginal,
        )
    }

    fun onNavigated(
        session: TranslationSession,
        url: String,
        isPrivate: Boolean,
    ): TranslationSession {
        val isProxy = TranslationUrlPolicy.isWebProxyUrl(url)
        val pendingRestore = session.pendingOnDeviceAfterRestore
        if (pendingRestore != null && !isProxy) {
            return session.copy(
                originalUrl = url,
                pageUrl = url,
                isPrivate = isPrivate,
                status = TranslationStatus.TRANSLATING,
                activeProvider = TranslationProvider.ON_DEVICE,
                proxyOriginHost = null,
                offerVisible = false,
            )
        }
        if (session.activeProvider == TranslationProvider.YANDEX &&
            session.status == TranslationStatus.TRANSLATED &&
            isProxy &&
            session.originalUrl.isNotBlank()
        ) {
            val proxyHost = runCatching { URI(url).host }.getOrNull()
            return session.copy(
                pageUrl = url,
                proxyOriginHost = proxyHost,
                isPrivate = isPrivate,
                offerVisible = false,
            )
        }
        return TranslationSession(
            originalUrl = url,
            pageUrl = url,
            isPrivate = isPrivate,
            activeRequestId = session.activeRequestId + 1L,
        )
    }

    fun onPageLoadFinished(
        session: TranslationSession,
        success: Boolean,
    ): TranslationSession {
        val pending = session.pendingOnDeviceAfterRestore ?: return session
        if (!success) {
            return session.copy(
                status = TranslationStatus.ERROR,
                error = "Could not reload original page.",
                pendingOnDeviceAfterRestore = null,
                activeRequestId = session.activeRequestId + 1L,
            )
        }
        return session.copy(
            pendingOnDeviceAfterRestore = pending.copy(pageLoaded = true),
        )
    }

    fun onEngineStateChanged(
        session: TranslationSession,
        engineState: PageTranslationState,
    ): TranslationSession {
        if (session.activeProvider == TranslationProvider.YANDEX &&
            session.status == TranslationStatus.TRANSLATED &&
            session.pendingOnDeviceAfterRestore == null
        ) {
            return session
        }
        val nextStatus = when {
            session.pendingOnDeviceAfterRestore != null -> TranslationStatus.TRANSLATING
            engineState.isTranslating -> TranslationStatus.TRANSLATING
            engineState.hasVisibleChange -> TranslationStatus.TRANSLATED
            engineState.error != null || !engineState.errorMessage.isNullOrBlank() -> TranslationStatus.ERROR
            else -> TranslationStatus.IDLE
        }
        val nextProvider = when {
            session.pendingOnDeviceAfterRestore != null -> TranslationProvider.ON_DEVICE
            nextStatus == TranslationStatus.TRANSLATED || nextStatus == TranslationStatus.TRANSLATING ->
                TranslationProvider.ON_DEVICE
            nextStatus == TranslationStatus.IDLE -> null
            else -> session.activeProvider
        }
        return session.copy(
            activeProvider = nextProvider,
            status = nextStatus,
            fromLang = engineState.requestedFromLang ?: if (nextStatus == TranslationStatus.IDLE) null else session.fromLang,
            toLang = engineState.requestedToLang ?: if (nextStatus == TranslationStatus.IDLE) null else session.toLang,
            detectedLang = engineState.docLangTag ?: session.detectedLang,
            isDocLangSupported = engineState.isDocLangSupported,
            isNeverTranslateSite = engineState.isNeverTranslateSite,
            error = engineState.errorMessage,
            offerVisible = if (nextStatus == TranslationStatus.TRANSLATED || engineState.isNeverTranslateSite) false else session.offerVisible,
        )
    }

    fun onCancelActiveRequest(session: TranslationSession): TranslationSession {
        return session.copy(
            status = if (session.activeProvider != null && session.toLang != null && session.pendingOnDeviceAfterRestore == null) {
                TranslationStatus.TRANSLATED
            } else {
                TranslationStatus.IDLE
            },
            activeProvider = if (session.pendingOnDeviceAfterRestore != null) null else session.activeProvider,
            pendingOnDeviceAfterRestore = null,
            pendingModelDownload = null,
            error = null,
            activeRequestId = session.activeRequestId + 1L,
        )
    }
}

class TranslationController(
    private val engine: TranslationEngine,
    private val settingsStore: BrowserSettingsStore,
    private val sessionPageTranslation: (tabId: String) -> PageTranslationController?,
    private val navigateReplacingHistory: (tabId: String, url: String) -> Unit,
    private val isNetworkMetered: () -> Boolean,
    private val onToast: (String) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    fun close() {
        scope.cancel()
    }

    private val _tabStates = MutableStateFlow<Map<String, TranslationSession>>(emptyMap())
    val tabStates: StateFlow<Map<String, TranslationSession>> = _tabStates.asStateFlow()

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

    fun refreshRuntimeSupport() {
        scope.launch {
            engine.setOfferAutomatically(settingsStore.state.value.translationOfferEnabled)
            val supported = engine.isSupported()
            _isOnDeviceSupported.value = supported
            if (supported) {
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

    fun providerAvailability(
        provider: TranslationProvider,
        isPrivate: Boolean,
        pageUrl: String,
    ): ProviderAvailability = TranslationLogic.resolveProviderAvailability(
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
        updateTabState(tabId) { current ->
            TranslationSessionReducer.onNavigated(current, url, isPrivate)
        }
    }

    fun onTabLoadFinished(tabId: String, @Suppress("UNUSED_PARAMETER") url: String, success: Boolean) {
        val current = _tabStates.value[tabId] ?: return
        val next = TranslationSessionReducer.onPageLoadFinished(current, success)
        updateTabState(tabId) { next }
        val pending = next.pendingOnDeviceAfterRestore ?: return
        if (success && pending.pageLoaded) {
            maybeRunPendingOnDevice(tabId)
        }
    }

    fun onTabEngineOffer(tabId: String) {
        val tab = _tabStates.value[tabId] ?: return
        val s = settingsStore.state.value
        val provider = defaultProvider()
        val dismissed = dismissedUrlsPerTab[tabId].orEmpty()
        val offered = offeredUrlsPerTab.getOrPut(tabId) { mutableSetOf() }
        val checkUrl = tab.originalUrl.ifBlank { tab.pageUrl }
        if (checkUrl in offered) return
        val docLang = tab.detectedLang
        val langSetting = docLang?.let { _languageSettings.value[it] } ?: TranslationLanguageSetting.OFFER
        val show = TranslationLogic.shouldShowOffer(
            offerEnabled = s.translationOfferEnabled,
            defaultProvider = provider,
            onDeviceSupported = _isOnDeviceSupported.value,
            hasDefaultProviderConsent = hasConsent(provider),
            isPrivate = tab.isPrivate,
            pageUrl = checkUrl,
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
            offered.add(checkUrl)
            updateTabState(tabId) { it.copy(offerVisible = true) }
        }
    }

    fun onTabEngineStateChanged(tabId: String, engineState: PageTranslationState) {
        updateTabState(tabId) { current ->
            TranslationSessionReducer.onEngineStateChanged(current, engineState)
        }
        val current = _tabStates.value[tabId] ?: return
        if (current.pendingOnDeviceAfterRestore?.pageLoaded == true && !current.detectedLang.isNullOrBlank()) {
            maybeRunPendingOnDevice(tabId)
        }
    }

    fun onTabClosed(tabId: String) {
        dismissedUrlsPerTab.remove(tabId)
        offeredUrlsPerTab.remove(tabId)
        _tabStates.value = _tabStates.value - tabId
    }

    fun dismissOffer(tabId: String) {
        val tab = _tabStates.value[tabId]
        val url = tab?.originalUrl?.ifBlank { tab.pageUrl }.orEmpty()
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
        if (tab.isTranslating) return
        val sourceUrl = tab.originalUrl.ifBlank { tab.pageUrl }
        val availability = providerAvailability(provider, tab.isPrivate, sourceUrl)
        if (!availability.available) {
            updateTabState(tabId) {
                it.copy(status = TranslationStatus.ERROR, error = availability.disabledReason ?: "Translation unavailable")
            }
            return
        }

        if (provider == TranslationProvider.ON_DEVICE) {
            // Switching from Yandex -> On-device: restore original page first, wait for load finish, then translate.
            if (tab.activeProvider == TranslationProvider.YANDEX && tab.isTranslated && tab.originalUrl.isNotBlank()) {
                val requestId = tab.activeRequestId + 1L
                updateTabState(tabId) {
                    it.copy(
                        activeProvider = TranslationProvider.ON_DEVICE,
                        status = TranslationStatus.TRANSLATING,
                        error = null,
                        offerVisible = false,
                        activeRequestId = requestId,
                        pendingOnDeviceAfterRestore = PendingOnDeviceTransition(
                            fromLang = fromLang,
                            toLang = toLang,
                            requestId = requestId,
                            pageLoaded = false,
                        ),
                    )
                }
                navigateReplacingHistory(tabId, tab.originalUrl)
                return
            }

            val source = fromLang.takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
                ?: tab.detectedLang
                ?: return
            startOnDeviceWithWifiCheck(tabId, source, toLang, bypassWifiWarning)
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
        if (tab.activeProvider == TranslationProvider.ON_DEVICE && tab.isTranslated) {
            val reqId = tab.activeRequestId + 1L
            updateTabState(tabId) { it.copy(activeRequestId = reqId) }
            sessionPageTranslation(tabId)?.restoreOriginal {
                if (_tabStates.value[tabId]?.activeRequestId == reqId) {
                    executeWebTranslate(tabId, provider, fromLang, toLang)
                }
            }
            return
        }
        executeWebTranslate(tabId, provider, fromLang, toLang)
    }

    fun cancelTranslation(tabId: String) {
        updateTabState(tabId) { TranslationSessionReducer.onCancelActiveRequest(it) }
    }

    private fun maybeRunPendingOnDevice(tabId: String) {
        val tab = _tabStates.value[tabId] ?: return
        val pending = tab.pendingOnDeviceAfterRestore ?: return
        if (!pending.pageLoaded || pending.requestId != tab.activeRequestId) return
        val source = pending.fromLang.takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
            ?: tab.detectedLang
            ?: return
        updateTabState(tabId) { it.copy(pendingOnDeviceAfterRestore = null) }
        startOnDeviceWithWifiCheck(tabId, source, pending.toLang, bypassWifiWarning = false)
    }

    private fun startOnDeviceWithWifiCheck(
        tabId: String,
        source: String,
        toLang: String,
        bypassWifiWarning: Boolean,
    ) {
        val requestId = (_tabStates.value[tabId]?.activeRequestId ?: 0L) + 1L
        updateTabState(tabId) { it.copy(activeRequestId = requestId) }
        scope.launch {
            if (_tabStates.value[tabId]?.activeRequestId != requestId) return@launch
            if (!bypassWifiWarning && settingsStore.state.value.translationWifiOnlyModels && isNetworkMetered()) {
                val size = engine.checkPairDownloadSize(source, toLang) ?: 0L
                if (_tabStates.value[tabId]?.activeRequestId != requestId) return@launch
                if (size > 0L) {
                    updateTabState(tabId) {
                        it.copy(
                            status = TranslationStatus.DOWNLOADING,
                            pendingModelDownload = PendingModelDownload(
                                tabId = tabId,
                                fromLang = source,
                                toLang = toLang,
                                sizeBytes = size,
                                requestId = requestId,
                            ),
                        )
                    }
                    return@launch
                }
            }
            executeOnDeviceTranslate(tabId, source, toLang, requestId)
        }
    }

    fun confirmConsent(tabId: String, allowAlways: Boolean) {
        val tab = _tabStates.value[tabId] ?: return
        val pending = tab.pendingConsent ?: return
        updateTabState(tabId) { it.copy(pendingConsent = null) }
        if (allowAlways) {
            setProviderConsent(pending.provider, true)
        }
        if (tab.activeProvider == TranslationProvider.ON_DEVICE && tab.isTranslated) {
            val reqId = tab.activeRequestId + 1L
            updateTabState(tabId) { it.copy(activeRequestId = reqId) }
            sessionPageTranslation(tabId)?.restoreOriginal {
                if (_tabStates.value[tabId]?.activeRequestId == reqId) {
                    executeWebTranslate(pending.tabId, pending.provider, pending.fromLang, pending.toLang)
                }
            }
            return
        }
        executeWebTranslate(pending.tabId, pending.provider, pending.fromLang, pending.toLang)
    }

    fun cancelConsent(tabId: String) {
        updateTabState(tabId) { it.copy(pendingConsent = null) }
    }

    fun confirmMeteredDownload(tabId: String) {
        val pending = _tabStates.value[tabId]?.pendingModelDownload ?: return
        updateTabState(tabId) { it.copy(pendingModelDownload = null) }
        executeOnDeviceTranslate(pending.tabId, pending.fromLang, pending.toLang, pending.requestId)
    }

    fun cancelMeteredDownload(tabId: String) {
        updateTabState(tabId) {
            TranslationSessionReducer.onCancelActiveRequest(it.copy(pendingModelDownload = null))
        }
    }

    private fun executeOnDeviceTranslate(
        tabId: String,
        fromLang: String,
        toLang: String,
        requestId: Long,
    ) {
        val controller = sessionPageTranslation(tabId) ?: run {
            onToast("Translation failed")
            updateTabState(tabId) { it.copy(status = TranslationStatus.ERROR, error = "Translation unavailable") }
            return
        }
        updateTabState(tabId) {
            it.copy(
                activeProvider = TranslationProvider.ON_DEVICE,
                status = TranslationStatus.TRANSLATING,
                fromLang = fromLang,
                toLang = toLang,
                error = null,
                offerVisible = false,
                activeRequestId = requestId,
            )
        }
        controller.translate(fromLang, toLang, downloadModel = true) { result ->
            if (_tabStates.value[tabId]?.activeRequestId != requestId) return@translate
            if (result.isFailure) {
                updateTabState(tabId) {
                    it.copy(
                        status = TranslationStatus.ERROR,
                        error = result.exceptionOrNull()?.message ?: "Translation failed",
                    )
                }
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
        val sourceUrl = tab.originalUrl.ifBlank { tab.pageUrl }
        val proxyUrl = WebTranslationUrlBuilder.buildUrl(
            provider = provider,
            pageUrl = sourceUrl,
            sourceLang = fromLang,
            targetLang = toLang,
        ) ?: run {
            updateTabState(tabId) {
                it.copy(
                    status = TranslationStatus.ERROR,
                    error = "Cannot translate this address with ${provider.displayName}",
                )
            }
            return
        }
        val proxyHost = runCatching { URI(proxyUrl).host }.getOrNull()
        updateTabState(tabId) {
            it.copy(
                activeProvider = provider,
                status = TranslationStatus.TRANSLATED,
                fromLang = fromLang,
                toLang = toLang,
                originalUrl = sourceUrl,
                proxyOriginHost = proxyHost,
                offerVisible = false,
                error = null,
                pendingOnDeviceAfterRestore = null,
                activeRequestId = it.activeRequestId + 1L,
            )
        }
        navigateReplacingHistory(tabId, proxyUrl)
    }

    fun restoreOriginal(tabId: String) {
        val tab = _tabStates.value[tabId] ?: return
        val provider = tab.activeProvider
        if (provider == TranslationProvider.YANDEX) {
            val orig = tab.originalUrl.takeIf { it.isNotBlank() } ?: return
            updateTabState(tabId) {
                it.copy(
                    activeProvider = null,
                    status = TranslationStatus.IDLE,
                    fromLang = null,
                    toLang = null,
                    pageUrl = orig,
                    proxyOriginHost = null,
                    error = null,
                    pendingOnDeviceAfterRestore = null,
                    activeRequestId = it.activeRequestId + 1L,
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
        updateTabState(tabId) {
            it.copy(isNeverTranslateSite = never, offerVisible = if (never) false else it.offerVisible)
        }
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

    fun applyRestoredExclusions(
        languageSettings: Map<String, String>,
        neverSites: List<String>,
        replaceMode: Boolean = false,
        onDone: (Int) -> Unit = {},
    ) {
        scope.launch {
            if (replaceMode) {
                for (code in _languageSettings.value.keys) {
                    engine.setLanguageSetting(code, TranslationLanguageSetting.OFFER)
                }
                for (host in _neverTranslateSites.value) {
                    engine.setNeverTranslateSite(host, false)
                }
            }
            var count = 0
            for ((code, name) in languageSettings) {
                val setting = runCatching { TranslationLanguageSetting.valueOf(name) }.getOrNull() ?: continue
                if (engine.setLanguageSetting(code, setting).isSuccess) count++
            }
            for (host in neverSites) {
                if (host.isNotBlank() && engine.setNeverTranslateSite(host, true).isSuccess) count++
            }
            refreshSettingsLists()
            onDone(count)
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

    fun destroy() {
        scope.cancel()
    }

    private inline fun updateTabState(tabId: String, transform: (TranslationSession) -> TranslationSession) {
        val map = _tabStates.value
        val updated = transform(map[tabId] ?: TranslationSession())
        _tabStates.value = map + (tabId to updated)
    }
}
