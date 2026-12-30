// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.WebAppIconFetcher
import com.etched.browser.browser.WebAppManifestValidator
import com.etched.browser.browser.WebAppShortcuts
import com.etched.browser.browser.download.DownloadHub
import com.etched.browser.coreui.screens.WebAppShellContent
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.engineapi.BottomBarReport
import com.etched.browser.engineapi.DomThemeReport
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.PageColorSource
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TabThemeSource
import com.etched.browser.engineapi.UrlClassification
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppOrientation
import com.etched.browser.engineapi.WebAppRecord
import java.util.UUID

/**
 * Standalone window for installed web apps.
 *
 * Security invariants:
 * - Unexported (`android:exported="false"`); invoked via `MainActivity` trampoline.
 * - Resolves strictly by stored `app_id` from `HistoryBookmarkDb` (never trusts intent URL/title/colour extras).
 * - Shares the single process-wide `GeckoRuntime` via `GeckoEngine` using the installing profile's `contextId`.
 */
class WebAppActivity : ComponentActivity() {
    private val appContainer by lazy { (application as EtchedApp).container }
    private val placesDb by lazy { appContainer.placesDb }
    private val settingsStore by lazy { appContainer.settingsStore }
    private val profileLockController by lazy { appContainer.profileLockController }
    private val profileBiometricBridge = ProfileBiometricBridge()
    private var staleAuthResetRunnable: Runnable? = null
    private val engine by lazy { appContainer.engine }
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appRecord by mutableStateOf<WebAppRecord?>(null)
    private var targetProfileName by mutableStateOf("Profile")
    private var appNotFound by mutableStateOf(false)
    private var appIconBitmap by mutableStateOf<Bitmap?>(null)
    private var showSplash by mutableStateOf(true)
    private var sessionStarted = false
    private var runtimeState by mutableStateOf(TabRuntimeState(tabId = "webapp"))
    private var liveThemeColorArgb by mutableStateOf<Int?>(null)
    private var pendingExternalUri by mutableStateOf<String?>(null)
    private var pendingOutsideUrl by mutableStateOf<String?>(null)
    private var pendingOutsideIsSignIn by mutableStateOf(false)
    private var pendingOutsideHost by mutableStateOf<String?>(null)
    private var session: EngineTabSession? = null
    private var standaloneGeckoView: android.view.View? = null
    private var sessionTabId: String = "webapp"
    private var lastLoadedUrl: String? = null
    private var dismissSplashRunnable: Runnable? = null
    private var profileContextId: String = "default"
    private var securityPromptActive = false
    private var wasBackgrounded = false

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (com.etched.browser.engineapi.WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = securityPromptActive,
                flags = ev.flags,
                sdkInt = Build.VERSION.SDK_INT,
            )
        ) {
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true
        // Start secured until we verify the owning profile is unlocked (zero Recents/preview flash).
        applyWindowSecure(true)

        val appId = savedInstanceState?.getString(WebAppShortcuts.EXTRA_WEB_APP_ID)
            ?: SafeIntentAccess.getStringExtra(intent, WebAppShortcuts.EXTRA_WEB_APP_ID)
        val cleanId = appId?.trim().orEmpty()
        if (cleanId.isEmpty()) {
            appNotFound = true
            renderContent()
            return
        }

        WebAuthnController(this, engine) {
            if (runtimeState.isFullscreen) {
                session?.exitFullScreen()
            }
        }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (runtimeState.isFullscreen) {
                        session?.exitFullScreen()
                        return
                    }
                    if (runtimeState.canGoBack) {
                        session?.goBack()
                    } else {
                        finish()
                    }
                }
            },
        )
        renderContent()

        val splashTimer = Runnable { showSplash = false }
        dismissSplashRunnable = splashTimer
        mainHandler.postDelayed(splashTimer, 3_500L)

        val restoredSavedUrl = savedInstanceState?.getString(KEY_LAST_URL)
        BgExecutors.io.execute {
            val record = placesDb.getWebAppById(cleanId)
            val profile = record?.let { placesDb.getProfile(it.profileId) }
            if (record == null || profile == null) {
                runOnUiThread {
                    if (!isDestroyed && !isFinishing) {
                        appNotFound = true
                        showSplash = false
                    }
                }
                return@execute
            }
            placesDb.touchWebAppLaunched(record.id)
            val icon = WebAppIconFetcher.loadSavedIcon(record.iconPath)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                appRecord = record
                targetProfileName = profile.name
                profileContextId = profile.contextId
                sessionTabId = "webapp_${record.id}"
                liveThemeColorArgb = record.themeColorArgb
                lastLoadedUrl = restoredSavedUrl
                    ?.takeIf { WebAppManifestValidator.isInScope(it, record) }
                    ?: record.startUrl
                applyOrientation(record.orientation)
                applyTaskDescription(record, icon)
                applySystemBars(liveThemeColorArgb, record.display == WebAppDisplayMode.FULLSCREEN)
                if (icon != null) appIconBitmap = icon

                val locked = profileLockController.state.value.isLocked(record.profileId)
                applyWindowSecure(locked)
                if (locked) {
                    showSplash = false
                } else {
                    startWebAppSessionIfNeeded(record)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        appRecord?.let { outState.putString(WebAppShortcuts.EXTRA_WEB_APP_ID, it.id) }
        val url = runtimeState.url
        if (url.startsWith("http", ignoreCase = true)) {
            outState.putString(KEY_LAST_URL, url)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedId = SafeIntentAccess.getStringExtra(intent, WebAppShortcuts.EXTRA_WEB_APP_ID)?.trim().orEmpty()
        val current = appRecord ?: return
        if (requestedId == current.id) {
            BgExecutors.io.execute { placesDb.touchWebAppLaunched(current.id) }
        }
    }

    private fun applyWindowSecure(secure: Boolean) {
        if (secure) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!secure)
        }
    }

    private fun startWebAppSessionIfNeeded(record: WebAppRecord) {
        if (sessionStarted) return
        sessionStarted = true
        engine.start {
            if (isDestroyed || isFinishing) return@start
            if (profileLockController.state.value.isLocked(record.profileId)) {
                sessionStarted = false
                return@start
            }
            engine.sitePermissions.setActiveContext(profileContextId)
            val created = engine.createSession(
                tabId = sessionTabId,
                isPrivate = false,
                listener = sessionListener,
                contextId = profileContextId,
            )
            session = created
            standaloneGeckoView?.let { gv -> engine.bindStandaloneSession(gv, created) }
            created.setActive(true)
            created.load(lastLoadedUrl ?: record.startUrl)
        }
    }

    private fun unlockWebAppProfile() {
        val record = appRecord ?: return
        if (!profileBiometricBridge.isAvailable(this)) {
            profileLockController.reportDeviceLockUnavailable()
            return
        }
        profileLockController.onCancelUnlockPrompt = {
            runOnUiThread { profileBiometricBridge.cancelPagePrompt() }
        }
        val gen = profileLockController.beginAuth() ?: return
        profileBiometricBridge.authenticate(
            activity = this,
            title = "Unlock $targetProfileName",
            isPagePrompt = true,
        ) { ok, errorMessage ->
            staleAuthResetRunnable?.let(mainHandler::removeCallbacks)
            staleAuthResetRunnable = null
            if (profileLockController.finishUnlock(record.profileId, gen, ok, errorMessage)) {
                applyWindowSecure(false)
                startWebAppSessionIfNeeded(record)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        staleAuthResetRunnable?.let(mainHandler::removeCallbacks)
        staleAuthResetRunnable = null
        if (hasFocus && profileLockController.state.value.authenticating) {
            val genAtFocus = profileLockController.state.value.lockGeneration
            val r = Runnable {
                staleAuthResetRunnable = null
                profileLockController.cancelStaleAuth(genAtFocus)
            }
            staleAuthResetRunnable = r
            mainHandler.postDelayed(r, 250L)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            wasBackgrounded = true
            profileLockController.lockAll(left = true, preserveActiveUnlock = true)
            if (appRecord?.profileId?.let { it in settingsStore.state.value.lockedProfileIds } == true) {
                applyWindowSecure(true)
            }
            session?.setActive(false)
        }
    }

    override fun onResume() {
        super.onResume()
        val rec = appRecord
        if (rec != null && profileLockController.state.value.isLocked(rec.profileId)) {
            applyWindowSecure(true)
            return
        }
        applyWindowSecure(false)
        engine.sitePermissions.setActiveContext(profileContextId)
        val activeSession = session
        if (wasBackgrounded && activeSession != null) {
            wasBackgrounded = false
            mainHandler.post {
                if (isDestroyed || isFinishing || wasBackgrounded) return@post
                standaloneGeckoView?.let { gv -> engine.bindStandaloneSession(gv, activeSession) }
                activeSession.setActive(true)
            }
        }
    }

    override fun onDestroy() {
        securityPromptActive = false
        profileLockController.onCancelUnlockPrompt = null
        staleAuthResetRunnable?.let(mainHandler::removeCallbacks)
        staleAuthResetRunnable = null
        profileBiometricBridge.cancelPagePrompt()
        dismissSplashRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissSplashRunnable = null
        mainHandler.removeCallbacksAndMessages(null)
        engine.cancelPromptsForTab(sessionTabId)
        standaloneGeckoView?.let { gv -> engine.releaseStandaloneView(gv) }
        standaloneGeckoView = null
        session?.close()
        session = null
        super.onDestroy()
    }

    private fun currentSearchEngine(): SearchEngine {
        val s = settingsStore.state.value
        return SearchEngine.resolve(
            s.searchEngineId,
            s.customSearchName,
            s.customSearchUrlTemplate,
            s.customSuggestUrlTemplate,
        )
    }

    private val sessionListener = object : EngineSessionListener {
        override fun onStateChanged(tabId: String, updater: (TabRuntimeState) -> TabRuntimeState) {
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                val next = updater(runtimeState)
                val wasFs = runtimeState.isFullscreen
                runtimeState = next
                if (next.isFullscreen != wasFs) {
                    applySystemBars(
                        liveThemeColorArgb,
                        next.isFullscreen || appRecord?.display == WebAppDisplayMode.FULLSCREEN,
                    )
                }
            }
        }

        override fun onSessionStateSerialized(tabId: String, serializedState: String) {}

        override fun onFirstContentfulPaint(tabId: String) {
            mainHandler.post {
                if (!isDestroyed && !isFinishing) showSplash = false
            }
        }

        override fun shouldAllowTopLevelNavigation(tabId: String, url: String, isRedirect: Boolean): Boolean {
            val rec = appRecord ?: return true
            if (!rec.isSiteShortcut) return true
            if (url == "about:blank" || !url.startsWith("http", ignoreCase = true)) return true
            if (com.etched.browser.browser.SiteShortcutDomainPolicy.isUrlAllowed(url, rec.allowedDomains, rec.allowSubdomains)) {
                return true
            }
            val host = com.etched.browser.browser.SiteShortcutDomainPolicy.canonicalHost(url)
                ?: UrlParser.displayHost(url)
            val signIn = com.etched.browser.browser.SiteShortcutDomainPolicy.isLikelySignInRedirect(url)
            mainHandler.post {
                pendingOutsideUrl = url
                pendingOutsideHost = host
                pendingOutsideIsSignIn = signIn
            }
            return false
        }

        override fun onOpenNewTab(url: String, isPrivate: Boolean) {
            when (val cls = UrlParser.classify(url, currentSearchEngine())) {
                is UrlClassification.ExternalIntent -> mainHandler.post { pendingExternalUri = cls.uri }
                is UrlClassification.Url -> {
                    val rec = appRecord
                    if (rec != null && rec.isSiteShortcut &&
                        !com.etched.browser.browser.SiteShortcutDomainPolicy.isUrlAllowed(cls.url, rec.allowedDomains, rec.allowSubdomains)
                    ) {
                        val host = com.etched.browser.browser.SiteShortcutDomainPolicy.canonicalHost(cls.url)
                            ?: UrlParser.displayHost(cls.url)
                        val signIn = com.etched.browser.browser.SiteShortcutDomainPolicy.isLikelySignInRedirect(cls.url)
                        mainHandler.post {
                            pendingOutsideUrl = cls.url
                            pendingOutsideHost = host
                            pendingOutsideIsSignIn = signIn
                        }
                    } else {
                        mainHandler.post { session?.load(cls.url) }
                    }
                }
                else -> Unit
            }
        }

        override fun onDownloadRequested(url: String, fileName: String, totalBytes: Long) {
            onExternalDownload(
                ExternalDownloadRequest(
                    requestId = UUID.randomUUID().toString(),
                    tabId = sessionTabId,
                    url = url,
                    filename = fileName,
                    totalBytes = totalBytes,
                    isPrivate = false,
                ),
            )
        }

        override fun onExternalDownload(request: ExternalDownloadRequest) {
            val mgr = DownloadHub.manager
            if (mgr != null) {
                mgr.handleExternal(request)
            } else if (request.url.startsWith("http", ignoreCase = true)) {
                mainHandler.post { openInBrowser(request.url) }
            }
        }

        override fun onTabThemeColor(tabId: String, argb: Int, source: TabThemeSource) {
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                liveThemeColorArgb = argb
                applySystemBars(
                    argb,
                    runtimeState.isFullscreen || appRecord?.display == WebAppDisplayMode.FULLSCREEN,
                )
            }
        }

        override fun onTabPageColor(tabId: String, argb: Int, source: PageColorSource) {}
        override fun onDomThemeExtracted(tabId: String, report: DomThemeReport) {}
        override fun onBottomBarProbe(tabId: String, report: BottomBarReport) {}
        override fun onFaviconCandidates(tabId: String, pageUrl: String, isPrivate: Boolean, candidates: List<FaviconCandidate>) {}

        override fun onPageLoadFinished(tabId: String, url: String, success: Boolean) {
            mainHandler.post {
                if (!isDestroyed && !isFinishing) showSplash = false
            }
        }
    }

    private fun applyOrientation(orientation: WebAppOrientation) {
        requestedOrientation = when (orientation) {
            WebAppOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            WebAppOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    @Suppress("DEPRECATION")
    private fun applyTaskDescription(record: WebAppRecord, icon: Bitmap?) {
        val color = record.themeColorArgb ?: AndroidColor.rgb(24, 30, 44)
        runCatching {
            setTaskDescription(ActivityManager.TaskDescription(record.name, icon, color))
        }
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars(themeColorArgb: Int?, fullscreen: Boolean) {
        if (isDestroyed || isFinishing) return
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (themeColorArgb != null) {
                val lum = (0.299 * AndroidColor.red(themeColorArgb) +
                    0.587 * AndroidColor.green(themeColorArgb) +
                    0.114 * AndroidColor.blue(themeColorArgb)) / 255.0
                val darkIcons = lum > 0.55
                controller.isAppearanceLightStatusBars = darkIcons
                controller.isAppearanceLightNavigationBars = darkIcons
                window.statusBarColor = themeColorArgb
                window.navigationBarColor = themeColorArgb
            }
        }
    }

    private fun openInBrowser(url: String) {
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https") return
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(url)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    private fun launchExternal(rawUri: String) {
        runCatching {
            val viewIntent = ExternalIntentSanitizer.parse(
                rawUri = rawUri,
                ownPackageName = packageName,
                addNewTask = false,
            ) ?: return@runCatching
            startActivity(viewIntent)
        }
    }

    private fun renderContent() {
        setContent {
            val settings by settingsStore.state.collectAsStateWithLifecycle()
            val lockState by profileLockController.state.collectAsStateWithLifecycle()
            val isProfileLocked = appRecord?.let { lockState.isLocked(it.profileId) } == true
            val rawActivePrompt by engine.activeWebPrompt.collectAsStateWithLifecycle()
            val activePrompt = rawActivePrompt?.takeIf { it.tabId == sessionTabId }
            val pendingPermPrompt by engine.sitePermissions.pendingPrompt.collectAsStateWithLifecycle()
            androidx.compose.runtime.SideEffect {
                securityPromptActive = pendingPermPrompt != null ||
                    activePrompt != null ||
                    pendingExternalUri != null ||
                    pendingOutsideUrl != null
            }
            val record = appRecord
            val currentUrl = runtimeState.url
            val inScope = record == null ||
                currentUrl == "about:blank" ||
                !currentUrl.startsWith("http", ignoreCase = true) ||
                if (record.isSiteShortcut) {
                    com.etched.browser.browser.SiteShortcutDomainPolicy.isUrlAllowed(currentUrl, record.allowedDomains, record.allowSubdomains)
                } else {
                    WebAppManifestValidator.isInScope(currentUrl, record)
                }

            LaunchedEffect(liveThemeColorArgb) {
                if (record != null && !runtimeState.isFullscreen && record.display != WebAppDisplayMode.FULLSCREEN) {
                    applySystemBars(liveThemeColorArgb, false)
                }
            }

            EtchedTheme(settings = settings, isPrivate = false, syncSystemBars = false) {
                WebAppShellContent(
                    record = record,
                    appNotFound = appNotFound,
                    appIcon = appIconBitmap,
                    showSplash = showSplash,
                    runtimeState = runtimeState,
                    inScope = inScope,
                    liveThemeColorArgb = liveThemeColorArgb,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                    activePrompt = activePrompt,
                    pendingPermPrompt = pendingPermPrompt,
                    pendingExternalUri = pendingExternalUri,
                    pendingOutsideUrl = pendingOutsideUrl,
                    pendingOutsideIsSignIn = pendingOutsideIsSignIn,
                    pendingOutsideHost = pendingOutsideHost,
                    isProfileLocked = isProfileLocked,
                    lockedProfileName = targetProfileName,
                    lockAuthenticating = lockState.authenticating,
                    lockErrorMessage = lockState.authUnavailableMessage,
                    onUnlockProfile = { unlockWebAppProfile() },
                    onClose = { finish() },
                    onBackToApp = {
                        val rec = appRecord ?: return@WebAppShellContent
                        if (runtimeState.canGoBack) session?.goBack()
                        else session?.load(rec.startUrl)
                    },
                    onReload = { session?.reload() },
                    onShare = { url ->
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, url)
                        }
                        runCatching { startActivity(Intent.createChooser(send, "Share link")) }
                    },
                    onOpenInBrowser = { openInBrowser(it) },
                    onAllowOutsideDomain = { outUrl ->
                        val rec = appRecord ?: return@WebAppShellContent
                        val newHost = com.etched.browser.browser.SiteShortcutDomainPolicy.canonicalHost(outUrl)
                        pendingOutsideUrl = null
                        if (newHost != null) {
                            val updatedDomains = (rec.allowedDomains + newHost).distinct()
                            val updated = rec.copy(allowedDomains = updatedDomains)
                            appRecord = updated
                            BgExecutors.io.execute {
                                placesDb.updateWebAppSettings(rec.id, rec.name, updatedDomains, rec.allowSubdomains)
                            }
                            session?.load(outUrl)
                        }
                    },
                    onDismissOutsideUrl = { pendingOutsideUrl = null },
                    onCompletePrompt = { id, outcome -> engine.completeWebPrompt(id, outcome) },
                    onPermissionDecision = { perm, allowed ->
                        perm.onResult(allowed)
                        perm.types.forEach { t ->
                            engine.sitePermissions.setPermission(perm.origin, t, allowed)
                        }
                    },
                    onConfirmExternal = { uri ->
                        pendingExternalUri = null
                        launchExternal(uri)
                    },
                    onDismissExternal = { pendingExternalUri = null },
                ) {
                    if (!isProfileLocked) {
                        AndroidView(
                            factory = { ctx ->
                                val host = FrameLayout(ctx)
                                val gv = engine.createStandaloneView(ctx, session)
                                standaloneGeckoView = gv
                                host.addView(
                                    gv,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                                host
                            },
                            update = {
                                standaloneGeckoView?.let { gv -> engine.bindStandaloneSession(gv, session) }
                            },
                            onRelease = {
                                standaloneGeckoView?.let { gv -> engine.releaseStandaloneView(gv) }
                                standaloneGeckoView = null
                            },
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val KEY_LAST_URL = "last_url"
    }
}
