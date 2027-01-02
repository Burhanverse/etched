// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Privacy pref/ETP/DoH mappings adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.CosmeticHostPayload
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.EngineIdentityRules
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UserAgentPolicy
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension

internal class GeckoStorageClearController(
    private val runtimeProvider: () -> GeckoRuntime?,
) : StorageClearController {
    override fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit) {
        val rt = runtimeProvider()
        if (rt == null) {
            onComplete()
            return
        }
        var flags = 0L
        if (ClearDataOption.COOKIES in options) flags = flags or StorageController.ClearFlags.COOKIES
        if (ClearDataOption.CACHE in options) flags = flags or StorageController.ClearFlags.ALL_CACHES
        if (ClearDataOption.SITE_DATA in options) flags = flags or StorageController.ClearFlags.SITE_DATA
        if (ClearDataOption.SITE_SETTINGS in options) flags = flags or StorageController.ClearFlags.SITE_SETTINGS
        // ClearDataOption.HISTORY is stored per profile in HistoryBookmarkDb; GeckoView
        // has no history-only clear flag, so do not map it to ClearFlags.ALL (which wipes
        // cookies, DOM storage, caches, and permissions across all profiles).
        if (flags == 0L) {
            onComplete()
            return
        }
        rt.storageController.clearData(flags).accept({ onComplete() }, { onComplete() })
    }

    override fun clearForContext(contextId: String, onComplete: () -> Unit) {
        val rt = runtimeProvider()
        val clean = contextId.trim()
        if (rt == null || clean.isEmpty()) {
            onComplete()
            return
        }
        runCatching { rt.storageController.clearDataForSessionContext(clean) }
        onComplete()
    }
}

internal data class GeckoEtpSpec(
    val etpLevel: Int,
    val etpCategory: Int,
    val antiTrackingCategories: Int,
    val strictSocialTracking: Boolean,
    val emailTrackerPrivateBrowsing: Boolean,
    val queryParameterStripping: Boolean,
)

internal object GeckoPrivacyMapping {
    fun etpSpec(
        level: TrackingProtectionLevel,
        fingerprintingProtectionEnabled: Boolean,
    ): GeckoEtpSpec {
        val baseCategories = when (level) {
            TrackingProtectionLevel.STRICT -> ContentBlocking.AntiTracking.STRICT
            TrackingProtectionLevel.STANDARD ->
                ContentBlocking.AntiTracking.DEFAULT or ContentBlocking.AntiTracking.CRYPTOMINING
            TrackingProtectionLevel.OFF -> ContentBlocking.AntiTracking.NONE
        }
        val antiTracking = if (fingerprintingProtectionEnabled) {
            baseCategories or ContentBlocking.AntiTracking.FINGERPRINTING
        } else {
            baseCategories and ContentBlocking.AntiTracking.FINGERPRINTING.inv()
        }
        val etpLevel = when (level) {
            TrackingProtectionLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
            TrackingProtectionLevel.STANDARD -> ContentBlocking.EtpLevel.DEFAULT
            TrackingProtectionLevel.OFF -> ContentBlocking.EtpLevel.NONE
        }
        val etpCategory = when (level) {
            TrackingProtectionLevel.STRICT -> ContentBlocking.EtpCategory.STRICT
            TrackingProtectionLevel.STANDARD -> ContentBlocking.EtpCategory.STANDARD
            TrackingProtectionLevel.OFF -> ContentBlocking.EtpCategory.CUSTOM
        }
        return GeckoEtpSpec(
            etpLevel = etpLevel,
            etpCategory = etpCategory,
            antiTrackingCategories = antiTracking,
            strictSocialTracking = level == TrackingProtectionLevel.STRICT,
            emailTrackerPrivateBrowsing = level != TrackingProtectionLevel.OFF,
            queryParameterStripping = level == TrackingProtectionLevel.STRICT,
        )
    }

    fun cookieBehaviors(policy: CookieBlockingPolicy): Pair<Int, Int> {
        val normal = when (policy) {
            CookieBlockingPolicy.ALLOW_ALL -> ContentBlocking.CookieBehavior.ACCEPT_ALL
            CookieBlockingPolicy.BLOCK_THIRD_PARTY_TRACKERS -> ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
            CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            CookieBlockingPolicy.ISOLATE_CROSS_SITE -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            CookieBlockingPolicy.BLOCK_ALL -> ContentBlocking.CookieBehavior.ACCEPT_NONE
        }
        // Keep private tabs at least isolated (Total Cookie Protection) when normal browsing relaxes cookies.
        val privateBehavior = when (policy) {
            CookieBlockingPolicy.BLOCK_ALL -> ContentBlocking.CookieBehavior.ACCEPT_NONE
            CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            else -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        }
        return normal to privateBehavior
    }

