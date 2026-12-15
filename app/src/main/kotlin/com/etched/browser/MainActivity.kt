// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.Manifest
import android.app.DownloadManager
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BookmarksHtml
import com.etched.browser.browser.FaviconStore
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.DownloadStore
import com.etched.browser.browser.FilterRuleStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.coreui.EtchedBrowserShell
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurfaceController
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.enginegecko.GeckoEngine
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    private lateinit var settingsStore: BrowserSettingsStore
    private lateinit var engine: GeckoEngine
    private lateinit var tabStore: TabStore
    private lateinit var thumbnailStore: ThumbnailStore
    private lateinit var faviconStore: FaviconStore
    private lateinit var downloadStore: DownloadStore
    private lateinit var filterRuleStore: FilterRuleStore
    private lateinit var tabManager: TabManager
    private val placesDb by lazy { HistoryBookmarkDb(applicationContext) }

    private var overlaySnapshot by mutableStateOf<Bitmap?>(null)
    private var overlayBackdropArgb by mutableStateOf<Int?>(null)
    private var pillBackdropSnapshot by mutableStateOf<Bitmap?>(null)
    private var pillBackdropState by mutableStateOf(GlassBlurState.NONE)
    private var overlayBackdropState by mutableStateOf(GlassBlurState.NONE)
    private var activeScrollY by mutableIntStateOf(0)
    private val pillGlassController = GlassSurfaceController("pill")
    private val overlayGlassController = GlassSurfaceController("overlay")
    private var overlayCaptureSeq = 0L
    private var pillCaptureSeq = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pillCaptureRunnable: Runnable? = null
    private var themeRefreshTick by mutableStateOf(0)
    private var wallpaperColorsListener: WallpaperManager.OnColorsChangedListener? = null
    private var bookmarksState by mutableStateOf<List<BookmarkRecord>>(emptyList())
    private var historyState by mutableStateOf<List<HistoryRecord>>(emptyList())
    private var downloadsState by mutableStateOf<List<DownloadRecord>>(emptyList())
    private var pendingDownloadRequest by mutableStateOf<Triple<String, String, Long>?>(null)
    private var activeLinkPeek by mutableStateOf<LinkPeekRequest?>(null)
    private var castRoutesState by mutableStateOf<List<CastRouteInfo>>(emptyList())
    private var videoOnlyPresentation by mutableStateOf(false)
    private var snackbarMessage by mutableStateOf<String?>(null)
    private var notifPermissionRequested = false
    private val mediaScope = MainScope()
    private lateinit var pipController: MainActivityPictureInPictureController

    private val requestNotifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY -> {
                    if (engine.media.state.value?.isPlaying == true) engine.media.pause() else engine.media.play()
                }
                ACTION_PIP_NEXT -> engine.media.nextTrack()
            }
        }
    }

    private val exportBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
            if (uri != null) exportBookmarksTo(uri)
        }
    private val importBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBookmarksFrom(uri)
        }

    private fun exportBookmarksTo(uri: Uri) {
        BgExecutors.io.execute {
            val ok = runCatching {
                val html = BookmarksHtml.export(placesDb.listBookmarks())
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(html.toByteArray()) }
            }.isSuccess
            runOnUiThread {
                snackbarMessage = if (ok) "Bookmarks exported" else "Export failed"
            }
        }
    }

    private fun importBookmarksFrom(uri: Uri) {
        BgExecutors.io.execute {
            val added = runCatching {
                val html = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                placesDb.importBookmarks(BookmarksHtml.parse(html))
            }.getOrNull()
            val updated = placesDb.listBookmarks()
            runOnUiThread {
                bookmarksState = updated
                val msg = if (added == null) "Import failed" else "Imported $added bookmark${if (added == 1) "" else "s"}"
                snackbarMessage = msg
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
            )
            DebugOverlayWatcher.install(this)
        }

        Trace.beginSection("etched.shell")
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
                wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
                wallpaperColorsListener = listener
            }
        }
        settingsStore = BrowserSettingsStore(applicationContext)
        engine = GeckoEngine(applicationContext, BuildConfig.DEBUG)
        pipController = MainActivityPictureInPictureController(
            activity = this,
            engine = engine,
            isVideoOnlyPresentation = { videoOnlyPresentation },
            setVideoOnlyPresentation = { videoOnlyPresentation = it },
            togglePlayAction = ACTION_PIP_TOGGLE_PLAY,
            nextTrackAction = ACTION_PIP_NEXT,
        )
        engine.onViewportTouchUp = { schedulePillBackdropCapture(180L) }
        engine.onActiveScrollChanged = { _, scrollY ->
            activeScrollY = scrollY
            schedulePillBackdropCapture(150L)
        }
        MediaPlaybackService.onTogglePlayPause = {
            if (engine.media.state.value?.isPlaying == true) engine.media.pause() else engine.media.play()
        }
        MediaPlaybackService.onPlayCallback = { engine.media.play() }
        MediaPlaybackService.onPauseCallback = { engine.media.pause() }
        MediaPlaybackService.onNextTrack = { engine.media.nextTrack() }
        MediaPlaybackService.onPreviousTrack = { engine.media.previousTrack() }
        MediaPlaybackService.onStopPlayback = { engine.media.stop() }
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
        mediaScope.launch {
            combine(engine.media.state, settingsStore.state) { ms, s -> ms to s }
                .collect { (ms, s) ->
                    if (ms != null && ms.isActive && s.backgroundAudioEnabled) {
                        if (ms.isPlaying) {
                            maybeRequestNotificationPermission()
                            MediaPlaybackService.sync(
                                this@MainActivity,
                                ms.title,
                                ms.artist,
                                ms.album,
                                isPlaying = true,
                            )
                        } else if (!videoOnlyPresentation) {
                            MediaPlaybackService.updatePaused(
                                this@MainActivity,
                                ms.title,
                                ms.artist,
                                ms.album,
                            )
                        }
                    } else if (!videoOnlyPresentation) {
                        MediaPlaybackService.stop(this@MainActivity)
                    }
                    pipController.updateParams(ms, tabManager.selectedTabId.value)
                }
        }
        tabStore = TabStore(filesDir)
        thumbnailStore = ThumbnailStore(cacheDir)
        faviconStore = FaviconStore(cacheDir)
        downloadStore = DownloadStore(filesDir)
        filterRuleStore = FilterRuleStore(applicationContext, filesDir)
        filterRuleStore.loadAsync { compiled ->
            engine.settings.updateFilterRules(
                compiled.blockedDomains,
                compiled.blockedPatterns,
                compiled.allowlistedHosts,
            )
        }
        tabManager = TabManager(
            engine = engine,
            store = tabStore,
            thumbnails = thumbnailStore,
            settings = settingsStore,
            onFirstContentPaint = {
                window.decorView.postDelayed({ captureCurrentThumbnail() }, 450L)
                schedulePillBackdropCapture(80L)
            },
            onVisitRecorded = { url, title ->
                placesDb.recordVisit(url, title)
                val updatedHistory = placesDb.listHistory(50)
                runOnUiThread { historyState = updatedHistory }
                schedulePillBackdropCapture(100L)
            },
            onDownload = { url, fileName, bytes ->
                if (settingsStore.state.value.downloadAskEachTime) {
                    pendingDownloadRequest = Triple(url, fileName, bytes)
                } else {
                    enqueueSystemDownload(url, fileName, bytes)
                }
            },
            onLinkLongPressCallback = { req ->
                captureOverlayAndThumbnail()
                activeLinkPeek = req
                engine.openLinkPeek(req.url, isPrivate = tabManager.currentState()?.isPrivate == true)
            },
        )

        tabManager.loadInitialSnapshotAsync { selected ->
            tabManager.attachSelectedIfReady()
            thumbnailStore.preloadAsync(tabManager.tabs.value.map { it.id })
            handleViewIntent(intent)
        }

        BgExecutors.io.execute {
            val b = placesDb.listBookmarks()
            val h = placesDb.listHistory(50)
            val d = downloadStore.readDownloads()
            runOnUiThread {
                bookmarksState = b
                historyState = h
                downloadsState = d
            }
        }

        setContent {
            val settings by settingsStore.state.collectAsState()
            val tabs by tabManager.tabs.collectAsState()
            val selectedId by tabManager.selectedTabId.collectAsState()
            val runtimeMap by tabManager.runtimeStates.collectAsState()
            val closedTabs by tabManager.closedTabs.collectAsState()
            val archivedTabs by tabManager.archivedTabs.collectAsState()
            val undoTab by tabManager.undoBannerTab.collectAsState()
            val extensions by engine.extensions.extensions.collectAsState()
            val pendingPrompt by engine.extensions.pendingPrompt.collectAsState()
            val extensionInstallEvent by engine.extensions.installEvents.collectAsState()
            val sitePermissions by engine.sitePermissions.permissions.collectAsState()
            val pendingPermPrompt by engine.sitePermissions.pendingPrompt.collectAsState()
            val blockedRequests by engine.blockedRequests.collectAsState()
            val permissionRadarLog by engine.permissionRadarLog.collectAsState()
            val filterConfig by filterRuleStore.config.collectAsState()
            val syncingRemoteIds by filterRuleStore.syncingListIds.collectAsState()
            val popupTitle by engine.extensions.activePopupTitle.collectAsState()
            val peekState by engine.peekState.collectAsState()
            val mediaState by engine.media.state.collectAsState()
            val isFullscreen by engine.isFullscreen.collectAsState()
            val activeWebPrompt by engine.activeWebPrompt.collectAsState()
            val thumbnailsMap by thumbnailStore.bitmaps.collectAsState()
            val faviconsMap by faviconStore.icons.collectAsState()

            val currentState = selectedId?.let { runtimeMap[it] } ?: TabRuntimeState(tabId = "init")
            val isBookmarked = bookmarksState.any { it.url == currentState.url }

            EtchedBrowserShell(
                settings = settings,
                themeRefreshKey = themeRefreshTick,
                aboutInfo = EtchedAboutInfo(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    buildType = BuildConfig.BUILD_TYPE,
                    commitHash = BuildConfig.GIT_COMMIT,
                    geckoViewVersion = BuildConfig.GECKO_VERSION,
                    firefoxCompatVersion = BuildConfig.GECKO_VERSION.substringBefore('.'),
                    extensionsApiStatus = "Enabled (GeckoView WebExtensions)",
                ),
                tabs = tabs,
                selectedTabId = selectedId,
                currentState = currentState,
                closedTabs = closedTabs,
                archivedTabs = archivedTabs,
                undoTab = undoTab,
                bookmarks = bookmarksState,
                isBookmarked = isBookmarked,
                history = historyState,
                downloads = downloadsState,
                extensions = extensions,
                pendingExtensionPrompt = pendingPrompt,
                extensionInstallEvent = extensionInstallEvent,
                onDismissExtensionEvent = { engine.extensions.clearInstallEvent() },
                sitePermissions = sitePermissions,
                pendingSitePermissionPrompt = pendingPermPrompt,
                onSetSitePermission = { origin, type, allowed ->
                    engine.sitePermissions.setPermission(origin, type, allowed)
                },
                blockedRequests = blockedRequests,
                permissionRadarLog = permissionRadarLog,
                filterConfig = filterConfig,
                syncingRemoteIds = syncingRemoteIds,
                onUpdateFilterConfig = { transform ->
                    filterRuleStore.update(transform) { compiled ->
                        engine.settings.updateFilterRules(
                            compiled.blockedDomains,
                            compiled.blockedPatterns,
                            compiled.allowlistedHosts,
                        )
                    }
                },
                onAddRemoteList = { url, name, onError ->
                    filterRuleStore.addRemoteList(url, name) { result, compiled ->
                        if (compiled != null) {
                            engine.settings.updateFilterRules(
                                compiled.blockedDomains,
                                compiled.blockedPatterns,
                                compiled.allowlistedHosts,
                            )
                        }
                        runOnUiThread {
                            onError(result.exceptionOrNull()?.message)
                        }
                    }
                },
                onToggleRemoteList = { id, enabled ->
                    filterRuleStore.toggleRemoteList(id, enabled) { compiled ->
                        engine.settings.updateFilterRules(
                            compiled.blockedDomains,
                            compiled.blockedPatterns,
                            compiled.allowlistedHosts,
                        )
                    }
                },
                onRefreshRemoteList = { id ->
                    filterRuleStore.refreshRemoteList(id) { _, compiled ->
                        if (compiled != null) {
                            engine.settings.updateFilterRules(
                                compiled.blockedDomains,
                                compiled.blockedPatterns,
                                compiled.allowlistedHosts,
                            )
                        }
                    }
                },
                onRefreshAllRemoteLists = {
                    filterRuleStore.refreshAllRemoteLists { compiled ->
                        engine.settings.updateFilterRules(
                            compiled.blockedDomains,
                            compiled.blockedPatterns,
                            compiled.allowlistedHosts,
                        )
                    }
                },
                onRemoveRemoteList = { id ->
                    filterRuleStore.removeRemoteList(id) { compiled ->
                        engine.settings.updateFilterRules(
                            compiled.blockedDomains,
                            compiled.blockedPatterns,
                            compiled.allowlistedHosts,
                        )
                    }
                },
                onTestShieldUrl = { url -> filterRuleStore.testUrl(url) },
                activePopupTitle = popupTitle,
                overlaySnapshot = overlaySnapshot,
                pillBackdropSnapshot = pillBackdropSnapshot,
                pillBackdropState = pillBackdropState,
                overlayBackdropArgb = overlayBackdropArgb,
                glassDebugLines = if (BuildConfig.DEBUG || settings.showDebugOverlay) {
                    val now = System.currentTimeMillis()
                    listOf(pillGlassController, overlayGlassController).map { ctrl ->
                        val info = ctrl.snapshotInfo()
                        val ageMs = if (info.capturedAtMs > 0L) now - info.capturedAtMs else -1L
                        "${info.surfaceName}: ${info.state} age=${ageMs}ms null=${info.nullCount} rec=${info.recycledCount}"
                    }
                } else {
                    emptyList()
                },
                activeScrollY = activeScrollY,
                onRevealPillRequest = { schedulePillBackdropCapture(0L) },
                onRegisterPullTouchHandler = { handler -> engine.onPullTouchEvent = handler },
                thumbnailProvider = { id -> thumbnailsMap[id] ?: thumbnailStore.getCached(id) },
                // Reading faviconsMap subscribes the caller, so icons appear once loaded.
                faviconFor = { url -> faviconsMap.let { faviconStore.iconFor(url) } },
                onToggleReader = { engine.toggleReaderMode() },
                onImportBookmarks = { importBookmarksLauncher.launch(arrayOf("text/html", "text/plain", "application/octet-stream")) },
                onExportBookmarks = { exportBookmarksLauncher.launch("bookmarks.html") },
                onSetBookmarkFolder = { url, folder ->
                    BgExecutors.io.execute {
                        placesDb.setBookmarkFolder(url, folder)
                        val updated = placesDb.listBookmarks()
                        runOnUiThread { bookmarksState = updated }
                    }
                },
                onCaptureOverlaySnapshot = {
                    captureOverlayAndThumbnail()
                    thumbnailStore.preloadAsync(tabManager.tabs.value.map { it.id })
                },
                onSelectTab = { id ->
                    captureCurrentThumbnail()
                    activeScrollY = 0
                    tabManager.selectTab(id)
                    schedulePillBackdropCapture(120L)
                },
                onCloseTab = { tabManager.closeTab(it) },
                onTogglePinTab = { tabManager.togglePinTab(it) },
                onUndoClose = { tabManager.undoLastClose() },
                onReopenClosed = { tabManager.reopenClosedTab(it) },
                onRestoreArchived = { tabManager.restoreArchivedTab(it) },
                onNewTab = { priv ->
                    pillGlassController.invalidate()
                    pillBackdropState = pillGlassController.state
                    tabManager.openNewTab(tabManager.defaultNewTabUrl(), priv)
                },
                onNavigate = {
                    tabManager.navigateCurrent(it)
                },
                onBack = { tabManager.currentSession()?.goBack() },
                onForward = { tabManager.currentSession()?.goForward() },
                onReloadOrStop = {
                    val s = tabManager.currentSession()
                    if (currentState.isLoading) s?.stop() else s?.reload()
                },
                onCopyLink = {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("URL", currentState.url))
                    snackbarMessage = "Link copied"
                },
                onShare = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, currentState.title)
                        putExtra(Intent.EXTRA_TEXT, currentState.url)
                    }
                    startActivity(Intent.createChooser(send, currentState.title))
                },
                onToggleBookmark = {
                    BgExecutors.io.execute {
                        if (isBookmarked) placesDb.removeBookmark(currentState.url)
                        else placesDb.addBookmark(currentState.url, currentState.title)
                        val updated = placesDb.listBookmarks()
                        runOnUiThread { bookmarksState = updated }
                    }
                },
                onDeleteBookmark = { url ->
                    BgExecutors.io.execute {
                        placesDb.removeBookmark(url)
                        val updated = placesDb.listBookmarks()
                        runOnUiThread { bookmarksState = updated }
                    }
                },
                onRenameBookmark = { url, newTitle ->
                    BgExecutors.io.execute {
                        placesDb.updateBookmarkTitle(url, newTitle)
                        val updated = placesDb.listBookmarks()
                        runOnUiThread { bookmarksState = updated }
                    }
                },
                onDeleteHistory = { url ->
                    BgExecutors.io.execute {
                        placesDb.deleteHistory(url)
                        val updated = placesDb.listHistory(50)
                        runOnUiThread { historyState = updated }
                    }
                },
                onOpenSystemDownloads = {
                    runCatching {
                        startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                    }
                },
                pendingDownloadFileName = pendingDownloadRequest?.second,
                onConfirmPendingDownload = {
                    val req = pendingDownloadRequest
                    pendingDownloadRequest = null
                    if (req != null) enqueueSystemDownload(req.first, req.second, req.third)
                },
                onDismissPendingDownload = { pendingDownloadRequest = null },
                onFindInPage = { q, fwd -> tabManager.currentSession()?.findInPage(q, fwd) },
                onClearFind = { tabManager.currentSession()?.clearFind() },
                onToggleDesktop = { tabManager.currentSession()?.setDesktopMode(it) },
                onUpdateSettings = { transform ->
                    settingsStore.update(transform)
                    applyEngineSettings()
                },
                onClearData = { opts, range ->
                    engine.storage.clear(opts) {
                        if (com.etched.browser.engineapi.ClearDataOption.HISTORY in opts) {
                            BgExecutors.io.execute {
                                val cutoff = range.windowMs?.let { System.currentTimeMillis() - it }
                                if (cutoff == null) {
                                    placesDb.clearHistory()
                                } else {
                                    placesDb.clearHistorySince(cutoff)
                                }
                                val remaining = placesDb.listHistory(50)
                                runOnUiThread { historyState = remaining }
                            }
                        }
                    }
                },
                onInstallUBlock = { cb -> engine.extensions.installUBlockOrigin(cb) },
                onInstallExtensionUrl = { url, cb -> engine.extensions.installFromUrl(url, cb) },
                onSetExtensionEnabled = { id, en -> engine.extensions.setEnabled(id, en) },
                onSetExtensionPrivate = { id, priv -> engine.extensions.setAllowedInPrivate(id, priv) },
                onSetExtensionPinned = { id, pin -> engine.extensions.setPinned(id, pin) },
                onUpdateExtension = { id -> engine.extensions.update(id) },
                onOpenExtensionOptions = { id -> engine.extensions.openOptions(id) },
                onRefreshExtensions = { engine.extensions.refresh() },
                onTriggerExtensionAction = { id -> engine.extensions.triggerAction(id) },
                onRemoveExtension = { id -> engine.extensions.uninstall(id) },
                onCloseAllTabs = { priv -> tabManager.closeAllTabs(priv) },
                activeLinkPeek = activeLinkPeek,
                peekState = peekState,
                onOpenPeekInTab = { url ->
                    activeLinkPeek = null
                    engine.closeLinkPeek()
                    tabManager.openNewTab(url, isPrivate = currentState.isPrivate)
                },
                onOpenPeekInBackground = { url ->
                    val currentId = selectedId
                    activeLinkPeek = null
                    engine.closeLinkPeek()
                    tabManager.openNewTab(url, isPrivate = currentState.isPrivate)
                    if (currentId != null) tabManager.selectTab(currentId)
                },
                onDismissLinkPeek = {
                    activeLinkPeek = null
                    engine.closeLinkPeek()
                },
                peekContentSlot = {
                    AndroidView(
                        factory = { ctx -> engine.createPeekView(ctx) },
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                mediaState = mediaState,
                castRoutes = castRoutesState,
                isInPipMode = videoOnlyPresentation,
                isFullscreen = isFullscreen,
                onExitFullscreen = { engine.exitFullscreen() },
                onVideoBoundsChanged = { pipController.onVideoBoundsChanged(it) },
                onFocusMediaTab = { tabId -> tabManager.selectTab(tabId) },
                onMediaTogglePlayPause = {
                    if (mediaState?.isPlaying == true) engine.media.pause() else engine.media.play()
                },
                onMediaNext = { engine.media.nextTrack() },
                onMediaStop = {
                    engine.media.stop()
                    MediaPlaybackService.stop(this@MainActivity)
                },
                onEnterPip = {
                    pipController.requestPictureInPicture(
                        mediaState = engine.media.state.value,
                        selectedTabId = tabManager.selectedTabId.value,
                        switchToTab = { tabId -> tabManager.selectTab(tabId) },
                    )
                },
                onRefreshCastRoutes = {
                    castRoutesState = CastHelper.listRoutes(this@MainActivity)
                },
                onSelectCastRoute = { routeId ->
                    CastHelper.selectRoute(this@MainActivity, routeId)
                    castRoutesState = CastHelper.listRoutes(this@MainActivity)
                },
                onOpenSystemCast = { CastHelper.openSystemCastSettings(this@MainActivity) },
                onDismissPopup = {
                    engine.clearPopupView()
                    engine.extensions.dismissPopup()
                },
                snackbarMessage = snackbarMessage,
                onDismissSnackbar = { snackbarMessage = null },
                activeWebPrompt = activeWebPrompt,
                onCompleteWebPrompt = { id, outcome -> engine.completeWebPrompt(id, outcome) },
                popupContentSlot = {
                    AndroidView(
                        factory = { ctx -> engine.createPopupView(ctx) },
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                engineContentSlot = {
                    AndroidView(
                        factory = { ctx -> engine.createMainView(ctx) },
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        }
        Trace.endSection()

        // Start GeckoRuntime right after first frame is scheduled
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                decor.post {
                    engine.start {
                        applyEngineSettings()
                        tabManager.attachSelectedIfReady()
                    }
                }
                return true
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    private fun enqueueSystemDownload(url: String, fileName: String, totalBytes: Long) {
        val loc = settingsStore.state.value.downloadLocation
        val subPath = if (loc == "Downloads/Etched") "Etched/$fileName" else fileName
        runCatching {
            val dm = getSystemService(DOWNLOAD_SERVICE) as? DownloadManager
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, subPath)
            dm?.enqueue(req)
        }
        val rec = DownloadRecord(UUID.randomUUID().toString(), fileName, url, totalBytes, completed = true)
        val updated = downloadsState + rec
        downloadsState = updated
        BgExecutors.io.execute { downloadStore.writeDownloads(updated) }
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.dataString ?: return
            tabManager.openNewTab(url, isPrivate = false)
        }
    }

    private fun applyEngineSettings() {
        val s = settingsStore.state.value
        engine.settings.setTrackingProtection(s.trackingProtection)
        engine.settings.setCookieBlockingPolicy(s.cookieBlockingPolicy)
        engine.settings.setDnsOverHttps(s.dohMode, s.dohProvider.resolveUri(s.dohCustomUrl))
        engine.settings.setHttpsOnly(s.httpsOnly)
        engine.settings.setGlobalPrivacyControl(s.gpcEnabled)
        engine.settings.setDarkThemePreference(
            if (s.forceDarkWeb) true
            else when (s.themeMode) {
                com.etched.browser.browser.ThemeMode.DARK -> true
                com.etched.browser.browser.ThemeMode.LIGHT -> false
                com.etched.browser.browser.ThemeMode.SYSTEM -> null
            },
        )
        engine.settings.setTextZoomPercent(s.textZoomPercent)
        engine.settings.setBackgroundAudioEnabled(s.backgroundAudioEnabled)
    }

    private fun schedulePillBackdropCapture(delayMs: Long = 150L) {
        pillCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            val activeUrl = tabManager.currentState()?.url
            if (activeUrl == null || activeUrl == "about:blank") {
                pillGlassController.invalidate()
                pillBackdropState = pillGlassController.state
                return@Runnable
            }
            val seq = ++pillCaptureSeq
            pillGlassController.onCaptureRequested()
            pillBackdropState = pillGlassController.state
            capturePillRegionWithRetry(seq)
        }
        pillCaptureRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun capturePillRegionWithRetry(seq: Long) {
        val isTopToolbar = settingsStore.state.value.toolbarPosition == com.etched.browser.browser.ToolbarPosition.TOP
        engine.captureVisiblePixels { bmp ->
            if (bmp == null) {
                val shouldRetry = pillGlassController.onCaptureFailed()
                pillBackdropState = pillGlassController.state
                if (shouldRetry && seq == pillCaptureSeq) {
                    window.decorView.post { capturePillRegionWithRetry(seq) }
                }
                return@captureVisiblePixels
            }
            BgExecutors.io.execute {
                if (bmp.isRecycled) return@execute
                val cropH = (bmp.height * 0.16f).toInt().coerceIn(1, bmp.height)
                val cropY = if (isTopToolbar) 0 else (bmp.height - cropH).coerceAtLeast(0)
                val cropped = Bitmap.createBitmap(bmp, 0, cropY, bmp.width, cropH)
                bmp.recycle()
                val dw = (cropped.width / 8).coerceAtLeast(1)
                val dh = (cropped.height / 8).coerceAtLeast(1)
                val downscaled = Bitmap.createScaledBitmap(cropped, dw, dh, true)
                if (downscaled !== cropped) cropped.recycle()
                runOnUiThread {
                    if (seq == pillCaptureSeq) {
                        val old = pillBackdropSnapshot
                        pillBackdropSnapshot = downscaled
                        pillGlassController.onCaptureSucceeded(System.currentTimeMillis())
                        pillBackdropState = pillGlassController.state
                        if (old != null && old !== downscaled && !old.isRecycled) {
                            mainHandler.postDelayed({ if (!old.isRecycled) old.recycle() }, 250L)
                        }
                    } else if (!downscaled.isRecycled) {
                        downscaled.recycle()
                    }
                }
            }
        }
    }

    private fun captureOverlayAndThumbnail() {
        val seq = ++overlayCaptureSeq
        val activeUrl = tabManager.currentState()?.url
        if (activeUrl == "about:blank") {
            overlayGlassController.invalidate()
            overlayBackdropState = overlayGlassController.state
            overlayBackdropArgb = null
            return
        }
        val id = tabManager.selectedTabId.value
        val requestStartMs = SystemClock.uptimeMillis()
        overlayGlassController.onCaptureRequested()
        overlayBackdropState = overlayGlassController.state
        captureOverlayPixelsWithRetry(seq, id, requestStartMs)
    }

    private fun captureOverlayPixelsWithRetry(seq: Long, tabId: String?, requestStartMs: Long) {
        engine.captureVisiblePixels { bmp ->
            if (bmp == null) {
                val shouldRetry = overlayGlassController.onCaptureFailed()
                overlayBackdropState = overlayGlassController.state
                if (shouldRetry && seq == overlayCaptureSeq) {
                    window.decorView.post { captureOverlayPixelsWithRetry(seq, tabId, requestStartMs) }
                }
                return@captureVisiblePixels
            }
            BgExecutors.io.execute {
                if (bmp.isRecycled) return@execute
                // Copy full-resolution capture for the tab switcher BEFORE downscaling to 1/4 for blur.
                val fullThumbCopy = if (tabId != null) {
                    val spec = com.etched.browser.browser.ThumbnailStore.computePortraitDimensions(bmp.width, bmp.height)
                    val cropped = if (spec.cropHeight < bmp.height) {
                        Bitmap.createBitmap(bmp, 0, 0, bmp.width, spec.cropHeight)
                    } else {
                        bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
                    }
                    if (cropped !== null && spec.targetWidth < cropped.width) {
                        val scaled = Bitmap.createScaledBitmap(cropped, spec.targetWidth, spec.targetHeight, true)
                        if (scaled !== cropped && !cropped.isRecycled) cropped.recycle()
                        scaled
                    } else {
                        cropped
                    }
                } else {
                    null
                }
                val dw = (bmp.width / 4).coerceAtLeast(1)
                val dh = (bmp.height / 4).coerceAtLeast(1)
                val downscaled = Bitmap.createScaledBitmap(bmp, dw, dh, true)
                if (downscaled !== bmp) bmp.recycle()
                if (tabId != null && fullThumbCopy != null && !fullThumbCopy.isRecycled) {
                    tabManager.saveThumbnail(tabId, fullThumbCopy)
                }
                val avgArgb = sampleBottomHalfAverageArgb(downscaled)
                if (SystemClock.uptimeMillis() - requestStartMs <= 1500L) {
                    runOnUiThread {
                        if (seq == overlayCaptureSeq) {
                            val old = overlaySnapshot
                            overlaySnapshot = downscaled
                            overlayBackdropArgb = avgArgb
                            overlayGlassController.onCaptureSucceeded(System.currentTimeMillis())
                            overlayBackdropState = overlayGlassController.state
                            if (old != null && old !== downscaled && !old.isRecycled) {
                                mainHandler.postDelayed({ if (!old.isRecycled) old.recycle() }, 250L)
                            }
                        } else if (!downscaled.isRecycled) {
                            downscaled.recycle()
                        }
                    }
                } else if (!downscaled.isRecycled) {
                    downscaled.recycle()
                }
            }
        }
    }

    private fun sampleBottomHalfAverageArgb(bmp: Bitmap): Int? {
        val startY = bmp.height / 2
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = (bmp.width / 8).coerceAtLeast(1)
        val stepY = ((bmp.height - startY) / 8).coerceAtLeast(1)
        var y = startY
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return null
        val r = (rSum / count).toInt().coerceIn(0, 255)
        val g = (gSum / count).toInt().coerceIn(0, 255)
        val b = (bSum / count).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun captureCurrentThumbnail() {
        val id = tabManager.selectedTabId.value ?: return
        engine.captureVisiblePixels { bmp ->
            if (bmp != null) tabManager.saveThumbnail(id, bmp)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        themeRefreshTick++
        pillGlassController.invalidate()
        overlayGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayBackdropState = overlayGlassController.state
        schedulePillBackdropCapture(60L)
    }

    override fun onDestroy() {
        engine.cancelAllPrompts()
        mediaScope.cancel()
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
        super.onDestroy()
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

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!isInPictureInPictureMode) {
            pipController.prepareAutomaticEntry(engine.media.state.value, tabManager.selectedTabId.value)
        }
    }

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY = "com.etched.browser.pip.TOGGLE_PLAY"
        private const val ACTION_PIP_NEXT = "com.etched.browser.pip.NEXT"
    }

    override fun onResume() {
        super.onResume()
        pipController.reconcileOnResume(tabManager.selectedTabId.value)
        engine.onActivityResume()
    }

    override fun onStop() {
        super.onStop()
        captureCurrentThumbnail()
        engine.onActivityStop()
        tabManager.finalizeAllPendingCloses()
        tabManager.archiveIdleTabsNow()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            tabManager.finalizeAllPendingCloses()
        }
    }
}
