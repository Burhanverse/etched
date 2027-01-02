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
import androidx.lifecycle.repeatOnLifecycle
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
import com.etched.browser.browser.HttpSuggestionTransport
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect

/**
 * Leaf collector for live backdrop frames. Filters each keyed frame against
 * the current content key/region (mismatch = tint-only, never stale) and
 * publishes into [target], so frame-rate updates stay inside backdrop
 * consumers instead of recomposing the route and shell.
 */
@Composable
internal fun MainActivity.BackdropSnapshotBridge(
    target: com.etched.browser.coreui.ShellBackdropSnapshots,
    toolbarPosition: com.etched.browser.browser.ToolbarPosition,
) {
    val livePillBmp by backdropSource.pillBitmap.collectAsStateWithLifecycle()
    val liveFullBmp by backdropSource.fullBitmap.collectAsStateWithLifecycle()
    val backdropKeyNow = backdropContentKey
    val epoch = backdropLifecycleEpoch
    val pillSnapshot = remember(livePillBmp, backdropKeyNow, toolbarPosition, epoch) {
        val frame = livePillBmp
        val r = pillRegionPx()
        if (frame != null &&
            frame.key.content == backdropKeyNow &&
            frame.key.widthPx == r.width && frame.key.heightPx == r.height
        ) {
            frame.bitmap
        } else {
            null
        }
    }
    val overlaySnapshot = remember(liveFullBmp, backdropKeyNow, epoch) {
        val frame = liveFullBmp
        val r = fullRegionPx()
        if (frame != null &&
            frame.key.content == backdropKeyNow &&
            frame.key.widthPx == r.width && frame.key.heightPx == r.height
        ) {
            frame.bitmap
        } else {
            null
        }
    }
    SideEffect {
        target.pillBackdropSnapshot = pillSnapshot
        target.overlaySnapshot = overlaySnapshot
    }
}

/**
 * Root Compose route connecting process-scoped ViewModels to [EtchedBrowserShell].
 * Kept outside `MainActivity` so the Activity focuses on platform lifecycle and intents.
 */
