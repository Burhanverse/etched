// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.TranslateOfferBanner
import com.etched.browser.coreui.screens.TranslateSheet
import com.etched.browser.coreui.screens.UpdateBanner
import com.etched.browser.coreui.screens.UpdateSheet

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.BackStack
import com.etched.browser.browser.BottomBarPixelSignal
import com.etched.browser.browser.BottomBarStyle
import com.etched.browser.browser.BottomConflictDecider
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.browser.DockedBarRules
import com.etched.browser.browser.FindBarController
import com.etched.browser.browser.FindBarUiState
import com.etched.browser.browser.ImmersiveScrollingMode
import com.etched.browser.browser.MiniPlayerRules
import com.etched.browser.browser.SafeAreaPlan
import com.etched.browser.browser.SafeAreaRules
import com.etched.browser.browser.SystemInsetsPx
import com.etched.browser.browser.ThemeColorResolver
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.browser.normalizeSiteHost
import com.etched.browser.coreui.components.CastRouteSheet
import com.etched.browser.coreui.components.FindInPageBar
import com.etched.browser.coreui.components.FloatingPillBar
import com.etched.browser.coreui.components.MediaMiniPlayer
import com.etched.browser.coreui.components.PillAutoHideController
import com.etched.browser.coreui.components.PipVideoViewportHost
import com.etched.browser.coreui.components.PullRefreshLayout
import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.PullRefreshUiState
import com.etched.browser.coreui.components.PullToRefreshStateMachine
import com.etched.browser.coreui.components.VideoMiniPlayerChrome
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.EtchedOverlayHost
import com.etched.browser.coreui.overlays.EtchedSheet
import com.etched.browser.coreui.overlays.GlassToastController
import com.etched.browser.coreui.overlays.GlassToastHost
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.coreui.overlays.OverlayBackdropContext
import com.etched.browser.coreui.overlays.WebPromptOverlay
import com.etched.browser.coreui.screens.CommandSheet
import com.etched.browser.coreui.screens.DownloadConfirmSheet
import com.etched.browser.coreui.screens.DownloadOptionsSheet
import com.etched.browser.coreui.screens.DuplicateDownloadSheet
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.screens.ExtensionInstallPromptDialog
import com.etched.browser.coreui.screens.ExtensionsScreen
import com.etched.browser.coreui.screens.HomepageCustomizeSheet
import com.etched.browser.coreui.screens.LinkPeekSheet
import com.etched.browser.coreui.screens.OmniboxOverlay
import com.etched.browser.coreui.screens.OnboardingScreen
import com.etched.browser.coreui.screens.DrawerMotion
import com.etched.browser.coreui.screens.DrawerReturnStrip
import com.etched.browser.coreui.screens.drawerOpenPan
import com.etched.browser.coreui.screens.LocalPanelsDrawer
import com.etched.browser.coreui.screens.PanelsDrawerContent
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.coreui.screens.drawerBackLayer
import com.etched.browser.coreui.screens.drawerCard
import com.etched.browser.coreui.screens.rememberDisplayCornerRadius
import com.etched.browser.coreui.screens.rememberPanelsDrawerState
import com.etched.browser.coreui.screens.SettingsScreen
import com.etched.browser.coreui.screens.ShortcutEditorSheet
import com.etched.browser.coreui.screens.SitePanelSheet
import com.etched.browser.coreui.screens.StartPage
import com.etched.browser.coreui.screens.TabSwitcherScreen
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.LocalBackStack
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.PullGestureHandler
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.ShortcutRecord
import com.etched.browser.engineapi.StatusBarColorRules
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.WebPromptOutcome
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EtchedOverlay {
    NONE,
    OMNIBOX,
    MENU,
    TAB_SWITCHER,
    SETTINGS,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    EXTENSIONS,
    SITE_PANEL,
    CLEAR_DATA,
    ONBOARDING,
}

