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
import com.etched.browser.coreui.screens.ClearDataScreen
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
import com.etched.browser.coreui.screens.SettingsDestination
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
    EXTENSIONS,
    SITE_PANEL,
    CLEAR_DATA,
    ONBOARDING,
}

@Stable
private class ShellUiState(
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

    var switcherInitialArchive by mutableStateOf(false)
    var menuInitialDownloads by mutableStateOf(false)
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
private fun rememberShellUiState(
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
private class ShellPullVisualState(
    val pullUiState: PullRefreshUiState,
    val pullVisible: Boolean,
    val offsetPx: Float,
    val alpha: Float,
)

@Stable
private class ShellSafeAreaState(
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
    val pillHaze = rememberHazeState()
    val currentState = tabState.currentState
    val isStartPage = currentState.url == "about:blank"
    val isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP
    val resolvedSearchEngine = SearchEngine.resolve(
        settings.searchEngineId,
        settings.customSearchName,
        settings.customSearchUrlTemplate,
        settings.customSuggestUrlTemplate,
    )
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

            val hasBlockingOverlay = findOpen || isPillHideBlocked(
                hideChrome = false,
                overlay = ui.overlay,
                imeVisible = false,
                showCastSheet = ui.showCastSheet,
                securityState = securityState,
                mediaAndPromptsState = mediaAndPromptsState,
            )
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

            val nextIncoming = syncState.incomingTabs.firstOrNull()
            LaunchedEffect(nextIncoming?.id) {
                if (nextIncoming != null && settings.onboardingCompleted) {
                    toastController.show(
                        message = "Tab from ${nextIncoming.fromDeviceName}: ${nextIncoming.title}",
                        actionLabel = "Open",
                        kind = GlassToastKind.ACTION,
                        durationMs = 8000L,
                        onAction = {
                            syncCallbacks.onConsumeIncomingTab(nextIncoming.id)
                            navCallbacks.onOpenUrlInNewTab(nextIncoming.url)
                        },
                        onDismiss = {
                            syncCallbacks.onDismissIncomingTab(nextIncoming.id)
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
            )

            EtchedOverlayHost(
                hasActiveOverlay = hasBlockingOverlay,
                backdrop = OverlayBackdropContext(
                    hazeState = if (isStartPage) pillHaze else null,
                    hasHazeSource = isStartPage,
                    snapshot = visualState.overlaySnapshot,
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
                    com.etched.browser.coreui.theme.rememberBackdropLayer(
                        id = "browser_page",
                        kind = com.etched.browser.coreui.theme.BackdropLayerKind.BROWSER_PAGE,
                        source = if (isStartPage) {
                            com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(pillHaze)
                        } else {
                            com.etched.browser.coreui.theme.BackdropLayerSource.Snapshot(
                                bitmap = visualState.overlaySnapshot,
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
                        isStartPage = isStartPage,
                        isTopToolbar = isTopToolbar,
                        hideChrome = hideChrome,
                        animationsEnabled = animationsEnabled,
                        mediaChromeHiddenFraction = mediaChromeHiddenFraction,
                        extensions = securityState.extensions,
                        resolvedSearchEngine = resolvedSearchEngine,
                        navCallbacks = navCallbacks,
                        mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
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
                        securityState = securityState,
                        visualState = visualState,
                        mediaAndPromptsState = mediaAndPromptsState,
                        ui = ui,
                        hideChrome = hideChrome,
                        navCallbacks = navCallbacks,
                        downloadCallbacks = downloadCallbacks,
                        securityCallbacks = securityCallbacks,
                        mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
                        peekContentSlot = peekContentSlot,
                        popupContentSlot = popupContentSlot,
                    )
                },
                overlays = {
                    ShellPromptsOverlayLayer(
                        settings = settings,
                        tabState = tabState,
                        securityState = securityState,
                        mediaAndPromptsState = mediaAndPromptsState,
                        ui = ui,
                        downloadCallbacks = downloadCallbacks,
                        mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
                    )
                },
            )
        }
    }
}

private fun isPillHideBlocked(
    hideChrome: Boolean,
    overlay: EtchedOverlay,
    imeVisible: Boolean,
    showCastSheet: Boolean,
    securityState: ShellSecurityState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
): Boolean = hideChrome ||
    overlay != EtchedOverlay.NONE ||
    imeVisible ||
    showCastSheet ||
    securityState.activePopupTitle != null ||
    mediaAndPromptsState.activeLinkPeek != null ||
    securityState.pendingSitePermissionPrompt != null ||
    securityState.pendingExtensionPrompt != null ||
    mediaAndPromptsState.pendingDownloadConfirm != null ||
    mediaAndPromptsState.duplicateDownloadPrompt != null ||
    mediaAndPromptsState.activeWebPrompt != null

@Composable
private fun computeToastBottomGapDp(
    hideChrome: Boolean,
    overlay: EtchedOverlay,
    isTopToolbar: Boolean,
    imeVisible: Boolean,
    pillHeightPx: Int,
    pillHiddenFraction: Float,
    mediaState: com.etched.browser.engineapi.MediaPlaybackState?,
    mediaChromeHiddenFraction: Float,
): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val navBottomPx = with(density) { WindowInsets.navigationBars.getBottom(density) }
    val pillVisibleDp = if (!hideChrome && overlay == EtchedOverlay.NONE && !isTopToolbar && !imeVisible) {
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
    return pillVisibleDp + miniClearanceDp + 2.dp
}

@Composable
private fun ShellAutoHideAndMediaEffects(
    settings: BrowserSettings,
    tabState: ShellTabState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    isStartPage: Boolean,
    hideChrome: Boolean,
    pillHideBlocked: Boolean,
    viewportCallbacks: ShellViewportCallbacks,
) {
    val density = LocalDensity.current
    val autoHideEnabled = settings.immersiveScrolling != ImmersiveScrollingMode.OFF && !isStartPage
    val hideThresholdPx = with(density) { 24.dp.toPx() }
    val revealThresholdPx = with(density) { 12.dp.toPx() }
    val autoHideController = remember(hideThresholdPx, revealThresholdPx) {
        PillAutoHideController(hideThresholdPx = hideThresholdPx, revealThresholdPx = revealThresholdPx)
    }
    val mediaChromeController = remember { com.etched.browser.coreui.components.MediaChromeAutoHideController() }
    val mediaState = mediaAndPromptsState.mediaState
    val mediaPlayingActive = !isStartPage && !mediaAndPromptsState.isInAppPip &&
        mediaState?.isActive == true && mediaState.isPlaying

    LaunchedEffect(ui.pillRevealNonce) {
        if (ui.pillRevealNonce > 0) {
            autoHideController.reveal()
            ui.pillHidden = false
        }
    }
    LaunchedEffect(tabState.selectedTabId, tabState.currentState.isLoading) {
        if (tabState.currentState.isLoading) {
            autoHideController.reveal()
            ui.pillHidden = false
        }
    }
    LaunchedEffect(tabState.selectedTabId) {
        autoHideController.resetForTabOrNavigation(initialScrollY = tabState.activeScrollY)
        ui.pillHidden = false
        ui.mediaChromeHidden = mediaChromeController.reset()
        ui.mediaChromeTouchTick++
    }
    LaunchedEffect(mediaPlayingActive, pillHideBlocked) {
        ui.mediaChromeHidden = mediaChromeController.syncState(
            mediaActive = !isStartPage && mediaState?.isActive == true,
            isPlaying = mediaState?.isPlaying == true,
            blockedByUi = pillHideBlocked,
        )
    }
    LaunchedEffect(mediaPlayingActive, pillHideBlocked, ui.mediaChromeTouchTick) {
        if (mediaPlayingActive && !pillHideBlocked) {
            delay(4_000L)
            ui.mediaChromeHidden = mediaChromeController.onIdleTimeout(
                mediaActive = true,
                isPlaying = true,
                blockedByUi = false,
            )
        }
    }
    DisposableEffect(viewportCallbacks.onRegisterViewportTapHandler, mediaPlayingActive) {
        viewportCallbacks.onRegisterViewportTapHandler {
            if (mediaPlayingActive) {
                val wasHidden = ui.mediaChromeHidden
                ui.mediaChromeHidden = mediaChromeController.onViewportTap()
                ui.mediaChromeTouchTick++
                if (wasHidden || ui.pillHidden) {
                    autoHideController.reveal()
                    ui.pillHidden = false
                    viewportCallbacks.onRevealPillRequest()
                }
            }
        }
        onDispose { viewportCallbacks.onRegisterViewportTapHandler(null) }
    }
    LaunchedEffect(tabState.activeScrollY, autoHideEnabled, pillHideBlocked, ui.mediaChromeHidden) {
        val nextHidden = autoHideController.onScrollY(
            newScrollY = tabState.activeScrollY,
            enabled = autoHideEnabled,
            blockedByUi = pillHideBlocked,
        )
        if (ui.pillHidden != nextHidden) {
            if (!nextHidden && !ui.mediaChromeHidden) viewportCallbacks.onRevealPillRequest()
            ui.pillHidden = nextHidden
        }
    }
}

@Composable
private fun ShellFindEffects(
    tabState: ShellTabState,
    ui: ShellUiState,
    openFindNonce: Int,
    findEnabled: Boolean,
    navCallbacks: ShellNavigationCallbacks,
) {
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(openFindNonce) {
        if (openFindNonce > 0 && findEnabled) ui.openFind(tabState.selectedTabId)
    }
    var prevFindTabId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tabState.selectedTabId) {
        val prevTab = prevFindTabId
        if (prevTab != null && prevTab != tabState.selectedTabId) {
            ui.findControllers[prevTab]?.close()
            navCallbacks.onClearFindForTab(prevTab)
        }
        prevFindTabId = tabState.selectedTabId
        ui.findUi = ui.findControllers.getOrPut(tabState.selectedTabId.orEmpty()) { FindBarController() }.close()
    }
    LaunchedEffect(ui.overlay) {
        if (ui.overlay != EtchedOverlay.NONE && ui.findUi.isOpen) {
            ui.closeFind(tabState.selectedTabId, navCallbacks.onClearFind, keyboardController)
        }
    }
    var prevFindGenKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tabState.selectedTabId, tabState.currentState.url) {
        val genKey = tabState.selectedTabId.orEmpty() + "|" + tabState.currentState.url.substringBefore('#')
        val prev = prevFindGenKey
        prevFindGenKey = genKey
        if (prev != null && prev != genKey && ui.findUi.isOpen) {
            ui.closeFind(tabState.selectedTabId, navCallbacks.onClearFind, keyboardController)
        }
    }
    LaunchedEffect(ui.findUi.query, ui.findUi.isOpen) {
        if (!ui.findUi.isOpen) return@LaunchedEffect
        delay(FindBarController.SEARCH_DEBOUNCE_MS)
        val queryNow = ui.findUi.query
        if (queryNow.isBlank()) {
            navCallbacks.onClearFind()
        } else {
            navCallbacks.onFindInPage(queryNow, true)
        }
    }
    LaunchedEffect(tabState.currentState.findWrapped) {
        if (tabState.currentState.findWrapped && ui.findUi.isOpen) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}

@Composable
private fun rememberShellBottomDockFraction(
    settings: BrowserSettings,
    tabState: ShellTabState,
    visualState: ShellVisualState,
    ui: ShellUiState,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    imeVisible: Boolean,
    hideChrome: Boolean,
    pillHideBlocked: Boolean,
    animationsEnabled: Boolean,
): Pair<Boolean, Float> {
    val findOpen = ui.findUi.isOpen
    val bottomGenerationKey = remember(tabState.selectedTabId, tabState.currentState.url) {
        tabState.selectedTabId.orEmpty() + "|" + tabState.currentState.url.substringBefore('#')
    }
    val bottomConflictDecider = remember(bottomGenerationKey) { BottomConflictDecider() }
    var bottomAutoDocked by remember(bottomGenerationKey) { mutableStateOf(false) }
    var bottomPixelLastEvalMs by remember(bottomGenerationKey) { mutableLongStateOf(0L) }
    var bottomLastScrollChangeMs by remember { mutableLongStateOf(0L) }
    var bottomLastMorphChangeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(tabState.activeScrollY) {
        bottomLastScrollChangeMs = System.currentTimeMillis()
    }
    LaunchedEffect(ui.pillHidden) {
        bottomLastMorphChangeMs = System.currentTimeMillis()
    }
    fun bottomIdleNow(): Boolean {
        val now = System.currentTimeMillis()
        return !pillHideBlocked && !ui.pillDragging &&
            now - bottomLastScrollChangeMs >= 300L &&
            now - bottomLastMorphChangeMs >= 400L
    }
    LaunchedEffect(visualState.bottomBarReport, tabState.activeScrollY, bottomGenerationKey, settings.bottomBarStyle) {
        val report = visualState.bottomBarReport ?: return@LaunchedEffect
        if (settings.bottomBarStyle != BottomBarStyle.AUTO || findOpen) return@LaunchedEffect
        delay(300L)
        val decision = bottomConflictDecider.onReport(
            report,
            System.currentTimeMillis(),
            bottomGenerationKey,
            idle = bottomIdleNow(),
        )
        bottomAutoDocked = decision.docked
        if (decision.pendingEnter) {
            delay(450L)
            bottomAutoDocked = bottomConflictDecider.onTick(
                System.currentTimeMillis(),
                bottomGenerationKey,
                idle = bottomIdleNow(),
            ).docked
        }
    }
    LaunchedEffect(visualState.pillBackdropSnapshot, bottomGenerationKey, settings.bottomBarStyle, tabState.activeScrollY) {
        val snapshot = visualState.pillBackdropSnapshot ?: return@LaunchedEffect
        if (settings.bottomBarStyle != BottomBarStyle.AUTO) return@LaunchedEffect
        if (bottomConflictDecider.hasDomSignal || isStartPage || hideChrome) return@LaunchedEffect
        if (!bottomIdleNow()) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - bottomPixelLastEvalMs < 1_000L) return@LaunchedEffect
        bottomPixelLastEvalMs = now
        val conflict = withContext(Dispatchers.Default) { samplePillStripBoundary(snapshot) }
        bottomAutoDocked = bottomConflictDecider.onPixelConflict(
            conflict,
            System.currentTimeMillis(),
            bottomGenerationKey,
            idle = bottomIdleNow(),
        ).docked
    }

    val bottomSuppressed = isStartPage ||
        isTopToolbar ||
        imeVisible ||
        ThemeColorResolver.isSpecialOrInternalPage(tabState.currentState.url)
    val bottomDockTarget = DockedBarRules.resolveTarget(
        style = settings.bottomBarStyle,
        autoDocked = bottomAutoDocked,
        suppressed = bottomSuppressed,
        chromeHidden = hideChrome,
    )
    var bottomAppliedTarget by remember(bottomGenerationKey) { mutableStateOf(false) }
    val bottomMorphBusy = pillHideBlocked || ui.pillDragging || findOpen
    LaunchedEffect(bottomDockTarget, bottomMorphBusy) {
        if (DockedBarRules.shouldApplyTarget(bottomMorphBusy)) {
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
                durationMillis = DockedBarGeometry.MORPH_DURATION_MS,
                easing = FastOutSlowInEasing,
            )
        } else {
            snap()
        },
        label = "bottomDockMorph",
    )
    return bottomAppliedTarget to bottomDockFraction
}

@Composable
private fun rememberShellPullRefreshState(
    settings: BrowserSettings,
    tabState: ShellTabState,
    ui: ShellUiState,
    isStartPage: Boolean,
    hideChrome: Boolean,
    imeVisible: Boolean,
    isInAppPip: Boolean,
    bottomAppliedTarget: Boolean,
    animationsEnabled: Boolean,
    navCallbacks: ShellNavigationCallbacks,
    viewportCallbacks: ShellViewportCallbacks,
): ShellPullVisualState {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val shellView = LocalView.current
    val pullThresholdPx = with(density) { PullRefreshLayout.TRIGGER_DP.dp.toPx() }
    val pullStateMachine = remember(pullThresholdPx) {
        PullToRefreshStateMachine(thresholdPx = pullThresholdPx)
    }
    var pullUiState by remember { mutableStateOf(PullRefreshUiState()) }
    var refreshObservedLoading by remember { mutableStateOf(false) }
    val currentState = tabState.currentState

    val pullGate = settings.pullToRefreshEnabled &&
        !ui.findUi.isOpen &&
        !isStartPage &&
        ui.overlay == EtchedOverlay.NONE &&
        !hideChrome &&
        !isInAppPip &&
        !imeVisible &&
        (currentState.url.startsWith("http://") || currentState.url.startsWith("https://")) &&
        !currentState.url.substringBefore('?').lowercase().endsWith(".pdf")
    val pullGateLatest by rememberUpdatedState(pullGate)
    val currentUrlLatest by rememberUpdatedState(currentState.url)
    val pullHandler = remember(pullStateMachine) {
        object : PullGestureHandler {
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

            override fun onPullReleased(dyFromDownPx: Float) {
                val triggered = pullStateMachine.onRelease(dyFromDownPx, currentUrlLatest)
                pullUiState = pullStateMachine.uiState
                if (triggered) {
                    refreshObservedLoading = false
                    navCallbacks.onReloadOrStop()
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
    val onRegisterPullTouchHandler = viewportCallbacks.onRegisterPullTouchHandler
    DisposableEffect(pullHandler) {
        onRegisterPullTouchHandler(pullHandler)
        onDispose { onRegisterPullTouchHandler(null) }
    }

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
    LaunchedEffect(tabState.selectedTabId) {
        pullUiState = pullStateMachine.onCancel()
        refreshObservedLoading = false
    }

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

    LaunchedEffect(pullUiState.phase) {
        when (pullUiState.phase) {
            PullRefreshPhase.REFRESHING -> {
                delay(PullRefreshLayout.MIN_REFRESH_MS)
                pullStateMachine.onMinTimeReached(currentIsLoadingLatest)
                pullUiState = pullStateMachine.uiState
                if (pullUiState.phase == PullRefreshPhase.REFRESHING) {
                    delay(PullRefreshLayout.MAX_REFRESH_MS - PullRefreshLayout.MIN_REFRESH_MS)
                    pullStateMachine.onTick()
                    pullUiState = pullStateMachine.uiState
                }
            }
            PullRefreshPhase.FINISHING -> {
                shellView.announceForAccessibility("Refreshed")
                delay(PullRefreshLayout.FINISH_FADE_MS)
                pullUiState = pullStateMachine.onFinished()
            }
            else -> Unit
        }
    }

    val pullHoldPx = with(density) { PullRefreshLayout.HOLD_DP.dp.toPx() }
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
            tween(PullRefreshLayout.FINISH_FADE_MS.toInt())
        } else {
            snap()
        },
        label = "pullIndicatorAlpha",
    )
    return ShellPullVisualState(
        pullUiState = pullUiState,
        pullVisible = pullVisible,
        offsetPx = pullIndicatorOffsetPx,
        alpha = pullIndicatorAlpha,
    )
}

@Composable
private fun rememberShellSystemChromeEffects(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    hideChrome: Boolean,
    animationsEnabled: Boolean,
    toastController: GlassToastController,
    navCallbacks: ShellNavigationCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
): Boolean? {
    val hostView = LocalView.current
    val currentState = tabState.currentState
    val hideSystemBars = !mediaAndPromptsState.isInPipMode &&
        ui.overlay == EtchedOverlay.NONE &&
        (currentState.isFullscreen ||
            (settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS && ui.pillHidden))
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

    val prewarmContext = LocalContext.current
    LaunchedEffect(prewarmContext, visualState.safeModeNotice == null) {
        if (visualState.safeModeNotice != null) return@LaunchedEffect
        withFrameNanos { }
        SolarIcons.entries.forEach { runCatching { prewarmContext.getDrawable(it.resId) } }
    }

    val statusBackdropArgb: Int? = if (
        settings.statusBarFollowsPage &&
        ui.overlay == EtchedOverlay.NONE &&
        !hideChrome &&
        !currentState.isFullscreen
    ) {
        visualState.pageStatusBarColor
    } else {
        null
    }
    var statusBarDarkIcons by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(statusBackdropArgb) {
        if (statusBackdropArgb == null) {
            statusBarDarkIcons = null
        } else {
            if (animationsEnabled) delay(100)
            statusBarDarkIcons = StatusBarColorRules.useDarkIcons(statusBackdropArgb)
        }
    }

    LaunchedEffect(mediaAndPromptsState.openDownloadsNonce) {
        if (mediaAndPromptsState.openDownloadsNonce > 0) {
            ui.menuInitialDownloads = true
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.MENU
        }
    }
    LaunchedEffect(securityState.extensionInstallEvent) {
        when (val ev = securityState.extensionInstallEvent) {
            is ExtensionInstallEvent.Failed -> {
                toastController.show(
                    message = "${ev.extensionName ?: "Add-on"}: ${ev.message}",
                    kind = GlassToastKind.ERROR,
                    isError = true,
                    onDismiss = securityCallbacks.onDismissExtensionEvent,
                )
            }
            is ExtensionInstallEvent.Installed -> securityCallbacks.onDismissExtensionEvent()
            null -> Unit
        }
    }
    LaunchedEffect(currentState.isFullscreen) {
        toastController.setFullscreenVideo(currentState.isFullscreen)
    }
    LaunchedEffect(tabState.undoTab?.id) {
        val closed = tabState.undoTab ?: return@LaunchedEffect
        val msg = if (closed.isPrivate) "Private tab closed" else "Closed ${closed.title}"
        toastController.show(
            message = msg,
            actionLabel = "Undo",
            kind = GlassToastKind.ACTION,
            onAction = navCallbacks.onUndoClose,
        )
    }

    return statusBarDarkIcons
}

@Composable
private fun ShellBackDispatchEffect(
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    settings: BrowserSettings,
    ui: ShellUiState,
    toastController: GlassToastController,
    navCallbacks: ShellNavigationCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentState = tabState.currentState
    val mediaState = mediaAndPromptsState.mediaState

    RegisterBackHandler(BackPriority.ADDRESS_EDITING, enabled = ui.overlay == EtchedOverlay.OMNIBOX) {
        ui.overlay = EtchedOverlay.NONE
    }
    RegisterBackHandler(BackPriority.FIND_SELECTION, enabled = ui.findUi.isOpen) {
        ui.closeFind(tabState.selectedTabId, navCallbacks.onClearFind, keyboardController)
    }
    RegisterBackHandler(BackPriority.POPUP, enabled = mediaAndPromptsState.activeWebPrompt != null) {
        mediaAndPromptsState.activeWebPrompt?.let {
            mediaAndPromptsCallbacks.onCompleteWebPrompt(it.id, WebPromptOutcome.Dismissed)
        }
    }
    RegisterBackHandler(BackPriority.POPUP, enabled = securityState.activePopupTitle != null) {
        securityCallbacks.onDismissPopup()
    }
    RegisterBackHandler(BackPriority.POPUP, enabled = ui.showCastSheet) {
        ui.showCastSheet = false
    }
    RegisterBackHandler(BackPriority.POPUP, enabled = mediaAndPromptsState.activeLinkPeek != null) {
        mediaAndPromptsCallbacks.onDismissLinkPeek()
    }
    RegisterBackHandler(BackPriority.FULLSCREEN, enabled = mediaAndPromptsState.isInAppPip) {
        mediaAndPromptsCallbacks.onExitInAppPip()
    }
    RegisterBackHandler(BackPriority.FULLSCREEN, enabled = currentState.isFullscreen) {
        navCallbacks.onExitFullscreen()
    }
    RegisterBackHandler(BackPriority.TAB_OVERVIEW, enabled = ui.overlay == EtchedOverlay.TAB_SWITCHER) {
        ui.switcherInitialArchive = false
        ui.overlay = EtchedOverlay.NONE
    }
    RegisterBackHandler(
        BackPriority.PAGE,
        enabled = ui.overlay == EtchedOverlay.EXTENSIONS ||
            ui.overlay == EtchedOverlay.CLEAR_DATA ||
            ui.overlay == EtchedOverlay.SETTINGS ||
            ui.overlay == EtchedOverlay.SITE_PANEL ||
            ui.overlay == EtchedOverlay.ONBOARDING,
    ) {
        ui.overlay = if (ui.overlay == EtchedOverlay.EXTENSIONS || ui.overlay == EtchedOverlay.CLEAR_DATA) {
            EtchedOverlay.SETTINGS
        } else {
            EtchedOverlay.NONE
        }
    }
    BackHandler(enabled = true) {
        if (ui.backStack.dispatch()) {
            navCallbacks.onBackDecision("stack")
            return@BackHandler
        }
        when {
            currentState.canGoBack -> {
                navCallbacks.onBackDecision("web-history")
                navCallbacks.onBack()
            }
            tabState.tabs.size > 1 -> {
                val target = tabState.tabs.filter { it.id != currentState.tabId }
                    .maxByOrNull { it.lastActiveEpochMs }
                navCallbacks.onBackDecision("owner-tab")
                if (target != null) {
                    navCallbacks.onSelectTab(target.id)
                    navCallbacks.onCloseTab(currentState.tabId)
                }
            }
            else -> {
                val busy = mediaAndPromptsState.isInPipMode || mediaState?.isActive == true ||
                    tabState.downloads.any { it.status in DownloadStatus.RUNNING_OR_QUEUED }
                val now = System.currentTimeMillis()
                if (settings.exitOnBackAtHomepage && !busy && now - ui.lastExitBackMs in 1..2000) {
                    navCallbacks.onBackDecision("exit-confirmed")
                    navCallbacks.onFinishActivity()
                } else {
                    navCallbacks.onBackDecision("move-task-to-back")
                    if (settings.exitOnBackAtHomepage && !busy) {
                        ui.lastExitBackMs = now
                        toastController.show("Press back again to exit")
                    }
                    navCallbacks.onMoveTaskToBack()
                }
            }
        }
    }
}

@Composable
private fun rememberShellSafeAreaState(
    settings: BrowserSettings,
    tabState: ShellTabState,
    ui: ShellUiState,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    isInPipMode: Boolean,
    pillHiddenFraction: Float,
    chromeOwnsIme: Boolean,
    animationsEnabled: Boolean,
    viewportCallbacks: ShellViewportCallbacks,
): ShellSafeAreaState {
    val density = LocalDensity.current
    val hostView = LocalView.current
    val layoutDirection = LocalLayoutDirection.current
    val currentState = tabState.currentState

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
    val pillRegionPx = if (ui.findUi.isOpen) {
        ui.findBarHeightPx
    } else if (!isTopToolbar && !isStartPage && !isInPipMode) {
        if (ui.pillHeightPx > 0) {
            SafeAreaRules.pillRegionPx(
                pillHeightPx = ui.pillHeightPx,
                pillBottomMarginPx = 0,
                navigationBottomPx = 0,
            )
        } else {
            SafeAreaRules.pillRegionPx(
                pillHeightPx = with(density) { 48.dp.roundToPx() },
                pillBottomMarginPx = with(density) { DockedBarGeometry.BOTTOM_MARGIN_DP.dp.roundToPx() },
                navigationBottomPx = systemInsetsPx.navigationBottomPx,
            )
        }
    } else {
        0
    }
    val systemBarsHidden = !isInPipMode &&
        ui.overlay == EtchedOverlay.NONE &&
        (currentState.isFullscreen ||
            (settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS && ui.pillHidden))
    val safeAreaPlan = SafeAreaRules.compute(
        system = systemInsetsPx,
        globalEdgeToEdge = settings.edgeToEdgeWebsites,
        perSiteOverride = settings.edgeToEdgeOverrideFor(normalizeSiteHost(UrlParser.displayHost(currentState.url))),
        fullscreen = currentState.isFullscreen || isInPipMode,
        pillRegionPx = pillRegionPx,
        pillHiddenFraction = pillHiddenFraction,
        pageExtendsUnderPill = settings.pageExtendsUnderPill,
        reservePill = pillRegionPx > 0,
        chromeOwnsIme = chromeOwnsIme,
        systemBarsHidden = systemBarsHidden,
    )
    var appliedTopPx by remember { mutableIntStateOf(-1) }
    var appliedLeftPx by remember { mutableIntStateOf(0) }
    var appliedRightPx by remember { mutableIntStateOf(0) }
    val appliedBottomPx = safeAreaPlan.bottomMarginPx
    val marginEase = remember { Animatable(0f) }
    val currentScrollY by rememberUpdatedState(tabState.activeScrollY)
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
            delay(80L)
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
        viewportCallbacks.onSafeAreaInsetsChanged(
            safeAreaPlan.forwardedTopPx,
            safeAreaPlan.forwardedRightPx,
            safeAreaPlan.forwardedBottomPx,
            safeAreaPlan.forwardedLeftPx,
        )
    }
    LaunchedEffect(safeAreaPlan.pillReservationPx, safeAreaPlan.pillClippingPx) {
        viewportCallbacks.onDynamicToolbarChanged(safeAreaPlan.pillReservationPx, safeAreaPlan.pillClippingPx)
    }
    return ShellSafeAreaState(
        systemInsetsPx = systemInsetsPx,
        safeAreaPlan = safeAreaPlan,
        appliedTopPx = appliedTopPx,
        appliedLeftPx = appliedLeftPx,
        appliedRightPx = appliedRightPx,
        appliedBottomPx = appliedBottomPx,
        marginEase = marginEase,
    )
}

@Composable
private fun BoxScope.ShellViewportAndMediaLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    safeArea: ShellSafeAreaState,
    pillHaze: HazeState,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    hideChrome: Boolean,
    animationsEnabled: Boolean,
    mediaChromeHiddenFraction: Float,
    extensions: List<com.etched.browser.engineapi.ExtensionInfo>,
    resolvedSearchEngine: SearchEngine,
    navCallbacks: ShellNavigationCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
    engineContentSlot: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val currentState = tabState.currentState
    val mediaState = mediaAndPromptsState.mediaState
    val startPageBlur by animateDpAsState(
        targetValue = if (
            (ui.overlay == EtchedOverlay.TAB_SWITCHER || ui.showCustomizeSheet ||
                ui.showAddShortcutSheet || ui.editingShortcut != null) && settings.glassEnabled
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
        !mediaAndPromptsState.isInPipMode &&
        !currentState.isPrivate &&
        mediaState?.isActive == true &&
        !mediaState.isPrivate &&
        mediaState.hasVideo &&
        (mediaAndPromptsState.isInAppPip || ui.overlay == EtchedOverlay.TAB_SWITCHER ||
            (ui.overlay == EtchedOverlay.NONE && isStartPage))
    LaunchedEffect(miniVideoActive, mediaState?.tabId, mediaAndPromptsState.isInPipMode) {
        if (!mediaAndPromptsState.isInPipMode) {
            mediaAndPromptsCallbacks.onMiniPlayerActiveChanged(miniVideoActive, mediaState?.tabId)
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
    val miniBounds = MiniPlayerRules.ViewportBounds(
        viewportWidthPx = rootViewportSize.width.toFloat().coerceAtLeast(miniWidthPx),
        viewportHeightPx = rootViewportSize.height.toFloat().coerceAtLeast(miniHeightPx),
        miniWidthPx = miniWidthPx,
        miniHeightPx = miniHeightPx,
        topInsetPx = with(density) { WindowInsets.statusBars.getTop(density).toFloat() },
        bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() } +
            with(density) { 80.dp.toPx() },
        marginPx = with(density) { 12.dp.toPx() },
    )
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootViewportSize = it },
    )

    PipVideoViewportHost(
        isVideoOnlyPresentation = mediaAndPromptsState.isInPipMode,
        isMiniPlayerMode = miniVideoActive,
        isRestorationCoverVisible = mediaAndPromptsState.isRestorationCoverVisible,
        onVideoBoundsChanged = mediaAndPromptsCallbacks.onVideoBoundsChanged,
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
            val topPadDp = with(density) { safeArea.appliedTopPx.coerceAtLeast(0).toDp() }
            val leftPadDp = with(density) { safeArea.appliedLeftPx.coerceAtLeast(0).toDp() }
            val rightPadDp = with(density) { safeArea.appliedRightPx.coerceAtLeast(0).toDp() }
            val bottomPadDp = with(density) { safeArea.appliedBottomPx.coerceAtLeast(0).toDp() }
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
                        CustomAccessibilityAction("Refresh") {
                            navCallbacks.onReloadOrStop()
                            true
                        },
                    )
                }
                .graphicsLayer {
                    val easeY = safeArea.marginEase.value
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
                    glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                    onExpand = {
                        mediaAndPromptsCallbacks.onExitInAppPip()
                        ui.overlay = EtchedOverlay.NONE
                        if (mediaState.tabId.isNotBlank()) mediaAndPromptsCallbacks.onFocusMediaTab(mediaState.tabId)
                    },
                    onTogglePlayPause = mediaAndPromptsCallbacks.onMediaTogglePlayPause,
                    onEnterPip = mediaAndPromptsCallbacks.onEnterSystemPip,
                    onStop = {
                        mediaAndPromptsCallbacks.onExitInAppPip()
                        mediaAndPromptsCallbacks.onMediaStop()
                    },
                )
            }
        },
    ) {
        engineContentSlot()
    }

    if (safeArea.safeAreaPlan.showStatusBackdrop && safeArea.appliedTopPx > 0 && !isStartPage) {
        val statusBackdropArgb = if (
            settings.statusBarFollowsPage &&
            ui.overlay == EtchedOverlay.NONE &&
            !hideChrome &&
            !currentState.isFullscreen
        ) {
            visualState.pageStatusBarColor
        } else {
            null
        }
        val backdropTarget = statusBackdropArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.surface
        val backdropColor by animateColorAsState(
            targetValue = backdropTarget,
            animationSpec = tween(if (animationsEnabled) 200 else 0),
            label = "statusBarBackdrop",
        )
        val backdropHeightPx = maxOf(
            safeArea.appliedTopPx.coerceAtLeast(0),
            safeArea.systemInsetsPx.statusTopPx,
            safeArea.systemInsetsPx.cutoutTopPx,
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(with(density) { backdropHeightPx.toDp() })
                .background(backdropColor),
        )
    }

    if (mediaAndPromptsState.isInAppPip && !isStartPage && ui.overlay == EtchedOverlay.NONE && !mediaAndPromptsState.isInPipMode) {
        val crispPage = (visualState.inAppPipPageSnapshot ?: visualState.overlaySnapshot)
            ?.takeUnless(Bitmap::isRecycled)
        val pipBackdropTopDp = with(density) { safeArea.appliedTopPx.coerceAtLeast(0).toDp() }
        val pipBackdropLeftDp = with(density) { safeArea.appliedLeftPx.coerceAtLeast(0).toDp() }
        val pipBackdropRightDp = with(density) { safeArea.appliedRightPx.coerceAtLeast(0).toDp() }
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

    if (currentState.isFullscreen) {
        var showFullscreenNotice by remember(currentState.isFullscreen) { mutableStateOf(true) }
        LaunchedEffect(currentState.isFullscreen) {
            kotlinx.coroutines.delay(3500L)
            showFullscreenNotice = false
        }
        if (showFullscreenNotice) {
            com.etched.browser.coreui.theme.GlassSurface(
                hazeState = null,
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                shape = RoundedCornerShape(999.dp),
                hasHazeSource = false,
                elevated = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Fullscreen · Press Back to exit",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Exit",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.etchedClickable(RoundedCornerShape(12.dp), onClickLabel = "Exit fullscreen") {
                            showFullscreenNotice = false
                            navCallbacks.onExitFullscreen()
                        },
                    )
                }
            }
        }
    }

    if (isStartPage) {
        StartPage(
            glassEnabled = settings.glassEnabled,
            isPrivate = currentState.isPrivate,
            searchEngineName = resolvedSearchEngine.name,
            bookmarks = tabState.bookmarks,
            history = tabState.history,
            closedTabs = com.etched.browser.browser.ProfileTabRules.visibleClosedTabs(
                tabState.closedTabs,
                profilesState.activeProfileId,
            ),
            shortcuts = tabState.shortcuts,
            shortcutsRows = settings.homepageShortcutsRows,
            fillMostVisited = settings.homepageFillMostVisited,
            showShortcutsSection = settings.homepageShortcutsEnabled,
            showRecentClosedSection = settings.homepageRecentClosedEnabled,
            shortcutsFirst = settings.homepageShortcutsFirst,
            recentClosedCount = settings.homepageRecentClosedCount,
            thumbnailFor = navCallbacks.thumbnailProvider,
            onRemoveClosed = navCallbacks.onRemoveClosedTab,
            onClearClosed = navCallbacks.onClearClosedTabs,
            homepageSettings = settings,
            onUpdateHomepageSettings = navCallbacks.onUpdateSettings,
            pickerTabs = com.etched.browser.browser.ProfileTabRules.visibleTabs(
                tabState.tabs,
                profilesState.activeProfileId,
                isPrivate = false,
            ),
            faviconFor = navCallbacks.faviconFor,
            onAddShortcut = navCallbacks.onAddShortcut,
            onEditShortcut = navCallbacks.onEditShortcut,
            onRemoveShortcut = navCallbacks.onRemoveShortcut,
            onReorderShortcuts = navCallbacks.onReorderShortcuts,
            onOpenUrlInNewTab = navCallbacks.onOpenUrlInNewTab,
            onOpenUrl = navCallbacks.onNavigate,
            onReopenClosed = { navCallbacks.onReopenClosed(it) },
            onOpenOmnibox = {
                navCallbacks.onCaptureOverlaySnapshot()
                ui.overlay = EtchedOverlay.OMNIBOX
            },
            onShowCustomizeSheet = {
                navCallbacks.onCaptureOverlaySnapshot()
                ui.showCustomizeSheet = true
            },
            onShowAddSheet = {
                navCallbacks.onCaptureOverlaySnapshot()
                ui.showAddShortcutSheet = true
            },
            onShowEditShortcut = { record ->
                navCallbacks.onCaptureOverlaySnapshot()
                ui.editingShortcut = record
            },
            modifier = Modifier
                .fillMaxSize()
                .then(if (startPageBlur > 0.dp) Modifier.blur(startPageBlur) else Modifier)
                .hazeSource(pillHaze)
                .pointerInput(Unit) {},
        )
    }

    val extensionPageError = if (!isStartPage && !currentState.isLoading) {
        com.etched.browser.coreui.screens.resolveExtensionPageError(
            url = currentState.url,
            errorMessage = currentState.errorMessage,
            extensions = extensions,
            extensionsLoaded = extensions.isNotEmpty(),
        )
    } else {
        null
    }
    if (extensionPageError != null) {
        com.etched.browser.coreui.screens.ExtensionPageErrorView(
            state = extensionPageError,
            onRetry = { navCallbacks.onNavigate(currentState.url) },
            onOpenExtensions = {
                navCallbacks.onCaptureOverlaySnapshot()
                ui.overlay = EtchedOverlay.EXTENSIONS
            },
            modifier = Modifier.fillMaxSize(),
        )
    }

    if (!hideChrome &&
        !miniVideoActive &&
        mediaState?.isActive == true &&
        !mediaState.isPrivate &&
        ui.overlay == EtchedOverlay.NONE &&
        mediaChromeHiddenFraction < 0.99f
    ) {
        val miniBottomPad = if (isTopToolbar) 16.dp else 78.dp
        val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
        val miniSlideBasePx = (ui.miniPlayerHeightPx.takeIf { it > 0 }?.toFloat() ?: with(density) { 64.dp.toPx() }) +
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
            backdropSnapshot = if (isStartPage) null else visualState.pillBackdropSnapshot,
            backdropState = visualState.pillBackdropState,
            isCroppedBackdrop = !isStartPage,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onFocusMediaTab = {
                ui.mediaChromeTouchTick++
                if (mediaState.tabId.isNotBlank()) mediaAndPromptsCallbacks.onFocusMediaTab(mediaState.tabId)
            },
            onTogglePlayPause = {
                ui.mediaChromeTouchTick++
                mediaAndPromptsCallbacks.onMediaTogglePlayPause()
            },
            onNextTrack = {
                ui.mediaChromeTouchTick++
                mediaAndPromptsCallbacks.onMediaNext()
            },
            onEnterPip = {
                ui.mediaChromeTouchTick++
                mediaAndPromptsCallbacks.onEnterInAppPip(mediaState.tabId)
            },
            onOpenCast = {
                ui.mediaChromeTouchTick++
                navCallbacks.onCaptureOverlaySnapshot()
                mediaAndPromptsCallbacks.onRefreshCastRoutes()
                ui.showCastSheet = true
            },
            onStop = {
                ui.mediaChromeTouchTick++
                mediaAndPromptsCallbacks.onMediaStop()
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = miniBottomPad)
                .onSizeChanged { ui.miniPlayerHeightPx = it.height }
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.ShellChromeAndFindLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState,
    profilesCallbacks: com.etched.browser.coreui.screens.ShellProfilesCallbacks,
    visualState: ShellVisualState,
    ui: ShellUiState,
    safeArea: ShellSafeAreaState,
    pullVisual: ShellPullVisualState,
    pillHaze: HazeState,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    hideChrome: Boolean,
    animationsEnabled: Boolean,
    pillHiddenFraction: Float,
    bottomDockFraction: Float,
    securityState: ShellSecurityState,
    resolvedSearchEngine: SearchEngine,
    translationState: ShellTranslationState,
    translationCallbacks: ShellTranslationCallbacks,
    showTranslateSheet: Boolean,
    onOpenTranslate: () -> Unit,
    updaterState: ShellUpdaterState,
    updaterCallbacks: ShellUpdaterCallbacks,
    showUpdateSheet: Boolean,
    onOpenUpdateSheet: () -> Unit,
    navCallbacks: ShellNavigationCallbacks,
    viewportCallbacks: ShellViewportCallbacks,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentState = tabState.currentState
    val activeTabs = com.etched.browser.browser.ProfileTabRules.visibleTabs(
        tabState.tabs,
        profilesState.activeProfileId,
        currentState.isPrivate,
    )
    var showTabButtonProfileSheet by remember { mutableStateOf(false) }
    var tabButtonBounds by remember { mutableStateOf<com.etched.browser.coreui.overlays.AnchoredRectPx?>(null) }
    val tabButtonFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
        enabled = showTabButtonProfileSheet,
    ) {
        showTabButtonProfileSheet = false
    }
    val findOpen = ui.findUi.isOpen
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    if (!hideChrome && ui.overlay == EtchedOverlay.NONE && (pullVisual.pullVisible || pullVisual.offsetPx > 1f)) {
        val indicatorScale = (0.6f + 0.4f * pullVisual.pullUiState.progress.coerceIn(0f, 1f))
        val pullTopPadDp = with(density) {
            maxOf(
                safeArea.appliedTopPx.coerceAtLeast(0),
                safeArea.systemInsetsPx.statusTopPx,
                safeArea.systemInsetsPx.cutoutTopPx,
            ).toDp()
        } + 8.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = pullTopPadDp)
                .graphicsLayer {
                    translationY = pullVisual.offsetPx
                    scaleX = indicatorScale
                    scaleY = indicatorScale
                    alpha = pullVisual.alpha.coerceIn(0f, 1f)
                },
        ) {
            com.etched.browser.coreui.theme.GlassSurface(
                hazeState = null,
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                shape = CircleShape,
                hasHazeSource = false,
                backdropSnapshot = visualState.pillBackdropSnapshot,
                backdropState = visualState.pillBackdropState,
                isCroppedBackdrop = true,
                elevated = true,
                modifier = Modifier.size(PullRefreshLayout.CONTAINER_DP.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (animationsEnabled) {
                        if (pullVisual.pullUiState.phase == PullRefreshPhase.REFRESHING ||
                            pullVisual.pullUiState.phase == PullRefreshPhase.FINISHING
                        ) {
                            LoadingIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            LoadingIndicator(
                                progress = { pullVisual.pullUiState.progress },
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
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

    if (!hideChrome && ui.overlay == EtchedOverlay.NONE && !findOpen) {
        val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
        val slideBasePx = (ui.pillHeightPx.takeIf { it > 0 }?.toFloat() ?: with(density) { 68.dp.toPx() }) +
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
                tabId = currentState.tabId,
                loadProgress = currentState.loadProgress,
                suppressProgressBar = pullVisual.pullUiState.phase == PullRefreshPhase.PULLING ||
                    pullVisual.pullUiState.phase == PullRefreshPhase.ARMED,
                downloadProgress = tabState.downloads.firstOrNull {
                    it.status in DownloadStatus.ACTIVELY_WORKING || it.status == DownloadStatus.QUEUED
                }?.let { item ->
                    if (item.status == DownloadStatus.FINALIZING) {
                        item.finalizingProgress / 100f
                    } else if (item.progressPercent >= 0) {
                        item.progressPercent / 100f
                    } else {
                        null
                    }
                },
                isPrivate = currentState.isPrivate,
                activeProfile = profilesState.activeProfile,
                showProfileIndicator = profilesState.showSwitcher,
                onLongPressProfiles = if (profilesState.showSwitcher && !currentState.isPrivate) {
                    { showTabButtonProfileSheet = true }
                } else {
                    null
                },
                onTabButtonBoundsChanged = { tabButtonBounds = it },
                tabButtonFocusRequester = tabButtonFocusRequester,
                searchEngineName = resolvedSearchEngine.name,
                searchEngine = resolvedSearchEngine,
                isTranslated = translationState.tabState.isTranslated,
                translatedOriginalUrl = translationState.tabState.originalUrl,
                extensions = securityState.extensions,
                extensionIcons = securityState.extensionIcons,
                faviconStateFor = navCallbacks.faviconStateFor,
                hazeState = if (isStartPage) pillHaze else null,
                hasHazeSource = isStartPage,
                backdropSnapshot = if (isStartPage) null else visualState.pillBackdropSnapshot,
                backdropState = visualState.pillBackdropState,
                isCroppedBackdrop = true,
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                onOpenTabSwitcher = {
                    ui.switcherInitialArchive = false
                    navCallbacks.onCaptureOverlaySnapshot()
                    ui.overlay = EtchedOverlay.TAB_SWITCHER
                },
                onLongPressTabs = { navCallbacks.onReopenClosed(null) },
                onOpenOmnibox = {
                    navCallbacks.onCaptureOverlaySnapshot()
                    ui.overlay = EtchedOverlay.OMNIBOX
                },
                onOpenMenu = {
                    ui.menuInitialDownloads = false
                    navCallbacks.onCaptureOverlaySnapshot()
                    ui.overlay = EtchedOverlay.MENU
                },
                onNewTab = { navCallbacks.onNewTab(currentState.isPrivate) },
                onPasteAndGo = navCallbacks.onNavigate,
                onCopyLink = navCallbacks.onCopyLink,
                isTopToolbar = isTopToolbar,
                dockedFraction = if (isTopToolbar) 0f else bottomDockFraction,
                onDragActiveChanged = { ui.pillDragging = it },
                onSwipeTab = { delta ->
                    when (
                        val action = com.etched.browser.coreui.components.resolvePillTabSwipe(
                            tabIds = activeTabs.map { it.id },
                            selectedTabId = tabState.selectedTabId,
                            delta = delta,
                        )
                    ) {
                        is com.etched.browser.coreui.components.PillTabSwipeAction.SelectTab -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            navCallbacks.onSelectTab(action.tabId)
                        }
                        com.etched.browser.coreui.components.PillTabSwipeAction.OpenNewTab -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            navCallbacks.onNewTab(currentState.isPrivate)
                        }
                        com.etched.browser.coreui.components.PillTabSwipeAction.None -> Unit
                    }
                },
                modifier = Modifier
                    .align(if (isTopToolbar) Alignment.TopCenter else Alignment.BottomCenter)
                    .then(if (isTopToolbar) Modifier.statusBarsPadding() else Modifier)
                    .onSizeChanged { ui.pillHeightPx = it.height }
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
        } else if (!ui.mediaChromeHidden) {
            Box(
                modifier = Modifier
                    .align(if (isTopToolbar) Alignment.TopCenter else Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            ui.pillRevealNonce++
                            viewportCallbacks.onRevealPillRequest()
                            ui.pillHidden = false
                        },
                    ),
            )
        }
    }

    AnimatedVisibility(
        visible = findOpen && !hideChrome && ui.overlay == EtchedOverlay.NONE,
        // Bottom-anchored in the parent Box (without this the wrapper
        // defaults to TopStart and the bar lands over the status bar).
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter),
        // Fade only here: the bar's slide is a fixed-distance internal
        // animation (size-independent, cancel-safe rest state).
        enter = if (animationsEnabled) {
            fadeIn(tween(180))
        } else {
            androidx.compose.animation.EnterTransition.None
        },
        exit = if (animationsEnabled) {
            fadeOut(tween(160))
        } else {
            androidx.compose.animation.ExitTransition.None
        },
    ) {
        FindInPageBar(
            query = ui.findUi.query,
            current = currentState.findCurrent,
            total = currentState.findTotal,
            wrapped = currentState.findWrapped,
            docked = bottomDockFraction > 0.5f,
            hazeState = if (isStartPage) pillHaze else null,
            hasHazeSource = isStartPage,
            backdropSnapshot = if (isStartPage) null else visualState.pillBackdropSnapshot,
            backdropState = visualState.pillBackdropState,
            isCroppedBackdrop = true,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onQueryChange = { changed ->
                val controller = ui.findControllers.getOrPut(tabState.selectedTabId.orEmpty()) { FindBarController() }
                if (controller.onQueryChange(changed)) {
                    ui.findUi = controller.uiState
                }
            },
            onNext = { navCallbacks.onFindInPage(ui.findUi.query, true) },
            onPrev = { navCallbacks.onFindInPage(ui.findUi.query, false) },
            onClose = { ui.closeFind(tabState.selectedTabId, navCallbacks.onClearFind, keyboardController) },
            onHeightChanged = { ui.findBarHeightPx = it },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    val showOfferBanner = translationState.tabState.offerVisible &&
        !hideChrome &&
        ui.overlay == EtchedOverlay.NONE &&
        !showTranslateSheet &&
        !findOpen &&
        !imeVisible &&
        !ui.showCastSheet
    TranslateOfferBanner(
        visible = showOfferBanner,
        detectedLangCode = translationState.tabState.detectedLang,
        pageUrl = translationState.tabState.pageUrl,
        glassEnabled = settings.glassEnabled,
        glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
        onTranslateClick = {
            translationCallbacks.onDismissOffer()
            onOpenTranslate()
        },
        onDismiss = translationCallbacks.onDismissOffer,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = if (isTopToolbar) 16.dp else 88.dp),
    )

    val showUpdateBanner = updaterState.enabled &&
        updaterState.bannerRelease != null &&
        !hideChrome &&
        ui.overlay == EtchedOverlay.NONE &&
        !showUpdateSheet &&
        !showTranslateSheet &&
        !showOfferBanner &&
        !findOpen &&
        !imeVisible &&
        !ui.showCastSheet &&
        tabState.downloads.none { it.status in com.etched.browser.engineapi.DownloadStatus.ACTIVELY_WORKING }
    UpdateBanner(
        visible = showUpdateBanner,
        versionName = updaterState.bannerRelease?.versionName.orEmpty(),
        glassEnabled = settings.glassEnabled,
        glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
        onUpdateClick = {
            updaterCallbacks.onDismissBanner()
            onOpenUpdateSheet()
        },
        onDismiss = updaterCallbacks.onDismissBanner,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = if (isTopToolbar) 16.dp else 88.dp),
    )

    visualState.safeModeNotice?.let { safeNotice ->
        if (!hideChrome && ui.overlay == EtchedOverlay.NONE) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (isTopToolbar) 72.dp else 10.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 420.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    SolarIcon(
                        icon = SolarIcons.INFO,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = safeNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .etchedClickable(
                                shape = CircleShape,
                                onClickLabel = "Dismiss safe mode notice",
                                onClick = navCallbacks.onDismissSafeMode,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Dismiss safe mode notice",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    if (showTabButtonProfileSheet && !currentState.isPrivate) {
        val visibleClosedCount = com.etched.browser.browser.ProfileTabRules
            .visibleClosedTabs(tabState.closedTabs, profilesState.activeProfileId)
            .size
        com.etched.browser.coreui.screens.ProfileAnchoredMenu(
            anchorBounds = tabButtonBounds,
            preferAbove = !isTopToolbar,
            alignEndOfAnchor = true,
            profilesState = profilesState,
            tabCountsByProfile = com.etched.browser.browser.ProfileTabRules.nonPrivateCountsByProfile(tabState.tabs),
            reopenClosedCount = visibleClosedCount,
            onReopenClosedTab = { navCallbacks.onReopenClosed(null) },
            onSwitchProfile = profilesCallbacks.onSwitchProfile,
            onManageProfiles = {
                ui.settingsPageOverride = com.etched.browser.coreui.screens.SettingsDestination.PROFILES
                ui.overlay = EtchedOverlay.SETTINGS
            },
            anchorFocusRequester = tabButtonFocusRequester,
            onDismiss = { showTabButtonProfileSheet = false },
        )
    }

    if (!hideChrome && settings.showDebugOverlay && ui.overlay == EtchedOverlay.NONE) {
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
                append("Tabs: ${tabState.tabs.size} · SurfaceView · ${usedMb}MB")
                visualState.glassDebugLines.forEach { line ->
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
}

@Composable
private fun ShellHomepageSheetsLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    ui: ShellUiState,
    navCallbacks: ShellNavigationCallbacks,
) {
    if (ui.showCustomizeSheet) {
        HomepageCustomizeSheet(
            settings = settings,
            onUpdateSettings = navCallbacks.onUpdateSettings,
            onClearClosed = navCallbacks.onClearClosedTabs,
            onDismiss = { ui.showCustomizeSheet = false },
        )
    }
    if (ui.showAddShortcutSheet || ui.editingShortcut != null) {
        ShortcutEditorSheet(
            editing = ui.editingShortcut,
            bookmarks = tabState.bookmarks,
            history = tabState.history,
            pickerTabs = tabState.tabs.filter { !it.isPrivate },
            onDismiss = {
                ui.showAddShortcutSheet = false
                ui.editingShortcut = null
            },
            onSave = { title, url, colorArgb ->
                val target = ui.editingShortcut
                if (target != null) {
                    navCallbacks.onEditShortcut(target.id, title, url, colorArgb)
                } else {
                    navCallbacks.onAddShortcut(title, url)
                }
                ui.showAddShortcutSheet = false
                ui.editingShortcut = null
            },
        )
    }
}

@Composable
private fun ShellOmniboxAndTabSwitcherLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState,
    profilesCallbacks: com.etched.browser.coreui.screens.ShellProfilesCallbacks,
    visualState: ShellVisualState,
    ui: ShellUiState,
    pillHaze: HazeState,
    isStartPage: Boolean,
    animationsEnabled: Boolean,
    resolvedSearchEngine: SearchEngine,
    navCallbacks: ShellNavigationCallbacks,
) {
    val overlayDuration = if (animationsEnabled) EtchedMotion.OVERLAY_TRANSITION_MS else 0
    val currentState = tabState.currentState

    AnimatedVisibility(
        visible = ui.overlay == EtchedOverlay.OMNIBOX,
        enter = fadeIn(tween(overlayDuration)),
        exit = fadeOut(tween(overlayDuration)),
    ) {
        com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_OMNIBOX",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
            active = ui.overlay == EtchedOverlay.OMNIBOX,
        ) {
            OmniboxOverlay(
            initialUrl = currentState.url,
            searchEngine = resolvedSearchEngine,
            historySuggestions = tabState.history,
            suggestionsEnabled = settings.searchSuggestionsEnabled,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            isLoading = currentState.isLoading,
            onSubmit = {
                ui.overlay = EtchedOverlay.NONE
                navCallbacks.onNavigate(it)
            },
            onDismiss = {
                ui.menuInitialDownloads = false
                ui.overlay = EtchedOverlay.NONE
            },
            bookmarks = tabState.bookmarks,
            openTabs = tabState.tabs,
            currentTabId = tabState.selectedTabId,
            isPrivateTab = currentState.isPrivate,
            suggestionSettings = com.etched.browser.engineapi.SuggestionSettings(
                remoteEnabled = settings.remoteSuggestionsEnabled,
                historyEnabled = settings.historySuggestionsEnabled,
                bookmarkEnabled = settings.bookmarkSuggestionsEnabled,
                openTabEnabled = settings.openTabSuggestionsEnabled,
                inlineAutocompleteEnabled = settings.inlineAutocompleteEnabled,
                privateTabRemoteEnabled = settings.privateTabRemoteSuggestionsEnabled,
            ),
            suggestionProviderFactory = navCallbacks.suggestionProviderFactory,
            onDeleteHistorySuggestion = navCallbacks.onDeleteHistory,
            onSwitchTab = {
                ui.overlay = EtchedOverlay.NONE
                navCallbacks.onSelectTab(it)
            },
            availableEngines = SearchEngine.BUILT_IN +
                if (resolvedSearchEngine.id == "custom") listOf(resolvedSearchEngine) else emptyList(),
            onSetAsDefaultEngine = navCallbacks.onSetDefaultSearchEngine,
            onManageEngines = {
                ui.settingsPageOverride = SettingsDestination.SEARCH
                ui.overlay = EtchedOverlay.SETTINGS
            },
            faviconStateFor = navCallbacks.faviconStateFor,
            cachedFaviconStateFor = navCallbacks.cachedFaviconStateFor,
        )
        }
    }

        AnimatedVisibility(
            visible = ui.overlay == EtchedOverlay.TAB_SWITCHER,
            enter = fadeIn(tween(overlayDuration)),
            exit = fadeOut(tween(overlayDuration)),
            modifier = Modifier.zIndex(5f),
        ) {
            com.etched.browser.coreui.theme.BackdropLayerHost(
                id = "screen_TAB_SWITCHER",
                kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
                active = ui.overlay == EtchedOverlay.TAB_SWITCHER,
            ) {
                TabSwitcherScreen(
            settings = settings,
            tabs = tabState.tabs,
            selectedTabId = tabState.selectedTabId,
            closedTabs = com.etched.browser.browser.ProfileTabRules.visibleClosedTabs(
                tabState.closedTabs,
                profilesState.activeProfileId,
            ),
            archivedTabs = com.etched.browser.browser.ProfileTabRules.visibleArchivedTabs(
                tabState.archivedTabs,
                profilesState.activeProfileId,
            ),
            undoTab = tabState.undoTab,
            layoutMode = settings.tabLayout,
            profilesState = profilesState,
            initialShowArchive = ui.switcherInitialArchive,
            thumbnailProvider = navCallbacks.thumbnailProvider,
            blurredThumbnailProvider = navCallbacks.blurredThumbnailProvider,
            onPrefetchBlurredThumbnails = navCallbacks.onPrefetchBlurredThumbnails,
            faviconFor = navCallbacks.faviconFor,
            faviconForTab = navCallbacks.faviconForTab,
            pageColorFor = navCallbacks.pageColorFor,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onSelectTab = {
                ui.switcherInitialArchive = false
                navCallbacks.onSelectTab(it)
                ui.overlay = EtchedOverlay.NONE
            },
            onSwitchProfile = profilesCallbacks.onSwitchProfile,
            onManageProfiles = {
                ui.switcherInitialArchive = false
                ui.settingsPageOverride = com.etched.browser.coreui.screens.SettingsDestination.PROFILES
                ui.overlay = EtchedOverlay.SETTINGS
            },
            onCloseTab = navCallbacks.onCloseTab,
            onTogglePinTab = navCallbacks.onTogglePinTab,
            onChangeLayoutMode = { mode -> navCallbacks.onUpdateSettings { it.copy(tabLayout = mode, tabLayoutExplicit = true) } },
            onCloseAllTabs = navCallbacks.onCloseAllTabs,
            onUndoClose = navCallbacks.onUndoClose,
            onReopenClosed = {
                ui.switcherInitialArchive = false
                navCallbacks.onReopenClosed(it)
                ui.overlay = EtchedOverlay.NONE
            },
            onRestoreArchived = {
                ui.switcherInitialArchive = false
                navCallbacks.onRestoreArchived(it)
                ui.overlay = EtchedOverlay.NONE
            },
            onNewTab = { priv ->
                ui.switcherInitialArchive = false
                navCallbacks.onNewTab(priv)
                ui.overlay = EtchedOverlay.NONE
            },
            onOpenSettings = {
                ui.switcherInitialArchive = false
                ui.settingsPageOverride = com.etched.browser.coreui.screens.SettingsDestination.MAIN
                ui.overlay = EtchedOverlay.SETTINGS
            },
            onCloseSwitcher = {
                ui.switcherInitialArchive = false
                ui.overlay = EtchedOverlay.NONE
            },
        )
        }
    }
}

@Composable
private fun ShellOverlayScreensLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    ui: ShellUiState,
    pillHaze: HazeState,
    isStartPage: Boolean,
    findEnabled: Boolean,
    aboutInfo: EtchedAboutInfo,
    translationState: ShellTranslationState,
    syncState: com.etched.browser.browser.sync.SyncUiState,
    syncCallbacks: com.etched.browser.coreui.screens.ShellSyncCallbacks,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState = com.etched.browser.coreui.screens.ShellProfilesState(),
    profilesCallbacks: com.etched.browser.coreui.screens.ShellProfilesCallbacks = com.etched.browser.coreui.screens.ShellProfilesCallbacks(),
    webAppsState: com.etched.browser.coreui.screens.ShellWebAppsState = com.etched.browser.coreui.screens.ShellWebAppsState(),
    webAppsCallbacks: com.etched.browser.coreui.screens.ShellWebAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(),
    translationCallbacks: ShellTranslationCallbacks,
    showTranslateSheet: Boolean,
    onOpenTranslate: () -> Unit,
    onDismissTranslateSheet: () -> Unit,
    updaterState: ShellUpdaterState,
    updaterCallbacks: ShellUpdaterCallbacks,
    showUpdateSheet: Boolean,
    onOpenUpdateSheet: () -> Unit,
    onDismissUpdateSheet: () -> Unit,
    toastController: GlassToastController,
    navCallbacks: ShellNavigationCallbacks,
    downloadCallbacks: ShellDownloadCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
) {
    webAppsState.pendingInstall?.let { pending ->
        com.etched.browser.coreui.screens.WebAppInstallDialog(
            pending = pending,
            onConfirm = webAppsCallbacks.onConfirmInstall,
            onDismiss = webAppsCallbacks.onDismissInstall,
        )
    }
    webAppsState.pendingSiteShortcut?.let { pending ->
        com.etched.browser.coreui.screens.SiteShortcutEditorDialog(
            pending = pending,
            onConfirm = webAppsCallbacks.onConfirmSiteShortcut,
            onDismiss = webAppsCallbacks.onDismissSiteShortcut,
        )
    }
    when (ui.overlay) {
        EtchedOverlay.NONE,
        EtchedOverlay.OMNIBOX,
        EtchedOverlay.TAB_SWITCHER,
        -> Unit
        EtchedOverlay.MENU -> ShellMenuOverlay(
            settings = settings,
            tabState = tabState,
            securityState = securityState,
            visualState = visualState,
            ui = ui,
            pillHaze = pillHaze,
            isStartPage = isStartPage,
            findEnabled = findEnabled,
            translationState = translationState,
            translationCallbacks = translationCallbacks,
            syncState = syncState,
            syncCallbacks = syncCallbacks,
            onOpenTranslate = onOpenTranslate,
            webAppsState = webAppsState,
            webAppsCallbacks = webAppsCallbacks,
            navCallbacks = navCallbacks,
            downloadCallbacks = downloadCallbacks,
            securityCallbacks = securityCallbacks,
        )
        EtchedOverlay.SETTINGS -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_SETTINGS",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            ShellSettingsOverlay(
                settings = settings,
                tabState = tabState,
                securityState = securityState,
                ui = ui,
                aboutInfo = aboutInfo,
                translationState = translationState,
                translationCallbacks = translationCallbacks,
                updaterState = updaterState,
                updaterCallbacks = updaterCallbacks,
                syncState = syncState,
                syncCallbacks = syncCallbacks,
                profilesState = profilesState,
                profilesCallbacks = profilesCallbacks,
                webAppsState = webAppsState,
                webAppsCallbacks = webAppsCallbacks,
                onOpenUpdateSheet = onOpenUpdateSheet,
                toastController = toastController,
                navCallbacks = navCallbacks,
                securityCallbacks = securityCallbacks,
            )
        }
        EtchedOverlay.EXTENSIONS -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_EXTENSIONS",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            ExtensionsScreen(
                extensions = securityState.extensions,
                glassEnabled = settings.glassEnabled,
                initialExtensionId = ui.initialExtensionDetailId,
                extensionProcessDisabled = securityState.extensionProcessDisabled,
                onRestartExtensionProcess = securityCallbacks.onRestartExtensionProcess,
                onOpenUrl = { url ->
                    ui.initialExtensionDetailId = null
                    ui.overlay = EtchedOverlay.NONE
                    navCallbacks.onNewTab(tabState.currentState.isPrivate)
                    navCallbacks.onNavigate(url)
                },
                onInstallUBlock = securityCallbacks.onInstallUBlock,
                onInstallUrl = securityCallbacks.onInstallExtensionUrl,
                onSetEnabled = securityCallbacks.onSetExtensionEnabled,
                onSetAllowedInPrivate = securityCallbacks.onSetExtensionPrivate,
                onSetPinned = securityCallbacks.onSetExtensionPinned,
                onUpdate = securityCallbacks.onUpdateExtension,
                onOpenOptions = { id ->
                    if (securityCallbacks.onOpenExtensionOptions(id)) {
                        ui.initialExtensionDetailId = null
                        ui.overlay = EtchedOverlay.NONE
                    }
                },
                onTriggerAction = securityCallbacks.onTriggerExtensionAction,
                onRemove = securityCallbacks.onRemoveExtension,
                onOpenEtchedXt = {
                    ui.initialExtensionDetailId = null
                    ui.settingsPageOverride = SettingsDestination.ETCHED_XT
                    ui.overlay = EtchedOverlay.SETTINGS
                },
                onBrowseAmo = {
                    ui.initialExtensionDetailId = null
                    ui.overlay = EtchedOverlay.NONE
                    navCallbacks.onNewTab(tabState.currentState.isPrivate)
                    navCallbacks.onNavigate(AmoOriginPolicy.AMO_ANDROID_URL)
                },
                onRefresh = securityCallbacks.onRefreshExtensions,
                onBack = {
                    ui.initialExtensionDetailId = null
                    ui.overlay = EtchedOverlay.SETTINGS
                },
            )
        }
        EtchedOverlay.SITE_PANEL -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_SITE_PANEL",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            ShellSitePanelOverlay(
                settings = settings,
                tabState = tabState,
                securityState = securityState,
                ui = ui,
                translationState = translationState,
                translationCallbacks = translationCallbacks,
                navCallbacks = navCallbacks,
                securityCallbacks = securityCallbacks,
            )
        }
        EtchedOverlay.CLEAR_DATA -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_CLEAR_DATA",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            ClearDataScreen(
                glassEnabled = settings.glassEnabled,
                onClear = { opts ->
                    navCallbacks.onClearData(opts, com.etched.browser.browser.ClearTimeRange.ALL_TIME)
                    ui.overlay = EtchedOverlay.SETTINGS
                },
                onClearWithRange = { opts, range ->
                    navCallbacks.onClearData(opts, range)
                    ui.overlay = EtchedOverlay.SETTINGS
                },
                onImportBookmarks = navCallbacks.onImportBookmarks,
                onExportBookmarks = navCallbacks.onExportBookmarks,
                onBack = { ui.overlay = EtchedOverlay.SETTINGS },
            )
        }
        EtchedOverlay.ONBOARDING -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_ONBOARDING",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            OnboardingScreen(
                glassEnabled = settings.glassEnabled,
                onInstallUBlock = securityCallbacks.onInstallUBlock,
                syncState = syncState,
                syncCallbacks = syncCallbacks,
                onImportBookmarks = navCallbacks.onImportBookmarks,
                onFinish = {
                    navCallbacks.onUpdateSettings { s -> s.copy(onboardingCompleted = true) }
                    ui.overlay = EtchedOverlay.NONE
                },
            )
        }
    }

    if (showUpdateSheet && updaterState.enabled) {
        UpdateSheet(
            state = updaterState.state,
            installedVersionName = updaterState.installedVersionName,
            showUnknownSourcesDialog = updaterState.showUnknownSourcesDialog,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onStartDownload = updaterCallbacks.onStartDownload,
            onCancelDownload = updaterCallbacks.onCancelDownload,
            onInstallReady = updaterCallbacks.onInstallReady,
            onSkipVersion = updaterCallbacks.onSkipVersion,
            onOpenUrl = { url ->
                onDismissUpdateSheet()
                ui.overlay = EtchedOverlay.NONE
                navCallbacks.onNavigate(url)
            },
            onOpenUnknownSourcesSettings = updaterCallbacks.onOpenUnknownSourcesSettings,
            onDismissUnknownSourcesDialog = updaterCallbacks.onDismissUnknownSourcesDialog,
            onDismiss = onDismissUpdateSheet,
        )
    }

    if (showTranslateSheet) {
        TranslateSheet(
            tabState = translationState.tabState,
            isOnDeviceSupported = translationState.isOnDeviceSupported,
            defaultProvider = translationState.defaultProvider,
            defaultTargetLang = translationState.defaultTargetLang,
            onDeviceLanguages = translationState.onDeviceLanguages,
            languageSettings = translationState.languageSettings,
            providerAvailability = translationCallbacks.providerAvailability,
            onTranslate = translationCallbacks.onTranslate,
            onCancelTranslation = translationCallbacks.onCancelTranslation,
            onShowOriginal = translationCallbacks.onShowOriginal,
            onConfirmConsent = translationCallbacks.onConfirmConsent,
            onCancelConsent = translationCallbacks.onCancelConsent,
            onConfirmMeteredDownload = translationCallbacks.onConfirmMeteredDownload,
            onCancelMeteredDownload = translationCallbacks.onCancelMeteredDownload,
            onSetAlwaysLanguage = translationCallbacks.onSetAlwaysLanguage,
            onSetNeverLanguage = translationCallbacks.onSetNeverLanguage,
            onSetNeverSite = translationCallbacks.onSetNeverSite,
            onDismiss = onDismissTranslateSheet,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
        )
    }
}

