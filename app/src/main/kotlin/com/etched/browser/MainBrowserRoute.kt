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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

import androidx.compose.runtime.Composable

/**
 * Root Compose route connecting process-scoped ViewModels to [EtchedBrowserShell].
 * Kept outside `MainActivity` so the Activity focuses on platform lifecycle and intents.
 */
@Composable
internal fun MainActivity.MainBrowserRoute() {
        var unknownSourcesSignalHandled by remember { mutableIntStateOf(0) }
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
        val settings = settingsUiState.settings
        val tabs by tabsViewModel.tabs.collectAsStateWithLifecycle()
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
        val syncingRemoteIds by shieldViewModel.syncingRemoteIds.collectAsStateWithLifecycle()
        val popupTitle by extensionsViewModel.activePopupTitle.collectAsStateWithLifecycle()
        val tabActions by extensionsViewModel.tabActions.collectAsStateWithLifecycle()
        val extensionProcessDisabled by extensionsViewModel.extensionProcessDisabled.collectAsStateWithLifecycle()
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
        val peekState by engine.peekState.collectAsState()
        val mediaState by engine.media.state.collectAsState()
        val activeWebPrompt by engine.activeWebPrompt.collectAsState()
        val isPromptActiveNow = pendingPermPrompt != null ||
            pendingPrompt != null ||
            extensionInstallEvent != null ||
            activeWebPrompt != null ||
            downloadsUi.hasActivePrompt
        androidx.compose.runtime.SideEffect {
            securityPromptActive = isPromptActiveNow
        }
        val activeTabIsPrivate = tabs.firstOrNull { it.id == selectedId }?.isPrivate == true
        LaunchedEffect(activeTabIsPrivate) {
            if (activeTabIsPrivate) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        val thumbnailsMap by thumbnailStore.bitmaps.collectAsState()
        val blurredThumbsMap by blurredThumbnailCache.bitmaps.collectAsState()
        val faviconsMap by faviconStore.icons.collectAsState()
        val faviconStates by faviconStore.states.collectAsState()
        val privateFaviconStates by faviconStore.privateStates.collectAsState()

        LaunchedEffect(settings.searchEngineId, settings.customSearchUrlTemplate, engine.isStarted) {
            if (engine.isStarted) {
                val activeEngine = com.etched.browser.engineapi.SearchEngine.resolve(
                    settings.searchEngineId,
                    settings.customSearchName,
                    settings.customSearchUrlTemplate,
                    settings.customSuggestUrlTemplate,
                )
                faviconStore.prefetchSearchEngine(activeEngine)
            }
        }

        // Live backdrop frames from the shared source feed the existing
        // snapshot slots consumed by GlassSurface (pill + overlays).
        val bottomBarReports by bottomBarProbeStore.reports.collectAsState()
        val livePillBmp by backdropSource.pillBitmap.collectAsState()
        val liveFullBmp by backdropSource.fullBitmap.collectAsState()
        val backdropKeyNow = backdropContentKey
        LaunchedEffect(livePillBmp, backdropKeyNow) {
            val frame = livePillBmp
            val r = pillRegionPx()
            pillBackdropSnapshot = if (frame != null &&
                frame.key.content == backdropKeyNow &&
                frame.key.widthPx == r.width && frame.key.heightPx == r.height
            ) {
                frame.bitmap
            } else {
                null
            }
        }
        LaunchedEffect(liveFullBmp, backdropKeyNow) {
            val frame = liveFullBmp
            val r = fullRegionPx()
            overlaySnapshot = if (frame != null &&
                frame.key.content == backdropKeyNow &&
                frame.key.widthPx == r.width && frame.key.heightPx == r.height
            ) {
                frame.bitmap
            } else {
                null
            }
        }
        LaunchedEffect(mediaState?.isActive, mediaState?.isPlaying) {
            backdropSource.setVideoPlaying(
                mediaState?.isActive == true && mediaState?.isPlaying == true,
            )
        }

        val currentState = selectedId?.let { runtimeMap[it] } ?: TabRuntimeState(tabId = "init")
        val isBookmarked = placesUi.bookmarks.any { it.url == currentState.url }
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
        val resolvedThemes by themeColorResolver.resolved.collectAsState()
        LaunchedEffect(settings.bottomBarStyle) {
            engine.setBottomBarProbeEnabled(
                settings.bottomBarStyle != com.etched.browser.browser.BottomBarStyle.FLOATING,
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
        LaunchedEffect(
            selectedId,
            activeScrollY,
            currentState.isLoading,
            settings.statusBarFollowsPage,
            settings.matchActiveTabColors,
        ) {
            if (!settings.statusBarFollowsPage && !settings.matchActiveTabColors) return@LaunchedEffect
            if (currentState.isLoading) return@LaunchedEffect
            val tabId = selectedId ?: return@LaunchedEffect
            if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(currentState.url)) {
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(220)
            engine.requestThemeProbe()
            sampleActiveTabTopStrip(tabId, currentState.url)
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
        val navCallbacks = buildNavCallbacks(
            currentState = currentState,
            isBookmarked = isBookmarked,
            thumbnailsMap = thumbnailsMap,
            blurredThumbsMap = blurredThumbsMap,
            faviconsMap = faviconsMap,
            faviconStates = faviconStates,
            privateFaviconStates = privateFaviconStates,
            resolvedThemes = resolvedThemes,
        )
        val mediaAndPromptsCallbacks = buildMediaPromptsCallbacks(
            currentState = currentState,
            selectedId = selectedId,
        )
        val glassDebugLines = if (BuildConfig.DEBUG || settings.showDebugOverlay) {
            val now = System.currentTimeMillis()
            listOf(pillGlassController, overlayGlassController).map { ctrl ->
                val info = ctrl.snapshotInfo()
                val ageMs = if (info.capturedAtMs > 0L) now - info.capturedAtMs else -1L
                "${info.surfaceName}: ${info.state} age=${ageMs}ms null=${info.nullCount} rec=${info.recycledCount}"
            }
        } else {
            emptyList()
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
        val debugOpenSync = remember {
            BuildConfig.DEBUG && !intent?.getStringExtra("debug_sync_ui").isNullOrBlank()
        }
        EtchedBrowserShell(
            settings = settings,
            tabState = ShellTabState(
                tabs = tabs,
                selectedTabId = selectedId,
                currentState = currentState,
                closedTabs = closedTabs,
                archivedTabs = archivedTabs,
                undoTab = undoTab,
                bookmarks = placesUi.bookmarks,
                isBookmarked = isBookmarked,
                history = placesUi.history,
                downloads = downloadsUi.downloads,
                shortcuts = placesUi.shortcuts,
                activeScrollY = activeScrollY,
            ),
            securityState = ShellSecurityState(
                extensions = extensions,
                pendingExtensionPrompt = pendingPrompt,
                extensionInstallEvent = extensionInstallEvent,
                sitePermissions = sitePermissions,
                pendingSitePermissionPrompt = pendingPermPrompt,
                blockedRequests = blockedRequests,
                permissionRadarLog = permissionRadarLog,
                filterConfig = filterConfig,
                syncingRemoteIds = syncingRemoteIds,
                activePopupTitle = popupTitle,
                extensionIcons = extensionIcons,
                tabActions = tabActions,
                extensionProcessDisabled = extensionProcessDisabled,
            ),
            visualState = ShellVisualState(
                paletteOverride = displayedPalette,
                themeRefreshKey = themeRefreshTick,
                pageStatusBarColor = if (settings.statusBarFollowsPage) activeResolved?.statusBarColor else null,
                overlaySnapshot = overlaySnapshot,
                inAppPipPageSnapshot = inAppPipPageSnapshot,
                pillBackdropSnapshot = pillBackdropSnapshot,
                bottomBarReport = selectedId?.let { bottomBarReports[it] },
                pillBackdropState = pillBackdropState,
                overlayBackdropArgb = overlayBackdropArgb,
                glassDebugLines = glassDebugLines,
            ),
            mediaAndPromptsState = ShellMediaAndPromptsState(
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
            ),
            navCallbacks = navCallbacks,
            viewportCallbacks = viewportCallbacks,
            downloadCallbacks = downloadCallbacks,
            securityCallbacks = securityCallbacks,
            mediaAndPromptsCallbacks = mediaAndPromptsCallbacks,
            syncState = syncUiState,
            syncCallbacks = com.etched.browser.coreui.screens.ShellSyncCallbacks(
                onSetBackendKind = { kind ->
                    syncViewModel.setBackendKind(kind)
                },
                onPickFolder = { syncFolderLauncher.launch(null) },
                onTestWebDav = { rawUrl, user, pass, cb ->
                    BgExecutors.io.execute {
                        val normalized = com.etched.browser.synconline.WebDavUrlRules.normalizeBaseUrl(rawUrl)
                        if (normalized == null) {
                            runOnUiThread {
                                cb(
                                    com.etched.browser.coreui.screens.SyncWebDavTestUiResult(
                                        ok = false,
                                        message = "Enter a valid https:// WebDAV URL without embedded credentials or query parameters.",
                                    ),
                                )
                            }
                            return@execute
                        }
                        val cfg = com.etched.browser.synconline.WebDavConfig(normalized, user.trim(), pass)
                        val res = try {
                            com.etched.browser.synconline.WebDavSyncBackend(cfg).use { it.testConnection() }
                        } catch (e: Exception) {
                            com.etched.browser.synconline.WebDavTestResult(
                                ok = false,
                                message = e.message ?: "Could not connect to WebDAV server.",
                            )
                        }
                        if (res.ok) {
                            pendingWebDavConfig = cfg
                        }
                        runOnUiThread {
                            cb(
                                com.etched.browser.coreui.screens.SyncWebDavTestUiResult(
                                    ok = res.ok,
                                    hasExistingVault = res.hasExistingVault,
                                    message = res.message,
                                ),
                            )
                        }
                    }
                },
                onCompleteWebDavSetup = { pass, cb ->
                    val cfg = pendingWebDavConfig
                    if (cfg == null) {
                        cb("Test your WebDAV connection first.")
                    } else {
                        syncManager.completeOnlineSetup(pass) { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    val linked = syncManager.uiState.value.backendState(
                                        com.etched.browser.browser.sync.SyncBackendKind.WEBDAV,
                                    ).enabled
                                    if (linked) {
                                        webDavCredentialStore.save(cfg)
                                        pendingWebDavConfig = null
                                    }
                                    cb(null)
                                } else {
                                    cb(res.exceptionOrNull()?.message ?: "WebDAV setup failed.")
                                }
                            }
                        }
                    }
                },
                onAttachWebDav = { cb ->
                    val cfg = pendingWebDavConfig
                    if (cfg == null) {
                        cb("Test your WebDAV connection first.")
                    } else {
                        syncManager.attachAdditionalBackend(
                            com.etched.browser.browser.sync.SyncBackendKind.WEBDAV,
                        ) { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    val openedPrompt = res.getOrDefault(false)
                                    if (!openedPrompt) {
                                        webDavCredentialStore.save(cfg)
                                        pendingWebDavConfig = null
                                    }
                                    cb(null)
                                } else {
                                    cb(res.exceptionOrNull()?.message ?: "Could not link WebDAV.")
                                }
                            }
                        }
                    }
                },
                onCompleteSetup = { pass, cb ->
                    val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
                    if (uri == null) {
                        cb("Pick a sync folder first.")
                    } else {
                        syncManager.completeSetup(uri, pass) { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    syncViewModel.clearPendingFolder()
                                    cb(null)
                                } else {
                                    cb(res.exceptionOrNull()?.message ?: "Setup failed.")
                                }
                            }
                        }
                    }
                },
                onAttachFolder = { cb ->
                    val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
                    if (uri == null) {
                        cb("Pick a sync folder first.")
                    } else {
                        syncManager.attachAdditionalBackend(
                            com.etched.browser.browser.sync.SyncBackendKind.FOLDER,
                            treeUri = uri,
                        ) { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    val openedPrompt = res.getOrDefault(false)
                                    if (!openedPrompt) {
                                        syncViewModel.clearPendingFolder()
                                    }
                                    cb(null)
                                } else {
                                    cb(res.exceptionOrNull()?.message ?: "Could not link folder.")
                                }
                            }
                        }
                    }
                },
                onUnlockPassphrase = { pass, cb ->
                    syncViewModel.unlockWithPassphrase(pass) { res ->
                        runOnUiThread { cb(res.exceptionOrNull()?.message) }
                    }
                },
                onUnlockDifferentVault = { pass, cb ->
                    syncViewModel.unlockDifferentVault(pass) { res ->
                        runOnUiThread { cb(res.exceptionOrNull()?.message) }
                    }
                },
                onConfirmMergeDifferentVault = { cb ->
                    syncViewModel.confirmMergeDifferentVault { res ->
                        runOnUiThread {
                            if (res.isSuccess) {
                                syncViewModel.clearPendingFolder()
                                pendingWebDavConfig = null
                            }
                            cb(res.exceptionOrNull()?.message)
                        }
                    }
                },
                onCancelDifferentVault = {
                    pendingWebDavConfig = null
                    syncViewModel.cancelDifferentVault()
                },
                onConfirmRestoreDevice = { selectedId, cb ->
                    syncManager.confirmRestoreDevice(selectedId) { res ->
                        runOnUiThread {
                            if (res.isSuccess) {
                                pendingWebDavConfig?.let { cfg ->
                                    if (syncViewModel.uiState.value.backendState(
                                            com.etched.browser.browser.sync.SyncBackendKind.WEBDAV,
                                        ).enabled
                                    ) {
                                        webDavCredentialStore.save(cfg)
                                        pendingWebDavConfig = null
                                    }
                                }
                                syncViewModel.clearPendingFolder()
                            }
                            cb(res.exceptionOrNull()?.message)
                        }
                    }
                },
                onCancelRestoreJoin = {
                    pendingWebDavConfig = null
                    syncViewModel.cancelRestoreJoin()
                },
                onPreviewFolderRestore = { pass, cb ->
                    val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
                    if (uri == null) {
                        cb("Pick a sync folder first.")
                    } else {
                        syncManager.previewExistingVaultForRestore(
                            kind = com.etched.browser.browser.sync.SyncBackendKind.FOLDER,
                            treeUri = uri,
                            passphrase = pass,
                        ) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    }
                },
                onPreviewWebDavRestore = { pass, cb ->
                    val cfg = pendingWebDavConfig
                    if (cfg == null) {
                        cb("Test your WebDAV connection first.")
                    } else {
                        syncManager.previewExistingVaultForRestore(
                            kind = com.etched.browser.browser.sync.SyncBackendKind.WEBDAV,
                            treeUri = null,
                            passphrase = pass,
                        ) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    }
                },
                onInstallRestoredExtensions = { list ->
                    syncManager.clearExtensionRestorePrompt()
                    val validUrls = list.mapNotNull {
                        com.etched.browser.browser.sync.SyncAmoPolicy.deriveAmoInstallUrl(it.amoListingUrl)
                    }
                    if (validUrls.isNotEmpty()) {
                        fun installNext(idx: Int) {
                            if (idx >= validUrls.size) return
                            engine.extensions.installFromUrl(validUrls[idx]) {
                                runOnUiThread { installNext(idx + 1) }
                            }
                        }
                        installNext(0)
                    }
                },
                onDismissExtensionRestore = { syncManager.clearExtensionRestorePrompt() },
                onPinRestoredShortcut = { wa ->
                    val rec = wa.toRecord()
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    val icon = com.etched.browser.browser.WebAppIconFetcher.loadSavedIcon(
                        com.etched.browser.browser.WebAppIconFetcher.iconFile(filesDir, rec.id).absolutePath,
                    ) ?: com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                        raw = null,
                        label = rec.shortName.ifBlank { rec.name },
                        backgroundColorArgb = rec.backgroundColorArgb ?: rec.themeColorArgb,
                        isMaskable = false,
                        canvasSizePx = canvasPx,
                    )
                    val ok = com.etched.browser.browser.WebAppShortcuts.pinWebAppShortcut(
                        context = applicationContext,
                        app = rec,
                        iconBitmap = icon,
                        trampolineActivityClass = MainActivity::class.java,
                    )
                    toastController.show(
                        if (ok) "Confirm pin for ${rec.name}" else "Could not request shortcut pin",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                    )
                },
                onDismissShortcutRestore = { syncViewModel.clearShortcutRestorePrompt() },
                onClearRestoreSummary = { syncViewModel.clearRestoreSummary() },
                onClearNotice = { syncViewModel.clearNoticeMessage() },
                onRemoveDevice = { devId, cb ->
                    syncViewModel.removeDevice(devId) { res ->
                        runOnUiThread { cb(res.exceptionOrNull()?.message) }
                    }
                },
                onDisconnectBackend = { kind, deleteRemote, cb ->
                    syncViewModel.disconnectBackend(kind, deleteRemote) { res ->
                        runOnUiThread {
                            if (kind != com.etched.browser.browser.sync.SyncBackendKind.FOLDER) {
                                pendingWebDavConfig = null
                            }
                            cb(res.exceptionOrNull()?.message)
                        }
                    }
                },
                onChangePassphrase = { oldP, newP, cb ->
                    syncViewModel.changePassphrase(oldP, newP) { res ->
                        runOnUiThread { cb(res.exceptionOrNull()?.message) }
                    }
                },
                onSyncNow = { syncViewModel.syncNow() },
                onSetToggle = { k, v -> syncViewModel.setToggle(k, v) },
                onSetDeviceName = { name -> syncViewModel.setDeviceName(name) },
                onSendTabToDevice = { devId ->
                    val st = tabManager.currentState()
                    val isDefaultProfile = settingsStore.state.value.activeProfileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
                    if (!isDefaultProfile) {
                        toastController.show(
                            "Send to device is available only in the Default profile",
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                        )
                    } else if (st != null && !st.isPrivate) {
                        syncViewModel.sendTabToDevice(devId, st.url, st.title)
                        toastController.show("Sent to device", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                    }
                },
                onConsumeIncomingTab = { id -> syncViewModel.consumeIncomingTab(id) },
                onDismissIncomingTab = { id -> syncViewModel.dismissIncomingTab(id) },
                onTurnOff = { deleteRemote, cb ->
                    syncViewModel.turnOff(deleteRemote) { res ->
                        runOnUiThread {
                            cb(res.exceptionOrNull()?.message)
                        }
                    }
                },
                pendingFolderInspect = syncPendingFolder.inspect,
                onClearPendingFolder = {
                    syncViewModel.clearPendingFolder()
                },
            ),
            profilesState = com.etched.browser.coreui.screens.ShellProfilesState(
                profiles = profilesUi.profiles,
                activeProfileId = settings.activeProfileId,
                singleProfileMode = settings.singleProfileMode,
            ),
            profilesCallbacks = com.etched.browser.coreui.screens.ShellProfilesCallbacks(
                onSwitchProfile = { profileId ->
                    switchActiveProfile(profileId)
                },
                onCreateProfile = { name, colorIdx, icon, emoji ->
                    profilesViewModel.onCreateProfile(name, colorIdx, icon, emoji)
                },
                onRenameProfile = { profileId, name, colorIdx, icon, emoji ->
                    profilesViewModel.onRenameProfile(profileId, name, colorIdx, icon, emoji)
                },
                onDeleteProfile = { profileId ->
                    if (profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return@ShellProfilesCallbacks
                    val targetCtx = profilesViewModel.getActiveProfileContextId(profileId)
                    tabManager.purgeProfileTabs(profileId)
                    engine.storage.clearForContext(targetCtx)
                    engine.sitePermissions.clearContext(targetCtx)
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
                },
                onSetSingleProfileMode = { enabled ->
                    profilesViewModel.onSetSingleProfileMode(enabled)
                },
            ),
            webAppsState = run {
                val activeProfileId = settings.activeProfileId
                val curManifest = selectedId?.let { webAppManifestsMap[it] }
                    ?.takeIf { !(tabManager.currentState()?.isPrivate ?: false) }
                val curInstalled = if (curManifest != null) {
                    webAppsViewModel.state.value.installedApps.firstOrNull {
                        it.profileId == activeProfileId && it.startUrl == curManifest.startUrl
                    }
                } else {
                    val curUrl = tabManager.currentState()?.url.orEmpty()
                    if (curUrl.startsWith("http", ignoreCase = true) && !(tabManager.currentState()?.isPrivate ?: false)) {
                        webAppsViewModel.state.value.installedApps.firstOrNull {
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
            webAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(
                onRequestAddToHome = {
                    val st = tabManager.currentState() ?: return@ShellWebAppsCallbacks
                    if (st.isPrivate || !st.url.startsWith("http", ignoreCase = true)) return@ShellWebAppsCallbacks
                    val activeProfile = profilesUi.profiles.firstOrNull { it.id == activeProfileIdNow() }
                        ?: profilesUi.profiles.first()
                    val tabManifest = webAppManifestsMap[st.tabId]?.takeIf { it.isInstallable }
                    val targetStartUrl = tabManifest?.startUrl ?: st.url
                    val origin = tabManifest?.origin ?: runCatching {
                        com.etched.browser.browser.WebAppManifestValidator.originOf(java.net.URI(st.url))
                    }.getOrNull().orEmpty()
                    val existing = webAppsViewModel.state.value.installedApps.firstOrNull {
                        it.profileId == activeProfile.id && (it.startUrl == targetStartUrl || it.startUrl == st.url)
                    } ?: if (tabManifest != null) {
                        webAppsViewModel.state.value.installedApps.firstOrNull {
                            it.profileId == activeProfile.id &&
                                !it.isSiteShortcut &&
                                com.etched.browser.browser.WebAppManifestValidator.isInScope(st.url, it)
                        }
                    } else {
                        null
                    }
                    val defaultDomain = com.etched.browser.browser.SiteShortcutDomainPolicy.defaultDomainFor(targetStartUrl)
                    val initialName = (existing?.name
                        ?: tabManifest?.shortName?.ifBlank { tabManifest.name }
                        ?: st.title.ifBlank { defaultDomain })
                        .ifBlank { "Shortcut" }
                        .take(64)
                    val pageCandidates = tabManager.pageIconCandidates(st.tabId)
                    val ua = engine.currentUserAgent().orEmpty()
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    val profilesSnapshot = profilesUi.profiles
                    BgExecutors.io.execute {
                        val requireHttps = targetStartUrl.startsWith("https://", ignoreCase = true)
                        val discovered = if (pageCandidates.isEmpty() && tabManifest == null) {
                            com.etched.browser.browser.WebAppIconFetcher.discoverIconsFromPage(targetStartUrl, requireHttps, ua)
                        } else {
                            null
                        }
                        val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                            candidates = tabManifest?.icons ?: discovered?.manifestIcons.orEmpty(),
                            requireHttps = requireHttps,
                            userAgent = ua,
                            pageCandidates = pageCandidates.ifEmpty { discovered?.pageCandidates.orEmpty() },
                            pageUrl = st.url,
                        )
                        val rawBmp = fetched?.first
                        val maskable = fetched?.second ?: false
                        val bgArgb = existing?.backgroundColorArgb
                            ?: tabManifest?.backgroundColorArgb
                            ?: tabManifest?.themeColorArgb
                            ?: discovered?.backgroundColorArgb
                        val preview = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                            raw = rawBmp,
                            label = initialName,
                            backgroundColorArgb = bgArgb,
                            isMaskable = maskable,
                            canvasSizePx = canvasPx,
                        )
                        runOnUiThread {
                            pendingHomeShortcutRawIcon = rawBmp
                            pendingHomeShortcutIconMaskable = maskable
                            pendingHomeShortcutState = com.etched.browser.coreui.screens.PendingHomeShortcut(
                                existingId = existing?.id,
                                existingIsSiteShortcut = existing?.isSiteShortcut ?: false,
                                existingScope = existing?.scope,
                                isFromSettings = false,
                                startUrl = existing?.startUrl ?: targetStartUrl,
                                origin = existing?.origin ?: origin,
                                manifest = tabManifest,
                                initialName = initialName,
                                initialOpenAsApp = existing != null || tabManifest != null,
                                initialDomains = existing?.allowedDomains?.joinToString(", ")?.ifBlank { defaultDomain } ?: defaultDomain,
                                initialAllowSubdomains = existing?.allowSubdomains ?: true,
                                initialProfileId = existing?.profileId ?: activeProfile.id,
                                availableProfiles = profilesSnapshot,
                                previewIcon = preview,
                                themeColorArgb = existing?.themeColorArgb ?: tabManifest?.themeColorArgb ?: discovered?.themeColorArgb,
                                backgroundColorArgb = bgArgb,
                            )
                        }
                    }
                },
                onConfirmAddToHome = { customName, openAsApp, profileId, rawDomains, allowSubdomains ->
                    val pending = pendingHomeShortcutState ?: return@ShellWebAppsCallbacks
                    val rawIcon = pendingHomeShortcutRawIcon
                    val isMaskable = pendingHomeShortcutIconMaskable
                    pendingHomeShortcutState = null
                    pendingHomeShortcutRawIcon = null
                    pendingHomeShortcutIconMaskable = false
                    val cleanName = customName.trim().ifBlank { pending.initialName }.take(64)
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    val adaptive = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                        raw = rawIcon,
                        label = cleanName,
                        backgroundColorArgb = pending.backgroundColorArgb ?: pending.themeColorArgb,
                        isMaskable = isMaskable,
                        canvasSizePx = canvasPx,
                    )
                    val finalIcon = if (rawIcon != null) adaptive else (pending.previewIcon ?: adaptive)
                    rawIcon?.recycle()

                    if (!openAsApp) {
                        val outcome = com.etched.browser.browser.WebAppShortcuts.pinOrUpdateBrowserShortcut(
                            context = applicationContext,
                            title = cleanName,
                            url = pending.startUrl,
                            iconBitmap = finalIcon,
                            mainActivityClass = MainActivity::class.java,
                        )
                        toastController.show(
                            when (outcome) {
                                com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated $cleanName"
                                com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Added $cleanName to Home screen"
                                com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.FAILED -> "Could not add shortcut"
                            },
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                        )
                        return@ShellWebAppsCallbacks
                    }

                    val chosenProfileId = profilesUi.profiles.firstOrNull { it.id == profileId }?.id
                        ?: pending.initialProfileId
                    val manifest = pending.manifest
                    val useSiteShortcut = if (pending.existingId != null) {
                        pending.existingIsSiteShortcut
                    } else {
                        manifest == null
                    }
                    val parsedDomains = if (useSiteShortcut) {
                        com.etched.browser.browser.SiteShortcutDomainPolicy.parseAllowedDomainsInput(rawDomains)
                            .ifEmpty {
                                listOfNotNull(
                                    com.etched.browser.browser.SiteShortcutDomainPolicy.defaultDomainFor(pending.startUrl)
                                        .ifBlank { null },
                                )
                            }
                    } else {
                        emptyList()
                    }
                    BgExecutors.io.execute {
                        val existingRecord = pending.existingId?.let { placesDb.getWebAppById(it) }
                            ?: placesDb.findWebAppByStartUrl(chosenProfileId, pending.startUrl)
                        val origin = existingRecord?.origin?.ifBlank { pending.origin }
                            ?: pending.origin.ifBlank {
                                runCatching {
                                    com.etched.browser.browser.WebAppManifestValidator.originOf(java.net.URI(pending.startUrl))
                                }.getOrNull().orEmpty()
                            }
                        if (origin.isBlank()) return@execute
                        val appId = existingRecord?.id
                            ?: ((if (useSiteShortcut) "sc_" else "") +
                                com.etched.browser.browser.WebAppManifestValidator.appIdFor(chosenProfileId, pending.startUrl))
                        val savedPath = com.etched.browser.browser.WebAppIconFetcher.saveIconPng(filesDir, appId, finalIcon)
                            ?: existingRecord?.iconPath.orEmpty()
                        val record = com.etched.browser.engineapi.WebAppRecord(
                            id = appId,
                            profileId = chosenProfileId,
                            name = cleanName,
                            shortName = cleanName.take(24),
                            startUrl = existingRecord?.startUrl ?: pending.startUrl,
                            scope = existingRecord?.scope ?: pending.existingScope ?: manifest?.scope ?: "$origin/",
                            origin = origin,
                            display = existingRecord?.display ?: manifest?.display ?: com.etched.browser.engineapi.WebAppDisplayMode.STANDALONE,
                            orientation = existingRecord?.orientation ?: manifest?.orientation ?: com.etched.browser.engineapi.WebAppOrientation.ANY,
                            themeColorArgb = pending.themeColorArgb ?: existingRecord?.themeColorArgb,
                            backgroundColorArgb = pending.backgroundColorArgb ?: existingRecord?.backgroundColorArgb,
                            iconPath = savedPath,
                            createdAtMs = existingRecord?.createdAtMs ?: System.currentTimeMillis(),
                            lastLaunchedAtMs = existingRecord?.lastLaunchedAtMs ?: 0L,
                            isSiteShortcut = existingRecord?.isSiteShortcut ?: useSiteShortcut,
                            allowedDomains = if (useSiteShortcut) parsedDomains else existingRecord?.allowedDomains.orEmpty(),
                            allowSubdomains = if (useSiteShortcut) allowSubdomains else (existingRecord?.allowSubdomains ?: true),
                        )
                        placesDb.insertWebApp(record)
                        val outcome = com.etched.browser.browser.WebAppShortcuts.pinOrUpdateWebAppShortcut(
                            context = applicationContext,
                            app = record,
                            iconBitmap = finalIcon,
                            trampolineActivityClass = MainActivity::class.java,
                        )
                        val allApps = placesDb.listAllWebApps()
                        runOnUiThread {
                            webAppsViewModel.onWebAppsUpdated(allApps)
                            webAppIconsState = webAppIconsState + (appId to finalIcon)
                            val msg = when {
                                existingRecord != null -> "Updated ${record.name}"
                                outcome == com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated ${record.name}"
                                outcome == com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Added ${record.name}"
                                else -> "Saved ${record.name} in Web apps"
                            }
                            toastController.show(msg, kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                        }
                    }
                },
                onDismissAddToHome = {
                    pendingHomeShortcutState = null
                    pendingHomeShortcutRawIcon?.recycle()
                    pendingHomeShortcutRawIcon = null
                    pendingHomeShortcutIconMaskable = false
                },
                onEditWebApp = { appId ->
                    val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
                    val defaultDomain = com.etched.browser.browser.SiteShortcutDomainPolicy.defaultDomainFor(app.startUrl)
                    pendingHomeShortcutRawIcon = null
                    pendingHomeShortcutIconMaskable = false
                    pendingHomeShortcutState = com.etched.browser.coreui.screens.PendingHomeShortcut(
                        existingId = app.id,
                        existingIsSiteShortcut = app.isSiteShortcut,
                        existingScope = app.scope,
                        isFromSettings = true,
                        startUrl = app.startUrl,
                        origin = app.origin,
                        manifest = null,
                        initialName = app.name,
                        initialOpenAsApp = true,
                        initialDomains = app.allowedDomains.joinToString(", ").ifBlank { defaultDomain },
                        initialAllowSubdomains = app.allowSubdomains,
                        initialProfileId = app.profileId,
                        availableProfiles = profilesUi.profiles,
                        previewIcon = webAppIconsState[app.id],
                        themeColorArgb = app.themeColorArgb,
                        backgroundColorArgb = app.backgroundColorArgb,
                    )
                },
                onPinAppShortcut = { appId ->
                    val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    val icon = webAppIconsState[app.id] ?: com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                        raw = null,
                        label = app.shortName.ifBlank { app.name },
                        backgroundColorArgb = app.backgroundColorArgb ?: app.themeColorArgb,
                        isMaskable = false,
                        canvasSizePx = canvasPx,
                    )
                    val outcome = com.etched.browser.browser.WebAppShortcuts.pinOrUpdateWebAppShortcut(
                        context = applicationContext,
                        app = app,
                        iconBitmap = icon,
                        trampolineActivityClass = MainActivity::class.java,
                    )
                    toastController.show(
                        when (outcome) {
                            com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated ${app.name}"
                            com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Confirm pin for ${app.name}"
                            com.etched.browser.browser.WebAppShortcuts.ShortcutOutcome.FAILED -> "Could not pin shortcut"
                        },
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                    )
                },
                onLaunchApp = { appId -> launchWebAppById(appId) },
                onUninstallApp = { appId ->
                    BgExecutors.io.execute {
                        placesDb.deleteWebApp(appId)
                        com.etched.browser.browser.WebAppIconFetcher.deleteIcon(filesDir, appId)
                        com.etched.browser.browser.WebAppShortcuts.disableWebAppShortcuts(applicationContext, listOf(appId))
                        val remaining = placesDb.listAllWebApps()
                        runOnUiThread {
                            webAppsViewModel.onWebAppsUpdated(remaining)
                            webAppIconsState = webAppIconsState - appId
                            toastController.show("App uninstalled", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                        }
                    }
                },
                onRefreshIcon = { appId ->
                    val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
                    val ua = engine.currentUserAgent().orEmpty()
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    BgExecutors.io.execute {
                        val requireHttps = app.origin.startsWith("https://", ignoreCase = true)
                        val discovered = com.etched.browser.browser.WebAppIconFetcher.discoverIconsFromPage(app.startUrl, requireHttps, ua)
                        val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                            candidates = discovered.manifestIcons,
                            requireHttps = requireHttps,
                            userAgent = ua,
                            pageCandidates = discovered.pageCandidates,
                            pageUrl = app.startUrl,
                        )
                        val refreshed = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                            raw = fetched?.first,
                            label = app.shortName.ifBlank { app.name },
                            backgroundColorArgb = discovered.backgroundColorArgb ?: app.backgroundColorArgb ?: app.themeColorArgb,
                            isMaskable = fetched?.second ?: false,
                            canvasSizePx = canvasPx,
                        )
                        fetched?.first?.recycle()
                        com.etched.browser.browser.WebAppIconFetcher.saveIconPng(filesDir, app.id, refreshed)
                        com.etched.browser.browser.WebAppShortcuts.updateWebAppShortcut(
                            context = applicationContext,
                            app = app,
                            iconBitmap = refreshed,
                            trampolineActivityClass = MainActivity::class.java,
                        )
                        runOnUiThread {
                            webAppIconsState = webAppIconsState + (app.id to refreshed)
                            toastController.show("Refreshed ${app.name} icon", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                        }
                    }
                },
                onRefreshAllIcons = {
                    val apps = webAppsViewModel.state.value.installedApps
                    if (apps.isEmpty()) return@ShellWebAppsCallbacks
                    val ua = engine.currentUserAgent().orEmpty()
                    val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                    BgExecutors.io.execute {
                        val updatedIcons = HashMap<String, android.graphics.Bitmap>()
                        for (app in apps) {
                            val requireHttps = app.origin.startsWith("https://", ignoreCase = true)
                            val discovered = com.etched.browser.browser.WebAppIconFetcher.discoverIconsFromPage(app.startUrl, requireHttps, ua)
                            val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                                candidates = discovered.manifestIcons,
                                requireHttps = requireHttps,
                                userAgent = ua,
                                pageCandidates = discovered.pageCandidates,
                                pageUrl = app.startUrl,
                            )
                            val refreshed = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                                raw = fetched?.first,
                                label = app.shortName.ifBlank { app.name },
                                backgroundColorArgb = discovered.backgroundColorArgb ?: app.backgroundColorArgb ?: app.themeColorArgb,
                                isMaskable = fetched?.second ?: false,
                                canvasSizePx = canvasPx,
                            )
                            fetched?.first?.recycle()
                            com.etched.browser.browser.WebAppIconFetcher.saveIconPng(filesDir, app.id, refreshed)
                            com.etched.browser.browser.WebAppShortcuts.updateWebAppShortcut(
                                context = applicationContext,
                                app = app,
                                iconBitmap = refreshed,
                                trampolineActivityClass = MainActivity::class.java,
                            )
                            updatedIcons[app.id] = refreshed
                        }
                        runOnUiThread {
                            webAppIconsState = webAppIconsState + updatedIcons
                            toastController.show(
                                "Refreshed ${updatedIcons.size} app ${if (updatedIcons.size == 1) "icon" else "icons"}",
                                kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                            )
                        }
                    }
                },
            ),
            aboutInfo = EtchedAboutInfo(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                buildType = BuildConfig.BUILD_TYPE,
                commitHash = BuildConfig.GIT_COMMIT,
                geckoViewVersion = BuildConfig.GECKO_VERSION,
                firefoxCompatVersion = BuildConfig.GECKO_VERSION.substringBefore('.'),
                extensionsApiStatus = "Enabled (GeckoView WebExtensions)",
            ),
            toastController = toastController,
            translationState = translationUi,
            translationCallbacks = translationViewModel.translationCallbacks(),
            updaterState = updaterUi,
            updaterCallbacks = settingsViewModel.updaterCallbacks(),
            peekContentSlot = {
                AndroidView(
                    factory = { ctx -> engine.createPeekView(ctx) },
                    modifier = Modifier.fillMaxSize(),
                )
            },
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

        downloadsUi.pendingApkOpen?.let { pending ->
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
        val extUri = shellNavUi.pendingExternalUri
        if (extUri != null) {
            val scheme = extUri.substringBefore(':').lowercase()
            val safePreview = extUri
                .filter { it >= ' ' && Character.getType(it) != Character.FORMAT.toInt() }
                .take(120)
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "Open in another app?",
                message = "Open $scheme link outside Etched?\n\n$safePreview",
                confirmLabel = "Open",
                dismissLabel = "Cancel",
                onConfirm = {
                    shellNavigationViewModel.dismissPendingExternalUri()
                    launchExternalUri(extUri)
                },
                onDismiss = { shellNavigationViewModel.dismissPendingExternalUri() },
            )
        }
}
