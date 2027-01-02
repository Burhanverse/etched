// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface EngineTabSession {
    val tabId: String

    val contextId: String?
        get() = null

    fun load(url: String, allowDataUri: Boolean = false)

    fun loadReplacingHistory(url: String) = load(url)

    fun allowBlockedRedirect(url: String) = load(url)

    fun seedRestoredUrl(url: String) {}

    val pageTranslation: PageTranslationController
        get() = NoOpPageTranslationController

    fun restoreState(serializedState: String)

    fun goBack()

    fun goForward()

    fun reload()

    fun stop()

    fun exitFullScreen() {}

    fun setActive(active: Boolean)

    fun setPriorityHigh(high: Boolean) {}

    fun flushSessionState() {}

    fun isLoadingNow(): Boolean = false

    fun checkContainsFormData(onResult: (Boolean) -> Unit) {
        onResult(false)
    }

    /**
     * Applies desktop/mobile identity (UA mode + viewport mode via the
     * single UserAgentPolicy path) and, when [reloadPage] and a page is
     * loaded, reloads bypassing cache so the server sees the new
     * identity. Returns true when the settings were applied.
     */
    fun setDesktopMode(enabled: Boolean, reloadPage: Boolean = true): Boolean

    fun findInPage(query: String, forward: Boolean)

    fun clearFind()

    fun close()
}

interface EngineSessionListener {
    fun onStateChanged(tabId: String, updater: (TabRuntimeState) -> TabRuntimeState)

    fun onSessionStateSerialized(tabId: String, serializedState: String)

    fun onFirstContentfulPaint(tabId: String)

    fun onOpenNewTab(url: String, isPrivate: Boolean)

    fun onOpenExtensionTab(url: String, isPrivate: Boolean) = onOpenNewTab(url, isPrivate)

    val supportsNewTabSessions: Boolean get() = false

    fun onNewTabSession(
        url: String,
        isPrivate: Boolean,
        parentTabId: String,
        session: EngineTabSession,
    ): Boolean = false

    fun onTabCloseRequested(tabId: String) {}

    fun onDownloadRequested(url: String, fileName: String, totalBytes: Long)

    /** Unified download pipeline entry; default preserves the legacy forwarding contract. */
    fun onExternalDownload(request: ExternalDownloadRequest) {
        onDownloadRequested(request.url, request.filename, request.totalBytes)
    }

    fun onLinkLongPress(request: LinkPeekRequest) {}

    /**
     * The page reported an accent color (meta theme-color via the etched-theme
     * extension, or manifest theme_color via GeckoView). [argb] is opaque ARGB.
     */
    fun onTabThemeColor(tabId: String, argb: Int, source: TabThemeSource) {}

    /**
     * The page's exact top color (manifest theme_color today; meta when a
     * channel exists; snapshot samples from the app side). Raw color, no
     * usability filtering — the status-bar backdrop blends with the page.
     */
    fun onTabPageColor(tabId: String, argb: Int, source: PageColorSource) {}

    /**
     * Rich DOM theme & CSS background extraction from the built-in etched-theme
     * observer (meta theme-color changes, SPA routes, top-header & root backgrounds).
     */
    fun onDomThemeExtracted(tabId: String, report: DomThemeReport) {}

    /**
     * Geometry-only bottom-bar probe from the built-in page observer.
     * Used to decide whether the browser's own bottom bar should dock
     * below a page-owned fixed/sticky bottom bar.
     */
    fun onBottomBarProbe(tabId: String, report: BottomBarReport) {}

    fun onPageNavigationStarted(tabId: String, url: String) {}

    fun onPageNavigationCommitted(tabId: String, url: String) {}

    fun onPageLoadFinished(tabId: String, url: String, success: Boolean) {}

    fun onPageLoadEvent(tabId: String, event: PageLoadEvent) {}

    fun onTranslationOffer(tabId: String) {}