@Composable
internal fun MainActivity.MainBrowserRoute() {
        var unknownSourcesSignalHandled by remember { mutableIntStateOf(0) }
        val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
        val settingsUiState by settingsViewModel.state.collectAsStateWithLifecycle()
        val shellNavUi by shellNavigationViewModel.state.collectAsStateWithLifecycle()
        val downloadsUi by downloadsViewModel.state.collectAsStateWithLifecycle()
        val webAppsUi by webAppsViewModel.state.collectAsStateWithLifecycle()
        val profilesUi by profilesViewModel.state.collectAsStateWithLifecycle()
        val placesUi by placesViewModel.state.collectAsStateWithLifecycle()
        var createdProfileSignalHandled by remember { mutableIntStateOf(0) }
        val createdProfileNonce = profilesUi.createdProfileNonce
        LaunchedEffect(createdProfileNonce) {
            if (createdProfileNonce > createdProfileSignalHandled) {
                createdProfileSignalHandled = createdProfileNonce
                profilesUi.createdProfileId?.let(::switchActiveProfile)
            }
        }
        val placesToast = placesUi.toast
        LaunchedEffect(placesToast?.nonce) {
            val t = placesToast ?: return@LaunchedEffect
            toastController.show(
                message = t.message,
                actionLabel = t.actionLabel,
                kind = t.kind,
                isError = t.isError,
                onAction = if (t.actionLabel != null) {
                    { placesViewModel.onUndoToast(t) }
                } else null,
            )
        }
        val tabs by tabsViewModel.tabs.collectAsStateWithLifecycle()
        val initialSnapshotLoaded by tabManager.initialSnapshotLoaded.collectAsStateWithLifecycle()
        val webAppManifestsMap by tabManager.webAppManifests.collectAsStateWithLifecycle()
        val selectedId by tabsViewModel.selectedTabId.collectAsStateWithLifecycle()
        LaunchedEffect(selectedId) {
            activeScrollY = engine.currentActiveScrollY()
        }
        val runtimeMap by tabsViewModel.runtimeStates.collectAsStateWithLifecycle()
        val closedTabs by tabsViewModel.closedTabs.collectAsStateWithLifecycle()
        val archivedTabs by tabsViewModel.archivedTabs.collectAsStateWithLifecycle()
        val undoTab by tabsViewModel.undoBannerTab.collectAsStateWithLifecycle()
        val extensions by extensionsViewModel.extensions.collectAsStateWithLifecycle()
        val extensionIcons by engine.extensionIcons.collectAsStateWithLifecycle()
        val pendingPrompt by extensionsViewModel.pendingPrompt.collectAsStateWithLifecycle()
        val extensionInstallEvent by extensionsViewModel.installEvents.collectAsStateWithLifecycle()
        val sitePermissions by shieldViewModel.sitePermissions.collectAsStateWithLifecycle()
        val pendingPermPrompt by shieldViewModel.pendingPermissionPrompt.collectAsStateWithLifecycle()
        val blockedRequests by shieldViewModel.blockedRequests.collectAsStateWithLifecycle()
        val permissionRadarLog by shieldViewModel.permissionRadarLog.collectAsStateWithLifecycle()
        val filterConfig by shieldViewModel.filterConfig.collectAsStateWithLifecycle()
        val websiteBlockerState by appContainer.websiteBlockerManager.state.collectAsStateWithLifecycle()
        val privateAllowlistedHosts by shieldViewModel.privateAllowlistedHosts.collectAsStateWithLifecycle()
        val syncingRemoteIds by shieldViewModel.syncingRemoteIds.collectAsStateWithLifecycle()
        val popupTitle by extensionsViewModel.activePopupTitle.collectAsStateWithLifecycle()
        val tabActions by extensionsViewModel.tabActions.collectAsStateWithLifecycle()
        val extensionProcessDisabled by extensionsViewModel.extensionProcessDisabled.collectAsStateWithLifecycle()
        val profileLockState by profileLockController.state.collectAsStateWithLifecycle()
        val isActiveProfileLocked = profileLockState.isLocked(settings.activeProfileId)
        val devToolsTabStates by appContainer.devToolsStore.tabs.collectAsStateWithLifecycle()
        val devToolsPicked by appContainer.devToolsPickedElement.collectAsStateWithLifecycle()
        val splitViewState by splitViewController.state.collectAsStateWithLifecycle()
        val spacesState by spacesStore.state.collectAsStateWithLifecycle()
        LaunchedEffect(extensionProcessDisabled) {
            if (extensionProcessDisabled) {
                toastController.show(
                    message = "Extensions paused",
                    actionLabel = "Restart",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                    onAction = { extensionsViewModel.restartExtensionProcess() },
                )
            }
        }
        val peekState by engine.peekState.collectAsStateWithLifecycle()
        val mediaState by engine.media.state.collectAsStateWithLifecycle()
        val activeWebPrompt by engine.activeWebPrompt.collectAsStateWithLifecycle()
        val isPromptActiveNow = pendingPermPrompt != null ||
            pendingPrompt != null ||
            extensionInstallEvent != null ||
            activeWebPrompt != null ||
            downloadsUi.hasActivePrompt
        androidx.compose.runtime.SideEffect {
            securityPromptActive = isPromptActiveNow
        }
        val activeTabIsPrivate = !isActiveProfileLocked && tabs.firstOrNull { it.id == selectedId }?.isPrivate == true
        LaunchedEffect(activeTabIsPrivate, isActiveProfileLocked, settings.screenshotBlockingEnabled) {
            applyWindowPrivacyFlags(activeTabIsPrivate || isActiveProfileLocked)
        }
        val thumbnailsMap by thumbnailStore.bitmaps.collectAsStateWithLifecycle()
        val blurredThumbsMap by blurredThumbnailCache.bitmaps.collectAsStateWithLifecycle()
        val faviconsMap by faviconStore.icons.collectAsStateWithLifecycle()
        val faviconStates by faviconStore.states.collectAsStateWithLifecycle()
        val privateFaviconStates by faviconStore.privateStates.collectAsStateWithLifecycle()

        LaunchedEffect(
            settings.searchEngineId,
            settings.privateSearchEngineId,
            settings.customSearchUrlTemplate,
            engine.isStarted,
        ) {
            if (engine.isStarted) {
                val normalEngine = settings.resolveSearchEngine(isPrivate = false)
                faviconStore.prefetchSearchEngine(normalEngine)
                val privateEngine = settings.resolveSearchEngine(isPrivate = true)
                if (privateEngine.id != normalEngine.id) {
                    faviconStore.prefetchSearchEngine(privateEngine)
                }
            }
        }

        // Live backdrop frames are collected by a leaf bridge into stable
        // holder state, so a new frame does not recompose this route or the
        // shell — only the glass surfaces that draw the backdrop.
        val bottomBarReports by bottomBarProbeStore.reports.collectAsStateWithLifecycle()
        val backdropSnapshots = androidx.compose.runtime.remember { com.etched.browser.coreui.ShellBackdropSnapshots() }
        BackdropSnapshotBridge(
            target = backdropSnapshots,
            toolbarPosition = settings.toolbarPosition,
        )
        // Epoch key restarts the video tick after a background clear()
        // stopped it while playback state itself never changed.
        LaunchedEffect(mediaState?.isActive, mediaState?.isPlaying, backdropLifecycleEpoch) {
            backdropSource.setVideoPlaying(
                mediaState?.isActive == true && mediaState?.isPlaying == true,
            )
        }

        val currentState = selectedId?.let { runtimeMap[it] } ?: TabRuntimeState(tabId = "init")
        val startupDecision = com.etched.browser.engineapi.StartupStateResolver.resolve(
            tabsLoaded = initialSnapshotLoaded,
            placesLoaded = initialPlacesLoaded,
            splashTimedOut = splashTimedOut,
            selectedTabUrl = selectedId?.let { runtimeMap[it]?.url },
            selectedTabIsPrivate = selectedId?.let { runtimeMap[it]?.isPrivate } == true,
            hasFirstContentfulPaint = currentState.hasFirstContentfulPaint,
            launchKind = startupLaunchKind,
            isRecreation = startupRecreated,
            engineStarted = initialEngineStarted,
            sessionAttached = initialSessionAttached,
            homepageDrawn = initialHomepageDrawn,
        )
        val isBookmarked = remember(placesUi.bookmarks, currentState.url) {
            placesUi.bookmarks.any { it.url == currentState.url }
        }
        // Content identity changed (tab switch, navigation, theme/wallpaper
        // or rotation epoch): exposed snapshots filter to null above
        // (tint-only), controllers invalidate, and fresh captures are
        // requested so the correct blur fades in — never a stale frame.
        LaunchedEffect(
            selectedId, currentState.url, settings.accentIndex,
            settings.useMaterialYou, settings.themeMode,
            settings.matchActiveTabColors, themeRefreshTick, backdropLifecycleEpoch,
        ) {
            backdropContentKey = currentContentKey()
            // Lazy: never create the backdrop pipeline from composition
            // alone; it is created by the first real capture request.
            if (!backdropSourceCreated) return@LaunchedEffect
            pillGlassController.invalidate()
            pillBackdropState = pillGlassController.state
            overlayGlassController.invalidate()
            overlayBackdropState = overlayGlassController.state
            if (currentState.url != "about:blank") {
                schedulePillBackdropCapture(0L)
                backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
            }
        }

        // Keep unified per-tab ThemeColorResolver synced with feature toggles immediately.
        val resolvedThemes by themeColorResolver.resolved.collectAsStateWithLifecycle()
        LaunchedEffect(settings.bottomBarStyle) {
            engine.setBottomBarProbeEnabled(
                settings.bottomBarStyle == com.etched.browser.browser.BottomBarStyle.AUTO,
            )
        }
        LaunchedEffect(settings.statusBarFollowsPage, settings.matchActiveTabColors) {
            themeColorResolver.setFeatureToggles(
                statusBarFollowsPage = settings.statusBarFollowsPage,
                matchActiveTabColors = settings.matchActiveTabColors,
            )
            val tabId = selectedId
            val curUrl = currentState.url
            if (tabId != null && (settings.statusBarFollowsPage || settings.matchActiveTabColors)) {
                val rec = tabs.firstOrNull { it.id == tabId }
                themeColorResolver.ensureTabTracked(tabId, curUrl, rec?.isPrivate == true)
                engine.requestThemeProbe()
                scheduleThemeSettleSampling(tabId, curUrl, includeSeries = false)
            }
        }

        // Tab switch / scheme / fullscreen exit re-evaluation (no polling).
        LaunchedEffect(
            selectedId,
            currentState.isFullscreen,
            themeRefreshTick,
            backdropLifecycleEpoch,
        ) {
            val tabId = selectedId ?: return@LaunchedEffect
            val rec = tabs.firstOrNull { it.id == tabId }
            themeColorResolver.ensureTabTracked(tabId, currentState.url, rec?.isPrivate == true)
            if ((settings.statusBarFollowsPage || settings.matchActiveTabColors) &&
                !currentState.isFullscreen
            ) {
                engine.requestThemeProbe()
                scheduleThemeSettleSampling(tabId, currentState.url, includeSeries = false)
            }
        }

        // Favicon-derived brand accent candidates (off-main).
        LaunchedEffect(faviconStates, privateFaviconStates, tabs) {
            tabs.forEach { tab ->
                val originKey = com.etched.browser.engineapi.FaviconUrlPolicy.originKey(tab.url)
                    ?: return@forEach
                val stateMap = if (tab.isPrivate) privateFaviconStates else faviconStates
                val ready = (stateMap[originKey]
                    ?: faviconStore.get(tab.url, isPrivate = tab.isPrivate))
                    as? com.etched.browser.browser.FaviconLoadState.Ready
                    ?: return@forEach
                val bmp = ready.bitmap
                BgExecutors.io.execute {
                    val candidates = com.etched.browser.browser.FaviconDominantColor.extractSeedCandidates(bmp)
                    if (candidates.isNotEmpty()) {
                        themeColorResolver.onFaviconCandidates(tab.id, tab.isPrivate, candidates)
                    }
                }
            }
        }

        // Scroll-settle re-sampling for sticky/collapsing headers (220ms debounce, zero polling).
        val currentUrlForTheme by androidx.compose.runtime.rememberUpdatedState(currentState.url)
        LaunchedEffect(
            selectedId,
            currentState.isLoading,
            settings.statusBarFollowsPage,
            settings.matchActiveTabColors,
        ) {
            if (!settings.statusBarFollowsPage && !settings.matchActiveTabColors) return@LaunchedEffect
            if (currentState.isLoading) return@LaunchedEffect
            val tabId = selectedId ?: return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow(activeScrollYProvider)
                .collectLatest {
                    val urlNow = currentUrlForTheme
                    if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(urlNow)) {
                        return@collectLatest
                    }
                    kotlinx.coroutines.delay(220)
                    engine.requestThemeProbe()
                    sampleActiveTabTopStrip(tabId, urlNow)
                }
        }

        // "Match active tab colors": generate from the active tab's resolved seed and
        // crossfade (220ms, fade-only when reduce-motion) between palettes; null = system/preset.
        val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
        val effectiveDark = when (settings.themeMode) {
            com.etched.browser.browser.ThemeMode.LIGHT -> false
            com.etched.browser.browser.ThemeMode.DARK,
            com.etched.browser.browser.ThemeMode.BLACK,
            -> true
            com.etched.browser.browser.ThemeMode.SYSTEM -> systemDark
        }
        LaunchedEffect(
            settings.themeMode,
            settings.useMaterialYou,
            settings.accentIndex,
            effectiveDark,
            themeRefreshTick,
        ) {
            engine.setSurfaceCoverColor(resolveStartupSurfaceColorArgb())
            syncPlatformSplashTheme(settings.themeMode)
        }
        val activeResolved = resolvedThemes[selectedId]
        val targetPalette = remember(
            settings.matchActiveTabColors, activeResolved?.accentSeed, effectiveDark,
        ) {
            val seed = if (settings.matchActiveTabColors) activeResolved?.accentSeed else null
            // The resolver owns seed validity (brand-like or neutral-tinted);
            // do not re-gate here, that is what snapped accents back to system.
            if (seed != null) {
                com.etched.browser.coreui.theme.TabThemePalette.generate(seed, effectiveDark)
            } else {
                null
            }
        }
        var displayedPalette by remember {
            mutableStateOf<com.etched.browser.coreui.theme.EtchedRolePalette?>(null)
        }
        val animationsEnabled = com.etched.browser.coreui.theme.rememberAnimationsEnabled()
        LaunchedEffect(targetPalette) {
            val from = displayedPalette
            if (targetPalette == null || from == null || from.isDark != targetPalette.isDark) {
                displayedPalette = targetPalette
            } else if (from != targetPalette) {
                if (!animationsEnabled) {
                    displayedPalette = targetPalette
                } else {
                    val anim = androidx.compose.animation.core.Animatable(0f)
                    anim.animateTo(
                        targetValue = 1f,
                        animationSpec = androidx.compose.animation.core.tween(220),
                    ) {
                        displayedPalette =
                            com.etched.browser.coreui.theme.TabThemePalette.lerp(from, targetPalette, value)
                    }
                    displayedPalette = targetPalette
                }
            }
        }

        val viewportCallbacks = remember { buildViewportCallbacks() }
        val downloadCallbacks = remember { buildDownloadCallbacks() }
        val securityCallbacks = remember { buildSecurityCallbacks() }
        val secondaryEngineContentSlot = remember<@Composable () -> Unit> {
            {
                AndroidView(
                    factory = { ctx -> engine.createSecondaryView(ctx) },
                    onRelease = { view -> engine.releaseSecondaryView(view) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        val navCallbacks = remember(
            currentState,
            isBookmarked,
            thumbnailsMap,
            blurredThumbsMap,
            faviconsMap,
            faviconStates,
            privateFaviconStates,
            resolvedThemes,
            secondaryEngineContentSlot,
        ) {
            buildNavCallbacks(
                currentState = currentState,
                isBookmarked = isBookmarked,
                thumbnailsMap = thumbnailsMap,
                blurredThumbsMap = blurredThumbsMap,
                faviconsMap = faviconsMap,
                faviconStates = faviconStates,
                privateFaviconStates = privateFaviconStates,
                resolvedThemes = resolvedThemes,
                secondaryEngineContentSlot = secondaryEngineContentSlot,
            )
        }
        val mediaAndPromptsCallbacks = remember(currentState.isPrivate, selectedId) {
            buildMediaPromptsCallbacks(
                currentState = currentState,
                selectedId = selectedId,
            )
        }
        val glassDebugLines = remember(
            settings.showDebugOverlay,
            pillBackdropState,
            overlayBackdropState,
        ) {
            if (BuildConfig.DEBUG || settings.showDebugOverlay) {
                listOf(pillGlassController, overlayGlassController).map { ctrl ->
                    val info = ctrl.snapshotInfo()
                    "${info.surfaceName}: ${info.state} cap=${info.capturedAtMs} null=${info.nullCount} rec=${info.recycledCount}"
                }
            } else {
                emptyList()
            }
        }

        val translationUi by translationViewModel.state.collectAsStateWithLifecycle()

        val updaterUi = settingsUiState.updater
        LaunchedEffect(settingsUiState.openUnknownSourcesSettingsSignal) {
            if (settingsUiState.openUnknownSourcesSettingsSignal > 0 &&
                settingsUiState.openUnknownSourcesSettingsSignal != unknownSourcesSignalHandled
            ) {
                unknownSourcesSignalHandled = settingsUiState.openUnknownSourcesSettingsSignal
                runCatching {
                    unknownSourcesLauncher.launch(
                        com.etched.browser.browser.updater.UpdateInstaller.unknownSourcesSettingsIntent(
                            this@MainBrowserRoute,
                        ),
                    )
                }
            }
        }

        LaunchedEffect(settingsUiState.showWhatsNewBanner) {
            if (settingsUiState.showWhatsNewBanner) {
                settingsViewModel.onDismissWhatsNewBanner()
                toastController.show(
                    message = getString(
                        com.etched.browser.coreui.R.string.updater_whats_new_toast,
                        BuildConfig.VERSION_NAME,
                    ),
                    actionLabel = getString(com.etched.browser.coreui.R.string.updater_whats_new_action),
                    onAction = { settingsViewModel.onOpenChangelog() },
                )
            }
        }

        val syncUiState by syncViewModel.uiState.collectAsStateWithLifecycle()
        val syncPendingFolder by syncViewModel.pendingFolder.collectAsStateWithLifecycle()
        var showMozillaSignIn by remember { mutableStateOf(false) }
        var zenSyncLoaded by remember { mutableStateOf(appContainer.zenSyncManagerOrNull != null) }
        LaunchedEffect(Unit) {
            if (!zenSyncLoaded) {
                val configured = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    appContainer.isZenSyncConfigured.also { if (it) appContainer.zenSyncManager }
                }
                if (configured) zenSyncLoaded = true
            }
        }
        val zenRawState by (
            if (zenSyncLoaded) appContainer.zenSyncManager.state
            else remember { MutableStateFlow(com.etched.browser.syncmozilla.ZenSyncState()) }
            ).collectAsStateWithLifecycle()
        val zenSyncUiState = remember(zenRawState, currentState.url, currentState.title, currentState.isPrivate) {
            zenRawState.toZenSyncUiState(
                currentTabUrl = currentState.url,
                currentTabTitle = currentState.title,
                currentTabIsPrivate = currentState.isPrivate,
            )
        }
        val debugOpenSync = remember {
            BuildConfig.DEBUG && !intent?.getStringExtra("debug_sync_ui").isNullOrBlank()
        }
        val shellTabState = remember(
            isActiveProfileLocked,
            tabs,
            selectedId,
            currentState,
            closedTabs,
            archivedTabs,
            undoTab,
            placesUi.bookmarks,
            isBookmarked,
            placesUi.history,
            downloadsUi.downloads,
            placesUi.shortcuts,
            activeScrollYProvider,
            quickSearchTrigger,
            splitViewState,
            spacesState,
            startupDecision.mode,
        ) {
            if (isActiveProfileLocked) {
                ShellTabState(
                    tabs = emptyList(),
                    selectedTabId = null,
                    currentState = TabRuntimeState(tabId = "locked"),
                    closedTabs = emptyList(),
                    archivedTabs = emptyList(),
                    undoTab = null,
                    bookmarks = emptyList(),
                    isBookmarked = false,
                    history = emptyList(),
                    downloads = emptyList(),
                    shortcuts = emptyList(),
                    activeScrollYProvider = { 0 },
                    quickSearchTrigger = 0,
                    splitViewState = com.etched.browser.browser.SplitViewState(),
                    spacesState = com.etched.browser.browser.SpacesUiState(),
                    startupMode = startupDecision.mode,
                )
            } else {
                ShellTabState(
                    tabs = tabs,
                    selectedTabId = selectedId,
                    currentState = currentState,
                    closedTabs = closedTabs,
                    archivedTabs = archivedTabs,
                    undoTab = undoTab,
                    bookmarks = placesUi.bookmarks,
                    isBookmarked = isBookmarked,
                    history = placesUi.history,
                    downloads = if (isActiveProfileLocked) {
                        emptyList()
                    } else {
                        downloadsUi.downloads.filter { it.isPrivate || it.profileId == settings.activeProfileId }
                    },
                    shortcuts = placesUi.shortcuts,
                    activeScrollYProvider = activeScrollYProvider,
                    quickSearchTrigger = quickSearchTrigger,
                    splitViewState = splitViewState,
                    spacesState = spacesState,
                    startupMode = startupDecision.mode,
                )
            }
        }
        val shellSecurityState = remember(
            isActiveProfileLocked,
            extensions,
            pendingPrompt,
            extensionInstallEvent,
            sitePermissions,
            pendingPermPrompt,
            blockedRequests,
            permissionRadarLog,
            filterConfig,
            privateAllowlistedHosts,
            syncingRemoteIds,
            popupTitle,
            extensionIcons,
            tabActions,
            extensionProcessDisabled,
            profileLockState,
            websiteBlockerState,
            devToolsTabStates,
            devToolsPicked,
        ) {
            if (isActiveProfileLocked) {
                ShellSecurityState(
                    extensions = emptyList(),
                    pendingExtensionPrompt = null,
                    activePopupTitle = null,
                    profileLockState = profileLockState,
                )
            } else {
                ShellSecurityState(
                    extensions = extensions,
                    pendingExtensionPrompt = pendingPrompt,
                    extensionInstallEvent = extensionInstallEvent,
                    sitePermissions = sitePermissions,
                    pendingSitePermissionPrompt = pendingPermPrompt,
                    blockedRequests = blockedRequests,
                    permissionRadarLog = permissionRadarLog,
                    filterConfig = filterConfig,
                    privateAllowlistedHosts = privateAllowlistedHosts,
                    syncingRemoteIds = syncingRemoteIds,
                    activePopupTitle = popupTitle,
                    extensionIcons = extensionIcons,
                    tabActions = tabActions,
                    extensionProcessDisabled = extensionProcessDisabled,
                    profileLockState = profileLockState,
                    websiteBlockerState = websiteBlockerState,
                    devToolsState = com.etched.browser.coreui.ShellDevToolsState(
                        tabStates = devToolsTabStates,
                        pickedElementEvent = devToolsPicked,
                    ),
                )
            }
        }
        val pageStatusBarColor = if (settings.statusBarFollowsPage) activeResolved?.statusBarColor else null
        val activeBottomBarReport = selectedId?.let { bottomBarReports[it] }
        val shellVisualState = remember(
            displayedPalette,
            themeRefreshTick,
            pageStatusBarColor,
            startupDecision.showWebColdStartCover,
            backdropSnapshots,
            inAppPipPageSnapshot,
            activeBottomBarReport,
            pillBackdropState,
            overlayBackdropArgb,
            glassDebugLines,
        ) {
            ShellVisualState(
                paletteOverride = displayedPalette,
                themeRefreshKey = themeRefreshTick,
                pageStatusBarColor = pageStatusBarColor,
                showUnpaintedWebCover = startupDecision.showWebColdStartCover,
                backdropSnapshots = backdropSnapshots,
                inAppPipPageSnapshot = inAppPipPageSnapshot,
                bottomBarReport = activeBottomBarReport,
                pillBackdropState = pillBackdropState,
                overlayBackdropArgb = overlayBackdropArgb,
                glassDebugLines = glassDebugLines,
            )
        }
        val extReqForOverlay = shellNavUi.pendingExternalRequest
            ?: shellNavUi.pendingExternalUri?.let { raw ->
                com.etched.browser.coreui.viewmodel.PendingExternalAppRequest(
                    uri = raw,
                    host = "",
                    appLabel = null,
                    tabId = null,
                    isPrivate = false,
                )
            }
        val hasRootDialog = (!isActiveProfileLocked && settings.legacyPrivateLockRemovedNoticePending) ||
            (!isActiveProfileLocked && downloadsUi.pendingApkOpen != null) ||
            (!isActiveProfileLocked && extReqForOverlay != null)
        LaunchedEffect(hasRootDialog, currentState.url) {
            if (hasRootDialog && backdropSourceCreated && currentState.url != "about:blank") {
                backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
            }
        }
        val rootExtraOverlaySlot: (@Composable () -> Unit)? = if (!hasRootDialog) {
            null
        } else {
            {
                if (!isActiveProfileLocked && settings.legacyPrivateLockRemovedNoticePending) {
                    com.etched.browser.coreui.overlays.EtchedDialog(
                        title = "Private tab lock removed",
                        message = "Private tab lock has been replaced with per-profile lock. You can lock any profile (including Default) in Settings → Profiles.",
                        confirmLabel = "OK",
                        dismissLabel = null,
                        onConfirm = {
                            settingsStore.update { it.copy(legacyPrivateLockRemovedNoticePending = false) }
                        },
                        onDismiss = {
                            settingsStore.update { it.copy(legacyPrivateLockRemovedNoticePending = false) }
                        },
                    )
                }

                if (!isActiveProfileLocked) downloadsUi.pendingApkOpen?.let { pending ->
                    val apkItem = pending.item
                    val apkUri = Uri.parse(pending.contentUri)
                    com.etched.browser.coreui.overlays.EtchedDialog(
                        title = "Install app from download?",
                        message = "\"${apkItem.filename}\" is an Android package (APK). Only install apps from sources you trust.",
                        confirmLabel = "Continue",
                        dismissLabel = "Cancel",
                        onConfirm = {
                            downloadsViewModel.dismissApkOpen()
                            launchDownloadOpenIntent(apkUri, "application/vnd.android.package-archive")
                        },
                        onDismiss = { downloadsViewModel.dismissApkOpen() },
                    )
                }
                if (!isActiveProfileLocked && extReqForOverlay != null) {
                    val hostSubtitle = extReqForOverlay.host.takeIf { it.isNotBlank() }
                        ?: extReqForOverlay.fallbackUrl?.let { com.etched.browser.engineapi.UrlParser.displayHost(it) }
                            ?.takeIf { it.isNotBlank() }
                    com.etched.browser.coreui.overlays.AppLinkPromptSheet(
                        appName = extReqForOverlay.appLabel,
                        appIcon = extReqForOverlay.appIcon,
                        hostSubtitle = hostSubtitle,
                        rememberHost = extReqForOverlay.host.takeIf { !extReqForOverlay.isPrivate && it.isNotBlank() },
                        isPrivate = extReqForOverlay.isPrivate,
                        onConfirm = { rememberChoice ->
                            shellNavigationViewModel.dismissPendingExternalUri()
                            if (rememberChoice && !extReqForOverlay.isPrivate && extReqForOverlay.host.isNotBlank()) {
                                appLinkHandler.rememberChoice(
                                    tabId = extReqForOverlay.tabId,
                                    isPrivate = extReqForOverlay.isPrivate,
                                    host = extReqForOverlay.host,
                                    choice = com.etched.browser.engineapi.AppLinkSiteChoice.ALWAYS_OPEN,
                                )
                            }
                            val launched = appLinkHandler.launchRequest(extReqForOverlay)
                            if (!launched) {
                                val fb = extReqForOverlay.fallbackUrl
                                val tabId = extReqForOverlay.tabId
                                if (fb != null && !tabId.isNullOrBlank()) {
                                    appLinkHandler.allowOnceInBrowser(tabId, fb)
                                    tabManager.loadInTab(tabId, fb)
                                } else if (!extReqForOverlay.isHttpAppLink) {
                                    toastController.show(
                                        message = "No app available to open this link",
                                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                                        isError = true,
                                    )
                                }
                            }
                        },
                        onDismiss = { rememberChoice ->
                            shellNavigationViewModel.dismissPendingExternalUri()
                            if (rememberChoice && !extReqForOverlay.isPrivate && extReqForOverlay.host.isNotBlank()) {
                                appLinkHandler.rememberChoice(
                                    tabId = extReqForOverlay.tabId,
                                    isPrivate = extReqForOverlay.isPrivate,
                                    host = extReqForOverlay.host,
                                    choice = com.etched.browser.engineapi.AppLinkSiteChoice.STAY_IN_BROWSER,
                                )
                            }
                            val fb = extReqForOverlay.fallbackUrl
                            val tabId = extReqForOverlay.tabId
                            if (fb != null && !tabId.isNullOrBlank()) {
                                appLinkHandler.allowOnceInBrowser(tabId, fb)
                                tabManager.loadInTab(tabId, fb)
                            }
                        },
                    )
                }
            }
        }
        val shellMediaAndPromptsState = remember(
            mediaState,
            shellNavUi.castRoutes,
            videoOnlyPresentation,
            inAppPipActive,
            pipRestorationCoverActive,
            shellNavUi.activeLinkPeek,
            peekState,
            downloadsUi.pendingConfirm,
            downloadsUi.duplicatePrompt,
            downloadsUi.openDownloadsNonce,
            shellNavUi.openFindNonce,
            activeWebPrompt,
            hasRootDialog,
            extReqForOverlay,
            downloadsUi.pendingApkOpen,
            settings.legacyPrivateLockRemovedNoticePending,
        ) {
            ShellMediaAndPromptsState(
                mediaState = mediaState,
                castRoutes = shellNavUi.castRoutes,
                isInPipMode = videoOnlyPresentation,
                isInAppPip = inAppPipActive,
                isRestorationCoverVisible = pipRestorationCoverActive,
                activeLinkPeek = shellNavUi.activeLinkPeek,
                peekState = peekState,
                pendingDownloadConfirm = downloadsUi.pendingConfirm,
                duplicateDownloadPrompt = downloadsUi.duplicatePrompt,
                openDownloadsNonce = downloadsUi.openDownloadsNonce,
                openFindNonce = shellNavUi.openFindNonce,
                activeWebPrompt = activeWebPrompt,
                extraOverlaySlot = rootExtraOverlaySlot,
            )
        }
        var foldableState by remember { mutableStateOf(com.etched.browser.browser.FoldableState()) }
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        LaunchedEffect(this@MainBrowserRoute, lifecycleOwner) {
            val tracker = androidx.window.layout.WindowInfoTracker.getOrCreate(this@MainBrowserRoute)
            lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                tracker.windowLayoutInfo(this@MainBrowserRoute).collect { info ->
                    val feature = info.displayFeatures
                        .filterIsInstance<androidx.window.layout.FoldingFeature>()
                        .firstOrNull()
                    val density = resources.displayMetrics.density.coerceAtLeast(1f)
                    foldableState = if (feature == null) {
                        com.etched.browser.browser.FoldableState()
                    } else {
                        val isVertical = feature.orientation == androidx.window.layout.FoldingFeature.Orientation.VERTICAL
                        val posture = com.etched.browser.browser.FoldableLayoutRules.resolvePosture(
                            isHalfOpened = feature.state == androidx.window.layout.FoldingFeature.State.HALF_OPENED,
                            isFlat = feature.state == androidx.window.layout.FoldingFeature.State.FLAT,
                            isVerticalHinge = isVertical,
                        )
                        val b = feature.bounds
                        com.etched.browser.browser.FoldableState(
                            posture = posture,
                            hinge = com.etched.browser.browser.HingeBoundsDp(
                                left = (b.left / density).toInt(),
                                top = (b.top / density).toInt(),
                                right = (b.right / density).toInt(),
                                bottom = (b.bottom / density).toInt(),
                                isVertical = isVertical,
                                isSeparating = feature.isSeparating,
                            ),
                        )
                    }
                }
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(
            com.etched.browser.coreui.theme.LocalEtchedFoldableState provides foldableState,
        ) {
        EtchedBrowserShell(
            settings = settings,
            tabState = shellTabState,
            securityState = shellSecurityState,
            visualState = shellVisualState,
            mediaAndPromptsState = shellMediaAndPromptsState,
            navCallbacks = navCallbacks,
            viewportCallbacks = viewportCallbacks,
            downloadCallbacks = downloadCallbacks,
            securityCallbacks = securityCallbacks,
            mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
            syncState = syncUiState,
            syncCallbacks = remember(
                syncPendingFolder.inspect,
                zenSyncUiState,
                showMozillaSignIn,
                settings.glassEnabled,
            ) {
                buildSyncCallbacks(
                    pendingFolderInspect = syncPendingFolder.inspect,
                    zenSyncState = zenSyncUiState,
                    zenSyncCallbacks = buildZenSyncCallbacks(
                        onOpenSignIn = {
                            zenSyncLoaded = true
                            showMozillaSignIn = true
                        },
                    ),
                    zenSignInOverlaySlot = if (showMozillaSignIn) {
                        {
                            MozillaSignInScreen(
                                glassEnabled = settings.glassEnabled,
                                onFinishLogin = { login ->
                                    zenSyncLoaded = true
                                    appContainer.zenSyncManager.completeSignIn(login).also { err ->
                                        if (err == null) showMozillaSignIn = false
                                    }
                                },
                                onCancel = { showMozillaSignIn = false },
                            )
                        }
                    } else {
                        null
                    },
                )
            },
            profilesState = remember(
                profilesUi.profiles,
                settings.activeProfileId,
                settings.singleProfileMode,
                settings.lockedProfileIds,
            ) {
                com.etched.browser.coreui.screens.ShellProfilesState(
                    profiles = profilesUi.profiles,
                    activeProfileId = settings.activeProfileId,
                    singleProfileMode = settings.singleProfileMode,
                    lockedProfileIds = settings.lockedProfileIds,
                )
            },
            profilesCallbacks = remember { buildProfilesCallbacks() },
            webAppsState = remember(
                isActiveProfileLocked,
                settings.activeProfileId,
                selectedId,
                webAppManifestsMap,
                webAppsUi.installedApps,
                webAppIconsState,
                pendingHomeShortcutState,
                currentState.url,
                currentState.isPrivate,
            ) {
                if (isActiveProfileLocked) {
                    return@remember com.etched.browser.coreui.screens.ShellWebAppsState()
                }
                val activeProfileId = settings.activeProfileId
                val curManifest = selectedId?.let { webAppManifestsMap[it] }
                    ?.takeIf { !currentState.isPrivate }
                val curInstalled = if (curManifest != null) {
                    webAppsUi.installedApps.firstOrNull {
                        it.profileId == activeProfileId && it.startUrl == curManifest.startUrl
                    }
                } else {
                    val curUrl = currentState.url
                    if (curUrl.startsWith("http", ignoreCase = true) && !currentState.isPrivate) {
                        webAppsUi.installedApps.firstOrNull {
                            it.profileId == activeProfileId &&
                                com.etched.browser.browser.WebAppManifestValidator.isInScope(curUrl, it)
                        }
                    } else {
                        null
                    }
                }
                com.etched.browser.coreui.screens.ShellWebAppsState(
                    installedApps = webAppsUi.installedApps,
                    appIcons = webAppIconsState,
                    currentTabManifest = curManifest,
                    currentTabInstalledApp = curInstalled,
                    pendingShortcut = pendingHomeShortcutState,
                )
            },
            webAppsCallbacks = remember(profilesUi.profiles, webAppManifestsMap) {
                buildWebAppsCallbacks(
                    profiles = profilesUi.profiles,
                    webAppManifestsMap = webAppManifestsMap,
                )
            },
            aboutInfo = remember {
                EtchedAboutInfo(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    buildType = BuildConfig.BUILD_TYPE,
                    commitHash = BuildConfig.GIT_COMMIT,
                    geckoViewVersion = BuildConfig.GECKO_VERSION,
                    firefoxCompatVersion = BuildConfig.GECKO_VERSION.substringBefore('.'),
                    extensionsApiStatus = "Enabled (GeckoView WebExtensions)",
                )
            },
            toastController = toastController,
            translationState = translationUi,
            translationCallbacks = remember(translationViewModel) { translationViewModel.translationCallbacks() },
            updaterState = updaterUi,
            updaterCallbacks = remember(settingsViewModel) { settingsViewModel.updaterCallbacks() },
            peekContentSlot = remember<@Composable () -> Unit> {
                {
                    AndroidView(
                        factory = { ctx -> engine.createPeekView(ctx) },
                        onRelease = { view -> engine.releasePeekView(view) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            popupContentSlot = remember<@Composable () -> Unit> {
                {
                    AndroidView(
                        factory = { ctx -> engine.createPopupView(ctx) },
                        onRelease = { view -> engine.releasePopupView(view) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            engineContentSlot = remember<@Composable () -> Unit>(isActiveProfileLocked) {
                {
                    if (!isActiveProfileLocked) {
                        AndroidView(
                            factory = { ctx -> engine.createMainView(ctx) },
                            onRelease = { view -> engine.releaseMainView(view) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            },
            initialOverlay = if (debugOpenSync) {
                com.etched.browser.coreui.EtchedOverlay.SETTINGS
            } else {
                null
            },
            initialSettingsPage = if (debugOpenSync) {
                com.etched.browser.coreui.screens.SettingsDestination.SYNC
            } else {
                com.etched.browser.coreui.screens.SettingsDestination.MAIN
            },
        )
        }
}