    fun trrMode(mode: DohMode): Int = when (mode) {
        DohMode.OFF -> GeckoRuntimeSettings.TRR_MODE_DISABLED
        DohMode.AUTOMATIC -> GeckoRuntimeSettings.TRR_MODE_FIRST
        DohMode.STRICT -> GeckoRuntimeSettings.TRR_MODE_ONLY
    }

    fun validDohUriOrNull(resolverUri: String): String? {
        val trimmed = resolverUri.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) || trimmed.any { it.isWhitespace() }) {
            return null
        }
        return runCatching {
            val uri = java.net.URI(trimmed)
            if (uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) trimmed else null
        }.getOrNull()
    }
}

internal class GeckoEngineSettingsController(
    private val runtimeProvider: () -> GeckoRuntime?,
    private val getTrackingProtectionLevelState: () -> TrackingProtectionLevel = { TrackingProtectionLevel.STANDARD },
    private val setTrackingProtectionLevelState: (TrackingProtectionLevel) -> Unit,
    private val getFingerprintingProtectionState: () -> Boolean = { false },
    private val setFingerprintingProtectionState: (Boolean) -> Unit = {},
    private val setWebRtcProtectionState: (Boolean) -> Unit = {},
    private val setStrictCertificatesState: (Boolean) -> Unit = {},
    private val setAboutConfigState: (Boolean) -> Unit = {},
    private val reconcileSessionTrackingProtection: () -> Unit,
    private val setLinkCleaningState: (Boolean) -> Unit,
    private val setPopupBlockingState: (Boolean) -> Unit,
    private val setGlobalAllowlistedHostsState: (Set<String>) -> Unit,
    private val getProfileAllowlistedHosts: () -> Map<String, Set<String>>,
    private val setProfileAllowlistedHostsState: (Map<String, Set<String>>) -> Unit,
    private val getActiveAllowlistContextId: () -> String,
    private val setActiveAllowlistContextIdState: (String) -> Unit,
    private val getPrivateAllowlistedHosts: () -> Set<String>,
    private val setPrivateAllowlistedHostsState: (Set<String>) -> Unit,
    private val buildFilterPayloads: (
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
        profileAllowlist: Set<String>,
        privateAllowlist: Set<String>,
    ) -> List<JSONObject>,
    private val setPendingFilterPayloads: (List<JSONObject>) -> Unit,
    private val shieldPortProvider: () -> WebExtension.Port?,
    private val postProfileAllowlistToShield: () -> Unit,
    private val postPrivateAllowlistToShield: () -> Unit,
    private val setAutoconsentState: (Boolean) -> Unit,
    private val setCookieBannerState: (com.etched.browser.engineapi.CookieBannerMode, Set<String>) -> Unit = { mode, _ ->
        setAutoconsentState(mode != com.etched.browser.engineapi.CookieBannerMode.OFF)
    },
    private val setPrivateCookieBannerSitesOffState: (Set<String>) -> Unit = {},
    private val postCookieBannerConfigToShield: () -> Unit = {},
    private val setCosmeticFiltersState: (Boolean) -> Unit,
    private val setCosmeticHostResolverState: ((host: String) -> CosmeticHostPayload) -> Unit,
    private val setScopedCosmeticHostResolverState: ((host: String, contextId: String, isPrivate: Boolean) -> CosmeticHostPayload) -> Unit,
    private val setBackgroundAudioState: (Boolean) -> Unit,
    private val reconcileKeepMediaActive: () -> Unit,
) : EngineSettingsController {
    override fun setTrackingProtection(level: TrackingProtectionLevel) {
        setTrackingProtectionLevelState(level)
        val rt = runtimeProvider() ?: return
        val spec = GeckoPrivacyMapping.etpSpec(level, getFingerprintingProtectionState())
        rt.settings.contentBlocking
            .setEnhancedTrackingProtectionLevel(spec.etpLevel)
            .setEnhancedTrackingProtectionCategory(spec.etpCategory)
            .setAntiTracking(spec.antiTrackingCategories)
            .setStrictSocialTrackingProtection(spec.strictSocialTracking)
            .setEmailTrackerBlockingPrivateBrowsing(spec.emailTrackerPrivateBrowsing)
            .setQueryParameterStrippingEnabled(spec.queryParameterStripping)
        reconcileSessionTrackingProtection()
    }

    override fun setHttpsOnly(enabled: Boolean) {
        val rt = runtimeProvider() ?: return
        rt.settings.allowInsecureConnections =
            if (enabled) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
    }

    override fun setGlobalPrivacyControl(enabled: Boolean) {
        val rt = runtimeProvider() ?: return
        rt.settings.setGlobalPrivacyControl(enabled)
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "privacy.globalprivacycontrol.enabled",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
            GeckoPreferenceController.setGeckoPref(
                "privacy.globalprivacycontrol.functionality.enabled",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
    }

    override fun setFingerprintingProtectionEnabled(enabled: Boolean) {
        setFingerprintingProtectionState(enabled)
        val rt = runtimeProvider() ?: return
        runCatching {
            rt.settings.setFingerprintingProtection(enabled)
            rt.settings.setFingerprintingProtectionPrivateBrowsing(enabled)
        }
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "privacy.fingerprintingProtection",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
            GeckoPreferenceController.setGeckoPref(
                "privacy.trackingprotection.fingerprinting.enabled",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
        setTrackingProtection(getTrackingProtectionLevelState())
    }

    override fun setWebRtcProtectionEnabled(enabled: Boolean) {
        setWebRtcProtectionState(enabled)
        runtimeProvider() ?: return
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "media.peerconnection.ice.default_address_only",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
            GeckoPreferenceController.setGeckoPref(
                "media.peerconnection.ice.no_host",
                enabled,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
    }

    override fun setStrictCertificatesEnabled(enabled: Boolean) {
        setStrictCertificatesState(enabled)
    }

    override fun setLinkCleaningEnabled(enabled: Boolean) {
        setLinkCleaningState(enabled)
    }

    override fun setPopupBlockingEnabled(enabled: Boolean) {
        setPopupBlockingState(enabled)
    }

    override fun setRemoteDebuggingEnabled(enabled: Boolean) {
        val rt = runtimeProvider() ?: return
        runCatching { rt.settings.setRemoteDebuggingEnabled(enabled) }
    }

    override fun setAboutConfigEnabled(enabled: Boolean) {
        setAboutConfigState(enabled)
        val rt = runtimeProvider() ?: return
        runCatching { rt.settings.setAboutConfigEnabled(enabled) }
    }

    override fun setDarkThemePreference(dark: Boolean?) {
        val rt = runtimeProvider() ?: return
        rt.settings.preferredColorScheme = when (dark) {
            true -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
            false -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            null -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        }
    }

    override fun setTextZoomPercent(percent: Int) {
        val rt = runtimeProvider() ?: return
        if (percent == 100) {
            rt.settings.setAutomaticFontSizeAdjustment(true)
        } else {
            rt.settings.setAutomaticFontSizeAdjustment(false)
            rt.settings.setFontSizeFactor(percent.coerceIn(75, 200) / 100f)
        }
    }

    override fun setCookieBlockingPolicy(policy: CookieBlockingPolicy) {
        val rt = runtimeProvider() ?: return
        val (normal, privateBehavior) = GeckoPrivacyMapping.cookieBehaviors(policy)
        rt.settings.contentBlocking
            .setCookieBehavior(normal)
            .setCookieBehaviorPrivateMode(privateBehavior)
    }

    override fun updateFilterRules(
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
    ) {
        setGlobalAllowlistedHostsState(allowlistedHosts)
        reconcileSessionTrackingProtection()
        val payloads = buildFilterPayloads(
            blockedDomains,
            blockedPatterns,
            allowlistedHosts,
            getProfileAllowlistedHosts()[getActiveAllowlistContextId()].orEmpty(),
            getPrivateAllowlistedHosts(),
        )
        setPendingFilterPayloads(payloads)
        val port = shieldPortProvider() ?: return
        payloads.forEach { payload ->
            runCatching { port.postMessage(payload) }
        }
    }

    override fun setProfileAllowlists(byContextId: Map<String, Set<String>>, activeContextId: String) {
        setProfileAllowlistedHostsState(byContextId)
        setActiveAllowlistContextIdState(activeContextId.trim().ifBlank { DEFAULT_PROFILE_ID })
        reconcileSessionTrackingProtection()
        postProfileAllowlistToShield()
    }

    override fun setPrivateAllowlist(hosts: Set<String>) {
        setPrivateAllowlistedHostsState(hosts)
        reconcileSessionTrackingProtection()
        postPrivateAllowlistToShield()
    }

    override fun setActiveAllowlistContext(contextId: String) {
        val next = contextId.trim().ifBlank { DEFAULT_PROFILE_ID }
        if (getActiveAllowlistContextId() == next) return
        setActiveAllowlistContextIdState(next)
        postProfileAllowlistToShield()
    }

    override fun setAutoconsentEnabled(enabled: Boolean) {
        val mode = if (enabled) {
            com.etched.browser.engineapi.CookieBannerMode.DECLINE
        } else {
            com.etched.browser.engineapi.CookieBannerMode.OFF
        }
        setCookieBannerState(mode, emptySet())
        setAutoconsentState(enabled)
        postCookieBannerConfigToShield()
        val port = shieldPortProvider() ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "autoconsent_config")
                    put("enabled", enabled)
                    put("mode", mode.storageValue)
                },
            )
        }
    }

    override fun setCookieBannerConfig(
        mode: com.etched.browser.engineapi.CookieBannerMode,
        sitesOff: Set<String>,
    ) {
        val normalized = sitesOff.map { com.etched.browser.engineapi.cookieBannerSiteKey(it) }.filter { it.isNotEmpty() }.toSet()
        setCookieBannerState(mode, normalized)
        setAutoconsentState(mode != com.etched.browser.engineapi.CookieBannerMode.OFF)
        postCookieBannerConfigToShield()
    }

    override fun setPrivateCookieBannerSitesOff(sitesOff: Set<String>) {
        val normalized = sitesOff.map { com.etched.browser.engineapi.cookieBannerSiteKey(it) }.filter { it.isNotEmpty() }.toSet()
        setPrivateCookieBannerSitesOffState(normalized)
        postCookieBannerConfigToShield()
    }

    override fun setCosmeticFiltersEnabled(enabled: Boolean) {
        setCosmeticFiltersState(enabled)
        val port = shieldPortProvider() ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "cosmetic_config")
                    put("enabled", enabled)
                },
            )
        }
    }

    override fun setCosmeticHostResolver(resolver: (host: String) -> CosmeticHostPayload) {
        setCosmeticHostResolverState(resolver)
    }

    override fun setScopedCosmeticHostResolver(
        resolver: (host: String, contextId: String, isPrivate: Boolean) -> CosmeticHostPayload,
    ) {
        setScopedCosmeticHostResolverState(resolver)
    }

    override fun setBackgroundAudioEnabled(enabled: Boolean) {
        setBackgroundAudioState(enabled)
        reconcileKeepMediaActive()
    }

    override fun setDnsOverHttps(mode: DohMode, resolverUri: String) {
        val rt = runtimeProvider() ?: return
        val trrMode = GeckoPrivacyMapping.trrMode(mode)
        if (mode != DohMode.OFF) {
            GeckoPrivacyMapping.validDohUriOrNull(resolverUri)?.let { validUri ->
                rt.settings.setTrustedRecursiveResolverUri(validUri)
                rt.settings.setDefaultRecursiveResolverUri(validUri)
            }
        }
        rt.settings.setTrustedRecursiveResolverMode(trrMode)
    }
}