    fun onPageTranslationStateChanged(tabId: String, state: PageTranslationState) {}

    fun onFaviconCandidates(
        tabId: String,
        pageUrl: String,
        isPrivate: Boolean,
        candidates: List<FaviconCandidate>,
    ) {}

    fun onWebAppManifest(
        tabId: String,
        pageUrl: String,
        isPrivate: Boolean,
        manifestJson: String,
    ) {}

    /** Optional gate for top-level navigations & redirects (used by site-shortcut domain boundaries). */
    fun shouldAllowTopLevelNavigation(tabId: String, url: String, isRedirect: Boolean): Boolean = true

    fun onExtensionNewTabSession(
        url: String,
        isPrivate: Boolean,
        active: Boolean,
        pinned: Boolean,
        session: EngineTabSession,
    ) {}

    fun onExtensionCloseTab(tabId: String) {}

    fun onExtensionUpdateTab(tabId: String, update: ExtensionTabUpdate) {}

    fun onNavigationBlocked(tabId: String, event: BlockedNavigationEvent) {}
}

interface ExtensionsController {
    val extensions: StateFlow<List<ExtensionInfo>>
    val pendingPrompt: StateFlow<ExtensionInstallPrompt?>
    val activePopupTitle: StateFlow<String?>
    val installEvents: StateFlow<ExtensionInstallEvent?>
        get() = kotlinx.coroutines.flow.MutableStateFlow(null)
    val tabActions: StateFlow<Map<String, Map<String, ExtensionActionState>>>
        get() = kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
    val extensionProcessDisabled: StateFlow<Boolean>
        get() = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun clearInstallEvent() {}

    fun restartExtensionProcess() {}

    fun refresh()

    fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit)

    fun setLocalFileInstallEnabled(enabled: Boolean) {}

    fun installFromFile(
        fileUri: String,
        expectedId: String? = null,
        onComplete: (Result<ExtensionInfo>) -> Unit,
    ) {
        onComplete(Result.failure(UnsupportedOperationException("Local extension install unavailable")))
    }

    fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit)

    fun setEnabled(id: String, enabled: Boolean)

    fun setAllowedInPrivate(id: String, allowed: Boolean)

    fun setPinned(id: String, pinned: Boolean)

    fun uninstall(id: String)

    fun update(id: String)

    fun openOptions(id: String)

    fun triggerAction(id: String)

    fun triggerAction(id: String, tabId: String?) = triggerAction(id)

    fun dismissPopup()
}

interface StorageClearController {
    fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit)

    fun clearForContext(contextId: String, onComplete: () -> Unit = {}) {
        onComplete()
    }
}

interface EngineSettingsController {
    fun setTrackingProtection(level: TrackingProtectionLevel)

    fun setHttpsOnly(enabled: Boolean)

    fun setGlobalPrivacyControl(enabled: Boolean)

    fun setFingerprintingProtectionEnabled(enabled: Boolean) {}

    fun setWebRtcProtectionEnabled(enabled: Boolean) {}

    fun setStrictCertificatesEnabled(enabled: Boolean) {}

    fun setDarkThemePreference(dark: Boolean?)

    fun setTextZoomPercent(percent: Int)

    fun setCookieBlockingPolicy(policy: CookieBlockingPolicy) {}

    fun updateFilterRules(
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
    ) {}

    fun setProfileAllowlists(byContextId: Map<String, Set<String>>, activeContextId: String) {}

    fun setPrivateAllowlist(hosts: Set<String>) {}

    fun setActiveAllowlistContext(contextId: String) {}

    fun setAutoconsentEnabled(enabled: Boolean) {}
    fun setCookieBannerConfig(mode: CookieBannerMode, sitesOff: Set<String>) {
        setAutoconsentEnabled(mode != CookieBannerMode.OFF)
    }
    fun setPrivateCookieBannerSitesOff(sitesOff: Set<String>) {}

