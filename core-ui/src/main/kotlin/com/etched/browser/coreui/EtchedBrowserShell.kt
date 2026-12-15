// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.blur
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.ImmersiveScrollingMode
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.coreui.components.CastRouteSheet
import com.etched.browser.coreui.components.PillAutoHideController
import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.PullRefreshUiState
import com.etched.browser.coreui.components.PullToRefreshStateMachine
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.FloatingPillBar
import com.etched.browser.coreui.components.MediaMiniPlayer
import com.etched.browser.coreui.components.PipVideoViewportHost
import com.etched.browser.coreui.screens.ClearDataScreen
import com.etched.browser.coreui.screens.CommandSheet
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.screens.ExtensionInstallPromptDialog
import com.etched.browser.coreui.screens.ExtensionsScreen
import com.etched.browser.coreui.screens.LinkPeekSheet
import com.etched.browser.coreui.screens.OmniboxOverlay
import com.etched.browser.coreui.screens.OnboardingScreen
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.coreui.screens.SettingsScreen
import com.etched.browser.coreui.screens.SitePanelSheet
import com.etched.browser.coreui.screens.StartPage
import com.etched.browser.coreui.screens.TabSwitcherScreen
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedRolePalette
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

enum class EtchedOverlay {
    NONE,
    OMNIBOX,
    MENU,
    TAB_SWITCHER,
    SETTINGS,
    EXTENSIONS,
    SITE_PANEL,
    CLEAR_DATA,
    ONBOARDING,
}

