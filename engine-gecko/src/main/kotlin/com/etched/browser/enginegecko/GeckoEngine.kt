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

/**
 * GeckoView-backed {@link BrowserEngine}. This module is the sole boundary permitted
 * to import org.mozilla.* (RULE-02).
 */
class GeckoEngine(
    private val appContext: Context,
    private val isDebug: Boolean,
) : BrowserEngine {

    private var runtime: GeckoRuntime? = null
    private var geckoView: GeckoView? = null
    private var popupGeckoView: GeckoView? = null
    private var peekGeckoView: GeckoView? = null
    private var secondaryGeckoView: GeckoView? = null
    private var secondarySession: GeckoSessionWrapper? = null
    private var peekSession: GeckoSession? = null
    private val _peekState = MutableStateFlow(TabRuntimeState(tabId = "peek"))
    val peekState: StateFlow<TabRuntimeState> = _peekState.asStateFlow()
    private var activeSession: GeckoSessionWrapper? = null
    private var lastActiveScrollX: Int = 0
    private var lastActiveScrollY: Int = 0
    private var lastActiveScrollAtMs: Long = 0L
    private var pendingPopupSession: GeckoSession? = null
    private var wasBackgrounded = false
    @Volatile private var surfaceCoverColorArgb: Int = android.graphics.Color.rgb(28, 27, 31)

    private val extensionsManager = GeckoExtensionsManager(
        context = appContext,
        runtimeProvider = { runtime },
        onOpenTab = { url -> activeListener?.onOpenExtensionTab(url, false) },
        onOpenOptions = { extId, url ->
            val handler = onOpenExtensionOptionsPage
            if (handler != null) {
                handler(extId, url)
            } else if (url.isNotBlank()) {
                activeListener?.onOpenExtensionTab(url, false)
            }
        },
        onAttachPopup = { session ->
            pendingPopupSession = session
            val pv = popupGeckoView
            if (pv != null) {
                if (session != null) {
                    if (pv.session !== session) {
                        pv.releaseSession()
                        pv.setSession(session)
                        pv.coverUntilFirstPaint(surfaceCoverColorArgb)
                    }
                } else {
                    pv.releaseSession()
                }
            }
        },
        onExtensionWired = { ext ->
            when (ext.id) {
                BuiltInExtensions.ETCHED_SHIELD.id -> attachShieldMessageDelegate(ext)
                BuiltInExtensions.ETCHED_MEDIA.id -> attachMediaMessageDelegate(ext)
                BuiltInExtensions.ETCHED_THEME.id -> attachThemeMessageDelegate(ext)
            }
        },
        onCreateTabSession = { url, isPrivate, active, pinned, geckoSession, extensionOrigin ->
            val listener = activeListener ?: return@GeckoExtensionsManager
            val tabId = java.util.UUID.randomUUID().toString()
            val wrapper = createSessionInternal(
                tabId = tabId,
                isPrivate = isPrivate,
                listener = listener,
                existingSession = geckoSession,
                initialUrl = url,
                initialExtensionOrigin = extensionOrigin,
            )
            listener.onExtensionNewTabSession(url, isPrivate, active, pinned, wrapper)
        },
        onCloseTabSession = { tabId ->
            activeListener?.onExtensionCloseTab(tabId)
        },
        onUpdateTabSession = { tabId, update ->
            activeListener?.onExtensionUpdateTab(tabId, update)
        },
        onExtensionDownload = { url, filename, isPrivate ->
            activeListener?.onExternalDownload(
                com.etched.browser.engineapi.ExternalDownloadRequest(
                    requestId = java.util.UUID.randomUUID().toString(),
                    tabId = activeSession?.tabId.orEmpty(),
                    url = url,
                    filename = filename.orEmpty(),
                    isPrivate = isPrivate,
                ),
            )
        },
        onClearHistorySince = { sinceMs ->
            onClearExtensionHistory?.invoke(sinceMs)
        },
        onClearDownloadsSince = { sinceMs ->
            onClearExtensionDownloads?.invoke(sinceMs)
        },
        activeSessionContextIdProvider = { isPrivate ->
            com.etched.browser.engineapi.SessionContextPolicy.geckoSessionContextId(activeContextId, isPrivate)
        },
    )

    private var activeListener: EngineSessionListener? = null

    var onOpenExtensionOptionsPage: ((extensionId: String, url: String) -> Unit)? = null
    var onExternalUriRequested: ((String) -> Unit)? = null
    var onAppLinkNavigation: ((AppLinkNavRequest) -> AppLinkNavOutcome)? = null
    var onClearExtensionHistory: ((Long) -> Unit)? = null
    var onClearExtensionDownloads: ((Long) -> Unit)? = null

    @Volatile
    private var activityLauncher: GeckoIntentSenderLauncher? = null

    fun registerActivityLauncher(launcher: GeckoIntentSenderLauncher) {
        activityLauncher = launcher
        runtime?.let { syncRuntimeActivityDelegate(it) }
    }

    fun unregisterActivityLauncher(launcher: GeckoIntentSenderLauncher) {
        if (activityLauncher === launcher) {
            activityLauncher = null
            runtime?.let { syncRuntimeActivityDelegate(it) }
        }
    }

    private fun syncRuntimeActivityDelegate(rt: GeckoRuntime) {
        val applyDelegate = Runnable {
            val currentLauncher = activityLauncher
            if (currentLauncher == null) {
                rt.activityDelegate = null
                return@Runnable
            }
            rt.activityDelegate = GeckoRuntime.ActivityDelegate { pendingIntent ->
                if (pendingIntent == null) {
                    return@ActivityDelegate GeckoResult.fromException(
                        IllegalArgumentException("Missing PendingIntent"),
                    )
                }
                val launcher = activityLauncher ?: return@ActivityDelegate GeckoResult.fromException(
                    IllegalStateException("No active Activity"),
                )
                val result = GeckoResult<android.content.Intent>()
                val completed = AtomicBoolean(false)
                launcher.startIntentSenderForResult(pendingIntent.intentSender) { data ->
                    if (completed.compareAndSet(false, true)) {
                        // WebAuthnTokenManager dereferences the Intent without a null check,
                        // so cancellations must complete exceptionally rather than with null.
                        if (data != null) {
                            result.complete(data)
                        } else {
                            result.completeExceptionally(
                                java.util.concurrent.CancellationException("Activity result cancelled"),
                            )
                        }
                    }
                }
                result
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyDelegate.run()
        } else {
            mainHandler.post(applyDelegate)
        }
    }

    val extensionIcons: StateFlow<Map<String, Bitmap>>
        get() = extensionsManager.extensionIcons

    override val isStarted: Boolean
        get() = runtime != null

    /** Lazily created on first download; never touched during cold start. */
    val downloadTransport: DownloadTransport by lazy { GeckoDownloadTransport { runtime } }

    /** Lazily created on first omnibox focus; never touched during cold start. */
    override val suggestionTransport: com.etched.browser.engineapi.SuggestionTransport by lazy {
        GeckoSuggestionTransport { runtime }
    }

    private val geckoBackdropCapture by lazy {
        GeckoBackdropCapture { geckoView }
    }

    /** Live backdrop region capture for glass surfaces; created lazily on first capture. */
    override val backdropCapture: com.etched.browser.engineapi.BackdropCapture
        get() = geckoBackdropCapture

    /**
     * Direct-bitmap backdrop capture (no PNG round-trip). The returned bitmap
     * is caller-owned and must be recycled by the consumer.
     */
    suspend fun captureBackdropRegion(
        region: com.etched.browser.engineapi.BackdropRegion,
        maxDimensionPx: Int,
    ): Bitmap? = geckoBackdropCapture.captureRegionBitmap(region, maxDimensionPx)

    override suspend fun sampleTopStripColor(topOffsetPx: Int): Int? =
        geckoBackdropCapture.sampleTopStripArgb(topOffsetPx)

    private val activeInlineDrains: MutableSet<String> =
        ConcurrentHashMap.newKeySet<String>()
    private val downloadDrainExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "etched-download-drain").apply { isDaemon = true }
    }

    override fun hasActiveInlineDrain(tabId: String): Boolean = tabId in activeInlineDrains

    /** Attachment PDFs must surface as external responses, not inline renders (javap-verified pref name). */
    override fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        pipRestoreTimeoutRunnable = null
        activeListener = null
        onOpenExtensionOptionsPage = null
        onExternalUriRequested = null
        onAppLinkNavigation = null
        onViewportTouchUp = null
        onViewportTap = null
        onActiveScrollChanged = null
        pullGestureHandler = null
        onBackdropSurfaceChanged = null
        onMainViewReadyListener = null

        watchedSurfaceView?.holder?.removeCallback(surfaceWatcher)
        watchedSurfaceView = null

        runCatching { shieldPort?.setDelegate(null) }
        runCatching { shieldPort?.disconnect() }
        shieldPort = null
        runCatching { mediaPort?.setDelegate(null) }
        runCatching { mediaPort?.disconnect() }
        mediaPort = null
        runCatching { themePort?.setDelegate(null) }
        runCatching { themePort?.disconnect() }
        themePort = null

        releaseGeckoSessionFromView(geckoView)
        geckoView = null
        releaseGeckoSessionFromView(mainGeckoView)
        mainGeckoView = null
        runCatching { popupGeckoView?.releaseSession() }
        popupGeckoView = null
        runCatching { peekGeckoView?.releaseSession() }
        peekGeckoView = null
        destroySecondaryView()

        runCatching {
            peekSession?.let { ps ->
                ps.progressDelegate = null
                ps.navigationDelegate = null
                ps.contentDelegate = null
                ps.close()
            }
        }
        peekSession = null
        runCatching { pendingPopupSession?.close() }
        pendingPopupSession = null

        val sessionsSnapshot = liveSessions.toList()
        liveSessions.clear()
        sessionsSnapshot.forEach { wrapper ->
            runCatching { wrapper.close() }
        }
        activeSession = null

        extensionsManager.detachRuntime(runtime)
        runCatching { downloadDrainExecutor.shutdownNow() }
    }

    private fun applyDownloadPrefs() {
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
    private fun applyIdentityPrefs(rt: GeckoRuntime) {
        runCatching {
            rt.settings.setFingerprintingProtection(false)
            rt.settings.setFingerprintingProtectionPrivateBrowsing(false)
            rt.settings.locales = systemLocaleTags()
        }
        com.etched.browser.engineapi.EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS.forEach { (pref, value) ->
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

    override fun currentUserAgent(desktopMode: Boolean): String? =
        UserAgentPolicy.wireUserAgent(desktopMode, GeckoSession.getDefaultUserAgent())

    private fun systemLocaleTags(): Array<String> {
        val locales = appContext.resources.configuration.locales
        val raw = ArrayList<String>(locales.size().coerceAtLeast(1))
        for (i in 0 until locales.size()) {
            locales[i]?.toLanguageTag()?.let { raw += it }
        }
        return com.etched.browser.engineapi.EngineIdentityRules
            .normalizeLocaleTags(raw)
            .toTypedArray()
    }

    override fun refreshSystemLocales() {
        val rt = runtime ?: return
        runCatching { rt.settings.locales = systemLocaleTags() }
    }

    @Volatile
    private var faviconExecutor: org.mozilla.geckoview.GeckoWebExecutor? = null

    override fun fetchFavicon(
        url: String,
        originUrl: String,
        isPrivate: Boolean,
    ): com.etched.browser.engineapi.FaviconFetchResult? {
        val rt = runtime ?: return null
        val exec = faviconExecutor ?: org.mozilla.geckoview.GeckoWebExecutor(rt).also {
            faviconExecutor = it
        }
        val isDesktop = activeSession?.session?.settings?.userAgentMode ==
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        val userAgent = UserAgentPolicy.wireUserAgent(isDesktop, GeckoSession.getDefaultUserAgent())
            ?.takeIf { UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
            ?: return null

        var currentUrl = url
        var redirects = 0
        while (true) {
            if (!com.etched.browser.engineapi.FaviconUrlPolicy.isSameSiteRedirect(originUrl, currentUrl)) {
                return null
            }
            if (com.etched.browser.engineapi.PublicNetworkPolicy.resolvePublicAddress(currentUrl, requireHttps = false) == null) {
                return null
            }
            val stepResult = fetchSingleFaviconHop(exec, currentUrl, userAgent, isPrivate) ?: return null
            if (stepResult.redirectLocation != null) {
                if (redirects >= 2) return null
                val nextUrl = com.etched.browser.engineapi.FaviconUrlPolicy.resolveCandidateUrl(
                    stepResult.redirectLocation,
                    currentUrl,
                ) ?: return null
                currentUrl = nextUrl
                redirects++
                continue
            }
            val bytes = stepResult.bytes ?: return null
            return com.etched.browser.engineapi.FaviconFetchResult(
                bytes = bytes,
                contentType = stepResult.contentType,
                finalUrl = currentUrl,
            )
        }
    }

    private data class FaviconHopResult(
        val bytes: ByteArray? = null,
        val contentType: String? = null,
        val redirectLocation: String? = null,
    )

    private fun fetchSingleFaviconHop(
        exec: org.mozilla.geckoview.GeckoWebExecutor,
        url: String,
        userAgent: String,
        isPrivate: Boolean,
    ): FaviconHopResult? {
        val future = java.util.concurrent.CompletableFuture<FaviconHopResult?>()
        val geckoResultRef = java.util.concurrent.atomic.AtomicReference<org.mozilla.geckoview.GeckoResult<org.mozilla.geckoview.WebResponse>?>(null)
        mainHandler.post {
            runCatching {
                val req = org.mozilla.geckoview.WebRequest.Builder(url)
                    .method("GET")
                    .referrer(null)
                    .header("Accept", "image/png,image/webp,image/jpeg,image/x-icon,image/vnd.microsoft.icon,image/*;q=0.5")
                    .header("User-Agent", userAgent)
                    .cacheMode(
                        if (isPrivate) org.mozilla.geckoview.WebRequest.CACHE_MODE_NO_STORE
                        else org.mozilla.geckoview.WebRequest.CACHE_MODE_DEFAULT,
                    )
                    .build()
                val flags = org.mozilla.geckoview.GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS or
                    org.mozilla.geckoview.GeckoWebExecutor.FETCH_FLAGS_NO_REDIRECTS or
                    (if (isPrivate) org.mozilla.geckoview.GeckoWebExecutor.FETCH_FLAGS_PRIVATE else 0)
                val res = exec.fetch(req, flags)
                geckoResultRef.set(res)
                res.withHandler(mainHandler)
                    .accept(
                        { resp ->
                            if (resp == null) {
                                future.complete(null)
                                return@accept
                            }
                            if (resp.statusCode in 300..399) {
                                val loc = resp.headers.entries.firstOrNull {
                                    it.key.equals("Location", ignoreCase = true)
                                }?.value?.trim()
                                runCatching { resp.body?.close() }
                                future.complete(if (!loc.isNullOrBlank()) FaviconHopResult(redirectLocation = loc) else null)
                                return@accept
                            }
                            if (resp.statusCode !in 200..299 || resp.body == null) {
                                runCatching { resp.body?.close() }
                                future.complete(null)
                                return@accept
                            }
                            val contentType = resp.headers.entries.firstOrNull {
                                it.key.equals("Content-Type", ignoreCase = true)
                            }?.value
                            if (!com.etched.browser.engineapi.FaviconCandidateSelector.isAllowedContentType(contentType, url)) {
                                runCatching { resp.body?.close() }
                                future.complete(null)
                                return@accept
                            }
                            downloadDrainExecutor.execute {
                                val bytes = runCatching {
                                    resp.setReadTimeoutMillis(5_000L)
                                    resp.body?.use { stream ->
                                        val buf = ByteArray(8 * 1024)
                                        val out = java.io.ByteArrayOutputStream()
                                        var total = 0
                                        while (true) {
                                            val n = stream.read(buf)
                                            if (n < 0) break
                                            total += n
                                            if (total > com.etched.browser.engineapi.FaviconCandidateSelector.MAX_ICON_BYTES) {
                                                return@runCatching null
                                            }
                                            out.write(buf, 0, n)
                                        }
                                        out.toByteArray()
                                    }
                                }.getOrNull()
                                future.complete(
                                    if (bytes != null) FaviconHopResult(bytes = bytes, contentType = contentType)
                                    else null,
                                )
                            }
                        },
                        { future.complete(null) },
                    )
            }.onFailure { future.complete(null) }
        }
        return runCatching { future.get(5_500L, java.util.concurrent.TimeUnit.MILLISECONDS) }
            .onFailure { runCatching { geckoResultRef.get()?.cancel() } }
            .getOrNull()
    }

    private val permPrefs = appContext.getSharedPreferences("etched_site_perms", Context.MODE_PRIVATE)
    private val privateSessionPermissions = ConcurrentHashMap<String, Boolean>()
    private val _pendingPermPrompt = MutableStateFlow<SitePermissionPrompt?>(null)
    private val _sitePermissions = MutableStateFlow<List<SitePermissionRecord>>(readSavedPermissions())
    private val _blockedRequests = MutableStateFlow<Map<String, List<BlockedRequestEvent>>>(emptyMap())
    override val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>> = _blockedRequests.asStateFlow()
    private val _permissionRadarLog = MutableStateFlow<List<PermissionRadarEvent>>(emptyList())
    override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = _permissionRadarLog.asStateFlow()

    @Volatile
    private var backgroundAudioEnabled: Boolean = false
    private val liveSessions = CopyOnWriteArrayList<GeckoSessionWrapper>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pipPlayRetryDelaysMs = longArrayOf(80L, 220L, 500L, 1_000L, 1_800L)
    private var nextSessionToken = 1L
    private var mainViewToken = 0L
    private var activityCallbackToken = 0L
    private var mainGeckoView: EtchedGeckoView? = null
    private var inPictureInPicture = false
    private var miniPlayerActive = false
    private var miniPlayerTransitionAtMs = 0L
    private var miniPlayerOwnerTabId: String? = null
    private var pictureInPicturePlaybackExpected = false
    private var explicitUserPaused = false
    private var pipTransitionStartedAtMs = 0L
    private var pipPlayRetryGeneration = 0
    private var pipOwnerTabId: String? = null
    private var pipOwnerSessionToken: Long = 0L
    private var pipOwnerNavGen: Long = 0L
    private var pipCompositorSession: GeckoSession? = null
    private val videoLayoutTracker = VideoLayoutProtocolTracker()
    private var pendingRestoreAckCallback: ((Boolean) -> Unit)? = null
    private var pipRestoreTimeoutRunnable: Runnable? = null
    private data class InlineVideoDimensions(
        val width: Int,
        val height: Int,
        val navGeneration: Long,
    )

    private val mediaStatesByTab = ConcurrentHashMap<String, MediaPlaybackState>()
    private val inlineVideoMetaByTab = ConcurrentHashMap<String, InlineVideoDimensions>()

    private val promptQueue = WebPromptQueue()
    override val activeWebPrompt: StateFlow<WebPromptRequest?> = promptQueue.visiblePrompt

    override fun setSelectedTabForPrompts(tabId: String) {
        promptQueue.setSelectedTab(tabId)
    }

    override fun cancelPromptsForTab(tabId: String) {
        promptQueue.cancelForTab(tabId)
    }

    fun completeWebPrompt(promptId: String, outcome: WebPromptOutcome) {
        promptQueue.complete(promptId, outcome)
    }

    fun cancelAllPrompts() {
        promptQueue.cancelAll()
    }

    @Volatile
    private var activeMediaSession: MediaSession? = null
    private val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)

    private fun mediaSessionForCommand(tabId: String? = null): MediaSession? {
        val targetId = tabId ?: _mediaState.value?.tabId ?: pipOwnerTabId ?: activeSession?.tabId
        if (targetId != null) {
            liveSessions.firstOrNull { !it.isPrivateTab && it.tabId == targetId }
                ?.currentCommandMediaSession()
                ?.let { return it }
        }
        return activeMediaSession
    }

    private fun resolvePublishedMediaState(): MediaPlaybackState? {
        val pipId = pipOwnerTabId?.takeIf { inPictureInPicture || isTransitionWindowActive() }
        if (pipId != null) {
            mediaStatesByTab[pipId]?.takeIf { !it.isPrivate && it.isActive }?.let { return it }
        }
        activeSession?.takeUnless { it.isPrivateTab }?.let { active ->
            mediaStatesByTab[active.tabId]?.takeIf { !it.isPrivate && it.isActive }?.let { return it }
        }
        return mediaStatesByTab.values.firstOrNull { !it.isPrivate && it.isActive && it.isPlaying }
            ?: mediaStatesByTab.values.firstOrNull { !it.isPrivate && it.isActive }
    }

    private fun publishResolvedMediaState() {
        _mediaState.value = resolvePublishedMediaState()
    }

    override val media: MediaPlaybackController = object : MediaPlaybackController {
        override val state: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        override fun play() {
            val cur = _mediaState.value
            if (cur?.isPrivate == true) return
            explicitUserPaused = false
            sendPipControl("play")
            if (inPictureInPicture || isTransitionWindowActive()) {
                pictureInPicturePlaybackExpected = true
                resumePictureInPicturePlayback()
            } else {
                mediaSessionForCommand(cur?.tabId)?.play()
            }
        }

        override fun pause() {
            val cur = _mediaState.value
            pictureInPicturePlaybackExpected = false
            explicitUserPaused = true
            pipPlayRetryGeneration++
            sendPipControl("pause")
            val targetSession = mediaSessionForCommand(cur?.tabId)
            if (inPictureInPicture) {
                mainHandler.postDelayed(
                    { if (!pictureInPicturePlaybackExpected) targetSession?.pause() },
                    80L,
                )
            } else {
                targetSession?.pause()
            }
            if (cur != null) {
                val updated = cur.copy(isPlaying = false, playbackRate = 0f)
                mediaStatesByTab[cur.tabId] = updated
                publishResolvedMediaState()
            }
        }

        override fun stop() {
            val cur = _mediaState.value
            pictureInPicturePlaybackExpected = false
            explicitUserPaused = false
            pipPlayRetryGeneration++
            sendPipControl("pause")
            mediaSessionForCommand(cur?.tabId)?.stop()
            if (cur != null) {
                mediaStatesByTab.remove(cur.tabId)
            } else {
                mediaStatesByTab.clear()
            }
            activeMediaSession = null
            liveSessions.forEach { it.setKeepMediaActive(false) }
            publishResolvedMediaState()
        }

        override fun nextTrack() {
            val cur = _mediaState.value
            if (cur?.isPrivate == true) return
            mediaSessionForCommand(cur?.tabId)?.nextTrack()
        }

        override fun previousTrack() {
            val cur = _mediaState.value
            if (cur?.isPrivate == true) return
            mediaSessionForCommand(cur?.tabId)?.previousTrack()
        }

        override fun seekTo(positionMs: Long) {
            val cur = _mediaState.value ?: return
            if (cur.isPrivate || !cur.canSeek || cur.durationMs <= 0L) return
            val clamped = positionMs.coerceIn(0L, cur.durationMs)
            mediaSessionForCommand(cur.tabId)?.seekTo(clamped / 1000.0, true)
            mediaStatesByTab[cur.tabId] = cur.copy(positionMs = clamped)
            publishResolvedMediaState()
        }

        override fun seekBy(deltaMs: Long) {
            val cur = _mediaState.value ?: return
            if (cur.isPrivate) return
            val targetSession = mediaSessionForCommand(cur.tabId)
            if (cur.durationMs > 0L && cur.canSeek && cur.positionMs >= 0L) {
                seekTo(cur.positionMs + deltaMs)
            } else if (deltaMs >= 0L) {
                targetSession?.seekForward()
            } else {
                targetSession?.seekBackward()
            }
        }

        override fun toggleMute() {
            val cur = _mediaState.value ?: return
            val nextMuted = !cur.isMuted
            mediaSessionForCommand(cur.tabId)?.muteAudio(nextMuted)
            mediaStatesByTab[cur.tabId] = cur.copy(isMuted = nextMuted)
            publishResolvedMediaState()
        }
    }

    @Volatile
    private var shieldPort: WebExtension.Port? = null

    @Volatile
    private var mediaPort: WebExtension.Port? = null

    @Volatile
    private var themePort: WebExtension.Port? = null

    @Volatile private var bottomBarProbeEnabled: Boolean = true

    override fun setBottomBarProbeEnabled(enabled: Boolean) {
        if (bottomBarProbeEnabled == enabled) return
        bottomBarProbeEnabled = enabled
        runCatching {
            themePort?.postMessage(
                JSONObject().apply {
                    put("type", "bottom_probe_config")
                    put("enabled", enabled)
                },
            )
        }
    }

    @Volatile
    private var wiredShieldExtension: WebExtension? = null

    @Volatile
    private var wiredMediaExtension: WebExtension? = null

    @Volatile
    private var wiredThemeExtension: WebExtension? = null

    @Volatile
    private var pendingFilterPayloads: List<JSONObject> = emptyList()

    private fun buildFilterPayloads(
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
        profileAllowlist: Set<String> = emptySet(),
        privateAllowlist: Set<String> = emptySet(),
    ): List<JSONObject> {
        val list = ArrayList<JSONObject>()
        list.add(
            JSONObject().apply {
                put("type", "rules_begin")
                put("patterns", JSONArray(blockedPatterns))
                put("allowlist", JSONArray(allowlistedHosts.toList()))
                put("profileAllowlist", JSONArray(profileAllowlist.toList()))
                put("privateAllowlist", JSONArray(privateAllowlist.toList()))
            },
        )
        blockedDomains.asSequence().chunked(15_000).forEach { chunk ->
            list.add(
                JSONObject().apply {
                    put("type", "rules_chunk")
                    put("domains", chunk.joinToString("\n"))
                },
            )
        }
        return list
    }

    @Volatile
    private var currentTrackingProtectionLevel: TrackingProtectionLevel = TrackingProtectionLevel.STANDARD

    @Volatile
    private var globalAllowlistedHosts: Set<String> = emptySet()

    @Volatile
    private var profileAllowlistedHosts: Map<String, Set<String>> = emptyMap()

    @Volatile
    private var privateAllowlistedHosts: Set<String> = emptySet()

    @Volatile
    private var activeAllowlistContextId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID

    @Volatile
    private var linkCleaningEnabled: Boolean = true

    @Volatile
    private var popupBlockingEnabled: Boolean = true

    @Volatile
    private var autoconsentEnabled: Boolean = true

    @Volatile
    private var cosmeticFiltersEnabled: Boolean = true

    @Volatile
    private var cosmeticHostResolver: (String) -> com.etched.browser.engineapi.CosmeticHostPayload =
        { com.etched.browser.engineapi.CosmeticHostPayload() }

    @Volatile
    private var scopedCosmeticHostResolver: ((String, String, Boolean) -> com.etched.browser.engineapi.CosmeticHostPayload)? =
        null

    @Volatile
    private var lastScreenTouchAtMs: Long = 0L

    private fun hostMatchesSet(clean: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        if (clean in set) return true
        var cur = stripPort(clean)
        while (cur.isNotEmpty()) {
            if (cur in set) return true
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    private fun isHostAllowlisted(
        host: String,
        contextId: String? = activeAllowlistContextId,
        isPrivate: Boolean = false,
    ): Boolean {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        if (hostMatchesSet(clean, globalAllowlistedHosts)) return true
        if (isPrivate) return hostMatchesSet(clean, privateAllowlistedHosts)
        val ctx = contextId?.trim()?.ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
            ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        val scoped = profileAllowlistedHosts[ctx] ?: return false
        return hostMatchesSet(clean, scoped)
    }

    private fun postProfileAllowlistToShield() {
        val activeList = profileAllowlistedHosts[activeAllowlistContextId].orEmpty()
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "profile_allowlist")
                    put("allowlist", JSONArray(activeList.toList()))
                },
            )
        }
    }

    private fun postPrivateAllowlistToShield() {
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "private_allowlist")
                    put("allowlist", JSONArray(privateAllowlistedHosts.toList()))
                },
            )
        }
    }

    private fun findSessionForShieldEvent(pageUrl: String, incognito: Boolean): GeckoSessionWrapper? {
        val active = activeSession
        if (active != null && active.isPrivateTab == incognito &&
            (pageUrl.isEmpty() || active.matchesThemeUrl(pageUrl))
        ) {
            return active
        }
        if (pageUrl.isEmpty()) return null
        return liveSessions.firstOrNull { wrapper ->
            wrapper.isPrivateTab == incognito && wrapper.matchesThemeUrl(pageUrl)
        }
    }

    private fun stripPort(host: String): String {
        if (host.startsWith("[")) {
            val close = host.indexOf(']')
            return if (close > 0) host.substring(0, close + 1) else host
        }
        val colon = host.lastIndexOf(':')
        if (colon <= 0) return host
        val port = host.substring(colon + 1)
        return if (port.isNotEmpty() && port.all { it in '0'..'9' }) {
            host.substring(0, colon)
        } else {
            host
        }
    }

    private fun shouldEnableTrackingProtection(
        host: String,
        contextId: String? = activeAllowlistContextId,
        isPrivate: Boolean = false,
    ): Boolean =
        currentTrackingProtectionLevel != TrackingProtectionLevel.OFF &&
            (host.isBlank() || !isHostAllowlisted(host, contextId, isPrivate))

    private fun reconcileSessionTrackingProtection() {
        liveSessions.forEach { wrapper ->
            wrapper.session.settings.useTrackingProtection =
                shouldEnableTrackingProtection(wrapper.currentHost, wrapper.contextId, wrapper.isPrivateTab)
        }
    }

    @Volatile private var activeContextId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID

    private fun permKey(origin: String, type: SitePermissionType, contextId: String? = activeContextId): String {
        val host = UrlParser.displayHost(origin).ifBlank { origin }
        val ctx = contextId?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        return if (ctx == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) {
            "${host}|${type.name}"
        } else {
            "${ctx}|${host}|${type.name}"
        }
    }

    override val sitePermissions: SitePermissionsController = object : SitePermissionsController {
        override val pendingPrompt: StateFlow<SitePermissionPrompt?> = _pendingPermPrompt.asStateFlow()
        override val permissions: StateFlow<List<SitePermissionRecord>> = _sitePermissions.asStateFlow()

        override fun refresh() {
            _sitePermissions.value = readSavedPermissions(activeContextId)
        }

        override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {
            permPrefs.edit().putBoolean(permKey(origin, type, activeContextId), allowed).apply()
            _sitePermissions.value = readSavedPermissions(activeContextId)
        }

        override fun setActiveContext(contextId: String?) {
            activeContextId = contextId?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            _sitePermissions.value = readSavedPermissions(activeContextId)
        }

        override fun clearContext(contextId: String) {
            val clean = contextId.trim()
            if (clean.isEmpty() || clean == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return
            val prefix = "$clean|"
            val edit = permPrefs.edit()
            permPrefs.all.keys.filter { it.startsWith(prefix) }.forEach { edit.remove(it) }
            edit.apply()
            if (activeContextId == clean) {
                activeContextId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            }
            _sitePermissions.value = readSavedPermissions(activeContextId)
        }

        override fun exportAllPermissions(): Map<String, List<SitePermissionRecord>> {
            val grouped = LinkedHashMap<String, MutableList<SitePermissionRecord>>()
            for ((key, value) in permPrefs.all) {
                if (value !is Boolean) continue
                val parts = key.split('|')
                val (ctx, origin, typeName) = when (parts.size) {
                    3 -> Triple(parts[0], parts[1], parts[2])
                    2 -> Triple(com.etched.browser.engineapi.DEFAULT_PROFILE_ID, parts[0], parts[1])
                    else -> continue
                }
                val type = runCatching { SitePermissionType.valueOf(typeName) }.getOrNull() ?: continue
                grouped.getOrPut(ctx) { ArrayList() }.add(
                    SitePermissionRecord(origin = origin, type = type, allowed = value),
                )
            }
            return grouped
        }

        override fun importPermissions(entries: Map<String, List<SitePermissionRecord>>): Int {
            if (entries.isEmpty()) return 0
            val edit = permPrefs.edit()
            var count = 0
            for ((ctx, records) in entries) {
                val cleanCtx = ctx.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
                for (rec in records) {
                    if (rec.origin.isBlank()) continue
                    edit.putBoolean(permKey(rec.origin, rec.type, cleanCtx), rec.allowed)
                    count++
                }
            }
            edit.apply()
            _sitePermissions.value = readSavedPermissions(activeContextId)
            return count
        }
    }

    private fun readSavedPermissions(contextId: String = activeContextId): List<SitePermissionRecord> {
        val isDefault = contextId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        val prefix = "$contextId|"
        return permPrefs.all.mapNotNull { (key, value) ->
            if (value !is Boolean) return@mapNotNull null
            val parts = key.split('|')
            val (origin, typeStr) = when {
                isDefault && parts.size == 2 -> parts[0] to parts[1]
                !isDefault && parts.size == 3 && key.startsWith(prefix) -> parts[1] to parts[2]
                else -> return@mapNotNull null
            }
            val type = runCatching { SitePermissionType.valueOf(typeStr) }.getOrNull() ?: return@mapNotNull null
            SitePermissionRecord(origin, type, value)
        }.sortedBy { it.origin }
    }

    private fun lookupSavedPermission(
        origin: String,
        type: SitePermissionType,
        contextId: String? = activeContextId,
    ): Boolean? {
        val key = permKey(origin, type, contextId)
        return if (permPrefs.contains(key)) permPrefs.getBoolean(key, false) else null
    }

    override val extensions: ExtensionsController
        get() = extensionsManager

    private val translationEngine = GeckoTranslationEngine(isRuntimeStarted = { runtime != null })
    override val translations: com.etched.browser.engineapi.TranslationEngine
        get() = translationEngine

    override val storage: StorageClearController = object : StorageClearController {
        override fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit) {
            val rt = runtime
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
            val rt = runtime
            val clean = contextId.trim()
            if (rt == null || clean.isEmpty()) {
                onComplete()
                return
            }
            runCatching { rt.storageController.clearDataForSessionContext(clean) }
            onComplete()
        }
    }

    override val settings: EngineSettingsController = object : EngineSettingsController {
        override fun setTrackingProtection(level: TrackingProtectionLevel) {
            currentTrackingProtectionLevel = level
            val rt = runtime ?: return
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
            val rt = runtime ?: return
            rt.settings.allowInsecureConnections =
                if (enabled) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
        }

        override fun setGlobalPrivacyControl(enabled: Boolean) {
            val rt = runtime ?: return
            rt.settings.setGlobalPrivacyControl(enabled)
        }

        override fun setLinkCleaningEnabled(enabled: Boolean) {
            linkCleaningEnabled = enabled
        }

        override fun setPopupBlockingEnabled(enabled: Boolean) {
            popupBlockingEnabled = enabled
        }

        override fun setDarkThemePreference(dark: Boolean?) {
            val rt = runtime ?: return
            rt.settings.preferredColorScheme = when (dark) {
                true -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
                false -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                null -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            }
        }

        override fun setTextZoomPercent(percent: Int) {
            val rt = runtime ?: return
            if (percent == 100) {
                rt.settings.setAutomaticFontSizeAdjustment(true)
            } else {
                rt.settings.setAutomaticFontSizeAdjustment(false)
                rt.settings.setFontSizeFactor(percent.coerceIn(75, 200) / 100f)
            }
        }

        override fun setCookieBlockingPolicy(policy: CookieBlockingPolicy) {
            val rt = runtime ?: return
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
            globalAllowlistedHosts = allowlistedHosts
            reconcileSessionTrackingProtection()
            val payloads = buildFilterPayloads(
                blockedDomains = blockedDomains,
                blockedPatterns = blockedPatterns,
                allowlistedHosts = allowlistedHosts,
                profileAllowlist = profileAllowlistedHosts[activeAllowlistContextId].orEmpty(),
                privateAllowlist = privateAllowlistedHosts,
            )
            pendingFilterPayloads = payloads
            val port = shieldPort ?: return
            payloads.forEach { payload ->
                runCatching { port.postMessage(payload) }
            }
        }

        override fun setProfileAllowlists(byContextId: Map<String, Set<String>>, activeContextId: String) {
            profileAllowlistedHosts = byContextId
            activeAllowlistContextId = activeContextId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
            reconcileSessionTrackingProtection()
            postProfileAllowlistToShield()
        }

        override fun setPrivateAllowlist(hosts: Set<String>) {
            privateAllowlistedHosts = hosts
            reconcileSessionTrackingProtection()
            postPrivateAllowlistToShield()
        }

        override fun setActiveAllowlistContext(contextId: String) {
            val next = contextId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
            if (activeAllowlistContextId == next) return
            activeAllowlistContextId = next
            postProfileAllowlistToShield()
        }

        override fun setAutoconsentEnabled(enabled: Boolean) {
            autoconsentEnabled = enabled
            val port = shieldPort ?: return
            runCatching {
                port.postMessage(
                    JSONObject().apply {
                        put("type", "autoconsent_config")
                        put("enabled", enabled)
                    },
                )
            }
        }

        override fun setCosmeticFiltersEnabled(enabled: Boolean) {
            cosmeticFiltersEnabled = enabled
            val port = shieldPort ?: return
            runCatching {
                port.postMessage(
                    JSONObject().apply {
                        put("type", "cosmetic_config")
                        put("enabled", enabled)
                    },
                )
            }
        }

        override fun setCosmeticHostResolver(resolver: (host: String) -> com.etched.browser.engineapi.CosmeticHostPayload) {
            cosmeticHostResolver = resolver
        }

        override fun setScopedCosmeticHostResolver(
            resolver: (host: String, contextId: String, isPrivate: Boolean) -> com.etched.browser.engineapi.CosmeticHostPayload,
        ) {
            scopedCosmeticHostResolver = resolver
        }

        override fun setBackgroundAudioEnabled(enabled: Boolean) {
            backgroundAudioEnabled = enabled
            reconcileKeepMediaActive()
        }

        override fun setDnsOverHttps(mode: DohMode, resolverUri: String) {
            val rt = runtime ?: return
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

    // Dynamic-toolbar reservation + explicit safe-area / IME forwarding via GeckoSafeAreaBridge.
    @Volatile private var dynamicToolbarReservationPx = 0
    @Volatile private var dynamicToolbarClippingPx = 0
    @Volatile private var lastAppliedReservationPx = -1
    @Volatile private var lastAppliedClippingPx = -1
    @Volatile private var safeAreaTopPx = 0
    @Volatile private var safeAreaRightPx = 0
    @Volatile private var safeAreaBottomPx = 0
    @Volatile private var safeAreaLeftPx = 0
    @Volatile private var hasInitialSafeAreaInsets = false
    @Volatile private var browserChromeOwnsIme = false
    private var latestRootWindowInsets: WindowInsetsCompat? = null
    private var onMainViewReadyListener: (() -> Unit)? = null

    override val isMainViewReady: Boolean
        get() = mainGeckoView?.let {
            it.isAttachedToWindow && it.width > 0 && it.height > 0 && hasInitialSafeAreaInsets
        } == true

    override fun setOnMainViewReadyListener(listener: (() -> Unit)?) {
        onMainViewReadyListener = listener
        if (isMainViewReady) listener?.invoke()
    }

    private fun notifyMainViewReadyIfReady() {
        if (isMainViewReady) {
            onMainViewReadyListener?.invoke()
        }
    }

    override fun setDynamicToolbar(reservationPx: Int, clippingPx: Int) {
        val view = mainGeckoView
        val maxAllowed = view?.height?.takeIf { it > 1 }?.let { it - 1 } ?: Int.MAX_VALUE
        val reservation = reservationPx.coerceIn(0, maxAllowed)
        val clipping = clippingPx.coerceIn(0, reservation)
        val unchanged = reservation == dynamicToolbarReservationPx &&
            clipping == dynamicToolbarClippingPx &&
            reservation == lastAppliedReservationPx &&
            clipping == lastAppliedClippingPx
        if (unchanged) return
        dynamicToolbarReservationPx = reservation
        dynamicToolbarClippingPx = clipping
        if (view == null) return
        applyDynamicToolbarToView(view)
    }

    private fun applyDynamicToolbarToView(view: GeckoView) {
        val maxAllowed = view.height.takeIf { it > 1 }?.let { it - 1 } ?: Int.MAX_VALUE
        val reservation = dynamicToolbarReservationPx.coerceIn(0, maxAllowed)
        val clipping = dynamicToolbarClippingPx.coerceIn(0, reservation)
        // GV162 subtracts setDynamicToolbarMaxHeight(reservation) from the CSS viewport AND
        // shifts fixed-bottom elements up by setVerticalClipping(offset). Using the delta
        // (clipping - reservation) avoids double-subtracting while the pill is visible (= 0).
        val relativeOffset = clipping - reservation
        val resChanged = reservation != lastAppliedReservationPx
        if (resChanged) {
            view.setDynamicToolbarMaxHeight(reservation)
            lastAppliedReservationPx = reservation
        }
        if (resChanged || relativeOffset != lastAppliedClippingPx) {
            view.setVerticalClipping(relativeOffset)
            lastAppliedClippingPx = relativeOffset
        }
    }

    override fun setSafeAreaInsets(topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int) {
        val top = topPx.coerceAtLeast(0)
        val right = rightPx.coerceAtLeast(0)
        val bottom = bottomPx.coerceAtLeast(0)
        val left = leftPx.coerceAtLeast(0)
        val changed = !hasInitialSafeAreaInsets ||
            top != safeAreaTopPx ||
            right != safeAreaRightPx ||
            bottom != safeAreaBottomPx ||
            left != safeAreaLeftPx
        safeAreaTopPx = top
        safeAreaRightPx = right
        safeAreaBottomPx = bottom
        safeAreaLeftPx = left
        hasInitialSafeAreaInsets = true
        if (changed) {
            mainGeckoView?.replaySafeAreaInsets()
        }
        notifyMainViewReadyIfReady()
    }

    override fun setBrowserChromeOwnsIme(ownsIme: Boolean) {
        if (browserChromeOwnsIme == ownsIme) return
        browserChromeOwnsIme = ownsIme
        mainGeckoView?.dispatchEffectiveWindowInsets()
    }

    fun onRootWindowInsetsChanged(insets: WindowInsetsCompat) {
        latestRootWindowInsets = insets
        mainGeckoView?.dispatchEffectiveWindowInsets()
    }

    private fun effectiveWindowInsetsForRenderer(): WindowInsetsCompat? {
        val raw = latestRootWindowInsets ?: return null
        if (!browserChromeOwnsIme) return raw
        return WindowInsetsCompat.Builder(raw)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
            .setVisible(WindowInsetsCompat.Type.ime(), false)
            .build()
    }

    private fun replaySafeAreaOnView(view: GeckoView) {
        applyDynamicToolbarToView(view)
        (view as? EtchedGeckoView)?.replayAllInsets()
    }

    var onViewportTouchUp: (() -> Unit)? = null
    var onViewportTap: (() -> Unit)? = null
    var onActiveScrollChanged: ((scrollX: Int, scrollY: Int) -> Unit)? = null

    /** Pull-to-refresh bridge (see PullGestureHandler / PullTouchPolicy). */
    var pullGestureHandler: com.etched.browser.engineapi.PullGestureHandler? = null
    var onBackdropSurfaceChanged: ((widthPx: Int, heightPx: Int, surfaceValid: Boolean) -> Unit)? = null
    private var watchedSurfaceView: android.view.SurfaceView? = null
    private val surfaceWatcher = object : android.view.SurfaceHolder.Callback {
        override fun surfaceCreated(holder: android.view.SurfaceHolder) {
            val v = mainGeckoView ?: return
            onBackdropSurfaceChanged?.invoke(v.width, v.height, holder.surface?.isValid == true)
        }

        override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
            onBackdropSurfaceChanged?.invoke(width, height, holder.surface?.isValid == true)
        }

        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
            onBackdropSurfaceChanged?.invoke(0, 0, false)
        }
    }

    private fun attachSurfaceWatcher(root: android.view.View) {
        val sv = findSurfaceView(root) ?: return
        if (watchedSurfaceView === sv) return
        watchedSurfaceView?.holder?.removeCallback(surfaceWatcher)
        watchedSurfaceView = sv
        sv.holder.addCallback(surfaceWatcher)
        val valid = sv.holder.surface?.isValid == true && root.width > 0 && root.height > 0
        if (valid) {
            onBackdropSurfaceChanged?.invoke(root.width, root.height, true)
        }
    }

    private fun findSurfaceView(root: android.view.View): android.view.SurfaceView? {
        if (root is android.view.SurfaceView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findSurfaceView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private inner class EtchedGeckoView(context: Context) : GeckoSafeAreaBridge(context) {
        private var autofillAllowed: Boolean = false
        private var lastBoundSession: GeckoSession? = null

        init {
            setBackgroundColor(surfaceCoverColorArgb)
            coverUntilFirstPaint(surfaceCoverColorArgb)
            applyAutofillBoundary(false)
        }

        private fun applyAutofillBoundary(allow: Boolean) {
            autofillAllowed = allow
            importantForAutofill = if (allow) {
                android.view.View.IMPORTANT_FOR_AUTOFILL_AUTO
            } else {
                android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            if (autofillEnabled != allow) {
                autofillEnabled = allow
            }
        }

        override fun dispatchProvideAutofillStructure(structure: android.view.ViewStructure, flags: Int) {
            if (autofillAllowed) {
                super.dispatchProvideAutofillStructure(structure, flags)
            }
        }

        fun releaseSessionWithAutofillCleanup() {
            val bound = session
            if (bound?.autofillDelegate is ForwardingAutofillDelegate) {
                bound.autofillDelegate = null
            }
            releaseSession()
        }

        fun bindSessionWithAutofill(next: GeckoSession?) {
            val prev = lastBoundSession
            if (GeckoAutofillPolicy.shouldCancelAutofillOnSwitch(prev, next)) {
                applyAutofillBoundary(false)
                if (prev?.autofillDelegate is ForwardingAutofillDelegate) {
                    prev.autofillDelegate = null
                }
                runCatching {
                    context.getSystemService(AutofillManager::class.java)?.cancel()
                }
            }
            if (next == null) {
                if (session != null) {
                    releaseSessionWithAutofillCleanup()
                }
                lastBoundSession = null
                applyAutofillBoundary(false)
                return
            }
            val allow = GeckoAutofillPolicy.isAutofillAllowed(
                hasSession = true,
                isPrivate = next.settings.usePrivateMode,
            )
            if (session !== next) {
                if (autofillEnabled != allow) {
                    autofillEnabled = allow
                }
                releaseSessionWithAutofillCleanup()
                setSession(next)
                coverUntilFirstPaint(surfaceCoverColorArgb)
                if (allow) {
                    val geckoDelegate = next.autofillDelegate
                    if (geckoDelegate != null && geckoDelegate !is ForwardingAutofillDelegate) {
                        next.autofillDelegate = ForwardingAutofillDelegate(geckoDelegate) { autofillAllowed }
                    }
                } else {
                    next.autofillDelegate = null
                }
            }
            lastBoundSession = next
            applyAutofillBoundary(allow)
        }

        fun replaySafeAreaInsets() {
            if (!hasInitialSafeAreaInsets) return
            dispatchSafeAreaInsets(safeAreaTopPx, safeAreaRightPx, safeAreaBottomPx, safeAreaLeftPx)
        }

        fun dispatchEffectiveWindowInsets() {
            effectiveWindowInsetsForRenderer()?.let { dispatchGeckoWindowInsets(it) }
        }

        fun replayAllInsets() {
            replaySafeAreaInsets()
            dispatchEffectiveWindowInsets()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            attachSurfaceWatcher(this)
            replaySafeAreaOnView(this)
            post {
                attachSurfaceWatcher(this)
                replaySafeAreaOnView(this)
                notifyMainViewReadyIfReady()
            }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            replaySafeAreaInsets()
        }

        override fun gatherTransparentRegion(region: Region?): Boolean {
            val gathered = super.gatherTransparentRegion(region)
            replaySafeAreaInsets()
            return gathered
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                attachSurfaceWatcher(this)
                onBackdropSurfaceChanged?.invoke(w, h, watchedSurfaceView?.holder?.surface?.isValid == true)
                replaySafeAreaOnView(this)
                post {
                    replaySafeAreaOnView(this)
                    notifyMainViewReadyIfReady()
                }
            } else {
                onBackdropSurfaceChanged?.invoke(0, 0, false)
            }
        }

        private var downX = 0f
        private var downY = 0f
        private var downTimeMs = 0L
        private val tapSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val deadZonePx = tapSlop +
            com.etched.browser.engineapi.PullRefreshConfig.DEAD_ZONE_EXTRA_DP * resources.displayMetrics.density

        // Pull-to-refresh takeover state for the current gesture.
        private var pullMode = PullTouchPolicy.MODE_PASSED
        private var pullReported = false
        private var touchGestureGen = 0L
        private var downDetail: PanZoomController.InputResultDetail? = null
        private var moveDetail: PanZoomController.InputResultDetail? = null
        private var scrollYAtDown = 0
        private var multiTouchSeen = false
        private var hasLastMove = false
        private var lastMoveX = 0f
        private var lastMoveY = 0f
        private var lastMoveEventTime = 0L
        private var lastMoveMetaState = 0

        private fun ptrLog(message: String) {
            if (isDebug) {
                android.util.Log.d("etched.ptr", message)
            }
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_UP) {
                lastScreenTouchAtMs = SystemClock.elapsedRealtime()
            }
            return if (miniPlayerActive) true else super.onInterceptTouchEvent(ev)
        }

        /**
         * Forwards one event to PanZoom and returns the most recently
         * captured detail for the current gesture (never stale across gestures).
         */
        private fun forwardWithDetail(
            event: MotionEvent,
            isMove: Boolean = false,
        ): PanZoomController.InputResultDetail? {
            val gen = touchGestureGen
            val action = event.actionMasked
            try {
                onTouchEventForDetailResult(event).accept(
                    { detail ->
                        if (gen != touchGestureGen) return@accept
                        if (action == MotionEvent.ACTION_DOWN) {
                            downDetail = detail
                        } else if (isMove) {
                            moveDetail = detail
                            if (pullMode == PullTouchPolicy.MODE_UNDECIDED && hasLastMove && detail != null) {
                                evaluateUndecidedMove(
                                    dy = lastMoveY - downY,
                                    dx = lastMoveX - downX,
                                    detail = detail,
                                    eventTime = lastMoveEventTime,
                                    x = lastMoveX,
                                    y = lastMoveY,
                                    metaState = lastMoveMetaState,
                                )
                            }
                        }
                    },
                    {},
                )
            } catch (_: Throwable) {
            }
            return if (isMove) moveDetail else downDetail
        }

        private fun sendSyntheticAt(
            action: Int,
            eventTime: Long,
            x: Float,
            y: Float,
            metaState: Int,
        ) {
            val synthetic = MotionEvent.obtain(downTimeMs, eventTime, action, x, y, metaState)
            try {
                forwardWithDetail(synthetic)
            } finally {
                synthetic.recycle()
            }
        }

        private fun sendSynthetic(action: Int, event: MotionEvent) {
            sendSyntheticAt(action, event.eventTime, event.x, event.y, event.metaState)
        }

        private fun evaluateUndecidedMove(
            dy: Float,
            dx: Float,
            detail: PanZoomController.InputResultDetail?,
            eventTime: Long,
            x: Float,
            y: Float,
            metaState: Int,
        ) {
            if (pullMode != PullTouchPolicy.MODE_UNDECIDED) return
            when {
                multiTouchSeen -> {
                    pullMode = PullTouchPolicy.MODE_PASSED
                    if (pullReported) {
                        pullGestureHandler?.onPullCancelled()
                        pullReported = false
                    }
                }
                PullTouchPolicy.isPageOwnedStart(dy, dx, tapSlop) -> {
                    pullMode = PullTouchPolicy.MODE_PASSED
                    if (pullReported) {
                        pullGestureHandler?.onPullCancelled()
                        pullReported = false
                    }
                }
                PullTouchPolicy.isDetailVetoed(
                    handledResult = detail?.handledResult(),
                    scrollableDirections = detail?.scrollableDirections(),
                    overscrollDirections = detail?.overscrollDirections(),
                ) -> {
                    pullMode = PullTouchPolicy.MODE_PASSED
                    if (pullReported) {
                        pullGestureHandler?.onPullCancelled()
                        pullReported = false
                    }
                }
                PullTouchPolicy.canConfirmPull(
                    dyFromDown = dy,
                    dxFromDown = dx,
                    deadZonePx = deadZonePx,
                    handledResult = detail?.handledResult(),
                    scrollableDirections = detail?.scrollableDirections(),
                    overscrollDirections = detail?.overscrollDirections(),
                    scrollYAtDown = scrollYAtDown,
                    currentScrollY = currentActiveScrollY(),
                ) -> {
                    ptrLog(
                        "confirm dy=${dy.toInt()} dx=${dx.toInt()} scrollY=${currentActiveScrollY()} " +
                            "detail=${detail?.handledResult()} " +
                            "scrollable=${detail?.scrollableDirections()} overscroll=${detail?.overscrollDirections()}",
                    )
                    sendSyntheticAt(MotionEvent.ACTION_CANCEL, eventTime, x, y, metaState)
                    pullMode = PullTouchPolicy.MODE_CONSUMED
                    pullGestureHandler?.onPullConfirmed()
                    pullGestureHandler?.onPullProgress(dy)
                }
            }
        }

        private fun inSystemGestureEdge(x: Float): Boolean {
            val insets = latestRootWindowInsets?.getInsets(WindowInsetsCompat.Type.systemGestures())
            if (insets != null && (insets.left > 0 || insets.right > 0)) {
                return x < insets.left.toFloat() + tapSlop || x > width - insets.right - tapSlop
            }
            val edgePx = com.etched.browser.engineapi.PullRefreshConfig.EDGE_EXCLUSION_FALLBACK_DP *
                resources.displayMetrics.density
            return x < edgePx || x > width - edgePx
        }

        private fun abortPullWithHandback(event: MotionEvent) {
            pullGestureHandler?.onPullCancelled()
            pullReported = false
            pullMode = PullTouchPolicy.MODE_PASSED
            sendSynthetic(MotionEvent.ACTION_DOWN, event)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (miniPlayerActive) return false
            val action = event.actionMasked
            when (action) {
                MotionEvent.ACTION_DOWN -> {
                    touchGestureGen++
                    downX = event.x
                    downY = event.y
                    downTimeMs = event.downTime
                    downDetail = null
                    moveDetail = null
                    multiTouchSeen = false
                    hasLastMove = false
                    scrollYAtDown = currentActiveScrollY()
                    val inEdge = inSystemGestureEdge(event.x)
                    val downAllowed = PullTouchPolicy.canStartOnDown(
                        inEdge = inEdge,
                        scrollYAtDown = scrollYAtDown,
                        nowMs = event.eventTime,
                        lastActiveScrollAtMs = lastActiveScrollAtMs,
                        gateAllowed = pullGestureHandler != null,
                    )
                    val gateAllowed = downAllowed && (pullGestureHandler?.onPullDown() ?: false)
                    pullReported = gateAllowed
                    pullMode = if (gateAllowed) PullTouchPolicy.MODE_UNDECIDED else PullTouchPolicy.MODE_PASSED
                    ptrLog(
                        "down x=${event.x.toInt()} y=${event.y.toInt()} edge=$inEdge gate=$gateAllowed " +
                            "handler=${pullGestureHandler != null} scrollY=$scrollYAtDown",
                    )
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                    multiTouchSeen = true
                    if (pullMode == PullTouchPolicy.MODE_CONSUMED) {
                        // Multi-touch/pinch wins: hand the stream back to the engine.
                        abortPullWithHandback(event)
                    } else if (pullMode == PullTouchPolicy.MODE_UNDECIDED) {
                        pullMode = PullTouchPolicy.MODE_PASSED
                        if (pullReported) {
                            pullGestureHandler?.onPullCancelled()
                            pullReported = false
                        }
                    }
                }
            }

            if (pullMode == PullTouchPolicy.MODE_CONSUMED) {
                when (action) {
                    MotionEvent.ACTION_MOVE -> {
                        val dy = event.y - downY
                        if (PullTouchPolicy.shouldHandBack(dy)) {
                            abortPullWithHandback(event)
                            forwardWithDetail(event)
                        } else {
                            pullGestureHandler?.onPullProgress(dy)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        ptrLog("release dy=${(event.y - downY).toInt()}")
                        pullGestureHandler?.onPullReleased(event.y - downY)
                        pullReported = false
                        pullMode = PullTouchPolicy.MODE_PASSED
                        onViewportTouchUp?.invoke()
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        pullGestureHandler?.onPullCancelled()
                        pullReported = false
                        pullMode = PullTouchPolicy.MODE_PASSED
                        onViewportTouchUp?.invoke()
                        return true
                    }
                    else -> return true
                }
            }

            val isMove = action == MotionEvent.ACTION_MOVE
            if (isMove) {
                hasLastMove = true
                lastMoveX = event.x
                lastMoveY = event.y
                lastMoveEventTime = event.eventTime
                lastMoveMetaState = event.metaState
                if (event.pointerCount > 1) {
                    multiTouchSeen = true
                }
            }

            val detail = forwardWithDetail(event, isMove = isMove)

            if (pullMode == PullTouchPolicy.MODE_UNDECIDED && isMove) {
                evaluateUndecidedMove(
                    dy = event.y - downY,
                    dx = event.x - downX,
                    detail = detail,
                    eventTime = event.eventTime,
                    x = event.x,
                    y = event.y,
                    metaState = event.metaState,
                )
            } else if (pullMode == PullTouchPolicy.MODE_UNDECIDED &&
                (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && pullReported
            ) {
                pullGestureHandler?.onPullCancelled()
                pullReported = false
                pullMode = PullTouchPolicy.MODE_PASSED
            }

            if (action == MotionEvent.ACTION_UP &&
                kotlin.math.abs(event.x - downX) <= tapSlop &&
                kotlin.math.abs(event.y - downY) <= tapSlop
            ) {
                onViewportTap?.invoke()
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                onViewportTouchUp?.invoke()
            }
            return true
        }
    }

    fun claimActivityCallbacks(): Long {
        activityCallbackToken += 1L
        return activityCallbackToken
    }

    fun clearActivityCallbacks(token: Long) {
        if (token != activityCallbackToken) return
        onMainViewReadyListener = null
        onBackdropSurfaceChanged = null
        onViewportTouchUp = null
        onViewportTap = null
        onActiveScrollChanged = null
    }

    fun releaseMainView(view: android.view.View) {
        if (mainGeckoView === view) {
            watchedSurfaceView?.holder?.removeCallback(surfaceWatcher)
            watchedSurfaceView = null
            releaseGeckoSessionFromView(mainGeckoView)
            mainGeckoView = null
        }
        if (geckoView === view) {
            releaseGeckoSessionFromView(geckoView)
            geckoView = null
        }
    }

    fun releasePopupView(view: android.view.View) {
        if (popupGeckoView === view) {
            runCatching { popupGeckoView?.releaseSession() }
            popupGeckoView = null
        }
    }

    fun releasePeekView(view: android.view.View) {
        if (peekGeckoView === view) {
            runCatching { peekGeckoView?.releaseSession() }
            peekGeckoView = null
        }
    }

    fun releaseSecondaryView(view: android.view.View) {
        if (secondaryGeckoView === view) {
            runCatching { secondaryGeckoView?.releaseSession() }
            secondaryGeckoView = null
        }
    }

    fun releaseViewsOwnedBy(context: Context) {
        mainGeckoView?.takeIf { it.context === context }?.let { releaseMainView(it) }
        geckoView?.takeIf { it.context === context }?.let { releaseMainView(it) }
        popupGeckoView?.takeIf { it.context === context }?.let { releasePopupView(it) }
        peekGeckoView?.takeIf { it.context === context }?.let { releasePeekView(it) }
        secondaryGeckoView?.takeIf { it.context === context }?.let { releaseSecondaryView(it) }
    }

    override fun setSurfaceCoverColor(argb: Int) {
        surfaceCoverColorArgb = argb
        val apply = Runnable {
            val cover = surfaceCoverColorArgb
            mainGeckoView?.let { gv ->
                gv.setBackgroundColor(cover)
                if (gv.session == null) {
                    gv.coverUntilFirstPaint(cover)
                }
            }
            secondaryGeckoView?.let { gv ->
                gv.setBackgroundColor(cover)
                if (gv.session == null) {
                    gv.coverUntilFirstPaint(cover)
                }
            }
            peekGeckoView?.let { gv ->
                gv.setBackgroundColor(cover)
                if (gv.session == null) {
                    gv.coverUntilFirstPaint(cover)
                }
            }
            popupGeckoView?.let { gv ->
                gv.setBackgroundColor(cover)
                if (gv.session == null) {
                    gv.coverUntilFirstPaint(cover)
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
        }
    }

    fun createStandaloneView(context: Context, session: EngineTabSession?): android.view.View {
        val view = GeckoView(context).apply {
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            autofillEnabled = false
            setBackgroundColor(surfaceCoverColorArgb)
            coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        val target = (session as? GeckoSessionWrapper)?.session
        if (target != null) {
            view.setSession(target)
            view.coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        return view
    }

    fun bindStandaloneSession(view: android.view.View, session: EngineTabSession?) {
        val gv = view as? GeckoView ?: return
        val target = (session as? GeckoSessionWrapper)?.session
        if (target == null) {
            if (gv.session != null) gv.releaseSession()
        } else if (gv.session !== target) {
            if (gv.session != null) gv.releaseSession()
            gv.setSession(target)
            gv.coverUntilFirstPaint(surfaceCoverColorArgb)
        }
    }

    fun releaseStandaloneView(view: android.view.View) {
        runCatching { (view as? GeckoView)?.releaseSession() }
    }

    fun createMainView(context: Context): android.view.View {
        val existing = mainGeckoView
        if (existing != null) {
            (existing.parent as? ViewGroup)?.let { parent ->
                parent.removeView(existing)
            }
            existing.setBackgroundColor(surfaceCoverColorArgb)
            bindView(existing)
            return existing
        }
        val view = EtchedGeckoView(context)
        mainGeckoView = view
        if (mainViewToken == 0L) mainViewToken = 1L
        bindView(view)
        return view
    }

    fun createPopupView(context: Context): android.view.View {
        val view = GeckoView(context).apply {
            setBackgroundColor(surfaceCoverColorArgb)
            coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        bindPopupView(view)
        return view
    }

    fun clearPopupView() {
        bindPopupView(null)
    }

    fun createPeekView(context: Context): android.view.View {
        val view = GeckoView(context).apply {
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            autofillEnabled = false
            setBackgroundColor(surfaceCoverColorArgb)
            coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        peekGeckoView = view
        val current = peekSession
        if (current != null && view.session !== current) {
            view.releaseSession()
            view.setSession(current)
            view.coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        return view
    }

    fun createSecondaryView(context: Context): android.view.View {
        val view = GeckoView(context).apply {
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            autofillEnabled = false
            setBackgroundColor(surfaceCoverColorArgb)
            coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        secondaryGeckoView = view
        val current = secondarySession?.session
        if (current != null && view.session !== current) {
            view.releaseSession()
            view.setSession(current)
            view.coverUntilFirstPaint(surfaceCoverColorArgb)
        }
        return view
    }

    override fun attachSecondarySession(session: EngineTabSession?) {
        val wrapper = session as? GeckoSessionWrapper
        secondarySession = wrapper
        val view = secondaryGeckoView ?: return
        val target = wrapper?.session
        if (target == null) {
            view.releaseSession()
            return
        }
        if (view.session !== target) {
            view.releaseSession()
            view.setSession(target)
            view.coverUntilFirstPaint(surfaceCoverColorArgb)
        }
    }

    override fun destroySecondaryView() {
        runCatching { secondaryGeckoView?.releaseSession() }
        secondaryGeckoView = null
        secondarySession = null
    }

    fun openLinkPeek(url: String, isPrivate: Boolean = false) {
        val rt = runtime ?: return
        closeLinkPeek()
        _peekState.value = TabRuntimeState(
            tabId = "peek",
            url = url,
            title = UrlParser.displayHost(url),
            isLoading = true,
            progress = 10,
            isPrivate = isPrivate,
        )
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(true)
            .build()
        val session = GeckoSession(settings)
        if (isPrivate) {
            // Temporary private previews deny permission prompts silently and never persist grants.
            session.permissionDelegate = object : GeckoSession.PermissionDelegate {
                override fun onAndroidPermissionsRequest(
                    session: GeckoSession,
                    permissions: Array<out String>?,
                    callback: GeckoSession.PermissionDelegate.Callback,
                ) {
                    callback.reject()
                }

                override fun onContentPermissionRequest(
                    session: GeckoSession,
                    perm: GeckoSession.PermissionDelegate.ContentPermission,
                ): GeckoResult<Int> =
                    GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)

                override fun onMediaPermissionRequest(
                    session: GeckoSession,
                    uri: String,
                    video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                    audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                    callback: GeckoSession.PermissionDelegate.MediaCallback,
                ) {
                    callback.reject()
                }
            }
        }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val compact = request.uri.filterNot { it <= ' ' || it == '\u007F' }.lowercase()
                val safe = UrlParser.isSafeNavigationUrl(
                    url = request.uri,
                    fromUserGesture = request.hasUserGesture,
                    isDirectNavigation = request.isDirectNavigation,
                    triggerUri = request.triggerUri,
                    currentPageUrl = _peekState.value.url,
                )
                val allowed = safe && (compact.startsWith("http://") || compact.startsWith("https://"))
                return GeckoResult.fromValue(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(s: GeckoSession, pageUrl: String) {
                _peekState.value = _peekState.value.copy(
                    url = pageUrl,
                    isLoading = true,
                    progress = 10,
                    isSecure = false,
                )
            }

            override fun onPageStop(s: GeckoSession, success: Boolean) {
                _peekState.value = _peekState.value.copy(isLoading = false, progress = if (success) 100 else 0)
            }

            override fun onProgressChange(s: GeckoSession, progress: Int) {
                _peekState.value = _peekState.value.copy(progress = progress, isLoading = progress in 1..99)
            }

            override fun onSecurityChange(
                s: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
            ) {
                _peekState.value = _peekState.value.copy(isSecure = securityInfo.isSecure)
            }
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(s: GeckoSession, title: String?) {
                val clean = title?.takeIf { it.isNotBlank() } ?: UrlParser.displayHost(_peekState.value.url)
                _peekState.value = _peekState.value.copy(title = clean)
            }
        }
        session.open(rt)
        session.loadUri(url)
        peekSession = session
        peekGeckoView?.let { v ->
            v.releaseSession()
            v.setSession(session)
        }
    }

    fun closeLinkPeek() {
        peekGeckoView?.releaseSession()
        peekGeckoView = null
        peekSession?.let { ps ->
            // Detach delegates before close (same teardown as destroy()):
            // the peek delegates capture this engine, and link peek is an
            // open/close-per-long-press path, so leaving them attached
            // retains the whole delegate graph until GC.
            runCatching { ps.progressDelegate = null }
            runCatching { ps.navigationDelegate = null }
            runCatching { ps.contentDelegate = null }
            runCatching { ps.close() }
        }
        peekSession = null
        _peekState.value = TabRuntimeState(tabId = "peek")
    }

    private fun bindGeckoSessionToView(view: GeckoView, next: GeckoSession?) {
        if (view is EtchedGeckoView) {
            view.bindSessionWithAutofill(next)
            return
        }
        if (next == null) {
            if (view.session != null) view.releaseSession()
            return
        }
        if (view.session !== next) {
            view.releaseSession()
            view.setSession(next)
        }
    }

    private fun releaseGeckoSessionFromView(view: GeckoView?) {
        if (view == null) return
        runCatching {
            if (view is EtchedGeckoView) {
                view.bindSessionWithAutofill(null)
            } else {
                view.releaseSession()
            }
        }
    }

    private fun bindView(view: GeckoView) {
        // GeckoView(context) already defaults to SurfaceView with its SurfaceHolder.Callback
        // registered. Never call setViewBackend(BACKEND_SURFACE_VIEW) here: in GeckoView 162,
        // SurfaceViewWrapper.useSurfaceView() creates a new MagnifiableSurfaceView without
        // re-adding mListenerWrapper to its SurfaceHolder, leaving the SurfaceView black.
        geckoView = view
        bindGeckoSessionToView(view, activeSession?.session)
        lastAppliedReservationPx = -1
        lastAppliedClippingPx = -1
        replaySafeAreaOnView(view)
        view.post { replaySafeAreaOnView(view) }
    }

    private fun bindPopupView(view: GeckoView?) {
        if (view != null) {
            popupGeckoView = view
            val pending = pendingPopupSession
            if (pending != null && view.session !== pending) {
                view.releaseSession()
                view.setSession(pending)
                view.coverUntilFirstPaint(surfaceCoverColorArgb)
            }
        } else {
            popupGeckoView?.releaseSession()
            popupGeckoView = null
        }
    }

    fun captureVisiblePixels(onBitmap: (Bitmap?) -> Unit) {
        val view = geckoView
        if (view == null) {
            onBitmap(null)
            return
        }
        view.capturePixels().accept(
            { bmp -> onBitmap(bmp) },
            { onBitmap(null) },
        )
    }

    override fun start(onReady: () -> Unit) {
        if (runtime != null) {
            onReady()
            return
        }
        Trace.beginSection("etched.engine")
        try {
            val cbSettings = ContentBlocking.Settings.Builder()
                .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                .queryParameterStrippingEnabled(false)
                .queryParameterStrippingPrivateBrowsingEnabled(true)
                .cookiePurging(true)
                .build()

            val rtSettings = GeckoRuntimeSettings.Builder()
                .consoleOutput(isDebug)
                .remoteDebuggingEnabled(isDebug)
                .aboutConfigEnabled(false)
                .globalPrivacyControlEnabled(false)
                .locales(systemLocaleTags())
                .lowMemoryDetection(true)
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .contentBlocking(cbSettings)
                .build()

            val existing = sharedRuntime
            val created = if (existing != null) {
                existing
            } else {
                try {
                    GeckoRuntime.create(appContext, rtSettings)
                } catch (_: IllegalStateException) {
                    GeckoRuntime.getDefault(appContext)
                }.also { sharedRuntime = it }
            }
            runtime = created
            syncRuntimeActivityDelegate(created)
            applyDownloadPrefs()
            applyIdentityPrefs(created)
            extensionsManager.attachRuntime(created)
            onReady()
            val installedBuiltIns = AtomicBoolean(false)
            val triggerLazyBuiltIns = {
                if (installedBuiltIns.compareAndSet(false, true)) {
                    translationEngine.applyLazyRuntimePrefs()
                    installBuiltInExtensionsLazy(created)
                }
            }
            runCatching {
                Looper.getMainLooper().queue.addIdleHandler {
                    triggerLazyBuiltIns()
                    false
                }
            }
            mainHandler.post { triggerLazyBuiltIns() }
        } finally {
            Trace.endSection()
        }
    }

    private fun isTransitionWindowActive(): Boolean =
        pictureInPicturePlaybackExpected && !explicitUserPaused &&
            pipTransitionStartedAtMs > 0L &&
            (SystemClock.elapsedRealtime() - pipTransitionStartedAtMs) <= 5_000L

    private fun isMiniPlayerTransitionWindowActive(): Boolean =
        miniPlayerTransitionAtMs > 0L &&
            (SystemClock.elapsedRealtime() - miniPlayerTransitionAtMs) <= 2_500L

    private fun shouldIgnoreTransientGeckoPause(): Boolean =
        pictureInPicturePlaybackExpected && !explicitUserPaused &&
            (inPictureInPicture || isTransitionWindowActive() || (miniPlayerActive && isMiniPlayerTransitionWindowActive()))

    override fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
    ): EngineTabSession = createSessionInternal(
        tabId = tabId,
        isPrivate = isPrivate,
        listener = listener,
        existingSession = null,
        contextId = if (isPrivate) null else activeContextId,
    )

    override fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
        contextId: String?,
    ): EngineTabSession = createSessionInternal(
        tabId = tabId,
        isPrivate = isPrivate,
        listener = listener,
        existingSession = null,
        contextId = if (isPrivate) null else (contextId?.takeIf { it.isNotBlank() } ?: activeContextId),
    )

    private fun createSessionInternal(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
        existingSession: GeckoSession?,
        initialUrl: String = "about:blank",
        initialExtensionOrigin: String? = null,
        contextId: String? = null,
        openerPageUrl: String? = null,
    ): EngineTabSession {
        activeListener = listener
        val rt = checkNotNull(runtime) { "GeckoEngine.start() must run before createSession()" }
        val resolvedContextId = if (isPrivate) null else (contextId?.takeIf { it.isNotBlank() } ?: activeContextId)
        val token = nextSessionToken++
        return GeckoSessionWrapper(
            tabId = tabId,
            sessionToken = token,
            viewTokenProvider = { mainViewToken },
            isPrivate = isPrivate,
            contextId = resolvedContextId,
            existingSession = existingSession,
            initialUrl = initialUrl,
            initialExtensionOrigin = initialExtensionOrigin,
            openerPageUrl = openerPageUrl,
            onCreateChildSession = { parentTabId, parentUrl, childIsPrivate, childContextId, childExtOrigin, childUri ->
                if (!listener.supportsNewTabSessions) {
                    null
                } else {
                    val builder = GeckoSessionSettings.Builder()
                        .usePrivateMode(childIsPrivate)
                        .suspendMediaWhenInactive(!backgroundAudioEnabled)
                        .useTrackingProtection(shouldEnableTrackingProtection(UrlParser.displayHost(childUri)))
                    val geckoCtx = com.etched.browser.engineapi.SessionContextPolicy
                        .geckoSessionContextId(childContextId, childIsPrivate)
                    if (geckoCtx != null) {
                        builder.contextId(geckoCtx)
                    }
                    // Must stay unopened: GeckoSession.onNewSession opens the returned instance.
                    val childGeckoSession = GeckoSession(builder.build())
                    val childTabId = java.util.UUID.randomUUID().toString()
                    val wrapper = createSessionInternal(
                        tabId = childTabId,
                        isPrivate = childIsPrivate,
                        listener = listener,
                        existingSession = childGeckoSession,
                        initialUrl = "about:blank",
                        initialExtensionOrigin = childExtOrigin,
                        contextId = childContextId,
                        openerPageUrl = parentUrl,
                    )
                    if (listener.onNewTabSession(childUri, childIsPrivate, parentTabId, wrapper)) {
                        childGeckoSession
                    } else {
                        wrapper.close()
                        null
                    }
                }
            },
            isDebug = isDebug,
            suspendMediaWhenInactive = !backgroundAudioEnabled,
            useTrackingProtection = currentTrackingProtectionLevel != TrackingProtectionLevel.OFF,
            isBackgroundAudioEnabled = { backgroundAudioEnabled && !isPrivate },
            shouldKeepPipPlayback = {
                !isPrivate && (inPictureInPicture || isTransitionWindowActive() || (miniPlayerActive && !explicitUserPaused))
            },
            shouldIgnoreTransientPause = { !isPrivate && shouldIgnoreTransientGeckoPause() },
            runtime = rt,
            listener = listener,
            promptQueue = promptQueue,
            onContentBlockedCallback = { blockedTabId, event ->
                recordBlockedEvent(blockedTabId, event)
            },
            onPageHostChanged = { changedTabId, newHost ->
                _blockedRequests.value = _blockedRequests.value - changedTabId
                liveSessions.firstOrNull { it.tabId == changedTabId }?.let { wrapper ->
                    wrapper.session.settings.useTrackingProtection = shouldEnableTrackingProtection(newHost)
                }
            },
            onScrollChangedCallback = { scrollTabId, sx, sy ->
                if (activeSession?.tabId == scrollTabId) {
                    if (sx != lastActiveScrollX || sy != lastActiveScrollY) {
                        lastActiveScrollX = sx
                        lastActiveScrollY = sy
                        lastActiveScrollAtMs = android.os.SystemClock.uptimeMillis()
                    }
                    onActiveScrollChanged?.invoke(sx, sy)
                }
            },
            onAmoXpiRequested = { xpiUri ->
                extensionsManager.installFromUrl(xpiUri) { }
            },
            onExternalUriRequested = { uri ->
                onExternalUriRequested?.invoke(uri)
            },
            onAppLinkNavigation = { req ->
                onAppLinkNavigation?.invoke(req) ?: AppLinkNavOutcome.LoadInBrowser
            },
            requestThemeProbeCallback = {
                requestThemeProbe()
            },
            downloadCacheDir = if (isPrivate) {
                File(appContext.cacheDir, "etched-private-download-response-staging")
            } else {
                File(appContext.filesDir, "download-response-staging")
            },
            downloadDrainExecutor = downloadDrainExecutor,
            onInlineDrainStarted = { drainsTabId -> activeInlineDrains.add(drainsTabId) },
            onInlineDrainFinished = { drainsTabId -> activeInlineDrains.remove(drainsTabId) },
            isLinkCleaningAllowed = { host ->
                linkCleaningEnabled && (host == null || !isHostAllowlisted(host, resolvedContextId, isPrivate))
            },
            isPopupBlockingAllowed = { host ->
                popupBlockingEnabled && (host == null || !isHostAllowlisted(host, resolvedContextId, isPrivate))
            },
            lastTouchAtProvider = { lastScreenTouchAtMs },
            onMediaEvent = { wrapperSessionToken, wrapperNavGen, session, updater ->
                if (isPrivate) return@GeckoSessionWrapper
                activeMediaSession = session
                val prev = mediaStatesByTab[tabId]
                val matchesOwner = prev != null &&
                    prev.tabId == tabId &&
                    prev.sessionToken == wrapperSessionToken &&
                    prev.navigationGeneration == wrapperNavGen
                val base = if (matchesOwner) {
                    prev
                } else {
                    MediaPlaybackState(
                        tabId = tabId,
                        profileId = "regular",
                        sessionToken = wrapperSessionToken,
                        viewToken = mainViewToken,
                        navigationGeneration = wrapperNavGen,
                        isPrivate = false,
                    )
                }
                val updatedRaw = updater(base)
                val inlineDim = inlineVideoMetaByTab[tabId]?.takeIf { it.navGeneration == wrapperNavGen }
                val updated = if (
                    inlineDim != null &&
                    inlineDim.width > 0 &&
                    inlineDim.height > 0 &&
                    (!updatedRaw.hasVideo || updatedRaw.videoWidth <= 0 || updatedRaw.videoHeight <= 0)
                ) {
                    updatedRaw.copy(
                        hasVideo = true,
                        videoTrackCount = updatedRaw.videoTrackCount.coerceAtLeast(1),
                        videoWidth = inlineDim.width,
                        videoHeight = inlineDim.height,
                    )
                } else {
                    updatedRaw
                }
                if (updated.isActive) {
                    mediaStatesByTab[tabId] = updated
                } else {
                    mediaStatesByTab.remove(tabId)
                }
                publishResolvedMediaState()
            },
            onMediaDeactivated = { wrapperSessionToken, wrapperNavGen, session ->
                if (activeMediaSession === session) {
                    activeMediaSession = null
                }
                val cur = mediaStatesByTab[tabId]
                if (cur != null &&
                    cur.sessionToken == wrapperSessionToken &&
                    (cur.navigationGeneration == wrapperNavGen || wrapperNavGen < 0L)
                ) {
                    mediaStatesByTab.remove(tabId)
                    publishResolvedMediaState()
                }
            },
            onTabClosed = { wrapper ->
                liveSessions.remove(wrapper)
                extensionsManager.onSessionClosed(wrapper.tabId)
                _blockedRequests.value = _blockedRequests.value - wrapper.tabId
                if (wrapper.isPrivateTab && liveSessions.none { it.isPrivateTab }) {
                    privateSessionPermissions.clear()
                }
                mediaStatesByTab.remove(tabId)
                inlineVideoMetaByTab.remove(tabId)
                if (pipOwnerTabId == tabId && pipOwnerSessionToken == wrapper.sessionToken) {
                    pipOwnerTabId = null
                    pipOwnerSessionToken = 0L
                    pipOwnerNavGen = 0L
                }
                publishResolvedMediaState()
            },
            permissionHandler = { origin, types, onDecision ->
                val originKey = com.etched.browser.engineapi.SitePermissionPolicy.originKey(origin)
                if (originKey == null ||
                    !com.etched.browser.engineapi.SitePermissionPolicy.isSecureOriginForSensitivePermission(originKey)
                ) {
                    onDecision(false)
                } else {
                    val displayOrigin = UrlParser.displayHost(originKey).ifBlank { originKey }
                    val cached = types.mapNotNull { t ->
                        val v = if (isPrivate) {
                            privateSessionPermissions["$originKey|${t.name}"]
                        } else {
                            lookupSavedPermission(originKey, t, resolvedContextId)
                        }
                        v?.let { t to it }
                    }
                    if (cached.size == types.size) {
                        val granted = cached.all { it.second }
                        if (!isPrivate) recordPermissionRadar(displayOrigin, types, granted)
                        onDecision(granted)
                    } else {
                        val prevPrompt = _pendingPermPrompt.value
                        val prompt = SitePermissionPrompt(displayOrigin, types) { allow ->
                            _pendingPermPrompt.value = null
                            if (isPrivate) {
                                types.forEach { t -> privateSessionPermissions["$originKey|${t.name}"] = allow }
                            } else {
                                types.forEach { t ->
                                    permPrefs.edit().putBoolean(permKey(originKey, t, resolvedContextId), allow).apply()
                                }
                                if (resolvedContextId == activeContextId) {
                                    _sitePermissions.value = readSavedPermissions(activeContextId)
                                }
                                recordPermissionRadar(displayOrigin, types, allow)
                            }
                            onDecision(allow)
                        }
                        _pendingPermPrompt.value = prompt
                        prevPrompt?.onResult?.invoke(false)
                    }
                }
            },
        ).also {
            liveSessions.add(it)
            extensionsManager.attachSessionDelegates(tabId, isPrivate, it.session)
        }
    }

    private fun recordPermissionRadar(origin: String, types: List<SitePermissionType>, granted: Boolean) {
        val now = System.currentTimeMillis()
        val entries = types.map { t -> PermissionRadarEvent(origin, t, granted, now) }
        _permissionRadarLog.value = (entries + _permissionRadarLog.value).take(100)
    }

    private fun recordBlockedEvent(tabId: String, event: BlockedRequestEvent) {
        val current = _blockedRequests.value
        val existing = current[tabId].orEmpty()
        val updated = (listOf(event) + existing).take(120)
        _blockedRequests.value = current + (tabId to updated)
    }

    override fun toggleReaderMode() {
        val currentUrl = activeSession?.currentUrl.orEmpty()
        if (UrlParser.isExtensionPage(currentUrl)) return
        runCatching { shieldPort?.postMessage(JSONObject().put("type", "reader")) }
    }

    private fun findPipOwnerWrapper(): GeckoSessionWrapper? {
        val targetId = pipOwnerTabId ?: _mediaState.value?.tabId ?: activeSession?.tabId
        return liveSessions.firstOrNull {
            !it.isPrivateTab && it.tabId == targetId && (pipOwnerSessionToken == 0L || it.sessionToken == pipOwnerSessionToken)
        } ?: activeSession?.takeUnless { it.isPrivateTab }
    }

    private fun reconcileKeepMediaActive() {
        val media = _mediaState.value
        val playingTabId = if (backgroundAudioEnabled && media != null && !media.isPrivate && media.isPlaying) {
            media.tabId
        } else {
            null
        }
        val pipKeepTabId = if (inPictureInPicture || isTransitionWindowActive() || miniPlayerActive) {
            pipOwnerTabId ?: miniPlayerOwnerTabId ?: media?.takeUnless { it.isPrivate }?.tabId
        } else {
            null
        }
        liveSessions.forEach { wrapper ->
            if (wrapper.isPrivateTab) {
                wrapper.session.settings.suspendMediaWhenInactive = true
                wrapper.setKeepMediaActive(false)
                return@forEach
            }
            wrapper.session.settings.suspendMediaWhenInactive = !backgroundAudioEnabled
            val keep = wrapper.tabId == playingTabId || wrapper.tabId == pipKeepTabId
            wrapper.setKeepMediaActive(keep)
        }
    }

    fun prepareForPictureInPicture(mediaTabId: String?, expectPlayback: Boolean) {
        val targetId = mediaTabId?.takeIf { it.isNotBlank() } ?: _mediaState.value?.tabId ?: activeSession?.tabId
        val candidate = liveSessions.firstOrNull { it.tabId == targetId } ?: activeSession
        if (candidate == null || candidate.isPrivateTab) return
        pipOwnerTabId = candidate.tabId
        pipOwnerSessionToken = candidate.sessionToken
        pipOwnerNavGen = candidate.navigationGeneration
        pictureInPicturePlaybackExpected = expectPlayback
        explicitUserPaused = !expectPlayback
        pipTransitionStartedAtMs = SystemClock.elapsedRealtime()
        setSuspendBackgroundVideoPref(suspendEnabled = false)
        candidate.setKeepMediaActive(true)
        candidate.session.setActive(true)
        sendPipVideoIsolation(true)
        // Never dispatch CompositorController.onPipModeChanged(false) during preparation
    }

    fun onPictureInPictureModeChanged(inPip: Boolean) {
        inPictureInPicture = inPip
        val wrapper = findPipOwnerWrapper()
        if (inPip) {
            if (wrapper == null || wrapper.isPrivateTab) return
            if (pipOwnerTabId == null) {
                pipOwnerTabId = wrapper.tabId
                pipOwnerSessionToken = wrapper.sessionToken
                pipOwnerNavGen = wrapper.navigationGeneration
            }
            if (!explicitUserPaused && mediaStatesByTab[wrapper.tabId]?.isPlaying == true) {
                pictureInPicturePlaybackExpected = true
            }
            setSuspendBackgroundVideoPref(suspendEnabled = false)
            wrapper.setKeepMediaActive(true)
            wrapper.session.setActive(true)
            val gecko = wrapper.session
            if (pipCompositorSession !== gecko) {
                pipCompositorSession?.compositorController?.onPipModeChanged(false)
                runCatching { gecko.compositorController.onPipModeChanged(true) }
                pipCompositorSession = gecko
            }
            geckoView?.post { geckoView?.requestLayout() }
            sendPipVideoIsolation(true)
            if (pictureInPicturePlaybackExpected && !explicitUserPaused) {
                resumePictureInPicturePlayback()
            }
        } else {
            // Defer CompositorController.onPipModeChanged(false) to dispatchCompositorExitPip()
            // AFTER the restoration cover is active (Requirement 9).
            geckoView?.post { geckoView?.requestLayout() }
            pipPlayRetryGeneration++
        }
    }

    fun requestVideoLayoutRestore(onAck: (Boolean) -> Unit) {
        sendPipVideoIsolation(expected = false, onRestoreAck = onAck)
    }

    /**
     * Dispatches `CompositorController.onPipModeChanged(false)` ONCE per return for the owning session,
     * only after the restoration cover is already active.
     */
    fun dispatchCompositorExitPip() {
        val target = pipCompositorSession ?: findPipOwnerWrapper()?.session
        if (target != null) {
            runCatching { target.compositorController.onPipModeChanged(false) }
        }
        pipCompositorSession = null
    }

    /**
     * Triggers one `capturePixels()` readback on the single GeckoView and immediately recycles
     * the returned bitmap so GPU/surface buffers synchronize before lifting the restoration cover.
     */
    fun captureReadbackAndRecycle(onComplete: () -> Unit) {
        val view = geckoView
        if (view == null || !view.isAttachedToWindow) {
            onComplete()
            return
        }
        runCatching {
            view.capturePixels().accept(
                { bmp ->
                    bmp?.takeUnless(Bitmap::isRecycled)?.recycle()
                    onComplete()
                },
                { onComplete() },
            )
        }.onFailure { onComplete() }
    }

    /**
     * Waits for the owning session compositor and host view to present a drawn frame.
     * Returns an idempotent cancel handle.
     */
    fun awaitNextHostFrameDrawn(onDrawn: () -> Unit): () -> Unit {
        val view = geckoView
        val compositor = findPipOwnerWrapper()?.session?.compositorController ?: activeSession?.session?.compositorController
        var completed = false
        var drawCb: Runnable? = null
        val finish = {
            if (!completed) {
                completed = true
                drawCb?.let { cb -> runCatching { compositor?.removeDrawCallback(cb) } }
                onDrawn()
            }
        }
        if (compositor != null) {
            val cb = Runnable { mainHandler.post { finish() } }
            drawCb = cb
            runCatching { compositor.addDrawCallback(cb) }
        }
        view?.postOnAnimation {
            view.post { finish() }
        } ?: mainHandler.post(finish)
        return {
            completed = true
            drawCb?.let { cb -> runCatching { compositor?.removeDrawCallback(cb) } }
        }
    }

    fun completePictureInPictureReturn(resumeIfExpected: Boolean = !wasBackgrounded) {
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = null
        setSuspendBackgroundVideoPref(suspendEnabled = null)
        if (pictureInPicturePlaybackExpected && !explicitUserPaused && resumeIfExpected) {
            mediaSessionForCommand(pipOwnerTabId)?.play()
        }
        miniPlayerActive = false
        miniPlayerOwnerTabId = null
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = false
        pipTransitionStartedAtMs = 0L
        pipOwnerTabId = null
        pipOwnerSessionToken = 0L
        pipOwnerNavGen = 0L
        pipPlayRetryGeneration++
        reconcileKeepMediaActive()
        publishResolvedMediaState()
    }

    fun isPipPlaybackExpected(): Boolean = pictureInPicturePlaybackExpected && !explicitUserPaused

    fun cancelPictureInPictureTransition() {
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = null
        sendPipVideoIsolation(false)
        setSuspendBackgroundVideoPref(suspendEnabled = null)
        inPictureInPicture = false
        pictureInPicturePlaybackExpected = false
        explicitUserPaused = false
        pipTransitionStartedAtMs = 0L
        pipOwnerTabId = null
        pipOwnerSessionToken = 0L
        pipOwnerNavGen = 0L
        pipPlayRetryGeneration++
        dispatchCompositorExitPip()
        reconcileKeepMediaActive()
        publishResolvedMediaState()
    }

    private fun setSuspendBackgroundVideoPref(suspendEnabled: Boolean?) {
        if (runtime == null) return
        runCatching {
            if (suspendEnabled == null) {
                GeckoPreferenceController.clearGeckoUserPref(PREF_SUSPEND_BACKGROUND_VIDEO)
            } else {
                GeckoPreferenceController.setGeckoPref(
                    PREF_SUSPEND_BACKGROUND_VIDEO,
                    suspendEnabled,
                    GeckoPreferenceController.PREF_BRANCH_USER,
                )
            }
        }
    }

    private fun currentOwnerNavigationGeneration(): Long =
        findPipOwnerWrapper()?.navigationGeneration ?: _mediaState.value?.navigationGeneration ?: 1L

    private fun sendPipVideoIsolation(
        expected: Boolean,
        onRestoreAck: ((Boolean) -> Unit)? = null,
    ) {
        val navGen = currentOwnerNavigationGeneration()
        val req = videoLayoutTracker.issueRequest(navigationGeneration = navGen, expected = expected)
        pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
        pipRestoreTimeoutRunnable = null
        pendingRestoreAckCallback = if (!expected) onRestoreAck else null
        val port = mediaPort
        if (port == null) {
            if (!expected) {
                pendingRestoreAckCallback = null
                onRestoreAck?.invoke(true)
            }
            return
        }
        if (!expected && onRestoreAck != null) {
            val timeout = Runnable {
                if (pendingRestoreAckCallback === onRestoreAck) {
                    pendingRestoreAckCallback = null
                    pipRestoreTimeoutRunnable = null
                    onRestoreAck.invoke(false)
                }
            }
            pipRestoreTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 1_200L)
        }
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("type", "pip_video")
                    .put("requestId", req.requestId)
                    .put("nonce", req.nonce)
                    .put("navigationGeneration", req.navigationGeneration)
                    .put("expected", req.expected),
            )
        }.onFailure {
            if (!expected) {
                pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
                pipRestoreTimeoutRunnable = null
                pendingRestoreAckCallback = null
                onRestoreAck?.invoke(false)
            }
        }
    }

    private fun sendPipControl(action: String) {
        runCatching {
            mediaPort?.postMessage(
                JSONObject().put("type", "pip_control").put("action", action),
            )
        }
    }


    private fun installBuiltInExtensionsLazy(rt: GeckoRuntime) {
        BuiltInExtensions.ALL.forEach { spec ->
            val call = runCatching {
                rt.webExtensionController.ensureBuiltIn(spec.assetUri, spec.id)
            }
            val result = call.getOrNull()
            if (result == null) {
                val err = call.exceptionOrNull()?.message ?: "Unable to schedule built-in extension"
                extensionsManager.onBuiltInError(spec.id, err)
                return@forEach
            }
            result.accept(
                { ext ->
                    if (ext == null) {
                        extensionsManager.onBuiltInError(spec.id, "Extension returned null")
                        return@accept
                    }
                    extensionsManager.onBuiltInInstalled(spec, ext)
                },
                { err ->
                    extensionsManager.onBuiltInError(spec.id, err?.message ?: "Install failed")
                },
            )
        }
    }

    private fun attachMediaMessageDelegate(ext: WebExtension) {
        if (wiredMediaExtension === ext) return
        wiredMediaExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    mediaPort = port
                    videoLayoutTracker.rotateSessionNonce()
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            val type = obj.optString("type")
                            if (type == "pip_video_ack") {
                                val ack = VideoLayoutAck(
                                    requestId = obj.optLong("requestId", 0L),
                                    nonce = obj.optString("nonce", ""),
                                    navigationGeneration = obj.optLong("navigationGeneration", 0L),
                                    expected = obj.optBoolean("expected", false),
                                    prepared = obj.optBoolean("prepared", false),
                                    videoWidth = obj.optInt("videoWidth", 0),
                                    videoHeight = obj.optInt("videoHeight", 0),
                                )
                                val currentNavGen = currentOwnerNavigationGeneration()
                                if (!videoLayoutTracker.acceptAck(ack, currentNavGen)) {
                                    return
                                }
                                if (ack.expected && ack.videoWidth > 0 && ack.videoHeight > 0) {
                                    val targetId = pipOwnerTabId ?: activeSession?.tabId
                                    val cur = targetId?.let { mediaStatesByTab[it] } ?: _mediaState.value
                                    if (cur != null && !cur.isPrivate) {
                                        mediaStatesByTab[cur.tabId] = cur.copy(
                                            hasVideo = true,
                                            videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                            videoWidth = ack.videoWidth,
                                            videoHeight = ack.videoHeight,
                                        )
                                        publishResolvedMediaState()
                                    }
                                }
                                if (!ack.expected) {
                                    pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
                                    pipRestoreTimeoutRunnable = null
                                    val cb = pendingRestoreAckCallback
                                    pendingRestoreAckCallback = null
                                    cb?.invoke(true)
                                }
                            } else if (type == "pip_video_meta") {
                                val w = obj.optInt("videoWidth", 0)
                                val h = obj.optInt("videoHeight", 0)
                                if (w > 0 && h > 0) {
                                    val targetWrapper = activeSession?.takeIf { !it.isPrivate }
                                        ?: findPipOwnerWrapper()?.takeIf { !it.isPrivate }
                                    if (targetWrapper != null) {
                                        inlineVideoMetaByTab[targetWrapper.tabId] = InlineVideoDimensions(
                                            width = w,
                                            height = h,
                                            navGeneration = targetWrapper.navigationGeneration,
                                        )
                                        val cur = mediaStatesByTab[targetWrapper.tabId]
                                        if (cur != null && !cur.isPrivate) {
                                            mediaStatesByTab[targetWrapper.tabId] = cur.copy(
                                                hasVideo = true,
                                                videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                                videoWidth = w,
                                                videoHeight = h,
                                            )
                                            publishResolvedMediaState()
                                        }
                                    } else {
                                        val cur = _mediaState.value
                                        if (cur != null && !cur.isPrivate) {
                                            mediaStatesByTab[cur.tabId] = cur.copy(
                                                hasVideo = true,
                                                videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                                videoWidth = w,
                                                videoHeight = h,
                                            )
                                            publishResolvedMediaState()
                                        }
                                    }
                                }
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (mediaPort === p) {
                                mediaPort = null
                                pipRestoreTimeoutRunnable?.let(mainHandler::removeCallbacks)
                                pipRestoreTimeoutRunnable = null
                                val cb = pendingRestoreAckCallback
                                pendingRestoreAckCallback = null
                                cb?.invoke(false)
                            }
                        }
                    })
                    if (inPictureInPicture || isTransitionWindowActive() || miniPlayerActive) {
                        sendPipVideoIsolation(true)
                    }
                }
            },
            "etched_media",
        )
    }

    private fun resumePictureInPicturePlayback() {
        if (!pictureInPicturePlaybackExpected || explicitUserPaused) return
        mediaSessionForCommand(pipOwnerTabId)?.play()
        val gen = ++pipPlayRetryGeneration
        val startedAt = SystemClock.elapsedRealtime()
        pipPlayRetryDelaysMs.forEach { delayMs ->
            mainHandler.postDelayed(
                {
                    if (
                        gen == pipPlayRetryGeneration &&
                        (inPictureInPicture || isTransitionWindowActive()) &&
                        pictureInPicturePlaybackExpected &&
                        !explicitUserPaused &&
                        (SystemClock.elapsedRealtime() - startedAt) <= 2_100L
                    ) {
                        findPipOwnerWrapper()?.let {
                            it.setKeepMediaActive(true)
                            it.session.setActive(true)
                        }
                        if (_mediaState.value?.isPlaying != true) {
                            mediaSessionForCommand(pipOwnerTabId)?.play()
                        }
                    }
                },
                delayMs,
            )
        }
    }

    override fun requestThemeProbe() {
        runCatching {
            themePort?.postMessage(JSONObject().put("type", "probe_now"))
        }
    }

    private fun attachThemeMessageDelegate(ext: WebExtension) {
        if (wiredThemeExtension === ext) return
        wiredThemeExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    themePort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            if (obj.optString("type") == "bottom_bar_probe") {
                                if (!bottomBarProbeEnabled) return
                                val probeUrl = obj.optString("url")
                                val incognito = obj.optBoolean("incognito", false)
                                val tabActive = obj.optBoolean("tabActive", false)
                                val target = liveSessions.firstOrNull { wrapper ->
                                    wrapper.isPrivateTab == incognito &&
                                        (wrapper.matchesThemeUrl(probeUrl) || (tabActive && wrapper === activeSession))
                                } ?: activeSession?.takeIf { it.isPrivateTab == incognito } ?: return
                                val report = com.etched.browser.engineapi.BottomBarReport(
                                    url = probeUrl.ifBlank { target.currentThemeUrl() },
                                    conflict = obj.optBoolean("conflict", false),
                                    widthRatio = obj.optDouble("widthRatio", 0.0).toFloat(),
                                    heightCssPx = obj.optDouble("heightCssPx", 0.0).toFloat(),
                                    bottomGapCssPx = obj.optDouble(
                                        "bottomGapCssPx",
                                        Double.MAX_VALUE,
                                    ).toFloat(),
                                    viewportWidthCssPx = obj.optDouble("viewportWidthCssPx", 0.0).toFloat(),
                                    viewportHeightCssPx = obj.optDouble("viewportHeightCssPx", 0.0).toFloat(),
                                    positionKind = obj.optString("positionKind", ""),
                                    isFullscreen = obj.optBoolean("isFullscreen", false),
                                    reason = obj.optString("reason", "probe"),
                                    interactiveChildren = obj.optInt("interactiveChildren", 0),
                                    opacity = obj.optDouble("opacity", 1.0).toFloat(),
                                    role = obj.optString("role", ""),
                                    tagName = obj.optString("tagName", ""),
                                    candidateId = obj.optString("candidateId", ""),
                                    candidateKind = obj.optString("candidateKind", ""),
                                    isAnimating = obj.optBoolean("isAnimating", false),
                                    inIframe = obj.optBoolean("inIframe", false),
                                    debugLog = obj.optString("debugLog", ""),
                                )
                                activeListener?.onBottomBarProbe(target.tabId, report)
                                return
                            }
                            if (obj.optString("type") == "favicon_candidates") {
                                val pageUrl = obj.optString("url")
                                val incognito = obj.optBoolean("incognito", false)
                                val tabActive = obj.optBoolean("tabActive", false)
                                val target = liveSessions.firstOrNull { wrapper ->
                                    wrapper.isPrivateTab == incognito &&
                                        (wrapper.matchesThemeUrl(pageUrl) || (tabActive && wrapper === activeSession))
                                } ?: activeSession?.takeIf { it.isPrivateTab == incognito } ?: return
                                val arr = obj.optJSONArray("candidates") ?: return
                                val candidates = ArrayList<com.etched.browser.engineapi.FaviconCandidate>(arr.length())
                                for (i in 0 until arr.length()) {
                                    val item = arr.optJSONObject(i) ?: continue
                                    val u = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                                    candidates += com.etched.browser.engineapi.FaviconCandidate(
                                        url = u,
                                        rel = item.optString("rel", "icon"),
                                        sizes = item.optString("sizes").takeIf { it.isNotBlank() && it != "null" },
                                        type = item.optString("type").takeIf { it.isNotBlank() && it != "null" },
                                        source = com.etched.browser.engineapi.FaviconCandidateSource.LINK_TAG,
                                    )
                                }
                                activeListener?.onFaviconCandidates(
                                    target.tabId,
                                    pageUrl.ifBlank { target.currentUrl },
                                    target.isPrivateTab,
                                    candidates,
                                )
                                return
                            }
                            if (obj.optString("type") != "theme_probe") return
                            val probeUrl = obj.optString("url")
                            val incognito = obj.optBoolean("incognito", false)
                            val tabActive = obj.optBoolean("tabActive", false)
                            val target = liveSessions.firstOrNull { wrapper ->
                                wrapper.isPrivateTab == incognito &&
                                    (wrapper.matchesThemeUrl(probeUrl) || (tabActive && wrapper === activeSession))
                            } ?: activeSession?.takeIf { it.isPrivateTab == incognito } ?: return
                            val report = com.etched.browser.engineapi.DomThemeReport(
                                url = probeUrl.ifBlank { target.currentThemeUrl() },
                                metaThemeColor = com.etched.browser.engineapi.CssColorNames.parse(
                                    obj.optString("metaColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                hasMetaThemeTag = obj.optBoolean("hasMeta", false),
                                headerBgColor = com.etched.browser.engineapi.CssColorNames.parse(
                                    obj.optString("headerBgColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                rootBgColor = com.etched.browser.engineapi.CssColorNames.parse(
                                    obj.optString("rootBgColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                chromaticHeaderColor = com.etched.browser.engineapi.CssColorNames.parse(
                                    obj.optString("chromaticHeaderColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                prefersDark = obj.optBoolean("prefersDark", false),
                                reason = obj.optString("reason", "probe"),
                            )
                            activeListener?.onDomThemeExtracted(target.tabId, report)
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (themePort === p) themePort = null
                        }
                    })
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "bottom_probe_config")
                                put("enabled", bottomBarProbeEnabled)
                            },
                        )
                    }
                }
            },
            "etched_theme",
        )
    }

    private fun attachShieldMessageDelegate(ext: WebExtension) {
        if (wiredShieldExtension === ext) return
        wiredShieldExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    shieldPort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            val msgType = obj.optString("type")
                            if (msgType == "cosmetic_query") {
                                val requestId = obj.optLong("requestId", 0L)
                                val tabId = obj.optInt("tabId", -1)
                                val frameId = obj.optInt("frameId", 0)
                                val incognito = obj.optBoolean("incognito", false)
                                val pageUrl = obj.optString("pageUrl").trim()
                                val host = obj.optString("host").trim()
                                val hostPort = obj.optString("hostPort").trim().ifEmpty { host }
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito)
                                val effectiveContext = matchedWrapper?.contextId
                                    ?.takeIf { it.isNotBlank() }
                                    ?: if (incognito) com.etched.browser.engineapi.DEFAULT_PROFILE_ID else activeAllowlistContextId
                                val payload = if (!cosmeticFiltersEnabled || host.isEmpty() ||
                                    isHostAllowlisted(hostPort, effectiveContext, incognito) ||
                                    isHostAllowlisted(host, effectiveContext, incognito)
                                ) {
                                    com.etched.browser.engineapi.CosmeticHostPayload()
                                } else {
                                    scopedCosmeticHostResolver?.invoke(host, effectiveContext, incognito)
                                        ?: cosmeticHostResolver(host)
                                }
                                runCatching {
                                    p.postMessage(
                                        JSONObject().apply {
                                            put("type", "cosmetic_rules")
                                            put("requestId", requestId)
                                            put("tabId", tabId)
                                            put("frameId", frameId)
                                            put("css", payload.css)
                                            put("procedural", payload.proceduralJson)
                                        },
                                    )
                                }
                                return
                            }
                            if (msgType == "autoconsent_acted") {
                                if (isDebug) {
                                    val method = obj.optString("method")
                                    val cmp = obj.optString("cmp")
                                    android.util.Log.d("EtchedAutoconsent", "acted method=$method cmp=$cmp")
                                }
                                return
                            }
                            if (msgType == "blocked") {
                                val url = obj.optString("url")
                                val host = obj.optString("host").ifBlank { UrlParser.displayHost(url) }
                                val pageUrl = obj.optString("pageUrl").trim()
                                val incognito = obj.optBoolean("incognito", false)
                                val rule = obj.optString("rule")
                                val cat = when (obj.optString("category")) {
                                    "AD" -> BlockedRequestCategory.AD
                                    "CUSTOM" -> BlockedRequestCategory.CUSTOM_RULE
                                    else -> BlockedRequestCategory.TRACKER
                                }
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito) ?: return
                                recordBlockedEvent(
                                    matchedWrapper.tabId,
                                    BlockedRequestEvent(url, host, cat, rule, System.currentTimeMillis()),
                                )
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (shieldPort === p) shieldPort = null
                        }
                    })
                    pendingFilterPayloads.forEach { payload ->
                        runCatching { port.postMessage(payload) }
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "profile_allowlist")
                                put("allowlist", JSONArray(profileAllowlistedHosts[activeAllowlistContextId].orEmpty().toList()))
                            },
                        )
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "private_allowlist")
                                put("allowlist", JSONArray(privateAllowlistedHosts.toList()))
                            },
                        )
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "autoconsent_config")
                                put("enabled", autoconsentEnabled)
                            },
                        )
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "cosmetic_config")
                                put("enabled", cosmeticFiltersEnabled)
                            },
                        )
                    }
                }
            },
            "etched_shield",
        )
    }

    override fun currentActiveScrollY(): Int = activeSession?.currentScrollY ?: 0

    override fun attachSession(session: EngineTabSession?) {
        val wrapper = session as? GeckoSessionWrapper
        activeSession = wrapper
        lastActiveScrollX = 0
        lastActiveScrollY = wrapper?.currentScrollY ?: 0
        lastActiveScrollAtMs = 0L
        publishResolvedMediaState()
        val view = geckoView ?: return
        if (miniPlayerActive) {
            val miniOwner = miniPlayerOwnerTabId?.let { id ->
                liveSessions.firstOrNull { !it.isPrivateTab && it.tabId == id }
            }
            if (miniOwner != null && !inPictureInPicture && wrapper?.tabId != miniOwner.tabId) {
                bindGeckoSessionToView(view, miniOwner.session)
                return
            }
        }
        val gecko = wrapper?.session
        if (gecko == null) {
            releaseGeckoSessionFromView(view)
            return
        }
        bindGeckoSessionToView(view, gecko)
        replaySafeAreaOnView(view)
        view.post { replaySafeAreaOnView(view) }
        onActiveScrollChanged?.invoke(0, wrapper.currentScrollY)
    }

    fun setMiniPlayerMode(enabled: Boolean, mediaTabId: String?) {
        if (miniPlayerActive == enabled && (!enabled || miniPlayerOwnerTabId == mediaTabId)) return
        miniPlayerActive = enabled
        if (enabled) {
            val targetId = mediaTabId?.takeIf { it.isNotBlank() } ?: _mediaState.value?.tabId ?: activeSession?.tabId
            val wrapper = liveSessions.firstOrNull { !it.isPrivateTab && it.tabId == targetId }
                ?: activeSession?.takeUnless { it.isPrivateTab }
            if (wrapper == null) {
                miniPlayerActive = false
                miniPlayerOwnerTabId = null
                return
            }
            miniPlayerOwnerTabId = wrapper.tabId
            miniPlayerTransitionAtMs = SystemClock.elapsedRealtime()
            if (pipOwnerTabId == null) {
                pipOwnerTabId = wrapper.tabId
                pipOwnerSessionToken = wrapper.sessionToken
                pipOwnerNavGen = wrapper.navigationGeneration
            }
            val wasPlaying = mediaStatesByTab[wrapper.tabId]?.isPlaying == true || _mediaState.value?.isPlaying == true
            pictureInPicturePlaybackExpected = wasPlaying
            explicitUserPaused = !wasPlaying
            setSuspendBackgroundVideoPref(suspendEnabled = false)
            wrapper.setKeepMediaActive(true)
            wrapper.session.setActive(true)
            geckoView?.let { view ->
                bindGeckoSessionToView(view, wrapper.session)
            }
            sendPipVideoIsolation(true)
            reconcileKeepMediaActive()
        } else {
            miniPlayerOwnerTabId = null
            if (!inPictureInPicture && !isTransitionWindowActive()) {
                miniPlayerTransitionAtMs = SystemClock.elapsedRealtime()
                if (pendingRestoreAckCallback == null) {
                    sendPipVideoIsolation(false)
                }
                if (!pictureInPicturePlaybackExpected) {
                    setSuspendBackgroundVideoPref(suspendEnabled = null)
                }
                pipOwnerTabId = null
                pipOwnerSessionToken = 0L
                pipOwnerNavGen = 0L
                reconcileKeepMediaActive()
                geckoView?.let { view ->
                    bindGeckoSessionToView(view, activeSession?.session)
                }
            }
        }
    }

    override fun detachSession(): EngineTabSession? {
        activeSession = null
        releaseGeckoSessionFromView(geckoView)
        return null
    }

    override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {
        val rt = runtime ?: return
        val gecko = (session as? GeckoSessionWrapper)?.session ?: return
        if (!gecko.isOpen) return
        rt.webExtensionController.setTabActive(gecko, active)
    }

    fun onActivityStop() {
        wasBackgrounded = true
        if (inPictureInPicture || isTransitionWindowActive() || miniPlayerActive) {
            // Keep activeSession active across PiP stops (even while paused) so the SurfaceView never blanks
            return
        }
        val cur = _mediaState.value
        val nonPrivateMediaPlaying = cur != null && !cur.isPrivate && cur.isPlaying
        if (backgroundAudioEnabled && nonPrivateMediaPlaying) {
            // Keep activeSession active so Gecko does not fire visibilitychange and pause background audio
            return
        }
        activeSession?.setActive(false)
        if ((!backgroundAudioEnabled || cur?.isPrivate == true) && cur?.isPlaying == true) {
            mediaSessionForCommand(cur.tabId)?.pause()
        }
    }

    fun onActivityResume() {
        if (!wasBackgrounded) return
        wasBackgrounded = false
        if (inPictureInPicture) return
        val view = geckoView ?: return
        val wrapper = activeSession ?: return
        val resumeMedia = backgroundAudioEnabled && _mediaState.value?.let { !it.isPrivate && it.isPlaying } == true
        view.post {
            wrapper.ensureOpen()
            if (resumeMedia) wrapper.setKeepMediaActive(true)
            bindGeckoSessionToView(view, wrapper.session)
            wrapper.setActive(true)
            wrapper.session.setFocused(true)
            replaySafeAreaOnView(view)
            view.invalidate()
            view.requestLayout()
            attachSurfaceWatcher(view)
            val valid = watchedSurfaceView?.holder?.surface?.isValid == true && view.width > 0 && view.height > 0
            onBackdropSurfaceChanged?.invoke(view.width, view.height, valid)
            if (resumeMedia && _mediaState.value?.isPlaying != true) {
                mediaSessionForCommand(wrapper.tabId)?.play()
            }
        }
    }

    companion object {
        private const val PREF_SUSPEND_BACKGROUND_VIDEO = "media.suspend-background-video.enabled"

        @Volatile
        private var sharedRuntime: GeckoRuntime? = null
    }
}