@Composable
private fun ShellMenuOverlay(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    ui: ShellUiState,
    pillHaze: HazeState,
    isStartPage: Boolean,
    findEnabled: Boolean,
    translationState: ShellTranslationState,
    translationCallbacks: ShellTranslationCallbacks,
    syncState: com.etched.browser.browser.sync.SyncUiState,
    syncCallbacks: com.etched.browser.coreui.screens.ShellSyncCallbacks,
    webAppsState: com.etched.browser.coreui.screens.ShellWebAppsState = com.etched.browser.coreui.screens.ShellWebAppsState(),
    webAppsCallbacks: com.etched.browser.coreui.screens.ShellWebAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(),
    onOpenTranslate: () -> Unit,
    navCallbacks: ShellNavigationCallbacks,
    downloadCallbacks: ShellDownloadCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
) {
    val currentState = tabState.currentState
    val anyProviderAvailable = com.etched.browser.engineapi.TranslationProvider.entries.any {
        translationCallbacks.providerAvailability(it).available
    }
    val translatedToLang = translationState.tabState.toLang?.takeIf { it.isNotBlank() }
    val translateSubtitle = when {
        translationState.tabState.isTranslated && translatedToLang != null ->
            "Translated to ${com.etched.browser.engineapi.TranslationLanguages.displayName(translatedToLang)}"
        !anyProviderAvailable && currentState.isPrivate -> "Unavailable in private tabs"
        !anyProviderAvailable -> "Page cannot be translated"
        else -> null
    }
    CommandSheet(
        state = currentState,
        initialShowDownloads = ui.menuInitialDownloads,
        isBookmarked = tabState.isBookmarked,
        bookmarks = tabState.bookmarks,
        history = tabState.history,
        downloads = tabState.downloads,
        extensions = securityState.extensions,
        trackingProtectionEnabled = settings.trackingProtection != com.etched.browser.engineapi.TrackingProtectionLevel.OFF,
        blockedCountOnTab = securityState.blockedRequests[currentState.tabId].orEmpty().size,
        canReopenClosed = tabState.closedTabs.isNotEmpty(),
        glassEnabled = settings.glassEnabled,
        glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
        onDismiss = {
            ui.menuInitialDownloads = false
            ui.overlay = EtchedOverlay.NONE
        },
        onBack = navCallbacks.onBack,
        onForward = navCallbacks.onForward,
        onReloadOrStop = navCallbacks.onReloadOrStop,
        onCopyLink = navCallbacks.onCopyLink,
        onShare = navCallbacks.onShare,
        syncDevices = if (syncState.enabled) syncState.devices else emptyList(),
        onSendToDevice = syncCallbacks.onSendTabToDevice,
        onToggleBookmark = navCallbacks.onToggleBookmark,
        isShortcut = com.etched.browser.engineapi.ShortcutRules.containsUrl(tabState.shortcuts, currentState.url),
        onToggleShortcut = { navCallbacks.onToggleShortcutForCurrent(currentState.title, currentState.url) },
        onSetExtensionEnabled = securityCallbacks.onSetExtensionEnabled,
        onOpenExtensionOptions = { id ->
            if (securityCallbacks.onOpenExtensionOptions(id)) {
                ui.settingsPageOverride = SettingsDestination.MAIN
                ui.overlay = EtchedOverlay.NONE
            }
        },
        onRemoveExtension = securityCallbacks.onRemoveExtension,
        onDeleteBookmark = navCallbacks.onDeleteBookmark,
        onRenameBookmark = navCallbacks.onRenameBookmark,
        onSetBookmarkFolder = navCallbacks.onSetBookmarkFolder,
        onToggleReader = navCallbacks.onToggleReader,
        faviconFor = navCallbacks.faviconFor,
        faviconStateFor = navCallbacks.faviconStateFor,
        extensionIcons = securityState.extensionIcons,
        tabActions = securityState.tabActions[currentState.tabId].orEmpty(),
        onOpenExtensionDetail = { id ->
            ui.initialExtensionDetailId = id
            ui.overlay = EtchedOverlay.EXTENSIONS
        },
        onDeleteHistory = navCallbacks.onDeleteHistory,
        onOpenSystemDownloads = downloadCallbacks.onOpenSystemDownloads,
        onOpenDownload = downloadCallbacks.onOpenCompletedDownload,
        onPauseDownload = downloadCallbacks.onPauseDownload,
        onResumeDownload = downloadCallbacks.onResumeDownload,
        onCancelDownload = downloadCallbacks.onCancelDownload,
        onDeleteDownload = downloadCallbacks.onDeleteDownload,
        onRenameDownload = downloadCallbacks.onRenameDownload,
        onClearFinishedDownloads = downloadCallbacks.onClearFinishedDownloads,
        onManualDownloadUrl = downloadCallbacks.onManualDownloadUrl,
        onSetDownloadSpeedLimit = downloadCallbacks.onSetDownloadSpeedLimit,
        onSetDownloadParts = downloadCallbacks.onSetDownloadParts,
        onDownloadsPageOpened = downloadCallbacks.onDownloadsPageOpened,
        onDeleteDownloadRequest = { ui.downloadDeleteCandidate = it },
        onClearFinishedRequest = { ui.showClearDownloadsConfirm = true },
        onShowDownloadOptions = { ui.downloadOptionsItem = it },
        onOpenUrl = navCallbacks.onNavigate,
        onOpenExtensions = { ui.overlay = EtchedOverlay.EXTENSIONS },
        onOpenEtchedXt = {
            ui.settingsPageOverride = SettingsDestination.ETCHED_XT
            ui.overlay = EtchedOverlay.SETTINGS
        },
        onTriggerExtensionAction = securityCallbacks.onTriggerExtensionAction,
        onOpenFindBar = {
            ui.overlay = EtchedOverlay.NONE
            ui.openFind(tabState.selectedTabId)
        },
        findEnabled = findEnabled,
        isTranslated = translationState.tabState.isTranslated,
        translateEnabled = anyProviderAvailable,
        translateSubtitle = translateSubtitle,
        onOpenTranslate = onOpenTranslate,
        onToggleDesktop = navCallbacks.onToggleDesktop,
        onReopenClosed = { navCallbacks.onReopenClosed(null) },
        onOpenSitePanel = { ui.overlay = EtchedOverlay.SITE_PANEL },
        onOpenSettings = {
            ui.settingsPageOverride = SettingsDestination.MAIN
            ui.overlay = EtchedOverlay.SETTINGS
        },
        canInstallWebApp = !currentState.isPrivate && webAppsState.currentTabManifest?.isInstallable == true,
        installedWebAppName = if (!currentState.isPrivate) webAppsState.currentTabInstalledApp?.name else null,
        onInstallWebApp = webAppsCallbacks.onRequestInstall,
        onOpenInstalledWebApp = {
            webAppsState.currentTabInstalledApp?.let { webAppsCallbacks.onLaunchApp(it.id) }
        },
        onAddHomeShortcut = webAppsCallbacks.onAddHomeShortcut,
        onCreateSiteShortcut = webAppsCallbacks.onRequestCreateSiteShortcut,
        commandSheetLayoutJson = settings.commandSheetLayoutJson,
        onUpdateCommandSheetLayout = { json ->
            navCallbacks.onUpdateSettings { it.copy(commandSheetLayoutJson = json) }
        },
    )
}

