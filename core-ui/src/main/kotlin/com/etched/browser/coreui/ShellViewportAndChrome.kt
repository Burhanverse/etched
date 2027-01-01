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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.runtime.movableContentOf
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
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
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
import com.etched.browser.coreui.screens.drawerOpenPan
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


// Extracted shell viewport, media, chrome, and find-in-page layers.

@Composable
internal fun BoxScope.ShellViewportAndMediaLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    profilesState: com.etched.browser.coreui.screens.ShellProfilesState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    safeArea: ShellSafeAreaState,
    pillHaze: HazeState,
    isRestoring: Boolean = false,
    isStartPage: Boolean,
    isTopToolbar: Boolean,
    hideChrome: Boolean,
    animationsEnabled: Boolean,
    bottomDockFraction: Float,
    mediaChromeHiddenFraction: Float,
    extensions: List<com.etched.browser.engineapi.ExtensionInfo>,
    resolvedSearchEngine: SearchEngine,
    navCallbacks: ShellNavigationCallbacks,
    mediaAndPromptsCallbacks: ShellMediaAndPromptsCallbacks,
    onHomepageDrawn: () -> Unit = {},
    drawerOpenGestureEnabled: Boolean = false,
    engineContentSlot: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val currentState = tabState.currentState
    val mediaState = mediaAndPromptsState.mediaState
    val startPageBlurActive =
        (ui.overlay == EtchedOverlay.TAB_SWITCHER || ui.showCustomizeSheet ||
            ui.showAddShortcutSheet || ui.editingShortcut != null) && settings.glassEnabled
    val startPageBlurAlphaState = animateFloatAsState(
        targetValue = if (startPageBlurActive) 1f else 0f,
        animationSpec = tween(if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
        label = "startPageBlurAlpha",
    )
    val startPageBlurPx = with(density) { 28.dp.toPx() }
    val staticStartPageBlur = remember(startPageBlurPx) {
        android.graphics.RenderEffect
            .createBlurEffect(startPageBlurPx, startPageBlurPx, android.graphics.Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
    }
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
            val foldable = com.etched.browser.coreui.theme.LocalEtchedFoldableState.current
            val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
            val tabletopVideoHeightDp = com.etched.browser.browser.FoldableLayoutRules.tabletopVideoHeightDp(
                containerHeightDp = windowInfo.heightDp,
                foldable = foldable,
                videoActive = currentState.isFullscreen || (mediaState?.isActive == true && mediaState.hasVideo),
            )
            val topPadDp = with(density) { safeArea.appliedTopPx.coerceAtLeast(0).toDp() }
            val leftPadDp = with(density) { safeArea.appliedLeftPx.coerceAtLeast(0).toDp() }
            val rightPadDp = with(density) { safeArea.appliedRightPx.coerceAtLeast(0).toDp() }
            val bottomPadDp = if (tabletopVideoHeightDp != null) {
                (windowInfo.heightDp - tabletopVideoHeightDp).coerceAtLeast(0).dp
            } else {
                with(density) { safeArea.appliedBottomPx.coerceAtLeast(0).toDp() }
            }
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
        val secondarySlot = navCallbacks.secondaryEngineContentSlot
        val movablePrimaryContent = remember(engineContentSlot) {
            movableContentOf { engineContentSlot() }
        }
        if (tabState.splitViewState.isActive && secondarySlot != null) {
            com.etched.browser.coreui.components.SplitViewLayout(
                splitState = tabState.splitViewState,
                onFocusPane = navCallbacks.onFocusSplitPane,
                onRatioChange = navCallbacks.onSetSplitRatio,
                onRatioSettle = navCallbacks.onSettleSplitRatio,
                onSwapPanes = navCallbacks.onSwapSplitPanes,
                onExitSplit = navCallbacks.onExitSplitView,
                primaryContent = movablePrimaryContent,
                secondaryContent = secondarySlot,
            )
        } else {
            movablePrimaryContent()
        }
    }

    val windowInfoForBackdrop = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val tabStripActiveForBackdrop = com.etched.browser.browser.EtchedAdaptiveLayout.shouldShowTabStrip(
        widthClass = windowInfoForBackdrop.widthClass,
        settingEnabled = settings.tabletTabStripEnabled,
        hideChrome = hideChrome,
        isOverlayOpen = ui.overlay != EtchedOverlay.NONE,
    )
    if (safeArea.safeAreaPlan.showStatusBackdrop && safeArea.appliedTopPx > 0 && !isStartPage && !tabStripActiveForBackdrop) {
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
        val crispPage = (visualState.inAppPipPageSnapshot ?: visualState.backdropSnapshots.overlaySnapshot)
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

    if (isRestoring) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(EtchedThemeTokens.colors.canvas)
                .pointerInput(Unit) {},
        )
    }
    AnimatedVisibility(
        visible = !isRestoring && !isStartPage && visualState.showUnpaintedWebCover &&
            !tabState.splitViewState.isActive &&
            ui.overlay == EtchedOverlay.NONE && !mediaAndPromptsState.isInPipMode,
        enter = androidx.compose.animation.EnterTransition.None,
        exit = if (animationsEnabled) {
            fadeOut(tween(com.etched.browser.engineapi.StartupStateResolver.SPLASH_EXIT_CROSSFADE_MS.toInt()))
        } else {
            androidx.compose.animation.ExitTransition.None
        },
    ) {
        // Keep a neutral cover until first paint; never overlay a stale tab thumbnail.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(EtchedThemeTokens.colors.canvas),
        )
    }

    if (isStartPage) {
        val drawReported = remember { booleanArrayOf(false) }
        val panelsDrawer = com.etched.browser.coreui.screens.LocalPanelsDrawer.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    if (!drawReported[0]) {
                        drawReported[0] = true
                        onHomepageDrawn()
                    }
                },
        ) {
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
                .hazeSource(pillHaze)
                .graphicsLayer {
                    renderEffect = if (startPageBlurAlphaState.value > 0.01f) staticStartPageBlur else null
                }
                .then(
                    if (panelsDrawer != null && drawerOpenGestureEnabled) {
                        Modifier.drawerOpenPan(drawer = panelsDrawer, enabled = true)
                    } else {
                        Modifier
                    },
                ),
        )
        }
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
        val miniBottomPad = if (isTopToolbar) {
            16.dp
        } else {
            (com.etched.browser.browser.DockedBarGeometry.totalRegionDp(bottomDockFraction, 0f) + 12f).dp
        }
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
            backdropSnapshot = if (isStartPage) null else visualState.backdropSnapshots.pillBackdropSnapshot,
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

