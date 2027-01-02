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


// Extracted shell overlay, menu, settings, sheet, and prompt layers.

@Composable
internal fun ShellHomepageSheetsLayer(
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
            pickerTabs = com.etched.browser.browser.ProfileTabRules.visibleTabs(
                tabState.tabs,
                settings.activeProfileId,
                isPrivate = false,
            ),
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
internal fun ShellOmniboxAndTabSwitcherLayer(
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
    isProfileLocked: Boolean = false,
    syncCallbacks: com.etched.browser.coreui.screens.ShellSyncCallbacks = com.etched.browser.coreui.screens.ShellSyncCallbacks(),
) {
    val overlayDuration = if (animationsEnabled) EtchedMotion.OVERLAY_TRANSITION_MS else 0
    val currentState = tabState.currentState

    AnimatedVisibility(
        visible = ui.overlay == EtchedOverlay.OMNIBOX,
        enter = fadeIn(tween(overlayDuration)) + slideInVertically(
            tween(overlayDuration, easing = FastOutSlowInEasing),
        ) { if (animationsEnabled) (it * 0.08f).toInt() else 0 },
        exit = fadeOut(tween(overlayDuration)) + slideOutVertically(
            tween(overlayDuration, easing = FastOutSlowInEasing),
        ) { if (animationsEnabled) (it * 0.08f).toInt() else 0 },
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
                ui.overlay = EtchedOverlay.NONE
            },
            bookmarks = tabState.bookmarks,
            openTabs = if (isProfileLocked) {
                emptyList()
            } else {
                com.etched.browser.browser.ProfileTabRules.visibleTabs(
                    tabState.tabs,
                    profilesState.activeProfileId,
                    currentState.isPrivate,
                )
            },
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
                if (settings.customSearchUrlTemplate.contains("{q}")) {
                    listOf(
                        SearchEngine.resolve(
                            "custom",
                            settings.customSearchName,
                            settings.customSearchUrlTemplate,
                            settings.customSuggestUrlTemplate,
                        ),
                    )
                } else {
                    emptyList()
                },
            onSetAsDefaultEngine = navCallbacks.onSetDefaultSearchEngine,
            onManageEngines = {
                ui.settingsPageOverride = SettingsDestination.SEARCH
                ui.overlay = EtchedOverlay.SETTINGS
            },
            faviconStateFor = navCallbacks.faviconStateFor,
            cachedFaviconStateFor = navCallbacks.cachedFaviconStateFor,
            frequentSites = remember(
                tabState.history,
                settings.hiddenShortcutHosts,
                currentState.isPrivate,
                isProfileLocked,
            ) {
                com.etched.browser.browser.FrequentSitesRules.rankFrequentSites(
                    history = tabState.history,
                    hiddenHosts = settings.hiddenShortcutHosts,
                    isPrivateTab = currentState.isPrivate,
                    isProfileLocked = isProfileLocked,
                )
            },
            isProfileLocked = isProfileLocked,
            onHideFrequentSite = { hostKey ->
                navCallbacks.onUpdateSettings { s ->
                    s.copy(hiddenShortcutHosts = s.hiddenShortcutHosts + hostKey)
                }
            },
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
            onToggleKeepTabOpen = navCallbacks.onToggleKeepTabOpen,
            spacesState = tabState.spacesState,
            onSelectSpace = navCallbacks.onSelectSpace,
            onCreateSpace = navCallbacks.onCreateSpace,
            onDeleteSpace = navCallbacks.onDeleteSpace,
            onCreateFolder = navCallbacks.onCreateFolder,
            onDeleteFolder = navCallbacks.onDeleteFolder,
            onMoveTabToSpace = navCallbacks.onMoveTabToSpace,
            onMoveTabToFolder = navCallbacks.onMoveTabToFolder,
            onAddEssential = navCallbacks.onAddEssential,
            onRemoveEssential = navCallbacks.onRemoveEssential,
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
internal fun ShellOverlayScreensLayer(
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
    webAppsState.pendingShortcut?.let { pending ->
        com.etched.browser.coreui.screens.AddToHomeScreenSheet(
            pending = pending,
            onConfirm = webAppsCallbacks.onConfirmAddToHome,
            onOpenExisting = webAppsCallbacks.onLaunchApp,
            onDismiss = webAppsCallbacks.onDismissAddToHome,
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
        EtchedOverlay.BOOKMARKS -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_BOOKMARKS",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            com.etched.browser.coreui.screens.BookmarksScreen(
                bookmarks = tabState.bookmarks,
                glassEnabled = settings.glassEnabled,
                faviconFor = navCallbacks.faviconFor,
                onOpenUrl = { url ->
                    ui.overlay = EtchedOverlay.NONE
                    navCallbacks.onNavigate(url)
                },
                onDeleteBookmark = navCallbacks.onDeleteBookmark,
                onRenameBookmark = navCallbacks.onRenameBookmark,
                onSetBookmarkFolder = navCallbacks.onSetBookmarkFolder,
                onImportBookmarks = navCallbacks.onImportBookmarks,
                onExportBookmarks = navCallbacks.onExportBookmarks,
                onBack = { ui.overlay = EtchedOverlay.NONE },
            )
        }
        EtchedOverlay.HISTORY -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_HISTORY",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            com.etched.browser.coreui.screens.HistoryScreen(
                history = tabState.history,
                isPrivate = tabState.currentState.isPrivate,
                glassEnabled = settings.glassEnabled,
                faviconStateFor = navCallbacks.faviconStateFor,
                onOpenUrl = { url ->
                    ui.overlay = EtchedOverlay.NONE
                    navCallbacks.onNavigate(url)
                },
                onOpenUrlInNewTab = { url ->
                    ui.overlay = EtchedOverlay.NONE
                    navCallbacks.onOpenUrlInNewTab(url)
                },
                onDeleteHistory = navCallbacks.onDeleteHistory,
                onClearHistory = {
                    navCallbacks.onClearData(
                        setOf(com.etched.browser.engineapi.ClearDataOption.HISTORY),
                        com.etched.browser.browser.ClearTimeRange.ALL_TIME,
                    )
                },
                onBack = { ui.overlay = EtchedOverlay.NONE },
            )
        }
        EtchedOverlay.DOWNLOADS -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_DOWNLOADS",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            com.etched.browser.coreui.screens.DownloadsScreen(
                downloads = tabState.downloads,
                glassEnabled = settings.glassEnabled,
                onPageOpened = downloadCallbacks.onDownloadsPageOpened,
                onOpen = downloadCallbacks.onOpenCompletedDownload,
                onShare = downloadCallbacks.onShareCompletedDownload,
                onPause = downloadCallbacks.onPauseDownload,
                onResume = downloadCallbacks.onResumeDownload,
                onCancel = downloadCallbacks.onCancelDownload,
                onRename = downloadCallbacks.onRenameDownload,
                onManualUrl = downloadCallbacks.onManualDownloadUrl,
                onDeleteRequest = { ui.downloadDeleteCandidate = it },
                onClearFinishedRequest = { ui.showClearDownloadsConfirm = true },
                onOptionsRequest = { ui.downloadOptionsItem = it },
                onOpenSettings = {
                    ui.openSettingsPage(
                        page = SettingsDestination.DOWNLOADS,
                        returnTo = EtchedOverlay.DOWNLOADS,
                    )
                },
                onBack = { ui.overlay = EtchedOverlay.NONE },
            )
        }
        EtchedOverlay.EXTENSIONS -> com.etched.browser.coreui.theme.BackdropLayerHost(
            id = "screen_EXTENSIONS",
            kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
        ) {
            ExtensionsScreen(
                extensions = securityState.extensions,
                extensionIcons = securityState.extensionIcons,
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
                localFileInstallEnabled = settings.installExtensionsFromFileEnabled,
                onInstallFromFile = securityCallbacks.onPickLocalExtensionFile,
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
                extensions = securityState.extensions,
                onInstallUBlock = securityCallbacks.onInstallUBlock,
                onInstallExtensionUrl = securityCallbacks.onInstallExtensionUrl,
                syncState = syncState,
                syncCallbacks = syncCallbacks,
                onImportBookmarks = navCallbacks.onImportBookmarks,
                settings = settings,
                filterConfig = securityState.filterConfig,
                onApplyChoices = { initial, finalChoices ->
                    if (finalChoices != initial) {
                        navCallbacks.onUpdateSettings { s ->
                            finalChoices.applySettingsChanges(s, initial)
                        }
                        if (finalChoices.blocksAdsAndTrackers != initial.blocksAdsAndTrackers ||
                            finalChoices.cookies != initial.cookies
                        ) {
                            securityCallbacks.onUpdateFilterConfig { cfg ->
                                finalChoices.applyFilterChanges(cfg, initial)
                            }
                        }
                    }
                },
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

    syncCallbacks.zenSignInOverlaySlot?.invoke()
}

@Composable
internal fun ShellMenuOverlay(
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
        isStartPage = isStartPage,
        isBookmarked = tabState.isBookmarked,
        extensions = securityState.extensions,
        trackingProtectionEnabled = settings.trackingProtection != com.etched.browser.engineapi.TrackingProtectionLevel.OFF,
        blockedCountOnTab = securityState.blockedRequests[currentState.tabId].orEmpty().size,
        canReopenClosed = com.etched.browser.browser.ProfileTabRules
            .visibleClosedTabs(tabState.closedTabs, settings.activeProfileId)
            .isNotEmpty(),
        glassEnabled = settings.glassEnabled,
        glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
        onDismiss = {
            ui.overlay = EtchedOverlay.NONE
        },
        onBack = navCallbacks.onBack,
        onForward = navCallbacks.onForward,
        onReloadOrStop = navCallbacks.onReloadOrStop,
        onCopyLink = navCallbacks.onCopyLink,
        onShare = navCallbacks.onShare,
        syncDevices = if (syncCallbacks.zenSyncState.signedIn) {
            syncCallbacks.zenSyncState.sendTabDevices.map {
                com.etched.browser.browser.sync.SyncRemoteDevice(
                    deviceId = it.id,
                    name = it.name,
                    lastSeenMs = 0L,
                )
            }
        } else {
            emptyList()
        },
        onSendToDevice = syncCallbacks.zenSyncCallbacks.onSendCurrentTab,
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
        onToggleReader = navCallbacks.onToggleReader,
        faviconStateFor = navCallbacks.faviconStateFor,
        extensionIcons = securityState.extensionIcons,
        tabActions = securityState.tabActions[currentState.tabId].orEmpty(),
        onOpenExtensionDetail = { id ->
            ui.initialExtensionDetailId = id
            ui.overlay = EtchedOverlay.EXTENSIONS
        },
        onOpenBookmarks = {
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.BOOKMARKS
        },
        onOpenHistory = {
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.HISTORY
        },
        onOpenDownloads = {
            navCallbacks.onCaptureOverlaySnapshot()
            ui.overlay = EtchedOverlay.DOWNLOADS
        },
        onOpenUrl = navCallbacks.onNavigate,
        onOpenExtensions = { ui.overlay = EtchedOverlay.EXTENSIONS },
        onOpenEtchedXt = {
            ui.openSettingsPage(SettingsDestination.ETCHED_XT, returnTo = null)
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
            ui.openSettingsPage(SettingsDestination.MAIN, returnTo = null)
        },
        onAddToHomeScreen = webAppsCallbacks.onRequestAddToHome,
        splitViewActive = tabState.splitViewState.isActive,
        onToggleSplitView = navCallbacks.onToggleSplitView,
        devToolsEnabled = settings.devToolsEnabled,
        onOpenDevTools = {
            if (!isStartPage) {
                navCallbacks.onCaptureOverlaySnapshot()
                ui.devToolsOpen = true
            }
        },
        commandSheetLayoutJson = settings.commandSheetLayoutJson,
        onUpdateCommandSheetLayout = { json ->
            navCallbacks.onUpdateSettings { it.copy(commandSheetLayoutJson = json) }
        },
        isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP,
    )
}