@Composable
private fun ShellSettingsOverlay(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    ui: ShellUiState,
    aboutInfo: EtchedAboutInfo,
    translationState: ShellTranslationState,
    translationCallbacks: ShellTranslationCallbacks,
    updaterState: ShellUpdaterState,
    updaterCallbacks: ShellUpdaterCallbacks,
    syncState: com.etched.browser.browser.sync.SyncUiState,
    syncCallbacks: com.etched.browser.coreui.screens.ShellSyncCallbacks,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState = com.etched.browser.coreui.screens.ShellProfilesState(),
    profilesCallbacks: com.etched.browser.coreui.screens.ShellProfilesCallbacks = com.etched.browser.coreui.screens.ShellProfilesCallbacks(),
    webAppsState: com.etched.browser.coreui.screens.ShellWebAppsState = com.etched.browser.coreui.screens.ShellWebAppsState(),
    webAppsCallbacks: com.etched.browser.coreui.screens.ShellWebAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(),
    onOpenUpdateSheet: () -> Unit,
    toastController: GlassToastController,
    navCallbacks: ShellNavigationCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
) {
    LaunchedEffect(Unit) {
        translationCallbacks.onRefreshSettings()
    }
    SettingsScreen(
        settings = settings,
        currentState = tabState.currentState,
        extensionCount = BuiltInExtensions.filterUserExtensions(securityState.extensions).size,
        extensions = securityState.extensions,
        downloads = tabState.downloads,
        sitePermissions = securityState.sitePermissions,
        filterConfig = securityState.filterConfig,
        totalBlockedCount = securityState.blockedRequests.values.sumOf { it.size },
        syncingRemoteIds = securityState.syncingRemoteIds,
        permissionRadarLog = securityState.permissionRadarLog,
        archivedCount = tabState.archivedTabs.size,
        aboutInfo = aboutInfo,
        initialPage = ui.settingsPageOverride,
        onUpdateSettings = navCallbacks.onUpdateSettings,
        onUpdateFilterConfig = securityCallbacks.onUpdateFilterConfig,
        onAddRemoteList = securityCallbacks.onAddRemoteList,
        onToggleRemoteList = securityCallbacks.onToggleRemoteList,
        onRefreshRemoteList = securityCallbacks.onRefreshRemoteList,
        onRefreshAllRemoteLists = securityCallbacks.onRefreshAllRemoteLists,
        onRemoveRemoteList = securityCallbacks.onRemoveRemoteList,
        onTestShieldUrl = securityCallbacks.onTestShieldUrl,
        onOpenArchive = {
            ui.switcherInitialArchive = true
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.TAB_SWITCHER
        },
        onOpenExtensions = { ui.overlay = EtchedOverlay.EXTENSIONS },
        onRefreshExtensions = securityCallbacks.onRefreshExtensions,
        onSetExtensionEnabled = securityCallbacks.onSetExtensionEnabled,
        onSetExtensionPrivate = securityCallbacks.onSetExtensionPrivate,
        onOpenExtensionOptions = { id ->
            if (securityCallbacks.onOpenExtensionOptions(id)) {
                ui.settingsPageOverride = SettingsDestination.MAIN
                ui.overlay = EtchedOverlay.NONE
            }
        },
        onInstallUBlock = securityCallbacks.onInstallUBlock,
        onSetSitePermission = securityCallbacks.onSetSitePermission,
        onClearData = navCallbacks.onClearData,
        onClearClosedTabs = navCallbacks.onClearClosedTabs,
        onClearSearchHistory = navCallbacks.onClearSearchHistory,
        onOpenClearData = { ui.overlay = EtchedOverlay.CLEAR_DATA },
        onImportBookmarks = navCallbacks.onImportBookmarks,
        onExportBookmarks = navCallbacks.onExportBookmarks,
        onOpenOnboarding = { ui.overlay = EtchedOverlay.ONBOARDING },
        onOpenUrl = {
            ui.overlay = EtchedOverlay.NONE
            navCallbacks.onNavigate(it)
        },
        onOpenUrlInNewTab = {
            ui.overlay = EtchedOverlay.NONE
            navCallbacks.onOpenUrlInNewTab(it)
        },
        onShowToast = { msg ->
            toastController.show(msg, kind = GlassToastKind.INFO)
        },
        translationOnDeviceSupported = translationState.isOnDeviceSupported,
        translationLanguages = translationState.onDeviceLanguages,
        translationModels = translationState.models,
        translationLanguageSettings = translationState.languageSettings,
        translationNeverSites = translationState.neverTranslateSites,
        onSetTranslationOffer = translationCallbacks.onSetOfferEnabled,
        onSetTranslationProvider = translationCallbacks.onSetDefaultProvider,
        onSetTranslationTarget = translationCallbacks.onSetTargetLanguage,
        onSetTranslationWifiOnly = translationCallbacks.onSetWifiOnly,
        onSetTranslationYandexConsent = translationCallbacks.onSetYandexConsent,
        onDownloadTranslationModel = translationCallbacks.onDownloadModel,
        onDeleteTranslationModel = translationCallbacks.onDeleteModel,
        onDeleteAllTranslationModels = translationCallbacks.onDeleteAllModels,
        onClearTranslationLanguageSetting = translationCallbacks.onClearLanguageSetting,
        onRemoveTranslationNeverSite = translationCallbacks.onRemoveNeverSite,
        updaterState = updaterState,
        updaterCallbacks = updaterCallbacks,
        syncState = syncState,
        syncCallbacks = syncCallbacks,
        profilesState = profilesState,
        profilesCallbacks = profilesCallbacks,
        webAppsState = webAppsState,
        webAppsCallbacks = webAppsCallbacks,
        onOpenUpdateSheet = onOpenUpdateSheet,
        onClose = { ui.overlay = EtchedOverlay.NONE },
    )
}

