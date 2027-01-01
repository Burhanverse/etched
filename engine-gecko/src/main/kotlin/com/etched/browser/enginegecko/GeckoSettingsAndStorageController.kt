// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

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

internal class GeckoEngineSettingsController(
    private val runtimeProvider: () -> GeckoRuntime?,
    private val setTrackingProtectionLevelState: (TrackingProtectionLevel) -> Unit,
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
        val etp = when (level) {
            TrackingProtectionLevel.OFF -> ContentBlocking.EtpLevel.NONE
            TrackingProtectionLevel.STANDARD -> ContentBlocking.EtpLevel.DEFAULT
            TrackingProtectionLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
        }
        rt.settings.contentBlocking.setEnhancedTrackingProtectionLevel(etp)
        rt.settings.contentBlocking.setQueryParameterStrippingEnabled(
            level == TrackingProtectionLevel.STRICT,
        )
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
    }

    override fun setLinkCleaningEnabled(enabled: Boolean) {
        setLinkCleaningState(enabled)
    }

    override fun setPopupBlockingEnabled(enabled: Boolean) {
        setPopupBlockingState(enabled)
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
        val behavior = when (policy) {
            CookieBlockingPolicy.ALLOW_ALL -> ContentBlocking.CookieBehavior.ACCEPT_ALL
            CookieBlockingPolicy.BLOCK_THIRD_PARTY_TRACKERS -> ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
            CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            CookieBlockingPolicy.ISOLATE_CROSS_SITE -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            CookieBlockingPolicy.BLOCK_ALL -> ContentBlocking.CookieBehavior.ACCEPT_NONE
        }
        rt.settings.contentBlocking.setCookieBehavior(behavior)
        rt.settings.contentBlocking.setCookieBehaviorPrivateMode(behavior)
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
        val trrMode = when (mode) {
            DohMode.OFF -> GeckoRuntimeSettings.TRR_MODE_OFF
            DohMode.AUTOMATIC -> GeckoRuntimeSettings.TRR_MODE_FIRST
            DohMode.STRICT -> GeckoRuntimeSettings.TRR_MODE_ONLY
        }
        if (mode != DohMode.OFF && resolverUri.isNotBlank()) {
            rt.settings.setTrustedRecursiveResolverUri(resolverUri)
            rt.settings.setDefaultRecursiveResolverUri(resolverUri)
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
    fun applyIdentityPrefs(rt: GeckoRuntime, localeTags: Array<String>) {
        runCatching {
            rt.settings.setFingerprintingProtection(false)
            rt.settings.setFingerprintingProtectionPrivateBrowsing(false)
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
