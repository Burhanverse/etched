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
import androidx.compose.runtime.Composable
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


// Extracted callback builders keeping MainActivity focused on platform lifecycle.

internal fun MainActivity.buildNavCallbacks(
    currentState: TabRuntimeState,
    isBookmarked: Boolean,
    thumbnailsMap: Map<String, Bitmap>,
    blurredThumbsMap: Map<String, Bitmap>,
    faviconsMap: Map<String, Bitmap>,
    faviconStates: Map<String, com.etched.browser.browser.FaviconLoadState>,
    privateFaviconStates: Map<String, com.etched.browser.browser.FaviconLoadState>,
    resolvedThemes: Map<String, com.etched.browser.browser.ResolvedTabTheme>,
    secondaryEngineContentSlot: @Composable () -> Unit,
): ShellNavigationCallbacks = ShellNavigationCallbacks(
    thumbnailProvider = { id ->
        val cached = thumbnailsMap[id] ?: thumbnailStore.getCached(id)
        if (cached == null) {
            val rec = tabManager.tabs.value.firstOrNull { it.id == id }
            if (rec != null && !rec.isPrivate && rec.url != "about:blank" && rec.url != "about:empty") {
                thumbnailStore.preloadAsync(listOf(id))
            }
        }
        cached
    },
    blurredThumbnailProvider = { id ->
        blurredThumbsMap[id] ?: blurredThumbnailCache.getCached(id, thumbnailStore.versionFor(id))
    },
    onPrefetchBlurredThumbnails = { ids ->
        val currentTabs = tabManager.tabs.value
        for (id in ids) {
            val rec = currentTabs.firstOrNull { it.id == id }
            val src = thumbnailsMap[id] ?: thumbnailStore.getCached(id)
            if (src != null) {
                blurredThumbnailCache.request(
                    tabId = id,
                    source = src,
                    version = thumbnailStore.versionFor(id),
                    isPrivate = rec?.isPrivate == true,
                )
            }
        }
    },
    // Reading faviconStates/privateFaviconStates subscribes the caller, so icons appear once loaded.
    faviconFor = { url -> faviconsMap.let { faviconStore.iconFor(url, profileId = activeProfileIdNow()) } },
    faviconForTab = { url, isPrivate ->
        if (isPrivate) {
            privateFaviconStates.let { faviconStore.iconFor(url, isPrivate = true) }
        } else {
            faviconStates.let { faviconStore.iconFor(url, isPrivate = false, profileId = activeProfileIdNow()) }
        }
    },
    faviconStateFor = { url, isPrivate ->
        if (isPrivate) {
            privateFaviconStates.let { faviconStore.get(url, isPrivate = true) }
        } else {
            faviconStates.let { faviconStore.get(url, isPrivate = false, profileId = activeProfileIdNow()) }
        }
    },
    cachedFaviconStateFor = { url, isPrivate ->
        if (isPrivate) {
            privateFaviconStates.let { faviconStore.cachedOnly(url, isPrivate = true) }
        } else {
            faviconStates.let { faviconStore.cachedOnly(url, isPrivate = false, profileId = activeProfileIdNow()) }
        }
    },
    pageColorFor = { id -> resolvedThemes[id]?.statusBarColor },
    onCaptureOverlaySnapshot = {
        captureOverlayAndThumbnail()
        val activePid = activeProfileIdNow()
        if (!profileLockController.state.value.isLocked(activePid)) {
            thumbnailStore.preloadAsync(
                tabManager.tabs.value
                    .filter { !it.isPrivate && it.profileId == activePid && it.url != "about:blank" && it.url != "about:empty" }
                    .map { it.id },
            )
        }
    },
    onSelectTab = { id ->
        captureCurrentThumbnail()
        activeScrollY = 0
        tabManager.selectTab(id)
        schedulePillBackdropCapture(120L)
    },
    onCloseTab = { tabId ->
        val closing = tabManager.tabs.value.firstOrNull { it.id == tabId }
        tabManager.closeTab(tabId)
        if (closing?.isPrivate == true) suggestionProvider?.clearCache()
    },
    onTogglePinTab = { tabManager.togglePinTab(it) },
    onToggleKeepTabOpen = { tabManager.toggleKeepTabOpen(it) },
    onToggleSplitView = { toggleSplitView() },
    onFocusSplitPane = { pane -> focusSplitPane(pane) },
    onSwapSplitPanes = { swapSplitPanes() },
    onSetSplitRatio = { ratio -> splitViewController.setRatio(ratio) },
    onSettleSplitRatio = { splitViewController.settleRatio() },
    onExitSplitView = { exitSplitView() },
    secondaryEngineContentSlot = secondaryEngineContentSlot,
    onSelectSpace = { spaceId -> spacesStore.selectSpace(activeProfileIdNow(), spaceId) },
    onCreateSpace = { name -> spacesStore.createSpace(activeProfileIdNow(), name) },
    onDeleteSpace = { spaceId ->
        val pid = activeProfileIdNow()
        if (spacesStore.deleteSpace(pid, spaceId)) {
            tabManager.clearSpaceFromTabs(pid, spaceId)
        }
    },
    onCreateFolder = { name ->
        val pid = activeProfileIdNow()
        spacesStore.createFolder(pid, spacesStore.state.value.activeSpaceId, name)
    },
    onToggleFolderExpanded = { folderId -> spacesStore.toggleFolderExpanded(activeProfileIdNow(), folderId) },
    onDeleteFolder = { folderId ->
        val pid = activeProfileIdNow()
        spacesStore.deleteFolder(pid, folderId)
        tabManager.clearFolderFromTabs(pid, folderId)
    },
    onMoveTabToSpace = { tabId, spaceId -> tabManager.setTabSpace(tabId, spaceId) },
    onMoveTabToFolder = { tabId, folderId -> tabManager.setTabFolder(tabId, folderId) },
    onAddEssential = { url, title -> spacesStore.addEssential(activeProfileIdNow(), url, title) },
    onRemoveEssential = { essentialId -> spacesStore.removeEssential(activeProfileIdNow(), essentialId) },
    onRenameEssential = { essentialId, title -> spacesStore.renameEssential(activeProfileIdNow(), essentialId, title) },
    onMoveEssential = { essentialId, offset -> spacesStore.moveEssential(activeProfileIdNow(), essentialId, offset) },
    onUndoClose = { tabManager.undoLastClose() },
    onReopenClosed = { tabManager.reopenClosedTab(it) },
    onRestoreArchived = { tabManager.restoreArchivedTab(it) },
    onNewTab = { priv ->
        pillGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        tabManager.openNewTab(tabManager.defaultNewTabUrl(), priv)
    },
    onCloseAllTabs = { priv ->
        if (priv) suggestionProvider?.clearCache()
        tabManager.closeAllTabs(priv)
    },
    onNavigate = { navigateFromInput(it, com.etched.browser.engineapi.InputSource.TYPED) },
    onBack = { tabManager.currentSession()?.goBack() },
    onExitFullscreen = { tabManager.currentSession()?.exitFullScreen() },
    onForward = { tabManager.currentSession()?.goForward() },
    onReloadOrStop = {
        val s = tabManager.currentSession()
        if (currentState.isLoading) s?.stop() else s?.reload()
    },
    onCopyLink = {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText("URL", currentState.url)
        if (com.etched.browser.engineapi.UrlParser.isExtensionPage(currentState.url) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm?.setPrimaryClip(clip)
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
        val pid = tabManager.tabs.value.firstOrNull { it.id == currentState.tabId }?.profileId ?: activeProfileIdNow()
        placesViewModel.onToggleBookmark(pid, currentState.url, currentState.title)
    },
    onDeleteBookmark = { url ->
        placesViewModel.onDeleteBookmark(activeProfileIdNow(), url)
    },
    onRenameBookmark = { url, newTitle ->
        placesViewModel.onRenameBookmark(activeProfileIdNow(), url, newTitle)
    },
    onSetBookmarkFolder = { url, folder ->
        placesViewModel.onSetBookmarkFolder(activeProfileIdNow(), url, folder)
    },
    onImportBookmarks = {
        importBookmarksLauncher.launch(arrayOf("text/html", "text/plain", "application/octet-stream"))
    },
    onExportBookmarks = { exportBookmarksLauncher.launch("bookmarks.html") },
    onToggleReader = { engine.toggleReaderMode() },
    onDeleteHistory = { url ->
        placesViewModel.onDeleteHistory(activeProfileIdNow(), url)
    },
    onFindInPage = { q, fwd -> tabManager.currentSession()?.findInPage(q, fwd) },
    onClearFind = { tabManager.currentSession()?.clearFind() },
    onClearFindForTab = { tabManager.clearFindFor(it) },
    onToggleDesktop = { enabled ->
        tabManager.selectedTabId.value?.let { tabManager.setTabDesktopMode(it, enabled) }
    },
    onUpdateSettings = { transform ->
        settingsStore.update(transform)
        applyEngineSettings()
    },
    onClearData = { opts, range ->
        val pid = activeProfileIdNow()
        if (com.etched.browser.engineapi.ClearDataOption.SITE_DATA in opts) {
            themeColorResolver.clearPersistedHostCache()
        }
        if (com.etched.browser.engineapi.ClearDataOption.SITE_DATA in opts) {
            appLinkPreferenceStore.clearForProfile(pid)
        }
        if (com.etched.browser.engineapi.ClearDataOption.CACHE in opts ||
            com.etched.browser.engineapi.ClearDataOption.SITE_DATA in opts
        ) {
            faviconStore.clearAll()
        }
        suggestionProvider?.clearCache()
        engine.storage.clear(opts) {
            if (com.etched.browser.engineapi.ClearDataOption.HISTORY in opts) {
                val cutoff = range.windowMs?.let { System.currentTimeMillis() - it }
                placesViewModel.onClearHistory(pid, cutoff)
            }
        }
    },
    suggestionProviderFactory = { ensureSuggestionProvider() },
    onClearSearchHistory = {
        placesViewModel.onClearSearchHistory(activeProfileIdNow())
    },
    rememberedAppLinkCount = appLinkPreferenceStore.count(activeProfileIdNow()),
    onClearRememberedAppLinks = {
        appLinkPreferenceStore.clearForProfile(activeProfileIdNow())
        toastController.show(
            message = "Cleared remembered app choices",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
        )
    },
    onSetDefaultSearchEngine = { selectedEngine ->
        settingsStore.update { it.copy(searchEngineId = selectedEngine.id) }
        applyEngineSettings()
    },
    onToggleShortcutForCurrent = { title, url ->
        val pid = tabManager.currentState()?.let { st ->
            tabManager.tabs.value.firstOrNull { it.id == st.tabId }?.profileId
        } ?: activeProfileIdNow()
        placesViewModel.onToggleShortcutForCurrent(
            title,
            url,
            isPrivate = tabManager.currentState()?.isPrivate == true,
            profileId = pid,
        )
    },
    onAddShortcut = { title, url -> placesViewModel.onAddShortcut(title, url, isPrivate = false) },
    onEditShortcut = { id, title, url, color ->
        placesViewModel.onEditShortcut(activeProfileIdNow(), id, title, url, color)
    },
    onRemoveShortcut = { id ->
        placesViewModel.state.value.shortcuts.firstOrNull { it.id == id }
            ?.let { placesViewModel.onRemoveShortcutWithUndo(it) }
    },
    onReorderShortcuts = { ids ->
        placesViewModel.onReorderShortcuts(activeProfileIdNow(), ids)
    },
    onOpenUrlInNewTab = { url -> tabManager.openNewTab(url, isPrivate = false) },
    onRemoveClosedTab = { tabManager.removeClosedTab(it) },
    onClearClosedTabs = { tabManager.clearClosedTabs() },
    onMoveTaskToBack = { moveTaskToBack(true) },
    onFinishActivity = { finish() },
    onBackDecision = { decision ->
        recordDiag("back:$decision finishing=$isFinishing")
        if (BuildConfig.DEBUG) android.util.Log.i("EtchedBack", "decision=$decision")
    },
)


internal fun MainActivity.buildDownloadCallbacks(): ShellDownloadCallbacks = ShellDownloadCallbacks(
    onOpenSystemDownloads = { ensureDownloadManager() },
    onConfirmPendingDownload = { name -> downloadManagerInstance?.confirmPending(name) },
    onDismissPendingDownload = { downloadManagerInstance?.cancelPending() },
    onDuplicateOpenExisting = {
        val prompt = downloadsViewModel.state.value.duplicatePrompt
        downloadManagerInstance?.resolveDuplicate(DuplicateAction.OPEN_EXISTING)
        val existing = downloadsViewModel.findExistingForDuplicate(prompt)
        if (existing != null) openDownloadItem(existing)
    },
    onDuplicateDownloadAgain = { downloadManagerInstance?.resolveDuplicate(DuplicateAction.DOWNLOAD_AGAIN) },
    onDuplicateCancel = { downloadManagerInstance?.resolveDuplicate(DuplicateAction.CANCEL) },
    onOpenCompletedDownload = { item -> openDownloadItem(item) },
    onShareCompletedDownload = { item -> shareDownloadItem(item) },
    onDownloadLink = { url ->
        val current = tabManager.currentState()
        shellNavigationViewModel.dismissLinkPeek()
        engine.closeLinkPeek()
        handleExternalDownloadRequest(
            ExternalDownloadRequest(
                requestId = UUID.randomUUID().toString(),
                tabId = current?.tabId.orEmpty(),
                url = url,
                filename = url.substringBefore('?').substringAfterLast('/').ifBlank { "download" },
                isPrivate = current?.isPrivate == true,
                source = ExternalDownloadSource.CONTEXT_MENU,
            ),
        )
    },
    onPauseDownload = { id -> downloadManagerInstance?.pause(id) },
    onResumeDownload = { id ->
        val mgr = downloadManagerInstance
        val item = mgr?.item(id)
        if (item?.status == DownloadStatus.FAILED) mgr.requeue(id) else mgr?.resume(id)
    },
    onCancelDownload = { id -> downloadManagerInstance?.cancel(id) },
    onDeleteDownload = { id -> downloadManagerInstance?.delete(id) },
    onRenameDownload = { id, name -> downloadManagerInstance?.rename(id, name) },
    onClearFinishedDownloads = { downloadManagerInstance?.clearFinishedForProfile(activeProfileIdNow()) },
    onManualDownloadUrl = { url -> ensureDownloadManager().enqueueManualUrl(url, activeProfileIdNow()) },
    onSetDownloadSpeedLimit = { id, limit -> downloadManagerInstance?.setSpeedLimit(id, limit) },
    onSetDownloadParts = { id, parts -> downloadManagerInstance?.setParts(id, parts) },
    onDownloadsPageOpened = { ensureDownloadManager() },
)

internal fun MainActivity.buildSecurityCallbacks(): ShellSecurityCallbacks = ShellSecurityCallbacks(
    onDismissExtensionEvent = { extensionsViewModel.clearInstallEvent() },
    onSetSitePermission = { origin, type, allowed ->
        shieldViewModel.setSitePermission(origin, type, allowed)
    },
    onListSiteCookies = { url, isPrivate, cb -> engine.siteCookies.listForUrl(url, isPrivate, cb) },
    onDeleteSiteCookie = { url, cookie, isPrivate, cb -> engine.siteCookies.deleteCookie(url, cookie, isPrivate, cb) },
    onDeleteAllSiteCookies = { url, isPrivate, cb -> engine.siteCookies.deleteAllForUrl(url, isPrivate, cb) },
    onUpdateFilterConfig = { transform -> shieldViewModel.updateFilterConfig(transform) },
    onToggleShieldMaster = { enabled ->
        val curSettings = settingsStore.state.value
        val (nextCfg, flags) = shieldViewModel.filterConfig.value.toggleMaster(
            enabled = enabled,
            currentLinkCleaning = curSettings.linkCleaningEnabled,
            currentPopupBlocking = curSettings.popupBlockingEnabled,
        )
        shieldViewModel.updateFilterConfig { nextCfg }
        settingsStore.update { s ->
            s.copy(
                linkCleaningEnabled = flags.first,
                popupBlockingEnabled = flags.second,
            )
        }
        applyEngineSettings()
    },
    onTogglePrivateAllowlist = { site -> shieldViewModel.togglePrivateAllowlist(site) },
    onAddRemoteList = { url, name, onError -> shieldViewModel.addRemoteList(url, name, onError) },
    onToggleRemoteList = { id, enabled -> shieldViewModel.toggleRemoteList(id, enabled) },
    onRefreshRemoteList = { id -> shieldViewModel.refreshRemoteList(id) },
    onRefreshAllRemoteLists = { shieldViewModel.refreshAllRemoteLists() },
    onRemoveRemoteList = { id -> shieldViewModel.removeRemoteList(id) },
    onTestShieldUrl = { url -> shieldViewModel.testUrl(url) },
    onSetBlockerEnabled = { en ->
        appContainer.websiteBlockerManager.setProfileEnabled(activeProfileIdNow(), en)
    },
    onSetBlockerCategoryEnabled = { catId, en ->
        com.etched.browser.browser.blocker.WebsiteBlockerCategoryId.byId(catId)?.let { cat ->
            appContainer.websiteBlockerManager.setCategoryEnabled(activeProfileIdNow(), cat, en)
        }
    },
    onAddBlockerCustomSite = { raw ->
        appContainer.websiteBlockerManager.addCustomSite(activeProfileIdNow(), raw)
    },
    onRemoveBlockerCustomSite = { site ->
        appContainer.websiteBlockerManager.removeCustomSite(activeProfileIdNow(), site)
    },
    onRefreshBlockerLists = {
        appContainer.websiteBlockerManager.refreshEnabledCategories(activeProfileIdNow())
    },
    onInstallUBlock = { cb -> extensionsViewModel.installUBlockOrigin(cb) },
    onInstallExtensionUrl = { url, cb -> extensionsViewModel.installFromUrl(url, cb) },
    onPickLocalExtensionFile = { cb -> launchLocalExtensionPicker(cb) },
    onSetExtensionEnabled = { id, en -> extensionsViewModel.setEnabled(id, en) },
    onSetExtensionPrivate = { id, priv -> extensionsViewModel.setAllowedInPrivate(id, priv) },
    onSetExtensionPinned = { id, pin -> extensionsViewModel.setPinned(id, pin) },
    onUpdateExtension = { id -> extensionsViewModel.update(id) },
    onOpenExtensionOptions = { id -> openExtensionOptions(id) },
    onRefreshExtensions = { extensionsViewModel.refresh() },
    onTriggerExtensionAction = { id ->
        extensionsViewModel.triggerAction(id, tabManager.selectedTabId.value)
    },
    onRemoveExtension = { id -> extensionsViewModel.uninstall(id) },
    onDismissPopup = {
        engine.clearPopupView()
        extensionsViewModel.dismissPopup()
    },
    onRestartExtensionProcess = { extensionsViewModel.restartExtensionProcess() },
    onUnlockProfile = { profileId -> unlockProfile(profileId) },
    onSetProfileLocked = { profileId, locked -> requestSetProfileLocked(profileId, locked) },
    onSetAppLockEnabled = { enabled -> requestSetAppLockEnabled(enabled) },
    onDismissLegacyLockNotice = {
        settingsStore.update { it.copy(legacyPrivateLockRemovedNoticePending = false) }
    },
    devToolsCallbacks = com.etched.browser.coreui.ShellDevToolsCallbacks(
        onAttachToTab = { tabId, url, isPrivate ->
            val isDef = activeProfileIdNow() == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            engine.devTools.attachToTab(tabId, url, isPrivate, isDef)
        },
        onSetPreserveLog = { tabId, preserve, isPrivate ->
            appContainer.devToolsStore.setPreserveLog(tabId, preserve, activeProfileIdNow(), isPrivate)
        },
        onClearConsole = { tabId ->
            appContainer.devToolsStore.clearConsole(tabId)
        },
        onClearNetwork = { tabId ->
            appContainer.devToolsStore.clearNetwork(tabId)
        },
        onEvalJs = { tabId, url, isPrivate, expr ->
            val pid = activeProfileIdNow()
            val isDef = pid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            appContainer.devToolsStore.addInputEntry(tabId, expr, pid, isPrivate)
            engine.devTools.evalJs(tabId, url, isPrivate, isDef, expr) { ok, output ->
                appContainer.devToolsStore.addEvalResult(tabId, ok, output, pid, isPrivate)
            }
        },
        onQueryDom = { tabId, url, isPrivate, op, path, name, value, onResult ->
            val isDef = activeProfileIdNow() == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            engine.devTools.queryDom(tabId, url, isPrivate, isDef, op, path, name, value, onResult)
        },
        onQueryStorage = { tabId, url, isPrivate, op, area, key, value, onResult ->
            val isDef = activeProfileIdNow() == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            engine.devTools.queryStorage(tabId, url, isPrivate, isDef, op, area, key, value, onResult)
        },
        onQuerySource = { tabId, url, isPrivate, onResult ->
            val isDef = activeProfileIdNow() == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            engine.devTools.querySource(tabId, url, isPrivate, isDef, onResult)
        },
        onCopyText = { label, text ->
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = ClipData.newPlainText(label, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm?.setPrimaryClip(clip)
            toastController.show("$label copied")
        },
        onConsumePickedElement = {
            appContainer.devToolsPickedElement.value = null
        },
    ),
)

internal fun MainActivity.buildMediaPromptsCallbacks(
    currentState: TabRuntimeState,
    selectedId: String?,
): ShellMediaAndPromptsCallbacks = ShellMediaAndPromptsCallbacks(
    onVideoBoundsChanged = { pipController.onVideoBoundsChanged(it) },
    onMiniPlayerActiveChanged = { active, tabId -> engine.setMiniPlayerMode(active, tabId) },
    onFocusMediaTab = { tabId ->
        val tab = tabManager.tabs.value.firstOrNull { it.id == tabId }
        if (tab != null && (tab.isPrivate || tab.profileId == activeProfileIdNow())) {
            tabManager.selectTab(tabId)
        }
    },
    onMediaTogglePlayPause = {
        if (engine.media.state.value?.isPlaying == true) engine.media.pause() else engine.media.play()
    },
    onMediaNext = { engine.media.nextTrack() },
    onMediaStop = {
        clearInAppPipState()
        engine.media.stop()
        MediaPlaybackService.stop(this)
    },
    onEnterInAppPip = { _ -> enterInAppPipWithBackdrop() },
    onExitInAppPip = { clearInAppPipState() },
    onEnterSystemPip = {
        pipController.requestPictureInPicture(
            mediaState = engine.media.state.value,
            selectedTabId = tabManager.selectedTabId.value,
            switchToTab = { tabId -> tabManager.selectTab(tabId) },
        )
    },
    onRefreshCastRoutes = { shellNavigationViewModel.updateCastRoutes(CastHelper.listRoutes(this)) },
    onSelectCastRoute = { routeId ->
        CastHelper.selectRoute(this, routeId)
        shellNavigationViewModel.updateCastRoutes(CastHelper.listRoutes(this))
    },
    onOpenSystemCast = { CastHelper.openSystemCastSettings(this) },
    onOpenPeekInTab = { url ->
        val wasExternal = shellNavigationViewModel.state.value.activeLinkPeek?.isExternalPreview == true
        shellNavigationViewModel.dismissLinkPeek()
        engine.closeLinkPeek()
        tabManager.openNewTab(
            url,
            isPrivate = if (wasExternal) false else currentState.isPrivate,
            source = com.etched.browser.engineapi.InputSource.WEB_NAVIGATION,
        )
    },
    onOpenPeekInBackground = { url ->
        shellNavigationViewModel.dismissLinkPeek()
        engine.closeLinkPeek()
        tabManager.openNewTab(
            url,
            isPrivate = currentState.isPrivate,
            source = com.etched.browser.engineapi.InputSource.WEB_NAVIGATION,
        )
        if (selectedId != null) tabManager.selectTab(selectedId)
    },
    onDismissLinkPeek = {
        shellNavigationViewModel.dismissLinkPeek()
        engine.closeLinkPeek()
    },
    onCompleteWebPrompt = { id, outcome -> engine.completeWebPrompt(id, outcome) },
)

/** Lazily creates the native download manager (first download / Downloads page). Cold start untouched. */
