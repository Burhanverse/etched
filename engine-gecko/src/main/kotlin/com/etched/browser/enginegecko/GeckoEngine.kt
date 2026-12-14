// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import android.graphics.Bitmap
import android.os.Trace
import android.util.Base64
import android.view.autofill.AutofillManager
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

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
    )

    private var activeListener: EngineSessionListener? = null

    override val isStarted: Boolean
        get() = runtime != null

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
            val rt = runtime ?: return
            val etp = when (level) {
                TrackingProtectionLevel.OFF -> ContentBlocking.EtpLevel.NONE
                TrackingProtectionLevel.STANDARD -> ContentBlocking.EtpLevel.DEFAULT
                TrackingProtectionLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
            }
            rt.settings.contentBlocking.setEnhancedTrackingProtectionLevel(etp)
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
    }

    fun createMainView(context: Context): android.view.View {
        val view = GeckoView(context)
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

    private fun bindView(view: GeckoView) {
        // Use SurfaceView for direct SurfaceFlinger composition and smooth native scrolling;
        // overlays use off-thread 1/4-scale capturePixels() + GPU RenderEffect blur.
        view.setViewBackend(GeckoView.BACKEND_SURFACE_VIEW)
        geckoView = view
        val current = activeSession?.session
        if (current != null && view.session !== current) {
            view.releaseSession()
            view.setSession(current)
        }
    }

    private fun bindPopupView(view: GeckoView?) {
        if (view != null) {
            view.setViewBackend(GeckoView.BACKEND_SURFACE_VIEW)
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

            val created = GeckoRuntime.create(appContext, rtSettings)
            runtime = created
            extensionsManager.attachRuntime(created)
            onReady()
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
        return GeckoSessionWrapper(tabId, isPrivate, rt, listener, autofillViewProvider = { geckoView })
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
        activeSession?.setActive(false)
    }

    fun onActivityResume() {
        if (!wasBackgrounded) return
        wasBackgrounded = false
        val view = geckoView ?: return
        val wrapper = activeSession ?: return
        view.post {
            wrapper.ensureOpen()
            view.releaseSession()
            view.setSession(wrapper.session)
            wrapper.setActive(true)
            wrapper.session.setFocused(true)
            view.invalidate()
            view.requestLayout()
        }
    }
}

private class GeckoSessionWrapper(
    override val tabId: String,
    private val isPrivate: Boolean,
    private val runtime: GeckoRuntime,
    private val listener: EngineSessionListener,
    private val autofillViewProvider: () -> GeckoView? = { null },
) : EngineTabSession {

    val session: GeckoSession
    private var lastUrl: String = "about:blank"
    private var lastSerializedState: String? = null
    private var isClosed = false

    init {
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .suspendMediaWhenInactive(true)
            .useTrackingProtection(true)
            .build()
        session = GeckoSession(settings)
        wireDelegates()
        session.open(runtime)
    }

    private fun wireDelegates() {
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                lastUrl = url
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

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val fileName = response.uri.substringAfterLast('/').ifBlank { "download" }
                listener.onDownloadRequested(response.uri, fileName, 0L)
            }

            override fun onCrash(session: GeckoSession) {
                recoverFromKillOrCrash()
            }

            override fun onKill(session: GeckoSession) {
                recoverFromKillOrCrash()
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                val cleanUrl = url ?: return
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

        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = true) }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                listener.onStateChanged(tabId) { it.copy(isMediaPlaying = false) }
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

    override fun close() {
        isClosed = true
        session.close()
    }
}