@Composable
internal fun ShellSettingsOverlay(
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
        blockedCategoryCounts = remember(securityState.blockedRequests) {
            securityState.blockedRequests.values.asSequence()
                .flatten()
                .groupingBy { it.category }
                .eachCount()
        },
        syncingRemoteIds = securityState.syncingRemoteIds,
        permissionRadarLog = securityState.permissionRadarLog,
        archivedCount = com.etched.browser.browser.ProfileTabRules
            .visibleArchivedTabs(tabState.archivedTabs, profilesState.activeProfileId)
            .size,
        aboutInfo = aboutInfo,
        initialPage = ui.settingsPageOverride,
        onUpdateSettings = navCallbacks.onUpdateSettings,
        onSetAppLockEnabled = securityCallbacks.onSetAppLockEnabled,
        onUpdateFilterConfig = securityCallbacks.onUpdateFilterConfig,
        onToggleShieldMaster = securityCallbacks.onToggleShieldMaster,
        onAddRemoteList = securityCallbacks.onAddRemoteList,
        onToggleRemoteList = securityCallbacks.onToggleRemoteList,
        onRefreshRemoteList = securityCallbacks.onRefreshRemoteList,
        onRefreshAllRemoteLists = securityCallbacks.onRefreshAllRemoteLists,
        onRemoveRemoteList = securityCallbacks.onRemoveRemoteList,
        onTestShieldUrl = securityCallbacks.onTestShieldUrl,
        websiteBlockerState = securityState.websiteBlockerState,
        onSetBlockerEnabled = securityCallbacks.onSetBlockerEnabled,
        onSetBlockerCategoryEnabled = securityCallbacks.onSetBlockerCategoryEnabled,
        onAddBlockerCustomSite = securityCallbacks.onAddBlockerCustomSite,
        onRemoveBlockerCustomSite = securityCallbacks.onRemoveBlockerCustomSite,
        onRefreshBlockerLists = securityCallbacks.onRefreshBlockerLists,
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
        onInstallExtensionUrl = securityCallbacks.onInstallExtensionUrl,
        onInstallExtensionFromFile = securityCallbacks.onPickLocalExtensionFile,
        onSetSitePermission = securityCallbacks.onSetSitePermission,
        onClearData = navCallbacks.onClearData,
        onClearClosedTabs = navCallbacks.onClearClosedTabs,
        onClearSearchHistory = navCallbacks.onClearSearchHistory,
        rememberedAppLinkCount = navCallbacks.rememberedAppLinkCount,
        onClearRememberedAppLinks = navCallbacks.onClearRememberedAppLinks,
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
        zenSyncState = syncCallbacks.zenSyncState,
        zenSyncCallbacks = syncCallbacks.zenSyncCallbacks,
        profilesState = profilesState,
        profilesCallbacks = profilesCallbacks,
        webAppsState = webAppsState,
        webAppsCallbacks = webAppsCallbacks,
        onOpenUpdateSheet = onOpenUpdateSheet,
        onClose = { ui.closeSettingsOverlay() },
    )
}

