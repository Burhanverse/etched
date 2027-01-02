// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.AppLinkPolicy
import com.etched.browser.engineapi.BlockedNavigationEvent
import com.etched.browser.engineapi.BlockedNavigationKind
import com.etched.browser.engineapi.ErrorPageHtml
import com.etched.browser.engineapi.LinkCleaner
import com.etched.browser.engineapi.LoadErrorKind
import com.etched.browser.engineapi.LoadErrorReason
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.PageLoadEventKind
import com.etched.browser.engineapi.PopupBlockingPolicy
import com.etched.browser.engineapi.StartupStateResolver
import com.etched.browser.engineapi.UrlClassification
import com.etched.browser.engineapi.UrlParser
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError

internal fun buildGeckoNavigationDelegate(
    host: GeckoSessionWrapper,
): GeckoSession.NavigationDelegate = object : GeckoSession.NavigationDelegate {
    override fun onLocationChange(
        session: GeckoSession,
        url: String?,
        perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
        hasUserGesture: Boolean,
    ) {
        val cleanUrl = url ?: return
        if (StartupStateResolver.shouldIgnoreInitialBlankCallback(
                cleanUrl,
                host.pendingNonBlankTargetUrl,
            )
        ) {
            return
        }
        if (!StartupStateResolver.isBlankStartUrl(cleanUrl)) {
            host.pendingNonBlankTargetUrl = null
            host.nonBlankNavigationStarted = false
        }
        val previousUrl = host.lastUrl
        val changed = cleanUrl != previousUrl
        val sameDoc = host.isSameDocumentNavigation(previousUrl, cleanUrl)
        if (changed) {
            host.promptQueue.cancelForTab(host.tabId)
            host.onCancelTabPermissions(host.tabId)
            host.promptAbuserDetector.reset()
            host.invalidateMediaForNavigationOrReset()
            host.translationController.reset()
        }
        if (cleanUrl != host.committedUrl) {
            val committedChangedDoc = !host.isSameDocumentNavigation(host.committedUrl, cleanUrl)
            host.committedUrl = cleanUrl
            if (committedChangedDoc) {
                host.isCommittedPageLoading = host.isPageLoading
                if (host.isPageLoading) host.committedPageFinishedAtMs = 0L
            }
        }
        host.lastUrl = cleanUrl
        host.linkCleaner.pageCommitted(cleanUrl)
        if (cleanUrl != "about:blank" && cleanUrl != "about:empty") {
            host.pendingOpenerUrl = null
        }
        if (!UrlParser.isExtensionPage(cleanUrl)) {
            host.extensionSessionOrigin = null
        }
        host.listener.onStateChanged(host.tabId) { it.copy(url = cleanUrl, errorMessage = null) }
        host.listener.onPageLoadEvent(
            host.tabId,
            PageLoadEvent(
                kind = PageLoadEventKind.LOCATION_CHANGE,
                url = cleanUrl,
                isSameDocument = sameDoc,
            ),
        )
        host.listener.onPageNavigationCommitted(host.tabId, cleanUrl)
        if (changed) {
            host.requestThemeProbeCallback()
        }
        if (changed && !sameDoc &&
            (cleanUrl.startsWith("http://", ignoreCase = true) ||
                cleanUrl.startsWith("https://", ignoreCase = true))
        ) {
            val inLinkChain = host.linkChainActive &&
                (SystemClock.elapsedRealtime() - host.linkChainStartedAtMs) <= 15_000L
            val siteKey = AppLinkPolicy.canonicalSiteKey(cleanUrl)
            val isTyped = host.typedNavActive && siteKey.isNotEmpty() && siteKey == host.typedNavSiteKey
            if (!isTyped && (hasUserGesture || inLinkChain)) {
                val outcome = host.onAppLinkNavigation(
                    AppLinkNavRequest(
                        tabId = host.tabId,
                        url = cleanUrl,
                        currentPageUrl = previousUrl,
                        isPrivate = host.isPrivate,
                        hasUserGesture = hasUserGesture,
                        isDirectNavigation = false,
                        isTypedNavigation = false,
                        isRedirect = false,
                        userInitiatedChain = inLinkChain || hasUserGesture,
                        isExternalScheme = false,
                        isPageArrival = true,
                    ),
                )
                if (outcome is AppLinkNavOutcome.LoadFallback) {
                    host.wrapperMainHandler.post {
                        if (!host.isClosed && session.isOpen) {
                            host.lastDispatchedLoadUrl = outcome.url
                            session.loadUri(outcome.url)
                        }
                    }
                }
            }
        }
    }

    override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
        host.listener.onStateChanged(host.tabId) { it.copy(canGoBack = canGoBack) }
    }

    override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
        host.listener.onStateChanged(host.tabId) { it.copy(canGoForward = canGoForward) }
    }

    override fun onLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny> {
        val trigger = request.triggerUri
        if (AmoOriginPolicy.isAmoXpiUrl(request.uri) &&
            (trigger == null || AmoOriginPolicy.isAmoOrigin(trigger))
        ) {
            host.onAmoXpiRequested(request.uri)
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        val classifiedUri = UrlParser.classify(request.uri)
        val isCustomAppScheme = classifiedUri is UrlClassification.UnknownScheme &&
            AppLinkPolicy.isAllowedCustomAppScheme(classifiedUri.scheme)
        val inLinkChainNow = host.linkChainActive &&
            (SystemClock.elapsedRealtime() - host.linkChainStartedAtMs) <= 15_000L
        if (classifiedUri is UrlClassification.ExternalIntent || isCustomAppScheme) {
            if (request.hasUserGesture || inLinkChainNow) {
                val callback = host.onAppLinkNavigation
                val outcome = callback(
                    AppLinkNavRequest(
                        tabId = host.tabId,
                        url = request.uri,
                        currentPageUrl = host.effectivePageUrl(),
                        isPrivate = host.isPrivate,
                        hasUserGesture = request.hasUserGesture,
                        isDirectNavigation = request.isDirectNavigation,
                        isTypedNavigation = false,
                        isRedirect = request.isRedirect,
                        userInitiatedChain = inLinkChainNow,
                        isExternalScheme = true,
                        isPageArrival = false,
                    ),
                )
                when (outcome) {
                    AppLinkNavOutcome.LoadInBrowser -> host.onExternalUriRequested(request.uri)
                    AppLinkNavOutcome.HandledExternally -> Unit
                    is AppLinkNavOutcome.LoadFallback -> {
                        host.wrapperMainHandler.post {
                            if (!host.isClosed && session.isOpen) {
                                host.lastDispatchedLoadUrl = outcome.url
                                session.loadUri(outcome.url)
                            }
                        }
                    }
                }
            }
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        val allowed = UrlParser.isSafeNavigationUrl(
            url = request.uri,
            fromUserGesture = request.hasUserGesture,
            isDirectNavigation = request.isDirectNavigation,
            triggerUri = request.triggerUri,
            currentPageUrl = host.effectivePageUrl(),
            extensionSessionOrigin = host.extensionSessionOrigin,
            allowAboutConfig = host.isAboutConfigAllowed(),
        )
        if (host.isDebug && !allowed) {
            val scheme = request.uri.substringBefore(':').lowercase().take(24)
            val triggerScheme = request.triggerUri?.substringBefore(':')?.lowercase()?.take(24) ?: "null"
            Log.d(
                "EtchedNav",
                "DENY scheme=$scheme trigger=$triggerScheme direct=${request.isDirectNavigation} gesture=${request.hasUserGesture} target=${request.target}",
            )
        }
        if (!allowed) return GeckoResult.fromValue(AllowOrDeny.DENY)
        if (!host.listener.shouldAllowTopLevelNavigation(host.tabId, request.uri, request.isRedirect)) {
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        val isHttp = request.uri.startsWith("http://", ignoreCase = true) ||
            request.uri.startsWith("https://", ignoreCase = true)
        if (isHttp && request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
            val cleanedUrl = host.linkCleaner.cleaned(request.uri, host.isLinkCleaningAllowed)
            if (cleanedUrl != null && cleanedUrl != request.uri) {
                val wasLoading = host.isPageLoading
                host.wrapperMainHandler.post {
                    if (!host.isClosed && session.isOpen) {
                        host.pendingRedirectStart = wasLoading
                        host.lastDispatchedLoadUrl = cleanedUrl
                        session.loadUri(cleanedUrl)
                    }
                }
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }
        }
        if (isHttp && request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
            if (request.hasUserGesture) {
                host.lastGestureAtMs = SystemClock.elapsedRealtime()
            }
            val allowedOnce = host.oneShotAllowedRedirectUrl
            if (allowedOnce != null && LinkCleaner.sameAddress(allowedOnce, request.uri)) {
                host.oneShotAllowedRedirectUrl = null
            } else if (!request.isDirectNavigation && !request.hasUserGesture) {
                // Use committed state because GeckoView may fire onPageStart (overwriting
                // lastUrl, isPageLoading, and pageFinishedAtMs) before onLoadRequest.
                val pageUrl = host.committedUrl.takeUnless {
                    it.isBlank() || it == "about:blank" || it == "about:empty"
                } ?: host.effectivePageUrl().orEmpty()
                val pageHost = UrlParser.displayHost(pageUrl).ifBlank { null }
                if (!UrlParser.isExtensionPage(pageUrl) && host.isPopupBlockingAllowed(pageHost)) {
                    val effectiveTouchAt = maxOf(host.lastTouchAtProvider(), host.lastGestureAtMs)
                    if (PopupBlockingPolicy.blocksRedirect(
                            fromUrl = pageUrl,
                            toUrl = request.uri,
                            navigationInFlight = host.isCommittedPageLoading,
                            pageFinishedAt = host.committedPageFinishedAtMs,
                            lastTouchAt = effectiveTouchAt,
                            appLoadAt = host.appLoadAtMs,
                            now = SystemClock.elapsedRealtime(),
                        )
                    ) {
                        if (host.isDebug) {
                            Log.d(
                                "EtchedPopup",
                                "onLoadRequest blocked redirect targetHost=${UrlParser.displayHost(request.uri)}",
                            )
                        }
                        if (host.committedUrl.isNotBlank()) {
                            host.lastUrl = host.committedUrl
                            host.listener.onStateChanged(host.tabId) { it.copy(url = host.committedUrl) }
                        }
                        host.listener.onNavigationBlocked(
                            host.tabId,
                            BlockedNavigationEvent(
                                url = request.uri,
                                kind = BlockedNavigationKind.REDIRECT,
                                message = PopupBlockingPolicy.redirectBlockedMessage(request.uri),
                            ),
                        )
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
            }
        }
        val isTopLevel = request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT ||
            request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW
        if (isHttp && isTopLevel) {
            val reqSiteKey = AppLinkPolicy.canonicalSiteKey(request.uri)
            if (request.isDirectNavigation) {
                host.typedNavActive = true
                host.typedNavSiteKey = reqSiteKey
                host.linkChainActive = false
            } else if (request.hasUserGesture && !request.isRedirect) {
                host.typedNavActive = false
                host.typedNavSiteKey = ""
                host.linkChainActive = true
                host.linkChainStartedAtMs = SystemClock.elapsedRealtime()
            }
            val inLinkChain = host.linkChainActive &&
                (SystemClock.elapsedRealtime() - host.linkChainStartedAtMs) <= 15_000L
            val isTyped = request.isDirectNavigation ||
                (host.typedNavActive && reqSiteKey.isNotEmpty() && reqSiteKey == host.typedNavSiteKey)
            if (!isTyped && (request.hasUserGesture || inLinkChain)) {
                val outcome = host.onAppLinkNavigation(
                    AppLinkNavRequest(
                        tabId = host.tabId,
                        url = request.uri,
                        currentPageUrl = host.effectivePageUrl(),
                        isPrivate = host.isPrivate,
                        hasUserGesture = request.hasUserGesture,
                        isDirectNavigation = request.isDirectNavigation,
                        isTypedNavigation = isTyped,
                        isRedirect = request.isRedirect,
                        userInitiatedChain = inLinkChain,
                        isExternalScheme = false,
                        isPageArrival = false,
                    ),
                )
                when (outcome) {
                    AppLinkNavOutcome.LoadInBrowser -> Unit
                    AppLinkNavOutcome.HandledExternally -> return GeckoResult.fromValue(AllowOrDeny.DENY)
                    is AppLinkNavOutcome.LoadFallback -> {
                        host.wrapperMainHandler.post {
                            if (!host.isClosed && session.isOpen) {
                                host.lastDispatchedLoadUrl = outcome.url
                                session.loadUri(outcome.url)
                            }
                        }
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
            }
        }
        if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
            host.pendingRedirectStart = request.isRedirect
        }
        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
    }

    override fun onNewSession(
        session: GeckoSession,
        uri: String,
    ): GeckoResult<GeckoSession> {
        val clean = uri.trim()
        if (clean.isNotEmpty() && !clean.equals("about:blank", true) && !clean.equals("about:empty", true)) {
            if (UrlParser.classify(clean) is UrlClassification.ExternalIntent) {
                return GeckoResult.fromValue(null)
            }
            val allowed = UrlParser.isSafeNavigationUrl(
                url = clean,
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = host.effectivePageUrl(),
                currentPageUrl = host.effectivePageUrl(),
                extensionSessionOrigin = host.extensionSessionOrigin,
            )
            if (!allowed) return GeckoResult.fromValue(null)
        }
        val child = host.onCreateChildSession?.invoke(
            host.tabId,
            host.effectivePageUrl(),
            host.isPrivate,
            host.contextId,
            if (UrlParser.isExtensionPage(host.lastUrl)) host.extensionSessionOrigin else null,
            uri,
        )
        if (child != null) {
            return GeckoResult.fromValue(child)
        }
        if (UrlParser.isExtensionPage(host.lastUrl)) {
            host.listener.onOpenExtensionTab(uri, host.isPrivate)
        } else {
            host.listener.onOpenNewTab(uri, host.isPrivate)
        }
        return GeckoResult.fromValue(null)
    }

    override fun onLoadError(
        session: GeckoSession,
        uri: String?,
        error: WebRequestError,
    ): GeckoResult<String> {
        host.pendingNonBlankTargetUrl = null
        host.nonBlankNavigationStarted = false
        host.pendingRedirectStart = false
        val targetLabel = if (UrlParser.isExtensionPage(uri ?: "")) {
            "extension page"
        } else {
            UrlParser.displayHost(uri ?: "")
        }
        val kind = when (error.category) {
            WebRequestError.ERROR_CATEGORY_SECURITY ->
                LoadErrorKind.SECURITY
            WebRequestError.ERROR_CATEGORY_SAFEBROWSING ->
                LoadErrorKind.SAFE_BROWSING
            else -> LoadErrorKind.GENERAL
        }
        val reason = when (error.code) {
            WebRequestError.ERROR_OFFLINE -> LoadErrorReason.OFFLINE
            WebRequestError.ERROR_UNKNOWN_HOST -> LoadErrorReason.UNKNOWN_HOST
            WebRequestError.ERROR_NET_TIMEOUT -> LoadErrorReason.TIMEOUT
            WebRequestError.ERROR_CONNECTION_REFUSED -> LoadErrorReason.CONNECTION_REFUSED
            WebRequestError.ERROR_NET_RESET,
            WebRequestError.ERROR_NET_INTERRUPT,
            -> LoadErrorReason.CONNECTION_RESET
            WebRequestError.ERROR_REDIRECT_LOOP -> LoadErrorReason.REDIRECT_LOOP
            WebRequestError.ERROR_HTTPS_ONLY -> LoadErrorReason.HTTPS_ONLY
            WebRequestError.ERROR_SECURITY_SSL,
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            WebRequestError.ERROR_BAD_HSTS_CERT,
            -> LoadErrorReason.BAD_CERT
            WebRequestError.ERROR_MALFORMED_URI -> LoadErrorReason.MALFORMED_URI
            WebRequestError.ERROR_UNKNOWN_PROTOCOL -> LoadErrorReason.UNKNOWN_PROTOCOL
            WebRequestError.ERROR_PORT_BLOCKED -> LoadErrorReason.PORT_BLOCKED
            WebRequestError.ERROR_PROXY_CONNECTION_REFUSED,
            WebRequestError.ERROR_UNKNOWN_PROXY_HOST,
            -> LoadErrorReason.PROXY
            WebRequestError.ERROR_CONTENT_CRASHED -> LoadErrorReason.CONTENT_CRASHED
            WebRequestError.ERROR_CORRUPTED_CONTENT,
            WebRequestError.ERROR_INVALID_CONTENT_ENCODING,
            -> LoadErrorReason.CORRUPTED_CONTENT
            else -> when (kind) {
                LoadErrorKind.SECURITY -> LoadErrorReason.BAD_CERT
                LoadErrorKind.SAFE_BROWSING -> LoadErrorReason.SAFE_BROWSING
                LoadErrorKind.GENERAL -> LoadErrorReason.GENERAL
            }
        }
        val strictCerts = host.isStrictCertificatesEnabled()
        val msg = ErrorPageHtml.buildMessage(targetLabel, error.code, kind, reason, strictCerts)
        host.listener.onPageLoadEvent(
            host.tabId,
            PageLoadEvent(
                kind = PageLoadEventKind.LOAD_ERROR,
                url = uri ?: host.lastUrl,
                success = false,
            ),
        )
        host.listener.onStateChanged(host.tabId) { it.copy(errorMessage = msg, isSecure = false) }
        val html = ErrorPageHtml.render(targetLabel, error.code, kind, reason, strictCerts)
        val dataUri = "data:text/html;base64," +
            Base64.encodeToString(html.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return GeckoResult.fromValue(dataUri)
    }
}