internal object GeckoRuntimePrefsHelper {
    fun applyDownloadPrefs() {
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                "browser.download.open_pdf_attachments_inline",
                false,
                GeckoPreferenceController.PREF_BRANCH_USER,
            )
        }
    }

    /**
     * Stock Firefox identity & network hygiene prefs (javap-verified against GV 162):
     * keeps resistFingerprinting OFF by default and disables speculative link prefetch storms.
     */
    fun applyIdentityPrefs(
        rt: GeckoRuntime,
        localeTags: Array<String>,
        fingerprintingProtectionEnabled: Boolean = false,
    ) {
        runCatching {
            rt.settings.setFingerprintingProtection(fingerprintingProtectionEnabled)
            rt.settings.setFingerprintingProtectionPrivateBrowsing(fingerprintingProtectionEnabled)
            rt.settings.locales = localeTags
        }
        EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS.forEach { (pref, value) ->
            runCatching {
                GeckoPreferenceController.setGeckoPref(
                    pref,
                    value,
                    GeckoPreferenceController.PREF_BRANCH_USER,
                )
            }
        }
        // Clear any persisted UA override prefs from the profile so an
        // update can never keep a stale or foreign identity (UserAgentPolicy).
        UserAgentPolicy.USER_PREFS_TO_CLEAR.forEach { pref ->
            runCatching { GeckoPreferenceController.clearGeckoUserPref(pref) }
        }
    }
}