    fun setCosmeticFiltersEnabled(enabled: Boolean) {}

    fun setCosmeticHostResolver(resolver: (host: String) -> CosmeticHostPayload) {}

    fun setScopedCosmeticHostResolver(
        resolver: (host: String, contextId: String, isPrivate: Boolean) -> CosmeticHostPayload,
    ) {}

    fun setBackgroundAudioEnabled(enabled: Boolean) {}

    fun setDnsOverHttps(mode: DohMode, resolverUri: String) {}

    fun setLinkCleaningEnabled(enabled: Boolean) {}

    fun setPopupBlockingEnabled(enabled: Boolean) {}

    fun setRemoteDebuggingEnabled(enabled: Boolean) {}

    fun setAboutConfigEnabled(enabled: Boolean) {}
}

interface MediaPlaybackController {
    val state: StateFlow<MediaPlaybackState?>

    fun play()

    fun pause()

    fun stop()

    fun nextTrack()

    fun previousTrack()

    fun toggleMute()

    fun seekTo(positionMs: Long) {}

    fun seekBy(deltaMs: Long) {}
}

interface SitePermissionsController {
    val pendingPrompt: StateFlow<SitePermissionPrompt?>
    val permissions: StateFlow<List<SitePermissionRecord>>

    fun refresh()

    fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean)

    fun setActiveContext(contextId: String?) {}

    fun clearContext(contextId: String) {}

    fun exportAllPermissions(): Map<String, List<SitePermissionRecord>> = emptyMap()

    fun importPermissions(entries: Map<String, List<SitePermissionRecord>>): Int = 0

    fun replacePermissions(entries: Map<String, List<SitePermissionRecord>>): Int = importPermissions(entries)
}

interface SiteCookiesController {
    fun listForUrl(url: String, isPrivate: Boolean, onResult: (List<SiteCookie>?) -> Unit)

    fun deleteCookie(url: String, cookie: SiteCookie, isPrivate: Boolean, onResult: (Boolean) -> Unit)

    fun deleteAllForUrl(url: String, isPrivate: Boolean, onResult: (Int) -> Unit)
}

object NoOpSiteCookiesController : SiteCookiesController {
    override fun listForUrl(url: String, isPrivate: Boolean, onResult: (List<SiteCookie>?) -> Unit) = onResult(null)
    override fun deleteCookie(url: String, cookie: SiteCookie, isPrivate: Boolean, onResult: (Boolean) -> Unit) = onResult(false)
    override fun deleteAllForUrl(url: String, isPrivate: Boolean, onResult: (Int) -> Unit) = onResult(0)
}

interface BrowserEngine {
    val isStarted: Boolean
    val extensions: ExtensionsController
    val storage: StorageClearController
    val settings: EngineSettingsController
    val sitePermissions: SitePermissionsController
    val siteCookies: SiteCookiesController
        get() = NoOpSiteCookiesController
    val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>>
    val permissionRadarLog: StateFlow<List<PermissionRadarEvent>>
    val media: MediaPlaybackController
    val activeWebPrompt: StateFlow<WebPromptRequest?>
        get() = MutableStateFlow(null)

    val translations: TranslationEngine
        get() = NoOpTranslationEngine

    val devTools: DevToolsController
        get() = NoOpDevToolsController

    /**
     * Anonymous transport for search suggestions (GeckoWebExecutor-backed on Gecko).
     * Null on engines without one; callers fall back to a minimal HTTP transport.
     * Must stay lazy — accessed only on first omnibox focus, never at cold start.
     */
    val suggestionTransport: SuggestionTransport?
        get() = null

    /**
     * Live region capture from the web surface for glass backdrops.
     * Null on engines without support; callers fall back to snapshot capture.
     * Must stay lazy — accessed only from the backdrop pipeline.
     */
    val backdropCapture: BackdropCapture?
        get() = null

