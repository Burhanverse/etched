// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.Manifest
import android.app.PictureInPictureUiState
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.os.SystemClock
import android.os.Trace
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BookmarksHtml
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.FaviconStore
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.BoundedMediaSnapshot
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.MediaCommandGateway
import com.etched.browser.browser.MediaIdentityRules
import com.etched.browser.browser.MediaOwnerKey
import com.etched.browser.browser.DownloadStore
import com.etched.browser.browser.download.AndroidDownloadNotifications
import com.etched.browser.browser.download.DownloadDbStore
import com.etched.browser.browser.download.DownloadHub
import com.etched.browser.browser.download.DownloadManager
import com.etched.browser.browser.download.DownloadNetworkMonitor
import com.etched.browser.browser.download.DuplicateAction
import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.browser.download.MediaStoreDownloadStorage
import com.etched.browser.browser.download.toDownloadManagerSettings
import com.etched.browser.browser.FilterRuleStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.MemoryTrimLevels
import com.etched.browser.browser.RemoteSuggestionProvider
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.coreui.EtchedBrowserShell
import com.etched.browser.coreui.ShellDownloadCallbacks
import com.etched.browser.coreui.ShellMediaAndPromptsCallbacks
import com.etched.browser.coreui.ShellMediaAndPromptsState
import com.etched.browser.coreui.ShellNavigationCallbacks
import com.etched.browser.coreui.ShellSecurityCallbacks
import com.etched.browser.coreui.ShellSecurityState
import com.etched.browser.coreui.ShellTabState
import com.etched.browser.coreui.ShellViewportCallbacks
import com.etched.browser.coreui.ShellVisualState
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.viewmodel.DownloadsViewModel
import com.etched.browser.coreui.viewmodel.ExtensionsViewModel
import com.etched.browser.coreui.viewmodel.PlacesViewModel
import com.etched.browser.coreui.viewmodel.ProfilesViewModel
import com.etched.browser.coreui.viewmodel.SettingsViewModel
import com.etched.browser.coreui.viewmodel.ShellNavigationViewModel
import com.etched.browser.coreui.viewmodel.ShieldViewModel
import com.etched.browser.coreui.viewmodel.SyncViewModel
import com.etched.browser.coreui.viewmodel.TabsViewModel
import com.etched.browser.coreui.viewmodel.TranslationViewModel
import com.etched.browser.coreui.viewmodel.WebAppsViewModel
import com.etched.browser.coreui.viewmodel.etchedViewModelFactory
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurfaceController
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.ExternalDownloadSource
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.enginegecko.GeckoEngine
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

internal fun shouldHandleInitialLaunchIntent(hasSavedInstanceState: Boolean): Boolean = !hasSavedInstanceState