private class GeckoSessionWrapper(
    override val tabId: String,
    val sessionToken: Long,
    private val viewTokenProvider: () -> Long,
    val isPrivate: Boolean,
    val contextId: String? = null,
    existingSession: GeckoSession? = null,
    initialUrl: String = "about:blank",
    initialExtensionOrigin: String? = null,
    openerPageUrl: String? = null,
    private val onCreateChildSession: ((parentTabId: String, parentUrl: String?, isPrivate: Boolean, contextId: String?, extensionOrigin: String?, uri: String) -> GeckoSession?)? = null,
    private val isDebug: Boolean = false,
    suspendMediaWhenInactive: Boolean = false,
    useTrackingProtection: Boolean = true,
    private val isBackgroundAudioEnabled: () -> Boolean = { true },
    private val shouldKeepPipPlayback: () -> Boolean = { false },
    private val shouldIgnoreTransientPause: () -> Boolean = { false },
    private val runtime: GeckoRuntime,
    private val listener: EngineSessionListener,
    private val promptQueue: WebPromptQueue,
    private val onContentBlockedCallback: (String, BlockedRequestEvent) -> Unit = { _, _ -> },
    private val onPageHostChanged: (String, String) -> Unit = { _, _ -> },
    private val onScrollChangedCallback: (String, Int, Int) -> Unit = { _, _, _ -> },
    private val onAmoXpiRequested: (String) -> Unit = {},
    private val onExternalUriRequested: (String) -> Unit = {},
    private val onAppLinkNavigation: (AppLinkNavRequest) -> AppLinkNavOutcome = { AppLinkNavOutcome.LoadInBrowser },
    private val requestThemeProbeCallback: () -> Unit = {},
    private val onMediaEvent: (Long, Long, MediaSession, (MediaPlaybackState) -> MediaPlaybackState) -> Unit = { _, _, _, _ -> },
    private val onMediaDeactivated: (Long, Long, MediaSession?) -> Unit = { _, _, _ -> },
    private val onTabClosed: (GeckoSessionWrapper) -> Unit = {},
    private val permissionHandler: (String, List<SitePermissionType>, (Boolean) -> Unit) -> Unit = { _, _, cb -> cb(false) },
    private val downloadCacheDir: File? = null,
    private val downloadDrainExecutor: java.util.concurrent.Executor? = null,
    private val onInlineDrainStarted: (String) -> Unit = {},
    private val onInlineDrainFinished: (String) -> Unit = {},
    private val isLinkCleaningAllowed: (String?) -> Boolean = { true },
    private val isPopupBlockingAllowed: (String?) -> Boolean = { true },
    private val lastTouchAtProvider: () -> Long = { 0L },
) : EngineTabSession {

    val session: GeckoSession
    val isPrivateTab: Boolean get() = isPrivate

    private val translationController = GeckoSessionPageTranslationController(
        tabId = tabId,
        isPrivate = isPrivate,
        sessionProvider = { session },
        listener = listener,
    )
    override val pageTranslation: com.etched.browser.engineapi.PageTranslationController
        get() = translationController
    private var lastUrl: String = initialUrl.ifBlank { "about:blank" }
    private var pendingOpenerUrl: String? = openerPageUrl?.takeUnless { it.isBlank() || it == "about:blank" || it == "about:empty" }
    private var extensionSessionOrigin: String? = initialExtensionOrigin ?: UrlParser.extensionOrigin(lastUrl)
    private var userStopped = false
    private val linkCleaner = com.etched.browser.engineapi.LinkCleaner { SystemClock.elapsedRealtime() }
    private var pageFinishedAtMs: Long = 0L
    private var committedUrl: String = ""
    private var committedPageFinishedAtMs: Long = 0L
    private var isCommittedPageLoading: Boolean = false
    private var appLoadAtMs: Long = 0L
    private var lastGestureAtMs: Long = 0L
    private var oneShotAllowedRedirectUrl: String? = null
    val currentUrl: String get() = lastUrl

    private fun effectivePageUrl(): String? =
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
    private var isClosed = false
    private var isPageLoading = false
    private var isRestoringSession = false
    private var lastDispatchedLoadUrl: String? = null
    private var pendingNonBlankTargetUrl: String? = null
    private var nonBlankNavigationStarted: Boolean = false
    private var pendingRedirectStart: Boolean = false
    private var lastDispatchedLoadAtMs = 0L
    private var typedNavActive = false
    private var typedNavSiteKey: String = ""
    private var linkChainActive = false
    private var linkChainStartedAtMs = 0L

    @Volatile
    var navigationGeneration: Long = 1L
        private set

    @Volatile
    private var hasMediaSignals: Boolean = false

    @Volatile
    private var activeMediaSessionRef: MediaSession? = null

    @Volatile
    private var deactivatedMediaSessionRef: MediaSession? = null

    fun currentCommandMediaSession(): MediaSession? =
        activeMediaSessionRef?.takeIf { it.isActive } ?: deactivatedMediaSessionRef

    @Volatile
    private var boundMediaGeneration: Long = 0L

    @Volatile
    private var mediaFeaturesMask: Long = 0L

    private val wrapperMainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastPositionMs: Long = -1L

    @Volatile
    private var lastDurationMs: Long = -1L

    @Volatile
    private var lastPlaybackRate: Float = 1f

    var currentScrollY: Int = 0
        private set

    val currentHost: String
        get() = UrlParser.displayHost(lastUrl).lowercase().removePrefix("www.")

    private fun invalidateMediaForNavigationOrReset() {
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

    private fun sanitizeOriginHost(): String {
        if (isPrivate) return ""
        return UrlParser.displayHost(lastUrl).lowercase().take(80)
    }

    private fun ownsMediaSession(geckoSession: GeckoSession, ms: MediaSession): Boolean {
        if (isClosed || geckoSession !== this.session) return false
        return activeMediaSessionRef === ms || deactivatedMediaSessionRef === ms
    }

    private fun acceptMediaCallback(
        geckoSession: GeckoSession,
        ms: MediaSession,
        bindIfUnbound: Boolean = false,
    ): Long? {
        if (isClosed || geckoSession !== this.session) return null
        val gen = navigationGeneration
        if (activeMediaSessionRef == null && deactivatedMediaSessionRef == null && bindIfUnbound) {
            activeMediaSessionRef = ms
            boundMediaGeneration = gen
        }
        val currentMs = activeMediaSessionRef ?: deactivatedMediaSessionRef
        if (currentMs != null && currentMs !== ms) {
            if (!bindIfUnbound) return null
            activeMediaSessionRef = ms
            deactivatedMediaSessionRef = null
            boundMediaGeneration = gen
        } else if (deactivatedMediaSessionRef === ms && bindIfUnbound) {
            activeMediaSessionRef = ms
            deactivatedMediaSessionRef = null
        }
        if (boundMediaGeneration > 0L && boundMediaGeneration != gen) return null
        return gen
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
                if (!success || userStopped) {
                    pendingNonBlankTargetUrl = null
                    nonBlankNavigationStarted = false
                }
                pendingRedirectStart = false
                isPageLoading = false
                isCommittedPageLoading = false
                isRestoringSession = false
                lastDispatchedLoadUrl = null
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
                promptQueue.cancelForTab(tabId)
                invalidateMediaForNavigationOrReset()
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.CRASH_OR_KILL,
                        url = lastUrl,
                        success = false,
                    ),
                )
                recoverFromKillOrCrash()
            }

            override fun onKill(session: GeckoSession) {
                promptQueue.cancelForTab(tabId)
                invalidateMediaForNavigationOrReset()
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.CRASH_OR_KILL,
                        url = lastUrl,
                        success = false,
                    ),
                )
                recoverFromKillOrCrash()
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

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            private fun enqueuePrompt(
                prompt: GeckoSession.PromptDelegate.BasePrompt,
                kind: WebPromptKind,
                mapOutcome: (WebPromptOutcome) -> GeckoSession.PromptDelegate.PromptResponse,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val promptId = UUID.randomUUID().toString()
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                prompt.setDelegate(
                    object : GeckoSession.PromptDelegate.PromptInstanceDelegate {
                        override fun onPromptDismiss(p: GeckoSession.PromptDelegate.BasePrompt) {
                            promptQueue.dismissByEngine(promptId)
                            if (settled.compareAndSet(false, true)) {
                                result.complete(if (!p.isComplete) p.dismiss() else null)
                            }
                        }
                    },
                )
                promptQueue.enqueue(
                    WebPromptRequest(
                        id = promptId,
                        tabId = tabId,
                        title = prompt.title.orEmpty(),
                        kind = kind,
                    ) { outcome ->
                        if (settled.compareAndSet(false, true)) {
                            result.complete(if (!prompt.isComplete) mapOutcome(outcome) else null)
                        }
                    },
                )
                return result
            }

            private fun safeDefaultDismiss(
                name: String,
                prompt: GeckoSession.PromptDelegate.BasePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                if (isDebug) Log.d("EtchedPrompt", "Safe-default dismiss for $name on tab $tabId")
                return GeckoResult.fromValue(prompt.dismiss())
            }

            private fun flattenChoices(
                choices: Array<GeckoSession.PromptDelegate.ChoicePrompt.Choice>?,
            ): List<WebChoiceItem> {
                if (choices == null) return emptyList()
                val out = ArrayList<WebChoiceItem>(choices.size)
                for (c in choices) {
                    out += WebChoiceItem(
                        id = c.id.orEmpty(),
                        label = c.label.orEmpty(),
                        selected = c.selected,
                        disabled = c.disabled,
                        isSeparator = c.separator,
                    )
                    val nested = c.items
                    if (nested != null && nested.isNotEmpty()) {
                        out.addAll(flattenChoices(nested))
                    }
                }
                return out
            }

            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(prompt, WebPromptKind.Alert(prompt.message.orEmpty())) {
                    prompt.dismiss()
                }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(prompt, WebPromptKind.Confirm(prompt.message.orEmpty())) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Button -> prompt.confirm(
                            if (outcome.positive) GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE
                            else GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE,
                        )
                        else -> prompt.dismiss()
                    }
                }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(
                    prompt,
                    WebPromptKind.Text(prompt.message.orEmpty(), prompt.defaultValue.orEmpty()),
                ) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.TextValue -> prompt.confirm(outcome.value)
                        else -> prompt.dismiss()
                    }
                }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val mode = when (prompt.type) {
                    GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE -> WebChoiceMode.MULTIPLE
                    GeckoSession.PromptDelegate.ChoicePrompt.Type.SINGLE -> WebChoiceMode.SINGLE
                    else -> WebChoiceMode.MENU
                }
                val items = flattenChoices(prompt.choices)
                return enqueuePrompt(
                    prompt,
                    WebPromptKind.Choice(prompt.message.orEmpty(), mode, items),
                ) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Choices -> {
                            if (mode == WebChoiceMode.MULTIPLE) {
                                prompt.confirm(outcome.selectedIds.toTypedArray())
                            } else {
                                outcome.selectedIds.firstOrNull()?.let { prompt.confirm(it) }
                                    ?: prompt.dismiss()
                            }
                        }
                        else -> prompt.dismiss()
                    }
                }
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val opts = prompt.authOptions
                val passwordOnly = ((opts?.flags ?: 0) and
                    GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                return enqueuePrompt(
                    prompt,
                    WebPromptKind.Auth(
                        message = prompt.message.orEmpty(),
                        usernameDefault = opts?.username.orEmpty(),
                        passwordOnly = passwordOnly,
                    ),
                ) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.AuthCredentials -> {
                            val user = outcome.username
                            if (passwordOnly || user == null) {
                                prompt.confirm(outcome.password)
                            } else {
                                prompt.confirm(user, outcome.password)
                            }
                        }
                        else -> prompt.dismiss()
                    }
                }
            }

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(prompt, WebPromptKind.BeforeUnload) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Allow ->
                            prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        else -> prompt.dismiss()
                    }
                }

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(prompt, WebPromptKind.RepostConfirm) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Allow ->
                            prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        else -> prompt.dismiss()
                    }
                }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val pageUrl = effectivePageUrl()
                val pageHost = UrlParser.displayHost(pageUrl.orEmpty()).ifBlank { null }
                if (isPopupBlockingAllowed(pageHost)) {
                    val target = prompt.targetUri?.trim().orEmpty()
                    if (target.isEmpty() ||
                        target.equals("about:blank", ignoreCase = true) ||
                        target.equals("about:empty", ignoreCase = true)
                    ) {
                        if (isDebug) android.util.Log.d("EtchedPopup", "onPopupPrompt denied blank target=$target")
                        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
                    }
                    if (com.etched.browser.engineapi.PopupBlockingPolicy.blocksPopup(
                            linkTapped = false,
                            fromUrl = pageUrl,
                            toUrl = target,
                            sized = false,
                        )
                    ) {
                        if (isDebug) {
                            android.util.Log.d(
                                "EtchedPopup",
                                "onPopupPrompt blocked targetHost=${UrlParser.displayHost(target)}",
                            )
                        }
                        listener.onNavigationBlocked(
                            tabId,
                            com.etched.browser.engineapi.BlockedNavigationEvent(
                                url = target,
                                kind = com.etched.browser.engineapi.BlockedNavigationKind.POPUP,
                                message = com.etched.browser.engineapi.PopupBlockingPolicy.popupBlockedMessage(target),
                            ),
                        )
                        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
                    }
                    if (isDebug) {
                        android.util.Log.d(
                            "EtchedPopup",
                            "onPopupPrompt allowed targetHost=${UrlParser.displayHost(target)}",
                        )
                    }
                    return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                }
                return enqueuePrompt(prompt, WebPromptKind.Popup(prompt.targetUri.orEmpty())) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Allow ->
                            prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        else -> prompt.dismiss()
                    }
                }
            }

            // PLACEHOLDER(RM-26)
            override fun onColorPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ColorPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onColorPrompt", prompt)

            // PLACEHOLDER(RM-27)
            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onDateTimePrompt", prompt)

            // PLACEHOLDER(RM-28)
            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onFilePrompt", prompt)

            // PLACEHOLDER(RM-28)
            override fun onFolderUploadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FolderUploadPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onFolderUploadPrompt", prompt)

            // PLACEHOLDER(RM-29)
            override fun onSharePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.SharePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onSharePrompt", prompt)

            // PLACEHOLDER(RM-30)
            override fun onRedirectPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RedirectPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onRedirectPrompt", prompt)

            // PLACEHOLDER(RM-30)
            override fun onWebAuthnRelatedOriginPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.WebAuthnRelatedOriginPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onWebAuthnRelatedOriginPrompt", prompt)

            // PLACEHOLDER(RM-30)
            override fun onRequestCertificate(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.CertificateRequest,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onRequestCertificate", prompt)

            // PLACEHOLDER(RM-30)
            override fun onLoginSave(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onLoginSave", prompt)

            // PLACEHOLDER(RM-30)
            override fun onAddressSave(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onAddressSave", prompt)

            // PLACEHOLDER(RM-30)
            override fun onCreditCardSave(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onCreditCardSave", prompt)

            // PLACEHOLDER(RM-30)
            override fun onLoginSelect(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onLoginSelect", prompt)

            // PLACEHOLDER(RM-30)
            override fun onCreditCardSelect(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onCreditCardSelect", prompt)

            // PLACEHOLDER(RM-30)
            override fun onAddressSelect(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onAddressSelect", prompt)

            // PLACEHOLDER(RM-30)
            override fun onSelectIdentityCredentialProvider(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.ProviderSelectorPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onSelectIdentityCredentialProvider", prompt)

            // PLACEHOLDER(RM-30)
            override fun onSelectIdentityCredentialAccount(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.AccountSelectorPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onSelectIdentityCredentialAccount", prompt)

            // PLACEHOLDER(RM-30)
            override fun onShowPrivacyPolicyIdentityCredential(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.PrivacyPolicyPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                safeDefaultDismiss("onShowPrivacyPolicyIdentityCredential", prompt)
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                val cleanUrl = url ?: return
                if (com.etched.browser.engineapi.StartupStateResolver.shouldIgnoreInitialBlankCallback(
                        cleanUrl,
                        pendingNonBlankTargetUrl,
                    )
                ) {
                    return
                }
                if (!com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(cleanUrl)) {
                    pendingNonBlankTargetUrl = null
                    nonBlankNavigationStarted = false
                }
                val previousUrl = lastUrl
                val changed = cleanUrl != previousUrl
                val sameDoc = isSameDocumentNavigation(previousUrl, cleanUrl)
                if (changed) {
                    promptQueue.cancelForTab(tabId)
                    invalidateMediaForNavigationOrReset()
                    translationController.reset()
                }
                if (cleanUrl != committedUrl) {
                    val committedChangedDoc = !isSameDocumentNavigation(committedUrl, cleanUrl)
                    committedUrl = cleanUrl
                    if (committedChangedDoc) {
                        isCommittedPageLoading = isPageLoading
                        if (isPageLoading) committedPageFinishedAtMs = 0L
                    }
                }
                lastUrl = cleanUrl
                linkCleaner.pageCommitted(cleanUrl)
                if (cleanUrl != "about:blank" && cleanUrl != "about:empty") {
                    pendingOpenerUrl = null
                }
                if (!UrlParser.isExtensionPage(cleanUrl)) {
                    extensionSessionOrigin = null
                }
                listener.onStateChanged(tabId) { it.copy(url = cleanUrl, errorMessage = null) }
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.LOCATION_CHANGE,
                        url = cleanUrl,
                        isSameDocument = sameDoc,
                    ),
                )
                listener.onPageNavigationCommitted(tabId, cleanUrl)
                if (changed) {
                    requestThemeProbeCallback()
                }
                if (changed && !sameDoc &&
                    (cleanUrl.startsWith("http://", ignoreCase = true) ||
                        cleanUrl.startsWith("https://", ignoreCase = true))
                ) {
                    val inLinkChain = linkChainActive &&
                        (SystemClock.elapsedRealtime() - linkChainStartedAtMs) <= 15_000L
                    val siteKey = com.etched.browser.engineapi.AppLinkPolicy.canonicalSiteKey(cleanUrl)
                    val isTyped = typedNavActive && siteKey.isNotEmpty() && siteKey == typedNavSiteKey
                    if (!isTyped && (hasUserGesture || inLinkChain)) {
                        val outcome = onAppLinkNavigation(
                            AppLinkNavRequest(
                                tabId = tabId,
                                url = cleanUrl,
                                currentPageUrl = previousUrl,
                                isPrivate = isPrivate,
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
                            wrapperMainHandler.post {
                                if (!isClosed && session.isOpen) {
                                    lastDispatchedLoadUrl = outcome.url
                                    session.loadUri(outcome.url)
                                }
                            }
                        }
                    }
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                listener.onStateChanged(tabId) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                listener.onStateChanged(tabId) { it.copy(canGoForward = canGoForward) }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val trigger = request.triggerUri
                if (AmoOriginPolicy.isAmoXpiUrl(request.uri) &&
                    (trigger == null || AmoOriginPolicy.isAmoOrigin(trigger))
                ) {
                    onAmoXpiRequested(request.uri)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val classifiedUri = UrlParser.classify(request.uri)
                val isCustomAppScheme = classifiedUri is com.etched.browser.engineapi.UrlClassification.UnknownScheme &&
                    com.etched.browser.engineapi.AppLinkPolicy.isAllowedCustomAppScheme(classifiedUri.scheme)
                val inLinkChainNow = linkChainActive &&
                    (SystemClock.elapsedRealtime() - linkChainStartedAtMs) <= 15_000L
                if (classifiedUri is com.etched.browser.engineapi.UrlClassification.ExternalIntent || isCustomAppScheme) {
                    if (request.hasUserGesture || inLinkChainNow) {
                        val callback = onAppLinkNavigation
                        val outcome = callback(
                            AppLinkNavRequest(
                                tabId = tabId,
                                url = request.uri,
                                currentPageUrl = effectivePageUrl(),
                                isPrivate = isPrivate,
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
                            AppLinkNavOutcome.LoadInBrowser -> onExternalUriRequested(request.uri)
                            AppLinkNavOutcome.HandledExternally -> Unit
                            is AppLinkNavOutcome.LoadFallback -> {
                                wrapperMainHandler.post {
                                    if (!isClosed && session.isOpen) {
                                        lastDispatchedLoadUrl = outcome.url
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
                    currentPageUrl = effectivePageUrl(),
                    extensionSessionOrigin = extensionSessionOrigin,
                )
                if (isDebug && !allowed) {
                    val scheme = request.uri.substringBefore(':').lowercase().take(24)
                    val triggerScheme = request.triggerUri?.substringBefore(':')?.lowercase()?.take(24) ?: "null"
                    android.util.Log.d(
                        "EtchedNav",
                        "DENY scheme=$scheme trigger=$triggerScheme direct=${request.isDirectNavigation} gesture=${request.hasUserGesture} target=${request.target}",
                    )
                }
                if (!allowed) return GeckoResult.fromValue(AllowOrDeny.DENY)
                if (!listener.shouldAllowTopLevelNavigation(tabId, request.uri, request.isRedirect)) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val isHttp = request.uri.startsWith("http://", ignoreCase = true) ||
                    request.uri.startsWith("https://", ignoreCase = true)
                if (isHttp && request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
                    val cleanedUrl = linkCleaner.cleaned(request.uri, isLinkCleaningAllowed)
                    if (cleanedUrl != null && cleanedUrl != request.uri) {
                        val wasLoading = isPageLoading
                        wrapperMainHandler.post {
                            if (!isClosed && session.isOpen) {
                                pendingRedirectStart = wasLoading
                                lastDispatchedLoadUrl = cleanedUrl
                                session.loadUri(cleanedUrl)
                            }
                        }
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
                if (isHttp && request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
                    if (request.hasUserGesture) {
                        lastGestureAtMs = SystemClock.elapsedRealtime()
                    }
                    val allowedOnce = oneShotAllowedRedirectUrl
                    if (allowedOnce != null && com.etched.browser.engineapi.LinkCleaner.sameAddress(allowedOnce, request.uri)) {
                        oneShotAllowedRedirectUrl = null
                    } else if (!request.isDirectNavigation && !request.hasUserGesture) {
                        // Use committed state because GeckoView may fire onPageStart (overwriting
                        // lastUrl, isPageLoading, and pageFinishedAtMs) before onLoadRequest.
                        val pageUrl = committedUrl.takeUnless {
                            it.isBlank() || it == "about:blank" || it == "about:empty"
                        } ?: effectivePageUrl().orEmpty()
                        val pageHost = UrlParser.displayHost(pageUrl).ifBlank { null }
                        if (!UrlParser.isExtensionPage(pageUrl) && isPopupBlockingAllowed(pageHost)) {
                            val effectiveTouchAt = maxOf(lastTouchAtProvider(), lastGestureAtMs)
                            if (com.etched.browser.engineapi.PopupBlockingPolicy.blocksRedirect(
                                    fromUrl = pageUrl,
                                    toUrl = request.uri,
                                    navigationInFlight = isCommittedPageLoading,
                                    pageFinishedAt = committedPageFinishedAtMs,
                                    lastTouchAt = effectiveTouchAt,
                                    appLoadAt = appLoadAtMs,
                                    now = SystemClock.elapsedRealtime(),
                                )
                            ) {
                                if (isDebug) {
                                    android.util.Log.d(
                                        "EtchedPopup",
                                        "onLoadRequest blocked redirect targetHost=${UrlParser.displayHost(request.uri)}",
                                    )
                                }
                                if (committedUrl.isNotBlank()) {
                                    lastUrl = committedUrl
                                    listener.onStateChanged(tabId) { it.copy(url = committedUrl) }
                                }
                                listener.onNavigationBlocked(
                                    tabId,
                                    com.etched.browser.engineapi.BlockedNavigationEvent(
                                        url = request.uri,
                                        kind = com.etched.browser.engineapi.BlockedNavigationKind.REDIRECT,
                                        message = com.etched.browser.engineapi.PopupBlockingPolicy.redirectBlockedMessage(request.uri),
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
                    val reqSiteKey = com.etched.browser.engineapi.AppLinkPolicy.canonicalSiteKey(request.uri)
                    if (request.isDirectNavigation) {
                        typedNavActive = true
                        typedNavSiteKey = reqSiteKey
                        linkChainActive = false
                    } else if (request.hasUserGesture && !request.isRedirect) {
                        typedNavActive = false
                        typedNavSiteKey = ""
                        linkChainActive = true
                        linkChainStartedAtMs = SystemClock.elapsedRealtime()
                    }
                    val inLinkChain = linkChainActive &&
                        (SystemClock.elapsedRealtime() - linkChainStartedAtMs) <= 15_000L
                    val isTyped = request.isDirectNavigation ||
                        (typedNavActive && reqSiteKey.isNotEmpty() && reqSiteKey == typedNavSiteKey)
                    if (!isTyped && (request.hasUserGesture || inLinkChain)) {
                        val outcome = onAppLinkNavigation(
                            AppLinkNavRequest(
                                tabId = tabId,
                                url = request.uri,
                                currentPageUrl = effectivePageUrl(),
                                isPrivate = isPrivate,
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
                                wrapperMainHandler.post {
                                    if (!isClosed && session.isOpen) {
                                        lastDispatchedLoadUrl = outcome.url
                                        session.loadUri(outcome.url)
                                    }
                                }
                                return GeckoResult.fromValue(AllowOrDeny.DENY)
                            }
                        }
                    }
                }
                if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
                    pendingRedirectStart = request.isRedirect
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession> {
                val clean = uri.trim()
                if (clean.isNotEmpty() && !clean.equals("about:blank", true) && !clean.equals("about:empty", true)) {
                    if (UrlParser.classify(clean) is com.etched.browser.engineapi.UrlClassification.ExternalIntent) {
                        return GeckoResult.fromValue(null)
                    }
                    val allowed = UrlParser.isSafeNavigationUrl(
                        url = clean,
                        fromUserGesture = false,
                        isDirectNavigation = false,
                        triggerUri = effectivePageUrl(),
                        currentPageUrl = effectivePageUrl(),
                        extensionSessionOrigin = extensionSessionOrigin,
                    )
                    if (!allowed) return GeckoResult.fromValue(null)
                }
                val child = onCreateChildSession?.invoke(
                    tabId,
                    effectivePageUrl(),
                    isPrivate,
                    contextId,
                    if (UrlParser.isExtensionPage(lastUrl)) extensionSessionOrigin else null,
                    uri,
                )
                if (child != null) {
                    return GeckoResult.fromValue(child)
                }
                if (UrlParser.isExtensionPage(lastUrl)) {
                    listener.onOpenExtensionTab(uri, isPrivate)
                } else {
                    listener.onOpenNewTab(uri, isPrivate)
                }
                return GeckoResult.fromValue(null)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String> {
                pendingNonBlankTargetUrl = null
                nonBlankNavigationStarted = false
                pendingRedirectStart = false
                val targetLabel = if (UrlParser.isExtensionPage(uri ?: "")) {
                    "extension page"
                } else {
                    UrlParser.displayHost(uri ?: "")
                }
                val kind = when (error.category) {
                    WebRequestError.ERROR_CATEGORY_SECURITY ->
                        com.etched.browser.engineapi.LoadErrorKind.SECURITY
                    WebRequestError.ERROR_CATEGORY_SAFEBROWSING ->
                        com.etched.browser.engineapi.LoadErrorKind.SAFE_BROWSING
                    else -> com.etched.browser.engineapi.LoadErrorKind.GENERAL
                }
                val msg = com.etched.browser.engineapi.ErrorPageHtml.buildMessage(targetLabel, error.code, kind)
                listener.onPageLoadEvent(
                    tabId,
                    com.etched.browser.engineapi.PageLoadEvent(
                        kind = com.etched.browser.engineapi.PageLoadEventKind.LOAD_ERROR,
                        url = uri ?: lastUrl,
                        success = false,
                    ),
                )
                listener.onStateChanged(tabId) { it.copy(errorMessage = msg, isSecure = false) }
                val html = com.etched.browser.engineapi.ErrorPageHtml.render(targetLabel, error.code, kind)
                val dataUri = "data:text/html;base64," +
                    Base64.encodeToString(html.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                return GeckoResult.fromValue(dataUri)
            }
        }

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

        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                activeMediaSessionRef = mediaSession
                deactivatedMediaSessionRef = null
                val gen = navigationGeneration
                boundMediaGeneration = gen
                if (isPrivate) {
                    // Observe private tabs strictly for local cleanup only
                    setKeepMediaActive(false)
                    return
                }
                val host = sanitizeOriginHost()
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(
                        tabId = tabId,
                        profileId = "regular",
                        sessionToken = sessionToken,
                        viewToken = viewTokenProvider(),
                        navigationGeneration = gen,
                        isPrivate = false,
                        origin = host,
                        isActive = true,
                        title = it.title.ifBlank { host.ifBlank { "Playing media" } },
                    )
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                meta: MediaSession.Metadata,
            ) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
                if (isPrivate) return
                hasMediaSignals = true
                val host = sanitizeOriginHost()
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(
                        tabId = tabId,
                        profileId = "regular",
                        sessionToken = sessionToken,
                        viewToken = viewTokenProvider(),
                        navigationGeneration = gen,
                        isPrivate = false,
                        origin = host,
                        isActive = true,
                        title = meta.title?.takeIf { t -> t.isNotBlank() }?.take(120) ?: it.title,
                        artist = meta.artist.orEmpty().take(80),
                        album = meta.album.orEmpty().take(80),
                    )
                }
            }

            override fun onFeatures(session: GeckoSession, mediaSession: MediaSession, features: Long) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
                if (isPrivate) return
                mediaFeaturesMask = features
                hasMediaSignals = true
                val seekSupported = (features and MediaSession.Feature.SEEK_TO) != 0L
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(
                        navigationGeneration = gen,
                        canSeek = it.durationMs > 0L && (features == 0L || seekSupported),
                    )
                }
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                state: MediaSession.PositionState,
            ) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = false) ?: return
                if (isPrivate) return
                val durMs = if (state.duration.isFinite() && state.duration > 0.0) {
                    (state.duration * 1000.0).toLong().coerceAtLeast(-1L)
                } else {
                    -1L
                }
                val posMs = if (state.position.isFinite() && state.position >= 0.0) {
                    val rawPos = (state.position * 1000.0).toLong()
                    if (durMs > 0L) rawPos.coerceAtMost(durMs) else rawPos
                } else {
                    -1L
                }
                val rate = if (state.playbackRate.isFinite() && state.playbackRate > 0.0) {
                    state.playbackRate.toFloat().coerceIn(0.25f, 4f)
                } else {
                    1f
                }
                lastDurationMs = durMs
                lastPositionMs = posMs
                lastPlaybackRate = rate
                val seekSupported = durMs > 0L &&
                    (mediaFeaturesMask == 0L || (mediaFeaturesMask and MediaSession.Feature.SEEK_TO) != 0L)
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(
                        navigationGeneration = gen,
                        positionMs = posMs,
                        durationMs = durMs,
                        playbackRate = if (it.isPlaying) rate else 0f,
                        canSeek = seekSupported,
                    )
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
                if (isPrivate) {
                    setKeepMediaActive(false)
                    listener.onStateChanged(tabId) { it.copy(isMediaPlaying = true) }
                    return
                }
                setKeepMediaActive(isBackgroundAudioEnabled() || shouldKeepPipPlayback())
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = true) }
                val host = sanitizeOriginHost()
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(
                        tabId = tabId,
                        profileId = "regular",
                        sessionToken = sessionToken,
                        viewToken = viewTokenProvider(),
                        navigationGeneration = gen,
                        isPrivate = false,
                        origin = host,
                        isActive = true,
                        isPlaying = true,
                        playbackRate = lastPlaybackRate,
                        title = it.title.ifBlank { host.ifBlank { "Playing media" } },
                    )
                }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = false) ?: return
                if (isPrivate) {
                    setKeepMediaActive(false)
                    listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                    return
                }
                if (shouldIgnoreTransientPause()) {
                    setKeepMediaActive(true)
                    session.setActive(true)
                    wrapperMainHandler.post {
                        if (shouldIgnoreTransientPause() && ownsMediaSession(session, mediaSession)) {
                            mediaSession.play()
                        }
                    }
                    return
                }
                if (shouldKeepPipPlayback()) {
                    setKeepMediaActive(true)
                    session.setActive(true)
                } else {
                    setKeepMediaActive(false)
                }
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                onMediaEvent(sessionToken, gen, mediaSession) {
                    it.copy(isPlaying = false, playbackRate = 0f)
                }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                val gen = navigationGeneration
                if (!ownsMediaSession(session, mediaSession)) return
                hasMediaSignals = false
                activeMediaSessionRef = null
                deactivatedMediaSessionRef = null
                boundMediaGeneration = 0L
                setKeepMediaActive(false)
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                if (!isPrivate) {
                    onMediaDeactivated(sessionToken, gen, mediaSession)
                }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                val gen = navigationGeneration
                if (isClosed || session !== this@GeckoSessionWrapper.session) return
                if (activeMediaSessionRef !== mediaSession) return
                // A delegate deactivation is a paused handoff, not proof that media ended.
                // Retain deactivatedMediaSessionRef so PiP/notification Play still reaches Gecko.
                activeMediaSessionRef = null
                deactivatedMediaSessionRef = mediaSession
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                if (!isPrivate && gen == boundMediaGeneration) {
                    onMediaEvent(sessionToken, gen, mediaSession) { cur ->
                        cur.takeIf { it.isActive }?.copy(isPlaying = false, playbackRate = 0f) ?: cur
                    }
                }
            }

            override fun onFullscreen(
                session: GeckoSession,
                mediaSession: MediaSession,
                enabled: Boolean,
                meta: MediaSession.ElementMetadata?,
            ) {
                val gen = acceptMediaCallback(session, mediaSession, bindIfUnbound = true) ?: return
                if (isPrivate) {
                    if (!enabled) setKeepMediaActive(false)
                    return
                }
                val trackCount = (meta?.videoTrackCount ?: 0).coerceAtLeast(0)
                val w = (meta?.width ?: 0L).toInt().coerceAtLeast(0)
                val h = (meta?.height ?: 0L).toInt().coerceAtLeast(0)
                val hasVid = trackCount > 0 || (w > 0 && h > 0)
                if (hasVid || mediaFeaturesMask != 0L) {
                    hasMediaSignals = true
                }
                val durFromMeta = if (meta != null && meta.duration.isFinite() && meta.duration > 0.0) {
                    (meta.duration * 1000.0).toLong()
                } else {
                    -1L
                }
                onMediaEvent(sessionToken, gen, mediaSession) {
                    val effectiveTracks = if (trackCount > 0) trackCount else it.videoTrackCount
                    val effectiveHasVideo = it.hasVideo || hasVid
                    val effectiveDur = if (durFromMeta > 0L) durFromMeta else it.durationMs
                    it.copy(
                        navigationGeneration = gen,
                        hasVideo = effectiveHasVideo,
                        videoTrackCount = effectiveTracks,
                        videoWidth = if (w > 0) w else it.videoWidth,
                        videoHeight = if (h > 0) h else it.videoHeight,
                        durationMs = effectiveDur,
                        canSeek = effectiveDur > 0L &&
                            (mediaFeaturesMask == 0L || (mediaFeaturesMask and MediaSession.Feature.SEEK_TO) != 0L),
                    )
                }
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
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
                permissionHandler(perm.uri, listOf(type)) { allow ->
                    val valInt = if (allow) {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    } else {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    }
                    result.complete(valInt)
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
                permissionHandler(uri, types) { allow ->
                    if (allow) callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                    else callback.reject()
                }
            }
        }
    }

    fun ensureOpen() {
        if (isClosed) return
        if (!session.isOpen) {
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
            } else if (lastUrl != "about:blank") {
                session.loadUri(lastUrl)
            }
        }
    }

    private fun recoverFromKillOrCrash() {
        if (isClosed) return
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
        } else {
            session.loadUri(lastUrl)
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

    override fun goBack() = session.goBack()

    override fun goForward() = session.goForward()

    override fun reload() {
        userStopped = false
        pendingRedirectStart = false
        lastDispatchedLoadUrl = null
        session.reload()
    }

    override fun stop() {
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

    private fun isSameDocumentNavigation(previousUrl: String, nextUrl: String): Boolean {
        if (previousUrl.isBlank() || nextUrl.isBlank()) return false
        val prevBase = previousUrl.substringBefore('#')
        val nextBase = nextUrl.substringBefore('#')
        return prevBase == nextBase
    }

    override fun exitFullScreen() = session.exitFullScreen()

    override fun setActive(active: Boolean) {
        session.setActive(active)
    }

    override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean {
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
        session.finder.clear()
        listener.onStateChanged(tabId) { it.copy(findCurrent = 0, findTotal = 0, findWrapped = false) }
    }

    fun setKeepMediaActive(keep: Boolean) {
        val deferred = runCatching { session.sessionPictureInPicture.setKeepActive(keep) }.getOrDefault(false)
        if (!keep && deferred) {
            session.setActive(false)
        }
    }

    override fun close() {
        isClosed = true
        wrapperMainHandler.removeCallbacksAndMessages(null)
        promptQueue.cancelForTab(tabId)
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
}
