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
import androidx.compose.animation.core.animate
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


// Extracted shell layout, animation, gesture, back, and safe-area effects.

internal fun isPillHideBlocked(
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
internal fun computeToastBottomGapDp(
    hideChrome: Boolean,
    overlay: EtchedOverlay,
    isTopToolbar: Boolean,
    imeVisible: Boolean,
    pillHeightPx: Int,
    pillHiddenFraction: Float,
    mediaState: com.etched.browser.engineapi.MediaPlaybackState?,
    mediaChromeHiddenFraction: Float,
    findOpen: Boolean = false,
    findBarHeightPx: Int = 0,
): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val navBottomPx = with(density) { WindowInsets.navigationBars.getBottom(density) }
    val pillVisibleDp = if (!hideChrome && overlay == EtchedOverlay.NONE && !isTopToolbar && !imeVisible) {
        val activeBarPx = if (findOpen && findBarHeightPx > 0) findBarHeightPx else pillHeightPx
        val measuredPillAboveNavPx = ((activeBarPx - navBottomPx).takeIf { it > 0 }
            ?: with(density) { 68.dp.roundToPx() })
        with(density) { measuredPillAboveNavPx.toDp() } * (if (findOpen) 1f else (1f - pillHiddenFraction))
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
internal fun ShellAutoHideAndMediaEffects(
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
        autoHideController.resetForTabOrNavigation(initialScrollY = tabState.activeScrollYProvider())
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
    LaunchedEffect(tabState.activeScrollYProvider, autoHideEnabled, pillHideBlocked, ui.mediaChromeHidden) {
        androidx.compose.runtime.snapshotFlow(tabState.activeScrollYProvider).collect { scrollY ->
            val nextHidden = autoHideController.onScrollY(
                newScrollY = scrollY,
                enabled = autoHideEnabled,
                blockedByUi = pillHideBlocked,
            )
            if (ui.pillHidden != nextHidden) {
                if (!nextHidden && !ui.mediaChromeHidden) viewportCallbacks.onRevealPillRequest()
                ui.pillHidden = nextHidden
            }
        }
    }
}

@Composable
internal fun ShellFindEffects(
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
internal fun rememberShellBottomDockFraction(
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
    LaunchedEffect(tabState.activeScrollYProvider) {
        androidx.compose.runtime.snapshotFlow(tabState.activeScrollYProvider).collect {
            bottomLastScrollChangeMs = System.currentTimeMillis()
        }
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
    LaunchedEffect(visualState.bottomBarReport, tabState.activeScrollYProvider, bottomGenerationKey, settings.bottomBarStyle) {
        val report = visualState.bottomBarReport ?: return@LaunchedEffect
        if (settings.bottomBarStyle != BottomBarStyle.AUTO || findOpen) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow(tabState.activeScrollYProvider)
            .collectLatest {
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
    }
    LaunchedEffect(visualState.backdropSnapshots, bottomGenerationKey, settings.bottomBarStyle, tabState.activeScrollYProvider) {
        if (settings.bottomBarStyle != BottomBarStyle.AUTO) return@LaunchedEffect
        if (bottomConflictDecider.hasDomSignal || isStartPage || hideChrome) return@LaunchedEffect
        // Latest pill frame without recomposing the shell on every capture:
        // observe the holder via snapshotFlow and sample the newest frame at
        // idle (throttled below), exactly as the old effect-key restart did.
        androidx.compose.runtime.snapshotFlow { visualState.backdropSnapshots.pillBackdropSnapshot }
            .collectLatest { snapshot ->
                val frame = snapshot ?: return@collectLatest
                androidx.compose.runtime.snapshotFlow(tabState.activeScrollYProvider)
            .collectLatest {
                if (!bottomIdleNow()) return@collectLatest
                val now = System.currentTimeMillis()
                if (now - bottomPixelLastEvalMs < 1_000L) return@collectLatest
                bottomPixelLastEvalMs = now
                val conflict = withContext(Dispatchers.Default) { samplePillStripBoundary(frame) }
                bottomAutoDocked = bottomConflictDecider.onPixelConflict(
                    conflict,
                    System.currentTimeMillis(),
                    bottomGenerationKey,
                    idle = bottomIdleNow(),
                ).docked
            }
            }
    }

    val bottomSuppressed = isStartPage ||
        isTopToolbar ||
        imeVisible ||
        ThemeColorResolver.isSpecialOrInternalPage(tabState.currentState.url)
    var autoAppliedDocked by remember { mutableStateOf(false) }
    val bottomMorphBusy = pillHideBlocked || ui.pillDragging || findOpen
    LaunchedEffect(settings.bottomBarStyle, bottomGenerationKey, bottomAutoDocked, bottomMorphBusy) {
        if (settings.bottomBarStyle != BottomBarStyle.AUTO) {
            if (autoAppliedDocked) autoAppliedDocked = false
        } else if (DockedBarRules.shouldApplyTarget(settings.bottomBarStyle, bottomMorphBusy)) {
            if (autoAppliedDocked != bottomAutoDocked) {
                autoAppliedDocked = bottomAutoDocked
                bottomLastMorphChangeMs = System.currentTimeMillis()
            }
        }
    }
    val resolvedDocked = DockedBarRules.resolveTarget(
        style = settings.bottomBarStyle,
        autoDocked = autoAppliedDocked,
        suppressed = bottomSuppressed,
        chromeHidden = hideChrome,
        isTopToolbar = isTopToolbar,
    )
    val bottomDockFraction by animateFloatAsState(
        targetValue = if (resolvedDocked) 1f else 0f,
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
    return resolvedDocked to bottomDockFraction
}

@Composable
internal fun rememberShellPullRefreshState(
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
    val pullTriggerVisualPx = with(density) { PullRefreshLayout.TRIGGER_VISUAL_DP.dp.toPx() }
    val pullMaxOvershootPx = with(density) { PullRefreshLayout.MAX_OVERSHOOT_DP.dp.toPx() }
    val pullHoldPx = with(density) { PullRefreshLayout.HOLD_DP.dp.toPx() }
    val pullDeadZonePx = remember(shellView, density) {
        android.view.ViewConfiguration.get(shellView.context).scaledTouchSlop.toFloat() +
            with(density) { com.etched.browser.engineapi.PullRefreshConfig.DEAD_ZONE_EXTRA_DP.dp.toPx() }
    }
    val pullStateMachine = remember(pullThresholdPx, pullDeadZonePx, pullMaxOvershootPx) {
        PullToRefreshStateMachine(
            triggerFingerTravelPx = pullThresholdPx,
            deadZonePx = pullDeadZonePx,
            maxOvershootPx = pullMaxOvershootPx,
        )
    }
    val phaseState = remember { mutableStateOf(PullRefreshPhase.IDLE) }
    val progressState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val offsetPxState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val alphaState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var refreshObservedLoading by remember { mutableStateOf(false) }
    val currentState = tabState.currentState

    val pullGate = settings.pullToRefreshEnabled &&
        !ui.findUi.isOpen &&
        !ui.pillDragging &&
        !isStartPage &&
        ui.overlay == EtchedOverlay.NONE &&
        !hideChrome &&
        !isInAppPip &&
        !imeVisible &&
        (currentState.url.startsWith("http://") || currentState.url.startsWith("https://")) &&
        !currentState.url.substringBefore('?').lowercase().endsWith(".pdf")
    val pullGateLatest by rememberUpdatedState(pullGate)
    val currentUrlLatest by rememberUpdatedState(currentState.url)
    val publishPullState: (PullRefreshUiState) -> Unit = remember(pullHoldPx, pullTriggerVisualPx, pullMaxOvershootPx) {
        val visualScale = if (pullTriggerVisualPx > 0f) pullHoldPx / pullTriggerVisualPx else 1f
        { next ->
            phaseState.value = next.phase
            progressState.floatValue = next.progress
            if (next.phase == PullRefreshPhase.PULLING || next.phase == PullRefreshPhase.ARMED) {
                offsetPxState.floatValue = (next.pullDistancePx * visualScale)
                    .coerceAtMost(pullHoldPx + pullMaxOvershootPx * visualScale)
                alphaState.floatValue = next.progress
            }
        }
    }
    val pullHandler = remember(pullStateMachine, publishPullState) {
        object : PullGestureHandler {
            override fun onPullDown(): Boolean {
                val next = pullStateMachine.onDown(pullGateLatest)
                publishPullState(next)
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
                publishPullState(pullStateMachine.onConfirmed(0f))
            }

            override fun onPullProgress(dyFromDownPx: Float) {
                val next = pullStateMachine.onProgress(dyFromDownPx)
                publishPullState(next)
                if (next.justArmed) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            override fun onPullReleased(dyFromDownPx: Float) {
                val triggered = pullStateMachine.onRelease(dyFromDownPx, currentUrlLatest)
                publishPullState(pullStateMachine.uiState)
                if (triggered) {
                    refreshObservedLoading = false
                    navCallbacks.onReloadOrStop()
                }
            }

            override fun onPullCancelled() {
                val phase = pullStateMachine.uiState.phase
                if (phase != PullRefreshPhase.REFRESHING &&
                    phase != PullRefreshPhase.FINISHING
                ) {
                    publishPullState(pullStateMachine.onCancel())
                }
            }
        }
    }
    val onRegisterPullTouchHandler = viewportCallbacks.onRegisterPullTouchHandler
    DisposableEffect(pullHandler) {
        onRegisterPullTouchHandler(pullHandler)
        onDispose { onRegisterPullTouchHandler(null) }
    }

    LaunchedEffect(bottomAppliedTarget, ui.pillDragging) {
        val phase = pullStateMachine.uiState.phase
        if ((ui.pillDragging || phase != PullRefreshPhase.REFRESHING) &&
            phase != PullRefreshPhase.REFRESHING &&
            phase != PullRefreshPhase.FINISHING
        ) {
            publishPullState(pullStateMachine.onCancel())
        }
    }
    LaunchedEffect(currentState.url) {
        publishPullState(pullStateMachine.onNavigation(currentState.url))
    }
    LaunchedEffect(tabState.selectedTabId) {
        publishPullState(pullStateMachine.onCancel())
        refreshObservedLoading = false
    }

    val currentIsLoadingLatest by rememberUpdatedState(currentState.isLoading)
    val activePhase = phaseState.value
    LaunchedEffect(activePhase, currentState.isLoading) {
        if (activePhase == PullRefreshPhase.REFRESHING) {
            if (currentState.isLoading) {
                refreshObservedLoading = true
            } else if (refreshObservedLoading) {
                publishPullState(pullStateMachine.onLoadFinished())
                refreshObservedLoading = false
            }
        } else if (activePhase != PullRefreshPhase.FINISHING) {
            refreshObservedLoading = false
        }
    }

    LaunchedEffect(activePhase) {
        when (activePhase) {
            PullRefreshPhase.REFRESHING -> {
                delay(PullRefreshLayout.MIN_REFRESH_MS)
                publishPullState(pullStateMachine.onMinTimeReached(currentIsLoadingLatest))
                if (pullStateMachine.uiState.phase == PullRefreshPhase.REFRESHING) {
                    delay(PullRefreshLayout.MAX_REFRESH_MS - PullRefreshLayout.MIN_REFRESH_MS)
                    publishPullState(pullStateMachine.onTick())
                }
            }
            PullRefreshPhase.FINISHING -> {
                delay(PullRefreshLayout.FINISH_FADE_MS)
                publishPullState(pullStateMachine.onFinished())
            }
            else -> Unit
        }
    }

    LaunchedEffect(activePhase, animationsEnabled, pullHoldPx) {
        when (activePhase) {
            PullRefreshPhase.REFRESHING -> {
                alphaState.floatValue = 1f
                progressState.floatValue = 1f
                if (animationsEnabled) {
                    animate(
                        initialValue = offsetPxState.floatValue,
                        targetValue = pullHoldPx,
                        animationSpec = spring(
                            dampingRatio = com.etched.browser.engineapi.PullRefreshConfig.SETTLE_SPRING_DAMPING,
                            stiffness = com.etched.browser.engineapi.PullRefreshConfig.SETTLE_SPRING_STIFFNESS,
                        ),
                    ) { value, _ ->
                        offsetPxState.floatValue = value
                    }
                } else {
                    offsetPxState.floatValue = pullHoldPx
                }
            }
            PullRefreshPhase.FINISHING -> {
                offsetPxState.floatValue = pullHoldPx
                if (animationsEnabled) {
                    animate(
                        initialValue = alphaState.floatValue,
                        targetValue = 0f,
                        animationSpec = tween(PullRefreshLayout.FINISH_FADE_MS.toInt()),
                    ) { value, _ ->
                        alphaState.floatValue = value
                    }
                } else {
                    alphaState.floatValue = 0f
                }
            }
            PullRefreshPhase.IDLE, PullRefreshPhase.CANCELLED -> {
                alphaState.floatValue = 0f
                if (animationsEnabled && offsetPxState.floatValue > 1f) {
                    animate(
                        initialValue = offsetPxState.floatValue,
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = com.etched.browser.engineapi.PullRefreshConfig.SETTLE_SPRING_DAMPING,
                            stiffness = com.etched.browser.engineapi.PullRefreshConfig.SETTLE_SPRING_STIFFNESS,
                        ),
                    ) { value, _ ->
                        offsetPxState.floatValue = value
                    }
                } else {
                    offsetPxState.floatValue = 0f
                }
            }
            else -> Unit
        }
    }

    return remember(phaseState, progressState, offsetPxState, alphaState) {
        ShellPullVisualState(
            phase = phaseState,
            progress = progressState,
            offsetPx = offsetPxState,
            alpha = alphaState,
        )
    }
}

@Composable
internal fun rememberShellSystemChromeEffects(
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
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.DOWNLOADS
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
internal fun ShellBackDispatchEffect(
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
        enabled = ui.overlay == EtchedOverlay.BOOKMARKS ||
            ui.overlay == EtchedOverlay.HISTORY ||
            ui.overlay == EtchedOverlay.DOWNLOADS ||
            ui.overlay == EtchedOverlay.EXTENSIONS ||
            ui.overlay == EtchedOverlay.CLEAR_DATA ||
            ui.overlay == EtchedOverlay.SETTINGS ||
            ui.overlay == EtchedOverlay.SITE_PANEL ||
            ui.overlay == EtchedOverlay.ONBOARDING,
    ) {
        if (ui.overlay == EtchedOverlay.SETTINGS) {
            ui.closeSettingsOverlay()
        } else if (ui.overlay == EtchedOverlay.EXTENSIONS || ui.overlay == EtchedOverlay.CLEAR_DATA) {
            ui.overlay = EtchedOverlay.SETTINGS
        } else {
            ui.overlay = EtchedOverlay.NONE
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
            else -> {
                val target = com.etched.browser.browser.ProfileTabRules.backNavigationTargetTab(
                    tabs = tabState.tabs,
                    currentTabId = currentState.tabId,
                    activeProfileId = settings.activeProfileId,
                    isPrivate = currentState.isPrivate,
                )
                if (target != null) {
                    navCallbacks.onBackDecision("owner-tab")
                    navCallbacks.onSelectTab(target.id)
                    navCallbacks.onCloseTab(currentState.tabId)
                } else {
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
}

@Composable
internal fun rememberShellSafeAreaState(
    settings: BrowserSettings,
    tabState: ShellTabState,
    ui: ShellUiState,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    isInPipMode: Boolean,
    pillHiddenFraction: Float,
    bottomDockFraction: Float,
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
            with(density) {
                DockedBarGeometry.totalRegionDp(bottomDockFraction, 0f).dp.roundToPx()
            } + systemInsetsPx.navigationBottomPx
        }
    } else {
        0
    }
    val systemBarsHidden = !isInPipMode &&
        ui.overlay == EtchedOverlay.NONE &&
        (currentState.isFullscreen ||
            (settings.immersiveScrolling == ImmersiveScrollingMode.PILL_AND_BARS && ui.pillHidden))
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val showTabStrip = com.etched.browser.browser.EtchedAdaptiveLayout.shouldShowTabStrip(
        widthClass = windowInfo.widthClass,
        settingEnabled = settings.tabletTabStripEnabled,
        hideChrome = isInPipMode || currentState.isFullscreen,
        isOverlayOpen = ui.overlay != EtchedOverlay.NONE,
    )
    val topChromeHeightPx = if (showTabStrip) {
        with(density) { com.etched.browser.coreui.theme.EtchedAdaptiveDimens.TabStripHeight.roundToPx() }
    } else {
        0
    }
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
        topChromeHeightPx = topChromeHeightPx,
    )
    var appliedTopPx by remember { mutableIntStateOf(-1) }
    var appliedLeftPx by remember { mutableIntStateOf(0) }
    var appliedRightPx by remember { mutableIntStateOf(0) }
    val appliedBottomPx = safeAreaPlan.bottomMarginPx
    val marginEase = remember { Animatable(0f) }
    val currentScrollYProvider by rememberUpdatedState(tabState.activeScrollYProvider)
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
        var lastScroll = currentScrollYProvider()
        var stableReads = 0
        while (stableReads < 2) {
            delay(80L)
            val nowScroll = currentScrollYProvider()
            if (nowScroll == lastScroll) {
                stableReads++
            } else {
                stableReads = 0
                lastScroll = nowScroll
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


internal fun samplePillStripBoundary(bitmap: Bitmap): Boolean {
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