@Composable
internal fun ShellSitePanelOverlay(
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
    val activeProfileId = settings.activeProfileId.ifBlank {
        com.etched.browser.engineapi.DEFAULT_PROFILE_ID
    }
    val isAllowlisted = host.isNotEmpty() && if (currentState.isPrivate) {
        securityState.privateAllowlistedHosts.any { it.equals(host, ignoreCase = true) }
    } else {
        securityState.filterConfig.allowlistedSitesFor(activeProfileId).any {
            it.equals(host, ignoreCase = true)
        }
    }
    SitePanelSheet(
        state = currentState,
        extensions = securityState.extensions,
        sitePermissions = securityState.sitePermissions,
        blockedEvents = securityState.blockedRequests[currentState.tabId].orEmpty(),
        permissionRadarLog = securityState.permissionRadarLog,
        customRules = securityState.filterConfig.customRules,
        isAllowlisted = isAllowlisted,
        websiteBlockerEnabled = securityState.websiteBlockerState.config.forProfile(activeProfileId).enabled,
        cookieBannerEnabledForSite = if (
            !currentState.isPrivate &&
            host.isNotEmpty() &&
            securityState.filterConfig.cookieBannerMode != com.etched.browser.engineapi.CookieBannerMode.OFF
        ) {
            securityState.filterConfig.isCookieBannerEnabledFor(activeProfileId, host)
        } else {
            null
        },
        onToggleCookieBannersForSite = if (!currentState.isPrivate && host.isNotEmpty()) {
            {
                securityCallbacks.onUpdateFilterConfig { cfg ->
                    cfg.toggleCookieBannerSiteOff(activeProfileId, host)
                }
            }
        } else {
            null
        },
        glassEnabled = settings.glassEnabled,
        onSetPermission = securityCallbacks.onSetSitePermission,
        onListSiteCookies = { onResult ->
            securityCallbacks.onListSiteCookies(currentState.url, currentState.isPrivate, onResult)
        },
        onDeleteSiteCookie = { cookie, onResult ->
            securityCallbacks.onDeleteSiteCookie(currentState.url, cookie, currentState.isPrivate, onResult)
        },
        onDeleteAllSiteCookies = { onResult ->
            securityCallbacks.onDeleteAllSiteCookies(currentState.url, currentState.isPrivate, onResult)
        },
        onToggleAllowlist = { siteHost ->
            val clean = siteHost.trim().lowercase().removePrefix("www.")
            if (clean.isNotEmpty() && clean != "current page") {
                if (currentState.isPrivate) {
                    securityCallbacks.onTogglePrivateAllowlist(clean)
                } else {
                    securityCallbacks.onUpdateFilterConfig { cfg ->
                        cfg.toggleAllowlistedSite(activeProfileId, clean)
                    }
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
internal fun ShellFloatingSheetsLayer(
    settings: BrowserSettings,
    tabState: ShellTabState,
    securityState: ShellSecurityState,
    visualState: ShellVisualState,
    mediaAndPromptsState: ShellMediaAndPromptsState,
    ui: ShellUiState,
    hideChrome: Boolean,
    devToolsState: ShellDevToolsState,
    devToolsCallbacks: ShellDevToolsCallbacks,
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
            onReverseImageSearch = if (settings.reverseImageSearchEnabled) {
                { imageUrl ->
                    val engine = com.etched.browser.browser.ReverseImageSearchEngine
                        .fromId(settings.reverseImageSearchEngine)
                    val target = com.etched.browser.browser.ReverseImageSearch.buildSearchUrl(imageUrl, engine)
                    if (target != null) {
                        mediaAndPromptsCallbacks.onOpenPeekInTab(target)
                    }
                }
            } else {
                null
            },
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

    val currentTab = tabState.currentState
    if (settings.devToolsEnabled && ui.devToolsPicking) {
        com.etched.browser.coreui.screens.DevToolsPickBanner(
            glassEnabled = settings.glassEnabled,
            onCancel = {
                ui.devToolsPicking = false
                devToolsCallbacks.onQueryDom(currentTab.tabId, currentTab.url, currentTab.isPrivate, "pickStop", emptyList(), null, null) {}
                ui.devToolsOpen = true
            },
        )
    }

    if (settings.devToolsEnabled && ui.devToolsOpen) {
        LaunchedEffect(currentTab.tabId, currentTab.url) {
            devToolsCallbacks.onAttachToTab(currentTab.tabId, currentTab.url, currentTab.isPrivate)
        }
        com.etched.browser.coreui.screens.DevToolsPanel(
            tabId = currentTab.tabId,
            pageUrl = currentTab.url,
            isPrivate = currentTab.isPrivate,
            tabState = devToolsState.tabStates[currentTab.tabId],
            initialPickedPath = ui.devToolsInitialPickedPath,
            glassEnabled = settings.glassEnabled,
            backdropState = visualState.pillBackdropState,
            snapshotBitmap = visualState.backdropSnapshots.overlaySnapshot,
            onClearPickedPath = { ui.devToolsInitialPickedPath = null },
            onDismiss = {
                ui.devToolsOpen = false
                devToolsCallbacks.onQueryDom(currentTab.tabId, currentTab.url, currentTab.isPrivate, "unhighlight", emptyList(), null, null) {}
            },
            onSetPreserveLog = { preserve ->
                devToolsCallbacks.onSetPreserveLog(currentTab.tabId, preserve, currentTab.isPrivate)
            },
            onClearConsole = { devToolsCallbacks.onClearConsole(currentTab.tabId) },
            onClearNetwork = { devToolsCallbacks.onClearNetwork(currentTab.tabId) },
            onEvalJs = { expr ->
                devToolsCallbacks.onEvalJs(currentTab.tabId, currentTab.url, currentTab.isPrivate, expr)
            },
            onQueryDom = { op, path, name, value, onResult ->
                devToolsCallbacks.onQueryDom(currentTab.tabId, currentTab.url, currentTab.isPrivate, op, path, name, value, onResult)
            },
            onStartElementPick = {
                ui.devToolsOpen = false
                ui.devToolsPicking = true
                devToolsCallbacks.onQueryDom(currentTab.tabId, currentTab.url, currentTab.isPrivate, "pickStart", emptyList(), null, null) {}
            },
            onQueryStorage = { op, area, key, value, onResult ->
                devToolsCallbacks.onQueryStorage(currentTab.tabId, currentTab.url, currentTab.isPrivate, op, area, key, value, onResult)
            },
            onQuerySource = { onResult ->
                devToolsCallbacks.onQuerySource(currentTab.tabId, currentTab.url, currentTab.isPrivate, onResult)
            },
            onCopyText = devToolsCallbacks.onCopyText,
        )
    }
}

@Composable
internal fun ShellPromptsOverlayLayer(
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