internal fun pullRefreshAnnouncement(phase: PullRefreshPhase): String = when (phase) {
    PullRefreshPhase.REFRESHING -> "Refreshing"
    PullRefreshPhase.FINISHING -> "Refreshed"
    else -> ""
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BoxScope.ShellChromeAndFindLayer(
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
    val isRestoring = tabState.startupMode == com.etched.browser.engineapi.StartupShellMode.RESTORING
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

    val showPullIndicator by androidx.compose.runtime.remember(hideChrome, ui.overlay, pullVisual) {
        androidx.compose.runtime.derivedStateOf {
            val phase = pullVisual.phase.value
            val activePhase = phase == PullRefreshPhase.PULLING ||
                phase == PullRefreshPhase.ARMED ||
                phase == PullRefreshPhase.REFRESHING ||
                phase == PullRefreshPhase.FINISHING
            !hideChrome && ui.overlay == EtchedOverlay.NONE &&
                (activePhase || pullVisual.offsetPx.value > 1f)
        }
    }
    val pullAnnouncement by androidx.compose.runtime.remember(pullVisual) {
        androidx.compose.runtime.derivedStateOf {
            pullRefreshAnnouncement(pullVisual.phase.value)
        }
    }
    // Keep the live-region node mounted outside showPullIndicator so TalkBack
    // receives "Refreshing" / "Refreshed" reliably across chrome/overlay changes.
    Box(
        modifier = Modifier
            .size(0.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (pullAnnouncement.isNotEmpty()) {
                    contentDescription = pullAnnouncement
                }
            },
    )
    if (showPullIndicator) {
        val isIndeterminate by androidx.compose.runtime.remember(pullVisual) {
            androidx.compose.runtime.derivedStateOf {
                val phase = pullVisual.phase.value
                phase == PullRefreshPhase.REFRESHING || phase == PullRefreshPhase.FINISHING
            }
        }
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
                    val indicatorScale = 0.6f + 0.4f * pullVisual.progress.value.coerceIn(0f, 1f)
                    translationY = pullVisual.offsetPx.value
                    scaleX = indicatorScale
                    scaleY = indicatorScale
                    alpha = pullVisual.alpha.value.coerceIn(0f, 1f)
                },
        ) {
            com.etched.browser.coreui.theme.GlassSurface(
                hazeState = null,
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                shape = CircleShape,
                hasHazeSource = false,
                backdropSnapshot = visualState.backdropSnapshots.pillBackdropSnapshot,
                backdropState = visualState.pillBackdropState,
                isCroppedBackdrop = true,
                elevated = true,
                modifier = Modifier.size(PullRefreshLayout.CONTAINER_DP.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (animationsEnabled) {
                        if (isIndeterminate) {
                            LoadingIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            LoadingIndicator(
                                progress = { pullVisual.progress.value },
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        SolarIcon(
                            icon = SolarIcons.RELOAD,
                            contentDescription = "Pull to refresh",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                        )
                    }
                }
            }
        }
    }

    val windowInfoForChrome = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val showTabStrip = com.etched.browser.browser.EtchedAdaptiveLayout.shouldShowTabStrip(
        widthClass = windowInfoForChrome.widthClass,
        settingEnabled = settings.tabletTabStripEnabled,
        hideChrome = hideChrome,
        isOverlayOpen = ui.overlay != EtchedOverlay.NONE,
    )
    if (showTabStrip) {
        val stripTabs = remember(
            tabState.tabs,
            profilesState.activeProfileId,
            currentState.isPrivate,
            tabState.spacesState.spaces,
            tabState.spacesState.activeSpaceId,
        ) {
            com.etched.browser.browser.TabletTabStripRules.visibleTabsForStrip(
                tabs = tabState.tabs,
                activeProfileId = profilesState.activeProfileId,
                isPrivate = currentState.isPrivate,
                spaces = tabState.spacesState.spaces,
                activeSpaceId = tabState.spacesState.activeSpaceId,
            )
        }
        val activeSpaceName = if (!currentState.isPrivate && tabState.spacesState.spaces.size > 1) {
            tabState.spacesState.spaces.firstOrNull { it.id == tabState.spacesState.activeSpaceId }?.name
        } else {
            null
        }
        com.etched.browser.coreui.components.TabletTabStrip(
            tabs = stripTabs,
            selectedTabId = tabState.selectedTabId,
            isPrivate = currentState.isPrivate,
            activeSpaceName = activeSpaceName,
            activeProfile = profilesState.activeProfile,
            showProfileIndicator = profilesState.showSwitcher,
            faviconStateFor = navCallbacks.faviconStateFor,
            glassEnabled = settings.glassEnabled,
            hazeState = if (isStartPage) pillHaze else null,
            backdropState = visualState.pillBackdropState,
            onSelectTab = navCallbacks.onSelectTab,
            onCloseTab = navCallbacks.onCloseTab,
            onNewTab = { navCallbacks.onNewTab(currentState.isPrivate) },
            onOpenTabSwitcher = {
                ui.switcherInitialArchive = false
                navCallbacks.onCaptureOverlaySnapshot()
                ui.overlay = EtchedOverlay.TAB_SWITCHER
            },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    if (!hideChrome && ui.overlay == EtchedOverlay.NONE && !findOpen) {
        val bottomInsetPx = with(density) { WindowInsets.navigationBars.getBottom(density).toFloat() }
        val slideBasePx = (
            ui.pillHeightPx.takeIf { it > 0 }?.toFloat()
                ?: (
                    with(density) {
                        com.etched.browser.browser.DockedBarGeometry.totalRegionDp(bottomDockFraction, 0f).dp.toPx()
                    } + bottomInsetPx
                    )
            ) + with(density) { 16.dp.toPx() }
        val pillSlideY = if (isTopToolbar) -slideBasePx * pillHiddenFraction else slideBasePx * pillHiddenFraction
        val pillAlpha = (1f - pillHiddenFraction).coerceIn(0f, 1f)
        val pillAnimating = pillHiddenFraction in 0.01f..0.99f
        val suppressProgressBar by androidx.compose.runtime.remember(pullVisual) {
            androidx.compose.runtime.derivedStateOf {
                val phase = pullVisual.phase.value
                phase == PullRefreshPhase.PULLING || phase == PullRefreshPhase.ARMED
            }
        }

        if (pillHiddenFraction < 0.99f) {
            FloatingPillBar(
                url = currentState.url,
                isRestoring = isRestoring,
                tabCount = activeTabs.size,
                isSecure = currentState.isSecure,
                isLoading = currentState.isLoading,
                progress = currentState.progress,
                tabId = currentState.tabId,
                loadProgress = currentState.loadProgress,
                suppressProgressBar = suppressProgressBar,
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
                backdropSnapshot = if (isStartPage) null else visualState.backdropSnapshots.pillBackdropSnapshot,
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
                    .then(
                        if (isTopToolbar) {
                            Modifier
                                .statusBarsPadding()
                                .padding(
                                    top = if (showTabStrip) {
                                        com.etched.browser.coreui.theme.EtchedAdaptiveDimens.TabStripHeight
                                    } else {
                                        0.dp
                                    },
                                )
                        } else {
                            Modifier
                        },
                    )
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
                    .height(com.etched.browser.coreui.theme.EtchedUiTokens.CapsuleHeight)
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
            backdropSnapshot = if (isStartPage) null else visualState.backdropSnapshots.pillBackdropSnapshot,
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
            .padding(
                bottom = if (isTopToolbar) {
                    16.dp
                } else {
                    (com.etched.browser.browser.DockedBarGeometry.totalRegionDp(bottomDockFraction, 0f) + 12f).dp
                },
            ),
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
            .padding(
                bottom = if (isTopToolbar) {
                    16.dp
                } else {
                    (com.etched.browser.browser.DockedBarGeometry.totalRegionDp(bottomDockFraction, 0f) + 12f).dp
                },
            ),
    )

    visualState.safeModeNotice?.let { safeNotice ->
        if (!hideChrome && ui.overlay == EtchedOverlay.NONE) {
            com.etched.browser.coreui.theme.GlassSurface(
                hazeState = if (isStartPage) pillHaze else null,
                hasHazeSource = isStartPage,
                backdropSnapshot = if (isStartPage) null else visualState.backdropSnapshots.pillBackdropSnapshot,
                backdropState = visualState.pillBackdropState,
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                shape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.CardRowCornerRadius),
                elevated = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (isTopToolbar) 72.dp else 10.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 420.dp),
            ) {
                com.etched.browser.coreui.components.EtchedControlRow(
                    tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                    modifier = Modifier.padding(
                        start = com.etched.browser.coreui.theme.EtchedUiTokens.ControlPaddingHorizontal,
                        end = com.etched.browser.coreui.theme.EtchedUiTokens.CompactCapsuleInset,
                        top = com.etched.browser.coreui.theme.EtchedUiTokens.CompactCapsuleInset,
                        bottom = com.etched.browser.coreui.theme.EtchedUiTokens.CompactCapsuleInset,
                    ),
                ) {
                    SolarIcon(
                        icon = SolarIcons.INFO,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                    )
                    Text(
                        text = safeNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    com.etched.browser.coreui.components.EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CLOSE,
                        contentDescription = "Dismiss safe mode notice",
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = navCallbacks.onDismissSafeMode,
                    )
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
        com.etched.browser.coreui.theme.GlassSurface(
            hazeState = null,
            glassEnabled = settings.glassEnabled,
            shape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.CardRowCornerRadius),
            elevated = true,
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

