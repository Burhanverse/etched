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

    fun handleNavigation(req: AppLinkNavRequest): AppLinkNavOutcome {
        val now = SystemClock.elapsedRealtime()
        val siteKey = if (req.isExternalScheme) "" else AppLinkPolicy.canonicalSiteKey(req.url)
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
        val host = if (req.isExternalScheme) "" else UrlParser.displayHost(req.url)
        val rememberedKey = siteKey.ifBlank { host }
        val siteChoice = if (!req.isPrivate && rememberedKey.isNotBlank()) {
            appLinkPreferenceStore.get(profileId, rememberedKey)
        } else {
            null
        }
        val alreadyPrompted = if (!req.isExternalScheme && siteKey.isNotEmpty()) {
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
            // In ASK mode, let the page load first and prompt on page arrival (onLocationChange)
            // so the user sees the page behind the glass sheet and never gets stuck on a blank tab.
            if (decision == AppLinkDecision.ASK && !req.isPageArrival) {
                return AppLinkNavOutcome.LoadInBrowser
            }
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
                            fallbackUrl = null,
                            isHttpAppLink = true,
                        ),
                    )
                    AppLinkNavOutcome.LoadInBrowser
                }
                AppLinkDecision.STAY_IN_BROWSER,
                AppLinkDecision.USE_FALLBACK_OR_DENY,
                -> AppLinkNavOutcome.LoadInBrowser
            }
        }

        val fallback = AppLinkPolicy.parseSafeIntentFallbackUrl(req.url)
        val sanitizedIntent = buildSanitizedExternalIntent(req.url)
        val resolvedTarget = sanitizedIntent?.let { resolveExternalIntentTarget(it) }
        val scheme = req.url.substringBefore(':').lowercase()
        val displayHost = fallback?.let { UrlParser.displayHost(it) }?.takeIf { it.isNotBlank() }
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
                        AppLinkNavOutcome.LoadFallback(fallback)
                    } else {
                        onShowNoAppToast()
                        AppLinkNavOutcome.HandledExternally
                    }
                } else {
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

    private fun buildSanitizedExternalIntent(rawUri: String): Intent? {
        return try {
            if (rawUri.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME).apply {
                    if (action != null && action != Intent.ACTION_VIEW) {
                        return null
                    }
                    if (`package` == appContext.packageName) {
                        return null
                    }
                    action = Intent.ACTION_VIEW
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                    clipData = null
                    flags = (flags and (
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                        ).inv()) or Intent.FLAG_ACTIVITY_NEW_TASK
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(rawUri)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveExternalIntentTarget(intent: Intent): ResolvedAppTarget? {
        val pm = appContext.packageManager
        val genericBrowserPkgs = genericBrowserPackages(pm)
        val candidates = queryActivities(pm, intent)
            .filter { info ->
                val pkg = info.activityInfo?.packageName
                pkg != null && pkg != appContext.packageName && info.activityInfo?.exported != false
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