class MainActivity : ComponentActivity() {
    internal val appContainer: EtchedAppContainer get() = (application as EtchedApp).container
    internal val settingsStore get() = appContainer.settingsStore
    internal val engine get() = appContainer.engine
    private val tabStore get() = appContainer.tabStore
    internal val thumbnailStore get() = appContainer.thumbnailStore
    internal val blurredThumbnailCache get() = appContainer.blurredThumbnailCache
    internal val faviconStore get() = appContainer.faviconStore
    private val downloadStore get() = appContainer.downloadStore
    private val filterRuleStore get() = appContainer.filterRuleStore
    internal val tabManager get() = appContainer.tabManager
    internal val shellNavigationViewModel: ShellNavigationViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory { ShellNavigationViewModel() },
        )[ShellNavigationViewModel::class.java]
    }
    internal val tabsViewModel: TabsViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory { TabsViewModel(repository = appContainer.tabsRepositoryPort) },
        )[TabsViewModel::class.java]
    }
    internal val shieldViewModel: ShieldViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                ShieldViewModel(
                    filterPort = appContainer.shieldFilterPort,
                    permissionsController = engine.sitePermissions,
                    blockedRequests = engine.blockedRequests,
                    permissionRadarLog = engine.permissionRadarLog,
                )
            },
        )[ShieldViewModel::class.java]
    }
    internal val extensionsViewModel: ExtensionsViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory { ExtensionsViewModel(controller = engine.extensions) },
        )[ExtensionsViewModel::class.java]
    }
    internal val syncViewModel: SyncViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory { SyncViewModel(syncPort = appContainer.syncManagerPort) },
        )[SyncViewModel::class.java]
    }
    internal val downloadsViewModel: DownloadsViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory { DownloadsViewModel() },
        )[DownloadsViewModel::class.java]
    }
    internal val webAppsViewModel: WebAppsViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                WebAppsViewModel(repository = appContainer.webAppsRepositoryPort)
            },
        )[WebAppsViewModel::class.java]
    }
    internal val profilesViewModel: ProfilesViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                ProfilesViewModel(
                    repository = appContainer.profilesRepositoryPort,
                    settingsStore = appContainer.settingsStorePort,
                )
            },
        )[ProfilesViewModel::class.java]
    }
    internal val placesViewModel: PlacesViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                PlacesViewModel(
                    repository = appContainer.placesRepositoryPort,
                    settingsStore = appContainer.settingsStorePort,
                )
            },
        )[PlacesViewModel::class.java]
    }
    internal val translationViewModel: TranslationViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                TranslationViewModel(
                    translation = appContainer.translationEnginePort,
                    tabPort = appContainer.translationTabPort,
                    settingsStore = appContainer.settingsStorePort,
                )
            },
        )[TranslationViewModel::class.java]
    }
    internal val placesDb get() = appContainer.placesDb
    internal val webDavCredentialStore get() = appContainer.webDavCredentialStore
    internal val syncManager get() = appContainer.syncManager
    private val hostThemeCache get() = appContainer.hostThemeCache
    internal val themeColorResolver get() = appContainer.themeColorResolver
    internal val bottomBarProbeStore get() = appContainer.bottomBarProbeStore
    internal val updaterEffectiveEnabled get() = appContainer.updaterEffectiveEnabled
    internal val settingsViewModel: SettingsViewModel by lazy {
        ViewModelProvider(
            this,
            etchedViewModelFactory {
                SettingsViewModel(
                    settingsStore = appContainer.settingsStorePort,
                    updater = appContainer.updaterPort,
                    updaterEnabled = appContainer.updaterEffectiveEnabled,
                    installedVersionName = BuildConfig.VERSION_NAME,
                )
            },
        )[SettingsViewModel::class.java]
    }
    internal val appLinkPreferenceStore get() = appContainer.appLinkPreferenceStore
    internal val appLinkHandler get() = appContainer.appLinkHandler
    internal val downloadManagerInstance get() = appContainer.downloadManagerInstance
    internal var pendingWebDavConfig: com.etched.browser.synconline.WebDavConfig?
        get() = appContainer.pendingWebDavConfig
        set(value) { appContainer.pendingWebDavConfig = value }
    internal var downloadCollectorsStarted = false
    private val activityUiBridge = object : EtchedAppContainer.ActivityUiBridge {
        override fun onOpenExtensionOptions(extId: String, url: String?) {
            openExtensionOptions(extId, url)
        }
        override fun onExternalUriRequested(uri: String) {
            shellNavigationViewModel.setPendingExternalUri(uri)
        }
        override fun onExternalAppPrompt(request: com.etched.browser.coreui.viewmodel.PendingExternalAppRequest) {
            shellNavigationViewModel.setPendingExternalRequest(request)
        }
        override fun onNoAppAvailableToast() {
            toastController.show(
                message = "No app available to open this link",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
        }
        override fun onHistoryUpdated(profileId: String, items: List<HistoryRecord>) {
            placesViewModel.onHistoryUpdated(profileId, items)
        }
        override fun onPlacesUpdated(
            profileId: String,
            bookmarks: List<BookmarkRecord>,
            history: List<HistoryRecord>,
            shortcuts: List<com.etched.browser.engineapi.ShortcutRecord>,
        ) {
            placesViewModel.onPlacesUpdated(profileId, bookmarks, history, shortcuts)
        }
        override fun onProfilesAndPlacesRestored(
            profiles: List<com.etched.browser.engineapi.ProfileInfo>,
            activeProfileId: String,
            bookmarks: List<BookmarkRecord>,
            history: List<HistoryRecord>,
            shortcuts: List<com.etched.browser.engineapi.ShortcutRecord>,
        ) {
            profilesViewModel.onProfilesUpdated(profiles)
            applyEngineSettings()
            placesViewModel.onProfilesAndPlacesRestored(bookmarks, history, shortcuts)
        }
        override fun onSettingsUpdated() {
            applyEngineSettings()
        }
        override fun onToast(
            message: String,
            actionLabel: String?,
            kind: com.etched.browser.coreui.overlays.GlassToastKind,
            isError: Boolean,
            leadingDownloadIcon: Boolean,
            durationMs: Long?,
            onAction: (() -> Unit)?,
        ) {
            toastController.show(
                message = message,
                actionLabel = actionLabel,
                kind = kind,
                isError = isError,
                leadingDownloadIcon = leadingDownloadIcon,
                durationMs = durationMs,
                onAction = onAction,
            )
        }
        override fun onDownloadStarted(item: DownloadItem) {
            val p = downloadToastCoalescer.onStarted(item)
            toastController.show(
                message = p.message,
                actionLabel = p.actionLabel,
                kind = p.kind,
                leadingDownloadIcon = true,
                onAction = { downloadsViewModel.requestOpenDownloads() },
            )
        }
        override fun onDownloadCompleted(item: DownloadItem) {
            val activeComplete = toastController.current?.kind ==
                com.etched.browser.coreui.overlays.GlassToastKind.DOWNLOAD_COMPLETE
            val p = downloadToastCoalescer.onCompleted(item, activeComplete)
            toastController.show(
                message = p.message,
                actionLabel = p.actionLabel,
                kind = p.kind,
                leadingDownloadIcon = true,
                onAction = {
                    val openItem = p.openSingleItem
                    if (openItem != null) openDownloadItem(openItem)
                    else downloadsViewModel.requestOpenDownloads()
                },
            )
        }
        override fun onDownloadFailed(item: DownloadItem) {
            val p = downloadToastCoalescer.onFailed(item)
            toastController.show(
                message = p.message,
                actionLabel = p.actionLabel,
                kind = p.kind,
                isError = true,
                leadingDownloadIcon = true,
                onAction = { p.retryItemId?.let { downloadManagerInstance?.requeue(it) } },
            )
        }
        override fun onAlreadyDownloading(filename: String) {
            val isPriv = tabManager.currentState()?.isPrivate == true
            val msg = if (isPriv) {
                "Already downloading"
            } else {
                "Already downloading ${com.etched.browser.coreui.overlays.DownloadToastCoalescer.ellipsizeMiddle(filename, 24)}"
            }
            toastController.show(msg)
        }
        override fun onExternalDownload(request: ExternalDownloadRequest) {
            handleExternalDownloadRequest(request)
        }
        override fun onLinkLongPress(request: LinkPeekRequest) {
            captureOverlayAndThumbnail()
            shellNavigationViewModel.showLinkPeek(request)
            engine.openLinkPeek(request.url, isPrivate = tabManager.currentState()?.isPrivate == true)
        }
        override fun onScheduleThemeSettleSampling(tabId: String, url: String, includeSeries: Boolean) {
            scheduleThemeSettleSampling(tabId = tabId, url = url, includeSeries = includeSeries)
        }
        override fun onFirstContentPaint() {
            val dt = SystemClock.elapsedRealtime() - startupOnCreateMs
            if (!firstPaintLogged) {
                firstPaintLogged = true
                recordStartupStep("firstPaint", dt)
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "firstContentfulPaint dt=${dt}ms")
                }
            }
            if (!splashReleased) {
                maybeReleaseSplash("first_paint")
            }
            mainHandler.postDelayed(
                {
                    if (!isDestroyed && !isFinishing) {
                        captureCurrentThumbnail()
                    }
                },
                450L,
            )
            schedulePillBackdropCapture(80L)
            val activeId = tabManager.selectedTabId.value
            val activeUrl = tabManager.currentState()?.url ?: "about:blank"
            if (activeId != null) {
                scheduleThemeSettleSampling(
                    tabId = activeId,
                    url = activeUrl,
                    includeSeries = !com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(activeUrl),
                )
            }
        }
        override fun onSessionAttached(tabId: String) {
            if (tabId == tabManager.selectedTabId.value && !initialSessionAttached) {
                initialSessionAttached = true
                val dt = SystemClock.elapsedRealtime() - startupOnCreateMs
                recordStartupStep("sessionAttached", dt)
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "session.attached dt=${dt}ms")
                }
                maybeReleaseSplash("session_attached")
            }
        }
        override fun onSchedulePillBackdropCapture(delayMs: Long) {
            schedulePillBackdropCapture(delayMs)
        }
        override fun onUnknownSourcesPermissionNeeded() {
            settingsViewModel.onUnknownSourcesPermissionNeeded()
        }
        override fun onRequestNotificationPermission() {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !notifPermissionRequested
            ) {
                notifPermissionRequested = true
                requestNotifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        override fun onRestoreTabsToast(count: Int) {
            toastController.show(
                "Restored $count open ${if (count == 1) "tab" else "tabs"}",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
            )
        }
        override fun getActiveProfileContextId(profileId: String): String =
            profilesViewModel.getActiveProfileContextId(profileId)
    }
    internal var webAppIconsState by mutableStateOf<Map<String, Bitmap>>(emptyMap())
    internal var pendingHomeShortcutState by mutableStateOf<com.etched.browser.coreui.screens.PendingHomeShortcut?>(null)
    internal var pendingHomeShortcutIconMaskable: Boolean = false
    internal var pendingHomeShortcutRawIcon: Bitmap? = null

    private fun refreshWebAppsAsync() {
        BgExecutors.io.execute {
            val apps = placesDb.listAllWebApps()
            val icons = LinkedHashMap<String, Bitmap>()
            for (app in apps) {
                com.etched.browser.browser.WebAppIconFetcher.loadSavedIcon(app.iconPath)?.let { icons[app.id] = it }
            }
            runOnUiThread {
                webAppsViewModel.onWebAppsUpdated(apps)
                webAppIconsState = icons
            }
        }
    }

    internal fun launchWebAppById(appId: String) {
        val intent = Intent(this, WebAppActivity::class.java).apply {
            putExtra(com.etched.browser.browser.WebAppShortcuts.EXTRA_WEB_APP_ID, appId)
        }
        startActivity(intent)
    }

    internal fun activeProfileIdNow(): String = settingsStore.state.value.activeProfileId

    internal fun switchActiveProfile(profileId: String) {
        val target = profilesViewModel.state.value.profiles.firstOrNull { it.id == profileId } ?: return
        profileLockController.onProfileChanged(target.id)
        exitSplitView()
        tabManager.activeProfileId = target.id
        spacesStore.loadForProfile(target.id)
        engine.sitePermissions.setActiveContext(target.contextId)
        appContainer.syncShieldForActiveProfile(target.id, target.contextId)
        profilesViewModel.onActiveProfileChanged(target.id)
        // Clear any visible list, suggestion cache, undo banner, or toast from the previous profile.
        placesViewModel.clearPlaces()
        suggestionProvider?.clearCache()
        tabManager.clearUndoBanner()
        toastController.dismiss()
        tabManager.switchActiveProfile(target.id)
        val isTargetLocked = profileLockController.state.value.isLocked(target.id)
        applyWindowPrivacyFlags(isTargetLocked)
        if (!isTargetLocked) {
            placesViewModel.refreshForProfile(target.id)
        }
    }
    /** Created on first omnibox focus only; null until then (cold start untouched). */
    internal var suggestionProvider: RemoteSuggestionProvider? = null

    internal val pendingThemeSampleRunnables = ArrayList<Runnable>()
    internal var themeSettleGeneration = 0L

    /**
     * Shared live backdrop pipeline for every glass surface (pill + overlays).
     * Created lazily on first capture request; nothing runs before first frame.
     */
    internal var backdropSourceCreated = false

    internal val backdropSource: com.etched.browser.coreui.theme.BackdropSource by lazy {
        com.etched.browser.coreui.theme.BackdropSource(
            capture = { region, maxDim ->
                engine.captureBackdropRegion(region, maxDim)
            },
            batterySaver = {
                runCatching {
                    getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
                }.getOrDefault(false)
            },
        ).also { source ->
            backdropSourceCreated = true
            source.onPillResult = { ok ->
                mainHandler.post {
                    if (isDestroyed) return@post
                    if (ok) {
                        pillGlassController.onCaptureSucceeded(System.currentTimeMillis())
                    } else if (backdropLifecycle.isForeground && pillGlassController.onCaptureFailed()) {
                        val delayMs = pillGlassController.nextRetryDelayMs()
                        mainHandler.postDelayed({
                            if (!isDestroyed && backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                                backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = true)
                            }
                        }, delayMs)
                    }
                    pillBackdropState = pillGlassController.state
                }
            }
            source.onFullResult = { ok ->
                mainHandler.post {
                    if (isDestroyed) return@post
                    if (ok) {
                        overlayGlassController.onCaptureSucceeded(System.currentTimeMillis())
                    } else if (backdropLifecycle.isForeground && overlayGlassController.onCaptureFailed()) {
                        val delayMs = overlayGlassController.nextRetryDelayMs()
                        mainHandler.postDelayed({
                            if (!isDestroyed && backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                                backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
                            }
                        }, delayMs)
                    }
                    overlayBackdropState = overlayGlassController.state
                }
            }
            source.onFullAverage = { avg ->
                mainHandler.post {
                    if (!isDestroyed) overlayBackdropArgb = avg
                }
            }
        }
    }

    internal fun ensureSuggestionProvider(): RemoteSuggestionProvider =
        suggestionProvider ?: RemoteSuggestionProvider(
            engine.suggestionTransport,
        ).also { suggestionProvider = it }

    /** Hardware-keyboard Ctrl+F requests the find bar (nonce per press). */
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            event.isCtrlPressed &&
            event.keyCode == android.view.KeyEvent.KEYCODE_F
        ) {
            shellNavigationViewModel.requestOpenFind()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    internal var inAppPipPageSnapshot by mutableStateOf<Bitmap?>(null)
    internal var overlayBackdropArgb by mutableStateOf<Int?>(null)

    /** Identity of the content the exposed snapshots belong to; see [currentContentKey]. */
    internal var backdropContentKey by mutableStateOf<com.etched.browser.coreui.theme.BackdropContentKey?>(null)
    internal var pillBackdropState by mutableStateOf(GlassBlurState.NONE)
    internal var overlayBackdropState by mutableStateOf(GlassBlurState.NONE)
    internal val activeScrollYState = mutableIntStateOf(0)
    internal val activeScrollYProvider: () -> Int = { activeScrollYState.intValue }
    internal var activeScrollY: Int
        get() = activeScrollYState.intValue
        set(value) { activeScrollYState.intValue = value }
    internal val pillGlassController = GlassSurfaceController("pill")
    internal val overlayGlassController = GlassSurfaceController("overlay")
    internal val backdropLifecycle = com.etched.browser.coreui.theme.BackdropLifecycleController()
    internal var backdropLifecycleEpoch by mutableIntStateOf(0)
    private var crossWindowBlurListener: java.util.function.Consumer<Boolean>? = null
    private var overlayCaptureSeq = 0L
    private var pillCaptureSeq = 0L
    internal val mainHandler = Handler(Looper.getMainLooper())
    private var activityCallbackToken: Long = 0L
    private var preDrawStartListener: ViewTreeObserver.OnPreDrawListener? = null
    private var startupOnCreateMs: Long = 0L
    private var splashTimeoutRunnable: Runnable? = null
    internal var startupLaunchKind by mutableStateOf(com.etched.browser.engineapi.StartupLaunchKind.NORMAL)
    internal var startupRecreated by mutableStateOf(false)
    internal var initialPlacesLoaded by mutableStateOf(false)
    internal var initialEngineStarted by mutableStateOf(false)
    internal var initialSessionAttached by mutableStateOf(false)
    internal var initialHomepageDrawn by mutableStateOf(false)
    internal var splashTimedOut by mutableStateOf(false)
    private var isTrueColdStart = false
    private var splashAnimDoneRunnable: Runnable? = null
    private var engineStartRequested = false
    private var firstPaintLogged = false
    private var pendingSplashView: android.window.SplashScreenView? = null
    private var splashReleased = false
    private var otherThumbsPreloaded = false
    private val startupTimings = LinkedHashMap<String, Long>()
    private var activeSplashVariant = com.etched.browser.engineapi.SplashDurationVariant.MEDIUM
    private var firstReadyElapsedMs: Long = -1L
    private var coldStartSampleRecorded: Boolean = false
    private var splashExitAnimator: android.animation.Animator? = null
    private var lastSyncedSplashThemeKey: String? = null
    internal var pillCaptureRunnable: Runnable? = null
    internal var clearInAppPipRunnable: Runnable? = null
    internal var themeRefreshTick by mutableIntStateOf(0)
    internal var quickSearchTrigger by mutableIntStateOf(0)
    private var wallpaperColorsListener: WallpaperManager.OnColorsChangedListener? = null
    internal var inAppPipActive by mutableStateOf(false)
    internal val inAppPipState = MutableStateFlow(false)
    internal var videoOnlyPresentation by mutableStateOf(false)
    internal var pipRestorationCoverActive by mutableStateOf(false)
    internal val profileLockController get() = appContainer.profileLockController
    internal val splitViewController get() = appContainer.splitViewController
    internal val spacesStore get() = appContainer.spacesStore
    private val profileBiometricBridge = ProfileBiometricBridge()
    private var staleAuthResetRunnable: Runnable? = null
    internal var pendingIntentWhenUnlocked: Intent? = null
    internal val toastController = com.etched.browser.coreui.overlays.GlassToastController()
    private val downloadToastCoalescer = com.etched.browser.coreui.overlays.DownloadToastCoalescer()
    internal var notifPermissionRequested = false
    internal val mediaScope = MainScope()
    private val mediaCommandGateway = MediaCommandGateway()
    internal lateinit var pipController: MainActivityPictureInPictureController

    internal val requestNotifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    internal val unknownSourcesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            settingsViewModel.onHostResumed()
        }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY -> {
                    val ms = engine.media.state.value
                    val liveOwner = ms?.let { ownerKeyFrom(it) }
                    if (ms != null && mediaCommandGateway.canDispatchCommand(liveOwner, liveOwner, ms.isActive)) {
                        if (ms.isPlaying) engine.media.pause() else engine.media.play()
                    }
                }
                ACTION_PIP_NEXT -> {
                    val ms = engine.media.state.value
                    val liveOwner = ms?.let { ownerKeyFrom(it) }
                    if (ms != null && mediaCommandGateway.canDispatchCommand(liveOwner, liveOwner, ms.isActive)) {
                        engine.media.nextTrack()
                    }
                }
            }
        }
    }

    internal val exportBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
            if (uri != null) exportBookmarksTo(uri)
        }
    internal val importBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBookmarksFrom(uri)
        }
    internal var pendingLocalExtensionCallback: ((Result<com.etched.browser.engineapi.ExtensionInfo>) -> Unit)? = null
    internal val pickLocalExtensionLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            handlePickedLocalExtensionUri(uri)
        }
    internal val syncFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
                syncViewModel.onFolderSelected(uri.toString())
                syncManager.inspectFolder(uri) { result ->
                    runOnUiThread { syncViewModel.onFolderInspected(result) }
                }
            }
        }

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

    private fun isSystemDarkMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    internal fun resolveStartupSurfaceColorArgb(): Int =
        com.etched.browser.coreui.theme.resolveSurfaceColorArgb(
            context = this,
            settings = settingsStore.state.value,
            systemDark = isSystemDarkMode(),
        )

    private fun stopSplashAnimators(view: android.window.SplashScreenView?) {
        splashExitAnimator?.cancel()
        splashExitAnimator = null
        val iconDrawable = (view?.iconView as? android.widget.ImageView)?.drawable
        if (iconDrawable is android.graphics.drawable.Animatable) {
            runCatching { iconDrawable.stop() }
        }
    }

    internal fun syncPlatformSplashTheme(mode: com.etched.browser.browser.ThemeMode) {
        val reduceMotion = com.etched.browser.coreui.theme.isReduceMotionEnabled(this)
        val systemDark = isSystemDarkMode()
        val nextVariant = appContainer.splashTimingStore.nextLaunchVariant(Build.VERSION.SDK_INT)
        val key = "$mode:$nextVariant:$reduceMotion:$systemDark"
        if (lastSyncedSplashThemeKey == key) return
        lastSyncedSplashThemeKey = key
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                splashScreen.setSplashScreenTheme(
                    StartupSplashPolicy.persistedSplashThemeResFor(
                        mode = mode,
                        variant = nextVariant,
                        reduceMotion = reduceMotion,
                        systemDark = systemDark,
                    ),
                )
            }
        }
        runCatching {
            getSystemService(android.app.UiModeManager::class.java)
                ?.setApplicationNightMode(StartupSplashPolicy.appNightModeFor(mode))
        }
    }

    private fun recordStartupStep(step: String, dtMs: Long) {
        startupTimings.putIfAbsent(step, dtMs)
    }

    private fun preloadOtherTabThumbnailsOnce() {
        if (otherThumbsPreloaded) return
        otherThumbsPreloaded = true
        val activePid = activeProfileIdNow()
        if (profileLockController.state.value.isLocked(activePid)) return
        val selectedIdNow = tabManager.selectedTabId.value
        val otherTabIds = tabManager.tabs.value
            .filter {
                !it.isPrivate &&
                    it.profileId == activePid &&
                    it.url != "about:blank" &&
                    it.url != "about:empty" &&
                    it.id != selectedIdNow
            }
            .map { it.id }
        if (otherTabIds.isNotEmpty()) {
            thumbnailStore.preloadAsync(otherTabIds)
        }
    }

    internal fun maybeReleaseSplash(trigger: String) {
        if (splashReleased) return
        val selId = tabManager.selectedTabId.value
        val selState = selId?.let { tabManager.runtimeStates.value[it] }
        val decision = com.etched.browser.engineapi.StartupStateResolver.resolve(
            tabsLoaded = tabManager.initialSnapshotLoaded.value,
            placesLoaded = initialPlacesLoaded,
            splashTimedOut = splashTimedOut,
            selectedTabUrl = selState?.url,
            selectedTabIsPrivate = selState?.isPrivate == true,
            hasFirstContentfulPaint = selState?.hasFirstContentfulPaint == true,
            launchKind = startupLaunchKind,
            isRecreation = startupRecreated,
            engineStarted = initialEngineStarted,
            sessionAttached = initialSessionAttached,
            homepageDrawn = initialHomepageDrawn,
            isWarmStart = !isTrueColdStart && !startupRecreated,
        )
        val elapsedMs = SystemClock.elapsedRealtime() - startupOnCreateMs
        if (isTrueColdStart && firstReadyElapsedMs < 0L && (!decision.keepSplashOnScreen || splashTimedOut)) {
            firstReadyElapsedMs = elapsedMs
            recordStartupStep("contentReady", elapsedMs)
        }
        val reduceMotion = com.etched.browser.coreui.theme.isReduceMotionEnabled(this)
        if (com.etched.browser.engineapi.StartupStateResolver.shouldKeepSplash(
                decision = decision,
                elapsedMs = elapsedMs,
                isTrueColdStart = isTrueColdStart,
                reduceMotion = reduceMotion,
                introDurationMs = activeSplashVariant.introMs,
            )
        ) {
            return
        }
        splashReleased = true
        splashAnimDoneRunnable?.let(mainHandler::removeCallbacks)
        splashAnimDoneRunnable = null
        splashTimeoutRunnable?.let(mainHandler::removeCallbacks)
        splashTimeoutRunnable = null
        recordStartupStep("splashReleased", elapsedMs)

        if (isTrueColdStart && !coldStartSampleRecorded) {
            coldStartSampleRecorded = true
            val sampleMs = if (firstReadyElapsedMs >= 0L) firstReadyElapsedMs else elapsedMs
            val nextVariant = appContainer.splashTimingStore.recordColdStartReady(
                readyElapsedMs = sampleMs,
                sdkInt = Build.VERSION.SDK_INT,
            )
            syncPlatformSplashTheme(settingsStore.state.value.themeMode)
            if (BuildConfig.DEBUG) {
                val medianMs = appContainer.splashTimingStore.currentMedianMs()
                val hist = appContainer.splashTimingStore.currentHistory().joinToString(",")
                android.util.Log.d(
                    "etched.startup",
                    "splash.adaptive sample=${sampleMs}ms median=${medianMs}ms history=[$hist] active=${activeSplashVariant.id}ms next=${nextVariant.id}ms",
                )
            }
        }

        if (splashTimedOut) {
            android.util.Log.w(
                "etched.startup",
                "splash.safetyCapHit dt=${elapsedMs}ms mode=${decision.mode} trigger=$trigger " +
                    "tabs=${tabManager.initialSnapshotLoaded.value} places=$initialPlacesLoaded " +
                    "engine=$initialEngineStarted attached=$initialSessionAttached " +
                    "fcp=${selState?.hasFirstContentfulPaint} homeDrawn=$initialHomepageDrawn",
            )
        }
        if (BuildConfig.DEBUG) {
            var prev = 0L
            var slowestName = "none"
            var slowestDur = -1L
            val stepParts = ArrayList<String>(startupTimings.size)
            for ((k, v) in startupTimings) {
                val delta = (v - prev).coerceAtLeast(0L)
                if (delta > slowestDur) {
                    slowestDur = delta
                    slowestName = "$k(+${delta}ms)"
                }
                stepParts.add("$k=${v}ms")
                prev = v
            }
            if (BuildConfig.DEBUG) {
                android.util.Log.d(
                    "etched.startup",
                    "splash.released dt=${elapsedMs}ms mode=${decision.mode} reason=${decision.releaseReason} " +
                        "trigger=$trigger cold=$isTrueColdStart timedOut=$splashTimedOut " +
                        "slowest=$slowestName steps=[${stepParts.joinToString(", ")}]",
                )
            }
        }

        val view = pendingSplashView
        pendingSplashView = null
        if (view != null) {
            mainHandler.post {
                if (isDestroyed) return@post
                if (!com.etched.browser.engineapi.StartupStateResolver.shouldAnimateSplashExit(
                        isRecreation = startupRecreated,
                        reduceMotion = reduceMotion,
                    )
                ) {
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "etched.startup",
                            "splash.exitImmediate dt=${SystemClock.elapsedRealtime() - startupOnCreateMs}ms recreated=$startupRecreated reduceMotion=$reduceMotion",
                        )
                    }
                    stopSplashAnimators(view)
                    runCatching { view.remove() }
                } else {
                    view.setBackgroundColor(resolveStartupSurfaceColorArgb())
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "etched.startup",
                            "splash.exitStart dt=${SystemClock.elapsedRealtime() - startupOnCreateMs}ms",
                        )
                    }
                    splashExitAnimator?.cancel()
                    val anim = android.animation.ObjectAnimator.ofFloat(
                        view,
                        android.view.View.ALPHA,
                        1f,
                        0f,
                    ).apply {
                        duration = com.etched.browser.engineapi.StartupStateResolver.SPLASH_EXIT_CROSSFADE_MS
                        startDelay = 0L
                        interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
                        addListener(
                            object : android.animation.AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: android.animation.Animator) {
                                    stopSplashAnimators(view)
                                    runCatching { view.remove() }
                                    if (BuildConfig.DEBUG) {
                                        android.util.Log.d(
                                            "etched.startup",
                                            "splash.exitDone dt=${SystemClock.elapsedRealtime() - startupOnCreateMs}ms",
                                        )
                                    }
                                }

                                override fun onAnimationCancel(animation: android.animation.Animator) {
                                    stopSplashAnimators(view)
                                    runCatching { view.remove() }
                                }
                            },
                        )
                    }
                    splashExitAnimator = anim
                    anim.start()
                }
            }
        }
        preloadOtherTabThumbnailsOnce()
    }

    private fun ensureEngineStarted(reason: String) {
        if (engineStartRequested || isDestroyed || isFinishing) return
        engineStartRequested = true
        val reqDt = SystemClock.elapsedRealtime() - startupOnCreateMs
        recordStartupStep("engineReq", reqDt)
        if (BuildConfig.DEBUG) {
            android.util.Log.d(
                "etched.startup",
                "engine.startRequested reason=$reason dt=${reqDt}ms",
            )
        }
        engine.start {
            if (isDestroyed || isFinishing) return@start
            val startedDt = SystemClock.elapsedRealtime() - startupOnCreateMs
            initialEngineStarted = true
            recordStartupStep("engineStarted", startedDt)
            if (BuildConfig.DEBUG) {
                android.util.Log.d("etched.startup", "engine.started dt=${startedDt}ms")
            }
            applyEngineSettings()
            appContainer.devicePrivacyGuard.onRuntimeReady()
            attachActiveTabsIfReady()
            maybeReleaseSplash("engine_started")
            translationViewModel.onRefreshRuntimeSupport()
            settingsViewModel.onAppIdleAfterFirstFrame()
            val syncMgr = syncManager
            BgExecutors.io.execute {
                refreshWebAppsAsync()
            }
            if (syncMgr.isEnabledFast) syncMgr.initIfEnabled()
            if (BuildConfig.DEBUG && intent != null) {
                dispatchDebugSyncIntent(intent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        startupOnCreateMs = SystemClock.elapsedRealtime()
        val initialThemeMode = settingsStore.state.value.themeMode
        val initialReduceMotion = com.etched.browser.coreui.theme.isReduceMotionEnabled(this)
        activeSplashVariant = appContainer.splashTimingStore.activeLaunchVariant(Build.VERSION.SDK_INT)
        setTheme(
            StartupSplashPolicy.splashThemeResFor(
                mode = initialThemeMode,
                variant = activeSplashVariant,
                reduceMotion = initialReduceMotion,
                systemDark = isSystemDarkMode(),
            ),
        )
        super.onCreate(savedInstanceState)
        recordStartupStep("onCreate", 0L)
        startupRecreated = savedInstanceState != null
        isTrueColdStart = !startupRecreated && !appContainer.coldStartSplashPlayed
        appContainer.coldStartSplashPlayed = true
        val startupSurfaceArgb = resolveStartupSurfaceColorArgb()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(startupSurfaceArgb))
        engine.setSurfaceCoverColor(startupSurfaceArgb)
        syncPlatformSplashTheme(initialThemeMode)
        runCatching {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                if (splashReleased) {
                    mainHandler.post {
                        stopSplashAnimators(splashScreenView)
                        runCatching { splashScreenView.remove() }
                    }
                    return@setOnExitAnimationListener
                }
                val dt = SystemClock.elapsedRealtime() - startupOnCreateMs
                recordStartupStep("splashAttached", dt)
                splashScreenView.setBackgroundColor(resolveStartupSurfaceColorArgb())
                pendingSplashView = splashScreenView
                if (BuildConfig.DEBUG) {
                    val iconDurMs = splashScreenView.iconAnimationDuration?.toMillis()
                    val iconViewName = splashScreenView.iconView?.javaClass?.simpleName
                    if (BuildConfig.DEBUG) android.util.Log.d(
                        "etched.startup",
                        "splash.viewAttached dt=${dt}ms active=${activeSplashVariant.id}ms iconAnimDur=${iconDurMs}ms iconView=$iconViewName",
                    )
                }
                maybeReleaseSplash("exit_listener")
            }
        }
        window.decorView.filterTouchesWhenObscured = true
        appContainer.devicePrivacyGuard.install(application)
        appContainer.devicePrivacyGuard.consumeColdStartExitClearIfNeeded()
        com.etched.browser.browser.LocalExtensionPackageValidator.cleanupStagingDir(
            java.io.File(cacheDir, "local_xpi_staging"),
        )
        applyWindowPrivacyFlags(
            profileLockController.state.value.isLocked(settingsStore.state.value.activeProfileId),
        )
        profileLockController.onLock = {
            runOnUiThread {
                appContainer.devToolsStore.clearAll()
                suggestionProvider?.clearCache()
                exitSplitView()
                clearInAppPipState()
                MediaPlaybackService.stop(this@MainActivity)
                if (isTabProfileLocked(engine.media.state.value?.tabId)) {
                    engine.media.pause()
                }
                applyWindowPrivacyFlags(
                    profileLockController.state.value.isLocked(activeProfileIdNow()) ||
                        tabManager.currentState()?.isPrivate == true,
                )
            }
        }
        enableEdgeToEdge()
        startupLaunchKind = com.etched.browser.engineapi.StartupStateResolver.classifyLaunchIntent(
            action = intent?.action,
            dataString = intent?.dataString,
            sharedUrl = intent?.getStringExtra(ShareActivity.EXTRA_SHARED_URL),
            sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT),
            packageName = packageName,
            hasSavedInstanceState = savedInstanceState != null,
            externalLinkPreviewEnabled = settingsStore.state.value.externalLinkPreviewEnabled,
        )
        if (BuildConfig.DEBUG) {
            android.util.Log.d(
                "etched.startup",
                "onCreate.start kind=$startupLaunchKind recreated=$startupRecreated cold=$isTrueColdStart",
            )
        }
        if (isTrueColdStart && !initialReduceMotion) {
            val animDone = Runnable { maybeReleaseSplash("anim_done") }
            splashAnimDoneRunnable = animDone
            mainHandler.postDelayed(
                animDone,
                activeSplashVariant.introMs,
            )
        }
        val splashTimeout = Runnable {
            splashTimedOut = true
            maybeReleaseSplash("safety_cap")
        }
        splashTimeoutRunnable = splashTimeout
        mainHandler.postDelayed(
            splashTimeout,
            com.etched.browser.engineapi.StartupStateResolver.SPLASH_KEEP_TIMEOUT_MS,
        )
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
            )
            DebugOverlayWatcher.install(this)
        }

        Trace.beginSection("etched.shell")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    val wm = WallpaperManager.getInstance(applicationContext)
                    val listener = WallpaperManager.OnColorsChangedListener { _, _ ->
                        themeRefreshTick++
                        pillGlassController.invalidate()
                        overlayGlassController.invalidate()
                        pillBackdropState = pillGlassController.state
                        overlayBackdropState = overlayGlassController.state
                        schedulePillBackdropCapture(60L)
                    }
                    wm.addOnColorsChangedListener(listener, mainHandler)
                    wallpaperColorsListener = listener
                }
            }
        appContainer.attachActivityBridge(activityUiBridge)
        activityCallbackToken = engine.claimActivityCallbacks()
        WebAuthnController(this, engine) {
            tabManager.currentSession()?.exitFullScreen()
        }
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            engine.onRootWindowInsetsChanged(insets)
            ViewCompat.onApplyWindowInsets(v, insets)
        }
        engine.setOnMainViewReadyListener {
            attachActiveTabsIfReady()
        }
        ensureEngineStarted("onCreate_early")
        engine.onBackdropSurfaceChanged = { widthPx, heightPx, surfaceValid ->
            runOnUiThread {
                if (surfaceValid && widthPx > 0 && heightPx > 0) {
                    backdropLifecycle.onSurfaceSizeChanged(widthPx, heightPx)
                } else {
                    backdropLifecycle.onSurfaceDestroyed()
                }
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                maybeDispatchResumeBackdropCapture()
            }
        }
        pipController = MainActivityPictureInPictureController(
            activity = this,
            engine = engine,
            isInAppPip = { inAppPipState.value },
            isVideoOnlyPresentation = { videoOnlyPresentation },
            setVideoOnlyPresentation = { videoOnlyPresentation = it },
            onRestorationCoverChanged = { pipRestorationCoverActive = it },
            onExitedSystemPip = {
                clearInAppPipState()
            },
            onPipActiveChanged = { inPip ->
                val ms = engine.media.state.value
                val liveOwner = ms?.let { ownerKeyFrom(it) }
                if (inPip) {
                    mediaCommandGateway.arbiter.enterExplicitPip(liveOwner)
                } else {
                    val restoredBg = mediaCommandGateway.arbiter.exitExplicitPip { bg ->
                        val cur = engine.media.state.value
                        cur != null && cur.isActive && !cur.isPrivate && ownerKeyFrom(cur) == bg
                    }
                    if (restoredBg == null) {
                        MediaPlaybackService.stop(this@MainActivity)
                    }
                }
            },
            togglePlayAction = ACTION_PIP_TOGGLE_PLAY,
            nextTrackAction = ACTION_PIP_NEXT,
        )
        engine.onViewportTouchUp = {
            backdropSource.onScrollEvent()
            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = false)
        }
        engine.onActiveScrollChanged = { _, scrollY ->
            activeScrollY = scrollY
            backdropSource.onScrollEvent()
            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = false)
        }
        MediaPlaybackService.ownerValidator = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)
        }
        MediaPlaybackService.onTogglePlayPause = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                if (ms?.isPlaying == true) engine.media.pause() else engine.media.play()
            }
        }
        MediaPlaybackService.onPlayCallback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.play()
            }
        }
        MediaPlaybackService.onPauseCallback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.pause()
            }
        }
        MediaPlaybackService.onNextTrack = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.nextTrack()
            }
        }
        MediaPlaybackService.onPreviousTrack = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.previousTrack()
            }
        }
        MediaPlaybackService.onSeekToCallback = { captured, requestedMs ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            val validatedMs = mediaCommandGateway.validateSeekTargetMs(
                capturedOwner = captured,
                liveOwner = live,
                isLiveActive = ms?.isActive == true,
                requestedPosMs = requestedMs,
            )
            if (validatedMs != null) {
                engine.media.seekTo(validatedMs)
            }
        }
        MediaPlaybackService.onStopPlayback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.stop()
            }
            mediaCommandGateway.clearOnTeardown()
        }
        MediaPlaybackService.onTeardownEnginePlayback = {
            engine.media.stop()
            mediaCommandGateway.clearOnTeardown()
        }
        val pipFilter = IntentFilter().apply {
            addAction(ACTION_PIP_TOGGLE_PLAY)
            addAction(ACTION_PIP_NEXT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, pipFilter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, pipFilter)
        }
        filterRuleStore.loadAsync { compiled ->
            appContainer.pushCompiledFilters(compiled)
        }
        // Initialize translation controller so tabManager receives its reference.
        appContainer.translationEnginePort
        downloadManagerInstance?.let { attachDownloadCollectors(it) }

        mediaScope.launch {
            combine(
                engine.media.state,
                settingsStore.state,
                tabManager.selectedTabId,
                inAppPipState,
            ) { ms, s, activeTabId, inApp ->
                listOf(ms, s, activeTabId, inApp)
            }.collect { values ->
                val ms = values[0] as MediaPlaybackState?
                val s = values[1] as BrowserSettings
                val activeTabId = values[2] as String?
                val inApp = values[3] as Boolean
                val mediaProfileLocked = isTabProfileLocked(ms?.tabId)
                if (inApp) {
                    if (ms?.isPrivate == true || mediaProfileLocked) {
                        clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                        clearInAppPipState()
                    } else if (ms == null || !ms.isActive || !ms.hasVideo) {
                        if (clearInAppPipRunnable == null) {
                            val r = Runnable {
                                clearInAppPipRunnable = null
                                val cur = engine.media.state.value
                                if (inAppPipState.value && (cur == null || cur.isPrivate || isTabProfileLocked(cur.tabId) || !cur.isActive || !cur.hasVideo)) {
                                    clearInAppPipState()
                                }
                            }
                            clearInAppPipRunnable = r
                            mainHandler.postDelayed(r, 450L)
                        }
                    } else {
                        clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                        clearInAppPipRunnable = null
                    }
                } else {
                    clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                    clearInAppPipRunnable = null
                }
                val rawSnapshot = if (mediaProfileLocked) null else buildServiceSnapshot(ms)
                val published = mediaCommandGateway.publishOrClear(
                    snapshot = rawSnapshot,
                    backgroundEnabled = s.backgroundAudioEnabled && !mediaProfileLocked,
                    isPipActive = (videoOnlyPresentation || inApp) && !mediaProfileLocked,
                )
                if (published != null && s.backgroundAudioEnabled && !published.owner.isPrivate && !mediaProfileLocked) {
                    if (published.isPlaying) {
                        maybeRequestNotificationPermission()
                    }
                    MediaPlaybackService.syncSnapshot(this@MainActivity, published)
                } else if ((!videoOnlyPresentation && !inApp) || ms?.isPrivate == true || mediaProfileLocked || ms == null || !ms.isActive) {
                    MediaPlaybackService.stop(this@MainActivity)
                }
                pipController.updateParams(if (mediaProfileLocked) null else ms, activeTabId)
            }
        }

        val initialProfileId = settingsStore.state.value.activeProfileId
        tabManager.activeProfileId = initialProfileId
        syncActiveProfileEngineContext(initialProfileId)

        val handleInitialIntent = shouldHandleInitialLaunchIntent(savedInstanceState != null)
        tabManager.loadInitialSnapshotAsync { selected ->
            val snapDt = SystemClock.elapsedRealtime() - startupOnCreateMs
            recordStartupStep("tabsLoaded", snapDt)
            if (handleInitialIntent) {
                handleViewIntent(intent)
            }
            attachActiveTabsIfReady()
            val selectedUrlNow = tabManager.currentState()?.url ?: selected?.url
            if (com.etched.browser.engineapi.StartupStateResolver.shouldStartEngineEarlyForSnapshot(
                    tabsLoaded = true,
                    selectedTabUrl = selectedUrlNow,
                    launchKind = startupLaunchKind,
                )
            ) {
                window.decorView.post { ensureEngineStarted("web_snapshot_ready") }
            }
            maybeReleaseSplash("tabs_loaded")
        }

        BgExecutors.io.execute {
            if (BuildConfig.DEBUG) {
                android.util.Log.d("etched.startup", "places.ioStart dt=${SystemClock.elapsedRealtime() - startupOnCreateMs}ms")
            }
            val initialPid = settingsStore.state.value.activeProfileId
            val loadedProfiles = placesDb.listProfiles()
            val resolvedPid = initialPid
                .takeIf { id -> loadedProfiles.any { it.id == id } }
                ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            val b = placesDb.listBookmarksForProfile(resolvedPid)
            val h = placesDb.listHistory(resolvedPid, 2_000)
            // One-time migration: legacy pinned shortcuts seed the Default profile only.
            val pinnedSeed = settingsStore.state.value.pinnedShortcuts
            if (pinnedSeed.isNotEmpty()) {
                placesDb.seedShortcutsIfEmpty(
                    com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    pinnedSeed.mapNotNull { url ->
                        com.etched.browser.engineapi.ShortcutRules.normalizeUrl(url)?.let { normalized ->
                            com.etched.browser.engineapi.ShortcutRecord.create(
                                title = com.etched.browser.engineapi.UrlParser.displayHost(normalized),
                                url = normalized,
                                nowMs = 0L,
                            )
                        }
                    },
                )
            }
            val shortcuts = placesDb.listShortcuts(resolvedPid)
            spacesStore.loadForProfile(resolvedPid)
            val d = downloadStore.readDownloads()
            if (BuildConfig.DEBUG) {
                android.util.Log.d("etched.startup", "places.ioDone dt=${SystemClock.elapsedRealtime() - startupOnCreateMs}ms")
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                profilesViewModel.onProfilesUpdated(loadedProfiles)
                tabManager.profileContextIdResolver = { pid ->
                    profilesViewModel.getActiveProfileContextId(pid)
                }
                tabManager.profileIdForContextIdResolver = { ctx ->
                    loadedProfiles.firstOrNull { it.contextId == ctx }?.id ?: ctx
                }
                val selectedTabNow = tabManager.selectedTabId.value?.let { sid ->
                    tabManager.tabs.value.firstOrNull { it.id == sid }
                }
                val needsProfileAlign = tabManager.activeProfileId != resolvedPid ||
                    (selectedTabNow != null && !selectedTabNow.isPrivate && selectedTabNow.profileId != resolvedPid)
                tabManager.activeProfileId = resolvedPid
                syncActiveProfileEngineContext(resolvedPid)
                if (activeProfileIdNow() != resolvedPid) {
                    settingsStore.update { it.copy(activeProfileId = resolvedPid) }
                }
                if (needsProfileAlign) {
                    tabManager.switchActiveProfile(resolvedPid)
                    attachActiveTabsIfReady()
                }
                placesViewModel.onProfilesAndPlacesRestored(b, h, shortcuts)
                val legacyItems = d.map { rec ->
                    DownloadItem(
                        id = rec.id,
                        url = rec.url,
                        filename = rec.fileName,
                        totalBytes = rec.bytesTotal,
                        bytesDownloaded = rec.bytesTotal.coerceAtLeast(0L),
                        status = if (rec.completed) DownloadStatus.COMPLETE else DownloadStatus.QUEUED,
                    )
                }
                downloadsViewModel.onLegacyDownloadsLoaded(legacyItems)
                initialPlacesLoaded = true
                val placesDt = SystemClock.elapsedRealtime() - startupOnCreateMs
                recordStartupStep("placesLoaded", placesDt)
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "places.mainApplied dt=${placesDt}ms")
                }
                maybeReleaseSplash("places_loaded")
            }
        }

            setContent {
                MainBrowserRoute()
            }
        } finally {
            Trace.endSection()
        }

        // Start GeckoRuntime immediately after frame scheduling without blocking draws.
        window.decorView.post { ensureEngineStarted("onCreate_post") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
        if (BuildConfig.DEBUG) {
            dispatchDebugSyncIntent(intent)
        }
    }

    internal fun applyEngineSettings() {
        settingsStore.migrateGpcDefaultOnce()
        val s = settingsStore.state.value
        engine.settings.setTrackingProtection(s.trackingProtection)
        engine.settings.setCookieBlockingPolicy(s.cookieBlockingPolicy)
        engine.settings.setDnsOverHttps(s.dohMode, s.dohProvider.resolveUri(s.dohCustomUrl))
        engine.settings.setHttpsOnly(s.httpsOnly)
        engine.settings.setGlobalPrivacyControl(s.gpcEnabled)
        engine.settings.setFingerprintingProtectionEnabled(s.fingerprintingProtectionEnabled)
        engine.settings.setWebRtcProtectionEnabled(s.webrtcProtectionEnabled)
        engine.settings.setStrictCertificatesEnabled(s.strictCertificatesEnabled)
        engine.settings.setLinkCleaningEnabled(s.linkCleaningEnabled)
        engine.settings.setPopupBlockingEnabled(s.popupBlockingEnabled)
        engine.extensions.setLocalFileInstallEnabled(s.installExtensionsFromFileEnabled)
        engine.settings.setRemoteDebuggingEnabled(s.remoteDebuggingEnabled)
        engine.settings.setAboutConfigEnabled(s.aboutConfigEnabled)
        engine.devTools.setEnabled(s.devToolsEnabled)
        appContainer.devToolsStore.setEnabled(s.devToolsEnabled)
        profileLockController.syncLockedProfiles(s.lockedProfileIds)
        engine.settings.setDarkThemePreference(
            if (s.forceDarkWeb) true
            else when (s.themeMode) {
                com.etched.browser.browser.ThemeMode.DARK,
                com.etched.browser.browser.ThemeMode.BLACK,
                -> true
                com.etched.browser.browser.ThemeMode.LIGHT -> false
                com.etched.browser.browser.ThemeMode.SYSTEM -> null
            },
        )
        engine.settings.setTextZoomPercent(s.textZoomPercent)
        engine.settings.setBackgroundAudioEnabled(s.backgroundAudioEnabled)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        themeRefreshTick++
        engine.refreshSystemLocales()
        backdropLifecycle.onConfigurationOrThemeChanged()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        pillGlassController.invalidate()
        overlayGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayBackdropState = overlayGlassController.state
        schedulePillBackdropCapture(60L)
        if (backdropSourceCreated && backdropLifecycle.isForeground &&
            tabManager.currentState()?.url != "about:blank"
        ) {
            mainHandler.postDelayed({
                if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                    overlayGlassController.onCaptureRequested()
                    overlayBackdropState = overlayGlassController.state
                    backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
                }
            }, 60L)
        }
    }

    internal fun buildViewportCallbacks(): ShellViewportCallbacks = ShellViewportCallbacks(
        onRevealPillRequest = { schedulePillBackdropCapture(0L) },
        onDynamicToolbarChanged = { reservationPx, clippingPx ->
            engine.setDynamicToolbar(reservationPx, clippingPx)
        },
        onSafeAreaInsetsChanged = { topPx, rightPx, bottomPx, leftPx ->
            engine.setSafeAreaInsets(topPx, rightPx, bottomPx, leftPx)
        },
        onBrowserChromeOwnsImeChanged = { ownsIme ->
            engine.setBrowserChromeOwnsIme(ownsIme)
        },
        onRegisterPullTouchHandler = { handler -> engine.pullGestureHandler = handler },
        onRegisterViewportTapHandler = { handler -> engine.onViewportTap = handler },
        onBackdropConsumersChanged = { pillActive, fullActive ->
            if (backdropSourceCreated) {
                backdropSource.setPillPeriodicActive(pillActive)
                backdropSource.setFullPeriodicActive(fullActive)
            }
        },
        onHomepageDrawn = {
            if (!initialHomepageDrawn) {
                initialHomepageDrawn = true
                val dt = SystemClock.elapsedRealtime() - startupOnCreateMs
                recordStartupStep("homepageDrawn", dt)
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "homepage.drawn dt=${dt}ms")
                }
                mainHandler.post { maybeReleaseSplash("homepage_drawn") }
            }
        },
    )

    override fun onDestroy() {
        securityPromptActive = false
        stopSplashAnimators(pendingSplashView)
        runCatching { pendingSplashView?.remove() }
        pendingSplashView = null
        runCatching { splashScreen.clearOnExitAnimationListener() }
        splashAnimDoneRunnable?.let(mainHandler::removeCallbacks)
        splashAnimDoneRunnable = null
        splashTimeoutRunnable?.let(mainHandler::removeCallbacks)
        splashTimeoutRunnable = null
        clearInAppPipState()
        preDrawStartListener?.let { listener ->
            runCatching { window.decorView.viewTreeObserver.removeOnPreDrawListener(listener) }
            preDrawStartListener = null
        }
        engine.clearActivityCallbacks(activityCallbackToken)
        engine.releaseViewsOwnedBy(this)
        appContainer.detachActivityBridge(activityUiBridge)
        profileLockController.onCancelUnlockPrompt = null
        staleAuthResetRunnable?.let(mainHandler::removeCallbacks)
        staleAuthResetRunnable = null
        profileBiometricBridge.cancelPagePrompt()
        if (backdropSourceCreated) backdropSource.destroy()
        if (!isChangingConfigurations) {
            engine.cancelAllPrompts()
        }
        mainHandler.removeCallbacksAndMessages(null)
        mediaScope.cancel()
        mediaCommandGateway.clearOnTeardown()
        MediaPlaybackService.clearCommandSinks()
        if (isFinishing) {
            MediaPlaybackService.stop(this)
        }
        if (::pipController.isInitialized) pipController.onDestroy()
        runCatching { unregisterReceiver(pipActionReceiver) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            wallpaperColorsListener?.let { listener ->
                runCatching {
                    WallpaperManager.getInstance(applicationContext).removeOnColorsChangedListener(listener)
                }
            }
            wallpaperColorsListener = null
        }
        pendingLocalExtensionCallback = null
        com.etched.browser.browser.LocalExtensionPackageValidator.cleanupStagingDir(
            java.io.File(cacheDir, "local_xpi_staging"),
        )
        super.onDestroy()
        if (BuildConfig.DEBUG) {
            runCatching {
                Class.forName("com.etched.browser.debug.DebugObjectWatcher")
                    .getMethod("watch", Any::class.java, String::class.java)
                    .invoke(null, this, "MainActivity")
            }
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notifPermissionRequested) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionRequested = true
            runCatching { requestNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipController.onModeChanged(isInPictureInPictureMode, newConfig, tabManager.selectedTabId.value)
    }

    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        pipController.onUiStateChanged(pipState, tabManager.selectedTabId.value)
    }

    override fun onPictureInPictureRequested(): Boolean =
        pipController.onPictureInPictureRequested(
            mediaState = engine.media.state.value,
            selectedTabId = tabManager.selectedTabId.value,
            switchToTab = { tabId -> tabManager.selectTab(tabId) },
        )

    override fun onUserLeaveHint() {
        val ms = engine.media.state.value
        if (!isInPictureInPictureMode &&
            !profileLockController.state.value.isLocked(activeProfileIdNow()) &&
            !isTabProfileLocked(ms?.tabId)
        ) {
            pipController.prepareAutomaticEntry(ms, tabManager.selectedTabId.value)
        }
        super.onUserLeaveHint()
    }

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY = "${BuildConfig.APPLICATION_ID}.pip.TOGGLE_PLAY"
        private const val ACTION_PIP_NEXT = "${BuildConfig.APPLICATION_ID}.pip.NEXT"
    }

    private var memoryBudgetConfigured = false

    override fun onStart() {
        super.onStart()
        if (!memoryBudgetConfigured) {
            memoryBudgetConfigured = true
            runCatching {
                val am = getSystemService(android.app.ActivityManager::class.java)
                if (am != null) {
                    val info = android.app.ActivityManager.MemoryInfo().also(am::getMemoryInfo)
                    tabManager.configureMemoryBudget(
                        lowRam = am.isLowRamDevice,
                        totalRamMiB = info.totalMem / (1024L * 1024L),
                        memoryClass = am.memoryClass,
                    )
                }
            }
        }
        tabManager.onAppVisibilityChanged(true, splitViewController.state.value.secondaryTabId)
        toastController.setForeground(true)
        settingsViewModel.onAppForegrounded()
        backdropLifecycle.onStart()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        runCatching {
            val wm = getSystemService(android.view.WindowManager::class.java)
            if (wm != null && crossWindowBlurListener == null) {
                val listener = java.util.function.Consumer<Boolean> { _ ->
                    themeRefreshTick++
                    backdropLifecycle.onConfigurationOrThemeChanged()
                    backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                    pillGlassController.invalidate()
                    overlayGlassController.invalidate()
                    pillBackdropState = pillGlassController.state
                    overlayBackdropState = overlayGlassController.state
                    maybeDispatchResumeBackdropCapture()
                }
                wm.addCrossWindowBlurEnabledListener(mainExecutor, listener)
                crossWindowBlurListener = listener
            }
        }
        maybeDispatchResumeBackdropCapture()
    }

    private fun syncActiveProfileEngineContext(
        profileId: String = settingsStore.state.value.activeProfileId,
    ) {
        val ctx = profilesViewModel.getActiveProfileContextId(profileId)
        engine.sitePermissions.setActiveContext(ctx)
        appContainer.syncShieldForActiveProfile(profileId, ctx)
    }

    override fun onResume() {
        super.onResume()
        syncActiveProfileEngineContext()
        ViewCompat.getRootWindowInsets(window.decorView)?.let(engine::onRootWindowInsetsChanged)
        ViewCompat.requestApplyInsets(window.decorView)
        pipController.reconcileOnResume(tabManager.selectedTabId.value)
        engine.onActivityResume(activityCallbackToken)
        settingsViewModel.onHostResumed()
        BgExecutors.io.execute {
            if (appContainer.isZenSyncConfigured) {
                appContainer.zenSyncManager.onAppForeground()
            }
        }
        backdropLifecycle.onResume()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        maybeDispatchResumeBackdropCapture()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        profileLockController.setInFront(hasFocus)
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
        backdropLifecycle.onWindowFocusChanged(hasFocus)
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        if (hasFocus) {
            ViewCompat.getRootWindowInsets(window.decorView)?.let(engine::onRootWindowInsetsChanged)
            ViewCompat.requestApplyInsets(window.decorView)
            maybeDispatchResumeBackdropCapture()
        }
    }

    /** Records exit/back diagnostics (no URLs) so unexpected closes are visible without a PC. */
    internal fun recordDiag(event: String) {
        val appCtx = applicationContext
        val now = System.currentTimeMillis()
        BgExecutors.io.execute {
            runCatching {
                val prefs = appCtx.getSharedPreferences("etched_diag", MODE_PRIVATE)
                prefs.edit()
                    .putString("last_event", event)
                    .putLong("last_event_ms", now)
                    .apply()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            profileLockController.lockAll(left = true, preserveActiveUnlock = true)
            if (activeProfileIdNow() in settingsStore.state.value.lockedProfileIds) {
                applyWindowPrivacyFlags(true)
            }
            toastController.setForeground(false)
        }
        settingsViewModel.onAppBackgrounded(isChangingConfigurations)
        downloadToastCoalescer.resetBurst()
        recordDiag("onStop finishing=$isFinishing changingConfigs=$isChangingConfigurations")
        crossWindowBlurListener?.let { listener ->
            runCatching { getSystemService(android.view.WindowManager::class.java)?.removeCrossWindowBlurEnabledListener(listener) }
            crossWindowBlurListener = null
        }
        backdropLifecycle.onStopOrTrimMemory(releaseBitmaps = true)
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        if (backdropSourceCreated) backdropSource.clear()
        thumbnailStore.trimMemory(aggressive = false)
        blurredThumbnailCache.trimMemory(aggressive = false)
        pillGlassController.invalidate()
        overlayGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayBackdropState = overlayGlassController.state
        captureCurrentThumbnail()
        engine.onActivityStop(activityCallbackToken, isChangingConfigurations)
        if (!isChangingConfigurations) {
            tabManager.finalizeAllPendingCloses()
            tabManager.archiveIdleTabsNow()
            tabManager.onAppVisibilityChanged(false, splitViewController.state.value.secondaryTabId)
            if (appContainer.isSpacesStoreInitialized) {
                BgExecutors.io.execute { spacesStore.flush() }
            }
        }
    }

    internal fun applyWindowPrivacyFlags(isSecureWindow: Boolean) {
        appContainer.devicePrivacyGuard.setScreenGuardOverride(this, isSecureWindow)
    }

    internal fun isTabProfileLocked(tabId: String?): Boolean {
        if (tabId.isNullOrBlank()) return false
        val tab = tabManager.tabs.value.firstOrNull { it.id == tabId } ?: return false
        if (tab.isPrivate) return false
        return profileLockController.state.value.isLocked(tab.profileId)
    }

    internal fun unlockProfile(profileId: String) {
        if (!profileBiometricBridge.isAvailable(this)) {
            profileLockController.reportDeviceLockUnavailable()
            return
        }
        profileLockController.onCancelUnlockPrompt = {
            runOnUiThread { profileBiometricBridge.cancelPagePrompt() }
        }
        val gen = profileLockController.beginAuth() ?: return
        val name = profilesViewModel.profileById(profileId)?.name ?: "profile"
        profileBiometricBridge.authenticate(
            activity = this,
            title = "Unlock $name",
            isPagePrompt = true,
        ) { ok, errorMessage ->
            staleAuthResetRunnable?.let(mainHandler::removeCallbacks)
            staleAuthResetRunnable = null
            if (profileLockController.finishUnlock(profileId, gen, ok, errorMessage)) {
                applyWindowPrivacyFlags(tabManager.currentState()?.isPrivate == true)
                placesViewModel.refreshForProfile(profileId)
                val deferred = pendingIntentWhenUnlocked
                pendingIntentWhenUnlocked = null
                if (deferred != null) {
                    handleViewIntent(deferred)
                }
            }
        }
    }

    internal fun requestSetAppLockEnabled(targetEnabled: Boolean) {
        if (!profileBiometricBridge.isAvailable(this)) {
            if (!targetEnabled) {
                profileLockController.reportDeviceLockUnavailable()
                toastController.show(
                    message = com.etched.browser.browser.ProfileLockController.NO_DEVICE_LOCK_MESSAGE,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            } else {
                toastController.show(
                    message = "Set up a screen lock in device settings first",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
            return
        }
        val gen = profileLockController.beginAuth() ?: return
        val title = if (targetEnabled) "Enable app lock" else "Disable app lock"
        profileBiometricBridge.authenticate(
            activity = this,
            title = title,
            isPagePrompt = false,
        ) { ok, errorMessage ->
            if (profileLockController.finishAuthAction(gen, ok)) {
                settingsStore.update { it.copy(appLockEnabled = targetEnabled) }
                if (!targetEnabled) {
                    profileLockController.setAppLockDisabled()
                }
                applyWindowPrivacyFlags(
                    tabManager.currentState()?.isPrivate == true ||
                        profileLockController.state.value.isLocked(activeProfileIdNow()),
                )
            } else if (!ok && errorMessage != null) {
                toastController.show(
                    message = errorMessage,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
    }

    internal fun requestSetProfileLocked(profileId: String, targetLocked: Boolean) {
        if (!profileBiometricBridge.isAvailable(this)) {
            if (!targetLocked) {
                profileLockController.reportDeviceLockUnavailable()
                toastController.show(
                    message = com.etched.browser.browser.ProfileLockController.NO_DEVICE_LOCK_MESSAGE,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            } else {
                toastController.show(
                    message = "Set up a screen lock in device settings first",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
            return
        }
        val gen = profileLockController.beginAuth() ?: return
        val name = profilesViewModel.profileById(profileId)?.name ?: "profile"
        val title = if (targetLocked) "Lock $name" else "Unlock settings for $name"
        profileBiometricBridge.authenticate(
            activity = this,
            title = title,
            isPagePrompt = false,
        ) { ok, errorMessage ->
            if (profileLockController.finishSetProfileLocked(profileId, targetLocked, gen, ok)) {
                profilesViewModel.onSetProfileLocked(profileId, targetLocked)
                if (targetLocked && profileId == activeProfileIdNow()) {
                    applyWindowPrivacyFlags(true)
                }
            } else if (!ok && errorMessage != null) {
                toastController.show(
                    message = errorMessage,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
    }

    internal fun requestDeleteProfile(profileId: String) {
        if (profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return
        val isLocked = profileLockController.state.value.isLocked(profileId) ||
            profileId in settingsStore.state.value.lockedProfileIds ||
            profilesViewModel.profileById(profileId)?.locked == true
        if (!isLocked) {
            performDeleteProfile(profileId)
            return
        }
        if (!profileBiometricBridge.isAvailable(this)) {
            profileLockController.reportDeviceLockUnavailable()
            toastController.show(
                message = com.etched.browser.browser.ProfileLockController.NO_DEVICE_LOCK_MESSAGE,
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
            return
        }
        val gen = profileLockController.beginAuth() ?: return
        val name = profilesViewModel.profileById(profileId)?.name ?: "profile"
        profileBiometricBridge.authenticate(
            activity = this,
            title = "Delete $name",
            isPagePrompt = false,
        ) { ok, errorMessage ->
            if (profileLockController.finishAuthAction(gen, ok)) {
                performDeleteProfile(profileId)
            } else if (!ok && errorMessage != null) {
                toastController.show(
                    message = errorMessage,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
    }

    private fun performDeleteProfile(profileId: String) {
        val targetCtx = profilesViewModel.getActiveProfileContextId(profileId)
        tabManager.purgeProfileTabs(profileId)
        appContainer.devToolsStore.clearForProfile(profileId)
        engine.storage.clearForContext(targetCtx)
        engine.sitePermissions.clearContext(targetCtx)
        faviconStore.clearProfile(profileId)
        downloadManagerInstance?.deleteForProfile(profileId)
        shieldViewModel.updateFilterConfig { it.withoutProfileAllowlist(profileId) }
        appLinkPreferenceStore.clearForProfile(profileId)
        spacesStore.deleteForProfile(profileId)
        val remainingLocked = settingsStore.state.value.lockedProfileIds - profileId
        settingsStore.update { it.copy(lockedProfileIds = remainingLocked) }
        profileLockController.syncLockedProfiles(remainingLocked)
        BgExecutors.io.execute {
            val removedApps = placesDb.listWebAppsForProfile(profileId)
            removedApps.forEach { com.etched.browser.browser.WebAppIconFetcher.deleteIcon(filesDir, it.id) }
            com.etched.browser.browser.WebAppShortcuts.disableWebAppShortcuts(
                applicationContext,
                removedApps.map { it.id },
            )
            placesDb.deleteProfileData(profileId)
            val all = placesDb.listProfiles()
            val remainingApps = placesDb.listAllWebApps()
            runOnUiThread {
                profilesViewModel.onProfilesUpdated(all)
                webAppsViewModel.onWebAppsUpdated(remainingApps)
                webAppIconsState = webAppIconsState.filterKeys { k -> removedApps.none { it.id == k } }
                if (settingsStore.state.value.activeProfileId == profileId) {
                    switchActiveProfile(com.etched.browser.engineapi.DEFAULT_PROFILE_ID)
                }
                toastController.show("Profile deleted", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
            }
        }
    }

    internal fun toggleSplitView() {
        if (profileLockController.state.value.isLocked(activeProfileIdNow())) return
        if (splitViewController.state.value.isActive) {
            exitSplitView()
            return
        }
        val primaryId = tabManager.selectedTabId.value ?: return
        val primary = tabManager.tabs.value.firstOrNull { it.id == primaryId } ?: return
        val candidate = tabManager.tabs.value.firstOrNull {
            it.id != primaryId && it.isPrivate == primary.isPrivate && it.profileId == primary.profileId
        }
        val secondaryId = candidate?.id ?: tabManager.openNewTab(
            url = tabManager.defaultNewTabUrl(),
            isPrivate = primary.isPrivate,
            profileId = primary.profileId,
        ).also {
            tabManager.selectTab(primaryId)
        }
        if (splitViewController.enter(primaryId, secondaryId)) {
            tabManager.attachSplitSecondary(secondaryId)
        }
    }

    internal fun focusSplitPane(pane: com.etched.browser.browser.SplitPane) {
        splitViewController.focus(pane)
    }

    private fun attachActiveTabsIfReady() {
        tabManager.attachSelectedIfReady()
        val split = splitViewController.state.value
        if (split.isActive) {
            split.secondaryTabId?.let { tabManager.attachSplitSecondary(it) }
        }
    }

    internal fun swapSplitPanes() {
        splitViewController.swap()
        val st = splitViewController.state.value
        val primaryId = st.primaryTabId
        val secondaryId = st.secondaryTabId
        if (st.isActive && primaryId != null && secondaryId != null) {
            tabManager.attachSplitSecondary(null)
            engine.detachSession()
            tabManager.selectTab(primaryId)
            tabManager.attachSplitSecondary(secondaryId)
        }
    }

    internal fun openSplitUrls(url1: String, url2: String) {
        val safe1 = com.etched.browser.engineapi.ExternalSyncUrlPolicy.sanitizeHttpUrl(url1) ?: return
        val safe2 = com.etched.browser.engineapi.ExternalSyncUrlPolicy.sanitizeHttpUrl(url2) ?: return
        val primaryId = tabManager.openNewTab(
            url = safe1,
            isPrivate = false,
            source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
        )
        val secondaryId = tabManager.openNewTab(
            url = safe2,
            isPrivate = false,
            source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
        )
        tabManager.selectTab(primaryId)
        if (splitViewController.enter(primaryId, secondaryId)) {
            tabManager.attachSplitSecondary(secondaryId)
        }
    }

    internal fun exitSplitView() {
        splitViewController.exit()
        tabManager.attachSplitSecondary(null)
        engine.destroySecondaryView()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= MemoryTrimLevels.LEGACY_RUNNING_CRITICAL) {
            if (backdropSourceCreated) backdropSource.clear()
            thumbnailStore.trimMemory(aggressive = true)
            blurredThumbnailCache.trimMemory(aggressive = true)
            faviconStore.trimMemory(aggressive = true)
            pillGlassController.invalidate()
            overlayGlassController.invalidate()
            pillBackdropState = pillGlassController.state
            overlayBackdropState = overlayGlassController.state
            if (backdropLifecycle.isForeground) {
                backdropLifecycle.onTrimMemoryWhileVisible()
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                maybeDispatchResumeBackdropCapture()
            } else {
                backdropLifecycle.onStopOrTrimMemory(releaseBitmaps = true)
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
            }
        }
        if (level >= MemoryTrimLevels.LEGACY_RUNNING_LOW) {
            thumbnailStore.trimMemory(aggressive = false)
            blurredThumbnailCache.trimMemory(aggressive = false)
            faviconStore.trimMemory(aggressive = false)
            tabManager.finalizeAllPendingCloses()
        }
        tabManager.onTrimMemory(level, splitViewController.state.value.secondaryTabId)
    }
}