@Stable
internal class ShellUiState(
    overlayState: MutableState<EtchedOverlay>,
    settingsPageOverrideState: MutableState<SettingsDestination>,
) {
    var overlayState by mutableStateOf(overlayState)
    var settingsPageOverrideState by mutableStateOf(settingsPageOverrideState)

    var overlay: EtchedOverlay
        get() = overlayState.value
        set(value) {
            overlayState.value = value
        }

    var settingsPageOverride: SettingsDestination
        get() = settingsPageOverrideState.value
        set(value) {
            settingsPageOverrideState.value = value
        }

    var settingsReturnOverlay by mutableStateOf<EtchedOverlay?>(null)

    fun openSettingsPage(
        page: SettingsDestination,
        returnTo: EtchedOverlay? = null,
    ) {
        settingsPageOverride = page
        settingsReturnOverlay = returnTo
        overlay = EtchedOverlay.SETTINGS
    }

    fun closeSettingsOverlay() {
        val target = settingsReturnOverlay ?: EtchedOverlay.NONE
        settingsReturnOverlay = null
        settingsPageOverride = SettingsDestination.MAIN
        overlay = target
    }

    var switcherInitialArchive by mutableStateOf(false)
    var initialExtensionDetailId by mutableStateOf<String?>(null)
    var showCastSheet by mutableStateOf(false)
    var downloadDeleteCandidate by mutableStateOf<DownloadItem?>(null)
    val backStack = BackStack()
    var lastExitBackMs by mutableLongStateOf(0L)
    var showCustomizeSheet by mutableStateOf(false)
    var showAddShortcutSheet by mutableStateOf(false)
    var editingShortcut by mutableStateOf<ShortcutRecord?>(null)
    var showClearDownloadsConfirm by mutableStateOf(false)
    var downloadOptionsItem by mutableStateOf<DownloadItem?>(null)
    var devToolsOpen by mutableStateOf(false)
    var devToolsPicking by mutableStateOf(false)
    var devToolsInitialPickedPath by mutableStateOf<List<Int>?>(null)

    var pillHidden by mutableStateOf(false)
    var pillRevealNonce by mutableIntStateOf(0)
    var mediaChromeHidden by mutableStateOf(false)
    var mediaChromeTouchTick by mutableIntStateOf(0)
    var pillHeightPx by mutableIntStateOf(0)
    var miniPlayerHeightPx by mutableIntStateOf(0)
    var pillDragging by mutableStateOf(false)

    val findControllers = mutableMapOf<String, FindBarController>()
    var findUi by mutableStateOf(FindBarUiState())
    var findBarHeightPx by mutableIntStateOf(0)

    fun openFind(tabId: String?, prefill: String = "") {
        val controller = findControllers.getOrPut(tabId.orEmpty()) { FindBarController() }
        controller.open(prefill)
        findUi = controller.uiState
    }

    fun closeFind(
        tabId: String?,
        onClearFind: () -> Unit,
        keyboardController: SoftwareKeyboardController?,
        clearHighlights: Boolean = true,
    ) {
        val controller = findControllers.getOrPut(tabId.orEmpty()) { FindBarController() }
        controller.close()
        findUi = controller.uiState
        if (clearHighlights) onClearFind()
        keyboardController?.hide()
    }
}

@Composable
internal fun rememberShellUiState(
    onboardingCompleted: Boolean,
    initialOverlay: EtchedOverlay?,
    initialSettingsPage: SettingsDestination,
): ShellUiState {
    val overlayState = remember(onboardingCompleted, initialOverlay) {
        mutableStateOf(
            initialOverlay ?: if (onboardingCompleted) EtchedOverlay.NONE else EtchedOverlay.ONBOARDING,
        )
    }
    val settingsPageOverrideState = remember(initialSettingsPage) {
        mutableStateOf(initialSettingsPage)
    }
    return remember {
        ShellUiState(overlayState, settingsPageOverrideState)
    }.apply {
        this.overlayState = overlayState
        this.settingsPageOverrideState = settingsPageOverrideState
    }
}

@Stable
internal class ShellPullVisualState(
    val phase: androidx.compose.runtime.State<PullRefreshPhase>,
    val progress: androidx.compose.runtime.State<Float>,
    val offsetPx: androidx.compose.runtime.State<Float>,
    val alpha: androidx.compose.runtime.State<Float>,
)

@Stable
internal class ShellSafeAreaState(
    val systemInsetsPx: SystemInsetsPx,
    val safeAreaPlan: SafeAreaPlan,
    val appliedTopPx: Int,
    val appliedLeftPx: Int,
    val appliedRightPx: Int,
    val appliedBottomPx: Int,
    val marginEase: Animatable<Float, *>,
)

/**
 * Root browser shell hosting the Gecko viewport, floating/docked navigation pill, find bar,
 * pull-to-refresh indicator, start page, mini-player, and frosted overlay sheets.
 */