@Composable
private fun ShellSitePanelOverlay(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    ui: ShellUiState,
    translationState: ShellTranslationState,
    translationCallbacks: ShellTranslationCallbacks,
    navCallbacks: ShellNavigationCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
) {
    val currentState = tabState.currentState
    val host = UrlParser.displayHost(currentState.url).lowercase().removePrefix("www.")
    val isAllowlisted = host.isNotEmpty() && securityState.filterConfig.allowlistedSites.any {
        it.equals(host, ignoreCase = true)
    }
    SitePanelSheet(
        state = currentState,
        extensions = securityState.extensions,
        sitePermissions = securityState.sitePermissions,
        blockedEvents = securityState.blockedRequests[currentState.tabId].orEmpty(),
        permissionRadarLog = securityState.permissionRadarLog,
        customRules = securityState.filterConfig.customRules,
        isAllowlisted = isAllowlisted,
        glassEnabled = settings.glassEnabled,
        onSetPermission = securityCallbacks.onSetSitePermission,
        onToggleAllowlist = { siteHost ->
            val clean = siteHost.trim().lowercase().removePrefix("www.")
            if (clean.isNotEmpty() && clean != "current page") {
                securityCallbacks.onUpdateFilterConfig { cfg ->
                    val next = if (clean in cfg.allowlistedSites) cfg.allowlistedSites - clean
                    else cfg.allowlistedSites + clean
                    cfg.copy(allowlistedSites = next)
                }
            }
        },
        onBlockHostRule = { rule ->
            securityCallbacks.onUpdateFilterConfig { cfg ->
                if (rule in cfg.customRules) cfg else cfg.copy(customRules = cfg.customRules + rule)
            }
        },
        onAllowHostRule = { rule ->
            securityCallbacks.onUpdateFilterConfig { cfg ->
                if (rule in cfg.customRules) cfg else cfg.copy(customRules = cfg.customRules + rule)
            }
        },
        onOpenEtchedShield = {
            ui.settingsPageOverride = SettingsDestination.ETCHED_SHIELD
            ui.overlay = EtchedOverlay.SETTINGS
        },
        edgeToEdgeOverride = settings.edgeToEdgeOverrideFor(normalizeSiteHost(host)),
        translationState = translationState.tabState,
        onShowOriginalTranslation = translationCallbacks.onShowOriginal,
        onSetEdgeToEdgeOverride = { override ->
            if (!currentState.isPrivate) {
                val cleanHost = normalizeSiteHost(host)
                if (cleanHost.isNotEmpty()) {
                    navCallbacks.onUpdateSettings { s ->
                        val next = s.edgeToEdgeSiteOverrides.toMutableMap()
                        if (override == null) next.remove(cleanHost) else next[cleanHost] = override
                        s.copy(edgeToEdgeSiteOverrides = next)
                    }
                }
            }
        },
        onClearSiteData = {
            val cleanHost = normalizeSiteHost(host)
            if (cleanHost.isNotEmpty()) {
                navCallbacks.onUpdateSettings { s ->
                    s.copy(edgeToEdgeSiteOverrides = s.edgeToEdgeSiteOverrides.filterKeys { it != cleanHost })
                }
            }
            navCallbacks.onClearData(
                setOf(ClearDataOption.COOKIES, ClearDataOption.SITE_DATA),
                com.etched.browser.browser.ClearTimeRange.ALL_TIME,
            )
            ui.overlay = EtchedOverlay.NONE
        },
        onBack = { ui.overlay = EtchedOverlay.NONE },
    )
}