    fun setSelectedTabForPrompts(tabId: String) {}

    /** True when the main engine view is attached, measured (> 0x0), and has initial insets applied. */
    val isMainViewReady: Boolean
        get() = true

    fun setOnMainViewReadyListener(listener: (() -> Unit)?) {}

    /**
     * Drives GeckoView's dynamic-toolbar reservation: [reservationPx] is the max toolbar height
     * (pill region) and [clippingPx] the current vertical clipping. Compositor-level only;
     * must not relayout the view. No-op on engines without support.
     */
    fun setDynamicToolbar(reservationPx: Int, clippingPx: Int) {}

    /** Current vertical scroll offset (px) of the active session, or 0 if unscrolled/detached. */
    fun currentActiveScrollY(): Int = 0

    /**
     * Forwards effective CSS safe-area insets (`env(safe-area-inset-*)` in px) after native
     * margins and pill reservation have been accounted for. No-op on engines without support.
     */
    fun setSafeAreaInsets(topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int) {}

    /**
     * When true (Omnibox/Find/Settings/Sheets open), strips IME insets before forwarding window
     * insets to the renderer so browser-chrome keyboards never resize the website.
     */
    fun setBrowserChromeOwnsIme(ownsIme: Boolean) {}

    /**
     * When false (forced Floating style), bottom-bar probe reports are
     * dropped natively and no detection runs. Default true (Auto/Docked).
     */
    fun setBottomBarProbeEnabled(enabled: Boolean) {}

    /** Sets the GeckoView first-paint cover and background color to match the active theme surface. */
    fun setSurfaceCoverColor(argb: Int) {}

    fun cancelPromptsForTab(tabId: String) {}

    fun start(onReady: () -> Unit)

    fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
    ): EngineTabSession

    fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
        contextId: String?,
    ): EngineTabSession = createSession(tabId, isPrivate, listener)

    fun attachSession(session: EngineTabSession?)

    fun detachSession(): EngineTabSession?

    fun attachSecondarySession(session: EngineTabSession?) {}

    fun destroySecondaryView() {}

    fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean)

    /** Toggle reader view on the active tab (built-in extension). Reload restores the page. */
    fun toggleReaderMode() {}

    /** Ask the built-in theme observer to re-evaluate DOM theme-color & header colors now. */
    fun requestThemeProbe() {}

    /** Sample a small top strip directly from the rendered web surface (exact ARGB or null if non-uniform/unavailable). */
    suspend fun sampleTopStripColor(topOffsetPx: Int = 0): Int? = null

    /** Fetches a favicon over HTTPS through the engine's anonymous executor with same-site redirect checks. */
    fun fetchFavicon(url: String, originUrl: String, isPrivate: Boolean): FaviconFetchResult? = null

    /** Legacy convenience wrapper; prefer [fetchFavicon]. */
    fun fetchFaviconBytes(url: String): ByteArray? = fetchFavicon(url, url, isPrivate = false)?.bytes

    /**
     * The live User-Agent non-session clients must present so downloads,
     * favicons and other background requests carry the same stock Firefox
     * identity as page loads (see UserAgentPolicy). Null when the engine has
     * no genuine UA to offer; callers must then send no request rather than
     * substitute another identity.
     */
    fun currentUserAgent(desktopMode: Boolean = false): String? = null

    /** Refresh OS locale list forwarded to the engine for Accept-Language / navigator.languages. */
    fun refreshSystemLocales() {}

    /** True while an inline (blob:/data:) response body is being drained for [tabId]; such sessions must not be evicted. */
    fun hasActiveInlineDrain(tabId: String): Boolean = false

    /** Tab IDs with live engine state (prompts, permissions, PiP, active drains) that must not be suspended. */
    fun protectedSessionTabIds(): Set<String> = emptySet()

    /** Releases attached views, sessions, delegates, and executors when the host Activity is destroyed. */
    fun destroy() {}
}
