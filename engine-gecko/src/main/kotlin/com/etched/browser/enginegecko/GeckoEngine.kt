// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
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
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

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
    private var peekSession: GeckoSession? = null
    private val _peekState = MutableStateFlow(TabRuntimeState(tabId = "peek"))
    val peekState: StateFlow<TabRuntimeState> = _peekState.asStateFlow()
    private var activeSession: GeckoSessionWrapper? = null
    private var pendingPopupSession: GeckoSession? = null
    private var wasBackgrounded = false

    private val extensionsManager = GeckoExtensionsManager(
        context = appContext,
        runtimeProvider = { runtime },
        onOpenTab = { url -> activeListener?.onOpenNewTab(url, false) },
        onAttachPopup = { session ->
            pendingPopupSession = session
            val pv = popupGeckoView
            if (pv != null) {
                if (session != null) {
                    if (pv.session !== session) {
                        pv.releaseSession()
                        pv.setSession(session)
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
            }
        },
    )

    private var activeListener: EngineSessionListener? = null

    override val isStarted: Boolean
        get() = runtime != null

    private val permPrefs = appContext.getSharedPreferences("etched_site_perms", Context.MODE_PRIVATE)
    private val _pendingPermPrompt = MutableStateFlow<SitePermissionPrompt?>(null)
    private val _sitePermissions = MutableStateFlow<List<SitePermissionRecord>>(readSavedPermissions())
    private val _blockedRequests = MutableStateFlow<Map<String, List<BlockedRequestEvent>>>(emptyMap())
    override val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>> = _blockedRequests.asStateFlow()
    private val _permissionRadarLog = MutableStateFlow<List<PermissionRadarEvent>>(emptyList())
    override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = _permissionRadarLog.asStateFlow()

    @Volatile
    private var backgroundAudioEnabled: Boolean = true
    private val liveSessions = CopyOnWriteArrayList<GeckoSessionWrapper>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pipPlayRetryDelaysMs = longArrayOf(250L, 1_000L, 2_000L)
    private var inPictureInPicture = false
    private var pictureInPicturePlaybackExpected = false
    private var pipPlayRetryGeneration = 0
    private var pipOwnerTabId: String? = null
    private var pipCompositorSession: GeckoSession? = null

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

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

    override val media: MediaPlaybackController = object : MediaPlaybackController {
        override val state: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        override fun play() {
            sendPipControl("play")
            if (inPictureInPicture) {
                pictureInPicturePlaybackExpected = true
                resumePictureInPicturePlayback()
            } else {
                activeMediaSession?.play()
            }
        }

        override fun pause() {
            pictureInPicturePlaybackExpected = false
            pipPlayRetryGeneration++
            sendPipControl("pause")
            if (inPictureInPicture) {
                mainHandler.postDelayed(
                    { if (!pictureInPicturePlaybackExpected) activeMediaSession?.pause() },
                    80L,
                )
            } else {
                activeMediaSession?.pause()
            }
        }

        override fun stop() {
            pictureInPicturePlaybackExpected = false
            pipPlayRetryGeneration++
            sendPipControl("pause")
            activeMediaSession?.stop()
            _mediaState.value = null
            activeMediaSession = null
            liveSessions.forEach { it.setKeepMediaActive(false) }
        }

        override fun nextTrack() {
            activeMediaSession?.nextTrack()
        }

        override fun previousTrack() {
            activeMediaSession?.previousTrack()
        }

        override fun toggleMute() {
            val cur = _mediaState.value ?: return
            val nextMuted = !cur.isMuted
            activeMediaSession?.muteAudio(nextMuted)
            _mediaState.value = cur.copy(isMuted = nextMuted)
        }
    }

    @Volatile
    private var shieldPort: WebExtension.Port? = null

    @Volatile
    private var mediaPort: WebExtension.Port? = null

    @Volatile
    private var wiredShieldExtension: WebExtension? = null

    @Volatile
    private var wiredMediaExtension: WebExtension? = null

    @Volatile
    private var pendingFilterPayloads: List<JSONObject> = emptyList()

    private fun buildFilterPayloads(
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
    ): List<JSONObject> {
        val list = ArrayList<JSONObject>()
        list.add(
            JSONObject().apply {
                put("type", "rules_begin")
                put("patterns", JSONArray(blockedPatterns))
                put("allowlist", JSONArray(allowlistedHosts.toList()))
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
    private var currentAllowlistedHosts: Set<String> = emptySet()

    private fun isHostAllowlisted(host: String): Boolean {
        var cur = host.trim().lowercase().removePrefix("www.")
        while (cur.isNotEmpty()) {
            if (cur in currentAllowlistedHosts) return true
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    private fun shouldEnableTrackingProtection(host: String): Boolean =
        currentTrackingProtectionLevel != TrackingProtectionLevel.OFF &&
            (host.isBlank() || !isHostAllowlisted(host))

    private fun reconcileSessionTrackingProtection() {
        liveSessions.forEach { wrapper ->
            wrapper.session.settings.useTrackingProtection =
                shouldEnableTrackingProtection(wrapper.currentHost)
        }
    }

    override val sitePermissions: SitePermissionsController = object : SitePermissionsController {
        override val pendingPrompt: StateFlow<SitePermissionPrompt?> = _pendingPermPrompt.asStateFlow()
        override val permissions: StateFlow<List<SitePermissionRecord>> = _sitePermissions.asStateFlow()

        override fun refresh() {
            _sitePermissions.value = readSavedPermissions()
        }

        override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {
            val host = UrlParser.displayHost(origin).ifBlank { origin }
            permPrefs.edit().putBoolean("${host}|${type.name}", allowed).apply()
            _sitePermissions.value = readSavedPermissions()
        }
    }

    private fun readSavedPermissions(): List<SitePermissionRecord> =
        permPrefs.all.mapNotNull { (key, value) ->
            val parts = key.split('|')
            if (parts.size != 2 || value !is Boolean) return@mapNotNull null
            val type = runCatching { SitePermissionType.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
            SitePermissionRecord(parts[0], type, value)
        }.sortedBy { it.origin }

    private fun lookupSavedPermission(origin: String, type: SitePermissionType): Boolean? {
        val host = UrlParser.displayHost(origin).ifBlank { origin }
        val key = "${host}|${type.name}"
        return if (permPrefs.contains(key)) permPrefs.getBoolean(key, false) else null
    }

    override val extensions: ExtensionsController
        get() = extensionsManager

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
            if (ClearDataOption.HISTORY in options) flags = flags or StorageController.ClearFlags.ALL
            if (flags == 0L) {
                onComplete()
                return
            }
            rt.storageController.clearData(flags).accept({ onComplete() }, { onComplete() })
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
            currentAllowlistedHosts = allowlistedHosts
            reconcileSessionTrackingProtection()
            val payloads = buildFilterPayloads(blockedDomains, blockedPatterns, allowlistedHosts)
            pendingFilterPayloads = payloads
            val port = shieldPort ?: return
            payloads.forEach { payload ->
                runCatching { port.postMessage(payload) }
            }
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

    var onViewportTouchUp: (() -> Unit)? = null
    var onActiveScrollChanged: ((scrollX: Int, scrollY: Int) -> Unit)? = null
    var onPullTouchEvent: ((action: Int, dx: Float, dy: Float, canPullAtTop: Boolean) -> Unit)? = null

    private inner class EtchedGeckoView(context: Context) : GeckoView(context) {
        private var downX = 0f
        private var downY = 0f
        private var gestureCanPullTop = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    gestureCanPullTop = (activeSession?.currentScrollY ?: 0) == 0
                }
            }
            val detailResult = onTouchEventForDetailResult(event)
            detailResult.accept(
                { detail ->
                    if (detail != null &&
                        (detail.handledResult() == PanZoomController.INPUT_RESULT_HANDLED_CONTENT ||
                            (detail.scrollableDirections() and PanZoomController.SCROLLABLE_FLAG_TOP) != 0)
                    ) {
                        gestureCanPullTop = false
                        onPullTouchEvent?.invoke(MotionEvent.ACTION_CANCEL, 0f, 0f, false)
                    }
                },
                {},
            )
            onPullTouchEvent?.invoke(
                event.actionMasked,
                event.x - downX,
                event.y - downY,
                gestureCanPullTop,
            )
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                onViewportTouchUp?.invoke()
            }
            return true
        }
    }

    fun createMainView(context: Context): android.view.View {
        val view = EtchedGeckoView(context)
        bindView(view)
        return view
    }

    fun createPopupView(context: Context): android.view.View {
        val view = GeckoView(context)
        bindPopupView(view)
        return view
    }

    fun clearPopupView() {
        bindPopupView(null)
    }

    fun createPeekView(context: Context): android.view.View {
        val view = GeckoView(context)
        peekGeckoView = view
        val current = peekSession
        if (current != null && view.session !== current) {
            view.releaseSession()
            view.setSession(current)
        }
        return view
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
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(s: GeckoSession, pageUrl: String) {
                _peekState.value = _peekState.value.copy(url = pageUrl, isLoading = true, progress = 10)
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
        peekSession?.close()
        peekSession = null
        _peekState.value = TabRuntimeState(tabId = "peek")
    }

    private fun bindView(view: GeckoView) {
        // GeckoView(context) already defaults to SurfaceView with its SurfaceHolder.Callback
        // registered. Never call setViewBackend(BACKEND_SURFACE_VIEW) here: in GeckoView 162,
        // SurfaceViewWrapper.useSurfaceView() creates a new MagnifiableSurfaceView without
        // re-adding mListenerWrapper to its SurfaceHolder, leaving the SurfaceView black.
        geckoView = view
        val current = activeSession?.session
        if (current != null && view.session !== current) {
            view.releaseSession()
            view.setSession(current)
        }
    }

    private fun bindPopupView(view: GeckoView?) {
        if (view != null) {
            popupGeckoView = view
            val pending = pendingPopupSession
            if (pending != null && view.session !== pending) {
                view.releaseSession()
                view.setSession(pending)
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
                .queryParameterStrippingEnabled(true)
                .queryParameterStrippingPrivateBrowsingEnabled(true)
                .cookiePurging(true)
                .build()

            val rtSettings = GeckoRuntimeSettings.Builder()
                .consoleOutput(isDebug)
                .remoteDebuggingEnabled(isDebug)
                .aboutConfigEnabled(false)
                .globalPrivacyControlEnabled(true)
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
            extensionsManager.attachRuntime(created)
            onReady()
            val installedBuiltIns = AtomicBoolean(false)
            val triggerLazyBuiltIns = {
                if (installedBuiltIns.compareAndSet(false, true)) {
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

    override fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
    ): EngineTabSession {
        activeListener = listener
        val rt = checkNotNull(runtime) { "GeckoEngine.start() must run before createSession()" }
        return GeckoSessionWrapper(
            tabId = tabId,
            isPrivate = isPrivate,
            suspendMediaWhenInactive = !backgroundAudioEnabled,
            useTrackingProtection = currentTrackingProtectionLevel != TrackingProtectionLevel.OFF,
            isBackgroundAudioEnabled = { backgroundAudioEnabled },
            shouldKeepPipPlayback = { inPictureInPicture || pictureInPicturePlaybackExpected },
            runtime = rt,
            listener = listener,
            promptQueue = promptQueue,
            autofillViewProvider = { geckoView },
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
                    onActiveScrollChanged?.invoke(sx, sy)
                }
            },
            onAmoXpiRequested = { xpiUri ->
                extensionsManager.installFromUrl(xpiUri) { }
            },
            onMediaEvent = { session, updater ->
                activeMediaSession = session
                val prev = _mediaState.value
                val base = if (prev != null && prev.tabId == tabId) prev else MediaPlaybackState(tabId = tabId)
                _mediaState.value = updater(base)
            },
            onMediaDeactivated = { session ->
                if (activeMediaSession === session) {
                    activeMediaSession = null
                    _mediaState.value = null
                }
            },
            onFullscreenChanged = { full ->
                _isFullscreen.value = full
            },
            onTabClosed = { wrapper ->
                liveSessions.remove(wrapper)
                if (_mediaState.value?.tabId == tabId) {
                    activeMediaSession = null
                    _mediaState.value = null
                }
            },
            permissionHandler = { origin, types, onDecision ->
                val host = UrlParser.displayHost(origin).ifBlank { origin }
                val cached = types.mapNotNull { t -> lookupSavedPermission(host, t)?.let { t to it } }
                if (cached.size == types.size) {
                    val granted = cached.all { it.second }
                    recordPermissionRadar(host, types, granted)
                    onDecision(granted)
                } else {
                    _pendingPermPrompt.value = SitePermissionPrompt(host, types) { allow ->
                        _pendingPermPrompt.value = null
                        types.forEach { t -> sitePermissions.setPermission(host, t, allow) }
                        recordPermissionRadar(host, types, allow)
                        onDecision(allow)
                    }
                }
            },
        ).also { liveSessions.add(it) }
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
        runCatching { shieldPort?.postMessage(JSONObject().put("type", "reader")) }
    }

    private fun findPipOwnerWrapper(): GeckoSessionWrapper? {
        val targetId = pipOwnerTabId ?: _mediaState.value?.tabId ?: activeSession?.tabId
        return liveSessions.firstOrNull { it.tabId == targetId } ?: activeSession
    }

    private fun reconcileKeepMediaActive() {
        val playingTabId = if (backgroundAudioEnabled && _mediaState.value?.isPlaying == true) {
            _mediaState.value?.tabId
        } else {
            null
        }
        val pipKeepTabId = if (inPictureInPicture || pictureInPicturePlaybackExpected) {
            pipOwnerTabId ?: _mediaState.value?.tabId
        } else {
            null
        }
        liveSessions.forEach { wrapper ->
            wrapper.session.settings.suspendMediaWhenInactive = !backgroundAudioEnabled
            val keep = wrapper.tabId == playingTabId || wrapper.tabId == pipKeepTabId
            wrapper.setKeepMediaActive(keep)
        }
    }

    fun prepareForPictureInPicture(mediaTabId: String?, expectPlayback: Boolean) {
        val targetId = mediaTabId?.takeIf { it.isNotBlank() } ?: _mediaState.value?.tabId ?: activeSession?.tabId
        pipOwnerTabId = targetId
        pictureInPicturePlaybackExpected = expectPlayback
        val wrapper = findPipOwnerWrapper() ?: return
        wrapper.setKeepMediaActive(true)
        wrapper.session.setActive(true)
        sendPipVideoIsolation(true)
    }

    fun onPictureInPictureModeChanged(inPip: Boolean) {
        inPictureInPicture = inPip
        val wrapper = findPipOwnerWrapper()
        if (inPip) {
            wrapper?.setKeepMediaActive(true)
            wrapper?.session?.setActive(true)
            val gecko = wrapper?.session
            if (gecko != null && _isFullscreen.value) {
                if (pipCompositorSession !== gecko) {
                    pipCompositorSession?.compositorController?.onPipModeChanged(false)
                    gecko.compositorController.onPipModeChanged(true)
                    pipCompositorSession = gecko
                }
            } else {
                pipCompositorSession?.compositorController?.onPipModeChanged(false)
                pipCompositorSession = null
            }
            geckoView?.post { geckoView?.requestLayout() }
            sendPipVideoIsolation(true)
            if (pictureInPicturePlaybackExpected) {
                resumePictureInPicturePlayback()
            }
        } else {
            pipCompositorSession?.compositorController?.onPipModeChanged(false)
            pipCompositorSession = null
            sendPipVideoIsolation(false)
            geckoView?.post { geckoView?.requestLayout() }
            pipPlayRetryGeneration++
        }
    }

    fun completePictureInPictureReturn(resumeIfExpected: Boolean = !wasBackgrounded) {
        sendPipVideoIsolation(false)
        if (pictureInPicturePlaybackExpected && resumeIfExpected) {
            activeMediaSession?.play()
        }
        pictureInPicturePlaybackExpected = false
        pipOwnerTabId = null
        pipPlayRetryGeneration++
        reconcileKeepMediaActive()
    }

    fun cancelPictureInPictureTransition() {
        sendPipVideoIsolation(false)
        inPictureInPicture = false
        pictureInPicturePlaybackExpected = false
        pipOwnerTabId = null
        pipPlayRetryGeneration++
        pipCompositorSession?.compositorController?.onPipModeChanged(false)
        pipCompositorSession = null
        reconcileKeepMediaActive()
    }

    private fun sendPipVideoIsolation(expected: Boolean) {
        runCatching {
            mediaPort?.postMessage(
                JSONObject().put("type", "pip_video").put("expected", expected),
            )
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
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            if (obj.optString("type") == "pip_video_meta") {
                                val w = obj.optInt("videoWidth", 0)
                                val h = obj.optInt("videoHeight", 0)
                                if (w > 0 && h > 0) {
                                    val cur = _mediaState.value ?: return
                                    _mediaState.value = cur.copy(
                                        hasVideo = true,
                                        videoWidth = w,
                                        videoHeight = h,
                                    )
                                }
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (mediaPort === p) mediaPort = null
                        }
                    })
                    if (inPictureInPicture || pictureInPicturePlaybackExpected) {
                        sendPipVideoIsolation(true)
                    }
                }
            },
            "etched_media",
        )
    }

    fun exitFullscreen() {
        activeSession?.session?.exitFullScreen()
    }

    private fun resumePictureInPicturePlayback() {
        if (!pictureInPicturePlaybackExpected) return
        activeMediaSession?.play()
        val gen = ++pipPlayRetryGeneration
        pipPlayRetryDelaysMs.forEach { delayMs ->
            mainHandler.postDelayed(
                {
                    if (
                        gen == pipPlayRetryGeneration &&
                        inPictureInPicture &&
                        pictureInPicturePlaybackExpected
                    ) {
                        findPipOwnerWrapper()?.let {
                            it.setKeepMediaActive(true)
                            it.session.setActive(true)
                        }
                        if (_mediaState.value?.isPlaying != true) {
                            activeMediaSession?.play()
                        }
                    }
                },
                delayMs,
            )
        }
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
                            if (obj.optString("type") == "blocked") {
                                val url = obj.optString("url")
                                val host = obj.optString("host").ifBlank { UrlParser.displayHost(url) }
                                val rule = obj.optString("rule")
                                val cat = when (obj.optString("category")) {
                                    "AD" -> BlockedRequestCategory.AD
                                    "CUSTOM" -> BlockedRequestCategory.CUSTOM_RULE
                                    else -> BlockedRequestCategory.TRACKER
                                }
                                val tabId = activeSession?.tabId ?: return
                                recordBlockedEvent(
                                    tabId,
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
                }
            },
            "etched_shield",
        )
    }

    override fun attachSession(session: EngineTabSession?) {
        val wrapper = session as? GeckoSessionWrapper
        activeSession = wrapper
        val view = geckoView ?: return
        val gecko = wrapper?.session
        if (gecko == null) {
            view.releaseSession()
            return
        }
        if (view.session !== gecko) {
            view.releaseSession()
            view.setSession(gecko)
        }
    }

    override fun detachSession(): EngineTabSession? {
        activeSession = null
        geckoView?.releaseSession()
        return null
    }

    override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {
        val rt = runtime ?: return
        val gecko = (session as? GeckoSessionWrapper)?.session ?: return
        rt.webExtensionController.setTabActive(gecko, active)
    }

    fun onActivityStop() {
        wasBackgrounded = true
        val mediaPlaying = _mediaState.value?.isPlaying == true || pictureInPicturePlaybackExpected
        if ((backgroundAudioEnabled || inPictureInPicture || pictureInPicturePlaybackExpected) && mediaPlaying) {
            // Keep activeSession active so Gecko does not fire visibilitychange and pause audio
            return
        }
        activeSession?.setActive(false)
        if (!backgroundAudioEnabled && _mediaState.value?.isPlaying == true) {
            activeMediaSession?.pause()
        }
    }

    fun onActivityResume() {
        if (!wasBackgrounded) return
        wasBackgrounded = false
        if (inPictureInPicture) return
        val view = geckoView ?: return
        val wrapper = activeSession ?: return
        val resumeMedia = backgroundAudioEnabled && _mediaState.value?.isPlaying == true
        view.post {
            wrapper.ensureOpen()
            if (resumeMedia) wrapper.setKeepMediaActive(true)
            view.releaseSession()
            view.setSession(wrapper.session)
            wrapper.setActive(true)
            wrapper.session.setFocused(true)
            view.invalidate()
            view.requestLayout()
            if (resumeMedia && _mediaState.value?.isPlaying != true) {
                activeMediaSession?.play()
            }
        }
    }

    companion object {
        @Volatile
        private var sharedRuntime: GeckoRuntime? = null
    }
}

private class GeckoSessionWrapper(
    override val tabId: String,
    private val isPrivate: Boolean,
    suspendMediaWhenInactive: Boolean = false,
    useTrackingProtection: Boolean = true,
    private val isBackgroundAudioEnabled: () -> Boolean = { true },
    private val shouldKeepPipPlayback: () -> Boolean = { false },
    private val runtime: GeckoRuntime,
    private val listener: EngineSessionListener,
    private val promptQueue: WebPromptQueue,
    private val autofillViewProvider: () -> GeckoView? = { null },
    private val onContentBlockedCallback: (String, BlockedRequestEvent) -> Unit = { _, _ -> },
    private val onPageHostChanged: (String, String) -> Unit = { _, _ -> },
    private val onScrollChangedCallback: (String, Int, Int) -> Unit = { _, _, _ -> },
    private val onAmoXpiRequested: (String) -> Unit = {},
    private val onMediaEvent: (MediaSession, (MediaPlaybackState) -> MediaPlaybackState) -> Unit = { _, _ -> },
    private val onMediaDeactivated: (MediaSession) -> Unit = {},
    private val onFullscreenChanged: (Boolean) -> Unit = {},
    private val onTabClosed: (GeckoSessionWrapper) -> Unit = {},
    private val permissionHandler: (String, List<SitePermissionType>, (Boolean) -> Unit) -> Unit = { _, _, cb -> cb(false) },
) : EngineTabSession {

    val session: GeckoSession
    private var lastUrl: String = "about:blank"
    private var lastReportedHost: String = ""
    private var lastSerializedState: String? = null
    private var isClosed = false

    var currentScrollY: Int = 0
        private set

    val currentHost: String
        get() = UrlParser.displayHost(lastUrl).lowercase().removePrefix("www.")

    init {
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .suspendMediaWhenInactive(suspendMediaWhenInactive)
            .useTrackingProtection(useTrackingProtection)
            .build()
        session = GeckoSession(settings)
        wireDelegates()
        session.open(runtime)
    }

    private fun wireDelegates() {
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                lastUrl = url
                val newHost = UrlParser.displayHost(url).lowercase().removePrefix("www.")
                if (newHost.isNotEmpty() && newHost != lastReportedHost) {
                    lastReportedHost = newHost
                    onPageHostChanged(tabId, newHost)
                }
                listener.onStateChanged(tabId) {
                    it.copy(url = url, isLoading = true, progress = 5, errorMessage = null)
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                listener.onStateChanged(tabId) {
                    it.copy(isLoading = false, progress = if (success) 100 else 0)
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                listener.onStateChanged(tabId) {
                    it.copy(progress = progress, isLoading = progress in 1..99)
                }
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
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.takeIf { it.isNotBlank() } ?: UrlParser.displayHost(lastUrl)
                listener.onStateChanged(tabId) { it.copy(title = clean) }
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                listener.onFirstContentfulPaint(tabId)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                onFullscreenChanged(fullScreen)
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val fileName = response.uri.substringAfterLast('/').ifBlank { "download" }
                listener.onDownloadRequested(response.uri, fileName, 0L)
            }

            override fun onCrash(session: GeckoSession) {
                promptQueue.cancelForTab(tabId)
                recoverFromKillOrCrash()
            }

            override fun onKill(session: GeckoSession) {
                promptQueue.cancelForTab(tabId)
                recoverFromKillOrCrash()
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val uri = element.linkUri?.takeIf { it.isNotBlank() } ?: return
                listener.onLinkLongPress(
                    LinkPeekRequest(
                        url = uri,
                        title = element.title,
                        linkText = element.linkText,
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
                prompt.setDelegate(
                    object : GeckoSession.PromptDelegate.PromptInstanceDelegate {
                        override fun onPromptDismiss(p: GeckoSession.PromptDelegate.BasePrompt) {
                            promptQueue.dismissByEngine(promptId)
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
                        if (!prompt.isComplete) {
                            result.complete(mapOutcome(outcome))
                        }
                    },
                )
                return result
            }

            private fun safeDefaultDismiss(
                name: String,
                prompt: GeckoSession.PromptDelegate.BasePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                Log.d("EtchedPrompt", "Safe-default dismiss for $name on tab $tabId")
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
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                enqueuePrompt(prompt, WebPromptKind.Popup(prompt.targetUri.orEmpty())) { outcome ->
                    when (outcome) {
                        is WebPromptOutcome.Allow ->
                            prompt.confirm(if (outcome.allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        else -> prompt.dismiss()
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
                if (cleanUrl != lastUrl) {
                    promptQueue.cancelForTab(tabId)
                }
                lastUrl = cleanUrl
                listener.onStateChanged(tabId) { it.copy(url = cleanUrl) }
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
                val allowed = UrlParser.isSafeNavigationUrl(request.uri, request.hasUserGesture)
                return GeckoResult.fromValue(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession> {
                listener.onOpenNewTab(uri, isPrivate)
                return GeckoResult.fromValue(null)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String> {
                val msg = "Unable to load ${UrlParser.displayHost(uri ?: "")} (code ${error.code})"
                listener.onStateChanged(tabId) { it.copy(isLoading = false, errorMessage = msg) }
                val html = """
                    <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                    <style>body{font-family:sans-serif;background:#16151a;color:#f3eff4;padding:32px;text-align:center}
                    h2{margin-top:48px;font-size:20px}p{opacity:.78;font-size:14px}
                    button{margin-top:18px;padding:12px 24px;border:none;border-radius:24px;background:#efb8c8;color:#492532;font-weight:600;font-size:14px}</style></head>
                    <body><h2>Page didn't load</h2><p id="s">$msg</p>
                    <button onclick="location.reload()">Try again</button>
                    <script>if(!navigator.onLine){document.getElementById('s').textContent="You appear to be offline. "+document.getElementById('s').textContent;}</script>
                    </body></html>
                """.trimIndent()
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
                onMediaEvent(mediaSession) {
                    it.copy(
                        tabId = tabId,
                        isActive = true,
                        title = it.title.ifBlank { UrlParser.displayHost(lastUrl).ifBlank { "Playing media" } },
                    )
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                meta: MediaSession.Metadata,
            ) {
                onMediaEvent(mediaSession) {
                    it.copy(
                        tabId = tabId,
                        isActive = true,
                        title = meta.title?.takeIf { t -> t.isNotBlank() } ?: it.title,
                        artist = meta.artist.orEmpty(),
                        album = meta.album.orEmpty(),
                    )
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                setKeepMediaActive(isBackgroundAudioEnabled() || shouldKeepPipPlayback())
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = true) }
                onMediaEvent(mediaSession) {
                    it.copy(
                        tabId = tabId,
                        isActive = true,
                        isPlaying = true,
                        title = it.title.ifBlank { UrlParser.displayHost(lastUrl).ifBlank { "Playing media" } },
                    )
                }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                if (shouldKeepPipPlayback()) {
                    setKeepMediaActive(true)
                    session.setActive(true)
                } else {
                    setKeepMediaActive(false)
                }
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                onMediaEvent(mediaSession) { it.copy(isPlaying = false) }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                setKeepMediaActive(false)
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                onMediaDeactivated(mediaSession)
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                setKeepMediaActive(false)
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
                onMediaDeactivated(mediaSession)
            }

            override fun onFullscreen(
                session: GeckoSession,
                mediaSession: MediaSession,
                enabled: Boolean,
                meta: MediaSession.ElementMetadata?,
            ) {
                onFullscreenChanged(enabled)
                val hasVid = (meta?.videoTrackCount ?: 0) > 0 || (meta?.width ?: 0L) > 0L
                val w = (meta?.width ?: 0L).toInt().coerceAtLeast(0)
                val h = (meta?.height ?: 0L).toInt().coerceAtLeast(0)
                onMediaEvent(mediaSession) {
                    it.copy(
                        isFullscreen = enabled,
                        hasVideo = it.hasVideo || hasVid,
                        videoWidth = if (w > 0) w else it.videoWidth,
                        videoHeight = if (h > 0) h else it.videoHeight,
                    )
                }
            }
        }

        session.autofillDelegate = object : Autofill.Delegate {
            override fun onSessionStart(session: GeckoSession) {
                val view = autofillViewProvider() ?: return
                view.context.getSystemService(AutofillManager::class.java)?.requestAutofill(view)
            }

            override fun onSessionCommit(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
                val view = autofillViewProvider() ?: return
                view.context.getSystemService(AutofillManager::class.java)?.commit()
            }

            override fun onSessionCancel(session: GeckoSession) {
                val view = autofillViewProvider() ?: return
                view.context.getSystemService(AutofillManager::class.java)?.cancel()
            }

            override fun onNodeFocus(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
                val view = autofillViewProvider() ?: return
                val bounds = android.graphics.Rect(0, 0, view.width, view.height)
                view.context.getSystemService(AutofillManager::class.java)?.notifyViewEntered(view, data.id, bounds)
            }

            override fun onNodeBlur(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
                val view = autofillViewProvider() ?: return
                view.context.getSystemService(AutofillManager::class.java)?.notifyViewExited(view, data.id)
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int> {
                val type = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> SitePermissionType.LOCATION
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> SitePermissionType.NOTIFICATIONS
                    else -> return GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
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
        if (saved != null) session.restoreState(saved) else session.loadUri(lastUrl)
    }

    override fun load(url: String) {
        lastUrl = url
        session.loadUri(url)
    }

    override fun restoreState(serializedState: String) {
        lastSerializedState = serializedState
        val state = GeckoSession.SessionState.fromString(serializedState)
        if (state != null) {
            session.restoreState(state)
        } else {
            session.loadUri(lastUrl)
        }
    }

    override fun goBack() = session.goBack()

    override fun goForward() = session.goForward()

    override fun reload() = session.reload()

    override fun stop() = session.stop()

    override fun setActive(active: Boolean) {
        session.setActive(active)
    }

    override fun setDesktopMode(enabled: Boolean) {
        session.settings.userAgentMode =
            if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        listener.onStateChanged(tabId) { it.copy(desktopMode = enabled) }
        session.reload()
    }

    override fun findInPage(query: String, forward: Boolean) {
        if (query.isBlank()) {
            clearFind()
            return
        }
        val flags = if (forward) 0 else GeckoSession.FINDER_FIND_BACKWARDS
        session.finder.find(query, flags).accept(
            { res ->
                listener.onStateChanged(tabId) {
                    it.copy(findCurrent = res?.current ?: 0, findTotal = res?.total ?: 0)
                }
            },
            {
                listener.onStateChanged(tabId) { it.copy(findCurrent = 0, findTotal = 0) }
            },
        )
    }

    override fun clearFind() {
        session.finder.clear()
        listener.onStateChanged(tabId) { it.copy(findCurrent = 0, findTotal = 0) }
    }

    fun setKeepMediaActive(keep: Boolean) {
        val deferred = runCatching { session.sessionPictureInPicture.setKeepActive(keep) }.getOrDefault(false)
        if (!keep && deferred) {
            session.setActive(false)
        }
    }

    override fun close() {
        isClosed = true
        promptQueue.cancelForTab(tabId)
        runCatching { session.sessionPictureInPicture.setKeepActive(false) }
        onTabClosed(this)
        session.close()
    }
}
