// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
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

internal class AppLinkHandler(
    private val appContext: Context,
    private val settingsStore: BrowserSettingsStore,
    private val appLinkPreferenceStore: AppLinkPreferenceStore,
    private val profileIdForTab: (String) -> String,
    private val onPromptUser: (PendingExternalAppRequest) -> Unit,
    private val onShowNoAppToast: () -> Unit,
) {
    private data class ResolvedAppTarget(val label: String?, val packageName: String)

    @Volatile
    private var lastLaunchedUrl: String? = null

    @Volatile
    private var lastLaunchedAtMs: Long = 0L

    @Volatile
    private var bypassedTabId: String? = null

    @Volatile
    private var bypassedUrl: String? = null

    fun allowOnceInBrowser(tabId: String?, url: String) {
        bypassedTabId = tabId
        bypassedUrl = url
    }

    fun handleNavigation(req: AppLinkNavRequest): AppLinkNavOutcome {
        val now = SystemClock.elapsedRealtime()
        val recentSame = lastLaunchedUrl == req.url && (now - lastLaunchedAtMs) <= 5_000L
        val bypassed = !req.isExternalScheme && bypassedTabId == req.tabId && bypassedUrl == req.url
        if (bypassed) {
            bypassedTabId = null
            bypassedUrl = null
        }

        val profileId = profileIdForTab(req.tabId).ifBlank { DEFAULT_PROFILE_ID }
        val host = if (req.isExternalScheme) "" else UrlParser.displayHost(req.url)
        val siteChoice = if (!req.isPrivate && host.isNotBlank()) {
            appLinkPreferenceStore.get(profileId, host)
        } else {
            null
        }

        val decision = AppLinkPolicy.evaluate(
            AppLinkNavigationInput(
                url = req.url,
                currentPageUrl = req.currentPageUrl,
                isPrivate = req.isPrivate,
                hasUserGesture = req.hasUserGesture,
                isDirectNavigation = req.isDirectNavigation,
                isRedirect = req.isRedirect,
                isExternalScheme = req.isExternalScheme,
                mode = settingsStore.state.value.appLinksMode,
                siteChoice = siteChoice,
                recentlyLaunchedSameUrl = recentSame,
                bypassedOnce = bypassed,
            ),
        )

        val fallback = if (req.isExternalScheme) {
            AppLinkPolicy.parseSafeIntentFallbackUrl(req.url)
        } else {
            null
        }

        if (!req.isExternalScheme) {
            if (decision == AppLinkDecision.STAY_IN_BROWSER) {
                return AppLinkNavOutcome.LoadInBrowser
            }
            val target = resolveNonBrowserAppTarget(req.url) ?: return AppLinkNavOutcome.LoadInBrowser
            return when (decision) {
                AppLinkDecision.OPEN_APP -> {
                    if (launchHttpAppLink(req.url)) {
                        AppLinkNavOutcome.HandledExternally
                    } else {
                        AppLinkNavOutcome.LoadInBrowser
                    }
                }
                AppLinkDecision.ASK -> {
                    onPromptUser(
                        PendingExternalAppRequest(
                            uri = req.url,
                            host = host,
                            appLabel = target.label,
                            tabId = req.tabId,
                            isPrivate = req.isPrivate,
                            fallbackUrl = null,
                            isHttpAppLink = true,
                        ),
                    )
                    AppLinkNavOutcome.HandledExternally
                }
                AppLinkDecision.STAY_IN_BROWSER,
                AppLinkDecision.USE_FALLBACK_OR_DENY,
                -> AppLinkNavOutcome.LoadInBrowser
            }
        }

        return when (decision) {
            AppLinkDecision.USE_FALLBACK_OR_DENY,
            AppLinkDecision.STAY_IN_BROWSER,
            -> {
                if (fallback != null) AppLinkNavOutcome.LoadFallback(fallback)
                else AppLinkNavOutcome.HandledExternally
            }
            AppLinkDecision.OPEN_APP -> {
                if (launchExternalIntentUri(req.url)) {
                    AppLinkNavOutcome.HandledExternally
                } else if (fallback != null) {
                    AppLinkNavOutcome.LoadFallback(fallback)
                } else {
                    onShowNoAppToast()
                    AppLinkNavOutcome.HandledExternally
                }
            }
            AppLinkDecision.ASK -> {
                onPromptUser(
                    PendingExternalAppRequest(
                        uri = req.url,
                        host = host,
                        appLabel = null,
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

    fun rememberChoice(tabId: String?, isPrivate: Boolean, host: String, choice: AppLinkSiteChoice) {
        if (isPrivate || host.isBlank()) return
        val profileId = if (!tabId.isNullOrBlank()) profileIdForTab(tabId) else DEFAULT_PROFILE_ID
        appLinkPreferenceStore.set(profileId.ifBlank { DEFAULT_PROFILE_ID }, host, choice)
    }

    fun launchRequest(req: PendingExternalAppRequest): Boolean =
        if (req.isHttpAppLink) {
            launchHttpAppLink(req.uri)
        } else {
            launchExternalIntentUri(req.uri)
        }

    fun launchHttpAppLink(url: String): Boolean {
        val target = resolveNonBrowserAppTarget(url) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                `package` = target.packageName
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER
                    } else {
                        0
                    }
            }
            appContext.startActivity(intent)
            lastLaunchedUrl = url
            lastLaunchedAtMs = SystemClock.elapsedRealtime()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun launchExternalIntentUri(rawUri: String): Boolean {
        return try {
            val viewIntent = if (rawUri.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME).apply {
                    if (action != null && action != Intent.ACTION_VIEW) {
                        throw SecurityException("Unsupported external action")
                    }
                    if (`package` == appContext.packageName) {
                        throw SecurityException("Self-targeting intent rejected")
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
            appContext.startActivity(viewIntent)
            lastLaunchedUrl = rawUri
            lastLaunchedAtMs = SystemClock.elapsedRealtime()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveNonBrowserAppTarget(url: String): ResolvedAppTarget? {
        val pm = appContext.packageManager
        val targetIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val genericBrowserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val browserPkgs = queryActivities(pm, genericBrowserIntent)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet() + appContext.packageName

        val nonBrowser = queryActivities(pm, targetIntent)
            .firstOrNull { info ->
                val pkg = info.activityInfo?.packageName
                pkg != null && pkg !in browserPkgs && info.activityInfo?.exported != false
            } ?: return null

        val label = runCatching { nonBrowser.loadLabel(pm)?.toString()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
        val pkg = nonBrowser.activityInfo?.packageName ?: return null
        return ResolvedAppTarget(label = label, packageName = pkg)
    }

    @Suppress("DEPRECATION")
    private fun queryActivities(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
}
