// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

// Adapted from ClintGecko (c) jhaiian, GPL-3.0
// Adapted from Petal (GPL-3.0-or-later)
package com.etched.browser.enginegecko

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Region
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.autofill.AutofillManager
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.BlockedRequestCategory
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.DownloadRoute
import com.etched.browser.engineapi.DownloadResponseCapture
import com.etched.browser.engineapi.DownloadRouting
import com.etched.browser.engineapi.DownloadTransport
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.ExternalDownloadSource
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.UserAgentPolicy
import com.etched.browser.engineapi.VideoLayoutAck
import com.etched.browser.engineapi.VideoLayoutProtocolTracker
import com.etched.browser.engineapi.WebChoiceItem
import com.etched.browser.engineapi.WebChoiceMode
import com.etched.browser.engineapi.WebPromptKind
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptQueue
import com.etched.browser.engineapi.WebPromptRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSafeAreaBridge
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.WebResponse
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.io.File
import java.util.concurrent.Executors


internal class GeckoSessionWrapper(
    override val tabId: String,
    val sessionToken: Long,
    internal val viewTokenProvider: () -> Long,
    val isPrivate: Boolean,
    override val contextId: String? = null,
    existingSession: GeckoSession? = null,
    initialUrl: String = "about:blank",
    initialExtensionOrigin: String? = null,
    openerPageUrl: String? = null,
    internal val onCreateChildSession: ((parentTabId: String, parentUrl: String?, isPrivate: Boolean, contextId: String?, extensionOrigin: String?, uri: String) -> GeckoSession?)? = null,
    internal val isDebug: Boolean = false,
    suspendMediaWhenInactive: Boolean = false,
    useTrackingProtection: Boolean = true,
    internal val isBackgroundAudioEnabled: () -> Boolean = { true },
    internal val shouldKeepPipPlayback: () -> Boolean = { false },
    internal val shouldIgnoreTransientPause: () -> Boolean = { false },
    private val runtime: GeckoRuntime,
    internal val listener: EngineSessionListener,
    internal val promptQueue: WebPromptQueue,
    private val onContentBlockedCallback: (String, BlockedRequestEvent) -> Unit = { _, _ -> },
    private val onPageHostChanged: (String, String) -> Unit = { _, _ -> },
    private val onScrollChangedCallback: (String, Int, Int) -> Unit = { _, _, _ -> },
    internal val onAmoXpiRequested: (String) -> Unit = {},
    internal val onExternalUriRequested: (String) -> Unit = {},
    internal val onAppLinkNavigation: (AppLinkNavRequest) -> AppLinkNavOutcome = { AppLinkNavOutcome.LoadInBrowser },
    internal val requestThemeProbeCallback: () -> Unit = {},
    internal val onMediaEvent: (Long, Long, MediaSession, (MediaPlaybackState) -> MediaPlaybackState) -> Unit = { _, _, _, _ -> },
    internal val onMediaDeactivated: (Long, Long, MediaSession?) -> Unit = { _, _, _ -> },
    private val onTabClosed: (GeckoSessionWrapper) -> Unit = {},
    private val permissionHandler: (String, List<SitePermissionType>, (Boolean) -> Unit) -> Unit = { _, _, cb -> cb(false) },
    private val downloadCacheDir: File? = null,
    private val downloadDrainExecutor: java.util.concurrent.Executor? = null,
    private val onInlineDrainStarted: (String) -> Unit = {},
    private val onInlineDrainFinished: (String) -> Unit = {},
    internal val isLinkCleaningAllowed: (String?) -> Boolean = { true },
    internal val isPopupBlockingAllowed: (String?) -> Boolean = { true },
    internal val isStrictCertificatesEnabled: () -> Boolean = { false },
    internal val isAboutConfigAllowed: () -> Boolean = { false },
    internal val shouldAutoConfirmCookieBanner: (String?) -> Boolean = { false },
    internal val lastTouchAtProvider: () -> Long = { 0L },
    private val isForegroundSession: () -> Boolean = { true },
    internal val onCancelTabPermissions: (String) -> Unit = {},
    private val androidPermissionChecker: (String) -> Boolean = { false },
) : EngineTabSession {

    val session: GeckoSession
    val isPrivateTab: Boolean get() = isPrivate

    internal val translationController = GeckoSessionPageTranslationController(
        tabId = tabId,
        isPrivate = isPrivate,
        sessionProvider = { session },
        listener = listener,
    )
    override val pageTranslation: com.etched.browser.engineapi.PageTranslationController
        get() = translationController
    internal var lastUrl: String = initialUrl.ifBlank { "about:blank" }
    internal var pendingOpenerUrl: String? = openerPageUrl?.takeUnless { it.isBlank() || it == "about:blank" || it == "about:empty" }
    internal var extensionSessionOrigin: String? = initialExtensionOrigin ?: UrlParser.extensionOrigin(lastUrl)
    private var userStopped = false
    internal val linkCleaner = com.etched.browser.engineapi.LinkCleaner { SystemClock.elapsedRealtime() }
    internal val promptAbuserDetector = com.etched.browser.engineapi.PromptAbuserDetector { SystemClock.elapsedRealtime() }
    private var pageFinishedAtMs: Long = 0L
    internal var committedUrl: String = ""
    internal var committedPageFinishedAtMs: Long = 0L
    internal var isCommittedPageLoading: Boolean = false
    internal var appLoadAtMs: Long = 0L
    internal var lastGestureAtMs: Long = 0L
    internal var oneShotAllowedRedirectUrl: String? = null
    val currentUrl: String get() = lastUrl

    internal fun effectivePageUrl(): String? =
        lastUrl.takeUnless { it.isBlank() || it == "about:blank" || it == "about:empty" } ?: pendingOpenerUrl

    fun themeHost(): String = UrlParser.displayHost(lastUrl)

    fun currentThemeUrl(): String = lastUrl

    fun matchesThemeUrl(probeUrl: String): Boolean {
        if (probeUrl.isBlank()) return false
        return lastUrl == probeUrl || UrlParser.displayHost(lastUrl) == UrlParser.displayHost(probeUrl)
    }

    fun reportThemeColor(argb: Int, source: com.etched.browser.engineapi.TabThemeSource) {
        listener.onTabThemeColor(tabId, argb, source)
    }
    private var lastReportedHost: String = ""
    private var lastSerializedState: String? = null
    internal var isClosed = false
    internal var hasPaintedFirstFrame = false
    internal var isPageLoading = false
    private var isRestoringSession = false
    internal var lastDispatchedLoadUrl: String? = null
    internal var pendingNonBlankTargetUrl: String? = null
    internal var nonBlankNavigationStarted: Boolean = false
    internal var pendingRedirectStart: Boolean = false
    private var lastDispatchedLoadAtMs = 0L
    internal var typedNavActive = false
    internal var typedNavSiteKey: String = ""
    internal var linkChainActive = false
    internal var linkChainStartedAtMs = 0L

    @Volatile
    var navigationGeneration: Long = 1L
        private set

    @Volatile
    internal var hasMediaSignals: Boolean = false

    @Volatile
    internal var activeMediaSessionRef: MediaSession? = null

    @Volatile
    internal var deactivatedMediaSessionRef: MediaSession? = null

    fun currentCommandMediaSession(): MediaSession? =
        activeMediaSessionRef?.takeIf { it.isActive } ?: deactivatedMediaSessionRef

    @Volatile
    internal var boundMediaGeneration: Long = 0L

    @Volatile
    internal var mediaFeaturesMask: Long = 0L

    internal val wrapperMainHandler = Handler(Looper.getMainLooper())
    private val crashRecoveryPolicy = CrashRecoveryPolicy()
    private var pendingRecoveryRunnable: Runnable? = null

    private fun cancelPendingRecovery() {
        pendingRecoveryRunnable?.let { wrapperMainHandler.removeCallbacks(it) }
        pendingRecoveryRunnable = null
    }

    @Volatile
    internal var lastPositionMs: Long = -1L

    @Volatile
    internal var lastDurationMs: Long = -1L

    @Volatile
    internal var lastPlaybackRate: Float = 1f

    var currentScrollY: Int = 0
        private set

    val currentHost: String
        get() = UrlParser.displayHost(lastUrl).lowercase().removePrefix("www.")

    internal fun invalidateMediaForNavigationOrReset() {
        val oldGen = navigationGeneration
        navigationGeneration = oldGen + 1L
        hasMediaSignals = false
        mediaFeaturesMask = 0L
        lastPositionMs = -1L
        lastDurationMs = -1L
        lastPlaybackRate = 1f
        val prevMs = activeMediaSessionRef ?: deactivatedMediaSessionRef
        activeMediaSessionRef = null
        deactivatedMediaSessionRef = null
        boundMediaGeneration = 0L
        setKeepMediaActive(false)
        listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
        onMediaDeactivated(sessionToken, oldGen, prevMs)
    }

    init {
        if (existingSession != null) {
            session = existingSession
            session.settings.userAgentOverride = UserAgentPolicy.sessionOverride()
            wireDelegates()
        } else {
            val builder = GeckoSessionSettings.Builder()
                .usePrivateMode(isPrivate)
                .suspendMediaWhenInactive(suspendMediaWhenInactive)
                .useTrackingProtection(useTrackingProtection)
            val geckoCtx = com.etched.browser.engineapi.SessionContextPolicy
                .geckoSessionContextId(contextId, isPrivate)
            if (geckoCtx != null) {
                builder.contextId(geckoCtx)
            }
            val settings = builder.build()
            session = GeckoSession(settings)
            session.settings.userAgentOverride = UserAgentPolicy.sessionOverride()
            wireDelegates()
            session.open(runtime)
        }
    }

    private fun wireDelegates() {
        translationController.attachDelegate(session)
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (com.etched.browser.engineapi.StartupStateResolver.shouldIgnoreInitialBlankCallback(
                        url,
                        pendingNonBlankTargetUrl,
                    )
                ) {
                    return
                }
                if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(url)) {
                    nonBlankNavigationStarted = true
                }
                lastUrl = url
                userStopped = false
                isPageLoading = true
                pageFinishedAtMs = 0L
                currentScrollY = 0
                onScrollChangedCallback(tabId, 0, 0)
                val newHost = UrlParser.displayHost(url).lowercase().removePrefix("www.")
                if (newHost.isNotEmpty() && newHost != lastReportedHost) {
                    lastReportedHost = newHost
                    onPageHostChanged(tabId, newHost)
                }
                listener.onStateChanged(tabId) {
                    it.copy(
                        url = url,
                        errorMessage = null,
                        isFullscreen = false,
                        isSecure = false,
                    )
                }
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.PAGE_START,
                        url = url,
                        isRedirect = pendingRedirectStart.also { pendingRedirectStart = false },
                    ),
                )
                listener.onPageNavigationStarted(tabId, url)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (pendingNonBlankTargetUrl != null && !nonBlankNavigationStarted) {
                    return
                }
                if (!success || userStopped || nonBlankNavigationStarted) {
                    pendingNonBlankTargetUrl = null
                    nonBlankNavigationStarted = false
                }
                pendingRedirectStart = false
                isPageLoading = false
                isCommittedPageLoading = false
                isRestoringSession = false
                lastDispatchedLoadUrl = null
                if (success) {
                    hasPaintedFirstFrame = true
                    crashRecoveryPolicy.onHealthyLoad()
                }
                val stoppedAtMs = SystemClock.elapsedRealtime()
                pageFinishedAtMs = stoppedAtMs
                if (committedUrl.isNotBlank() && committedUrl != "about:blank" && committedUrl != "about:empty") {
                    committedPageFinishedAtMs = stoppedAtMs
                }
                if (!success && !userStopped && UrlParser.isExtensionPage(lastUrl)) {
                    listener.onStateChanged(tabId) {
                        if (it.errorMessage == null) it.copy(errorMessage = "Unable to load extension page.") else it
                    }
                }
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.PAGE_STOP,
                        url = lastUrl,
                        success = success,
                    ),
                )
                listener.onPageLoadFinished(tabId, lastUrl, success)
                requestThemeProbeCallback()
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.PROGRESS_CHANGE,
                        url = lastUrl,
                        progress = progress,
                    ),
                )
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
            ) {
                listener.onStateChanged(tabId) {
                    it.copy(isSecure = securityInfo.isSecure)
                }
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState,
            ) {
                val serialized = sessionState.toString() ?: return
                lastSerializedState = serialized
                listener.onSessionStateSerialized(tabId, serialized)
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(session: GeckoSession) {
                listener.onTabCloseRequested(tabId)
            }

            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.takeIf { it.isNotBlank() } ?: UrlParser.displayHost(lastUrl)
                listener.onStateChanged(tabId) { it.copy(title = clean) }
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                if (pendingNonBlankTargetUrl != null) return
                val isPendingNonBlank = isRestoringSession ||
                    (lastDispatchedLoadUrl != null && !com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(lastDispatchedLoadUrl))
                if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(lastUrl) && isPendingNonBlank) {
                    return
                }
                hasPaintedFirstFrame = true
                crashRecoveryPolicy.onHealthyLoad()
                listener.onFirstContentfulPaint(tabId)
            }

            override fun onWebAppManifest(session: GeckoSession, manifest: JSONObject) {
                if (!isPrivate && lastUrl.startsWith("http", ignoreCase = true)) {
                    val rawJson = runCatching { manifest.toString() }.getOrNull()
                    if (!rawJson.isNullOrBlank() && rawJson.length <= 64 * 1024) {
                        listener.onWebAppManifest(tabId, lastUrl, isPrivate, rawJson)
                    }
                }
                val iconsArr = manifest.optJSONArray("icons")
                if (iconsArr != null && iconsArr.length() > 0) {
                    val manifestIcons = ArrayList<com.etched.browser.engineapi.FaviconCandidate>(iconsArr.length())
                    for (i in 0 until iconsArr.length()) {
                        val item = iconsArr.optJSONObject(i) ?: continue
                        val src = item.optString("src").takeIf { it.isNotBlank() } ?: continue
                        manifestIcons += com.etched.browser.engineapi.FaviconCandidate(
                            url = src,
                            rel = "manifest-icon",
                            sizes = item.optString("sizes").takeIf { it.isNotBlank() && it != "null" },
                            type = item.optString("type").takeIf { it.isNotBlank() && it != "null" },
                            source = com.etched.browser.engineapi.FaviconCandidateSource.MANIFEST,
                        )
                    }
                    if (manifestIcons.isNotEmpty()) {
                        listener.onFaviconCandidates(tabId, lastUrl, isPrivate, manifestIcons)
                    }
                }
                val color = runCatching { manifest.optString("theme_color") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: return
                val argb = com.etched.browser.engineapi.CssColor.parse(color) ?: return
                reportThemeColor(argb, com.etched.browser.engineapi.TabThemeSource.MANIFEST)
                listener.onTabPageColor(
                    tabId, argb, com.etched.browser.engineapi.PageColorSource.MANIFEST,
                )
            }

            override fun onFullScreen(session: GeckoSession, enabled: Boolean) {
                // DOM/media fullscreen: the shell drops safe-area margins + pill reservation
                // and hides system bars; exit restores the exact previous plan.
                listener.onStateChanged(tabId) { it.copy(isFullscreen = enabled) }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                pendingNonBlankTargetUrl = null
                nonBlankNavigationStarted = false
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.DOWNLOAD_HANDOFF,
                        url = response.uri,
                    ),
                )
                handleExternalResponse(session, response)
            }

            override fun onCrash(session: GeckoSession) {
                handleCrashOrKill()
            }

            override fun onKill(session: GeckoSession) {
                handleCrashOrKill()
            }

            override fun onPaintStatusReset(session: GeckoSession) {
                hasPaintedFirstFrame = false
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val uri = element.linkUri?.takeIf { it.isNotBlank() }
                    ?: element.srcUri?.takeIf { it.isNotBlank() } ?: return
                listener.onLinkLongPress(
                    LinkPeekRequest(
                        url = uri,
                        title = element.title,
                        linkText = element.linkText,
                        imageUri = element.srcUri?.takeIf { it.isNotBlank() && it != uri },
                        elementType = element.type,
                    ),
                )
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                currentScrollY = scrollY
                onScrollChangedCallback(tabId, scrollX, scrollY)
            }
        }

        session.promptDelegate = buildGeckoPromptDelegate(
            tabId = tabId,
            isDebug = isDebug,
            promptQueue = promptQueue,
            listener = listener,
            effectivePageUrl = { effectivePageUrl() },
            isPopupBlockingAllowed = isPopupBlockingAllowed,
            shouldAutoConfirmCookieBanner = shouldAutoConfirmCookieBanner,
            abuserDetector = promptAbuserDetector,
        )

        session.navigationDelegate = buildGeckoNavigationDelegate(this)

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                session: GeckoSession,
                event: ContentBlocking.BlockEvent,
            ) {
                val cat = when {
                    event.cookieBehaviorCategory != 0 -> BlockedRequestCategory.COOKIE
                    (event.antiTrackingCategory and ContentBlocking.AntiTracking.FINGERPRINTING) != 0 ->
                        BlockedRequestCategory.FINGERPRINTER
                    (event.antiTrackingCategory and ContentBlocking.AntiTracking.AD) != 0 ->
                        BlockedRequestCategory.AD
                    else -> BlockedRequestCategory.TRACKER
                }
                val host = UrlParser.displayHost(event.uri).ifBlank { event.uri }
                onContentBlockedCallback(
                    tabId,
                    BlockedRequestEvent(
                        url = event.uri,
                        host = host,
                        category = cat,
                        rule = "ETP",
                        timestampMs = System.currentTimeMillis(),
                    ),
                )
            }
        }

        session.mediaSessionDelegate = buildGeckoMediaSessionDelegate(this)

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                val allGranted = permissions?.all { androidPermissionChecker(it) } ?: false
                if (settled.compareAndSet(false, true)) {
                    if (allGranted) callback.grant() else callback.reject()
                }
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int> {
                val decision = com.etched.browser.engineapi.SitePermissionPolicy.classifyContentPermission(
                    isGeolocation = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION,
                    isNotification = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION,
                    isAutoplayInaudible = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
                )
                val type = when (decision) {
                    com.etched.browser.engineapi.ContentPermissionDecision.ALLOW_SILENT ->
                        return GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    com.etched.browser.engineapi.ContentPermissionDecision.DENY ->
                        return GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                    com.etched.browser.engineapi.ContentPermissionDecision.PROMPT_LOCATION ->
                        SitePermissionType.LOCATION
                    com.etched.browser.engineapi.ContentPermissionDecision.PROMPT_NOTIFICATIONS ->
                        SitePermissionType.NOTIFICATIONS
                }
                val result = GeckoResult<Int>()
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                permissionHandler(perm.uri, listOf(type)) { allow ->
                    if (settled.compareAndSet(false, true)) {
                        val valInt = if (allow) {
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                        } else {
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                        }
                        result.complete(valInt)
                    }
                }
                return result
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                val types = ArrayList<SitePermissionType>()
                if (!video.isNullOrEmpty()) types.add(SitePermissionType.CAMERA)
                if (!audio.isNullOrEmpty()) types.add(SitePermissionType.MICROPHONE)
                if (types.isEmpty()) {
                    callback.reject()
                    return
                }
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                permissionHandler(uri, types) { allow ->
                    if (settled.compareAndSet(false, true)) {
                        if (allow) callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                        else callback.reject()
                    }
                }
            }
        }
    }

    fun ensureOpen() {
        if (isClosed) return
        if (!session.isOpen) {
            hasPaintedFirstFrame = false
            runCatching {
                session.open(runtime)
                val saved = lastSerializedState?.let { GeckoSession.SessionState.fromString(it) }
                if (saved != null) {
                    isRestoringSession = true
                    if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(lastUrl) &&
                        com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)
                    ) {
                        pendingNonBlankTargetUrl = lastUrl
                        nonBlankNavigationStarted = false
                    }
                    listener.onPageLoadEvent(
                        tabId,
                        com.etched.browser.engineapi.PageLoadEvent(
                            kind = com.etched.browser.engineapi.PageLoadEventKind.SESSION_RESTORE_START,
                            url = lastUrl,
                        ),
                    )
                    session.restoreState(saved)
                } else if (lastUrl.isNotBlank() && lastUrl != "about:blank") {
                    session.loadUri(lastUrl)
                }
            }.onFailure {
                isRestoringSession = false
                isPageLoading = false
                listener.onStateChanged(tabId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Unable to restore this tab. Tap reload to try again.",
                    )
                }
            }
        }
    }

    private fun handleCrashOrKill() {
        hasPaintedFirstFrame = false
        isPageLoading = false
        isRestoringSession = false
        lastDispatchedLoadUrl = null
        pendingRedirectStart = false
        promptQueue.cancelForTab(tabId)
        onCancelTabPermissions(tabId)
        invalidateMediaForNavigationOrReset()
        listener.onPageLoadEvent(
            tabId,
            com.etched.browser.engineapi.PageLoadEvent(
                kind = com.etched.browser.engineapi.PageLoadEventKind.CRASH_OR_KILL,
                url = lastUrl,
                success = false,
            ),
        )
        when (val decision = crashRecoveryPolicy.onCrashOrKill(SystemClock.elapsedRealtime(), isForegroundSession())) {
            RecoveryDecision.DeferUntilForeground -> Unit
            is RecoveryDecision.Recover -> {
                cancelPendingRecovery()
                if (decision.delayMs <= 0L) {
                    recoverFromKillOrCrash()
                } else {
                    val runnable = Runnable {
                        pendingRecoveryRunnable = null
                        if (!isClosed && isForegroundSession()) {
                            recoverFromKillOrCrash()
                        }
                    }
                    pendingRecoveryRunnable = runnable
                    wrapperMainHandler.postDelayed(runnable, decision.delayMs)
                }
            }
            RecoveryDecision.GiveUp -> {
                listener.onStateChanged(tabId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = "This page crashed. Tap reload to try again.",
                    )
                }
            }
        }
    }

    private fun recoverFromKillOrCrash() {
        if (isClosed) return
        runCatching {
            if (!session.isOpen) session.open(runtime)
            val saved = lastSerializedState?.let { GeckoSession.SessionState.fromString(it) }
            if (saved != null) {
                isRestoringSession = true
                if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(lastUrl) &&
                    com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)
                ) {
                    pendingNonBlankTargetUrl = lastUrl
                    nonBlankNavigationStarted = false
                }
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.SESSION_RESTORE_START,
                        url = lastUrl,
                    ),
                )
                session.restoreState(saved)
            } else if (lastUrl.isNotBlank() && lastUrl != "about:blank") {
                session.loadUri(lastUrl)
            }
        }.onFailure {
            isRestoringSession = false
            isPageLoading = false
            listener.onStateChanged(tabId) {
                it.copy(
                    isLoading = false,
                    errorMessage = "This page crashed. Tap reload to try again.",
                )
            }
        }
    }

    override fun seedRestoredUrl(url: String) {
        if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(url)) {
            lastUrl = url
            if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)) {
                pendingNonBlankTargetUrl = url
                nonBlankNavigationStarted = false
            }
        }
        if (UrlParser.isExtensionPage(url)) {
            extensionSessionOrigin = UrlParser.extensionOrigin(url)
        }
    }

    override fun load(url: String, allowDataUri: Boolean) {
        if (isClosed) return
        cancelPendingRecovery()
        val now = SystemClock.elapsedRealtime()
        if (com.etched.browser.engineapi.EngineIdentityRules.shouldSkipDuplicateLoad(
                lastLoadedUrl = lastDispatchedLoadUrl,
                lastLoadedAtMs = lastDispatchedLoadAtMs,
                nextUrl = url,
                nowMs = now,
                isCurrentlyLoading = isPageLoading,
            )
        ) {
            return
        }
        lastDispatchedLoadUrl = url
        lastDispatchedLoadAtMs = now
        appLoadAtMs = now
        userStopped = false
        pendingRedirectStart = false
        isPageLoading = true
        lastUrl = url
        if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(url)) {
            pendingNonBlankTargetUrl = null
            nonBlankNavigationStarted = false
        } else if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)) {
            pendingNonBlankTargetUrl = url
            nonBlankNavigationStarted = false
        }
        if (UrlParser.isExtensionPage(url)) {
            extensionSessionOrigin = UrlParser.extensionOrigin(url)
        }
        if (allowDataUri || url.startsWith("data:", ignoreCase = true)) {
            session.load(
                GeckoSession.Loader()
                    .uri(url)
                    .flags(GeckoSession.LOAD_FLAGS_FORCE_ALLOW_DATA_URI),
            )
        } else {
            session.loadUri(url)
        }
    }

    override fun allowBlockedRedirect(url: String) {
        oneShotAllowedRedirectUrl = url
        appLoadAtMs = SystemClock.elapsedRealtime()
        load(url)
    }

    override fun loadReplacingHistory(url: String) {
        if (isClosed) return
        cancelPendingRecovery()
        val now = SystemClock.elapsedRealtime()
        lastDispatchedLoadUrl = url
        lastDispatchedLoadAtMs = now
        appLoadAtMs = now
        userStopped = false
        pendingRedirectStart = false
        isPageLoading = true
        lastUrl = url
        if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(url)) {
            pendingNonBlankTargetUrl = null
            nonBlankNavigationStarted = false
        } else if (com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)) {
            pendingNonBlankTargetUrl = url
            nonBlankNavigationStarted = false
        }
        if (UrlParser.isExtensionPage(url)) {
            extensionSessionOrigin = UrlParser.extensionOrigin(url)
        }
        session.load(
            GeckoSession.Loader()
                .uri(url)
                .flags(GeckoSession.LOAD_FLAGS_REPLACE_HISTORY),
        )
    }

    override fun restoreState(serializedState: String) {
        if (isClosed) return
        cancelPendingRecovery()
        lastSerializedState = serializedState
        val state = GeckoSession.SessionState.fromString(serializedState)
        if (state != null) {
            appLoadAtMs = SystemClock.elapsedRealtime()
            isRestoringSession = true
            if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(lastUrl) &&
                com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(committedUrl)
            ) {
                pendingNonBlankTargetUrl = lastUrl
                nonBlankNavigationStarted = false
            }
            listener.onPageLoadEvent(
                tabId,
                com.etched.browser.engineapi.PageLoadEvent(
                    kind = com.etched.browser.engineapi.PageLoadEventKind.SESSION_RESTORE_START,
                    url = lastUrl,
                ),
            )
            session.restoreState(state)
        } else {
            load(lastUrl)
        }
    }

    override fun goBack() {
        if (isClosed || !session.isOpen) return
        session.goBack()
    }

    override fun goForward() {
        if (isClosed || !session.isOpen) return
        session.goForward()
    }

    override fun reload() {
        if (isClosed) return
        cancelPendingRecovery()
        userStopped = false
        pendingRedirectStart = false
        lastDispatchedLoadUrl = null
        if (!session.isOpen) {
            ensureOpen()
            return
        }
        session.reload()
    }

    override fun stop() {
        if (isClosed || !session.isOpen) return
        userStopped = true
        pendingNonBlankTargetUrl = null
        nonBlankNavigationStarted = false
        pendingRedirectStart = false
        listener.onPageLoadEvent(
            tabId,
            com.etched.browser.engineapi.PageLoadEvent(
                kind = com.etched.browser.engineapi.PageLoadEventKind.STOP_REQUESTED,
                url = lastUrl,
                success = false,
            ),
        )
        session.stop()
    }

    internal fun isSameDocumentNavigation(previousUrl: String, nextUrl: String): Boolean {
        if (previousUrl.isBlank() || nextUrl.isBlank()) return false
        val prevBase = previousUrl.substringBefore('#')
        val nextBase = nextUrl.substringBefore('#')
        return prevBase == nextBase
    }

    override fun exitFullScreen() {
        if (isClosed || !session.isOpen) return
        session.exitFullScreen()
    }

    override fun setActive(active: Boolean) {
        if (isClosed || !session.isOpen) return
        session.setActive(active)
    }

    override fun setPriorityHigh(high: Boolean) {
        if (isClosed || !session.isOpen) return
        runCatching {
            session.setPriorityHint(
                if (high) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT,
            )
        }
    }

    override fun flushSessionState() {
        if (isClosed || !session.isOpen) return
        runCatching { session.flushSessionState() }
    }

    override fun isLoadingNow(): Boolean =
        !isClosed && (isPageLoading || isCommittedPageLoading)

    override fun checkContainsFormData(onResult: (Boolean) -> Unit) {
        if (isClosed || !session.isOpen) {
            onResult(false)
            return
        }
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        lateinit var timeoutRunnable: Runnable
        val finish: (Boolean) -> Unit = { hasForm ->
            if (settled.compareAndSet(false, true)) {
                wrapperMainHandler.removeCallbacks(timeoutRunnable)
                onResult(hasForm)
            }
        }
        timeoutRunnable = Runnable {
            // Fail safe: protect tab if form-data IPC stalls.
            finish(true)
        }
        wrapperMainHandler.postDelayed(timeoutRunnable, FORM_DATA_CHECK_TIMEOUT_MS)
        runCatching {
            session.containsFormData().accept(
                { hasForm -> finish(hasForm == true) },
                { finish(true) },
            )
        }.onFailure {
            finish(true)
        }
    }

    override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {
        if (isClosed) return false
        if (UrlParser.isExtensionPage(lastUrl)) return false
        // Identity goes through UserAgentPolicy: no manual UA string is ever
        // set; desktop mode is GeckoView's own UA + viewport mode pair
        // (stock Firefox "Request desktop site" sets both). The override
        // stays pinned to the policy value (null = no override).
        if (isDebug) {
            val safeUrl = if (UrlParser.isExtensionPage(lastUrl)) "moz-extension://<redacted>" else lastUrl
            android.util.Log.d(
                "etched.desktop",
                "tab=${tabId.take(8)} enabled=$enabled reloadPage=$reloadPage url=$safeUrl",
            )
        }
        return try {
            session.settings.userAgentOverride = UserAgentPolicy.sessionOverride()
            session.settings.userAgentMode =
                if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            session.settings.viewportMode =
                if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            listener.onStateChanged(tabId) { it.copy(desktopMode = enabled) }
            if (reloadPage && lastUrl.isNotBlank() && lastUrl != "about:blank") {
                lastDispatchedLoadUrl = null
                session.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE)
            }
            true
        } catch (t: Throwable) {
            if (isDebug) {
                android.util.Log.w("etched.desktop", "setDesktopMode failed tab=${tabId.take(8)} enabled=$enabled", t)
            }
            false
        }
    }

    override fun findInPage(query: String, forward: Boolean) {
        if (isClosed || !session.isOpen) return
        if (query.isBlank()) {
            clearFind()
            return
        }
        // Highlight every match (current-match emphasis + scroll-into-view
        // are the engine finder's own behaviour; javap-verified GV 162).
        runCatching {
            session.finder.setDisplayFlags(GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL)
        }
        val flags = if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS
        session.finder.find(query, flags).accept(
            { res ->
                listener.onStateChanged(tabId) {
                    it.copy(
                        findCurrent = res?.current ?: 0,
                        findTotal = res?.total ?: 0,
                        findWrapped = res?.wrapped ?: false,
                    )
                }
            },
            {
                listener.onStateChanged(tabId) { it.copy(findCurrent = 0, findTotal = 0, findWrapped = false) }
            },
        )
    }

    /**
     * The browser response body is the source of truth: replaying only its URL loses
     * POST bodies and one-shot authenticated or signed responses.
     */
    private fun handleExternalResponse(session: GeckoSession, response: WebResponse) {
        fun header(name: String): String? =
            response.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        val safeHeaders = response.headers.filterKeys { name ->
            name.equals("Content-Disposition", ignoreCase = true) ||
                name.equals("Content-Type", ignoreCase = true) ||
                name.equals("Content-Length", ignoreCase = true) ||
                name.equals("ETag", ignoreCase = true) ||
                name.equals("Last-Modified", ignoreCase = true)
        }
        val mime = header("Content-Type")?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
        val fallbackName = if (response.uri.startsWith("http://", true) || response.uri.startsWith("https://", true)) {
            response.uri.substringBefore('?').substringAfterLast('/').ifBlank { "download" }
        } else {
            "download"
        }
        val crudeName = header("Content-Disposition")
            ?.substringAfter("filename=", "")?.trim()?.trim('"')?.substringBefore(';')
            ?.takeIf { it.isNotBlank() }
            ?: fallbackName
        val requestId = UUID.randomUUID().toString()
        fun baseRequest(total: Long, drainedPath: String?) = ExternalDownloadRequest(
            requestId = requestId,
            tabId = tabId,
            url = response.uri,
            filename = crudeName,
            mimeType = mime,
            totalBytes = total,
            statusCode = response.statusCode,
            isPrivate = session.settings.usePrivateMode,
            userAgent = UserAgentPolicy.wireUserAgent(
                desktopMode = session.settings.userAgentMode == GeckoSessionSettings.USER_AGENT_MODE_DESKTOP,
                liveMobileUserAgent = GeckoSession.getDefaultUserAgent(),
                customUserAgent = session.settings.userAgentOverride,
            ),
            referer = lastUrl.takeIf { it.isNotBlank() && it != response.uri && it != "about:blank" },
            etag = header("ETag"),
            lastModified = header("Last-Modified"),
            headers = safeHeaders,
            drainedTempPath = drainedPath,
            source = ExternalDownloadSource.HTTP_RESPONSE,
        )

        when (DownloadRouting.route(baseRequest(-1L, null))) {
            DownloadRoute.EXTENSION_INSTALL -> {
                runCatching { response.body?.close() }
                if (AmoOriginPolicy.isAmoOrigin(response.uri)) {
                    onAmoXpiRequested(response.uri)
                }
                return
            }
            DownloadRoute.IGNORE -> {
                runCatching { response.body?.close() }
                return
            }
            DownloadRoute.DRAIN_INLINE,
            DownloadRoute.CAPTURE_HTTP_RESPONSE -> {
                val isInline = DownloadRouting.route(baseRequest(-1L, null)) == DownloadRoute.DRAIN_INLINE
                val body = response.body
                val dir = downloadCacheDir
                val executor = downloadDrainExecutor
                if (body == null || dir == null || executor == null) {
                    runCatching { body?.close() }
                    listener.onExternalDownload(
                        baseRequest(-1L, null).copy(captureError = "The browser response body is unavailable.")
                    )
                    return
                }
                val isPrivate = session.settings.usePrivateMode
                val maxStagingBytes = if (isPrivate) {
                    DownloadResponseStager.PRIVATE_MAX_BYTES
                } else {
                    DownloadResponseStager.DEFAULT_MAX_BYTES
                }
                onInlineDrainStarted(tabId)
                try {
                    executor.execute {
                        var tmp: File? = null
                        var capture: DownloadResponseCapture? = null
                        try {
                            val stager = DownloadResponseStager(dir, maxBytes = maxStagingBytes)
                            val target = stager.stagingFile(requestId)
                            val expectedBytes = header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                            val activeCapture = DownloadResponseCapture(expectedBytes)
                                .also { it.setCancelAction { runCatching { body.close() } } }
                            capture = activeCapture
                            val req = baseRequest(activeCapture.expectedBytes, target.absolutePath).copy(
                                source = if (isInline) ExternalDownloadSource.INLINE_DRAIN else ExternalDownloadSource.HTTP_RESPONSE,
                                captureState = activeCapture,
                            )
                            listener.onExternalDownload(req)
                            val file = stager.stage(
                                requestId,
                                body,
                                beforeRead = activeCapture::beforeRead,
                                onBytesCopied = activeCapture::reportBytes,
                                expectedBytes = activeCapture.expectedBytes,
                            )
                            tmp = file
                            // Status 0 accepted only for blob: with a (non-empty) body.
                            val acceptZero = !isInline ||
                                !response.uri.startsWith("blob:", ignoreCase = true) ||
                                response.statusCode != 0
                            if (acceptZero || file.length() > 0L) {
                                activeCapture.complete()
                                tmp = null // ownership transferred to the download manager
                            } else {
                                activeCapture.fail("The browser response was empty.")
                            }
                        } catch (error: Throwable) {
                            runCatching { body.close() }
                            val msg = error.message?.takeIf {
                                it.contains("storage", ignoreCase = true) ||
                                    it.contains("limit", ignoreCase = true) ||
                                    it.contains("expected bytes", ignoreCase = true)
                            } ?: "Could not save the browser response."
                            capture?.fail(msg) ?: listener.onExternalDownload(
                                baseRequest(-1L, null).copy(captureError = msg)
                            )
                        } finally {
                            runCatching { body.close() }
                            runCatching { tmp?.delete() }
                            onInlineDrainFinished(tabId)
                        }
                    }
                } catch (_: Throwable) {
                    runCatching { body.close() }
                    onInlineDrainFinished(tabId)
                    listener.onExternalDownload(
                        baseRequest(-1L, null).copy(captureError = "Could not start saving the browser response.")
                    )
                }
                return
            }
            else -> {
                runCatching { response.body?.close() }
                return
            }
        }
    }

    override fun clearFind() {
        if (isClosed || !session.isOpen) return
        session.finder.clear()
        listener.onStateChanged(tabId) { it.copy(findCurrent = 0, findTotal = 0, findWrapped = false) }
    }

    fun setKeepMediaActive(keep: Boolean) {
        if (isClosed) return
        val deferred = runCatching { session.sessionPictureInPicture.setKeepActive(keep) }.getOrDefault(false)
        if (!keep && deferred && !isForegroundSession()) {
            session.setActive(false)
        }
    }

    override fun close() {
        isClosed = true
        hasPaintedFirstFrame = false
        cancelPendingRecovery()
        wrapperMainHandler.removeCallbacksAndMessages(null)
        promptQueue.cancelForTab(tabId)
        onCancelTabPermissions(tabId)
        invalidateMediaForNavigationOrReset()
        runCatching { session.sessionPictureInPicture.setKeepActive(false) }
        runCatching {
            session.progressDelegate = null
            session.contentDelegate = null
            session.scrollDelegate = null
            session.promptDelegate = null
            session.navigationDelegate = null
            session.contentBlockingDelegate = null
            session.mediaSessionDelegate = null
            session.autofillDelegate = null
            session.permissionDelegate = null
            session.translationsSessionDelegate = null
        }
        onTabClosed(this)
        session.close()
    }

    private companion object {
        const val FORM_DATA_CHECK_TIMEOUT_MS = 1_500L
    }
}
