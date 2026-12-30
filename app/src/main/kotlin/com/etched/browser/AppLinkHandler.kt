// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.etched.browser.browser.AppLinkPreferenceStore
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.coreui.viewmodel.PendingExternalAppRequest
import com.etched.browser.engineapi.AppLinkDecision
import com.etched.browser.engineapi.AppLinkNavigationInput
import com.etched.browser.engineapi.AppLinkPolicy
import com.etched.browser.engineapi.AppLinkSiteChoice
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.enginegecko.AppLinkNavOutcome
import com.etched.browser.enginegecko.AppLinkNavRequest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal class AppLinkHandler(
    private val appContext: Context,
    private val settingsStore: BrowserSettingsStore,
    private val appLinkPreferenceStore: AppLinkPreferenceStore,
    private val profileIdForTab: (String) -> String,
    private val onPromptUser: (PendingExternalAppRequest) -> Unit,
    private val onShowNoAppToast: () -> Unit,
) {
    private data class ResolvedAppTarget(
        val label: String?,
        val packageName: String,
        val icon: Bitmap?,
    )

    @Volatile
    private var lastLaunchedUrl: String? = null

    @Volatile
    private var lastLaunchedSiteKey: String = ""

    @Volatile
    private var lastLaunchedAtMs: Long = 0L

    @Volatile
    private var bypassedTabId: String? = null

    @Volatile
    private var bypassedUrl: String? = null

    private val promptedSitesByTab = ConcurrentHashMap<String, MutableSet<String>>()

    fun allowOnceInBrowser(tabId: String?, url: String) {
        bypassedTabId = tabId
        bypassedUrl = url
    }

    fun clearTabSession(tabId: String) {
        promptedSitesByTab.remove(tabId)
    }

    fun clearAllTabSessions() {
        promptedSitesByTab.clear()
    }

    fun handleNavigation(req: AppLinkNavRequest): AppLinkNavOutcome {
        val now = SystemClock.elapsedRealtime()
        val rawExtFallback = if (req.isExternalScheme) {
            AppLinkPolicy.parseSafeIntentFallbackUrl(req.url)
        } else {
            null
        }
        // Ignore Play Store web listings as browser fallbacks and attribute the prompt to the
        // originating site (e.g. instagram.com instead of play.google.com).
        val extFallback = rawExtFallback?.takeUnless { AppLinkPolicy.isPlayStoreWebUrl(it) }
        val currentWebUrl = req.currentPageUrl?.takeIf {
            (it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)) &&
                !AppLinkPolicy.isPlayStoreWebUrl(it)
        }
        val siteKey = when {
            !req.isExternalScheme -> AppLinkPolicy.canonicalSiteKey(req.url)
            extFallback != null -> AppLinkPolicy.canonicalSiteKey(extFallback)
            currentWebUrl != null -> AppLinkPolicy.canonicalSiteKey(currentWebUrl)
            else -> ""
        }
        val recentSame = (now - lastLaunchedAtMs) <= 10_000L && (
            lastLaunchedUrl == req.url ||
                (siteKey.isNotEmpty() && siteKey == lastLaunchedSiteKey)
            )
        val bypassed = !req.isExternalScheme && bypassedTabId == req.tabId && bypassedUrl == req.url
        if (bypassed) {
            bypassedTabId = null
            bypassedUrl = null
        }

        val profileId = profileIdForTab(req.tabId).ifBlank { DEFAULT_PROFILE_ID }
        val host = when {
            !req.isExternalScheme -> UrlParser.displayHost(req.url)
            extFallback != null -> UrlParser.displayHost(extFallback)
            currentWebUrl != null -> UrlParser.displayHost(currentWebUrl)
            else -> ""
        }
        val rememberedKey = siteKey.ifBlank { host }
        val siteChoice = if (!req.isPrivate && rememberedKey.isNotBlank()) {
            appLinkPreferenceStore.get(profileId, rememberedKey)
        } else {
            null
        }
        val alreadyPrompted = if (siteKey.isNotEmpty()) {
            promptedSitesByTab[req.tabId]?.contains(siteKey) == true
        } else {
            false
        }

        val decision = AppLinkPolicy.evaluate(
            AppLinkNavigationInput(
                url = req.url,
                currentPageUrl = req.currentPageUrl,
                isPrivate = req.isPrivate,
                hasUserGesture = req.hasUserGesture,
                isDirectNavigation = req.isDirectNavigation,
                isTypedNavigation = req.isTypedNavigation,
                isRedirect = req.isRedirect,
                userInitiatedChain = req.userInitiatedChain,
                isExternalScheme = req.isExternalScheme,
                isPageArrivalCheck = req.isPageArrival,
                alreadyPromptedSiteInTab = alreadyPrompted,
                mode = settingsStore.state.value.appLinksMode,
                siteChoice = siteChoice,
                recentlyLaunchedSameUrl = recentSame,
                bypassedOnce = bypassed,
            ),
        )

        if (!req.isExternalScheme) {
            if (decision == AppLinkDecision.STAY_IN_BROWSER) {
                if (BuildConfig.DEBUG) {
                    Log.d(
                        "EtchedAppLinks",
                        "stay host=$host arrival=${req.isPageArrival} redir=${req.isRedirect} chain=${req.userInitiatedChain} prompted=$alreadyPrompted",
                    )
                }
                return AppLinkNavOutcome.LoadInBrowser
            }
            // Intercept immediately during onLoadRequest (before JS intent:// or market:// chains run)
            // and fall back to onLocationChange only if a navigation slipped past without prompting.
            val target = resolveNonBrowserAppTarget(req.url)
            if (BuildConfig.DEBUG) {
                Log.d(
                    "EtchedAppLinks",
                    "http host=$host decision=$decision arrival=${req.isPageArrival} target=${target?.packageName ?: "none"}",
                )
            }
            if (target == null) return AppLinkNavOutcome.LoadInBrowser

            return when (decision) {
                AppLinkDecision.OPEN_APP -> {
                    if (launchHttpAppLink(req.url, target.packageName, siteKey)) {
                        AppLinkNavOutcome.HandledExternally
                    } else {
                        AppLinkNavOutcome.LoadInBrowser
                    }
                }
                AppLinkDecision.ASK -> {
                    if (siteKey.isNotEmpty()) {
                        promptedSitesByTab
                            .getOrPut(req.tabId) { Collections.synchronizedSet(mutableSetOf()) }
                            .add(siteKey)
                    }
                    onPromptUser(
                        PendingExternalAppRequest(
                            uri = req.url,
                            host = rememberedKey,
                            appLabel = target.label,
                            appPackage = target.packageName,
                            appIcon = target.icon,
                            tabId = req.tabId,
                            isPrivate = req.isPrivate,
                            fallbackUrl = if (req.isPageArrival) null else req.url,
                            isHttpAppLink = true,
                        ),
                    )
                    if (req.isPageArrival) AppLinkNavOutcome.LoadInBrowser else AppLinkNavOutcome.HandledExternally
                }
                AppLinkDecision.STAY_IN_BROWSER,
                AppLinkDecision.USE_FALLBACK_OR_DENY,
                -> AppLinkNavOutcome.LoadInBrowser
            }
        }

        val fallback = extFallback
        val sanitizedIntent = buildSanitizedExternalIntent(req.url)
        val resolvedTarget = sanitizedIntent?.let { resolveExternalIntentTarget(it) }
        val scheme = req.url.substringBefore(':').lowercase()
        val displayHost = fallback?.let { UrlParser.displayHost(it) }?.takeIf { it.isNotBlank() }
            ?: currentWebUrl?.let { UrlParser.displayHost(it) }?.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(req.url).host?.lowercase().orEmpty() }.getOrDefault("")
                .takeIf { it.isNotBlank() && !req.url.startsWith("intent:", ignoreCase = true) }
            ?: ""

        if (BuildConfig.DEBUG) {
            Log.d(
                "EtchedAppLinks",
                "ext scheme=$scheme decision=$decision target=${resolvedTarget?.packageName ?: "none"} hasFallback=${fallback != null}",
            )
        }

        return when (decision) {
            AppLinkDecision.USE_FALLBACK_OR_DENY,
            AppLinkDecision.STAY_IN_BROWSER,
            -> {
                if (fallback != null) AppLinkNavOutcome.LoadFallback(fallback)
                else AppLinkNavOutcome.HandledExternally
            }
            AppLinkDecision.OPEN_APP -> {
                if (resolvedTarget != null && launchSanitizedIntent(sanitizedIntent, req.url, displayHost)) {
                    AppLinkNavOutcome.HandledExternally
                } else if (fallback != null) {
                    AppLinkNavOutcome.LoadFallback(fallback)
                } else {
                    onShowNoAppToast()
                    AppLinkNavOutcome.HandledExternally
                }
            }
            AppLinkDecision.ASK -> {
                if (resolvedTarget == null) {
                    if (fallback != null) {
                        if (siteKey.isNotEmpty()) {
                            promptedSitesByTab
                                .getOrPut(req.tabId) { Collections.synchronizedSet(mutableSetOf()) }
                                .add(siteKey)
                        }
                        AppLinkNavOutcome.LoadFallback(fallback)
                    } else {
                        onShowNoAppToast()
                        AppLinkNavOutcome.HandledExternally
                    }
                } else {
                    if (siteKey.isNotEmpty()) {
                        promptedSitesByTab
                            .getOrPut(req.tabId) { Collections.synchronizedSet(mutableSetOf()) }
                            .add(siteKey)
                    }
                    onPromptUser(
                        PendingExternalAppRequest(
                            uri = req.url,
                            host = displayHost,
                            appLabel = resolvedTarget.label,
                            appPackage = resolvedTarget.packageName,
                            appIcon = resolvedTarget.icon,
                            tabId = req.tabId,
                            isPrivate = req.isPrivate,
                            fallbackUrl = fallback,
                            isHttpAppLink = false,
                        ),
                    )
                    AppLinkNavOutcome.HandledExternally
                }
            }
        }
    }

    fun rememberChoice(tabId: String?, isPrivate: Boolean, host: String, choice: AppLinkSiteChoice) {
        if (isPrivate || host.isBlank()) return
        val profileId = if (!tabId.isNullOrBlank()) profileIdForTab(tabId) else DEFAULT_PROFILE_ID
        val key = AppLinkPolicy.canonicalSiteKey("https://$host").ifBlank { host }
        appLinkPreferenceStore.set(profileId.ifBlank { DEFAULT_PROFILE_ID }, key, choice)
    }

    fun launchRequest(req: PendingExternalAppRequest): Boolean =
        if (req.isHttpAppLink) {
            launchHttpAppLink(req.uri, req.appPackage, AppLinkPolicy.canonicalSiteKey(req.uri))
        } else {
            val intent = buildSanitizedExternalIntent(req.uri) ?: return false
            if (!req.appPackage.isNullOrBlank() && intent.`package`.isNullOrBlank()) {
                intent.`package` = req.appPackage
            }
            launchSanitizedIntent(intent, req.uri, req.host)
        }

    fun launchHttpAppLink(url: String, explicitPackage: String? = null, siteKey: String = ""): Boolean {
        val targetPkg = explicitPackage ?: resolveNonBrowserAppTarget(url)?.packageName ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                `package` = targetPkg
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            lastLaunchedUrl = url
            lastLaunchedSiteKey = siteKey.ifBlank { AppLinkPolicy.canonicalSiteKey(url) }
            lastLaunchedAtMs = SystemClock.elapsedRealtime()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun launchSanitizedIntent(intent: Intent, rawUri: String, siteKey: String): Boolean {
        return try {
            appContext.startActivity(intent)
            lastLaunchedUrl = rawUri
            lastLaunchedSiteKey = siteKey
            lastLaunchedAtMs = SystemClock.elapsedRealtime()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildSanitizedExternalIntent(rawUri: String): Intent? =
        ExternalIntentSanitizer.parse(
            rawUri = rawUri,
            ownPackageName = appContext.packageName,
            addNewTask = true,
        )

    private fun resolveExternalIntentTarget(intent: Intent): ResolvedAppTarget? {
        val pm = appContext.packageManager
        val genericBrowserPkgs = genericBrowserPackages(pm)
        val candidates = queryActivities(pm, intent)
            .filter { info ->
                val pkg = info.activityInfo?.packageName
                pkg != null &&
                    pkg != appContext.packageName &&
                    pkg != PLAY_STORE_PACKAGE &&
                    info.activityInfo?.exported != false
            }
        val preferred = candidates.firstOrNull { it.activityInfo?.packageName !in genericBrowserPkgs }
            ?: candidates.firstOrNull()
            ?: return null
        return toResolvedTarget(pm, preferred)
    }

    private fun resolveNonBrowserAppTarget(url: String): ResolvedAppTarget? {
        val pm = appContext.packageManager
        val targetIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val browserPkgs = genericBrowserPackages(pm)

        val nonBrowser = queryActivities(pm, targetIntent)
            .firstOrNull { info ->
                val pkg = info.activityInfo?.packageName
                pkg != null && pkg !in browserPkgs && info.activityInfo?.exported != false
            } ?: return null

        return toResolvedTarget(pm, nonBrowser)
    }

    private fun genericBrowserPackages(pm: PackageManager): Set<String> {
        val genericHttp = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val appBrowser = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
        return (queryActivities(pm, genericHttp) + queryActivities(pm, appBrowser))
            .mapNotNull { it.activityInfo?.packageName }
            .toSet() + appContext.packageName
    }

    private fun toResolvedTarget(pm: PackageManager, info: ResolveInfo): ResolvedAppTarget? {
        val pkg = info.activityInfo?.packageName ?: return null
        val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        val icon = runCatching { drawableToBitmap(info.loadIcon(pm)) }.getOrNull()
        return ResolvedAppTarget(label = label, packageName = pkg, icon = icon)
    }

    companion object {
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val sizePx = (48 * appContext.resources.displayMetrics.density).toInt().coerceIn(48, 144)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    @Suppress("DEPRECATION")
    private fun queryActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
}