@Composable
fun EtchedBrowserShell(
    settings: BrowserSettings,
    paletteOverride: EtchedRolePalette? = null,
    themeRefreshKey: Int = 0,
    initialOverlay: EtchedOverlay? = null,
    initialSettingsPage: SettingsDestination = SettingsDestination.MAIN,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    tabs: List<TabRecord>,
    selectedTabId: String?,
    currentState: TabRuntimeState,
    closedTabs: List<ClosedTabRecord>,
    archivedTabs: List<ArchivedTabRecord>,
    undoTab: TabRecord?,
    bookmarks: List<BookmarkRecord>,
    isBookmarked: Boolean,
    history: List<HistoryRecord>,
    downloads: List<DownloadRecord>,
    extensions: List<ExtensionInfo>,
    pendingExtensionPrompt: ExtensionInstallPrompt?,
    extensionInstallEvent: ExtensionInstallEvent? = null,
    onDismissExtensionEvent: () -> Unit = {},
    sitePermissions: List<SitePermissionRecord> = emptyList(),
    pendingSitePermissionPrompt: SitePermissionPrompt? = null,
    onSetSitePermission: (String, SitePermissionType, Boolean) -> Unit = { _, _, _ -> },
    blockedRequests: Map<String, List<BlockedRequestEvent>> = emptyMap(),
    permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    filterConfig: FilterRuleConfig = FilterRuleConfig(),
    syncingRemoteIds: Set<String> = emptySet(),
    onUpdateFilterConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit = {},
    onAddRemoteList: (url: String, name: String, onError: (String?) -> Unit) -> Unit = { _, _, _ -> },
    onToggleRemoteList: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onRefreshRemoteList: (id: String) -> Unit = {},
    onRefreshAllRemoteLists: () -> Unit = {},
    onRemoveRemoteList: (id: String) -> Unit = {},
    onTestShieldUrl: (String) -> String? = { null },
    activePopupTitle: String?,
    @Suppress("UNUSED_PARAMETER") coldStartThumb: Bitmap? = null,
    @Suppress("UNUSED_PARAMETER") showColdStartThumb: Boolean = false,
    overlaySnapshot: Bitmap?,
    pillBackdropSnapshot: Bitmap? = null,
    pillBackdropState: GlassBlurState = GlassBlurState.READY,
    overlayBackdropArgb: Int? = null,
    glassDebugLines: List<String> = emptyList(),
    activeScrollY: Int = 0,
    onRevealPillRequest: () -> Unit = {},
    onRegisterPullTouchHandler: (((Int, Float, Float, Boolean) -> Unit)?) -> Unit = {},
    thumbnailProvider: (String) -> Bitmap?,
    onCaptureOverlaySnapshot: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTogglePinTab: (String) -> Unit = {},
    onUndoClose: () -> Unit,
    onReopenClosed: (String?) -> Unit,
    onRestoreArchived: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDeleteBookmark: (String) -> Unit = {},
    onRenameBookmark: (String, String) -> Unit = { _, _ -> },
    onSetBookmarkFolder: (String, String) -> Unit = { _, _ -> },
    onImportBookmarks: () -> Unit = {},
    onExportBookmarks: () -> Unit = {},
    onToggleReader: () -> Unit = {},
    faviconFor: (String) -> Bitmap? = { null },
    onDeleteHistory: (String) -> Unit = {},
    onOpenSystemDownloads: () -> Unit = {},
    pendingDownloadFileName: String? = null,
    onConfirmPendingDownload: () -> Unit = {},
    onDismissPendingDownload: () -> Unit = {},
    onFindInPage: (String, Boolean) -> Unit,
    onClearFind: () -> Unit,
    onToggleDesktop: (Boolean) -> Unit,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onInstallExtensionUrl: (String, (Result<ExtensionInfo>) -> Unit) -> Unit,
    onSetExtensionEnabled: (String, Boolean) -> Unit,
    onSetExtensionPrivate: (String, Boolean) -> Unit,
    onSetExtensionPinned: (String, Boolean) -> Unit,
    onUpdateExtension: (String) -> Unit,
    onOpenExtensionOptions: (String) -> Unit,
    onRefreshExtensions: () -> Unit = {},
    onTriggerExtensionAction: (String) -> Unit,
    onRemoveExtension: (String) -> Unit,
    onCloseAllTabs: (Boolean) -> Unit = {},
    activeLinkPeek: LinkPeekRequest? = null,
    peekState: TabRuntimeState = TabRuntimeState(tabId = "peek"),
    onOpenPeekInTab: (String) -> Unit = {},
    onOpenPeekInBackground: (String) -> Unit = {},
    onDismissLinkPeek: () -> Unit = {},
    peekContentSlot: @Composable () -> Unit = {},
    mediaState: MediaPlaybackState? = null,
    castRoutes: List<CastRouteInfo> = emptyList(),
    isInPipMode: Boolean = false,
    isFullscreen: Boolean = false,
    onExitFullscreen: () -> Unit = {},
    onVideoBoundsChanged: (android.graphics.Rect) -> Unit = {},
    onFocusMediaTab: (String) -> Unit = {},
    onMediaTogglePlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onMediaStop: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onRefreshCastRoutes: () -> Unit = {},
    onSelectCastRoute: (String) -> Unit = {},
    onOpenSystemCast: () -> Unit = {},
    onDismissPopup: () -> Unit,
    popupContentSlot: @Composable () -> Unit,
    engineContentSlot: @Composable () -> Unit,
) {
    var overlay by remember(settings.onboardingCompleted, initialOverlay) {
        mutableStateOf(
            initialOverlay ?: if (settings.onboardingCompleted) EtchedOverlay.NONE else EtchedOverlay.ONBOARDING,
        )
    }
    var switcherInitialArchive by remember { mutableStateOf(false) }
    var settingsPageOverride by remember(initialSettingsPage) { mutableStateOf(initialSettingsPage) }
    var initialExtensionDetailId by remember { mutableStateOf<String?>(null) }
    var showCastSheet by remember { mutableStateOf(false) }

    val activeTabs = tabs.filter { it.isPrivate == currentState.isPrivate }
    val pillHaze = rememberHazeState()
    val isStartPage = currentState.url == "about:blank"
    val isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP
    val resolvedSearchEngine = SearchEngine.resolve(
        settings.searchEngineId,
        settings.customSearchName,
        settings.customSearchUrlTemplate,
    )
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = rememberAnimationsEnabled()
    val hideChrome = isInPipMode || isFullscreen
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { 24.dp.toPx() }
    val revealThresholdPx = with(density) { 12.dp.toPx() }
    val autoHideController = remember(hideThresholdPx, revealThresholdPx) {
        PillAutoHideController(hideThresholdPx = hideThresholdPx, revealThresholdPx = revealThresholdPx)
    }
    var pillHidden by remember { mutableStateOf(false) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val autoHideEnabled = settings.immersiveScrolling != ImmersiveScrollingMode.OFF && !isStartPage
    val pillHideBlocked = hideChrome ||
        overlay != EtchedOverlay.NONE ||
        imeVisible ||
        activePopupTitle != null ||
        showCastSheet ||
        activeLinkPeek != null ||
        pendingSitePermissionPrompt != null ||
        pendingExtensionPrompt != null ||
        pendingDownloadFileName != null

    LaunchedEffect(selectedTabId, currentState.isLoading) {
        if (currentState.isLoading) {
            autoHideController.reveal()
            pillHidden = false
        }
    }
    LaunchedEffect(selectedTabId) {
        autoHideController.resetForTabOrNavigation()
        pillHidden = false
    }
    LaunchedEffect(activeScrollY, autoHideEnabled, pillHideBlocked) {
        val nextHidden = autoHideController.onScrollY(
            newScrollY = activeScrollY,
            enabled = autoHideEnabled,
            blockedByUi = pillHideBlocked,
        )
        if (pillHidden != nextHidden) {
            if (!nextHidden) onRevealPillRequest()
            pillHidden = nextHidden
        }
    }

    val pullThresholdPx = with(density) { 72.dp.toPx() }
    val pullTouchSlopPx = with(density) { 10.dp.toPx() }
    val pullMaxNudgePx = with(density) { 24.dp.toPx() }
    val pullStateMachine = remember(pullThresholdPx, pullTouchSlopPx) {
        PullToRefreshStateMachine(thresholdPx = pullThresholdPx, touchSlopPx = pullTouchSlopPx)
    }
    var pullUiState by remember { mutableStateOf(PullRefreshUiState()) }
    var refreshObservedLoading by remember { mutableStateOf(false) }

    DisposableEffect(pullStateMachine, settings.pullToRefreshEnabled, isStartPage, pillHideBlocked) {
        val pullAllowed = settings.pullToRefreshEnabled && !isStartPage && !pillHideBlocked
        onRegisterPullTouchHandler { action, dx, dy, canPullAtTop ->
            if (!pullAllowed) {
                pullUiState = pullStateMachine.onCancel()
                return@onRegisterPullTouchHandler
            }
            when (action) {
                MotionEvent.ACTION_DOWN -> {
                    pullUiState = pullStateMachine.onDown(canPullAtTop = canPullAtTop, enabled = true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val next = pullStateMachine.onMove(dx, dy, canPullAtTop)
                    pullUiState = next
                    if (next.justArmed) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (next.phase == PullRefreshPhase.PULLING || next.phase == PullRefreshPhase.ARMED) {
                        autoHideController.reveal()
                        if (pillHidden) {
                            onRevealPillRequest()
                            pillHidden = false
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val triggered = pullStateMachine.onRelease()
                    pullUiState = pullStateMachine.uiState
                    if (triggered) {
                        refreshObservedLoading = currentState.isLoading
                        onReloadOrStop()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    pullUiState = pullStateMachine.onCancel()
                }
            }
        }
        onDispose { onRegisterPullTouchHandler(null) }
    }

    LaunchedEffect(pullUiState.phase, currentState.isLoading) {
        if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
            if (currentState.isLoading) {
                refreshObservedLoading = true
            } else if (refreshObservedLoading) {
                pullStateMachine.onRefreshComplete()
                pullUiState = pullStateMachine.uiState
                refreshObservedLoading = false
            }
        } else {
            refreshObservedLoading = false
        }
    }

    LaunchedEffect(pullUiState.phase) {
        if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
            kotlinx.coroutines.delay(8_000L)
            pullStateMachine.onTimeout()
            pullUiState = pullStateMachine.uiState
        }
    }

    val pullVisible = pullUiState.phase == PullRefreshPhase.PULLING ||
        pullUiState.phase == PullRefreshPhase.ARMED ||
        pullUiState.phase == PullRefreshPhase.REFRESHING
    val pullIndicatorOffsetPx by animateFloatAsState(
        targetValue = if (pullVisible) pullUiState.pullDistancePx else 0f,
        animationSpec = if (pullUiState.phase == PullRefreshPhase.PULLING || pullUiState.phase == PullRefreshPhase.ARMED) {
            snap()
        } else if (animationsEnabled) {
            spring(dampingRatio = 0.85f, stiffness = 380f)
        } else {
            snap()
        },
        label = "pullIndicatorY",
    )
    val viewportNudgePx = if (pullVisible) (pullIndicatorOffsetPx * 0.28f).coerceIn(0f, pullMaxNudgePx) else 0f

    val pillHiddenFraction by animateFloatAsState(
        targetValue = if (pillHidden) 1f else 0f,
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 380f) else snap(),
        label = "pillAutoHide",
    )

    val hostView = LocalView.current
    val hideSystemBars = !hideChrome &&
        overlay == EtchedOverlay.NONE &&
        settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS &&
        pillHidden
    DisposableEffect(hideSystemBars, hostView) {
        val window = generateSequence(hostView.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
            ?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
        if (controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideSystemBars) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (hideSystemBars) {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Pre-warm overlay icon drawables on the first idle frame after launch
    val prewarmContext = LocalContext.current
    LaunchedEffect(prewarmContext) {
        withFrameNanos { }
        SolarIcons.entries.forEach { runCatching { prewarmContext.getDrawable(it.resId) } }
    }

    EtchedTheme(
        settings = settings,
        isPrivate = currentState.isPrivate,
        paletteOverride = paletteOverride,
        refreshKey = themeRefreshKey,
    ) {
        BackHandler(
            enabled = activePopupTitle != null ||
                showCastSheet ||
                activeLinkPeek != null ||
                overlay != EtchedOverlay.NONE ||
                currentState.canGoBack,
        ) {
            when {
                activePopupTitle != null -> onDismissPopup()
                showCastSheet -> showCastSheet = false
                activeLinkPeek != null -> onDismissLinkPeek()
                overlay == EtchedOverlay.EXTENSIONS || overlay == EtchedOverlay.CLEAR_DATA -> overlay = EtchedOverlay.SETTINGS
                overlay != EtchedOverlay.NONE -> {
                    switcherInitialArchive = false
                    overlay = EtchedOverlay.NONE
                }
                currentState.canGoBack -> onBack()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            // Blur the Compose start page behind the tab switcher. Web pages render in a
            // SurfaceView (RenderEffect can't reach it) and use the capturePixels snapshot blur.
            val startPageBlur by animateDpAsState(
                targetValue = if (overlay == EtchedOverlay.TAB_SWITCHER && settings.glassEnabled) 28.dp else 0.dp,
                animationSpec = tween(if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
                label = "startPageBlur",
            )
            // Engine SurfaceView + StartPage (no per-frame Haze copy so webpage scrolling stays 120fps)
            Box(modifier = Modifier.fillMaxSize()) {
                PipVideoViewportHost(
                    isVideoOnlyPresentation = isInPipMode,
                    isFullscreen = isFullscreen,
                    onExitFullscreen = onExitFullscreen,
                    onVideoBoundsChanged = onVideoBoundsChanged,
                    modifier = Modifier.graphicsLayer {
                        if (viewportNudgePx > 0.5f) {
                            translationY = viewportNudgePx
                        }
                    },
                ) {
                    engineContentSlot()
                }

                if (isStartPage) {
                    StartPage(
                        glassEnabled = settings.glassEnabled,
                        isPrivate = currentState.isPrivate,
                        searchEngineName = SearchEngine.byId(settings.searchEngineId).name,
                        bookmarks = bookmarks,
                        history = history,
                        closedTabs = closedTabs,
                        pinnedShortcuts = settings.pinnedShortcuts,
                        hiddenShortcutHosts = settings.hiddenShortcutHosts,
                        faviconFor = faviconFor,
                        onTogglePinShortcut = { url ->
                            onUpdateSettings { s ->
                                s.copy(
                                    pinnedShortcuts = if (url in s.pinnedShortcuts) s.pinnedShortcuts - url
                                    else s.pinnedShortcuts + url,
                                )
                            }
                        },
                        onRemoveShortcut = { url ->
                            onUpdateSettings { s ->
                                s.copy(
                                    pinnedShortcuts = s.pinnedShortcuts - url,
                                    hiddenShortcutHosts = s.hiddenShortcutHosts + UrlParser.displayHost(url),
                                )
                            }
                        },
                        onRestoreShortcuts = {
                            onUpdateSettings { it.copy(hiddenShortcutHosts = emptySet()) }
                        },
                        onOpenUrl = onNavigate,
                        onReopenClosed = { onReopenClosed(it) },
                        onOpenOmnibox = {
                            onCaptureOverlaySnapshot()
                            overlay = EtchedOverlay.OMNIBOX
                        },
                        onOpenExtensions = { overlay = EtchedOverlay.EXTENSIONS },
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (startPageBlur > 0.dp) Modifier.blur(startPageBlur) else Modifier)
                            .hazeSource(pillHaze)
                            .pointerInput(Unit) {},
                    )
                }
            }

            // Media Mini-Player floating cleanly above FloatingPillBar when media is active
            if (!hideChrome && mediaState?.isActive == true && overlay == EtchedOverlay.NONE) {
                val miniBottomPad = if (isTopToolbar) 16.dp else 78.dp
                MediaMiniPlayer(
                    state = mediaState,
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onFocusMediaTab = {
                        if (mediaState.tabId.isNotBlank()) onFocusMediaTab(mediaState.tabId)
                    },
                    onTogglePlayPause = onMediaTogglePlayPause,
                    onNextTrack = onMediaNext,
                    onEnterPip = onEnterPip,
                    onOpenCast = {
                        onCaptureOverlaySnapshot()
                        onRefreshCastRoutes()
                        showCastSheet = true
                    },
                    onStop = onMediaStop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, bottom = miniBottomPad),
                )
            }

            // Extension install / error snackbar above the pill (frosted)
            if (!hideChrome && extensionInstallEvent != null && overlay == EtchedOverlay.NONE) {
                LaunchedEffect(extensionInstallEvent) {
                    kotlinx.coroutines.delay(6000L)
                    onDismissExtensionEvent()
                }
                val extBottomPad = if (mediaState?.isActive == true && !isTopToolbar) 140.dp else 78.dp
                GlassSurface(
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                    backdropState = pillBackdropState,
                    isCroppedBackdrop = true,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    shape = RoundedCornerShape(20.dp),
                    elevated = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = extBottomPad),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (extensionInstallEvent) {
                            is ExtensionInstallEvent.Installed -> {
                                Text(
                                    text = "${extensionInstallEvent.name} added",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    initialExtensionDetailId = extensionInstallEvent.extensionId
                                    onDismissExtensionEvent()
                                    overlay = EtchedOverlay.EXTENSIONS
                                }) {
                                    Text("Manage", fontWeight = FontWeight.Bold)
                                }
                            }
                            is ExtensionInstallEvent.Failed -> {
                                Text(
                                    text = "${extensionInstallEvent.extensionName ?: "Add-on"}: ${extensionInstallEvent.message}",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onDismissExtensionEvent) {
                                    Text("Dismiss", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Tier 1 Undo Snackbar above the pill (frosted)
            if (!hideChrome && undoTab != null && overlay == EtchedOverlay.NONE) {
                val undoBottomPad = if (mediaState?.isActive == true && !isTopToolbar) 140.dp else 78.dp
                GlassSurface(
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                    backdropState = pillBackdropState,
                    isCroppedBackdrop = true,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    shape = RoundedCornerShape(20.dp),
                    elevated = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = undoBottomPad),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Closed ${undoTab.title}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onUndoClose) {
                            Text("Undo", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Pull-to-refresh frosted-glass indicator (transform/alpha only, zero outline)
            if (!hideChrome && overlay == EtchedOverlay.NONE && (pullVisible || pullIndicatorOffsetPx > 1f)) {
                val spinTransition = rememberInfiniteTransition(label = "ptrSpin")
                val spinDeg by spinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "ptrSpinDeg",
                )
                val indicatorScale = (0.65f + 0.35f * pullUiState.progress.coerceIn(0f, 1f))
                val indicatorAlpha = pullUiState.progress.coerceIn(0f, 1f)
                val iconRotation = if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
                    if (animationsEnabled) spinDeg else 0f
                } else {
                    pullUiState.progress * 260f
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                        .graphicsLayer {
                            translationY = pullIndicatorOffsetPx * 0.65f
                            scaleX = indicatorScale
                            scaleY = indicatorScale
                            alpha = indicatorAlpha
                        },
                ) {
                    GlassSurface(
                        hazeState = null,
                        glassEnabled = settings.glassEnabled,
                        glassIntensity = settings.glassIntensity,
                        shape = CircleShape,
                        hasHazeSource = false,
                        backdropSnapshot = pillBackdropSnapshot,
                        backdropState = pillBackdropState,
                        isCroppedBackdrop = true,
                        elevated = true,
                        modifier = Modifier.size(46.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SolarIcon(
                                icon = SolarIcons.RELOAD,
                                contentDescription = "Pull to refresh",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer { rotationZ = iconRotation },
                            )
                        }
                    }
                }
            }

            // Floating Glass Pill (Bottom or Top per settings.toolbarPosition)
            if (!hideChrome && overlay == EtchedOverlay.NONE) {
                // Fade status bar scrim when scrolled down in immersive mode
                if (!isTopToolbar && !isStartPage) {
                    val statusTopH = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
                    if (statusTopH > 0.dp) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(statusTopH)
                                .graphicsLayer { alpha = (1f - pillHiddenFraction).coerceIn(0f, 1f) }
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.28f)),
                        )
                    }
                }
                val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
                val slideBasePx = (pillHeightPx.takeIf { it > 0 }?.toFloat() ?: with(density) { 68.dp.toPx() }) +
                    bottomInsetPx +
                    with(density) { 16.dp.toPx() }
                val pillSlideY = if (isTopToolbar) -slideBasePx * pillHiddenFraction else slideBasePx * pillHiddenFraction
                val pillAlpha = (1f - pillHiddenFraction).coerceIn(0f, 1f)
                val pillAnimating = pillHiddenFraction in 0.01f..0.99f

                if (pillHiddenFraction < 0.99f) {
                    FloatingPillBar(
                        url = currentState.url,
                        tabCount = activeTabs.size,
                        isSecure = currentState.isSecure,
                        isLoading = currentState.isLoading,
                        progress = currentState.progress,
                        isPrivate = currentState.isPrivate,
                        searchEngineName = resolvedSearchEngine.name,
                        hazeState = if (isStartPage) pillHaze else null,
                        hasHazeSource = isStartPage,
                        backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                        backdropState = pillBackdropState,
                        isCroppedBackdrop = true,
                        glassEnabled = settings.glassEnabled,
                        glassIntensity = settings.glassIntensity,
                        onOpenTabSwitcher = {
                            switcherInitialArchive = false
                            onCaptureOverlaySnapshot()
                            overlay = EtchedOverlay.TAB_SWITCHER
                        },
                        onLongPressTabs = { onReopenClosed(null) },
                        onOpenOmnibox = {
                            onCaptureOverlaySnapshot()
                            overlay = EtchedOverlay.OMNIBOX
                        },
                        onOpenMenu = {
                            onCaptureOverlaySnapshot()
                            overlay = EtchedOverlay.MENU
                        },
                        onNewTab = { onNewTab(currentState.isPrivate) },
                        onSwipeTab = { delta ->
                            if (activeTabs.size > 1) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val idx = activeTabs.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)
                                val next = (idx + delta + activeTabs.size) % activeTabs.size
                                onSelectTab(activeTabs[next].id)
                            }
                        },
                        modifier = Modifier
                            .align(if (isTopToolbar) Alignment.TopCenter else Alignment.BottomCenter)
                            .then(if (isTopToolbar) Modifier.statusBarsPadding() else Modifier)
                            .onSizeChanged { pillHeightPx = it.height }
                            .graphicsLayer {
                                translationY = pillSlideY
                                alpha = pillAlpha
                                compositingStrategy = if (pillAnimating) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            },
                    )
                } else {
                    // Invisible edge-tap target (56dp) to reveal the hidden pill
                    Box(
                        modifier = Modifier
                            .align(if (isTopToolbar) Alignment.TopCenter else Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(56.dp)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    autoHideController.reveal()
                                    onRevealPillRequest()
                                    pillHidden = false
                                },
                            ),
                    )
                }
            }

            if (!hideChrome && settings.showDebugOverlay && overlay == EtchedOverlay.NONE) {
                val rt = Runtime.getRuntime()
                val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = if (isTopToolbar) 72.dp else 8.dp, end = 12.dp),
                ) {
                    val debugText = buildString {
                        append("Tabs: ${tabs.size} · SurfaceView · ${usedMb}MB")
                        glassDebugLines.forEach { line ->
                            append('\n')
                            append(line)
                        }
                    }
                    Text(
                        text = debugText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            val overlayDuration = if (animationsEnabled) EtchedMotion.OVERLAY_TRANSITION_MS else 0

            // Animated Tab Switcher & Omnibox (alpha only so blurred backdrop never re-blurs per frame)
            AnimatedVisibility(
                visible = overlay == EtchedOverlay.OMNIBOX,
                enter = fadeIn(tween(overlayDuration)),
                exit = fadeOut(tween(overlayDuration)),
            ) {
                OmniboxOverlay(
                    initialUrl = currentState.url,
                    searchEngine = resolvedSearchEngine,
                    historySuggestions = history,
                    suggestionsEnabled = settings.searchSuggestionsEnabled,
                    snapshot = overlaySnapshot,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    isLoading = currentState.isLoading,
                    onSubmit = {
                        overlay = EtchedOverlay.NONE
                        onNavigate(it)
                    },
                    onDismiss = { overlay = EtchedOverlay.NONE },
                )
            }

            AnimatedVisibility(
                visible = overlay == EtchedOverlay.TAB_SWITCHER,
                enter = fadeIn(tween(overlayDuration)),
                exit = fadeOut(tween(overlayDuration)),
            ) {
                TabSwitcherScreen(
                    settings = settings,
                    tabs = tabs,
                    selectedTabId = selectedTabId,
                    closedTabs = closedTabs,
                    archivedTabs = archivedTabs,
                    undoTab = undoTab,
                    layoutMode = settings.tabLayout,
                    initialShowArchive = switcherInitialArchive,
                    thumbnailProvider = thumbnailProvider,
                    faviconFor = faviconFor,
                    snapshot = overlaySnapshot,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onSelectTab = {
                        switcherInitialArchive = false
                        onSelectTab(it)
                        overlay = EtchedOverlay.NONE
                    },
                    onCloseTab = onCloseTab,
                    onTogglePinTab = onTogglePinTab,
                    onChangeLayoutMode = { mode -> onUpdateSettings { it.copy(tabLayout = mode) } },
                    onCloseAllTabs = onCloseAllTabs,
                    onUndoClose = onUndoClose,
                    onReopenClosed = {
                        switcherInitialArchive = false
                        onReopenClosed(it)
                        overlay = EtchedOverlay.NONE
                    },
                    onRestoreArchived = {
                        switcherInitialArchive = false
                        onRestoreArchived(it)
                        overlay = EtchedOverlay.NONE
                    },
                    onNewTab = { priv ->
                        switcherInitialArchive = false
                        onNewTab(priv)
                        overlay = EtchedOverlay.NONE
                    },
                    onOpenSettings = {
                        switcherInitialArchive = false
                        overlay = EtchedOverlay.SETTINGS
                    },
                    onCloseSwitcher = {
                        switcherInitialArchive = false
                        overlay = EtchedOverlay.NONE
                    },
                )
            }

            // Fullscreen & Sheet Overlays
            when (overlay) {
                EtchedOverlay.NONE,
                EtchedOverlay.OMNIBOX,
                EtchedOverlay.TAB_SWITCHER,
                -> {}
                EtchedOverlay.MENU -> CommandSheet(
                    state = currentState,
                    isBookmarked = isBookmarked,
                    bookmarks = bookmarks,
                    history = history,
                    downloads = downloads,
                    extensions = extensions,
                    trackingProtectionEnabled = settings.trackingProtection != com.etched.browser.engineapi.TrackingProtectionLevel.OFF,
                    blockedCountOnTab = blockedRequests[currentState.tabId].orEmpty().size,
                    canReopenClosed = closedTabs.isNotEmpty(),
                    snapshot = overlaySnapshot ?: pillBackdropSnapshot,
                    startPageHaze = if (isStartPage) pillHaze else null,
                    backdropArgb = overlayBackdropArgb,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onDismiss = { overlay = EtchedOverlay.NONE },
                    onBack = onBack,
                    onForward = onForward,
                    onReloadOrStop = onReloadOrStop,
                    onCopyLink = onCopyLink,
                    onShare = onShare,
                    onToggleBookmark = onToggleBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    onRenameBookmark = onRenameBookmark,
                    onSetBookmarkFolder = onSetBookmarkFolder,
                    onToggleReader = onToggleReader,
                    faviconFor = faviconFor,
                    onDeleteHistory = onDeleteHistory,
                    onOpenSystemDownloads = onOpenSystemDownloads,
                    onOpenUrl = { onNavigate(it) },
                    onOpenExtensions = { overlay = EtchedOverlay.EXTENSIONS },
                    onOpenEtchedXt = {
                        settingsPageOverride = SettingsDestination.ETCHED_XT
                        overlay = EtchedOverlay.SETTINGS
                    },
                    onTriggerExtensionAction = onTriggerExtensionAction,
                    onFindInPage = onFindInPage,
                    onClearFind = onClearFind,
                    onToggleDesktop = onToggleDesktop,
                    onReopenClosed = { onReopenClosed(null) },
                    onOpenSitePanel = { overlay = EtchedOverlay.SITE_PANEL },
                    onOpenSettings = {
                        settingsPageOverride = SettingsDestination.MAIN
                        overlay = EtchedOverlay.SETTINGS
                    },
                )
                EtchedOverlay.SETTINGS -> SettingsScreen(
                    settings = settings,
                    currentState = currentState,
                    extensionCount = BuiltInExtensions.filterUserExtensions(extensions).size,
                    extensions = extensions,
                    downloads = downloads,
                    sitePermissions = sitePermissions,
                    filterConfig = filterConfig,
                    totalBlockedCount = blockedRequests.values.sumOf { it.size },
                    syncingRemoteIds = syncingRemoteIds,
                    permissionRadarLog = permissionRadarLog,
                    archivedCount = archivedTabs.size,
                    aboutInfo = aboutInfo,
                    initialPage = settingsPageOverride,
                    onUpdateSettings = onUpdateSettings,
                    onUpdateFilterConfig = onUpdateFilterConfig,
                    onAddRemoteList = onAddRemoteList,
                    onToggleRemoteList = onToggleRemoteList,
                    onRefreshRemoteList = onRefreshRemoteList,
                    onRefreshAllRemoteLists = onRefreshAllRemoteLists,
                    onRemoveRemoteList = onRemoveRemoteList,
                    onTestShieldUrl = onTestShieldUrl,
                    onOpenArchive = {
                        switcherInitialArchive = true
                        onCaptureOverlaySnapshot()
                        overlay = EtchedOverlay.TAB_SWITCHER
                    },
                    onOpenExtensions = { overlay = EtchedOverlay.EXTENSIONS },
                    onRefreshExtensions = onRefreshExtensions,
                    onSetExtensionEnabled = onSetExtensionEnabled,
                    onSetExtensionPrivate = onSetExtensionPrivate,
                    onOpenExtensionOptions = onOpenExtensionOptions,
                    onInstallUBlock = onInstallUBlock,
                    onSetSitePermission = onSetSitePermission,
                    onClearData = onClearData,
                    onOpenClearData = { overlay = EtchedOverlay.CLEAR_DATA },
                    onImportBookmarks = onImportBookmarks,
                    onExportBookmarks = onExportBookmarks,
                    onOpenOnboarding = { overlay = EtchedOverlay.ONBOARDING },
                    onOpenUrl = {
                        overlay = EtchedOverlay.NONE
                        onNavigate(it)
                    },
                    onClose = { overlay = EtchedOverlay.NONE },
                )
                EtchedOverlay.EXTENSIONS -> ExtensionsScreen(
                    extensions = extensions,
                    glassEnabled = settings.glassEnabled,
                    initialExtensionId = initialExtensionDetailId,
                    onInstallUBlock = onInstallUBlock,
                    onInstallUrl = onInstallExtensionUrl,
                    onSetEnabled = onSetExtensionEnabled,
                    onSetAllowedInPrivate = onSetExtensionPrivate,
                    onSetPinned = onSetExtensionPinned,
                    onUpdate = onUpdateExtension,
                    onOpenOptions = onOpenExtensionOptions,
                    onTriggerAction = onTriggerExtensionAction,
                    onRemove = onRemoveExtension,
                    onOpenEtchedXt = {
                        initialExtensionDetailId = null
                        settingsPageOverride = SettingsDestination.ETCHED_XT
                        overlay = EtchedOverlay.SETTINGS
                    },
                    onBrowseAmo = {
                        initialExtensionDetailId = null
                        overlay = EtchedOverlay.NONE
                        onNewTab(currentState.isPrivate)
                        onNavigate(AmoOriginPolicy.AMO_ANDROID_URL)
                    },
                    onRefresh = onRefreshExtensions,
                    onBack = {
                        initialExtensionDetailId = null
                        overlay = EtchedOverlay.SETTINGS
                    },
                )
                EtchedOverlay.SITE_PANEL -> {
                    val host = UrlParser.displayHost(currentState.url).lowercase().removePrefix("www.")
                    val isAllowlisted = host.isNotEmpty() && filterConfig.allowlistedSites.any {
                        it.equals(host, ignoreCase = true)
                    }
                    SitePanelSheet(
                        state = currentState,
                        sitePermissions = sitePermissions,
                        blockedEvents = blockedRequests[currentState.tabId].orEmpty(),
                        permissionRadarLog = permissionRadarLog,
                        customRules = filterConfig.customRules,
                        isAllowlisted = isAllowlisted,
                        glassEnabled = settings.glassEnabled,
                        onSetPermission = onSetSitePermission,
                        onToggleAllowlist = { siteHost ->
                            val clean = siteHost.trim().lowercase().removePrefix("www.")
                            if (clean.isNotEmpty() && clean != "current page") {
                                onUpdateFilterConfig { cfg ->
                                    val next = if (clean in cfg.allowlistedSites) cfg.allowlistedSites - clean
                                    else cfg.allowlistedSites + clean
                                    cfg.copy(allowlistedSites = next)
                                }
                            }
                        },
                        onBlockHostRule = { rule ->
                            onUpdateFilterConfig { cfg ->
                                if (rule in cfg.customRules) cfg
                                else cfg.copy(customRules = cfg.customRules + rule)
                            }
                        },
                        onAllowHostRule = { rule ->
                            onUpdateFilterConfig { cfg ->
                                if (rule in cfg.customRules) cfg
                                else cfg.copy(customRules = cfg.customRules + rule)
                            }
                        },
                        onOpenEtchedShield = {
                            settingsPageOverride = SettingsDestination.ETCHED_SHIELD
                            overlay = EtchedOverlay.SETTINGS
                        },
                        onClearSiteData = {
                            onClearData(setOf(ClearDataOption.COOKIES, ClearDataOption.SITE_DATA), ClearTimeRange.ALL_TIME)
                            overlay = EtchedOverlay.NONE
                        },
                        onBack = { overlay = EtchedOverlay.NONE },
                    )
                }
                EtchedOverlay.CLEAR_DATA -> ClearDataScreen(
                    glassEnabled = settings.glassEnabled,
                    onClear = { opts ->
                        onClearData(opts, ClearTimeRange.ALL_TIME)
                        overlay = EtchedOverlay.SETTINGS
                    },
                    onBack = { overlay = EtchedOverlay.SETTINGS },
                )
                EtchedOverlay.ONBOARDING -> OnboardingScreen(
                    glassEnabled = settings.glassEnabled,
                    onInstallUBlock = onInstallUBlock,
                    onFinish = {
                        onUpdateSettings { s -> s.copy(onboardingCompleted = true) }
                        overlay = EtchedOverlay.NONE
                    },
                )
            }

            if (!hideChrome && showCastSheet) {
                CastRouteSheet(
                    routes = castRoutes,
                    backdropSnapshot = overlaySnapshot ?: pillBackdropSnapshot,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onRefresh = onRefreshCastRoutes,
                    onSelectRoute = onSelectCastRoute,
                    onOpenSystemCast = onOpenSystemCast,
                    onDismiss = { showCastSheet = false },
                )
            }

            if (activeLinkPeek != null) {
                LinkPeekSheet(
                    request = activeLinkPeek,
                    peekState = peekState,
                    backdropSnapshot = overlaySnapshot ?: pillBackdropSnapshot,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onOpenInTab = onOpenPeekInTab,
                    onOpenInBackground = onOpenPeekInBackground,
                    onCopyUrl = { url ->
                        val cm = prewarmContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("URL", url))
                        onDismissLinkPeek()
                    },
                    onShareUrl = { title, url ->
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                            putExtra(android.content.Intent.EXTRA_TEXT, url)
                        }
                        prewarmContext.startActivity(android.content.Intent.createChooser(send, title))
                        onDismissLinkPeek()
                    },
                    onDismiss = onDismissLinkPeek,
                    peekContentSlot = peekContentSlot,
                )
            }

            // Extension browser-action popup bottom sheet
            if (activePopupTitle != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                        .clickable(onClick = onDismissPopup),
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(440.dp)
                            .navigationBarsPadding(),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            EtchedHeaderBar(
                                title = activePopupTitle,
                                glassEnabled = settings.glassEnabled,
                                onClose = onDismissPopup,
                            )
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                popupContentSlot()
                            }
                        }
                    }
                }
            }

            if (pendingExtensionPrompt != null) {
                ExtensionInstallPromptDialog(
                    prompt = pendingExtensionPrompt,
                    glassEnabled = settings.glassEnabled,
                )
            }

            if (pendingSitePermissionPrompt != null) {
                val permNames = pendingSitePermissionPrompt.types.joinToString(" & ") { it.label }
                AlertDialog(
                    onDismissRequest = { pendingSitePermissionPrompt.onResult(false) },
                    title = { Text("Allow ${pendingSitePermissionPrompt.origin}?") },
                    text = { Text("This site is requesting access to: $permNames.") },
                    confirmButton = {
                        Button(onClick = { pendingSitePermissionPrompt.onResult(true) }) { Text("Allow") }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingSitePermissionPrompt.onResult(false) }) { Text("Block") }
                    },
                )
            }

            if (pendingDownloadFileName != null) {
                AlertDialog(
                    onDismissRequest = onDismissPendingDownload,
                    title = { Text("Download file?") },
                    text = { Text("Save \"$pendingDownloadFileName\" to ${settings.downloadLocation}?") },
                    confirmButton = {
                        Button(onClick = onConfirmPendingDownload) { Text("Download") }
                    },
                    dismissButton = {
                        TextButton(onClick = onDismissPendingDownload) { Text("Cancel") }
                    },
                )
            }
        }
    }
}
