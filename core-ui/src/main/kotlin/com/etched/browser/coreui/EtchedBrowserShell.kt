// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.SafeAreaRules
import com.etched.browser.browser.SystemInsetsPx
import com.etched.browser.browser.normalizeSiteHost
import com.etched.browser.browser.ImmersiveScrollingMode
import com.etched.browser.browser.MiniPlayerRules
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.coreui.components.CastRouteSheet
import com.etched.browser.coreui.components.PillAutoHideController
import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.PullRefreshUiState
import com.etched.browser.coreui.components.PullToRefreshStateMachine
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.FindInPageBar
import com.etched.browser.coreui.components.FloatingPillBar
import com.etched.browser.coreui.components.MediaMiniPlayer
import com.etched.browser.coreui.components.PipVideoViewportHost
import com.etched.browser.coreui.components.VideoMiniPlayerChrome
import com.etched.browser.coreui.screens.ClearDataScreen
import com.etched.browser.coreui.screens.CommandSheet
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.screens.ExtensionInstallPromptDialog
import com.etched.browser.coreui.screens.ExtensionsScreen
import com.etched.browser.coreui.screens.DownloadConfirmSheet
import com.etched.browser.coreui.screens.DownloadOptionsSheet
import com.etched.browser.coreui.screens.DuplicateDownloadSheet
import com.etched.browser.coreui.screens.LinkPeekSheet
import com.etched.browser.coreui.screens.OmniboxOverlay
import com.etched.browser.coreui.screens.OnboardingScreen
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.coreui.screens.SettingsScreen
import com.etched.browser.coreui.screens.SitePanelSheet
import com.etched.browser.coreui.screens.StartPage
import com.etched.browser.coreui.screens.TabSwitcherScreen
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.EtchedOverlayHost
import com.etched.browser.coreui.overlays.EtchedSheet
import com.etched.browser.coreui.overlays.GlassToastController
import com.etched.browser.coreui.overlays.GlassToastHost
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.coreui.overlays.OverlayBackdropContext
import com.etched.browser.coreui.overlays.WebPromptOverlay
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
import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.ExternalDownloadRequest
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
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptRequest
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

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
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
    downloads: List<DownloadItem>,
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
    inAppPipPageSnapshot: Bitmap? = null,
    pillBackdropSnapshot: Bitmap? = null,
    bottomBarReport: com.etched.browser.engineapi.BottomBarReport? = null,
    pillBackdropState: GlassBlurState = GlassBlurState.READY,
    overlayBackdropArgb: Int? = null,
    glassDebugLines: List<String> = emptyList(),
    activeScrollY: Int = 0,
    onRevealPillRequest: () -> Unit = {},
    onDynamicToolbarChanged: (reservationPx: Int, clippingPx: Int) -> Unit = { _, _ -> },
    onSafeAreaInsetsChanged: (topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int) -> Unit = { _, _, _, _ -> },
    onBrowserChromeOwnsImeChanged: (Boolean) -> Unit = {},
    onRegisterPullTouchHandler: ((com.etched.browser.engineapi.PullGestureHandler?) -> Unit) = {},
    onRegisterViewportTapHandler: ((() -> Unit)?) -> Unit = {},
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
    onExitFullscreen: () -> Unit = {},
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
    pendingDownloadConfirm: ExternalDownloadRequest? = null,
    duplicateDownloadPrompt: DuplicatePrompt? = null,
    onConfirmPendingDownload: (String) -> Unit = {},
    onDismissPendingDownload: () -> Unit = {},
    onDuplicateOpenExisting: () -> Unit = {},
    onDuplicateDownloadAgain: () -> Unit = {},
    onDuplicateCancel: () -> Unit = {},
    onOpenCompletedDownload: (DownloadItem) -> Unit = {},
    openDownloadsNonce: Int = 0,
    onDownloadLink: (String) -> Unit = {},
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onDeleteDownload: (String) -> Unit = {},
    onRenameDownload: (String, String) -> Unit = { _, _ -> },
    onClearFinishedDownloads: () -> Unit = {},
    onManualDownloadUrl: (String) -> Unit = {},
    onSetDownloadSpeedLimit: (String, Long) -> Unit = { _, _ -> },
    onSetDownloadParts: (String, Int) -> Unit = { _, _ -> },
    onDownloadsPageOpened: () -> Unit = {},
    onFindInPage: (String, Boolean) -> Unit,
    onClearFind: () -> Unit,
    /** Hardware-keyboard Ctrl+F trigger (nonce increments per request). */
    openFindNonce: Int = 0,
    onClearFindForTab: (String) -> Unit = {},
    onToggleDesktop: (Boolean) -> Unit,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit,
    /** Lazily creates the remote suggestion provider on first omnibox focus. */
    suggestionProviderFactory: (() -> com.etched.browser.engineapi.SearchSuggestionProvider?)? = null,
    onClearSearchHistory: () -> Unit = {},
    /** Persists an engine as default from the omnibox chip switcher. */
    onSetDefaultSearchEngine: (SearchEngine) -> Unit = {},
    shortcuts: List<com.etched.browser.engineapi.ShortcutRecord> = emptyList(),
    onToggleShortcutForCurrent: (String, String) -> Unit = { _, _ -> },
    onAddShortcut: (String, String) -> Unit = { _, _ -> },
    onEditShortcut: (String, String, String, Int?) -> Unit = { _, _, _, _ -> },
    onRemoveShortcut: (String) -> Unit = {},
    onReorderShortcuts: (List<String>) -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit = {},
    onRemoveClosedTab: (String) -> Unit = {},
    onClearClosedTabs: () -> Unit = {},
    onMoveTaskToBack: () -> Unit = {},
    onFinishActivity: () -> Unit = {},
    onBackDecision: (String) -> Unit = {},
    toastController: GlassToastController = remember { GlassToastController() },
    /** Exact active-page top color for the status-bar backdrop; null = app surface. */
    pageStatusBarColor: Int? = null,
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
    isInAppPip: Boolean = false,
    isRestorationCoverVisible: Boolean = false,
    onVideoBoundsChanged: (android.graphics.Rect) -> Unit = {},
    onMiniPlayerActiveChanged: (Boolean, String?) -> Unit = { _, _ -> },
    onFocusMediaTab: (String) -> Unit = {},
    onMediaTogglePlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onMediaStop: () -> Unit = {},
    onEnterInAppPip: (String) -> Unit = {},
    onExitInAppPip: () -> Unit = {},
    onEnterSystemPip: () -> Unit = {},
    onRefreshCastRoutes: () -> Unit = {},
    onSelectCastRoute: (String) -> Unit = {},
    onOpenSystemCast: () -> Unit = {},
    onDismissPopup: () -> Unit,
    popupContentSlot: @Composable () -> Unit,
    activeWebPrompt: WebPromptRequest? = null,
    onCompleteWebPrompt: (String, WebPromptOutcome) -> Unit = { _, _ -> },
    engineContentSlot: @Composable () -> Unit,
) {
    var overlay by remember(settings.onboardingCompleted, initialOverlay) {
        mutableStateOf(
            initialOverlay ?: if (settings.onboardingCompleted) EtchedOverlay.NONE else EtchedOverlay.ONBOARDING,
        )
    }
    var switcherInitialArchive by remember { mutableStateOf(false) }
    var menuInitialDownloads by remember { mutableStateOf(false) }
    var settingsPageOverride by remember(initialSettingsPage) { mutableStateOf(initialSettingsPage) }
    var initialExtensionDetailId by remember { mutableStateOf<String?>(null) }
    var showCastSheet by remember { mutableStateOf(false) }
    // DL-15: download dialogs/sheets hoisted here (full-screen overlay slot).
    var downloadDeleteCandidate by remember { mutableStateOf<DownloadItem?>(null) }
    val backStack = remember { com.etched.browser.browser.BackStack() }
    var lastExitBackMs by remember { mutableLongStateOf(0L) }
    // Homepage sheets are hosted here (above the pill) so their scrim covers the
    // pill and their glass blurs the start page instead of sitting under it.
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var showAddShortcutSheet by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<com.etched.browser.engineapi.ShortcutRecord?>(null) }
    var showClearDownloadsConfirm by remember { mutableStateOf(false) }
    var downloadOptionsItem by remember { mutableStateOf<DownloadItem?>(null) }

    val activeTabs = tabs.filter { it.isPrivate == currentState.isPrivate }
    val pillHaze = rememberHazeState()
    val isStartPage = currentState.url == "about:blank"
    val isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP
    val resolvedSearchEngine = SearchEngine.resolve(
        settings.searchEngineId,
        settings.customSearchName,
        settings.customSearchUrlTemplate,
        settings.customSuggestUrlTemplate,
    )
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = rememberAnimationsEnabled()
    val hideChrome = isInPipMode || currentState.isFullscreen
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { 24.dp.toPx() }
    val revealThresholdPx = with(density) { 12.dp.toPx() }
    val autoHideController = remember(hideThresholdPx, revealThresholdPx) {
        PillAutoHideController(hideThresholdPx = hideThresholdPx, revealThresholdPx = revealThresholdPx)
    }
    val mediaChromeController = remember { com.etched.browser.coreui.components.MediaChromeAutoHideController() }
    var pillHidden by remember { mutableStateOf(false) }
    var mediaChromeHidden by remember { mutableStateOf(false) }
    var mediaChromeTouchTick by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    var miniPlayerHeightPx by remember { mutableIntStateOf(0) }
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
        (pendingDownloadConfirm != null || duplicateDownloadPrompt != null) ||
        activeWebPrompt != null
    val mediaPlayingActive = !isStartPage && !isInAppPip && mediaState?.isActive == true && mediaState.isPlaying
    val mediaOnActiveTab = mediaState?.tabId == selectedTabId

    LaunchedEffect(selectedTabId, currentState.isLoading) {
        if (currentState.isLoading) {
            autoHideController.reveal()
            pillHidden = false
        }
    }
    LaunchedEffect(selectedTabId) {
        autoHideController.resetForTabOrNavigation(initialScrollY = activeScrollY)
        pillHidden = false
        mediaChromeHidden = mediaChromeController.reset()
        mediaChromeTouchTick++
    }
    LaunchedEffect(mediaPlayingActive, pillHideBlocked) {
        mediaChromeHidden = mediaChromeController.syncState(
            mediaActive = !isStartPage && mediaState?.isActive == true,
            isPlaying = mediaState?.isPlaying == true,
            blockedByUi = pillHideBlocked,
        )
    }
    LaunchedEffect(mediaPlayingActive, pillHideBlocked, mediaChromeTouchTick) {
        if (mediaPlayingActive && !pillHideBlocked) {
            kotlinx.coroutines.delay(4_000L)
            val hidden = mediaChromeController.onIdleTimeout(
                mediaActive = true,
                isPlaying = true,
                blockedByUi = false,
            )
            mediaChromeHidden = hidden
        }
    }
    DisposableEffect(onRegisterViewportTapHandler, mediaPlayingActive) {
        onRegisterViewportTapHandler {
            if (mediaPlayingActive) {
                val wasHidden = mediaChromeHidden
                mediaChromeHidden = mediaChromeController.onViewportTap()
                mediaChromeTouchTick++
                if (wasHidden || pillHidden) {
                    autoHideController.reveal()
                    pillHidden = false
                    onRevealPillRequest()
                }
            }
        }
        onDispose { onRegisterViewportTapHandler(null) }
    }
    LaunchedEffect(activeScrollY, autoHideEnabled, pillHideBlocked, mediaChromeHidden) {
        val nextHidden = autoHideController.onScrollY(
            newScrollY = activeScrollY,
            enabled = autoHideEnabled,
            blockedByUi = pillHideBlocked,
        )
        if (pillHidden != nextHidden) {
            if (!nextHidden && !mediaChromeHidden) onRevealPillRequest()
            pillHidden = nextHidden
        }
    }

    // Find-in-page bar state: one in-memory controller per tab (query and
    // open state never persist; private tabs store nothing). Opening the
    // bar replaces the pill/dock; closing clears engine highlights.
    val findControllers = remember { mutableMapOf<String, com.etched.browser.browser.FindBarController>() }
    fun findControllerFor(tabId: String): com.etched.browser.browser.FindBarController =
        findControllers.getOrPut(tabId) { com.etched.browser.browser.FindBarController() }
    var findUi by remember { mutableStateOf(com.etched.browser.browser.FindBarUiState()) }
    var findBarHeightPx by remember { mutableIntStateOf(0) }
    val findOpen = findUi.isOpen
    val findKeyboardController = LocalSoftwareKeyboardController.current
    fun openFind(prefill: String = "") {
        val controller = findControllerFor(selectedTabId.orEmpty())
        controller.open(prefill)
        findUi = controller.uiState
    }
    fun closeFind(clearHighlights: Boolean = true) {
        val controller = findControllerFor(selectedTabId.orEmpty())
        controller.close()
        findUi = controller.uiState
        if (clearHighlights) onClearFind()
        findKeyboardController?.hide()
    }
    val findEnabled = !isStartPage && !hideChrome &&
        !com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(currentState.url)
    LaunchedEffect(openFindNonce) {
        if (openFindNonce > 0 && findEnabled) openFind()
    }
    var prevFindTabId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedTabId) {
        val prevTab = prevFindTabId
        if (prevTab != null && prevTab != selectedTabId) {
            findControllers[prevTab]?.close()
            onClearFindForTab(prevTab)
        }
        prevFindTabId = selectedTabId
        findUi = findControllerFor(selectedTabId.orEmpty()).close()
    }
    LaunchedEffect(overlay) {
        if (overlay != EtchedOverlay.NONE && findUi.isOpen) closeFind()
    }
    var prevFindGenKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedTabId, currentState.url) {
        val genKey = selectedTabId.orEmpty() + "|" + currentState.url.substringBefore('#')
        val prev = prevFindGenKey
        prevFindGenKey = genKey
        if (prev != null && prev != genKey && findUi.isOpen) closeFind()
    }
    LaunchedEffect(findUi.query, findUi.isOpen) {
        if (!findUi.isOpen) return@LaunchedEffect
        kotlinx.coroutines.delay(com.etched.browser.browser.FindBarController.SEARCH_DEBOUNCE_MS)
        val queryNow = findUi.query
        if (queryNow.isBlank()) {
            onClearFind()
        } else {
            onFindInPage(queryNow, true)
        }
    }
    LaunchedEffect(currentState.findWrapped) {
        if (currentState.findWrapped && findOpen) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Adaptive bottom bar decision (Auto): DOM geometry reports feed a pure
    // precision-first decider keyed by (tab, navigation generation), but
    // ONLY at idle (scroll settled ≥300ms, no hide/show or morph in flight,
    // no editor/menu/keyboard/drag). Reports arriving while busy are
    // coalesced by the debounce below and never counted mid-transition, so
    // measurement stays invariant to our own bar state. The pixel fallback
    // runs only while no DOM report exists for this generation.
    val bottomGenerationKey = remember(selectedTabId, currentState.url) {
        selectedTabId.orEmpty() + "|" + currentState.url.substringBefore('#')
    }
    val bottomConflictDecider = remember(bottomGenerationKey) {
        com.etched.browser.browser.BottomConflictDecider()
    }
    var bottomAutoDocked by remember(bottomGenerationKey) { mutableStateOf(false) }
    var bottomPixelLastEvalMs by remember(bottomGenerationKey) { mutableLongStateOf(0L) }
    var pillDragging by remember { mutableStateOf(false) }
    var bottomLastScrollChangeMs by remember { mutableLongStateOf(0L) }
    var bottomLastMorphChangeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(activeScrollY) {
        bottomLastScrollChangeMs = System.currentTimeMillis()
    }
    LaunchedEffect(pillHidden) {
        bottomLastMorphChangeMs = System.currentTimeMillis()
    }
    fun bottomIdleNow(): Boolean {
        val now = System.currentTimeMillis()
        return !pillHideBlocked && !pillDragging &&
            now - bottomLastScrollChangeMs >= 300L &&
            now - bottomLastMorphChangeMs >= 400L
    }
    LaunchedEffect(bottomBarReport, activeScrollY, bottomGenerationKey, settings.bottomBarStyle) {
        val report = bottomBarReport ?: return@LaunchedEffect
        if (settings.bottomBarStyle != com.etched.browser.browser.BottomBarStyle.AUTO) return@LaunchedEffect
        if (findOpen) return@LaunchedEffect
        kotlinx.coroutines.delay(300L)
        val decision = bottomConflictDecider.onReport(
            report,
            System.currentTimeMillis(),
            bottomGenerationKey,
            idle = bottomIdleNow(),
        )
        bottomAutoDocked = decision.docked
        if (decision.pendingEnter) {
            kotlinx.coroutines.delay(450L)
            bottomAutoDocked = bottomConflictDecider.onTick(
                System.currentTimeMillis(),
                bottomGenerationKey,
                idle = bottomIdleNow(),
            ).docked
        }
    }
    LaunchedEffect(pillBackdropSnapshot, bottomGenerationKey, settings.bottomBarStyle, activeScrollY) {
        val snapshot = pillBackdropSnapshot ?: return@LaunchedEffect
        if (settings.bottomBarStyle != com.etched.browser.browser.BottomBarStyle.AUTO) return@LaunchedEffect
        if (bottomConflictDecider.hasDomSignal || isStartPage || hideChrome) return@LaunchedEffect
        if (!bottomIdleNow()) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - bottomPixelLastEvalMs < 1_000L) return@LaunchedEffect
        bottomPixelLastEvalMs = now
        val conflict = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            samplePillStripBoundary(snapshot)
        }
        bottomAutoDocked = bottomConflictDecider.onPixelConflict(
            conflict,
            System.currentTimeMillis(),
            bottomGenerationKey,
            idle = bottomIdleNow(),
        ).docked
    }

    // Docked morph: resolve the target from style + Auto decision, then
    // apply it only while idle (never mid-edit, mid-menu, or mid-drag).
    // The reserved region is identical in both presentations, so the
    // dynamic-toolbar plan below is untouched by the morph itself.
    val bottomSuppressed = isStartPage ||
        isTopToolbar ||
        imeVisible ||
        com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(currentState.url)
    val bottomDockTarget = com.etched.browser.browser.DockedBarRules.resolveTarget(
        style = settings.bottomBarStyle,
        autoDocked = bottomAutoDocked,
        suppressed = bottomSuppressed,
        chromeHidden = hideChrome,
    )
    var bottomAppliedTarget by remember(bottomGenerationKey) { mutableStateOf(false) }
    val bottomMorphBusy = pillHideBlocked || pillDragging || findOpen
    LaunchedEffect(bottomDockTarget, bottomMorphBusy) {
        // Apply only when idle; a queued switch naturally drops if the
        // decision reverts before the UI goes idle.
        if (com.etched.browser.browser.DockedBarRules.shouldApplyTarget(bottomMorphBusy)) {
            if (bottomAppliedTarget != bottomDockTarget) {
                bottomAppliedTarget = bottomDockTarget
                bottomLastMorphChangeMs = System.currentTimeMillis()
            }
        }
    }
    val bottomDockFraction by animateFloatAsState(
        targetValue = if (bottomAppliedTarget && !isTopToolbar) 1f else 0f,
        animationSpec = if (animationsEnabled) {
            tween(
                durationMillis = com.etched.browser.browser.DockedBarGeometry.MORPH_DURATION_MS,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            )
        } else {
            snap()
        },
        label = "bottomDockMorph",
    )

    val pullThresholdPx = with(density) { com.etched.browser.coreui.components.PullRefreshLayout.TRIGGER_DP.dp.toPx() }
    val pullStateMachine = remember(pullThresholdPx) {
        PullToRefreshStateMachine(thresholdPx = pullThresholdPx)
    }
    var pullUiState by remember { mutableStateOf(PullRefreshUiState()) }
    var refreshObservedLoading by remember { mutableStateOf(false) }
    val shellView = LocalView.current

    // Pull eligibility gate: reloadable web page, no competing UI state.
    // The engine view additionally requires GeckoView's own at-top +
    // vertical-overscroll detail before it confirms a pull (see
    // PullTouchPolicy), so pages with their own pull handling win.
    val pullGate = settings.pullToRefreshEnabled &&
        !findOpen &&
        !isStartPage &&
        overlay == EtchedOverlay.NONE &&
        !hideChrome &&
        !isInAppPip &&
        !imeVisible &&
        (currentState.url.startsWith("http://") || currentState.url.startsWith("https://")) &&
        !currentState.url.substringBefore('?').lowercase().endsWith(".pdf")
    val pullGateLatest by rememberUpdatedState(pullGate)
    val currentUrlLatest by rememberUpdatedState(currentState.url)
    val pullHandler = remember(pullStateMachine) {
        object : com.etched.browser.engineapi.PullGestureHandler {
            override fun onPullDown(): Boolean {
                val next = pullStateMachine.onDown(pullGateLatest)
                pullUiState = next
                val allowed = next.phase == PullRefreshPhase.TRACKING
                if (com.etched.browser.coreui.BuildConfig.DEBUG) {
                    android.util.Log.d(
                        "etched.ptr.ui",
                        "down gate=$pullGateLatest url=${currentState.url.take(40)} allowed=$allowed phase=${next.phase}",
                    )
                }
                return allowed
            }

            override fun onPullConfirmed() {
                pullUiState = pullStateMachine.onConfirmed(0f)
            }

            override fun onPullProgress(dyFromDownPx: Float) {
                val next = pullStateMachine.onProgress(dyFromDownPx)
                pullUiState = next
                if (next.justArmed) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            override fun onPullReleased(dyFromDownPx: Float): Unit {
                val triggered = pullStateMachine.onRelease(dyFromDownPx, currentUrlLatest)
                pullUiState = pullStateMachine.uiState
                if (triggered) {
                    refreshObservedLoading = false
                    onReloadOrStop()
                    shellView.announceForAccessibility("Refreshing")
                }
            }

            override fun onPullCancelled() {
                if (pullUiState.phase != PullRefreshPhase.REFRESHING &&
                    pullUiState.phase != PullRefreshPhase.FINISHING
                ) {
                    pullUiState = pullStateMachine.onCancel()
                }
            }
        }
    }
    DisposableEffect(pullHandler) {
        onRegisterPullTouchHandler(pullHandler)
        onDispose { onRegisterPullTouchHandler(null) }
    }

    // Bar-mode switch (floating <-> docked morph) resets any in-flight
    // gesture tracking; an active refresh indicator is left to finish.
    LaunchedEffect(bottomAppliedTarget) {
        if (pullUiState.phase != PullRefreshPhase.REFRESHING &&
            pullUiState.phase != PullRefreshPhase.FINISHING
        ) {
            pullUiState = pullStateMachine.onCancel()
        }
    }

    LaunchedEffect(currentState.url) {
        pullUiState = pullStateMachine.onNavigation(currentState.url)
    }
    LaunchedEffect(selectedTabId) {
        pullUiState = pullStateMachine.onCancel()
        refreshObservedLoading = false
    }

    // Completion observer: records the loading->loaded transition only.
    // It owns no timers and never drives the fade, so effect restarts
    // cannot strand the machine in FINISHING (the repeat-pull bug).
    val currentIsLoadingLatest by rememberUpdatedState(currentState.isLoading)
    LaunchedEffect(pullUiState.phase, currentState.isLoading) {
        if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
            if (currentState.isLoading) {
                refreshObservedLoading = true
            } else if (refreshObservedLoading) {
                pullStateMachine.onLoadFinished()
                pullUiState = pullStateMachine.uiState
                refreshObservedLoading = false
            }
        } else if (pullUiState.phase != PullRefreshPhase.FINISHING) {
            refreshObservedLoading = false
        }
    }

    // Single phase-keyed finish driver: every REFRESHING exit (load
    // finished, missed transition, error/stop, max timeout) lands in
    // FINISHING here, and every FINISHING fade lands in Idle via reset.
    // A second pull right after completion therefore always works.
    LaunchedEffect(pullUiState.phase) {
        when (pullUiState.phase) {
            PullRefreshPhase.REFRESHING -> {
                kotlinx.coroutines.delay(com.etched.browser.coreui.components.PullRefreshLayout.MIN_REFRESH_MS)
                pullStateMachine.onMinTimeReached(currentIsLoadingLatest)
                pullUiState = pullStateMachine.uiState
                if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
                    kotlinx.coroutines.delay(
                        com.etched.browser.coreui.components.PullRefreshLayout.MAX_REFRESH_MS -
                            com.etched.browser.coreui.components.PullRefreshLayout.MIN_REFRESH_MS,
                    )
                    pullStateMachine.onTick()
                    pullUiState = pullStateMachine.uiState
                }
            }
            PullRefreshPhase.FINISHING -> {
                shellView.announceForAccessibility("Refreshed")
                kotlinx.coroutines.delay(com.etched.browser.coreui.components.PullRefreshLayout.FINISH_FADE_MS)
                pullUiState = pullStateMachine.onFinished()
            }
            else -> Unit
        }
    }

    val pullHoldPx = with(density) { com.etched.browser.coreui.components.PullRefreshLayout.HOLD_DP.dp.toPx() }
    val pullVisible = pullUiState.phase == PullRefreshPhase.PULLING ||
        pullUiState.phase == PullRefreshPhase.ARMED ||
        pullUiState.phase == PullRefreshPhase.REFRESHING ||
        pullUiState.phase == PullRefreshPhase.FINISHING
    val pullIndicatorTargetPx = when (pullUiState.phase) {
        PullRefreshPhase.PULLING, PullRefreshPhase.ARMED ->
            (pullUiState.pullDistancePx * 0.45f).coerceAtMost(pullHoldPx)
        PullRefreshPhase.REFRESHING, PullRefreshPhase.FINISHING -> pullHoldPx
        else -> 0f
    }
    val pullIndicatorOffsetPx by animateFloatAsState(
        targetValue = pullIndicatorTargetPx,
        animationSpec = if (pullUiState.phase == PullRefreshPhase.PULLING || pullUiState.phase == PullRefreshPhase.ARMED) {
            snap()
        } else if (animationsEnabled) {
            spring(dampingRatio = 0.85f, stiffness = 380f)
        } else {
            snap()
        },
        label = "pullIndicatorY",
    )
    val pullIndicatorAlpha by animateFloatAsState(
        targetValue = when (pullUiState.phase) {
            PullRefreshPhase.PULLING, PullRefreshPhase.ARMED -> pullUiState.progress
            PullRefreshPhase.REFRESHING -> 1f
            PullRefreshPhase.FINISHING -> 0f
            else -> 0f
        },
        animationSpec = if (pullUiState.phase == PullRefreshPhase.FINISHING && animationsEnabled) {
            tween(com.etched.browser.coreui.components.PullRefreshLayout.FINISH_FADE_MS.toInt())
        } else {
            snap()
        },
        label = "pullIndicatorAlpha",
    )

    val effectivePillHidden = pillHidden || (mediaChromeHidden && mediaOnActiveTab)
    val pillHiddenFraction by animateFloatAsState(
        targetValue = if (effectivePillHidden) 1f else 0f,
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 380f) else snap(),
        label = "pillAutoHide",
    )
    val mediaChromeHiddenFraction by animateFloatAsState(
        targetValue = if (mediaChromeHidden) 1f else 0f,
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 380f) else snap(),
        label = "mediaChromeAutoHide",
    )

    val hostView = LocalView.current
    val hideSystemBars = !isInPipMode &&
        overlay == EtchedOverlay.NONE &&
        (currentState.isFullscreen ||
            (settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS && pillHidden))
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

    // Status-bar backdrop follows the page color (exact ARGB, crossfaded in the
    // backdrop Box below); icons flip at the crossfade midpoint.
    val statusBackdropArgb: Int? = if (
        settings.statusBarFollowsPage &&
        overlay == EtchedOverlay.NONE &&
        !hideChrome &&
        !currentState.isFullscreen
    ) {
        pageStatusBarColor
    } else {
        null
    }
    var statusBarDarkIcons by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(statusBackdropArgb) {
        if (statusBackdropArgb == null) {
            statusBarDarkIcons = null
        } else {
            if (animationsEnabled) kotlinx.coroutines.delay(100)
            statusBarDarkIcons =
                com.etched.browser.engineapi.StatusBarColorRules.useDarkIcons(statusBackdropArgb)
        }
    }

    EtchedTheme(
        settings = settings,
        isPrivate = currentState.isPrivate,
        paletteOverride = paletteOverride,
        refreshKey = themeRefreshKey,
        statusBarUseDarkIcons = statusBarDarkIcons,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.etched.browser.coreui.theme.LocalBackStack provides backStack,
        ) {
        // Central back dispatch: surfaces register into backStack; anything
        // unhandled falls through to the root fallback below — never to a
        // platform-default finish().
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.ADDRESS_EDITING,
            enabled = overlay == EtchedOverlay.OMNIBOX,
        ) { overlay = EtchedOverlay.NONE }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.FIND_SELECTION,
            enabled = findOpen,
        ) { closeFind() }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.POPUP,
            enabled = activeWebPrompt != null,
        ) { activeWebPrompt?.let { onCompleteWebPrompt(it.id, WebPromptOutcome.Dismissed) } }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.POPUP,
            enabled = activePopupTitle != null,
        ) { onDismissPopup() }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.POPUP,
            enabled = showCastSheet,
        ) { showCastSheet = false }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.POPUP,
            enabled = activeLinkPeek != null,
        ) { onDismissLinkPeek() }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.FULLSCREEN,
            enabled = isInAppPip,
        ) { onExitInAppPip() }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.FULLSCREEN,
            enabled = currentState.isFullscreen,
        ) { onExitFullscreen() }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.TAB_OVERVIEW,
            enabled = overlay == EtchedOverlay.TAB_SWITCHER,
        ) {
            switcherInitialArchive = false
            overlay = EtchedOverlay.NONE
        }
        com.etched.browser.coreui.theme.RegisterBackHandler(
            com.etched.browser.browser.BackPriority.PAGE,
            enabled = overlay == EtchedOverlay.EXTENSIONS ||
                overlay == EtchedOverlay.CLEAR_DATA ||
                overlay == EtchedOverlay.SETTINGS ||
                overlay == EtchedOverlay.SITE_PANEL ||
                overlay == EtchedOverlay.ONBOARDING,
        ) {
            overlay = if (overlay == EtchedOverlay.EXTENSIONS || overlay == EtchedOverlay.CLEAR_DATA) {
                EtchedOverlay.SETTINGS
            } else {
                EtchedOverlay.NONE
            }
        }
        BackHandler(enabled = true) {
            if (backStack.dispatch()) {
                onBackDecision("stack")
                return@BackHandler
            }
            // Root fallback in spec order; canGoBack is re-read from current
            // state at dispatch time (never a cached value from composition).
            when {
                currentState.canGoBack -> {
                    onBackDecision("web-history")
                    onBack()
                }
                tabs.size > 1 -> {
                    val target = tabs.filter { it.id != currentState.tabId }
                        .maxByOrNull { it.lastActiveEpochMs }
                    onBackDecision("owner-tab")
                    if (target != null) {
                        onSelectTab(target.id)
                        onCloseTab(currentState.tabId)
                    }
                }
                else -> {
                    val busy = isInPipMode || mediaState?.isActive == true ||
                        downloads.any { it.status in com.etched.browser.engineapi.DownloadStatus.RUNNING_OR_QUEUED }
                    val now = System.currentTimeMillis()
                    if (settings.exitOnBackAtHomepage && !busy && now - lastExitBackMs in 1..2000) {
                        onBackDecision("exit-confirmed")
                        onFinishActivity()
                    } else {
                        onBackDecision("move-task-to-back")
                        if (settings.exitOnBackAtHomepage && !busy) {
                            lastExitBackMs = now
                            toastController.show("Press back again to exit")
                        }
                        onMoveTaskToBack()
                    }
                }
            }
        }

        val hasBlockingOverlay = findOpen || overlay != EtchedOverlay.NONE ||
            showCastSheet ||
            activeLinkPeek != null ||
            activePopupTitle != null ||
            pendingExtensionPrompt != null ||
            pendingSitePermissionPrompt != null ||
            (pendingDownloadConfirm != null || duplicateDownloadPrompt != null) ||
            activeWebPrompt != null
        val chromeOwnsIme = hasBlockingOverlay
        LaunchedEffect(chromeOwnsIme) {
            onBrowserChromeOwnsImeChanged(chromeOwnsIme)
        }

        LaunchedEffect(openDownloadsNonce) {
            if (openDownloadsNonce > 0) {
                menuInitialDownloads = true
                onCaptureOverlaySnapshot()
                overlay = EtchedOverlay.MENU
            }
        }
        LaunchedEffect(extensionInstallEvent) {
            when (extensionInstallEvent) {
                is ExtensionInstallEvent.Failed -> {
                    toastController.show(
                        message = "${extensionInstallEvent.extensionName ?: "Add-on"}: ${extensionInstallEvent.message}",
                        kind = GlassToastKind.ERROR,
                        isError = true,
                        onDismiss = onDismissExtensionEvent,
                    )
                }
                is ExtensionInstallEvent.Installed -> onDismissExtensionEvent()
                null -> Unit
            }
        }
        LaunchedEffect(currentState.isFullscreen) {
            toastController.setFullscreenVideo(currentState.isFullscreen)
        }
        LaunchedEffect(undoTab?.id) {
            val closed = undoTab ?: return@LaunchedEffect
            val msg = if (closed.isPrivate) "Private tab closed" else "Closed ${closed.title}"
            toastController.show(
                message = msg,
                actionLabel = "Undo",
                kind = GlassToastKind.ACTION,
                onAction = onUndoClose,
            )
        }

        val navBottomPx = with(density) { WindowInsets.navigationBars.getBottom(density) }
        val pillVisibleDp = if (
            !hideChrome &&
            overlay == EtchedOverlay.NONE &&
            !isTopToolbar &&
            !imeVisible
        ) {
            val measuredPillAboveNavPx = ((pillHeightPx - navBottomPx).takeIf { it > 0 }
                ?: with(density) { 68.dp.roundToPx() })
            with(density) { measuredPillAboveNavPx.toDp() } * (1f - pillHiddenFraction)
        } else {
            0.dp
        }
        val miniClearanceDp = if (
            !hideChrome &&
            overlay == EtchedOverlay.NONE &&
            !isTopToolbar &&
            !imeVisible &&
            mediaState?.isActive == true &&
            !mediaState.isPrivate &&
            mediaChromeHiddenFraction < 0.99f
        ) {
            72.dp * (1f - mediaChromeHiddenFraction)
        } else {
            0.dp
        }
        // GlassToast carries 10dp bottom shadow margin, so +2dp yields an exact 12dp visual gap.
        val toastBottomGap = pillVisibleDp + miniClearanceDp + 2.dp

        EtchedOverlayHost(
            hasActiveOverlay = hasBlockingOverlay,
            backdrop = OverlayBackdropContext(
                hazeState = if (isStartPage) pillHaze else null,
                hasHazeSource = isStartPage,
                snapshot = overlaySnapshot,
                backdropState = pillBackdropState,
                glassEnabled = settings.glassEnabled,
                glassIntensity = settings.glassIntensity,
            ),
            toast = {
                GlassToastHost(
                    toast = toastController.current,
                    bottomGap = toastBottomGap,
                    onDismiss = { id -> toastController.dismiss(id) },
                )
            },
            content = {
            // Blur the Compose start page behind the tab switcher. Web pages render in a
            // SurfaceView (RenderEffect can't reach it) and use the capturePixels snapshot blur.
            val startPageBlur by animateDpAsState(
                targetValue = if (
                    (overlay == EtchedOverlay.TAB_SWITCHER || showCustomizeSheet ||
                        showAddShortcutSheet || editingShortcut != null) && settings.glassEnabled
                ) {
                    28.dp
                } else {
                    0.dp
                },
                animationSpec = tween(if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
                label = "startPageBlur",
            )
            val miniCoroutineScope = rememberCoroutineScope()
            var rootViewportSize by remember { mutableStateOf(IntSize.Zero) }
            val miniVideoActive = !hideChrome &&
                !isInPipMode &&
                !currentState.isPrivate &&
                mediaState?.isActive == true &&
                !mediaState.isPrivate &&
                mediaState.hasVideo &&
                (isInAppPip || overlay == EtchedOverlay.TAB_SWITCHER || (overlay == EtchedOverlay.NONE && isStartPage))
            LaunchedEffect(miniVideoActive, mediaState?.tabId, isInPipMode) {
                if (!isInPipMode) {
                    onMiniPlayerActiveChanged(miniVideoActive, mediaState?.tabId)
                }
            }
            val videoAspect = if (mediaState != null && mediaState.videoWidth > 0 && mediaState.videoHeight > 0) {
                (mediaState.videoWidth.toFloat() / mediaState.videoHeight.toFloat()).coerceIn(0.6f, 2.39f)
            } else {
                16f / 9f
            }
            val miniWidthDp = 220.dp
            val miniHeightDp = (miniWidthDp / videoAspect).coerceIn(96.dp, 240.dp)
            val miniWidthPx = with(density) { miniWidthDp.toPx() }
            val miniHeightPx = with(density) { miniHeightDp.toPx() }
            val topInsetPx = with(density) { WindowInsets.statusBars.getTop(density).toFloat() }
            val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
            val miniBounds = MiniPlayerRules.ViewportBounds(
                viewportWidthPx = rootViewportSize.width.toFloat().coerceAtLeast(miniWidthPx),
                viewportHeightPx = rootViewportSize.height.toFloat().coerceAtLeast(miniHeightPx),
                miniWidthPx = miniWidthPx,
                miniHeightPx = miniHeightPx,
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx + with(density) { 80.dp.toPx() },
                marginPx = with(density) { 12.dp.toPx() },
            )
            // ── Safe area: native margins keep the CSS viewport below status bar/cutout;
            // the pill region is reserved via GeckoView dynamic-toolbar clipping (no relayout).
            val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
            val statusTopComposePx = with(density) { WindowInsets.statusBars.getTop(density) }
            val navBottomComposePx = with(density) { WindowInsets.navigationBars.getBottom(density) }
            val cutoutTopComposePx = with(density) { WindowInsets.displayCutout.getTop(density) }
            val cutoutBottomComposePx = with(density) { WindowInsets.displayCutout.getBottom(density) }
            val cutoutLeftComposePx = with(density) { WindowInsets.displayCutout.getLeft(density, layoutDirection) }
            val cutoutRightComposePx = with(density) { WindowInsets.displayCutout.getRight(density, layoutDirection) }
            val imeBottomPx = with(density) { WindowInsets.ime.getBottom(density) }
            val stableRootInsets = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                ViewCompat.getRootWindowInsets(hostView)?.getInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.statusBars() or
                        WindowInsetsCompat.Type.navigationBars() or
                        WindowInsetsCompat.Type.displayCutout(),
                )
            } else {
                null
            }
            val systemInsetsPx = if (stableRootInsets != null) {
                SystemInsetsPx(
                    statusTopPx = maxOf(statusTopComposePx, stableRootInsets.top),
                    navigationBottomPx = maxOf(navBottomComposePx, stableRootInsets.bottom),
                    cutoutTopPx = maxOf(cutoutTopComposePx, stableRootInsets.top),
                    cutoutBottomPx = cutoutBottomComposePx,
                    cutoutLeftPx = maxOf(cutoutLeftComposePx, stableRootInsets.left),
                    cutoutRightPx = maxOf(cutoutRightComposePx, stableRootInsets.right),
                    imeBottomPx = imeBottomPx,
                )
            } else {
                SystemInsetsPx(
                    statusTopPx = statusTopComposePx,
                    navigationBottomPx = navBottomComposePx,
                    cutoutTopPx = cutoutTopComposePx,
                    cutoutBottomPx = cutoutBottomComposePx,
                    cutoutLeftPx = cutoutLeftComposePx,
                    cutoutRightPx = cutoutRightComposePx,
                    imeBottomPx = imeBottomPx,
                )
            }
            val pillRegionPx = if (findOpen) findBarHeightPx else if (!isTopToolbar && !isStartPage && !isInPipMode) {
                if (pillHeightPx > 0) {
                    // FloatingPillBar's outer Row already includes navigationBarsPadding() and vertical padding.
                    SafeAreaRules.pillRegionPx(
                        pillHeightPx = pillHeightPx,
                        pillBottomMarginPx = 0,
                        navigationBottomPx = 0,
                    )
                } else {
                    SafeAreaRules.pillRegionPx(
                        pillHeightPx = with(density) { 48.dp.roundToPx() },
                        pillBottomMarginPx = with(density) {
                            com.etched.browser.browser.DockedBarGeometry.BOTTOM_MARGIN_DP.dp.roundToPx()
                        },
                        navigationBottomPx = systemInsetsPx.navigationBottomPx,
                    )
                }
            } else {
                0
            }
            val systemBarsHidden = !isInPipMode &&
                overlay == EtchedOverlay.NONE &&
                (currentState.isFullscreen ||
                    (settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS && pillHidden))
            val safeAreaPlan = SafeAreaRules.compute(
                system = systemInsetsPx,
                globalEdgeToEdge = settings.edgeToEdgeWebsites,
                perSiteOverride = settings.edgeToEdgeOverrideFor(
                    normalizeSiteHost(UrlParser.displayHost(currentState.url)),
                ),
                fullscreen = currentState.isFullscreen || isInPipMode,
                pillRegionPx = pillRegionPx,
                pillHiddenFraction = pillHiddenFraction,
                pageExtendsUnderPill = settings.pageExtendsUnderPill,
                reservePill = pillRegionPx > 0,
                chromeOwnsIme = chromeOwnsIme,
                systemBarsHidden = systemBarsHidden,
            )
            // Native margins apply in a single pass and never mid-scroll/fling: defer until
            // scrollY is stable, then ease only the visual offset (transform) to avoid a jump.
            var appliedTopPx by remember { mutableIntStateOf(-1) }
            var appliedLeftPx by remember { mutableIntStateOf(0) }
            var appliedRightPx by remember { mutableIntStateOf(0) }
            val appliedBottomPx = safeAreaPlan.bottomMarginPx
            val marginEase = remember { Animatable(0f) }
            val currentScrollY by rememberUpdatedState(activeScrollY)
            LaunchedEffect(safeAreaPlan.topMarginPx, safeAreaPlan.leftMarginPx, safeAreaPlan.rightMarginPx) {
                if (appliedTopPx < 0) {
                    appliedTopPx = safeAreaPlan.topMarginPx
                    appliedLeftPx = safeAreaPlan.leftMarginPx
                    appliedRightPx = safeAreaPlan.rightMarginPx
                    return@LaunchedEffect
                }
                if (appliedTopPx == safeAreaPlan.topMarginPx &&
                    appliedLeftPx == safeAreaPlan.leftMarginPx &&
                    appliedRightPx == safeAreaPlan.rightMarginPx
                ) {
                    return@LaunchedEffect
                }
                var lastScroll = currentScrollY
                var stableReads = 0
                while (stableReads < 2) {
                    kotlinx.coroutines.delay(80L)
                    if (currentScrollY == lastScroll) {
                        stableReads++
                    } else {
                        stableReads = 0
                        lastScroll = currentScrollY
                    }
                }
                val oldTopPx = appliedTopPx
                appliedTopPx = safeAreaPlan.topMarginPx
                appliedLeftPx = safeAreaPlan.leftMarginPx
                appliedRightPx = safeAreaPlan.rightMarginPx
                if (animationsEnabled && oldTopPx != appliedTopPx) {
                    marginEase.snapTo((oldTopPx - appliedTopPx).toFloat())
                    marginEase.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 380f))
                }
            }
            LaunchedEffect(
                safeAreaPlan.forwardedTopPx,
                safeAreaPlan.forwardedRightPx,
                safeAreaPlan.forwardedBottomPx,
                safeAreaPlan.forwardedLeftPx,
            ) {
                onSafeAreaInsetsChanged(
                    safeAreaPlan.forwardedTopPx,
                    safeAreaPlan.forwardedRightPx,
                    safeAreaPlan.forwardedBottomPx,
                    safeAreaPlan.forwardedLeftPx,
                )
            }
            LaunchedEffect(safeAreaPlan.pillReservationPx, safeAreaPlan.pillClippingPx) {
                onDynamicToolbarChanged(safeAreaPlan.pillReservationPx, safeAreaPlan.pillClippingPx)
            }
            var miniCorner by remember { mutableStateOf(MiniPlayerRules.Corner.BOTTOM_END) }
            var miniOffset by remember { mutableStateOf(MiniPlayerRules.OffsetPx(0f, 0f)) }
            var miniDragging by remember { mutableStateOf(false) }
            var miniInitialized by remember { mutableStateOf(false) }
            var miniSnapTrigger by remember { mutableIntStateOf(0) }
            val miniAnimX = remember { Animatable(0f) }
            val miniAnimY = remember { Animatable(0f) }

            LaunchedEffect(miniVideoActive, miniSnapTrigger, miniCorner, miniBounds, animationsEnabled) {
                if (!miniVideoActive) {
                    miniInitialized = false
                    miniDragging = false
                    return@LaunchedEffect
                }
                if (!miniDragging && rootViewportSize.width > 0 && rootViewportSize.height > 0) {
                    val target = MiniPlayerRules.anchorOffset(miniCorner, miniBounds)
                    miniOffset = target
                    if (!miniInitialized || !animationsEnabled) {
                        miniAnimX.snapTo(target.x)
                        miniAnimY.snapTo(target.y)
                        miniInitialized = true
                    } else {
                        val snapSpec = spring<Float>(dampingRatio = 0.85f, stiffness = 380f)
                        miniAnimX.animateTo(target.x, snapSpec)
                        miniAnimY.animateTo(target.y, snapSpec)
                    }
                }
            }

            // Engine SurfaceView first (zIndex 0f fullscreen, 6f mini-player) so StartPage and
            // chrome render above the viewport while StartPage's Haze source remains intact.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { rootViewportSize = it },
            )

            PipVideoViewportHost(
                isVideoOnlyPresentation = isInPipMode,
                isMiniPlayerMode = miniVideoActive,
                isRestorationCoverVisible = isRestorationCoverVisible,
                onVideoBoundsChanged = onVideoBoundsChanged,
                modifier = if (miniVideoActive) {
                    Modifier
                        .zIndex(6f)
                        .size(miniWidthDp, miniHeightDp)
                        .graphicsLayer {
                            translationX = miniAnimX.value
                            translationY = miniAnimY.value
                        }
                        .pointerInput(miniBounds) {
                            detectDragGestures(
                                onDragStart = { miniDragging = true },
                                onDragCancel = {
                                    miniDragging = false
                                    val (corner, target) = MiniPlayerRules.snapToNearestAnchor(miniOffset, miniBounds)
                                    miniCorner = corner
                                    miniOffset = target
                                    miniSnapTrigger++
                                },
                                onDragEnd = {
                                    miniDragging = false
                                    val (corner, target) = MiniPlayerRules.snapToNearestAnchor(miniOffset, miniBounds)
                                    miniCorner = corner
                                    miniOffset = target
                                    miniSnapTrigger++
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val next = MiniPlayerRules.clampOffset(
                                        MiniPlayerRules.OffsetPx(
                                            x = miniOffset.x + dragAmount.x,
                                            y = miniOffset.y + dragAmount.y,
                                        ),
                                        miniBounds,
                                    )
                                    miniOffset = next
                                    miniCoroutineScope.launch {
                                        miniAnimX.snapTo(next.x)
                                        miniAnimY.snapTo(next.y)
                                    }
                                },
                            )
                        }
                } else {
                    val topPadDp = with(density) { appliedTopPx.coerceAtLeast(0).toDp() }
                    val leftPadDp = with(density) { appliedLeftPx.coerceAtLeast(0).toDp() }
                    val rightPadDp = with(density) { appliedRightPx.coerceAtLeast(0).toDp() }
                    val bottomPadDp = with(density) { appliedBottomPx.coerceAtLeast(0).toDp() }
                    Modifier
                        .zIndex(0f)
                        .then(
                            if (topPadDp > 0.dp || leftPadDp > 0.dp || rightPadDp > 0.dp || bottomPadDp > 0.dp) {
                                Modifier.padding(leftPadDp, topPadDp, rightPadDp, bottomPadDp)
                            } else {
                                Modifier
                            },
                        )
                        .semantics {
                            customActions = listOf(
                                androidx.compose.ui.semantics.CustomAccessibilityAction("Refresh") {
                                    onReloadOrStop()
                                    true
                                },
                            )
                        }
                        .graphicsLayer {
                            // Pull-to-refresh never moves the web content; only the
                            // safe-area margin ease may translate the viewport.
                            val easeY = marginEase.value
                            if (easeY != 0f) {
                                translationY = easeY
                            }
                        }
                },
                miniPlayerOverlay = {
                    if (mediaState != null) {
                        VideoMiniPlayerChrome(
                            state = mediaState,
                            glassEnabled = settings.glassEnabled,
                            glassIntensity = settings.glassIntensity,
                            onExpand = {
                                onExitInAppPip()
                                overlay = EtchedOverlay.NONE
                                if (mediaState.tabId.isNotBlank()) onFocusMediaTab(mediaState.tabId)
                            },
                            onTogglePlayPause = onMediaTogglePlayPause,
                            onEnterPip = onEnterSystemPip,
                            onStop = {
                                onExitInAppPip()
                                onMediaStop()
                            },
                        )
                    }
                },
            ) {
                engineContentSlot()
            }

            // Static backdrop behind the status bar in safe-area mode: the page's
            // exact top color when following is on (crossfaded color-only, no
            // relayout), otherwise the role surface color. Height never changes.
            if (safeAreaPlan.showStatusBackdrop && appliedTopPx > 0 && !isStartPage) {
                val backdropTarget = statusBackdropArgb?.let { androidx.compose.ui.graphics.Color(it) }
                    ?: MaterialTheme.colorScheme.surface
                val backdropColor by animateColorAsState(
                    targetValue = backdropTarget,
                    animationSpec = androidx.compose.animation.core.tween(
                        if (animationsEnabled) 200 else 0,
                    ),
                    label = "statusBarBackdrop",
                )
                // One owner, exactly the status-bar height: never shorter than
                // the real status/cutout insets (that left a mismatched strip).
                val backdropHeightPx = maxOf(
                    appliedTopPx.coerceAtLeast(0),
                    systemInsetsPx.statusTopPx,
                    systemInsetsPx.cutoutTopPx,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(with(density) { backdropHeightPx.toDp() })
                        .background(backdropColor),
                )
            }

            if (isInAppPip && !isStartPage && overlay == EtchedOverlay.NONE && !isInPipMode) {
                val crispPage = (inAppPipPageSnapshot ?: overlaySnapshot)
                    ?.takeUnless(Bitmap::isRecycled)
                val pipBackdropTopDp = with(density) { appliedTopPx.coerceAtLeast(0).toDp() }
                val pipBackdropLeftDp = with(density) { appliedLeftPx.coerceAtLeast(0).toDp() }
                val pipBackdropRightDp = with(density) { appliedRightPx.coerceAtLeast(0).toDp() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(EtchedThemeTokens.colors.canvas)
                        .padding(start = pipBackdropLeftDp, top = pipBackdropTopDp, end = pipBackdropRightDp),
                ) {
                    if (crispPage != null) {
                        Image(
                            bitmap = crispPage.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (isStartPage) {
                StartPage(
                    glassEnabled = settings.glassEnabled,
                    isPrivate = currentState.isPrivate,
                    searchEngineName = SearchEngine.byId(settings.searchEngineId).name,
                    bookmarks = bookmarks,
                    history = history,
                    closedTabs = closedTabs,
                    shortcuts = shortcuts,
                    shortcutsRows = settings.homepageShortcutsRows,
                    fillMostVisited = settings.homepageFillMostVisited,
                    showShortcutsSection = settings.homepageShortcutsEnabled,
                    showRecentClosedSection = settings.homepageRecentClosedEnabled,
                    shortcutsFirst = settings.homepageShortcutsFirst,
                    recentClosedCount = settings.homepageRecentClosedCount,
                    thumbnailFor = thumbnailProvider,
                    onRemoveClosed = onRemoveClosedTab,
                    onClearClosed = onClearClosedTabs,
                    homepageSettings = settings,
                    onUpdateHomepageSettings = onUpdateSettings,
                    pickerTabs = tabs.filter { !it.isPrivate },
                    faviconFor = faviconFor,
                    onAddShortcut = onAddShortcut,
                    onEditShortcut = onEditShortcut,
                    onRemoveShortcut = onRemoveShortcut,
                    onReorderShortcuts = onReorderShortcuts,
                    onOpenUrlInNewTab = onOpenUrlInNewTab,
                    onOpenUrl = onNavigate,
                    onReopenClosed = { onReopenClosed(it) },
                    onOpenOmnibox = {
                        onCaptureOverlaySnapshot()
                        overlay = EtchedOverlay.OMNIBOX
                    },
                    onShowCustomizeSheet = {
                        onCaptureOverlaySnapshot()
                        showCustomizeSheet = true
                    },
                    onShowAddSheet = {
                        onCaptureOverlaySnapshot()
                        showAddShortcutSheet = true
                    },
                    onShowEditShortcut = { record ->
                        onCaptureOverlaySnapshot()
                        editingShortcut = record
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (startPageBlur > 0.dp) Modifier.blur(startPageBlur) else Modifier)
                        .hazeSource(pillHaze)
                        .pointerInput(Unit) {},
                )
            }

            // Media Mini-Player floating cleanly above FloatingPillBar for background audio or non-video tabs
            if (!hideChrome &&
                !miniVideoActive &&
                mediaState?.isActive == true &&
                !mediaState.isPrivate &&
                overlay == EtchedOverlay.NONE &&
                mediaChromeHiddenFraction < 0.99f
            ) {
                val miniBottomPad = if (isTopToolbar) 16.dp else 78.dp
                val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
                val miniSlideBasePx = (miniPlayerHeightPx.takeIf { it > 0 }?.toFloat() ?: with(density) { 64.dp.toPx() }) +
                    with(density) { miniBottomPad.toPx() } +
                    bottomInsetPx +
                    with(density) { 16.dp.toPx() }
                val miniSlideY = miniSlideBasePx * mediaChromeHiddenFraction
                val miniAlpha = (1f - mediaChromeHiddenFraction).coerceIn(0f, 1f)
                val miniAnimating = mediaChromeHiddenFraction in 0.01f..0.99f
                MediaMiniPlayer(
                    state = mediaState,
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                    backdropState = pillBackdropState,
                    isCroppedBackdrop = !isStartPage,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onFocusMediaTab = {
                        mediaChromeTouchTick++
                        if (mediaState.tabId.isNotBlank()) onFocusMediaTab(mediaState.tabId)
                    },
                    onTogglePlayPause = {
                        mediaChromeTouchTick++
                        onMediaTogglePlayPause()
                    },
                    onNextTrack = {
                        mediaChromeTouchTick++
                        onMediaNext()
                    },
                    onEnterPip = {
                        mediaChromeTouchTick++
                        onEnterInAppPip(mediaState.tabId)
                    },
                    onOpenCast = {
                        mediaChromeTouchTick++
                        onCaptureOverlaySnapshot()
                        onRefreshCastRoutes()
                        showCastSheet = true
                    },
                    onStop = {
                        mediaChromeTouchTick++
                        onMediaStop()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 12.dp, bottom = miniBottomPad)
                        .onSizeChanged { miniPlayerHeightPx = it.height }
                        .graphicsLayer {
                            translationY = miniSlideY
                            alpha = miniAlpha
                            compositingStrategy = if (miniAnimating) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        },
                )
            }

            // Pull-to-refresh indicator: Material 3 Expressive LoadingIndicator
            // (determinate while pulling, indeterminate while refreshing) in a
            // glass circle. Transform/alpha only; the web content never moves.
            if (!hideChrome && overlay == EtchedOverlay.NONE && (pullVisible || pullIndicatorOffsetPx > 1f)) {
                val indicatorScale = (0.6f + 0.4f * pullUiState.progress.coerceIn(0f, 1f))
                val pullTopPadDp = with(density) {
                    maxOf(appliedTopPx.coerceAtLeast(0), systemInsetsPx.statusTopPx, systemInsetsPx.cutoutTopPx).toDp()
                } + 8.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = pullTopPadDp)
                        .graphicsLayer {
                            translationY = pullIndicatorOffsetPx
                            scaleX = indicatorScale
                            scaleY = indicatorScale
                            alpha = pullIndicatorAlpha.coerceIn(0f, 1f)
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
                        modifier = Modifier.size(com.etched.browser.coreui.components.PullRefreshLayout.CONTAINER_DP.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (animationsEnabled) {
                                if (pullUiState.phase == PullRefreshPhase.REFRESHING ||
                                    pullUiState.phase == PullRefreshPhase.FINISHING
                                ) {
                                    androidx.compose.material3.LoadingIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    androidx.compose.material3.LoadingIndicator(
                                        progress = { pullUiState.progress },
                                        modifier = Modifier.size(28.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                // Reduce motion: static icon, no morphing or rotation.
                                SolarIcon(
                                    icon = SolarIcons.RELOAD,
                                    contentDescription = "Pull to refresh",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Floating Glass Pill (Bottom or Top per settings.toolbarPosition)
            if (!hideChrome && overlay == EtchedOverlay.NONE && !findOpen) {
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
                        downloadProgress = downloads.firstOrNull {
                            it.status in com.etched.browser.engineapi.DownloadStatus.ACTIVELY_WORKING ||
                                it.status == com.etched.browser.engineapi.DownloadStatus.QUEUED
                        }?.let { item ->
                            if (item.status == com.etched.browser.engineapi.DownloadStatus.FINALIZING) {
                                item.finalizingProgress / 100f
                            } else if (item.progressPercent >= 0) {
                                item.progressPercent / 100f
                            } else {
                                null
                            }
                        },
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
                            menuInitialDownloads = false
                            onCaptureOverlaySnapshot()
                            overlay = EtchedOverlay.MENU
                        },
                        onNewTab = { onNewTab(currentState.isPrivate) },
                        isTopToolbar = isTopToolbar,
                        dockedFraction = if (isTopToolbar) 0f else bottomDockFraction,
                        onDragActiveChanged = { pillDragging = it },
                        onSwipeTab = { delta ->
                            when (
                                val action = com.etched.browser.coreui.components.resolvePillTabSwipe(
                                    tabIds = activeTabs.map { it.id },
                                    selectedTabId = selectedTabId,
                                    delta = delta,
                                )
                            ) {
                                is com.etched.browser.coreui.components.PillTabSwipeAction.SelectTab -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(action.tabId)
                                }
                                com.etched.browser.coreui.components.PillTabSwipeAction.OpenNewTab -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNewTab(currentState.isPrivate)
                                }
                                com.etched.browser.coreui.components.PillTabSwipeAction.None -> Unit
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
                } else if (!mediaChromeHidden) {
                    // Invisible edge-tap target (56dp) to reveal scroll-hidden pill on non-media pages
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

            // Find bar replaces the pill/dock while active; it sits above
            // the keyboard (imePadding) and its measured height drives the
            // viewport reservation above (same dynamic-toolbar mechanism).
            // Slide+fade in sync with the IME inset (transform/alpha only);
            // reduce-motion switches instantly via the same visibility.
            AnimatedVisibility(
                visible = findOpen && !hideChrome && overlay == EtchedOverlay.NONE,
                enter = if (animationsEnabled) {
                    androidx.compose.animation.slideInVertically(tween(180)) { it } +
                        fadeIn(tween(180))
                } else {
                    androidx.compose.animation.EnterTransition.None
                },
                exit = if (animationsEnabled) {
                    androidx.compose.animation.slideOutVertically(tween(160)) { it } +
                        fadeOut(tween(160))
                } else {
                    androidx.compose.animation.ExitTransition.None
                },
            ) {
                FindInPageBar(
                    query = findUi.query,
                    current = currentState.findCurrent,
                    total = currentState.findTotal,
                    wrapped = currentState.findWrapped,
                    docked = bottomDockFraction > 0.5f,
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    backdropSnapshot = if (isStartPage) null else pillBackdropSnapshot,
                    backdropState = pillBackdropState,
                    isCroppedBackdrop = true,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onQueryChange = { changed ->
                        val controller = findControllerFor(selectedTabId.orEmpty())
                        if (controller.onQueryChange(changed)) {
                            findUi = controller.uiState
                        }
                    },
                    onNext = { onFindInPage(findUi.query, true) },
                    onPrev = { onFindInPage(findUi.query, false) },
                    onClose = { closeFind() },
                    onHeightChanged = { findBarHeightPx = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (!hideChrome && settings.showDebugOverlay && overlay == EtchedOverlay.NONE) {
                // (find bar AnimatedVisibility closes above)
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

            // Homepage sheets render here: above the pill, so the scrim covers the
            // pill and the glass blurs the (snapshot/haze) homepage behind them.
            if (showCustomizeSheet) {
                com.etched.browser.coreui.screens.HomepageCustomizeSheet(
                    settings = settings,
                    onUpdateSettings = onUpdateSettings,
                    onClearClosed = onClearClosedTabs,
                    onDismiss = { showCustomizeSheet = false },
                )
            }
            if (showAddShortcutSheet || editingShortcut != null) {
                com.etched.browser.coreui.screens.ShortcutEditorSheet(
                    editing = editingShortcut,
                    bookmarks = bookmarks,
                    history = history,
                    pickerTabs = tabs.filter { !it.isPrivate },
                    onDismiss = {
                        showAddShortcutSheet = false
                        editingShortcut = null
                    },
                    onSave = { title, url, colorArgb ->
                        val target = editingShortcut
                        if (target != null) {
                            onEditShortcut(target.id, title, url, colorArgb)
                        } else {
                            onAddShortcut(title, url)
                        }
                        showAddShortcutSheet = false
                        editingShortcut = null
                    },
                )
            }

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
                    snapshot = if (isStartPage) null else overlaySnapshot,
                    startPageHaze = if (isStartPage) pillHaze else null,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    isLoading = currentState.isLoading,
                    onSubmit = {
                        overlay = EtchedOverlay.NONE
                        onNavigate(it)
                    },
                    onDismiss = {
                        menuInitialDownloads = false
                        overlay = EtchedOverlay.NONE
                    },
                    bookmarks = bookmarks,
                    openTabs = tabs,
                    currentTabId = selectedTabId,
                    isPrivateTab = currentState.isPrivate,
                    suggestionSettings = com.etched.browser.engineapi.SuggestionSettings(
                        remoteEnabled = settings.remoteSuggestionsEnabled,
                        historyEnabled = settings.historySuggestionsEnabled,
                        bookmarkEnabled = settings.bookmarkSuggestionsEnabled,
                        openTabEnabled = settings.openTabSuggestionsEnabled,
                        inlineAutocompleteEnabled = settings.inlineAutocompleteEnabled,
                        privateTabRemoteEnabled = settings.privateTabRemoteSuggestionsEnabled,
                    ),
                    suggestionProviderFactory = suggestionProviderFactory,
                    onDeleteHistorySuggestion = onDeleteHistory,
                    onSwitchTab = {
                        overlay = EtchedOverlay.NONE
                        onSelectTab(it)
                    },
                    availableEngines = SearchEngine.BUILT_IN +
                        if (resolvedSearchEngine.id == "custom") listOf(resolvedSearchEngine) else emptyList(),
                    onSetAsDefaultEngine = onSetDefaultSearchEngine,
                    onManageEngines = {
                        settingsPageOverride = SettingsDestination.SEARCH
                        overlay = EtchedOverlay.SETTINGS
                    },
                )
            }

            AnimatedVisibility(
                visible = overlay == EtchedOverlay.TAB_SWITCHER,
                enter = fadeIn(tween(overlayDuration)),
                exit = fadeOut(tween(overlayDuration)),
                modifier = Modifier.zIndex(5f),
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
                    initialShowDownloads = menuInitialDownloads,
                    isBookmarked = isBookmarked,
                    bookmarks = bookmarks,
                    history = history,
                    downloads = downloads,
                    extensions = extensions,
                    trackingProtectionEnabled = settings.trackingProtection != com.etched.browser.engineapi.TrackingProtectionLevel.OFF,
                    blockedCountOnTab = blockedRequests[currentState.tabId].orEmpty().size,
                    canReopenClosed = closedTabs.isNotEmpty(),
                    snapshot = overlaySnapshot,
                    startPageHaze = if (isStartPage) pillHaze else null,
                    backdropArgb = overlayBackdropArgb,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = settings.glassIntensity,
                    onDismiss = {
                        menuInitialDownloads = false
                        overlay = EtchedOverlay.NONE
                    },
                    onBack = onBack,
                    onForward = onForward,
                    onReloadOrStop = onReloadOrStop,
                    onCopyLink = onCopyLink,
                    onShare = onShare,
                    onToggleBookmark = onToggleBookmark,
                    isShortcut = com.etched.browser.engineapi.ShortcutRules.containsUrl(shortcuts, currentState.url),
                    onToggleShortcut = {
                        onToggleShortcutForCurrent(currentState.title, currentState.url)
                    },
                    onSetExtensionEnabled = onSetExtensionEnabled,
                    onOpenExtensionOptions = onOpenExtensionOptions,
                    onRemoveExtension = onRemoveExtension,
                    onDeleteBookmark = onDeleteBookmark,
                    onRenameBookmark = onRenameBookmark,
                    onSetBookmarkFolder = onSetBookmarkFolder,
                    onToggleReader = onToggleReader,
                    faviconFor = faviconFor,
                    onDeleteHistory = onDeleteHistory,
                    onOpenSystemDownloads = onOpenSystemDownloads,
                    onOpenDownload = { item -> onOpenCompletedDownload(item) },
                    onPauseDownload = onPauseDownload,
                    onResumeDownload = onResumeDownload,
                    onCancelDownload = onCancelDownload,
                    onDeleteDownload = onDeleteDownload,
                    onRenameDownload = onRenameDownload,
                    onClearFinishedDownloads = onClearFinishedDownloads,
                    onManualDownloadUrl = onManualDownloadUrl,
                    onSetDownloadSpeedLimit = onSetDownloadSpeedLimit,
                    onSetDownloadParts = onSetDownloadParts,
                    onDownloadsPageOpened = onDownloadsPageOpened,
                    onDeleteDownloadRequest = { downloadDeleteCandidate = it },
                    onClearFinishedRequest = { showClearDownloadsConfirm = true },
                    onShowDownloadOptions = { downloadOptionsItem = it },
                    onOpenUrl = { onNavigate(it) },
                    onOpenExtensions = { overlay = EtchedOverlay.EXTENSIONS },
                    onOpenEtchedXt = {
                        settingsPageOverride = SettingsDestination.ETCHED_XT
                        overlay = EtchedOverlay.SETTINGS
                    },
                    onTriggerExtensionAction = onTriggerExtensionAction,
                    onOpenFindBar = {
                        overlay = EtchedOverlay.NONE
                        openFind()
                    },
                    findEnabled = findEnabled,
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
                    onClearClosedTabs = onClearClosedTabs,
                    onClearSearchHistory = onClearSearchHistory,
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
                        edgeToEdgeOverride = settings.edgeToEdgeOverrideFor(normalizeSiteHost(host)),
                        onSetEdgeToEdgeOverride = { override ->
                            val cleanHost = normalizeSiteHost(host)
                            if (cleanHost.isNotEmpty()) {
                                onUpdateSettings { s ->
                                    val next = s.edgeToEdgeSiteOverrides.toMutableMap()
                                    if (override == null) next.remove(cleanHost) else next[cleanHost] = override
                                    s.copy(edgeToEdgeSiteOverrides = next)
                                }
                            }
                        },
                        onClearSiteData = {
                            // Clear-site-data also resets this host's edge-to-edge override.
                            val cleanHost = normalizeSiteHost(host)
                            if (cleanHost.isNotEmpty()) {
                                onUpdateSettings { s ->
                                    s.copy(
                                        edgeToEdgeSiteOverrides =
                                            s.edgeToEdgeSiteOverrides.filterKeys { it != cleanHost },
                                    )
                                }
                            }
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
                    backdropSnapshot = overlaySnapshot,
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
                    backdropSnapshot = overlaySnapshot,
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
                    onDownloadLink = { url -> onDownloadLink(url) },
                    onAddShortcutLink = if (peekState.isPrivate) null else ({ title, url ->
                        onAddShortcut(title, url)
                    }),
                    peekContentSlot = peekContentSlot,
                )
            }

            // Extension browser-action popup bottom sheet (frosted frame; web content stays as is)
            if (activePopupTitle != null) {
                EtchedSheet(
                    title = activePopupTitle,
                    icon = SolarIcons.EXTENSIONS,
                    onDismiss = onDismissPopup,
                    maxHeightFraction = 0.78f,
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(380.dp)) {
                        popupContentSlot()
                    }
                }
            }
        },
        overlays = {
            if (pendingExtensionPrompt != null) {
                ExtensionInstallPromptDialog(
                    prompt = pendingExtensionPrompt,
                    glassEnabled = settings.glassEnabled,
                )
            }

            if (pendingSitePermissionPrompt != null) {
                val permNames = pendingSitePermissionPrompt.types.joinToString(" & ") { it.label }
                EtchedDialog(
                    title = "Allow ${pendingSitePermissionPrompt.origin}?",
                    message = "This site is requesting access to: $permNames.",
                    icon = SolarIcons.SHIELD,
                    confirmLabel = "Allow",
                    dismissLabel = "Block",
                    onConfirm = { pendingSitePermissionPrompt.onResult(true) },
                    onDismiss = { pendingSitePermissionPrompt.onResult(false) },
                )
            }

            if (duplicateDownloadPrompt != null) {
                DuplicateDownloadSheet(
                    existingName = duplicateDownloadPrompt.existingName,
                    onOpenExisting = onDuplicateOpenExisting,
                    onDownloadAgain = onDuplicateDownloadAgain,
                    onCancel = onDuplicateCancel,
                )
            }

            if (pendingDownloadConfirm != null) {
                DownloadConfirmSheet(
                    request = pendingDownloadConfirm,
                    onConfirm = onConfirmPendingDownload,
                    onDismiss = onDismissPendingDownload,
                )
            }

            downloadDeleteCandidate?.let { candidate ->
                EtchedDialog(
                    title = "Delete download?",
                    message = "\"${candidate.filename}\" will be removed.",
                    icon = SolarIcons.TRASH,
                    confirmLabel = "Delete",
                    dismissLabel = "Cancel",
                    onConfirm = {
                        onDeleteDownload(candidate.id)
                        downloadDeleteCandidate = null
                    },
                    onDismiss = { downloadDeleteCandidate = null },
                )
            }

            if (showClearDownloadsConfirm) {
                EtchedDialog(
                    title = "Clear finished downloads?",
                    message = "Completed and failed downloads will be removed from this list.",
                    icon = SolarIcons.TRASH,
                    confirmLabel = "Clear",
                    dismissLabel = "Cancel",
                    onConfirm = {
                        onClearFinishedDownloads()
                        showClearDownloadsConfirm = false
                    },
                    onDismiss = { showClearDownloadsConfirm = false },
                )
            }

            downloadOptionsItem?.let { optItem ->
                DownloadOptionsSheet(
                    item = downloads.firstOrNull { it.id == optItem.id } ?: optItem,
                    onSetSpeedLimit = { onSetDownloadSpeedLimit(optItem.id, it) },
                    onSetParts = { onSetDownloadParts(optItem.id, it) },
                    onDismiss = { downloadOptionsItem = null },
                )
            }

            if (activeWebPrompt != null) {
                WebPromptOverlay(
                    prompt = activeWebPrompt,
                    onComplete = { outcome -> onCompleteWebPrompt(activeWebPrompt.id, outcome) },
                )
            }
        },
    )
    } // LocalBackStack provider
    }
}

/**
 * Downsamples the cropped pill backdrop strip (columns only) and checks
 * for a bar-boundary discontinuity. Runs off the main thread; the strip
 * is already a small captured bitmap, so this stays a fallback-only,
 * throttled read (see the Shell pixel-fallback effect).
 */
private fun samplePillStripBoundary(bitmap: Bitmap): Boolean {
    if (bitmap.isRecycled) return false
    val width = bitmap.width
    val height = bitmap.height
    if (width < 8 || height < 12) return false
    val targetCols = 120
    val strideX = maxOf(1, width / targetCols)
    val cols = (width + strideX - 1) / strideX
    val pixels = IntArray(cols * height)
    var out = 0
    for (y in 0 until height) {
        var x = 0
        while (x < width) {
            pixels[out++] = bitmap.getPixel(x, y)
            x += strideX
        }
    }
    return com.etched.browser.browser.BottomBarPixelSignal.evaluate(cols, height, pixels)
}