@Composable
private fun ShellFloatingSheetsLayer(
    settings: BrowserSettings,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    hideChrome: Boolean,
    navCallbacks: ShellNavigationCallbacks,
    downloadCallbacks: ShellDownloadCallbacks,
    securityCallbacks: ShellSecurityCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
    peekContentSlot: @Composable () -> Unit,
    popupContentSlot: @Composable () -> Unit,
) {
    val context = LocalContext.current

    if (!hideChrome && ui.showCastSheet) {
        CastRouteSheet(
            routes = mediaAndPromptsState.castRoutes,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onRefresh = mediaAndPromptsCallbacks.onRefreshCastRoutes,
            onSelectRoute = mediaAndPromptsCallbacks.onSelectCastRoute,
            onOpenSystemCast = mediaAndPromptsCallbacks.onOpenSystemCast,
            onDismiss = { ui.showCastSheet = false },
        )
    }

    val linkPeek = mediaAndPromptsState.activeLinkPeek
    if (linkPeek != null) {
        LinkPeekSheet(
            request = linkPeek,
            peekState = mediaAndPromptsState.peekState,
            glassEnabled = settings.glassEnabled,
            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            onOpenInTab = mediaAndPromptsCallbacks.onOpenPeekInTab,
            onOpenInBackground = mediaAndPromptsCallbacks.onOpenPeekInBackground,
            onCopyUrl = { url ->
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("URL", url)
                if (mediaAndPromptsState.peekState.isPrivate &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                ) {
                    clip.description.extras = android.os.PersistableBundle().apply {
                        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
                cm?.setPrimaryClip(clip)
                mediaAndPromptsCallbacks.onDismissLinkPeek()
            },
            onShareUrl = { title, url ->
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                    putExtra(android.content.Intent.EXTRA_TEXT, url)
                }
                context.startActivity(android.content.Intent.createChooser(send, title))
                mediaAndPromptsCallbacks.onDismissLinkPeek()
            },
            onDismiss = mediaAndPromptsCallbacks.onDismissLinkPeek,
            onDownloadLink = downloadCallbacks.onDownloadLink,
            onAddShortcutLink = if (mediaAndPromptsState.peekState.isPrivate) null else ({ title, url ->
                navCallbacks.onAddShortcut(title, url)
            }),
            peekContentSlot = peekContentSlot,
        )
    }

    val popupTitle = securityState.activePopupTitle
    if (popupTitle != null) {
        com.etched.browser.coreui.screens.ExtensionPopupSheet(
            title = popupTitle,
            onDismiss = securityCallbacks.onDismissPopup,
        ) {
            popupContentSlot()
        }
    }
}

@Composable
private fun ShellPromptsOverlayLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    downloadCallbacks: ShellDownloadCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
) {
    val pendingExt = securityState.pendingExtensionPrompt
    if (pendingExt != null) {
        ExtensionInstallPromptDialog(
            prompt = pendingExt,
            glassEnabled = settings.glassEnabled,
        )
    }

    val pendingPerm = securityState.pendingSitePermissionPrompt
    if (pendingPerm != null) {
        val permNames = pendingPerm.types.joinToString(" & ") { it.label }
        EtchedDialog(
            title = "Allow ${pendingPerm.origin}?",
            message = "This site is requesting access to: $permNames.",
            icon = SolarIcons.SHIELD,
            confirmLabel = "Allow",
            dismissLabel = "Block",
            onConfirm = { pendingPerm.onResult(true) },
            onDismiss = { pendingPerm.onResult(false) },
        )
    }

    val dupPrompt = mediaAndPromptsState.duplicateDownloadPrompt
    if (dupPrompt != null) {
        DuplicateDownloadSheet(
            existingName = dupPrompt.existingName,
            onOpenExisting = downloadCallbacks.onDuplicateOpenExisting,
            onDownloadAgain = downloadCallbacks.onDuplicateDownloadAgain,
            onCancel = downloadCallbacks.onDuplicateCancel,
        )
    }

    val pendingDl = mediaAndPromptsState.pendingDownloadConfirm
    if (pendingDl != null) {
        DownloadConfirmSheet(
            request = pendingDl,
            onConfirm = downloadCallbacks.onConfirmPendingDownload,
            onDismiss = downloadCallbacks.onDismissPendingDownload,
        )
    }

    ui.downloadDeleteCandidate?.let { candidate ->
        EtchedDialog(
            title = "Delete download?",
            message = "\"${candidate.filename}\" will be removed.",
            icon = SolarIcons.TRASH,
            confirmLabel = "Delete",
            dismissLabel = "Cancel",
            onConfirm = {
                downloadCallbacks.onDeleteDownload(candidate.id)
                ui.downloadDeleteCandidate = null
            },
            onDismiss = { ui.downloadDeleteCandidate = null },
        )
    }

    if (ui.showClearDownloadsConfirm) {
        EtchedDialog(
            title = "Clear finished downloads?",
            message = "Completed and failed downloads will be removed from this list.",
            icon = SolarIcons.TRASH,
            confirmLabel = "Clear",
            dismissLabel = "Cancel",
            onConfirm = {
                downloadCallbacks.onClearFinishedDownloads()
                ui.showClearDownloadsConfirm = false
            },
            onDismiss = { ui.showClearDownloadsConfirm = false },
        )
    }

    ui.downloadOptionsItem?.let { optItem ->
        DownloadOptionsSheet(
            item = tabState.downloads.firstOrNull { it.id == optItem.id } ?: optItem,
            onSetSpeedLimit = { downloadCallbacks.onSetDownloadSpeedLimit(optItem.id, it) },
            onSetParts = { downloadCallbacks.onSetDownloadParts(optItem.id, it) },
            onDismiss = { ui.downloadOptionsItem = null },
        )
    }

    val webPrompt = mediaAndPromptsState.activeWebPrompt
    if (webPrompt != null) {
        WebPromptOverlay(
            prompt = webPrompt,
            onComplete = { outcome -> mediaAndPromptsCallbacks.onCompleteWebPrompt(webPrompt.id, outcome) },
        )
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
    return BottomBarPixelSignal.evaluate(cols, height, pixels)
}
