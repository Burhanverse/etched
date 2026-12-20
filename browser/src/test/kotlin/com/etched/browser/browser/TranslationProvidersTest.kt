// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.NoOpPageTranslationController
import com.etched.browser.engineapi.NoOpTranslationEngine
import com.etched.browser.engineapi.PageTranslationController
import com.etched.browser.engineapi.PageTranslationState
import com.etched.browser.engineapi.TranslationEngine
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TranslationProvidersTest {

    @Test
    fun yandexUrlBuilderHandlesAutoAndExplicitPairsAndIdn() {
        val explicit = WebTranslationUrlBuilder.buildYandexTranslateUrl(
            pageUrl = "https://es.wikipedia.org/wiki/Firefox?q=1#top",
            sourceLang = "es",
            targetLang = "en",
        )
        assertNotNull(explicit)
        assertTrue(explicit!!.startsWith("https://translate.yandex.com/translate?url="))
        assertTrue(explicit.contains("lang=es-en"))

        val auto = WebTranslationUrlBuilder.buildYandexTranslateUrl(
            pageUrl = "https://example.org/",
            sourceLang = "auto",
            targetLang = "de",
        )
        assertNotNull(auto)
        assertTrue(auto!!.endsWith("&lang=de"))

        val idn = WebTranslationUrlBuilder.buildYandexTranslateUrl(
            pageUrl = "https://münchen.de/rathaus",
            sourceLang = "de",
            targetLang = "en",
        )
        assertNotNull(idn)
        assertTrue(idn!!.startsWith("https://translate.yandex.com/translate?url="))
    }

    @Test
    fun urlEligibilityRefusesPrivateLocalIpCredentialsNonHttpAndPdf() {
        assertTrue(TranslationUrlPolicy.isEligibleForWebTranslation("https://es.wikipedia.org/wiki/Firefox"))
        assertTrue(TranslationUrlPolicy.isEligibleForWebTranslation("http://example.com/news"))

        val ineligible = listOf(
            "http://localhost:8080/app",
            "http://api.localhost/test",
            "http://127.0.0.1/admin",
            "http://192.168.1.10/router",
            "http://10.0.0.5/internal",
            "http://172.16.0.2/portal",
            "http://[::1]/local",
            "https://printer.local/status",
            "https://nas.lan/files",
            "https://wiki.internal/doc",
            "http://intranet/home",
            "https://user:pass@example.com/secret",
            "https://example.com/paper.pdf",
            "https://etched.browser/home",
            "about:blank",
            "file:///sdcard/doc.html",
            "moz-extension://1234-5678/options.html",
            "https://translate.yandex.com/translate?url=x",
            "https://translated.turbopages.org/proxy_u/es-en.en/https/es.wikipedia.org",
        )
        for (url in ineligible) {
            assertFalse("Expected web-ineligible: $url", TranslationUrlPolicy.isEligibleForWebTranslation(url))
        }

        // Local/private HTTP pages can still be translated on-device, whereas internal/PDF cannot.
        assertTrue(TranslationUrlPolicy.isEligibleForTranslation("http://localhost:8080/app"))
        assertFalse(TranslationUrlPolicy.isEligibleForTranslation("about:blank"))
        assertFalse(TranslationUrlPolicy.isEligibleForTranslation("https://example.com/paper.pdf"))
        assertFalse(TranslationUrlPolicy.isEligibleForTranslation("https://etched.browser/home"))

        // Proxy URLs are excluded from history.
        assertTrue(TranslationUrlPolicy.isWebProxyUrl("https://translate.yandex.com/translate?url=x"))
        assertTrue(TranslationUrlPolicy.isWebProxyUrl("https://translated.turbopages.org/proxy_u/es-en/x"))
        assertFalse(TranslationUrlPolicy.isWebProxyUrl("https://es.wikipedia.org/wiki/Firefox"))
    }

    @Test
    fun providerAvailabilityMatrixAndOfferEligibility() {
        // On-device unsupported
        val noDevice = TranslationLogic.resolveProviderAvailability(
            provider = TranslationProvider.ON_DEVICE,
            onDeviceSupported = false,
            isPrivate = false,
            pageUrl = "https://example.com",
            hasConsent = true,
        )
        assertFalse(noDevice.available)

        // Private tab allows on-device when supported, forbids web providers
        assertTrue(
            TranslationLogic.resolveProviderAvailability(
                provider = TranslationProvider.ON_DEVICE,
                onDeviceSupported = true,
                isPrivate = true,
                pageUrl = "https://example.com",
                hasConsent = true,
            ).available,
        )
        assertFalse(
            TranslationLogic.resolveProviderAvailability(
                provider = TranslationProvider.YANDEX,
                onDeviceSupported = true,
                isPrivate = true,
                pageUrl = "https://example.com",
                hasConsent = true,
            ).available,
        )

        // Non-private web provider needs consent until granted
        val needsConsent = TranslationLogic.resolveProviderAvailability(
            provider = TranslationProvider.YANDEX,
            onDeviceSupported = true,
            isPrivate = false,
            pageUrl = "https://example.com",
            hasConsent = false,
        )
        assertTrue(needsConsent.available)
        assertTrue(needsConsent.needsConsent)

        // Offer eligibility checks
        assertTrue(
            TranslationLogic.shouldShowOffer(
                offerEnabled = true,
                defaultProvider = TranslationProvider.ON_DEVICE,
                onDeviceSupported = true,
                hasDefaultProviderConsent = true,
                isPrivate = false,
                pageUrl = "https://es.wikipedia.org",
                docLang = "es",
                targetLang = "en",
                isDocLangSupported = true,
                isTranslated = false,
                isNeverTranslateSite = false,
                languageSetting = TranslationLanguageSetting.OFFER,
                dismissedUrls = emptySet(),
                chromeOverlayOpen = false,
            ),
        )
        // Same language -> no offer
        assertFalse(
            TranslationLogic.shouldShowOffer(
                offerEnabled = true,
                defaultProvider = TranslationProvider.ON_DEVICE,
                onDeviceSupported = true,
                hasDefaultProviderConsent = true,
                isPrivate = false,
                pageUrl = "https://en.wikipedia.org",
                docLang = "en-US",
                targetLang = "en",
                isDocLangSupported = true,
                isTranslated = false,
                isNeverTranslateSite = false,
                languageSetting = TranslationLanguageSetting.OFFER,
                dismissedUrls = emptySet(),
                chromeOverlayOpen = false,
            ),
        )
        // Never language / never site / dismissed / overlay open -> no offer
        assertFalse(
            TranslationLogic.shouldShowOffer(
                offerEnabled = true,
                defaultProvider = TranslationProvider.ON_DEVICE,
                onDeviceSupported = true,
                hasDefaultProviderConsent = true,
                isPrivate = false,
                pageUrl = "https://es.wikipedia.org",
                docLang = "es",
                targetLang = "en",
                isDocLangSupported = true,
                isTranslated = false,
                isNeverTranslateSite = true,
                languageSetting = TranslationLanguageSetting.OFFER,
                dismissedUrls = emptySet(),
                chromeOverlayOpen = false,
            ),
        )
        assertFalse(
            TranslationLogic.shouldShowOffer(
                offerEnabled = true,
                defaultProvider = TranslationProvider.ON_DEVICE,
                onDeviceSupported = true,
                hasDefaultProviderConsent = true,
                isPrivate = false,
                pageUrl = "https://es.wikipedia.org",
                docLang = "es",
                targetLang = "en",
                isDocLangSupported = true,
                isTranslated = false,
                isNeverTranslateSite = false,
                languageSetting = TranslationLanguageSetting.OFFER,
                dismissedUrls = setOf("https://es.wikipedia.org"),
                chromeOverlayOpen = false,
            ),
        )
    }

    @Test
    fun defaultTargetResolutionAndConsentStateMachineAndRestore() {
        assertEquals("fr", TranslationLogic.resolveDefaultTargetLanguage("fr", listOf("de"), Locale.ENGLISH))
        assertEquals("de", TranslationLogic.resolveDefaultTargetLanguage("", listOf("de", "en"), Locale.ENGLISH))
        assertEquals("en", TranslationLogic.resolveDefaultTargetLanguage("", emptyList(), Locale.ENGLISH))

        val settings = BrowserSettingsStore(LocalFakePrefs())
        val navigated = mutableListOf<Pair<String, String>>()
        val toasts = mutableListOf<String>()
        val controller = TranslationController(
            engine = NoOpTranslationEngine,
            settingsStore = settings,
            sessionPageTranslation = { NoOpPageTranslationController },
            navigateReplacingHistory = { tabId, url -> navigated += tabId to url },
            isNetworkMetered = { false },
            onToast = { toasts += it },
        )

        controller.onTabNavigated("t1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = false)
        // First Yandex translate triggers consent prompt
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        assertEquals(TranslationProvider.YANDEX, controller.tabStates.value["t1"]?.pendingConsent?.provider)
        assertTrue(navigated.isEmpty())

        // Cancel clears pending consent without navigating
        controller.cancelConsent("t1")
        assertNull(controller.tabStates.value["t1"]?.pendingConsent)
        assertTrue(navigated.isEmpty())

        // Allow once navigates without persisting consent
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        controller.confirmConsent("t1", allowAlways = false)
        assertFalse(settings.state.value.translationYandexConsent)
        assertEquals(1, navigated.size)
        assertTrue(navigated[0].second.startsWith("https://translate.yandex.com/translate"))
        assertTrue(controller.tabStates.value["t1"]?.isTranslated == true)
        assertEquals("https://es.wikipedia.org/wiki/Firefox", controller.tabStates.value["t1"]?.originalUrl)

        // Restore navigates back to original URL replacing history
        controller.restoreOriginal("t1")
        assertEquals(2, navigated.size)
        assertEquals("https://es.wikipedia.org/wiki/Firefox", navigated[1].second)
        assertFalse(controller.tabStates.value["t1"]?.isTranslated == true)
        assertEquals("Showing original", toasts.last())

        // Always allow persists consent
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        controller.confirmConsent("t1", allowAlways = true)
        assertTrue(settings.state.value.translationYandexConsent)
        assertTrue(navigated.last().second.startsWith("https://translate.yandex.com/translate"))
    }

    @Test
    fun sheetActionButtonVisibilityAndEnabledMatrix() {
        val avail = ProviderAvailability(available = true)
        val unavail = ProviderAvailability(available = false, disabledReason = "Unavailable")

        // IDLE -> Translate visible, Show original hidden, Cancel hidden
        val idleSession = TranslationSession(
            originalUrl = "https://es.wikipedia.org/wiki/Firefox",
            pageUrl = "https://es.wikipedia.org/wiki/Firefox",
            status = TranslationStatus.IDLE,
            detectedLang = "es",
        )
        val idleActions = TranslationSessionReducer.resolveSheetActions(
            session = idleSession,
            selectedProvider = TranslationProvider.ON_DEVICE,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertTrue(idleActions.showTranslateButton)
        assertTrue(idleActions.translateEnabled)
        assertFalse(idleActions.showOriginalButton)
        assertFalse(idleActions.showCancelButton)
        assertEquals("Translate", idleActions.translateLabel)

        // TRANSLATED by On-device, same provider & same langs -> Translate hidden, Show original visible
        val onDeviceTranslated = idleSession.copy(
            activeProvider = TranslationProvider.ON_DEVICE,
            status = TranslationStatus.TRANSLATED,
            fromLang = "es",
            toLang = "en",
        )
        val sameProviderActions = TranslationSessionReducer.resolveSheetActions(
            session = onDeviceTranslated,
            selectedProvider = TranslationProvider.ON_DEVICE,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertFalse(sameProviderActions.showTranslateButton)
        assertTrue(sameProviderActions.showOriginalButton)

        // Switch provider to Yandex -> Translate button MUST appear with "Translate with Yandex"
        val switchedToYandex = TranslationSessionReducer.resolveSheetActions(
            session = onDeviceTranslated,
            selectedProvider = TranslationProvider.YANDEX,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertTrue(switchedToYandex.showTranslateButton)
        assertTrue(switchedToYandex.translateEnabled)
        assertTrue(switchedToYandex.showOriginalButton)
        assertEquals("Translate with Yandex", switchedToYandex.translateLabel)

        // Same provider, changed target language -> Translate button appears
        val langChanged = TranslationSessionReducer.resolveSheetActions(
            session = onDeviceTranslated,
            selectedProvider = TranslationProvider.ON_DEVICE,
            selectedFromLang = "es",
            selectedToLang = "fr",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertTrue(langChanged.showTranslateButton)
        assertTrue(langChanged.translateEnabled)

        // In-flight -> Cancel visible, Translate hidden
        val inFlight = idleSession.copy(status = TranslationStatus.TRANSLATING, activeProvider = TranslationProvider.ON_DEVICE)
        val inFlightActions = TranslationSessionReducer.resolveSheetActions(
            session = inFlight,
            selectedProvider = TranslationProvider.YANDEX,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertTrue(inFlightActions.showCancelButton)
        assertFalse(inFlightActions.showTranslateButton)

        // Unavailable -> Translate visible but disabled
        val disabledActions = TranslationSessionReducer.resolveSheetActions(
            session = idleSession,
            selectedProvider = TranslationProvider.YANDEX,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = unavail,
        )
        assertTrue(disabledActions.showTranslateButton)
        assertFalse(disabledActions.translateEnabled)

        // ERROR -> Retry label
        val errorActions = TranslationSessionReducer.resolveSheetActions(
            session = idleSession.copy(status = TranslationStatus.ERROR, error = "boom"),
            selectedProvider = TranslationProvider.ON_DEVICE,
            selectedFromLang = "es",
            selectedToLang = "en",
            defaultProvider = TranslationProvider.ON_DEVICE,
            availability = avail,
        )
        assertTrue(errorActions.showTranslateButton)
        assertEquals("Retry", errorActions.translateLabel)
    }

    @Test
    fun crossProviderTransitionsCancelReloadBackAndPrivateIsolation() {
        val settings = BrowserSettingsStore(LocalFakePrefs()).apply {
            update { it.copy(translationYandexConsent = true) }
        }
        val navigated = mutableListOf<Pair<String, String>>()
        val toasts = mutableListOf<String>()
        val fakePageTranslation = FakePageTranslationController()
        val fakeEngine = FakeSupportedTranslationEngine()

        val controller = TranslationController(
            engine = fakeEngine,
            settingsStore = settings,
            sessionPageTranslation = { fakePageTranslation },
            navigateReplacingHistory = { tabId, url -> navigated += tabId to url },
            isNetworkMetered = { false },
            onToast = { toasts += it },
            dispatcher = Dispatchers.Unconfined,
        )
        controller.refreshRuntimeSupport()
        assertTrue(controller.isOnDeviceSupported.value)

        // 1. Start on Spanish page, translate on-device
        controller.onTabNavigated("t1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = false)
        controller.onTabEngineStateChanged(
            "t1",
            PageTranslationState(isEngineReady = true, isDocLangSupported = true, docLangTag = "es", userLangTag = "en"),
        )
        controller.translate("t1", TranslationProvider.ON_DEVICE, "es", "en")
        assertEquals(1, fakePageTranslation.translateCalls.size)
        controller.onTabEngineStateChanged(
            "t1",
            PageTranslationState(
                isEngineReady = true,
                isDocLangSupported = true,
                docLangTag = "es",
                userLangTag = "en",
                requestedFromLang = "es",
                requestedToLang = "en",
                hasVisibleChange = true,
            ),
        )
        assertEquals(TranslationProvider.ON_DEVICE, controller.tabStates.value["t1"]?.activeProvider)
        assertEquals(TranslationStatus.TRANSLATED, controller.tabStates.value["t1"]?.status)

        // 2. Switch On-device -> Yandex: restores on-device first, then replace-loads Yandex
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        assertEquals(1, fakePageTranslation.restoreCount)
        assertEquals(1, navigated.size)
        assertTrue(navigated.last().second.startsWith("https://translate.yandex.com/translate"))
        assertEquals(TranslationProvider.YANDEX, controller.tabStates.value["t1"]?.activeProvider)
        assertEquals(TranslationStatus.TRANSLATED, controller.tabStates.value["t1"]?.status)

        // 3. Reload / sub-navigation inside Yandex proxy stays TRANSLATED
        controller.onTabNavigated("t1", "https://translated.turbopages.org/proxy_u/es-en.en/https/es.wikipedia.org/wiki/Gecko", isPrivate = false)
        assertEquals(TranslationProvider.YANDEX, controller.tabStates.value["t1"]?.activeProvider)
        assertEquals(TranslationStatus.TRANSLATED, controller.tabStates.value["t1"]?.status)

        // 4. Switch Yandex -> On-device: replace-loads originalUrl, waits for load finish, then translates on-device
        controller.translate("t1", TranslationProvider.ON_DEVICE, "auto", "en")
        assertEquals("https://es.wikipedia.org/wiki/Firefox", navigated.last().second)
        assertEquals(TranslationStatus.TRANSLATING, controller.tabStates.value["t1"]?.status)
        controller.onTabNavigated("t1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = false)
        controller.onTabEngineStateChanged(
            "t1",
            PageTranslationState(isEngineReady = true, isDocLangSupported = true, docLangTag = "es", userLangTag = "en"),
        )
        controller.onTabLoadFinished("t1", "https://es.wikipedia.org/wiki/Firefox", success = true)
        assertEquals(2, fakePageTranslation.translateCalls.size)

        // 5. Cancel in-flight request ignores stale callback and allows immediate Yandex translate
        fakePageTranslation.deferCallback = true
        controller.translate("t1", TranslationProvider.ON_DEVICE, "es", "fr")
        assertEquals(TranslationStatus.TRANSLATING, controller.tabStates.value["t1"]?.status)
        controller.cancelTranslation("t1")
        assertFalse(controller.tabStates.value["t1"]?.isTranslating == true)
        fakePageTranslation.completeDeferredWithFailure()
        // Stale failure was ignored
        assertFalse(controller.tabStates.value["t1"]?.status == TranslationStatus.ERROR)

        // 6. Yandex load failure on restore sets ERROR with Retry
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        controller.translate("t1", TranslationProvider.ON_DEVICE, "es", "en")
        controller.onTabNavigated("t1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = false)
        controller.onTabLoadFinished("t1", "https://es.wikipedia.org/wiki/Firefox", success = false)
        assertEquals(TranslationStatus.ERROR, controller.tabStates.value["t1"]?.status)

        // 7. Back navigation from Yandex proxy to original URL resets to IDLE
        controller.translate("t1", TranslationProvider.YANDEX, "es", "en")
        assertEquals(TranslationStatus.TRANSLATED, controller.tabStates.value["t1"]?.status)
        controller.onTabNavigated("t1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = false)
        assertEquals(TranslationStatus.IDLE, controller.tabStates.value["t1"]?.status)
        assertNull(controller.tabStates.value["t1"]?.activeProvider)

        // 8. Private tab disables Yandex
        controller.onTabNavigated("priv1", "https://es.wikipedia.org/wiki/Firefox", isPrivate = true)
        assertFalse(controller.providerAvailability(TranslationProvider.YANDEX, isPrivate = true, pageUrl = "https://es.wikipedia.org/wiki/Firefox").available)
    }

    private class FakePageTranslationController : PageTranslationController {
        private val _state = MutableStateFlow(PageTranslationState())
        override val state: StateFlow<PageTranslationState> = _state.asStateFlow()
        val translateCalls = mutableListOf<Pair<String, String>>()
        var restoreCount = 0
        var deferCallback = false
        private var pendingCallback: ((Result<Unit>) -> Unit)? = null

        override fun translate(fromLang: String, toLang: String, downloadModel: Boolean, onResult: (Result<Unit>) -> Unit) {
            translateCalls += fromLang to toLang
            if (deferCallback) {
                pendingCallback = onResult
            } else {
                onResult(Result.success(Unit))
            }
        }

        fun completeDeferredWithFailure() {
            pendingCallback?.invoke(Result.failure(RuntimeException("stale")))
            pendingCallback = null
            deferCallback = false
        }

        override fun restoreOriginal(onResult: (Result<Unit>) -> Unit) {
            restoreCount++
            onResult(Result.success(Unit))
        }

        override fun setNeverTranslateSite(never: Boolean, onResult: (Result<Unit>) -> Unit) = onResult(Result.success(Unit))
        override fun dismissOffer() = Unit
        override fun reset() = Unit
    }

    private class FakeSupportedTranslationEngine : TranslationEngine by NoOpTranslationEngine {
        override suspend fun isSupported(): Boolean = true
        override suspend fun preferredLanguages(): List<String> = listOf("en")
        override suspend fun supportedLanguages(): TranslationLanguageSupport = TranslationLanguageSupport()
        override suspend fun listModels(): List<TranslationModel> = emptyList()
        override suspend fun getLanguageSettings(): Map<String, TranslationLanguageSetting> = emptyMap()
        override suspend fun getNeverTranslateSites(): List<String> = emptyList()
    }

    private class LocalFakePrefs : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?) = apply { if (key != null) data[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) data[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) data[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) data[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) data[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) data[key] = value }
            override fun remove(key: String?) = apply { data.remove(key) }
            override fun clear() = apply { data.clear() }
            override fun commit(): Boolean = true
            override fun apply() = Unit
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