@Composable
fun EtchedBrowserShell(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    navCallbacks: ShellNavigationCallbacks,
    viewportCallbacks: ShellViewportCallbacks,
    downloadCallbacks: ShellDownloadCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
    translationState: ShellTranslationState = ShellTranslationState(),
    translationCallbacks: ShellTranslationCallbacks = ShellTranslationCallbacks(),
    updaterState: ShellUpdaterState = ShellUpdaterState(),
    updaterCallbacks: ShellUpdaterCallbacks = ShellUpdaterCallbacks(),
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    syncCallbacks: com.etched.browser.coreui.screens.ShellSyncCallbacks = com.etched.browser.coreui.screens.ShellSyncCallbacks(),
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState = com.etched.browser.coreui.screens.ShellProfilesState(),
    profilesCallbacks: com.etched.browser.coreui.screens.ShellProfilesCallbacks = com.etched.browser.coreui.screens.ShellProfilesCallbacks(),
    webAppsState: com.etched.browser.coreui.screens.ShellWebAppsState = com.etched.browser.coreui.screens.ShellWebAppsState(),
    webAppsCallbacks: com.etched.browser.coreui.screens.ShellWebAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(),
    initialOverlay: EtchedOverlay? = null,
    initialSettingsPage: SettingsDestination = SettingsDestination.MAIN,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    toastController: GlassToastController = remember { GlassToastController() },
    peekContentSlot: @Composable () -> Unit = {},
    popupContentSlot: @Composable () -> Unit,
    engineContentSlot: @Composable () -> Unit,
) {
    val ui = rememberShellUiState(settings.onboardingCompleted, initialOverlay, initialSettingsPage)
    LaunchedEffect(tabState.quickSearchTrigger) {
        if (tabState.quickSearchTrigger > 0) {
            ui.overlay = EtchedOverlay.OMNIBOX
        }
    }
    val pillHaze = rememberHazeState()
    val currentState = tabState.currentState
    val isRestoring = tabState.startupMode == com.etched.browser.engineapi.StartupShellMode.RESTORING
    val isStartPage = !isRestoring && currentState.url == "about:blank"
    val isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP
    val resolvedSearchEngine = settings.resolveSearchEngine(currentState.isPrivate)
    val animationsEnabled = rememberAnimationsEnabled()
    val hideChrome = mediaAndPromptsState.isInPipMode || currentState.isFullscreen
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val pillHideBlocked = isPillHideBlocked(
        hideChrome = hideChrome,
        overlay = ui.overlay,
        imeVisible = imeVisible,
        showCastSheet = ui.showCastSheet,
        securityState = securityState,
        mediaAndPromptsState = mediaAndPromptsState,
    )

    val findOpen = ui.findUi.isOpen
    val findEnabled = !isStartPage && !hideChrome &&
        !ThemeColorResolver.isSpecialOrInternalPage(currentState.url)

    var showTranslateSheet by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    LaunchedEffect(tabState.selectedTabId, ui.overlay) {
        if (ui.overlay != EtchedOverlay.NONE) showTranslateSheet = false
    }
    // Periodic backdrop refresh only for channels with a visible consumer:
    // the pill while plain browsing, the full frame while any overlay that
    // draws over the page snapshot is open. Direct/forced captures (scroll,
    // navigation, overlay open) are unaffected.
    LaunchedEffect(
        hideChrome, ui.overlay, ui.showCastSheet, showTranslateSheet, showUpdateSheet,
        mediaAndPromptsState.activeLinkPeek, mediaAndPromptsState.activeWebPrompt,
        securityState.activePopupTitle,
    ) {
        viewportCallbacks.onBackdropConsumersChanged(
            !hideChrome && ui.overlay == EtchedOverlay.NONE,
            ui.overlay != EtchedOverlay.NONE || ui.showCastSheet ||
                showTranslateSheet || showUpdateSheet ||
                mediaAndPromptsState.activeLinkPeek != null ||
                mediaAndPromptsState.activeWebPrompt != null ||
                securityState.activePopupTitle != null,
        )
    }
    LaunchedEffect(updaterState.openSheetSignal) {
        if (updaterState.openSheetSignal > 0 && updaterState.enabled) {
            if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                navCallbacks.onCaptureOverlaySnapshot()
            }
            showUpdateSheet = true
        }
    }
    LaunchedEffect(updaterState.openChangelogSignal) {
        if (updaterState.openChangelogSignal > 0) {
            ui.settingsPageOverride = SettingsDestination.ABOUT
            ui.overlay = EtchedOverlay.SETTINGS
        }
    }
    LaunchedEffect(tabState.selectedTabId) {
        showTranslateSheet = false
    }
    LaunchedEffect(tabState.tabs) {
        val liveIds = tabState.tabs.map { it.id }.toSet()
        ui.findControllers.keys.retainAll(liveIds)
    }

    ShellAutoHideAndMediaEffects(
        settings = settings,
        tabState = tabState,
        mediaAndPromptsState = mediaAndPromptsState,
        ui = ui,
        isStartPage = isStartPage,
        hideChrome = hideChrome,
        pillHideBlocked = pillHideBlocked,
        viewportCallbacks = viewportCallbacks,
    )
    ShellFindEffects(
        tabState = tabState,
        ui = ui,
        openFindNonce = mediaAndPromptsState.openFindNonce,
        findEnabled = findEnabled,
        navCallbacks = navCallbacks,
    )
    val (bottomAppliedTarget, bottomDockFraction) = rememberShellBottomDockFraction(
        settings = settings,
        tabState = tabState,
        visualState = visualState,
        ui = ui,
        isStartPage = isStartPage,
        isTopToolbar = isTopToolbar,
        imeVisible = imeVisible,
        hideChrome = hideChrome,
        pillHideBlocked = pillHideBlocked,
        animationsEnabled = animationsEnabled,
    )
    val pullVisual = rememberShellPullRefreshState(
        settings = settings,
        tabState = tabState,
        ui = ui,
        isStartPage = isStartPage,
        hideChrome = hideChrome,
        imeVisible = imeVisible,
        isInAppPip = mediaAndPromptsState.isInAppPip,
        bottomAppliedTarget = bottomAppliedTarget,
        animationsEnabled = animationsEnabled,
        navCallbacks = navCallbacks,
        viewportCallbacks = viewportCallbacks,
    )

    val effectivePillHidden = ui.pillHidden ||
        (ui.mediaChromeHidden && mediaAndPromptsState.mediaState?.tabId == tabState.selectedTabId)
    val pillHiddenFraction by animateFloatAsState(
        targetValue = if (effectivePillHidden) 1f else 0f,
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 380f) else snap(),
        label = "pillAutoHide",
    )
    val mediaChromeHiddenFraction by animateFloatAsState(
        targetValue = if (ui.mediaChromeHidden) 1f else 0f,
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 380f) else snap(),
        label = "mediaChromeAutoHide",
    )

    val statusBarDarkIcons = rememberShellSystemChromeEffects(
        settings = settings,
        tabState = tabState,
        securityState = securityState,
        visualState = visualState,
        mediaAndPromptsState = mediaAndPromptsState,
        ui = ui,
        hideChrome = hideChrome,
        animationsEnabled = animationsEnabled,
        toastController = toastController,
        navCallbacks = navCallbacks,
        securityCallbacks = securityCallbacks,
    )

    EtchedTheme(
        settings = settings,
        isPrivate = currentState.isPrivate,
        paletteOverride = visualState.paletteOverride,
        refreshKey = visualState.themeRefreshKey,
        statusBarUseDarkIcons = statusBarDarkIcons,
    ) {
        CompositionLocalProvider(LocalBackStack provides ui.backStack) {
            com.etched.browser.coreui.components.IncognitoKeyboardScope(
                enabled = settings.incognitoKeyboardEnabled,
            ) {
            ShellBackDispatchEffect(
                tabState = tabState,
                securityState = securityState,
                mediaAndPromptsState = mediaAndPromptsState,
                settings = settings,
                ui = ui,
                toastController = toastController,
                navCallbacks = navCallbacks,
                securityCallbacks = securityCallbacks,
                mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
            )

            val hasBlockingOverlay = findOpen || ui.devToolsOpen || isPillHideBlocked(
                hideChrome = false,
                overlay = ui.overlay,
                imeVisible = false,
                showCastSheet = ui.showCastSheet,
                securityState = securityState,
                mediaAndPromptsState = mediaAndPromptsState,
            )
            val isActiveProfileLocked = securityState.profileLockState.isLocked(profilesState.activeProfileId)
            LaunchedEffect(settings.devToolsEnabled, isActiveProfileLocked, isStartPage) {
                if (!settings.devToolsEnabled || isActiveProfileLocked || isStartPage) {
                    ui.devToolsOpen = false
                    ui.devToolsPicking = false
                    ui.devToolsInitialPickedPath = null
                }
            }
            LaunchedEffect(securityState.devToolsState.pickedElementEvent, tabState.selectedTabId) {
                val ev = securityState.devToolsState.pickedElementEvent ?: return@LaunchedEffect
                if (ui.devToolsPicking && ev.first == tabState.selectedTabId && settings.devToolsEnabled && !isActiveProfileLocked) {
                    ui.devToolsPicking = false
                    ui.devToolsInitialPickedPath = ev.second
                    ui.devToolsOpen = true
                }
                securityCallbacks.devToolsCallbacks.onConsumePickedElement()
            }
            var lastAutoPromptGen by remember(profilesState.activeProfileId) { mutableIntStateOf(-1) }
            LaunchedEffect(
                isActiveProfileLocked,
                profilesState.activeProfileId,
                securityState.profileLockState.lockGeneration,
                securityState.profileLockState.inFront,
                securityState.profileLockState.authUnavailableMessage,
            ) {
                val gen = securityState.profileLockState.lockGeneration
                if (isActiveProfileLocked &&
                    securityState.profileLockState.inFront &&
                    !securityState.profileLockState.authenticating &&
                    securityState.profileLockState.authUnavailableMessage == null &&
                    lastAutoPromptGen != gen
                ) {
                    lastAutoPromptGen = gen
                    securityCallbacks.onUnlockProfile(profilesState.activeProfileId)
                }
            }
            LaunchedEffect(hasBlockingOverlay) {
                viewportCallbacks.onBrowserChromeOwnsImeChanged(hasBlockingOverlay)
            }

            val shellContext = androidx.compose.ui.platform.LocalContext.current
            var launchToastQueuedBehindOther by remember(updaterState.launchToastRelease?.versionName) {
                mutableStateOf(false)
            }
            LaunchedEffect(
                updaterState.launchToastRelease,
                updaterState.enabled,
                updaterState.skippedVersion,
                updaterState.launchToastShownThisLaunch,
                updaterState.launchToastDismissedThisSession,
                updaterState.isFirstLaunchAfterFreshInstall,
                settings.updaterNotifyOnLaunch,
                settings.onboardingCompleted,
                hideChrome,
                mediaAndPromptsState.isInPipMode,
                mediaAndPromptsState.isInAppPip,
                imeVisible,
                ui.overlay,
                hasBlockingOverlay,
                showUpdateSheet,
                showTranslateSheet,
                ui.showCastSheet,
                toastController.current,
            ) {
                val rel = updaterState.launchToastRelease ?: return@LaunchedEffect
                val action = com.etched.browser.browser.updater.LaunchUpdateToastPolicy.evaluate(
                    com.etched.browser.browser.updater.LaunchUpdateUiContext(
                        updaterEnabled = updaterState.enabled,
                        notifyOnLaunch = settings.updaterNotifyOnLaunch,
                        onboardingCompleted = settings.onboardingCompleted,
                        isFirstLaunchAfterFreshInstall = updaterState.isFirstLaunchAfterFreshInstall,
                        releaseVersion = rel.versionName,
                        skippedVersion = updaterState.skippedVersion,
                        shownThisLaunch = updaterState.launchToastShownThisLaunch,
                        dismissedThisSession = updaterState.launchToastDismissedThisSession,
                        isFullscreenVideo = hideChrome,
                        isInPipMode = mediaAndPromptsState.isInPipMode || mediaAndPromptsState.isInAppPip,
                        imeVisible = imeVisible,
                        isTabOverviewActive = ui.overlay == EtchedOverlay.TAB_SWITCHER,
                        hasBlockingOverlay = hasBlockingOverlay || showUpdateSheet || showTranslateSheet || ui.showCastSheet,
                        hasActiveOtherToast = toastController.current != null,
                    ),
                )
                when (action) {
                    com.etched.browser.browser.updater.LaunchToastDisplayAction.QUEUE_BEHIND_TOAST -> {
                        launchToastQueuedBehindOther = true
                    }
                    com.etched.browser.browser.updater.LaunchToastDisplayAction.SUPPRESS_DROP -> {
                        if (launchToastQueuedBehindOther ||
                            !updaterState.enabled ||
                            !settings.updaterNotifyOnLaunch ||
                            !settings.onboardingCompleted ||
                            updaterState.isFirstLaunchAfterFreshInstall ||
                            updaterState.skippedVersion == rel.versionName ||
                            updaterState.launchToastShownThisLaunch ||
                            updaterState.launchToastDismissedThisSession
                        ) {
                            launchToastQueuedBehindOther = false
                            updaterCallbacks.onConsumeLaunchToast(false)
                        }
                    }
                    com.etched.browser.browser.updater.LaunchToastDisplayAction.SHOW -> {
                        launchToastQueuedBehindOther = false
                        updaterCallbacks.onMarkLaunchToastShown()
                        toastController.show(
                            message = shellContext.getString(R.string.updater_launch_toast_format, rel.versionName),
                            actionLabel = shellContext.getString(R.string.updater_action_update),
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                            durationMs = com.etched.browser.browser.updater.UpdaterConfig.LAUNCH_TOAST_DURATION_MS,
                            onAction = {
                                updaterCallbacks.onConsumeLaunchToast(true)
                                if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                                    navCallbacks.onCaptureOverlaySnapshot()
                                }
                                showUpdateSheet = true
                            },
                            onDismiss = {
                                updaterCallbacks.onConsumeLaunchToast(true)
                            },
                        )
                    }
                }
            }

            val nextIncoming = syncCallbacks.zenSyncState.incomingTabs.firstOrNull()
            LaunchedEffect(nextIncoming?.index) {
                if (nextIncoming != null && settings.onboardingCompleted) {
                    val sender = nextIncoming.fromDeviceName ?: "another device"
                    toastController.show(
                        message = "Tab from $sender: ${nextIncoming.title.ifBlank { nextIncoming.url }}",
                        actionLabel = "Open",
                        kind = GlassToastKind.ACTION,
                        durationMs = 8000L,
                        onAction = {
                            syncCallbacks.zenSyncCallbacks.onOpenIncomingTab(nextIncoming.index)
                        },
                        onDismiss = {
                            syncCallbacks.zenSyncCallbacks.onDismissIncomingTab(nextIncoming.index)
                        },
                    )
                }
            }

            val toastBottomGap = computeToastBottomGapDp(
                hideChrome = hideChrome,
                overlay = ui.overlay,
                isTopToolbar = isTopToolbar,
                imeVisible = imeVisible,
                pillHeightPx = ui.pillHeightPx,
                pillHiddenFraction = pillHiddenFraction,
                mediaState = mediaAndPromptsState.mediaState,
                mediaChromeHiddenFraction = mediaChromeHiddenFraction,
                findOpen = findOpen,
                findBarHeightPx = ui.findBarHeightPx,
            )

            val drawer = rememberPanelsDrawerState(initiallyOpen = false)
            val drawerAllowed = !hideChrome && !mediaAndPromptsState.isInPipMode
            val drawerOpenGestureEnabled = drawerAllowed &&
                !imeVisible &&
                !findOpen &&
                ui.overlay == EtchedOverlay.NONE &&
                !ui.showCustomizeSheet &&
                !ui.showAddShortcutSheet &&
                ui.editingShortcut == null
            LaunchedEffect(drawerAllowed) {
                if (!drawerAllowed && drawer.isOpen) drawer.closeImmediate()
            }
            RegisterBackHandler(
                BackPriority.FIND_SELECTION,
                enabled = drawerAllowed && drawer.isOpen &&
                    (ui.overlay == EtchedOverlay.NONE || ui.overlay == EtchedOverlay.TAB_SWITCHER),
            ) {
                drawer.close()
            }

            EtchedOverlayHost(
                hasActiveOverlay = hasBlockingOverlay || drawer.isOpen,
                backdrop = OverlayBackdropContext(
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    snapshot = visualState.backdropSnapshots.overlaySnapshot,
                    backdropState = visualState.pillBackdropState,
                    glassEnabled = settings.glassEnabled,
                    glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                ),
                toast = {
                    GlassToastHost(
                        toast = toastController.current,
                        bottomGap = toastBottomGap,
                        onDismiss = { id -> toastController.dismiss(id) },
                    )
                },
                content = {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val density = LocalDensity.current
                        val widthPx = constraints.maxWidth.toFloat()
                        val travelPx = with(density) {
                            DrawerMotion.travel(widthPx, DrawerMotion.MaxTravel.toPx())
                        }
                        val widthDp = with(density) { widthPx.toDp() }
                        val travelDp = with(density) { travelPx.toDp() }
                        SideEffect { drawer.travelPx = travelPx }

                        if (drawerAllowed) {
                            PanelsDrawerContent(
                                drawer = drawer,
                                settings = settings,
                                tabState = tabState,
                                ui = ui,
                                navCallbacks = navCallbacks,
                                downloadCallbacks = downloadCallbacks,
                                syncCallbacks = syncCallbacks,
                                contentStartInset = (widthDp - travelDp).coerceAtLeast(0.dp),
                                onOpenUrl = { url ->
                                    ui.overlay = EtchedOverlay.NONE
                                    navCallbacks.onNavigate(url)
                                },
                                onOpenSettingsPage = { dest ->
                                    ui.settingsPageOverride = dest
                                    ui.overlay = EtchedOverlay.SETTINGS
                                },
                                isProfileLocked = isActiveProfileLocked,
                                onUnlockProfile = { securityCallbacks.onUnlockProfile(profilesState.activeProfileId) },
                                modifier = Modifier.drawerBackLayer(drawer),
                            )
                        }

                        CompositionLocalProvider(
                            LocalPanelsDrawer provides if (drawerAllowed) drawer else null,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawerCard(drawer, rememberDisplayCornerRadius()),
                            ) {
                                com.etched.browser.coreui.theme.rememberBackdropLayer(
                                    id = "browser_page",
                                    kind = com.etched.browser.coreui.theme.BackdropLayerKind.BROWSER_PAGE,
                                    source = if (isStartPage) {
                                        com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(pillHaze)
                                    } else {
                                        com.etched.browser.coreui.theme.BackdropLayerSource.Snapshot(
                                            bitmap = visualState.backdropSnapshots.overlaySnapshot,
                                            state = visualState.pillBackdropState,
                                            averageArgb = visualState.overlayBackdropArgb,
                                        )
                                    },
                                )
                                val safeArea = rememberShellSafeAreaState(
                                    settings = settings,
                                    tabState = tabState,
                                    ui = ui,
                                    isStartPage = isStartPage,
                                    isTopToolbar = isTopToolbar,
                                    isInPipMode = mediaAndPromptsState.isInPipMode,
                                    pillHiddenFraction = pillHiddenFraction,
                                    bottomDockFraction = bottomDockFraction,
                                    chromeOwnsIme = hasBlockingOverlay,
                                    animationsEnabled = animationsEnabled,
                                    viewportCallbacks = viewportCallbacks,
                                )
                                ShellViewportAndMediaLayer(
                                    settings = settings,
                                    tabState = tabState,
                                    profilesState = profilesState,
                                    visualState = visualState,
                                    mediaAndPromptsState = mediaAndPromptsState,
                                    ui = ui,
                                    safeArea = safeArea,
                                    pillHaze = pillHaze,
                                    isRestoring = isRestoring,
                                    isStartPage = isStartPage,
                                    isTopToolbar = isTopToolbar,
                                    hideChrome = hideChrome,
                                    animationsEnabled = animationsEnabled,
                                    bottomDockFraction = bottomDockFraction,
                                    mediaChromeHiddenFraction = mediaChromeHiddenFraction,
                                    extensions = securityState.extensions,
                                    resolvedSearchEngine = resolvedSearchEngine,
                                    navCallbacks = navCallbacks,
                                    mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
                                    onHomepageDrawn = viewportCallbacks.onHomepageDrawn,
                                    drawerOpenGestureEnabled = drawerOpenGestureEnabled,
                                    engineContentSlot = engineContentSlot,
                                )
                                ShellChromeAndFindLayer(
                                    settings = settings,
                                    tabState = tabState,
                                    profilesState = profilesState,
                                    profilesCallbacks = profilesCallbacks,
                                    visualState = visualState,
                                    ui = ui,
                                    safeArea = safeArea,
                                    pullVisual = pullVisual,
                                    pillHaze = pillHaze,
                                    isStartPage = isStartPage,
                                    isTopToolbar = isTopToolbar,
                                    hideChrome = hideChrome,
                                    animationsEnabled = animationsEnabled,
                                    pillHiddenFraction = pillHiddenFraction,
                                    bottomDockFraction = bottomDockFraction,
                                    securityState = securityState,
                                    resolvedSearchEngine = resolvedSearchEngine,
                                    translationState = translationState,
                                    translationCallbacks = translationCallbacks,
                                    showTranslateSheet = showTranslateSheet,
                                    onOpenTranslate = {
                                        if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                                            navCallbacks.onCaptureOverlaySnapshot()
                                        }
                                        showTranslateSheet = true
                                    },
                                    updaterState = updaterState,
                                    updaterCallbacks = updaterCallbacks,
                                    showUpdateSheet = showUpdateSheet,
                                    onOpenUpdateSheet = {
                                        if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                                            navCallbacks.onCaptureOverlaySnapshot()
                                        }
                                        showUpdateSheet = true
                                    },
                                    navCallbacks = navCallbacks,
                                    viewportCallbacks = viewportCallbacks,
                                )
                                ShellHomepageSheetsLayer(
                                    settings = settings,
                                    tabState = tabState,
                                    ui = ui,
                                    navCallbacks = navCallbacks,
                                )
                                if (isActiveProfileLocked) {
                                    val activeProf = profilesState.activeProfile
                                    val others = profilesState.profiles.filter { it.id != activeProf.id }
                                    com.etched.browser.coreui.screens.ProfileLockCover(
                                        profileName = activeProf.name,
                                        glassEnabled = settings.glassEnabled,
                                        authenticating = securityState.profileLockState.authenticating,
                                        unavailableMessage = securityState.profileLockState.authUnavailableMessage,
                                        otherProfiles = others,
                                        lockedProfileIds = securityState.profileLockState.lockedProfileIds,
                                        isAppLock = securityState.profileLockState.appLocked,
                                        onUnlock = { securityCallbacks.onUnlockProfile(activeProf.id) },
                                        onSwitchProfile = { targetId -> profilesCallbacks.onSwitchProfile(targetId) },
                                        modifier = Modifier
                                            .zIndex(10f)
                                            .drawerOpenPan(drawer = drawer, enabled = drawerOpenGestureEnabled),
                                    )
                                } else {
                                    ShellOmniboxAndTabSwitcherLayer(
                                        settings = settings,
                                        tabState = tabState,
                                        profilesState = profilesState,
                                        profilesCallbacks = profilesCallbacks,
                                        visualState = visualState,
                                        ui = ui,
                                        pillHaze = pillHaze,
                                        isStartPage = isStartPage,
                                        animationsEnabled = animationsEnabled,
                                        resolvedSearchEngine = resolvedSearchEngine,
                                        navCallbacks = navCallbacks,
                                        isProfileLocked = isActiveProfileLocked,
                                        syncCallbacks = syncCallbacks,
                                    )
                                    ShellOverlayScreensLayer(
                                        settings = settings,
                                        tabState = tabState,
                                        securityState = securityState,
                                        visualState = visualState,
                                        ui = ui,
                                        pillHaze = pillHaze,
                                        isStartPage = isStartPage,
                                        findEnabled = findEnabled,
                                        aboutInfo = aboutInfo,
                                        translationState = translationState,
                                        translationCallbacks = translationCallbacks,
                                        showTranslateSheet = showTranslateSheet,
                                        onOpenTranslate = {
                                            if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                                                navCallbacks.onCaptureOverlaySnapshot()
                                            }
                                            showTranslateSheet = true
                                        },
                                        onDismissTranslateSheet = { showTranslateSheet = false },
                                        updaterState = updaterState,
                                        updaterCallbacks = updaterCallbacks,
                                        syncState = syncState,
                                        syncCallbacks = syncCallbacks,
                                        profilesState = profilesState,
                                        profilesCallbacks = profilesCallbacks,
                                        webAppsState = webAppsState,
                                        webAppsCallbacks = webAppsCallbacks,
                                        showUpdateSheet = showUpdateSheet,
                                        onOpenUpdateSheet = {
                                            if (ui.overlay == EtchedOverlay.NONE && !isStartPage) {
                                                navCallbacks.onCaptureOverlaySnapshot()
                                            }
                                            showUpdateSheet = true
                                        },
                                        onDismissUpdateSheet = { showUpdateSheet = false },
                                        toastController = toastController,
                                        navCallbacks = navCallbacks,
                                        downloadCallbacks = downloadCallbacks,
                                        securityCallbacks = securityCallbacks,
                                    )
                                    ShellFloatingSheetsLayer(
                                        settings = settings,
                                        tabState = tabState,
                                        securityState = securityState,
                                        visualState = visualState,
                                        mediaAndPromptsState = mediaAndPromptsState,
                                        ui = ui,
                                        hideChrome = hideChrome,
                                        devToolsState = securityState.devToolsState,
                                        devToolsCallbacks = securityCallbacks.devToolsCallbacks,
                                        navCallbacks = navCallbacks,
                                        downloadCallbacks = downloadCallbacks,
                                        securityCallbacks = securityCallbacks,
                                        mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
                                        peekContentSlot = peekContentSlot,
                                        popupContentSlot = popupContentSlot,
                                    )
                                }
                            }
                        }

                        if (drawerAllowed) {
                            DrawerReturnStrip(
                                drawer = drawer,
                                stripWidth = (widthDp - travelDp).coerceAtLeast(0.dp),
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                        }
                    }
                },
                overlays = {
                    if (!isActiveProfileLocked) {
                        ShellPromptsOverlayLayer(
                            settings = settings,
                            tabState = tabState,
                            securityState = securityState,
                            mediaAndPromptsState = mediaAndPromptsState,
                            ui = ui,
                            downloadCallbacks = downloadCallbacks,
                            mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
                        )
                        mediaAndPromptsState.extraOverlaySlot?.invoke()
                    }
                },
            )
        }
        }
    }
}

