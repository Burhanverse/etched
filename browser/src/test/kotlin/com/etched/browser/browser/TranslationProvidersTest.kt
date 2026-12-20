package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.NoOpPageTranslationController
import com.etched.browser.engineapi.NoOpTranslationEngine
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationProvider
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
