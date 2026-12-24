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

class MainActivity : ComponentActivity() {
    private lateinit var settingsStore: BrowserSettingsStore
    private lateinit var engine: GeckoEngine
    private lateinit var tabStore: TabStore
    private lateinit var thumbnailStore: ThumbnailStore
    private lateinit var blurredThumbnailCache: com.etched.browser.browser.BlurredThumbnailCache
    private lateinit var faviconStore: FaviconStore
    private lateinit var downloadStore: DownloadStore
    private lateinit var filterRuleStore: FilterRuleStore
    private lateinit var tabManager: TabManager
    private lateinit var translationController: com.etched.browser.browser.TranslationController
    private val placesDb by lazy { HistoryBookmarkDb(applicationContext) }
    private var pendingSyncTreeUri by mutableStateOf<Uri?>(null)
    private var pendingSyncInspect by mutableStateOf<com.etched.browser.browser.sync.SyncFolderInspectResult?>(null)
    private var profilesListState by mutableStateOf(
        listOf(
            com.etched.browser.engineapi.ProfileInfo(
                id = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                name = "Default",
                contextId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                isDefault = true,
            ),
        ),
    )
    private var webAppsListState by mutableStateOf<List<com.etched.browser.engineapi.WebAppRecord>>(emptyList())
    private var webAppIconsState by mutableStateOf<Map<String, Bitmap>>(emptyMap())
    private var pendingWebAppInstallState by mutableStateOf<com.etched.browser.coreui.screens.PendingWebAppInstall?>(null)
    private var pendingSiteShortcutState by mutableStateOf<com.etched.browser.coreui.screens.PendingSiteShortcutEditor?>(null)
    private var pendingWebAppIconMaskable: Boolean = false
    private var pendingWebAppRawIcon: Bitmap? = null

    private fun refreshWebAppsAsync() {
        BgExecutors.io.execute {
            val apps = placesDb.listAllWebApps()
            val icons = LinkedHashMap<String, Bitmap>()
            for (app in apps) {
                com.etched.browser.browser.WebAppIconFetcher.loadSavedIcon(app.iconPath)?.let { icons[app.id] = it }
            }
            runOnUiThread {
                webAppsListState = apps
                webAppIconsState = icons
            }
        }
    }

    private fun launchWebAppById(appId: String) {
        val intent = Intent(this, WebAppActivity::class.java).apply {
            putExtra(com.etched.browser.browser.WebAppShortcuts.EXTRA_WEB_APP_ID, appId)
        }
        startActivity(intent)
    }

    private fun activeProfileIdNow(): String = settingsStore.state.value.activeProfileId

    private fun switchActiveProfile(profileId: String) {
        val target = profilesListState.firstOrNull { it.id == profileId } ?: return
        tabManager.activeProfileId = target.id
        engine.sitePermissions.setActiveContext(target.contextId)
        settingsStore.update { it.copy(activeProfileId = target.id) }
        // Clear any visible list, suggestion cache, undo banner, or toast from the previous profile.
        bookmarksState = emptyList()
        historyState = emptyList()
        shortcutsState = emptyList()
        suggestionProvider?.clearCache()
        tabManager.clearUndoBanner()
        toastController.dismiss()
        tabManager.switchActiveProfile(target.id)
        val pid = target.id
        BgExecutors.io.execute {
            val b = placesDb.listBookmarksForProfile(pid)
            val h = placesDb.listHistory(pid, 50)
            val s = placesDb.listShortcuts(pid)
            runOnUiThread {
                if (activeProfileIdNow() == pid) {
                    bookmarksState = b
                    historyState = h
                    shortcutsState = s
                }
            }
        }
    }
    private val webDavCredentialStore by lazy {
        com.etched.browser.synconline.AndroidKeyStoreWebDavCredentialStore(applicationContext)
    }
    private var pendingWebDavConfig: com.etched.browser.synconline.WebDavConfig? = null
    private val syncManager: com.etched.browser.browser.sync.EtchedSyncManager by lazy {
        com.etched.browser.browser.sync.EtchedSyncManager(
            context = applicationContext,
            placesDb = placesDb,
            settingsStore = settingsStore,
            openTabsProvider = {
                tabManager.tabs.value
                    .filter {
                        !it.isPrivate &&
                            it.profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID &&
                            com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it.url)
                    }
                    .map {
                        com.etched.browser.browser.sync.SyncOpenTab(
                            url = it.url,
                            title = it.title,
                            lastActiveMs = it.lastActiveEpochMs,
                        )
                    }
            },
            onPlacesUpdated = {
                val defaultPid = com.etched.browser.engineapi.DEFAULT_PROFILE_ID
                BgExecutors.io.execute {
                    val b = placesDb.listBookmarksForProfile(defaultPid)
                    val h = placesDb.listHistory(defaultPid, 50)
                    val s = placesDb.listShortcuts(defaultPid)
                    runOnUiThread {
                        if (activeProfileIdNow() == defaultPid) {
                            bookmarksState = b
                            historyState = h
                            shortcutsState = s
                        }
                    }
                }
            },
            onSettingsUpdated = {
                runOnUiThread { applyEngineSettings() }
            },
            onScheduleBackends = { folderEnabled, webDavEnabled ->
                EtchedSyncJobService.updateSchedule(
                    applicationContext,
                    folderEnabled = folderEnabled,
                    webDavEnabled = webDavEnabled,
                )
            },
            onRestoreSummary = { msg ->
                runOnUiThread {
                    toastController.show(msg, kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                }
            },
            onlineBackendFactory = {
                val cfg = pendingWebDavConfig ?: webDavCredentialStore.load()
                cfg?.let { com.etched.browser.synconline.WebDavSyncBackend(it) }
            },
            hasNetwork = {
                val cm = getSystemService(android.net.ConnectivityManager::class.java)
                val net = cm?.activeNetwork
                val caps = net?.let { cm.getNetworkCapabilities(it) }
                caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            },
            onClearOnlineCredentials = {
                pendingWebDavConfig = null
                webDavCredentialStore.clear()
            },
            androidIdProvider = {
                runCatching {
                    android.provider.Settings.Secure.getString(
                        contentResolver,
                        android.provider.Settings.Secure.ANDROID_ID,
                    )
                }.getOrNull()
            },
            extensionsProvider = {
                runCatching {
                    engine.extensions.extensions.value
                        .filter { !com.etched.browser.engineapi.BuiltInExtensions.isBuiltIn(it) }
                        .mapNotNull { ext ->
                            val amo = ext.amoListingUrl
                            if (com.etched.browser.browser.sync.SyncAmoPolicy.isAllowedAmoListingUrl(amo)) {
                                com.etched.browser.browser.sync.SyncExtensionEntry(
                                    id = ext.id,
                                    name = ext.name,
                                    amoListingUrl = amo!!,
                                )
                            } else {
                                null
                            }
                        }
                }.getOrDefault(emptyList())
            },
            installedExtensionIdsProvider = {
                runCatching { engine.extensions.extensions.value.map { it.id }.toSet() }.getOrDefault(emptySet())
            },
            onRestoreTabsLazily = { tabs ->
                runOnUiThread {
                    val count = tabManager.restoreTabsLazily(tabs)
                    if (count > 0) {
                        toastController.show(
                            "Restored $count open ${if (count == 1) "tab" else "tabs"}",
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                        )
                    }
                }
            },
            backupSnapshotBuilder = { vaultId, deviceId, nowMs, toggles ->
                val profiles = runCatching { placesDb.listProfiles() }.getOrDefault(emptyList())
                val selectedId = tabManager.selectedTabId.value
                val nonPrivateTabs = tabManager.tabs.value.filter { !it.isPrivate }
                val backupTabs = nonPrivateTabs.mapIndexedNotNull { idx, tab ->
                    if (!com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(tab.url) && tab.url != "about:blank") {
                        null
                    } else {
                        com.etched.browser.browser.sync.BackupTabEntry(
                            url = tab.url,
                            title = tab.title,
                            profileId = tab.profileId,
                            order = idx,
                            pinned = tab.pinned,
                            desktopMode = tab.desktopMode,
                            isActive = tab.id == selectedId,
                            lastActiveMs = tab.lastActiveEpochMs,
                        )
                    }
                }
                val backupClosed = tabManager.closedTabs.value
                    .filter { !it.record.isPrivate && com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it.record.url) }
                    .map {
                        com.etched.browser.browser.sync.BackupClosedTabEntry(
                            id = it.record.id,
                            url = it.record.url,
                            title = it.record.title,
                            profileId = it.record.profileId,
                            closedAtMs = it.closedAtEpochMs,
                        )
                    }
                val permEntries = runCatching { engine.sitePermissions.exportAllPermissions() }
                    .getOrDefault(emptyMap())
                    .flatMap { (ctx, list) ->
                        list.map {
                            com.etched.browser.browser.sync.BackupSitePermission(
                                contextId = ctx,
                                origin = it.origin,
                                type = it.type.name,
                                allowed = it.allowed,
                            )
                        }
                    }
                val langSettings = translationController.languageSettings.value.mapValues { it.value.name }
                val neverSites = translationController.neverTranslateSites.value
                val webApps = runCatching { placesDb.listAllWebApps() }
                    .getOrDefault(emptyList())
                    .map { com.etched.browser.browser.sync.BackupWebAppEntry.fromRecord(it) }
                val allowedExts = runCatching {
                    engine.extensions.extensions.value
                        .filter { !com.etched.browser.engineapi.BuiltInExtensions.isBuiltIn(it) }
                        .mapNotNull { ext ->
                            val amo = ext.amoListingUrl
                            if (com.etched.browser.browser.sync.SyncAmoPolicy.isAllowedAmoListingUrl(amo)) {
                                com.etched.browser.browser.sync.SyncExtensionEntry(ext.id, ext.name, amo!!)
                            } else {
                                null
                            }
                        }
                }.getOrDefault(emptyList())
                com.etched.browser.browser.sync.DeviceBackupSnapshot(
                    vaultId = vaultId,
                    deviceId = deviceId,
                    backedUpAtMs = nowMs,
                    activeProfileId = activeProfileIdNow(),
                    profiles = profiles,
                    openTabs = backupTabs,
                    closedTabs = backupClosed,
                    settings = settingsStore.exportAllSettingsForBackup(),
                    sitePermissions = permEntries,
                    translationLanguageSettings = langSettings,
                    translationNeverSites = neverSites,
                    webApps = webApps,
                    extensions = allowedExts,
                    syncToggles = toggles,
                )
            },
            onApplyFullBackup = { backup ->
                val restored = ArrayList<String>()
                val skipped = ArrayList<String>()

                // 1. Profiles (preserve exact IDs & GeckoView contextIds).
                var restoredProfiles = 0
                for (p in backup.profiles) {
                    runCatching {
                        placesDb.upsertRestoredProfile(p)
                        restoredProfiles++
                    }
                }
                val loadedProfiles = runCatching { placesDb.listProfiles() }.getOrDefault(emptyList())
                val knownProfileIds = loadedProfiles.map { it.id }.toSet().ifEmpty {
                    setOf(com.etched.browser.engineapi.DEFAULT_PROFILE_ID)
                }
                val targetActiveProfile = backup.activeProfileId.takeIf { it in knownProfileIds }
                    ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
                if (restoredProfiles > 0) {
                    restored.add("$restoredProfiles ${if (restoredProfiles == 1) "profile" else "profiles"}")
                }

                // 2. All appearance & behaviour settings (applied before refreshing UI & engine).
                val settingsCount = settingsStore.applyRestoredSnapshotSettings(backup.settings)
                if (settingsCount > 0) {
                    restored.add("$settingsCount settings")
                }

                // 3. Site permissions across all profile contexts.
                val permGrouped = com.etched.browser.browser.sync.DeviceBackupCodec.toSitePermissionRecords(backup.sitePermissions)
                val permCount = engine.sitePermissions.importPermissions(permGrouped)
                if (permCount > 0) {
                    restored.add("$permCount site ${if (permCount == 1) "permission" else "permissions"}")
                }

                // 4. Translation exclusions.
                if (backup.translationLanguageSettings.isNotEmpty() || backup.translationNeverSites.isNotEmpty()) {
                    translationController.applyRestoredExclusions(
                        backup.translationLanguageSettings,
                        backup.translationNeverSites,
                    )
                    val totalTrans = backup.translationLanguageSettings.size + backup.translationNeverSites.size
                    restored.add("$totalTrans translation ${if (totalTrans == 1) "rule" else "rules"}")
                }

                // 5. Web app metadata (icons/launcher shortcuts cannot be restored automatically).
                var waCount = 0
                for (wa in backup.webApps) {
                    val rec = wa.toRecord()
                    if (rec.profileId in knownProfileIds && placesDb.getWebAppById(rec.id) == null) {
                        runCatching {
                            placesDb.insertWebApp(rec)
                            waCount++
                        }
                    }
                }
                if (waCount > 0) {
                    restored.add("$waCount web ${if (waCount == 1) "app" else "apps"} (metadata)")
                    skipped.add("Web app icons & home-screen shortcuts (re-pin from each app)")
                }

                // 6. Open tabs (all profiles, exact order, pinned, desktopMode, active tab) & closed tabs on UI thread.
                val b = placesDb.listBookmarksForProfile(targetActiveProfile)
                val h = placesDb.listHistory(targetActiveProfile, 50)
                val s = placesDb.listShortcuts(targetActiveProfile)
                val tabRestoreLatch = java.util.concurrent.CountDownLatch(1)
                var tabsRestoredCount = 0
                var closedRestoredCount = 0
                runOnUiThread {
                    try {
                        profilesListState = loadedProfiles
                        tabManager.profileContextIdResolver = { pid ->
                            profilesListState.firstOrNull { it.id == pid }?.contextId ?: pid
                        }
                        val activeCtx = loadedProfiles.firstOrNull { it.id == targetActiveProfile }?.contextId ?: targetActiveProfile
                        tabManager.activeProfileId = targetActiveProfile
                        engine.sitePermissions.setActiveContext(activeCtx)
                        settingsStore.update { it.copy(activeProfileId = targetActiveProfile) }
                        applyEngineSettings()
                        bookmarksState = b
                        historyState = h
                        shortcutsState = s
                        tabsRestoredCount = tabManager.restoreFullTabsSnapshot(
                            tabsToRestore = backup.openTabs,
                            knownProfileIds = knownProfileIds,
                            restoredActiveProfileId = targetActiveProfile,
                        )
                        closedRestoredCount = tabManager.restoreClosedTabsSnapshot(
                            items = backup.closedTabs,
                            knownProfileIds = knownProfileIds,
                        )
                        tabManager.attachSelectedIfReady()
                    } finally {
                        tabRestoreLatch.countDown()
                    }
                }
                tabRestoreLatch.await(5, java.util.concurrent.TimeUnit.SECONDS)
                if (tabsRestoredCount > 0) {
                    restored.add("$tabsRestoredCount open ${if (tabsRestoredCount == 1) "tab" else "tabs"}")
                    skipped.add("Open tab back/forward history (not stored in backups)")
                }
                if (closedRestoredCount > 0) {
                    restored.add("$closedRestoredCount recently closed ${if (closedRestoredCount == 1) "tab" else "tabs"}")
                }
                if (backup.extensions.isNotEmpty()) {
                    skipped.add("${backup.extensions.size} AMO ${if (backup.extensions.size == 1) "extension" else "extensions"} (offered for reinstall with confirmation)")
                }
                restored to skipped
            },
            backendFactory = { uri ->
                if (BuildConfig.DEBUG && uri.scheme == "file") {
                    runCatching {
                        val cls = Class.forName("com.etched.browser.sync.SyncDebugHarness")
                        val instance = cls.getField("INSTANCE").get(null)
                        val method = cls.getMethod("createDebugBackend", Uri::class.java)
                        method.invoke(instance, uri) as? com.etched.browser.browser.sync.SyncFolderBackend
                    }.getOrNull() ?: com.etched.browser.browser.sync.SafSyncFolderBackend(applicationContext, uri)
                } else {
                    com.etched.browser.browser.sync.SafSyncFolderBackend(applicationContext, uri)
                }
            },
        )
    }

    /** Bounded host LRU color cache + unified per-tab theme color resolver. */
    private val hostThemeCache by lazy { com.etched.browser.browser.HostThemeColorCache(applicationContext) }
    private val themeColorResolver by lazy {
        com.etched.browser.browser.ThemeColorResolver(
            hostCache = hostThemeCache,
            debugLogger = if (BuildConfig.DEBUG) {
                { msg -> android.util.Log.d("etched.theme", msg) }
            } else {
                null
            },
        )
    }
    /** Geometry-only bottom-bar reports per tab (in-memory; never persisted). */
    private val bottomBarProbeStore by lazy {
        com.etched.browser.browser.BottomBarProbeStore(
            debugLogger = if (BuildConfig.DEBUG) {
                { msg -> android.util.Log.d("etched.bottombar", msg) }
            } else {
                null
            },
        )
    }
    private val pendingThemeSampleRunnables = ArrayList<Runnable>()
    private var themeSettleGeneration = 0L

    /**
     * Shared live backdrop pipeline for every glass surface (pill + overlays).
     * Created lazily on first capture request; nothing runs before first frame.
     */
    private var backdropSourceCreated = false

    private val backdropSource: com.etched.browser.coreui.theme.BackdropSource by lazy {
        com.etched.browser.coreui.theme.BackdropSource(
            capture = { region, maxDim ->
                engine.backdropCapture?.captureRegion(region, maxDim)
            },
            batterySaver = {
                runCatching {
                    getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
                }.getOrDefault(false)
            },
        ).also { source ->
            backdropSourceCreated = true
            source.onPillResult = { ok ->
                if (ok) {
                    pillGlassController.onCaptureSucceeded(System.currentTimeMillis())
                } else if (backdropLifecycle.isForeground && pillGlassController.onCaptureFailed()) {
                    val delayMs = pillGlassController.nextRetryDelayMs()
                    mainHandler.postDelayed({
                        if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = true)
                        }
                    }, delayMs)
                }
                pillBackdropState = pillGlassController.state
            }
            source.onFullResult = { ok ->
                if (ok) {
                    overlayGlassController.onCaptureSucceeded(System.currentTimeMillis())
                } else if (backdropLifecycle.isForeground && overlayGlassController.onCaptureFailed()) {
                    val delayMs = overlayGlassController.nextRetryDelayMs()
                    mainHandler.postDelayed({
                        if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                            backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
                        }
                    }, delayMs)
                }
                overlayBackdropState = overlayGlassController.state
            }
            source.onFullAverage = { overlayBackdropArgb = it }
        }
    }

    private fun fullRegionPx(): com.etched.browser.engineapi.BackdropRegion {
        val w = window.decorView.width.coerceAtLeast(1)
        val h = window.decorView.height.coerceAtLeast(1)
        return com.etched.browser.engineapi.BackdropRegion(0, 0, w, h)
    }

    private fun pillRegionPx(): com.etched.browser.engineapi.BackdropRegion {
        val w = window.decorView.width.coerceAtLeast(1)
        val h = window.decorView.height.coerceAtLeast(1)
        val cropH = (h * 0.16f).toInt().coerceIn(1, h)
        val isTopToolbar = settingsStore.state.value.toolbarPosition ==
            com.etched.browser.browser.ToolbarPosition.TOP
        return if (isTopToolbar) {
            com.etched.browser.engineapi.BackdropRegion(0, 0, w, cropH)
        } else {
            com.etched.browser.engineapi.BackdropRegion(0, h - cropH, w, h)
        }
    }

    /**
     * Current backdrop content identity: a frame is valid only while this is
     * unchanged (same tab, same URL, same theme epoch). Any change nulls the
     * exposed snapshots (tint-only) until a matching capture lands — a stale
     * frame from another tab/page is never shown.
     */
    private fun currentContentKey(): com.etched.browser.coreui.theme.BackdropContentKey {
        val s = settingsStore.state.value
        val epoch = java.util.Objects.hash(
            s.accentIndex, s.useMaterialYou, s.themeMode,
            s.matchActiveTabColors, themeRefreshTick, backdropLifecycleEpoch,
        )
        return com.etched.browser.coreui.theme.BackdropContentKey(
            tabId = tabManager.selectedTabId.value,
            url = runCatching { tabManager.currentState()?.url }.getOrNull(),
            themeEpoch = epoch,
        )
    }

    private fun pillBackdropKey(): com.etched.browser.coreui.theme.BackdropKey {
        val r = pillRegionPx()
        return com.etched.browser.coreui.theme.BackdropKey(currentContentKey(), r.width, r.height)
    }

    private fun fullBackdropKey(): com.etched.browser.coreui.theme.BackdropKey {
        val r = fullRegionPx()
        return com.etched.browser.coreui.theme.BackdropKey(currentContentKey(), r.width, r.height)
    }

    /** Created on first omnibox focus only; null until then (cold start untouched). */
    private var suggestionProvider: RemoteSuggestionProvider? = null

    private fun ensureSuggestionProvider(): RemoteSuggestionProvider =
        suggestionProvider ?: RemoteSuggestionProvider(
            engine.suggestionTransport ?: HttpSuggestionTransport { engine.currentUserAgent() },
        ).also { suggestionProvider = it }

    private fun refreshShortcuts(profileId: String) {
        val updated = placesDb.listShortcuts(profileId)
        runOnUiThread {
            if (activeProfileIdNow() == profileId) shortcutsState = updated
        }
    }

    /** Adds a shortcut unless private/invalid/duplicate. Runs on the IO executor. */
    private fun addShortcut(title: String, rawUrl: String, isPrivate: Boolean, profileId: String = activeProfileIdNow()) {
        if (isPrivate) {
            runOnUiThread {
                toastController.show("Shortcuts aren't available in private tabs")
            }
            return
        }
        val normalized = com.etched.browser.engineapi.ShortcutRules.normalizeUrl(rawUrl)
        if (normalized == null) {
            runOnUiThread {
                toastController.show(
                    message = "Invalid shortcut URL",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
            return
        }
        val record = com.etched.browser.engineapi.ShortcutRecord.create(
            title = title,
            url = normalized,
            nowMs = System.currentTimeMillis(),
        )
        BgExecutors.io.execute {
            val added = placesDb.addShortcut(profileId, record)
            if (added) {
                refreshShortcuts(profileId)
                runOnUiThread {
                    if (activeProfileIdNow() != profileId) return@runOnUiThread
                    toastController.show(
                        message = "Shortcut added",
                        actionLabel = "Undo",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                        onAction = {
                            BgExecutors.io.execute {
                                placesDb.removeShortcut(profileId, record.id)
                                refreshShortcuts(profileId)
                            }
                        },
                    )
                }
            }
        }
    }

    private fun removeShortcutWithUndo(record: com.etched.browser.engineapi.ShortcutRecord, profileId: String = activeProfileIdNow()) {
        BgExecutors.io.execute {
            placesDb.removeShortcut(profileId, record.id)
            refreshShortcuts(profileId)
            runOnUiThread {
                if (activeProfileIdNow() != profileId) return@runOnUiThread
                toastController.show(
                    message = "Shortcut removed",
                    actionLabel = "Undo",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                    onAction = {
                        BgExecutors.io.execute {
                            placesDb.restoreShortcut(profileId, record)
                            refreshShortcuts(profileId)
                        }
                    },
                )
            }
        }
    }

    /** Hardware-keyboard Ctrl+F requests the find bar (nonce per press). */
    private var openFindNonce by mutableIntStateOf(0)

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            event.isCtrlPressed &&
            event.keyCode == android.view.KeyEvent.KEYCODE_F
        ) {
            openFindNonce++
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private var overlaySnapshot by mutableStateOf<Bitmap?>(null)
    private var inAppPipPageSnapshot by mutableStateOf<Bitmap?>(null)
    private var overlayBackdropArgb by mutableStateOf<Int?>(null)
    private var pillBackdropSnapshot by mutableStateOf<Bitmap?>(null)

    /** Identity of the content the exposed snapshots belong to; see [currentContentKey]. */
    private var backdropContentKey by mutableStateOf<com.etched.browser.coreui.theme.BackdropContentKey?>(null)
    private var pillBackdropState by mutableStateOf(GlassBlurState.NONE)
    private var overlayBackdropState by mutableStateOf(GlassBlurState.NONE)
    private var activeScrollY by mutableIntStateOf(0)
    private val pillGlassController = GlassSurfaceController("pill")
    private val overlayGlassController = GlassSurfaceController("overlay")
    private val backdropLifecycle = com.etched.browser.coreui.theme.BackdropLifecycleController()
    private var backdropLifecycleEpoch by mutableIntStateOf(0)
    private var crossWindowBlurListener: java.util.function.Consumer<Boolean>? = null
    private var overlayCaptureSeq = 0L
    private var pillCaptureSeq = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pillCaptureRunnable: Runnable? = null
    private var clearInAppPipRunnable: Runnable? = null
    private var themeRefreshTick by mutableStateOf(0)
    private var pendingExternalUri by mutableStateOf<String?>(null)
    private var wallpaperColorsListener: WallpaperManager.OnColorsChangedListener? = null
    private var bookmarksState by mutableStateOf<List<BookmarkRecord>>(emptyList())
    private var historyState by mutableStateOf<List<HistoryRecord>>(emptyList())
    private var shortcutsState by mutableStateOf<List<com.etched.browser.engineapi.ShortcutRecord>>(emptyList())
    private var downloadsState by mutableStateOf<List<DownloadItem>>(emptyList())
    private var legacyDownloadItems: List<DownloadItem> = emptyList()
    private var downloadManagerInstance: DownloadManager? = null
    private var downloadNetworkMonitor: DownloadNetworkMonitor? = null
    private var pendingDownloadConfirm by mutableStateOf<ExternalDownloadRequest?>(null)
    private var duplicateDownloadPrompt by mutableStateOf<DuplicatePrompt?>(null)
    private var pendingApkOpen by mutableStateOf<Pair<DownloadItem, Uri>?>(null)
    private var openDownloadsNonce by mutableIntStateOf(0)
    private var activeLinkPeek by mutableStateOf<LinkPeekRequest?>(null)
    private var castRoutesState by mutableStateOf<List<CastRouteInfo>>(emptyList())
    private var inAppPipActive by mutableStateOf(false)
    private val inAppPipState = MutableStateFlow(false)
    private var videoOnlyPresentation by mutableStateOf(false)
    private var pipRestorationCoverActive by mutableStateOf(false)
    private var openUpdateSheetSignal by mutableIntStateOf(0)
    private var openChangelogSignal by mutableIntStateOf(0)
    private var showUnknownSourcesDialog by mutableStateOf(false)
    private val toastController = com.etched.browser.coreui.overlays.GlassToastController()
    private val downloadToastCoalescer = com.etched.browser.coreui.overlays.DownloadToastCoalescer()
    private var notifPermissionRequested = false
    private val mediaScope = MainScope()
    private val mediaCommandGateway = MediaCommandGateway()
    private lateinit var pipController: MainActivityPictureInPictureController

    private val requestNotifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    private val unknownSourcesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            updaterManager?.onHostResumed()
        }

    private val updaterEffectiveEnabled: Boolean =
        com.etched.browser.browser.updater.UpdaterConfig.isUpdaterAllowedForApplicationId(
            buildFlagEnabled = BuildConfig.UPDATER_ENABLED,
            applicationId = BuildConfig.APPLICATION_ID,
        )

    private val updaterManager: com.etched.browser.browser.updater.AppUpdaterManager? by lazy {
        if (!updaterEffectiveEnabled) {
            null
        } else {
            val debugMockProvider: () -> String? = if (BuildConfig.DEBUG) {
                {
                    runCatching {
                        val hook = Class.forName("com.etched.browser.updater.UpdaterDebugHook")
                        val instance = hook.getField("INSTANCE").get(null)
                        val method = hook.getMethod("mockBaseUrl", Context::class.java)
                        method.invoke(instance, applicationContext) as? String
                    }.getOrNull()
                }
            } else {
                { null }
            }
            com.etched.browser.browser.updater.AppUpdaterManager(
                appContext = applicationContext,
                updaterEnabled = true,
                installedVersionName = BuildConfig.VERSION_NAME,
                installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
                settingsStore = settingsStore,
                isNetworkMetered = {
                    getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true
                },
                notifications = com.etched.browser.browser.updater.UpdateNotifications(
                    context = applicationContext,
                    iconResId = R.drawable.ic_launcher_monochrome,
                    launchIntentFactory = {
                        Intent(applicationContext, MainActivity::class.java).apply {
                            action = com.etched.browser.browser.updater.UpdateNotifications.actionOpenUpdate(packageName)
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                    },
                ),
                debugMockBaseUrlProvider = debugMockProvider,
                onUnknownSourcesPermissionNeeded = { showUnknownSourcesDialog = true },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED &&
                        !notifPermissionRequested
                    ) {
                        notifPermissionRequested = true
                        requestNotifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onToast = { msg -> toastController.show(msg) },
            )
        }
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY -> {
                    val ms = engine.media.state.value
                    val liveOwner = ms?.let { ownerKeyFrom(it) }
                    if (ms != null && mediaCommandGateway.canDispatchCommand(liveOwner, liveOwner, ms.isActive)) {
                        if (ms.isPlaying) engine.media.pause() else engine.media.play()
                    }
                }
                ACTION_PIP_NEXT -> {
                    val ms = engine.media.state.value
                    val liveOwner = ms?.let { ownerKeyFrom(it) }
                    if (ms != null && mediaCommandGateway.canDispatchCommand(liveOwner, liveOwner, ms.isActive)) {
                        engine.media.nextTrack()
                    }
                }
            }
        }
    }

    private val exportBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
            if (uri != null) exportBookmarksTo(uri)
        }
    private val importBookmarksLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBookmarksFrom(uri)
        }
    private val syncFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
                pendingSyncTreeUri = uri
                syncManager.inspectFolder(uri) { result ->
                    runOnUiThread { pendingSyncInspect = result }
                }
            }
        }

    private fun exportBookmarksTo(uri: Uri) {
        BgExecutors.io.execute {
            val ok = runCatching {
                val html = BookmarksHtml.export(
                    placesDb.listBookmarksForProfile(com.etched.browser.engineapi.DEFAULT_PROFILE_ID),
                )
                val stream = contentResolver.openOutputStream(uri, "wt")
                    ?: throw java.io.IOException("Unable to open output stream")
                stream.use { it.write(html.toByteArray()) }
            }.isSuccess
            runOnUiThread {
                if (!ok) {
                    toastController.show(
                        message = "Export failed",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                        isError = true,
                    )
                }
            }
        }
    }

    private fun importBookmarksFrom(uri: Uri) {
        val pid = activeProfileIdNow()
        BgExecutors.io.execute {
            val added = runCatching {
                val stream = contentResolver.openInputStream(uri)
                    ?: throw java.io.IOException("Unable to open input stream")
                val html = stream.use { BookmarksHtml.readBoundedUtf8(it) }
                placesDb.importBookmarks(pid, BookmarksHtml.parse(html))
            }.getOrNull()
            val updated = placesDb.listBookmarksForProfile(pid)
            runOnUiThread {
                if (activeProfileIdNow() == pid) bookmarksState = updated
                val failed = added == null
                val msg = if (failed) "Import failed" else "Imported $added bookmark${if (added == 1) "" else "s"}"
                toastController.show(
                    message = msg,
                    kind = if (failed) com.etched.browser.coreui.overlays.GlassToastKind.ERROR else com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                    isError = failed,
                )
            }
        }
    }

    @Volatile private var securityPromptActive: Boolean = false

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (com.etched.browser.engineapi.WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = securityPromptActive,
                flags = ev.flags,
                sdkInt = Build.VERSION.SDK_INT,
            )
        ) {
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
            )
            DebugOverlayWatcher.install(this)
        }

        Trace.beginSection("etched.shell")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching {
                val wm = WallpaperManager.getInstance(applicationContext)
                val listener = WallpaperManager.OnColorsChangedListener { _, _ ->
                    themeRefreshTick++
                    pillGlassController.invalidate()
                    overlayGlassController.invalidate()
                    pillBackdropState = pillGlassController.state
                    overlayBackdropState = overlayGlassController.state
                    schedulePillBackdropCapture(60L)
                }
                wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
                wallpaperColorsListener = listener
            }
        }
        settingsStore = BrowserSettingsStore(applicationContext)
        if (settingsStore.state.value.themeMode == com.etched.browser.browser.ThemeMode.BLACK) {
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        }
        engine = GeckoEngine(applicationContext, BuildConfig.DEBUG)
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            engine.onRootWindowInsetsChanged(insets)
            ViewCompat.onApplyWindowInsets(v, insets)
        }
        engine.setOnMainViewReadyListener {
            tabManager.attachSelectedIfReady()
        }
        engine.onBackdropSurfaceChanged = { widthPx, heightPx, surfaceValid ->
            runOnUiThread {
                if (surfaceValid && widthPx > 0 && heightPx > 0) {
                    backdropLifecycle.onSurfaceSizeChanged(widthPx, heightPx)
                } else {
                    backdropLifecycle.onSurfaceDestroyed()
                }
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                maybeDispatchResumeBackdropCapture()
            }
        }
        pipController = MainActivityPictureInPictureController(
            activity = this,
            engine = engine,
            isInAppPip = { inAppPipState.value },
            isVideoOnlyPresentation = { videoOnlyPresentation },
            setVideoOnlyPresentation = { videoOnlyPresentation = it },
            onRestorationCoverChanged = { pipRestorationCoverActive = it },
            onExitedSystemPip = {
                clearInAppPipState()
            },
            onPipActiveChanged = { inPip ->
                val ms = engine.media.state.value
                val liveOwner = ms?.let { ownerKeyFrom(it) }
                if (inPip) {
                    mediaCommandGateway.arbiter.enterExplicitPip(liveOwner)
                } else {
                    val restoredBg = mediaCommandGateway.arbiter.exitExplicitPip { bg ->
                        val cur = engine.media.state.value
                        cur != null && cur.isActive && !cur.isPrivate && ownerKeyFrom(cur) == bg
                    }
                    if (restoredBg == null) {
                        MediaPlaybackService.stop(this@MainActivity)
                    }
                }
            },
            togglePlayAction = ACTION_PIP_TOGGLE_PLAY,
            nextTrackAction = ACTION_PIP_NEXT,
        )
        engine.onViewportTouchUp = {
            backdropSource.onScrollEvent()
            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = false)
        }
        engine.onActiveScrollChanged = { _, scrollY ->
            activeScrollY = scrollY
            backdropSource.onScrollEvent()
            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = false)
        }
        MediaPlaybackService.ownerValidator = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)
        }
        MediaPlaybackService.onTogglePlayPause = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                if (ms?.isPlaying == true) engine.media.pause() else engine.media.play()
            }
        }
        MediaPlaybackService.onPlayCallback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.play()
            }
        }
        MediaPlaybackService.onPauseCallback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.pause()
            }
        }
        MediaPlaybackService.onNextTrack = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.nextTrack()
            }
        }
        MediaPlaybackService.onPreviousTrack = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.previousTrack()
            }
        }
        MediaPlaybackService.onSeekToCallback = { captured, requestedMs ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            val validatedMs = mediaCommandGateway.validateSeekTargetMs(
                capturedOwner = captured,
                liveOwner = live,
                isLiveActive = ms?.isActive == true,
                requestedPosMs = requestedMs,
            )
            if (validatedMs != null) {
                engine.media.seekTo(validatedMs)
            }
        }
        MediaPlaybackService.onStopPlayback = { captured ->
            val ms = engine.media.state.value
            val live = ms?.let { ownerKeyFrom(it) }
            if (mediaCommandGateway.canDispatchCommand(captured, live, isLiveActive = ms?.isActive == true)) {
                engine.media.stop()
            }
            mediaCommandGateway.clearOnTeardown()
        }
        MediaPlaybackService.onTeardownEnginePlayback = {
            engine.media.stop()
            mediaCommandGateway.clearOnTeardown()
        }
        engine.onOpenExtensionOptionsPage = { extId, url ->
            runOnUiThread { openExtensionOptions(extId, url) }
        }
        engine.onClearExtensionHistory = { sinceMs ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                if (sinceMs <= 0L) placesDb.clearHistory(pid) else placesDb.clearHistorySince(pid, sinceMs)
                val updated = placesDb.listHistory(pid)
                runOnUiThread {
                    if (activeProfileIdNow() == pid) historyState = updated
                }
            }
        }
        engine.onClearExtensionDownloads = {
            downloadManagerInstance?.clearFinished()
        }
        engine.onExternalUriRequested = { uri ->
            runOnUiThread { pendingExternalUri = uri }
        }

        val pipFilter = IntentFilter().apply {
            addAction(ACTION_PIP_TOGGLE_PLAY)
            addAction(ACTION_PIP_NEXT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, pipFilter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, pipFilter)
        }
        tabStore = TabStore(filesDir)
        thumbnailStore = ThumbnailStore(cacheDir)
        blurredThumbnailCache = com.etched.browser.browser.BlurredThumbnailCache()
        faviconStore = FaviconStore(
            cacheDir = cacheDir,
            canFetch = { engine.isStarted },
            fetcher = { url, origin, isPrivate -> engine.fetchFavicon(url, origin, isPrivate) },
            userAgentProvider = { engine.currentUserAgent() },
        )
        downloadStore = DownloadStore(filesDir)
        filterRuleStore = FilterRuleStore(
            applicationContext,
            filesDir,
            userAgentProvider = { engine.currentUserAgent() },
        )
        filterRuleStore.loadAsync { compiled ->
            engine.settings.updateFilterRules(
                compiled.blockedDomains,
                compiled.blockedPatterns,
                compiled.allowlistedHosts,
            )
        }
        tabManager = TabManager(
            engine = engine,
            store = tabStore,
            thumbnails = thumbnailStore,
            settings = settingsStore,
            themeResolver = themeColorResolver,
            blurredThumbnails = blurredThumbnailCache,
            bottomBarStore = bottomBarProbeStore,
            faviconStore = faviconStore,
            onNavigationSettledTrigger = { settledTabId, settledUrl ->
                scheduleThemeSettleSampling(
                    tabId = settledTabId,
                    url = settledUrl,
                    includeSeries = !com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(settledUrl),
                )
            },
            onFirstContentPaint = {
                window.decorView.postDelayed({ captureCurrentThumbnail() }, 450L)
                schedulePillBackdropCapture(80L)
                val activeId = tabManager.selectedTabId.value
                val activeUrl = tabManager.currentState()?.url ?: "about:blank"
                if (activeId != null) {
                    scheduleThemeSettleSampling(
                        tabId = activeId,
                        url = activeUrl,
                        includeSeries = !com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(activeUrl),
                    )
                }
            },
            onVisitRecorded = { visitProfileId, url, title ->
                placesDb.recordVisit(visitProfileId, url, title)
                val updatedHistory = placesDb.listHistory(visitProfileId, 50)
                runOnUiThread {
                    if (activeProfileIdNow() == visitProfileId) {
                        historyState = updatedHistory
                    }
                }
                schedulePillBackdropCapture(100L)
            },
            onDownload = { url, fileName, bytes ->
                // Legacy fallback (engine now calls onExternalDownload); route into the native manager.
                handleExternalDownloadRequest(
                    ExternalDownloadRequest(
                        requestId = UUID.randomUUID().toString(),
                        tabId = runCatching { tabManager.currentState()?.tabId }.getOrNull().orEmpty(),
                        url = url,
                        filename = fileName,
                        totalBytes = bytes,
                        isPrivate = runCatching { tabManager.currentState()?.isPrivate == true }.getOrDefault(false),
                    )
                )
            },
            onExternalDownloadCallback = { request ->
                handleExternalDownloadRequest(request)
            },
            onTabClosedForDownloads = { tabId ->
                downloadManagerInstance?.cancelTransfersForTab(tabId)
            },
            onLinkLongPressCallback = { req ->
                captureOverlayAndThumbnail()
                activeLinkPeek = req
                engine.openLinkPeek(req.url, isPrivate = tabManager.currentState()?.isPrivate == true)
            },
        )
        translationController = com.etched.browser.browser.TranslationController(
            engine = engine.translations,
            settingsStore = settingsStore,
            sessionPageTranslation = tabManager::sessionPageTranslation,
            navigateReplacingHistory = tabManager::navigateReplacingHistory,
            isNetworkMetered = {
                getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true
            },
            onToast = { msg -> toastController.show(msg) },
        )
        tabManager.translationController = translationController
        if (BuildConfig.DEBUG) {
            runCatching {
                val rec = Class.forName("com.etched.browser.progress.ProgressDebugRecorder")
                val instance = rec.getField("INSTANCE").get(null)
                val recordMethod = rec.getMethod(
                    "record",
                    String::class.java,
                    com.etched.browser.engineapi.PageLoadEvent::class.java,
                    Boolean::class.javaPrimitiveType,
                    com.etched.browser.engineapi.LoadProgressPhase::class.java,
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                )
                tabManager.setProgressDebugObserver { tabId, event, isSelected, result ->
                    recordMethod.invoke(
                        instance,
                        tabId,
                        event,
                        isSelected,
                        result.phase,
                        result.progress,
                        result.visible,
                    )
                }
            }
        }

        mediaScope.launch {
            combine(
                engine.media.state,
                settingsStore.state,
                tabManager.selectedTabId,
                inAppPipState,
            ) { ms, s, activeTabId, inApp ->
                listOf(ms, s, activeTabId, inApp)
            }.collect { values ->
                val ms = values[0] as MediaPlaybackState?
                val s = values[1] as BrowserSettings
                val activeTabId = values[2] as String?
                val inApp = values[3] as Boolean
                if (inApp) {
                    if (ms?.isPrivate == true) {
                        clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                        clearInAppPipState()
                    } else if (ms == null || !ms.isActive || !ms.hasVideo) {
                        if (clearInAppPipRunnable == null) {
                            val r = Runnable {
                                clearInAppPipRunnable = null
                                val cur = engine.media.state.value
                                if (inAppPipState.value && (cur == null || cur.isPrivate || !cur.isActive || !cur.hasVideo)) {
                                    clearInAppPipState()
                                }
                            }
                            clearInAppPipRunnable = r
                            mainHandler.postDelayed(r, 450L)
                        }
                    } else {
                        clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                        clearInAppPipRunnable = null
                    }
                } else {
                    clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
                    clearInAppPipRunnable = null
                }
                val rawSnapshot = buildServiceSnapshot(ms)
                val published = mediaCommandGateway.publishOrClear(
                    snapshot = rawSnapshot,
                    backgroundEnabled = s.backgroundAudioEnabled,
                    isPipActive = videoOnlyPresentation || inApp,
                )
                if (published != null && s.backgroundAudioEnabled && !published.owner.isPrivate) {
                    if (published.isPlaying) {
                        maybeRequestNotificationPermission()
                    }
                    MediaPlaybackService.syncSnapshot(this@MainActivity, published)
                } else if ((!videoOnlyPresentation && !inApp) || ms?.isPrivate == true || ms == null || !ms.isActive) {
                    MediaPlaybackService.stop(this@MainActivity)
                }
                pipController.updateParams(ms, activeTabId)
            }
        }

        tabManager.loadInitialSnapshotAsync { selected ->
            tabManager.attachSelectedIfReady()
            thumbnailStore.preloadAsync(tabManager.tabs.value.map { it.id })
            handleViewIntent(intent)
        }

        BgExecutors.io.execute {
            val initialPid = settingsStore.state.value.activeProfileId
            val loadedProfiles = placesDb.listProfiles()
            val resolvedPid = initialPid
                .takeIf { id -> loadedProfiles.any { it.id == id } }
                ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            val b = placesDb.listBookmarksForProfile(resolvedPid)
            val h = placesDb.listHistory(resolvedPid, 50)
            // One-time migration: legacy pinned shortcuts seed the Default profile only.
            val pinnedSeed = settingsStore.state.value.pinnedShortcuts
            if (pinnedSeed.isNotEmpty()) {
                placesDb.seedShortcutsIfEmpty(
                    com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    pinnedSeed.mapNotNull { url ->
                        com.etched.browser.engineapi.ShortcutRules.normalizeUrl(url)?.let { normalized ->
                            com.etched.browser.engineapi.ShortcutRecord.create(
                                title = com.etched.browser.engineapi.UrlParser.displayHost(normalized),
                                url = normalized,
                                nowMs = 0L,
                            )
                        }
                    },
                )
            }
            val shortcuts = placesDb.listShortcuts(resolvedPid)
            val d = downloadStore.readDownloads()
            runOnUiThread {
                profilesListState = loadedProfiles
                if (activeProfileIdNow() == resolvedPid) {
                    bookmarksState = b
                    historyState = h
                    shortcutsState = shortcuts
                }
                legacyDownloadItems = d.map { rec ->
                    DownloadItem(
                        id = rec.id,
                        url = rec.url,
                        filename = rec.fileName,
                        totalBytes = rec.bytesTotal,
                        bytesDownloaded = rec.bytesTotal.coerceAtLeast(0L),
                        status = if (rec.completed) DownloadStatus.COMPLETE else DownloadStatus.QUEUED,
                    )
                }
                downloadsState = legacyDownloadItems
            }
        }

        setContent {
            val settings by settingsStore.state.collectAsState()
            val tabs by tabManager.tabs.collectAsState()
            val webAppManifestsMap by tabManager.webAppManifests.collectAsState()
            val selectedId by tabManager.selectedTabId.collectAsState()
            LaunchedEffect(selectedId) {
                activeScrollY = engine.currentActiveScrollY()
            }
            val runtimeMap by tabManager.runtimeStates.collectAsState()
            val closedTabs by tabManager.closedTabs.collectAsState()
            val archivedTabs by tabManager.archivedTabs.collectAsState()
            val undoTab by tabManager.undoBannerTab.collectAsState()
            val extensions by engine.extensions.extensions.collectAsState()
            val extensionIcons by engine.extensionIcons.collectAsState()
            val pendingPrompt by engine.extensions.pendingPrompt.collectAsState()
            val extensionInstallEvent by engine.extensions.installEvents.collectAsState()
            val sitePermissions by engine.sitePermissions.permissions.collectAsState()
            val pendingPermPrompt by engine.sitePermissions.pendingPrompt.collectAsState()
            val blockedRequests by engine.blockedRequests.collectAsState()
            val permissionRadarLog by engine.permissionRadarLog.collectAsState()
            val filterConfig by filterRuleStore.config.collectAsState()
            val syncingRemoteIds by filterRuleStore.syncingListIds.collectAsState()
            val popupTitle by engine.extensions.activePopupTitle.collectAsState()
            val tabActions by engine.extensions.tabActions.collectAsState()
            val extensionProcessDisabled by engine.extensions.extensionProcessDisabled.collectAsState()
            LaunchedEffect(extensionProcessDisabled) {
                if (extensionProcessDisabled) {
                    toastController.show(
                        message = "Extensions paused",
                        actionLabel = "Restart",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                        onAction = { engine.extensions.restartExtensionProcess() },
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
                pendingDownloadConfirm != null ||
                duplicateDownloadPrompt != null ||
                pendingApkOpen != null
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
            val isBookmarked = bookmarksState.any { it.url == currentState.url }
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

            val translationTabStates by translationController.tabStates.collectAsState()
            val translationSupported by translationController.isOnDeviceSupported.collectAsState()
            val translationLanguages by translationController.onDeviceLanguages.collectAsState()
            val translationModels by translationController.models.collectAsState()
            val translationLangSettings by translationController.languageSettings.collectAsState()
            val translationNeverSites by translationController.neverTranslateSites.collectAsState()
            val activeTranslationTabState = selectedId?.let { translationTabStates[it] }
                ?: com.etched.browser.browser.TranslationSession(
                    isPrivate = currentState.isPrivate,
                    originalUrl = currentState.url,
                    pageUrl = currentState.url,
                )

            val updater = updaterManager
            val updaterStateValue = updater?.state?.collectAsState()?.value
                ?: com.etched.browser.browser.updater.UpdateState.Idle
            val updaterBannerRelease = updater?.bannerRelease?.collectAsState()?.value
            val updaterLastCheckedMs = updater?.lastCheckedAtMs?.collectAsState()?.value ?: 0L
            val updaterHasPending = updater?.hasPendingUpdate?.collectAsState()?.value ?: false
            val updaterShowWhatsNew = updater?.showWhatsNewBanner?.collectAsState()?.value ?: false
            val updaterLaunchToastRelease = updater?.launchToastRelease?.collectAsState()?.value
            val updaterSkippedVersion = updater?.skippedVersionFlow?.collectAsState()?.value
            val updaterFreshInstall = updater?.isFirstLaunchFreshInstall?.collectAsState()?.value ?: false

            LaunchedEffect(updaterShowWhatsNew) {
                if (updaterShowWhatsNew && updater != null) {
                    updater.dismissWhatsNewBanner()
                    toastController.show(
                        message = getString(
                            com.etched.browser.coreui.R.string.updater_whats_new_toast,
                            BuildConfig.VERSION_NAME,
                        ),
                        actionLabel = getString(com.etched.browser.coreui.R.string.updater_whats_new_action),
                        onAction = { openChangelogSignal++ },
                    )
                }
            }

            val syncUiState by syncManager.uiState.collectAsState()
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
                    bookmarks = bookmarksState,
                    isBookmarked = isBookmarked,
                    history = historyState,
                    downloads = downloadsState,
                    shortcuts = shortcutsState,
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
                    castRoutes = castRoutesState,
                    isInPipMode = videoOnlyPresentation,
                    isInAppPip = inAppPipActive,
                    isRestorationCoverVisible = pipRestorationCoverActive,
                    activeLinkPeek = activeLinkPeek,
                    peekState = peekState,
                    pendingDownloadConfirm = pendingDownloadConfirm,
                    duplicateDownloadPrompt = duplicateDownloadPrompt,
                    openDownloadsNonce = openDownloadsNonce,
                    openFindNonce = openFindNonce,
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
                        pendingSyncTreeUri = null
                        pendingSyncInspect = null
                        pendingWebDavConfig = null
                        syncManager.setBackendKind(kind)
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
                        val uri = pendingSyncTreeUri
                        if (uri == null) {
                            cb("Pick a sync folder first.")
                        } else {
                            syncManager.completeSetup(uri, pass) { res ->
                                runOnUiThread {
                                    if (res.isSuccess) {
                                        pendingSyncTreeUri = null
                                        pendingSyncInspect = null
                                        cb(null)
                                    } else {
                                        cb(res.exceptionOrNull()?.message ?: "Setup failed.")
                                    }
                                }
                            }
                        }
                    },
                    onAttachFolder = { cb ->
                        val uri = pendingSyncTreeUri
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
                                            pendingSyncTreeUri = null
                                            pendingSyncInspect = null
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
                        syncManager.unlockWithPassphrase(pass) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    },
                    onUnlockDifferentVault = { pass, cb ->
                        syncManager.unlockDifferentVault(pass) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    },
                    onConfirmMergeDifferentVault = { cb ->
                        syncManager.confirmMergeDifferentVault { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    pendingSyncTreeUri = null
                                    pendingSyncInspect = null
                                    pendingWebDavConfig = null
                                }
                                cb(res.exceptionOrNull()?.message)
                            }
                        }
                    },
                    onCancelDifferentVault = {
                        pendingSyncTreeUri = null
                        pendingSyncInspect = null
                        pendingWebDavConfig = null
                        syncManager.cancelDifferentVault()
                    },
                    onConfirmRestoreDevice = { selectedId, cb ->
                        syncManager.confirmRestoreDevice(selectedId) { res ->
                            runOnUiThread {
                                if (res.isSuccess) {
                                    pendingWebDavConfig?.let { cfg ->
                                        if (syncManager.uiState.value.backendState(
                                                com.etched.browser.browser.sync.SyncBackendKind.WEBDAV,
                                            ).enabled
                                        ) {
                                            webDavCredentialStore.save(cfg)
                                            pendingWebDavConfig = null
                                        }
                                    }
                                    pendingSyncTreeUri = null
                                    pendingSyncInspect = null
                                }
                                cb(res.exceptionOrNull()?.message)
                            }
                        }
                    },
                    onCancelRestoreJoin = {
                        pendingSyncTreeUri = null
                        pendingSyncInspect = null
                        pendingWebDavConfig = null
                        syncManager.cancelRestoreJoin()
                    },
                    onPreviewFolderRestore = { pass, cb ->
                        val uri = pendingSyncTreeUri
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
                    onDismissShortcutRestore = { syncManager.clearShortcutRestorePrompt() },
                    onClearRestoreSummary = { syncManager.clearRestoreSummary() },
                    onClearNotice = { syncManager.clearNoticeMessage() },
                    onRemoveDevice = { devId, cb ->
                        syncManager.removeDevice(devId) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    },
                    onDisconnectBackend = { kind, deleteRemote, cb ->
                        syncManager.disconnectBackend(kind, deleteRemote) { res ->
                            runOnUiThread {
                                if (kind == com.etched.browser.browser.sync.SyncBackendKind.FOLDER) {
                                    pendingSyncTreeUri = null
                                    pendingSyncInspect = null
                                } else {
                                    pendingWebDavConfig = null
                                }
                                cb(res.exceptionOrNull()?.message)
                            }
                        }
                    },
                    onChangePassphrase = { oldP, newP, cb ->
                        syncManager.changePassphrase(oldP, newP) { res ->
                            runOnUiThread { cb(res.exceptionOrNull()?.message) }
                        }
                    },
                    onSyncNow = { syncManager.syncNow() },
                    onSetToggle = { k, v -> syncManager.setToggle(k, v) },
                    onSetDeviceName = { name -> syncManager.setDeviceName(name) },
                    onSendTabToDevice = { devId ->
                        val st = tabManager.currentState()
                        val isDefaultProfile = settingsStore.state.value.activeProfileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID
                        if (!isDefaultProfile) {
                            toastController.show(
                                "Send to device is available only in the Default profile",
                                kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                            )
                        } else if (st != null && !st.isPrivate) {
                            syncManager.sendTabToDevice(devId, st.url, st.title)
                            toastController.show("Sent to device", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                        }
                    },
                    onConsumeIncomingTab = { id -> syncManager.consumeIncomingTab(id) },
                    onDismissIncomingTab = { id -> syncManager.dismissIncomingTab(id) },
                    onTurnOff = { deleteRemote, cb ->
                        syncManager.turnOff(deleteRemote) { res ->
                            runOnUiThread {
                                pendingSyncTreeUri = null
                                pendingSyncInspect = null
                                cb(res.exceptionOrNull()?.message)
                            }
                        }
                    },
                    pendingFolderInspect = pendingSyncInspect,
                    onClearPendingFolder = {
                        pendingSyncTreeUri = null
                        pendingSyncInspect = null
                    },
                ),
                profilesState = com.etched.browser.coreui.screens.ShellProfilesState(
                    profiles = profilesListState,
                    activeProfileId = settings.activeProfileId,
                    singleProfileMode = settings.singleProfileMode,
                ),
                profilesCallbacks = com.etched.browser.coreui.screens.ShellProfilesCallbacks(
                    onSwitchProfile = { profileId ->
                        switchActiveProfile(profileId)
                    },
                    onCreateProfile = { name, colorIdx, icon, emoji ->
                        BgExecutors.io.execute {
                            val created = placesDb.createProfile(name, colorIdx, icon, emoji)
                            val all = placesDb.listProfiles()
                            runOnUiThread {
                                profilesListState = all
                                if (settingsStore.state.value.singleProfileMode) {
                                    settingsStore.update { it.copy(singleProfileMode = false) }
                                }
                                switchActiveProfile(created.id)
                            }
                        }
                    },
                    onRenameProfile = { profileId, name, colorIdx, icon, emoji ->
                        BgExecutors.io.execute {
                            placesDb.updateProfile(profileId, name, colorIdx, icon, emoji)
                            val all = placesDb.listProfiles()
                            runOnUiThread { profilesListState = all }
                        }
                    },
                    onDeleteProfile = { profileId ->
                        if (profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return@ShellProfilesCallbacks
                        val targetCtx = profilesListState.firstOrNull { it.id == profileId }?.contextId ?: profileId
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
                                profilesListState = all
                                webAppsListState = remainingApps
                                webAppIconsState = webAppIconsState.filterKeys { k -> removedApps.none { it.id == k } }
                                if (settingsStore.state.value.activeProfileId == profileId) {
                                    switchActiveProfile(com.etched.browser.engineapi.DEFAULT_PROFILE_ID)
                                }
                                toastController.show("Profile deleted", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                            }
                        }
                    },
                    onSetSingleProfileMode = { enabled ->
                        settingsStore.update { it.copy(singleProfileMode = enabled) }
                    },
                ),
                webAppsState = run {
                    val activeProfileId = settings.activeProfileId
                    val curManifest = selectedId?.let { webAppManifestsMap[it] }
                        ?.takeIf { !(tabManager.currentState()?.isPrivate ?: false) }
                    val curInstalled = if (curManifest != null) {
                        webAppsListState.firstOrNull {
                            it.profileId == activeProfileId && it.startUrl == curManifest.startUrl
                        }
                    } else {
                        val curUrl = tabManager.currentState()?.url.orEmpty()
                        if (curUrl.startsWith("http", ignoreCase = true) && !(tabManager.currentState()?.isPrivate ?: false)) {
                            webAppsListState.firstOrNull {
                                it.profileId == activeProfileId &&
                                    com.etched.browser.browser.WebAppManifestValidator.isInScope(curUrl, it)
                            }
                        } else {
                            null
                        }
                    }
                    com.etched.browser.coreui.screens.ShellWebAppsState(
                        installedApps = webAppsListState,
                        appIcons = webAppIconsState,
                        currentTabManifest = curManifest,
                        currentTabInstalledApp = curInstalled,
                        pendingInstall = pendingWebAppInstallState,
                        pendingSiteShortcut = pendingSiteShortcutState,
                    )
                },
                webAppsCallbacks = com.etched.browser.coreui.screens.ShellWebAppsCallbacks(
                    onRequestInstall = {
                        val st = tabManager.currentState() ?: return@ShellWebAppsCallbacks
                        if (st.isPrivate) return@ShellWebAppsCallbacks
                        val manifest = webAppManifestsMap[st.tabId] ?: return@ShellWebAppsCallbacks
                        val profile = profilesListState.firstOrNull { it.id == settingsStore.state.value.activeProfileId }
                            ?: profilesListState.first()
                        val pageCandidates = tabManager.pageIconCandidates(st.tabId)
                        val ua = engine.currentUserAgent().orEmpty()
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        BgExecutors.io.execute {
                            val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                                candidates = manifest.icons,
                                requireHttps = manifest.origin.startsWith("https://"),
                                userAgent = ua,
                                pageCandidates = pageCandidates,
                                pageUrl = st.url,
                            )
                            val rawBmp = fetched?.first
                            val maskable = fetched?.second ?: false
                            val preview = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                                raw = rawBmp,
                                label = manifest.shortName.ifBlank { manifest.name },
                                backgroundColorArgb = manifest.backgroundColorArgb ?: manifest.themeColorArgb,
                                isMaskable = maskable,
                                canvasSizePx = canvasPx,
                            )
                            runOnUiThread {
                                pendingWebAppRawIcon = rawBmp
                                pendingWebAppIconMaskable = maskable
                                pendingWebAppInstallState = com.etched.browser.coreui.screens.PendingWebAppInstall(
                                    manifest = manifest,
                                    profile = profile,
                                    previewIcon = preview,
                                )
                            }
                        }
                    },
                    onConfirmInstall = { customName ->
                        val pending = pendingWebAppInstallState ?: return@ShellWebAppsCallbacks
                        val rawIcon = pendingWebAppRawIcon
                        val isMaskable = pendingWebAppIconMaskable
                        pendingWebAppInstallState = null
                        pendingWebAppRawIcon = null
                        val manifest = pending.manifest
                        val profile = pending.profile
                        val appId = com.etched.browser.browser.WebAppManifestValidator.appIdFor(profile.id, manifest.startUrl)
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        val adaptive = pending.previewIcon ?: com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                            raw = rawIcon,
                            label = customName,
                            backgroundColorArgb = manifest.backgroundColorArgb ?: manifest.themeColorArgb,
                            isMaskable = isMaskable,
                            canvasSizePx = canvasPx,
                        )
                        BgExecutors.io.execute {
                            if (placesDb.findWebAppByStartUrl(profile.id, manifest.startUrl) != null) {
                                runOnUiThread {
                                    toastController.show("App already installed", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                                }
                                return@execute
                            }
                            val savedPath = com.etched.browser.browser.WebAppIconFetcher.saveIconPng(filesDir, appId, adaptive).orEmpty()
                            val record = com.etched.browser.engineapi.WebAppRecord(
                                id = appId,
                                profileId = profile.id,
                                name = customName.take(64),
                                shortName = customName.take(24),
                                startUrl = manifest.startUrl,
                                scope = manifest.scope,
                                origin = manifest.origin,
                                display = manifest.display,
                                orientation = manifest.orientation,
                                themeColorArgb = manifest.themeColorArgb,
                                backgroundColorArgb = manifest.backgroundColorArgb,
                                iconPath = savedPath,
                                createdAtMs = System.currentTimeMillis(),
                            )
                            placesDb.insertWebApp(record)
                            val pinned = com.etched.browser.browser.WebAppShortcuts.pinWebAppShortcut(
                                context = applicationContext,
                                app = record,
                                iconBitmap = adaptive,
                                trampolineActivityClass = MainActivity::class.java,
                            )
                            val allApps = placesDb.listAllWebApps()
                            runOnUiThread {
                                webAppsListState = allApps
                                webAppIconsState = webAppIconsState + (appId to adaptive)
                                toastController.show(
                                    if (pinned) "Installed ${record.name}" else "Saved ${record.name} in Web apps",
                                    kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                                )
                            }
                        }
                    },
                    onDismissInstall = {
                        pendingWebAppInstallState = null
                        pendingWebAppRawIcon = null
                    },
                    onRequestCreateSiteShortcut = {
                        val st = tabManager.currentState() ?: return@ShellWebAppsCallbacks
                        if (st.isPrivate || !st.url.startsWith("http", ignoreCase = true)) return@ShellWebAppsCallbacks
                        val profile = profilesListState.firstOrNull { it.id == activeProfileIdNow() }
                            ?: profilesListState.first()
                        val defaultDomain = com.etched.browser.browser.SiteShortcutDomainPolicy.defaultDomainFor(st.url)
                        val title = st.title.ifBlank { defaultDomain }.ifBlank { "Shortcut" }.take(64)
                        val pageCandidates = tabManager.pageIconCandidates(st.tabId)
                        val tabManifest = webAppManifestsMap[st.tabId]
                        val ua = engine.currentUserAgent().orEmpty()
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        val targetUrl = st.url
                        BgExecutors.io.execute {
                            val requireHttps = targetUrl.startsWith("https://", ignoreCase = true)
                            val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                                candidates = tabManifest?.icons.orEmpty(),
                                requireHttps = requireHttps,
                                userAgent = ua,
                                pageCandidates = pageCandidates,
                                pageUrl = targetUrl,
                            )
                            val preview = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                                raw = fetched?.first,
                                label = title,
                                backgroundColorArgb = tabManifest?.backgroundColorArgb ?: tabManifest?.themeColorArgb,
                                isMaskable = fetched?.second ?: false,
                                canvasSizePx = canvasPx,
                            )
                            fetched?.first?.recycle()
                            runOnUiThread {
                                pendingSiteShortcutState = com.etched.browser.coreui.screens.PendingSiteShortcutEditor(
                                    startUrl = targetUrl,
                                    initialName = title,
                                    initialDomains = defaultDomain,
                                    initialAllowSubdomains = true,
                                    profile = profile,
                                    previewIcon = preview,
                                    themeColorArgb = tabManifest?.themeColorArgb,
                                    backgroundColorArgb = tabManifest?.backgroundColorArgb,
                                )
                            }
                        }
                    },
                    onConfirmSiteShortcut = { name, rawDomains, allowSubdomains ->
                        val pending = pendingSiteShortcutState ?: return@ShellWebAppsCallbacks
                        pendingSiteShortcutState = null
                        val parsedDomains = com.etched.browser.browser.SiteShortcutDomainPolicy.parseAllowedDomainsInput(rawDomains)
                            .ifEmpty {
                                listOfNotNull(
                                    com.etched.browser.browser.SiteShortcutDomainPolicy.defaultDomainFor(pending.startUrl)
                                        .ifBlank { null },
                                )
                            }
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        BgExecutors.io.execute {
                            val existingId = pending.existingId
                            if (existingId != null) {
                                placesDb.updateWebAppSettings(existingId, name, parsedDomains, allowSubdomains)
                                val allApps = placesDb.listAllWebApps()
                                runOnUiThread {
                                    webAppsListState = allApps
                                    toastController.show("Updated $name", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                                }
                                return@execute
                            }
                            val origin = runCatching {
                                com.etched.browser.browser.WebAppManifestValidator.originOf(java.net.URI(pending.startUrl))
                            }.getOrNull() ?: return@execute
                            val appId = "sc_" + com.etched.browser.browser.WebAppManifestValidator.appIdFor(pending.profile.id, pending.startUrl)
                            val adaptive = pending.previewIcon ?: com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                                raw = null,
                                label = name,
                                backgroundColorArgb = pending.backgroundColorArgb ?: pending.themeColorArgb,
                                isMaskable = false,
                                canvasSizePx = canvasPx,
                            )
                            val savedPath = com.etched.browser.browser.WebAppIconFetcher.saveIconPng(filesDir, appId, adaptive).orEmpty()
                            val record = com.etched.browser.engineapi.WebAppRecord(
                                id = appId,
                                profileId = pending.profile.id,
                                name = name.take(64),
                                shortName = name.take(24),
                                startUrl = pending.startUrl,
                                scope = origin + "/",
                                origin = origin,
                                themeColorArgb = pending.themeColorArgb,
                                backgroundColorArgb = pending.backgroundColorArgb,
                                iconPath = savedPath,
                                createdAtMs = System.currentTimeMillis(),
                                isSiteShortcut = true,
                                allowedDomains = parsedDomains,
                                allowSubdomains = allowSubdomains,
                            )
                            placesDb.insertWebApp(record)
                            val pinned = com.etched.browser.browser.WebAppShortcuts.pinWebAppShortcut(
                                context = applicationContext,
                                app = record,
                                iconBitmap = adaptive,
                                trampolineActivityClass = MainActivity::class.java,
                            )
                            val allApps = placesDb.listAllWebApps()
                            runOnUiThread {
                                webAppsListState = allApps
                                webAppIconsState = webAppIconsState + (appId to adaptive)
                                toastController.show(
                                    if (pinned) "Created ${record.name}" else "Saved ${record.name} in Web apps",
                                    kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                                )
                            }
                        }
                    },
                    onDismissSiteShortcut = { pendingSiteShortcutState = null },
                    onEditSiteShortcut = { appId ->
                        val app = webAppsListState.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
                        val profile = profilesListState.firstOrNull { it.id == app.profileId } ?: profilesListState.first()
                        pendingSiteShortcutState = com.etched.browser.coreui.screens.PendingSiteShortcutEditor(
                            existingId = app.id,
                            startUrl = app.startUrl,
                            initialName = app.name,
                            initialDomains = app.allowedDomains.joinToString(", "),
                            initialAllowSubdomains = app.allowSubdomains,
                            profile = profile,
                            previewIcon = webAppIconsState[app.id],
                            themeColorArgb = app.themeColorArgb,
                            backgroundColorArgb = app.backgroundColorArgb,
                        )
                    },
                    onPinAppShortcut = { appId ->
                        val app = webAppsListState.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        val icon = webAppIconsState[app.id] ?: com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                            raw = null,
                            label = app.shortName.ifBlank { app.name },
                            backgroundColorArgb = app.backgroundColorArgb ?: app.themeColorArgb,
                            isMaskable = false,
                            canvasSizePx = canvasPx,
                        )
                        val ok = com.etched.browser.browser.WebAppShortcuts.pinWebAppShortcut(
                            context = applicationContext,
                            app = app,
                            iconBitmap = icon,
                            trampolineActivityClass = MainActivity::class.java,
                        )
                        toastController.show(
                            if (ok) "Confirm pin for ${app.name}" else "Could not pin shortcut",
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                        )
                    },
                    onAddHomeShortcut = {
                        val st = tabManager.currentState() ?: return@ShellWebAppsCallbacks
                        if (st.isPrivate || !st.url.startsWith("http", ignoreCase = true)) return@ShellWebAppsCallbacks
                        val pageCandidates = tabManager.pageIconCandidates(st.tabId)
                        val tabManifest = webAppManifestsMap[st.tabId]
                        val ua = engine.currentUserAgent().orEmpty()
                        val canvasPx = com.etched.browser.browser.WebAppShortcuts.launcherCanvasSizePx(applicationContext)
                        val title = st.title.ifBlank { com.etched.browser.engineapi.UrlParser.displayHost(st.url) }.ifBlank { "Shortcut" }
                        val targetUrl = st.url
                        BgExecutors.io.execute {
                            val requireHttps = targetUrl.startsWith("https://", ignoreCase = true)
                            val discovered = if (pageCandidates.isEmpty() && tabManifest == null) {
                                com.etched.browser.browser.WebAppIconFetcher.discoverIconsFromPage(targetUrl, requireHttps, ua)
                            } else {
                                null
                            }
                            val fetched = com.etched.browser.browser.WebAppIconFetcher.fetchBestIcon(
                                candidates = tabManifest?.icons ?: discovered?.manifestIcons.orEmpty(),
                                requireHttps = requireHttps,
                                userAgent = ua,
                                pageCandidates = pageCandidates.ifEmpty { discovered?.pageCandidates.orEmpty() },
                                pageUrl = targetUrl,
                            )
                            val icon = com.etched.browser.browser.WebAppShortcuts.createAdaptiveIcon(
                                raw = fetched?.first,
                                label = title,
                                backgroundColorArgb = tabManifest?.backgroundColorArgb ?: tabManifest?.themeColorArgb ?: discovered?.backgroundColorArgb,
                                isMaskable = fetched?.second ?: false,
                                canvasSizePx = canvasPx,
                            )
                            fetched?.first?.recycle()
                            val ok = com.etched.browser.browser.WebAppShortcuts.pinBrowserShortcut(
                                context = applicationContext,
                                title = title,
                                url = targetUrl,
                                iconBitmap = icon,
                                mainActivityClass = MainActivity::class.java,
                            )
                            runOnUiThread {
                                toastController.show(
                                    if (ok) "Added to Home screen" else "Could not add shortcut",
                                    kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                                )
                            }
                        }
                    },
                    onLaunchApp = { appId -> launchWebAppById(appId) },
                    onUninstallApp = { appId ->
                        BgExecutors.io.execute {
                            placesDb.deleteWebApp(appId)
                            com.etched.browser.browser.WebAppIconFetcher.deleteIcon(filesDir, appId)
                            com.etched.browser.browser.WebAppShortcuts.disableWebAppShortcuts(applicationContext, listOf(appId))
                            val remaining = placesDb.listAllWebApps()
                            runOnUiThread {
                                webAppsListState = remaining
                                webAppIconsState = webAppIconsState - appId
                                toastController.show("App uninstalled", kind = com.etched.browser.coreui.overlays.GlassToastKind.INFO)
                            }
                        }
                    },
                    onRefreshIcon = { appId ->
                        val app = webAppsListState.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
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
                        val apps = webAppsListState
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
                translationState = com.etched.browser.coreui.ShellTranslationState(
                    tabState = activeTranslationTabState,
                    isOnDeviceSupported = translationSupported,
                    defaultProvider = translationController.defaultProvider(),
                    defaultTargetLang = translationController.defaultTargetLanguage(),
                    onDeviceLanguages = translationLanguages,
                    models = translationModels,
                    languageSettings = translationLangSettings,
                    neverTranslateSites = translationNeverSites,
                ),
                translationCallbacks = com.etched.browser.coreui.ShellTranslationCallbacks(
                    providerAvailability = { p ->
                        translationController.providerAvailability(
                            provider = p,
                            isPrivate = currentState.isPrivate,
                            pageUrl = activeTranslationTabState.originalUrl.ifBlank { currentState.url },
                        )
                    },
                    onTranslate = { provider, from, to ->
                        selectedId?.let { id -> translationController.translate(id, provider, from, to) }
                    },
                    onCancelTranslation = {
                        selectedId?.let { id -> translationController.cancelTranslation(id) }
                    },
                    onShowOriginal = {
                        selectedId?.let { id -> translationController.restoreOriginal(id) }
                    },
                    onDismissOffer = {
                        selectedId?.let { id -> translationController.dismissOffer(id) }
                    },
                    onConfirmConsent = { allowAlways ->
                        selectedId?.let { id -> translationController.confirmConsent(id, allowAlways) }
                    },
                    onCancelConsent = {
                        selectedId?.let { id -> translationController.cancelConsent(id) }
                    },
                    onConfirmMeteredDownload = {
                        selectedId?.let { id -> translationController.confirmMeteredDownload(id) }
                    },
                    onCancelMeteredDownload = {
                        selectedId?.let { id -> translationController.cancelMeteredDownload(id) }
                    },
                    onSetOfferEnabled = translationController::setOfferEnabled,
                    onSetDefaultProvider = { p ->
                        settingsStore.update { it.copy(translationDefaultProvider = p.id) }
                    },
                    onSetTargetLanguage = { code ->
                        settingsStore.update { it.copy(translationTargetLanguage = code) }
                    },
                    onSetWifiOnly = { wifiOnly ->
                        settingsStore.update { it.copy(translationWifiOnlyModels = wifiOnly) }
                    },
                    onSetYandexConsent = { allowed ->
                        translationController.setProviderConsent(com.etched.browser.engineapi.TranslationProvider.YANDEX, allowed)
                    },
                    onDownloadModel = translationController::downloadModel,
                    onDeleteModel = translationController::deleteModel,
                    onDeleteAllModels = translationController::deleteAllModels,
                    onSetAlwaysLanguage = { code, always ->
                        translationController.setLanguageSetting(
                            code,
                            if (always) com.etched.browser.engineapi.TranslationLanguageSetting.ALWAYS
                            else com.etched.browser.engineapi.TranslationLanguageSetting.OFFER,
                        )
                    },
                    onSetNeverLanguage = { code, never ->
                        translationController.setLanguageSetting(
                            code,
                            if (never) com.etched.browser.engineapi.TranslationLanguageSetting.NEVER
                            else com.etched.browser.engineapi.TranslationLanguageSetting.OFFER,
                        )
                    },
                    onClearLanguageSetting = { code ->
                        translationController.setLanguageSetting(
                            code,
                            com.etched.browser.engineapi.TranslationLanguageSetting.OFFER,
                        )
                    },
                    onSetNeverSite = { never ->
                        selectedId?.let { id -> translationController.setNeverTranslateSite(id, never) }
                    },
                    onRemoveNeverSite = translationController::removeNeverTranslateSite,
                    onRefreshSettings = {
                        translationController.refreshModels()
                        translationController.refreshSettingsLists()
                    },
                ),
                updaterState = com.etched.browser.coreui.ShellUpdaterState(
                    enabled = updaterEffectiveEnabled,
                    state = updaterStateValue,
                    bannerRelease = updaterBannerRelease,
                    lastCheckedAtMs = updaterLastCheckedMs,
                    hasPendingUpdate = updaterHasPending,
                    installedVersionName = BuildConfig.VERSION_NAME,
                    showUnknownSourcesDialog = showUnknownSourcesDialog,
                    openSheetSignal = openUpdateSheetSignal,
                    openChangelogSignal = openChangelogSignal,
                    launchToastRelease = updaterLaunchToastRelease,
                    skippedVersion = updaterSkippedVersion,
                    launchToastShownThisLaunch = updater?.launchShownThisLaunch ?: false,
                    launchToastDismissedThisSession = updater?.launchDismissedThisSession ?: false,
                    isFirstLaunchAfterFreshInstall = updaterFreshInstall,
                ),
                updaterCallbacks = com.etched.browser.coreui.ShellUpdaterCallbacks(
                    onCheckUpdates = { updaterManager?.checkForUpdates(manual = true) },
                    onStartDownload = { release -> updaterManager?.startDownload(release) },
                    onCancelDownload = { updaterManager?.cancelDownload() },
                    onInstallReady = { updaterManager?.installReadyApk() },
                    onSkipVersion = { release -> updaterManager?.skipVersion(release) },
                    onDismissBanner = { updaterManager?.dismissBanner(markShown = true) },
                    onOpenUnknownSourcesSettings = {
                        showUnknownSourcesDialog = false
                        runCatching {
                            unknownSourcesLauncher.launch(
                                com.etched.browser.browser.updater.UpdateInstaller.unknownSourcesSettingsIntent(this@MainActivity),
                            )
                        }
                    },
                    onDismissUnknownSourcesDialog = { showUnknownSourcesDialog = false },
                    onSetAutoCheck = { enabled ->
                        settingsStore.update { it.copy(updaterAutoCheckEnabled = enabled) }
                    },
                    onSetChannel = { channel ->
                        settingsStore.update { it.copy(updaterChannel = channel) }
                    },
                    onSetAllowMetered = { allow ->
                        settingsStore.update { it.copy(updaterAllowMetered = allow) }
                    },
                    onSetNotifyOnLaunch = { enabled ->
                        settingsStore.update { it.copy(updaterNotifyOnLaunch = enabled) }
                    },
                    onMarkLaunchToastShown = {
                        updaterManager?.markLaunchToastShown()
                    },
                    onConsumeLaunchToast = { dismissed ->
                        updaterManager?.consumeLaunchToast(dismissed)
                    },
                ),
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

            pendingApkOpen?.let { (apkItem, apkUri) ->
                com.etched.browser.coreui.overlays.EtchedDialog(
                    title = "Install app from download?",
                    message = "\"${apkItem.filename}\" is an Android package (APK). Only install apps from sources you trust.",
                    confirmLabel = "Continue",
                    dismissLabel = "Cancel",
                    onConfirm = {
                        pendingApkOpen = null
                        launchDownloadOpenIntent(apkUri, "application/vnd.android.package-archive")
                    },
                    onDismiss = { pendingApkOpen = null },
                )
            }
            val extUri = pendingExternalUri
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
                        pendingExternalUri = null
                        launchExternalUri(extUri)
                    },
                    onDismiss = { pendingExternalUri = null },
                )
            }
        }
        Trace.endSection()

        // Start GeckoRuntime right after first frame is scheduled
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                decor.post {
                    engine.start {
                        applyEngineSettings()
                        tabManager.attachSelectedIfReady()
                        translationController.refreshRuntimeSupport()
                        updaterManager?.onAppIdleAfterFirstFrame()
                        EtchedSyncJobService.activeManager = syncManager
                        placesDb.onLocalChange = { syncManager.onLocalDataChanged() }
                        tabManager.onNonPrivateTabsChanged = {
                            if (syncManager.isEnabledFast) {
                                syncManager.onBackupStateChanged()
                                if (syncManager.uiState.value.syncOpenTabs) {
                                    syncManager.onLocalDataChanged()
                                }
                            }
                        }
                        settingsStore.onUserAllowlistedSettingsChanged = { keys ->
                            syncManager.onUserSettingsChanged(keys)
                        }
                        settingsStore.onAnySettingsChanged = {
                            if (syncManager.isEnabledFast) syncManager.onBackupStateChanged()
                        }
                        BgExecutors.io.execute {
                            val loadedProfiles = placesDb.listProfiles()
                            val savedActive = settingsStore.state.value.activeProfileId
                                .takeIf { id -> loadedProfiles.any { it.id == id } }
                                ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
                            val activeCtx = loadedProfiles.firstOrNull { it.id == savedActive }?.contextId ?: savedActive
                            val b = placesDb.listBookmarksForProfile(savedActive)
                            val h = placesDb.listHistory(savedActive, 50)
                            val s = placesDb.listShortcuts(savedActive)
                            runOnUiThread {
                                profilesListState = loadedProfiles
                                tabManager.profileContextIdResolver = { pid ->
                                    profilesListState.firstOrNull { it.id == pid }?.contextId ?: pid
                                }
                                tabManager.activeProfileId = savedActive
                                engine.sitePermissions.setActiveContext(activeCtx)
                                if (activeProfileIdNow() != savedActive) {
                                    settingsStore.update { it.copy(activeProfileId = savedActive) }
                                }
                                bookmarksState = b
                                historyState = h
                                shortcutsState = s
                            }
                            refreshWebAppsAsync()
                        }
                        if (syncManager.isEnabledFast) syncManager.initIfEnabled()
                        if (BuildConfig.DEBUG && intent != null) {
                            dispatchDebugSyncIntent(intent)
                        }
                    }
                }
                return true
            }
        })
    }

    private fun dispatchDebugSyncIntent(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        if (!intent.hasExtra("debug_sync_cmd") && !intent.hasExtra("debug_sync_ui")) return
        runCatching {
            val cls = Class.forName("com.etched.browser.sync.SyncDebugHarness")
            val instance = cls.getField("INSTANCE").get(null)
            val method = cls.getMethod(
                "handleDebugIntent",
                Context::class.java,
                Intent::class.java,
                com.etched.browser.browser.sync.EtchedSyncManager::class.java,
                HistoryBookmarkDb::class.java,
                BrowserSettingsStore::class.java,
            )
            method.invoke(instance, applicationContext, intent, syncManager, placesDb, settingsStore)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
        if (BuildConfig.DEBUG) {
            dispatchDebugSyncIntent(intent)
        }
    }

    private fun buildNavCallbacks(
        currentState: TabRuntimeState,
        isBookmarked: Boolean,
        thumbnailsMap: Map<String, Bitmap>,
        blurredThumbsMap: Map<String, Bitmap>,
        faviconsMap: Map<String, Bitmap>,
        faviconStates: Map<String, com.etched.browser.browser.FaviconLoadState>,
        privateFaviconStates: Map<String, com.etched.browser.browser.FaviconLoadState>,
        resolvedThemes: Map<String, com.etched.browser.browser.ResolvedTabTheme>,
    ): ShellNavigationCallbacks = ShellNavigationCallbacks(
        thumbnailProvider = { id -> thumbnailsMap[id] ?: thumbnailStore.getCached(id) },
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
        faviconFor = { url -> faviconsMap.let { faviconStore.iconFor(url) } },
        faviconForTab = { url, isPrivate ->
            if (isPrivate) {
                privateFaviconStates.let { faviconStore.iconFor(url, isPrivate = true) }
            } else {
                faviconStates.let { faviconStore.iconFor(url, isPrivate = false) }
            }
        },
        faviconStateFor = { url, isPrivate ->
            if (isPrivate) {
                privateFaviconStates.let { faviconStore.get(url, isPrivate = true) }
            } else {
                faviconStates.let { faviconStore.get(url, isPrivate = false) }
            }
        },
        cachedFaviconStateFor = { url, isPrivate ->
            if (isPrivate) {
                privateFaviconStates.let { faviconStore.cachedOnly(url, isPrivate = true) }
            } else {
                faviconStates.let { faviconStore.cachedOnly(url, isPrivate = false) }
            }
        },
        pageColorFor = { id -> resolvedThemes[id]?.statusBarColor },
        onCaptureOverlaySnapshot = {
            captureOverlayAndThumbnail()
            thumbnailStore.preloadAsync(tabManager.tabs.value.map { it.id })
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
            val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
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
            BgExecutors.io.execute {
                if (isBookmarked) placesDb.removeBookmark(pid, currentState.url)
                else placesDb.addBookmark(pid, currentState.url, currentState.title)
                val updated = placesDb.listBookmarksForProfile(pid)
                runOnUiThread { if (activeProfileIdNow() == pid) bookmarksState = updated }
            }
        },
        onDeleteBookmark = { url ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                placesDb.removeBookmark(pid, url)
                val updated = placesDb.listBookmarksForProfile(pid)
                runOnUiThread { if (activeProfileIdNow() == pid) bookmarksState = updated }
            }
        },
        onRenameBookmark = { url, newTitle ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                placesDb.updateBookmarkTitle(pid, url, newTitle)
                val updated = placesDb.listBookmarksForProfile(pid)
                runOnUiThread { if (activeProfileIdNow() == pid) bookmarksState = updated }
            }
        },
        onSetBookmarkFolder = { url, folder ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                placesDb.setBookmarkFolder(pid, url, folder)
                val updated = placesDb.listBookmarksForProfile(pid)
                runOnUiThread { if (activeProfileIdNow() == pid) bookmarksState = updated }
            }
        },
        onImportBookmarks = {
            importBookmarksLauncher.launch(arrayOf("text/html", "text/plain", "application/octet-stream"))
        },
        onExportBookmarks = { exportBookmarksLauncher.launch("bookmarks.html") },
        onToggleReader = { engine.toggleReaderMode() },
        onDeleteHistory = { url ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                val deleted = placesDb.getHistoryEntry(pid, url)
                placesDb.deleteHistory(pid, url)
                val updated = placesDb.listHistory(pid, 50)
                runOnUiThread {
                    if (activeProfileIdNow() != pid) return@runOnUiThread
                    historyState = updated
                    if (deleted != null) {
                        toastController.show(
                            message = "History item removed",
                            actionLabel = "Undo",
                            kind = com.etched.browser.coreui.overlays.GlassToastKind.ACTION,
                            onAction = {
                                BgExecutors.io.execute {
                                    placesDb.restoreHistory(pid, deleted)
                                    val restored = placesDb.listHistory(pid, 50)
                                    runOnUiThread {
                                        if (activeProfileIdNow() == pid) historyState = restored
                                    }
                                }
                            },
                        )
                    }
                }
            }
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
            if (com.etched.browser.engineapi.ClearDataOption.CACHE in opts ||
                com.etched.browser.engineapi.ClearDataOption.SITE_DATA in opts
            ) {
                faviconStore.clearAll()
            }
            suggestionProvider?.clearCache()
            engine.storage.clear(opts) {
                if (com.etched.browser.engineapi.ClearDataOption.HISTORY in opts) {
                    BgExecutors.io.execute {
                        val cutoff = range.windowMs?.let { System.currentTimeMillis() - it }
                        if (cutoff == null) {
                            placesDb.clearHistory(pid)
                        } else {
                            placesDb.clearHistorySince(pid, cutoff)
                        }
                        val remaining = placesDb.listHistory(pid, 50)
                        runOnUiThread {
                            if (activeProfileIdNow() == pid) historyState = remaining
                        }
                    }
                }
            }
        },
        suggestionProviderFactory = { ensureSuggestionProvider() },
        onClearSearchHistory = {
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                placesDb.clearSearchHistory(pid)
                val updated = placesDb.listHistory(pid, 50)
                runOnUiThread {
                    if (activeProfileIdNow() == pid) historyState = updated
                }
            }
        },
        onSetDefaultSearchEngine = { selectedEngine ->
            settingsStore.update { it.copy(searchEngineId = selectedEngine.id) }
            applyEngineSettings()
        },
        onToggleShortcutForCurrent = { title, url ->
            val pid = tabManager.currentState()?.let { st ->
                tabManager.tabs.value.firstOrNull { it.id == st.tabId }?.profileId
            } ?: activeProfileIdNow()
            BgExecutors.io.execute {
                val normalized = com.etched.browser.engineapi.ShortcutRules.normalizeUrl(url)
                val existing = normalized?.let { target ->
                    placesDb.listShortcuts(pid).firstOrNull {
                        com.etched.browser.engineapi.ShortcutRules.normalizeUrl(it.url) == target
                    }
                }
                if (existing != null) {
                    removeShortcutWithUndo(existing, pid)
                } else {
                    addShortcut(title, url, tabManager.currentState()?.isPrivate == true, pid)
                }
            }
        },
        onAddShortcut = { title, url -> addShortcut(title, url, isPrivate = false) },
        onEditShortcut = { id, title, url, color ->
            val pid = activeProfileIdNow()
            val normalized = com.etched.browser.engineapi.ShortcutRules.normalizeUrl(url)
            if (normalized == null) {
                toastController.show(
                    message = "Invalid shortcut URL",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            } else {
                BgExecutors.io.execute {
                    placesDb.updateShortcut(pid, id, title, normalized, color)
                    refreshShortcuts(pid)
                }
            }
        },
        onRemoveShortcut = { id ->
            shortcutsState.firstOrNull { it.id == id }?.let { removeShortcutWithUndo(it) }
        },
        onReorderShortcuts = { ids ->
            val pid = activeProfileIdNow()
            BgExecutors.io.execute {
                placesDb.reorderShortcuts(pid, ids)
                refreshShortcuts(pid)
            }
        },
        onOpenUrlInNewTab = { url -> tabManager.openNewTab(url, isPrivate = false) },
        onRemoveClosedTab = { tabManager.removeClosedTab(it) },
        onClearClosedTabs = { tabManager.clearClosedTabs() },
        onMoveTaskToBack = { moveTaskToBack(true) },
        onFinishActivity = { finish() },
        onBackDecision = { decision ->
            recordDiag("back:$decision finishing=$isFinishing")
            android.util.Log.i("EtchedBack", "decision=$decision")
        },
    )

    private fun buildViewportCallbacks(): ShellViewportCallbacks = ShellViewportCallbacks(
        onRevealPillRequest = { schedulePillBackdropCapture(0L) },
        onDynamicToolbarChanged = { reservationPx, clippingPx ->
            engine.setDynamicToolbar(reservationPx, clippingPx)
        },
        onSafeAreaInsetsChanged = { topPx, rightPx, bottomPx, leftPx ->
            engine.setSafeAreaInsets(topPx, rightPx, bottomPx, leftPx)
        },
        onBrowserChromeOwnsImeChanged = { ownsIme ->
            engine.setBrowserChromeOwnsIme(ownsIme)
        },
        onRegisterPullTouchHandler = { handler -> engine.pullGestureHandler = handler },
        onRegisterViewportTapHandler = { handler -> engine.onViewportTap = handler },
    )

    private fun buildDownloadCallbacks(): ShellDownloadCallbacks = ShellDownloadCallbacks(
        onOpenSystemDownloads = { ensureDownloadManager() },
        onConfirmPendingDownload = { name -> downloadManagerInstance?.confirmPending(name) },
        onDismissPendingDownload = { downloadManagerInstance?.cancelPending() },
        onDuplicateOpenExisting = {
            val prompt = duplicateDownloadPrompt
            downloadManagerInstance?.resolveDuplicate(DuplicateAction.OPEN_EXISTING)
            val existing = prompt?.existingUri?.let { uriStr ->
                downloadsState.firstOrNull { it.contentUri == uriStr }
            } ?: prompt?.let { pr ->
                downloadsState.firstOrNull {
                    it.status == DownloadStatus.COMPLETE &&
                        it.filename.equals(pr.existingName, ignoreCase = true)
                }
            }
            if (existing != null) openDownloadItem(existing)
        },
        onDuplicateDownloadAgain = { downloadManagerInstance?.resolveDuplicate(DuplicateAction.DOWNLOAD_AGAIN) },
        onDuplicateCancel = { downloadManagerInstance?.resolveDuplicate(DuplicateAction.CANCEL) },
        onOpenCompletedDownload = { item -> openDownloadItem(item) },
        onDownloadLink = { url ->
            val current = tabManager.currentState()
            activeLinkPeek = null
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
        onClearFinishedDownloads = { downloadManagerInstance?.clearFinished() },
        onManualDownloadUrl = { url -> ensureDownloadManager().enqueueManualUrl(url) },
        onSetDownloadSpeedLimit = { id, limit -> downloadManagerInstance?.setSpeedLimit(id, limit) },
        onSetDownloadParts = { id, parts -> downloadManagerInstance?.setParts(id, parts) },
        onDownloadsPageOpened = { ensureDownloadManager() },
    )

    private fun buildSecurityCallbacks(): ShellSecurityCallbacks = ShellSecurityCallbacks(
        onDismissExtensionEvent = { engine.extensions.clearInstallEvent() },
        onSetSitePermission = { origin, type, allowed ->
            engine.sitePermissions.setPermission(origin, type, allowed)
        },
        onUpdateFilterConfig = { transform ->
            filterRuleStore.update(transform) { compiled ->
                engine.settings.updateFilterRules(
                    compiled.blockedDomains,
                    compiled.blockedPatterns,
                    compiled.allowlistedHosts,
                )
            }
        },
        onAddRemoteList = { url, name, onError ->
            filterRuleStore.addRemoteList(url, name) { result, compiled ->
                if (compiled != null) {
                    engine.settings.updateFilterRules(
                        compiled.blockedDomains,
                        compiled.blockedPatterns,
                        compiled.allowlistedHosts,
                    )
                }
                runOnUiThread { onError(result.exceptionOrNull()?.message) }
            }
        },
        onToggleRemoteList = { id, enabled ->
            filterRuleStore.toggleRemoteList(id, enabled) { compiled ->
                engine.settings.updateFilterRules(
                    compiled.blockedDomains,
                    compiled.blockedPatterns,
                    compiled.allowlistedHosts,
                )
            }
        },
        onRefreshRemoteList = { id ->
            filterRuleStore.refreshRemoteList(id) { _, compiled ->
                if (compiled != null) {
                    engine.settings.updateFilterRules(
                        compiled.blockedDomains,
                        compiled.blockedPatterns,
                        compiled.allowlistedHosts,
                    )
                }
            }
        },
        onRefreshAllRemoteLists = {
            filterRuleStore.refreshAllRemoteLists { compiled ->
                engine.settings.updateFilterRules(
                    compiled.blockedDomains,
                    compiled.blockedPatterns,
                    compiled.allowlistedHosts,
                )
            }
        },
        onRemoveRemoteList = { id ->
            filterRuleStore.removeRemoteList(id) { compiled ->
                engine.settings.updateFilterRules(
                    compiled.blockedDomains,
                    compiled.blockedPatterns,
                    compiled.allowlistedHosts,
                )
            }
        },
        onTestShieldUrl = { url -> filterRuleStore.testUrl(url) },
        onInstallUBlock = { cb -> engine.extensions.installUBlockOrigin(cb) },
        onInstallExtensionUrl = { url, cb -> engine.extensions.installFromUrl(url, cb) },
        onSetExtensionEnabled = { id, en -> engine.extensions.setEnabled(id, en) },
        onSetExtensionPrivate = { id, priv -> engine.extensions.setAllowedInPrivate(id, priv) },
        onSetExtensionPinned = { id, pin -> engine.extensions.setPinned(id, pin) },
        onUpdateExtension = { id -> engine.extensions.update(id) },
        onOpenExtensionOptions = { id -> openExtensionOptions(id) },
        onRefreshExtensions = { engine.extensions.refresh() },
        onTriggerExtensionAction = { id ->
            engine.extensions.triggerAction(id, tabManager.selectedTabId.value)
        },
        onRemoveExtension = { id -> engine.extensions.uninstall(id) },
        onDismissPopup = {
            engine.clearPopupView()
            engine.extensions.dismissPopup()
        },
        onRestartExtensionProcess = { engine.extensions.restartExtensionProcess() },
    )

    private fun buildMediaPromptsCallbacks(
        currentState: TabRuntimeState,
        selectedId: String?,
    ): ShellMediaAndPromptsCallbacks = ShellMediaAndPromptsCallbacks(
        onVideoBoundsChanged = { pipController.onVideoBoundsChanged(it) },
        onMiniPlayerActiveChanged = { active, tabId -> engine.setMiniPlayerMode(active, tabId) },
        onFocusMediaTab = { tabId -> tabManager.selectTab(tabId) },
        onMediaTogglePlayPause = {
            if (engine.media.state.value?.isPlaying == true) engine.media.pause() else engine.media.play()
        },
        onMediaNext = { engine.media.nextTrack() },
        onMediaStop = {
            clearInAppPipState()
            engine.media.stop()
            MediaPlaybackService.stop(this@MainActivity)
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
        onRefreshCastRoutes = { castRoutesState = CastHelper.listRoutes(this@MainActivity) },
        onSelectCastRoute = { routeId ->
            CastHelper.selectRoute(this@MainActivity, routeId)
            castRoutesState = CastHelper.listRoutes(this@MainActivity)
        },
        onOpenSystemCast = { CastHelper.openSystemCastSettings(this@MainActivity) },
        onOpenPeekInTab = { url ->
            val wasExternal = activeLinkPeek?.isExternalPreview == true
            activeLinkPeek = null
            engine.closeLinkPeek()
            tabManager.openNewTab(
                url,
                isPrivate = if (wasExternal) false else currentState.isPrivate,
                source = com.etched.browser.engineapi.InputSource.WEB_NAVIGATION,
            )
        },
        onOpenPeekInBackground = { url ->
            activeLinkPeek = null
            engine.closeLinkPeek()
            tabManager.openNewTab(
                url,
                isPrivate = currentState.isPrivate,
                source = com.etched.browser.engineapi.InputSource.WEB_NAVIGATION,
            )
            if (selectedId != null) tabManager.selectTab(selectedId)
        },
        onDismissLinkPeek = {
            activeLinkPeek = null
            engine.closeLinkPeek()
        },
        onCompleteWebPrompt = { id, outcome -> engine.completeWebPrompt(id, outcome) },
    )

    /** Lazily creates the native download manager (first download / Downloads page). Cold start untouched. */
    private fun ensureDownloadManager(): DownloadManager {
        settingsStore.migrateUnmeteredDefaultOnce()
        downloadManagerInstance?.let { return it }
        val monitor = DownloadNetworkMonitor(applicationContext) {
            downloadManagerInstance?.resumeWaiting()
        }
        downloadNetworkMonitor = monitor
        val manager = DownloadManager(
            transportProvider = { engine.downloadTransport },
            storage = MediaStoreDownloadStorage(applicationContext),
            store = DownloadDbStore(applicationContext),
            settingsProvider = { settingsStore.state.value.toDownloadManagerSettings() },
            notificationSink = AndroidDownloadNotifications(applicationContext),
            serviceController = DownloadServiceControllerImpl(applicationContext),
            networkProvider = { monitor.state() },
            onExtensionInstall = { url ->
                runOnUiThread { engine.extensions.installFromUrl(url) { } }
            },
            onDownloadStarted = { item ->
                runOnUiThread {
                    val p = downloadToastCoalescer.onStarted(item)
                    toastController.show(
                        message = p.message,
                        actionLabel = p.actionLabel,
                        kind = p.kind,
                        leadingDownloadIcon = true,
                        onAction = { openDownloadsNonce++ },
                    )
                }
            },
            onDownloadCompleted = { item ->
                runOnUiThread {
                    val activeComplete = toastController.current?.kind ==
                        com.etched.browser.coreui.overlays.GlassToastKind.DOWNLOAD_COMPLETE
                    val p = downloadToastCoalescer.onCompleted(item, activeComplete)
                    toastController.show(
                        message = p.message,
                        actionLabel = p.actionLabel,
                        kind = p.kind,
                        leadingDownloadIcon = true,
                        onAction = {
                            val openItem = p.openSingleItem
                            if (openItem != null) openDownloadItem(openItem)
                            else openDownloadsNonce++
                        },
                    )
                }
            },
            onDownloadFailed = { item ->
                runOnUiThread {
                    val p = downloadToastCoalescer.onFailed(item)
                    toastController.show(
                        message = p.message,
                        actionLabel = p.actionLabel,
                        kind = p.kind,
                        isError = true,
                        leadingDownloadIcon = true,
                        onAction = { p.retryItemId?.let { downloadManagerInstance?.requeue(it) } },
                    )
                }
            },
            onAlreadyDownloading = { name ->
                runOnUiThread {
                    val isPriv = tabManager.currentState()?.isPrivate == true
                    val msg = if (isPriv) {
                        "Already downloading"
                    } else {
                        "Already downloading ${com.etched.browser.coreui.overlays.DownloadToastCoalescer.ellipsizeMiddle(name, 24)}"
                    }
                    toastController.show(msg)
                }
            },
        )
        downloadManagerInstance = manager
        DownloadHub.manager = manager
        monitor.register()
        manager.ensureInitialized()
        mediaScope.launch {
            manager.downloads.collect { items ->
                val merged = items + legacyDownloadItems.filter { legacy ->
                    items.none { it.url == legacy.url && it.filename == legacy.filename }
                }
                downloadsState = merged
            }
        }
        mediaScope.launch {
            manager.pendingConfirm.collect { pendingDownloadConfirm = it }
        }
        mediaScope.launch {
            manager.duplicatePrompt.collect { duplicateDownloadPrompt = it }
        }
        return manager
    }

    private fun handleExternalDownloadRequest(request: ExternalDownloadRequest) {
        requestNotifPermissionOnce()
        if (request.tabId.isBlank()) {
            val current = runCatching { tabManager.currentState() }.getOrNull()
            val withTab = request.copy(tabId = current?.tabId.orEmpty())
            ensureDownloadManager().handleExternal(withTab)
        } else {
            ensureDownloadManager().handleExternal(request)
        }
    }

    private fun requestNotifPermissionOnce() {
        if (notifPermissionRequested) return
        notifPermissionRequested = true
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { requestNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    private fun openDownloadItem(item: DownloadItem) {
        if (item.status != DownloadStatus.COMPLETE) return
        val uriStr = item.contentUri
        if (uriStr.isNullOrBlank()) {
            if (item.url.startsWith("https://", ignoreCase = true) || item.url.startsWith("http://", ignoreCase = true)) {
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                }
            }
            return
        }
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
        if (!uri.scheme.equals("content", ignoreCase = true)) return
        val mime = item.mimeType ?: contentResolver.getType(uri) ?: "*/*"
        if (com.etched.browser.browser.download.DownloadFilenameResolver.isApkDownload(item.filename, mime)) {
            pendingApkOpen = item to uri
            return
        }
        launchDownloadOpenIntent(uri, mime)
    }

    private fun launchDownloadOpenIntent(uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            )
        }
        runCatching { startActivity(intent) }
    }

    private fun navigateFromInput(
        rawInput: String,
        source: com.etched.browser.engineapi.InputSource = com.etched.browser.engineapi.InputSource.TYPED,
    ) {
        when (val outcome = tabManager.navigateCurrent(rawInput, source, engine.extensions.extensions.value)) {
            is TabManager.NavigationOutcome.Navigated -> Unit
            is TabManager.NavigationOutcome.ExternalIntent -> {
                pendingExternalUri = outcome.uri
            }
            is TabManager.NavigationOutcome.Rejected -> {
                toastController.show(
                    message = outcome.message,
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
    }

    private fun openExtensionOptions(extensionId: String, explicitUrl: String? = null): Boolean {
        val ext = engine.extensions.extensions.value.firstOrNull { it.id == extensionId }
        val isPrivate = tabManager.currentState()?.isPrivate == true
        if (ext == null) {
            val fallbackUrl = explicitUrl?.trim()
            if (!fallbackUrl.isNullOrBlank() && com.etched.browser.engineapi.UrlParser.isExtensionPage(fallbackUrl)) {
                if (isPrivate) {
                    toastController.show(
                        message = "Extension isn't allowed in private tabs",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                        isError = true,
                    )
                    return false
                }
                tabManager.openDirectUrl(fallbackUrl, isPrivate = false, reuseBlankCurrent = true)
                return true
            }
            toastController.show(
                message = "Extension not found",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
            return false
        }
        if (!ext.enabled) {
            toastController.show(
                message = "Enable ${ext.name} to open its options",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
            return false
        }
        if (isPrivate && !ext.allowedInPrivate) {
            toastController.show(
                message = "${ext.name} isn't allowed in private tabs",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
            return false
        }
        if (!ext.openOptionsPageInTab && explicitUrl.isNullOrBlank()) {
            engine.extensions.openOptions(extensionId)
            return true
        }
        val url = (explicitUrl?.takeIf { it.isNotBlank() } ?: ext.optionsPageUrl)?.trim()
        if (url.isNullOrBlank()) {
            toastController.show(
                message = "${ext.name} has no options page",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
            return false
        }
        tabManager.openDirectUrl(url, isPrivate = isPrivate, reuseBlankCurrent = true)
        return true
    }

    private fun launchExternalUri(rawUri: String) {
        try {
            val viewIntent = if (rawUri.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME).apply {
                    if (action != null && action != Intent.ACTION_VIEW) {
                        throw SecurityException("Unsupported external action")
                    }
                    if (`package` == packageName) {
                        throw SecurityException("Self-targeting intent rejected")
                    }
                    action = Intent.ACTION_VIEW
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                    clipData = null
                    flags = flags and (
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                        ).inv()
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(rawUri)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            }
            startActivity(viewIntent)
        } catch (_: Throwable) {
            toastController.show(
                message = "No app available to open this link",
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action == "$packageName.${com.etched.browser.browser.WebAppShortcuts.ACTION_LAUNCH_WEB_APP}") {
            val appId = intent.getStringExtra(com.etched.browser.browser.WebAppShortcuts.EXTRA_WEB_APP_ID)?.trim()
            if (!appId.isNullOrEmpty()) {
                launchWebAppById(appId)
            }
            return
        }
        if (updaterEffectiveEnabled &&
            intent?.action == com.etched.browser.browser.updater.UpdateNotifications.actionOpenUpdate(packageName)
        ) {
            openUpdateSheetSignal++
            return
        }
        // Security: external VIEW / SEND intents must never open internal moz-extension:// or file:// pages.
        when (intent?.action) {
            Intent.ACTION_VIEW -> {
                val raw = intent.dataString ?: return
                when (
                    val classified = com.etched.browser.engineapi.UrlParser.classify(
                        raw,
                        source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                    )
                ) {
                    is com.etched.browser.engineapi.UrlClassification.Url -> {
                        if (com.etched.browser.browser.ExternalLinkPreviewPolicy.shouldOpenInPreview(
                                settingEnabled = settingsStore.state.value.externalLinkPreviewEnabled,
                                intentAction = intent.action,
                                classified = classified,
                            )
                        ) {
                            captureOverlayAndThumbnail()
                            activeLinkPeek = com.etched.browser.engineapi.LinkPeekRequest(
                                url = classified.url,
                                isExternalPreview = true,
                            )
                            engine.openLinkPeek(classified.url, isPrivate = true)
                        } else {
                            tabManager.openNewTab(
                                classified.url,
                                isPrivate = false,
                                source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                            )
                        }
                    }
                    is com.etched.browser.engineapi.UrlClassification.Search ->
                        tabManager.openNewTab(raw, isPrivate = false, source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT)
                    is com.etched.browser.engineapi.UrlClassification.ExternalIntent ->
                        pendingExternalUri = classified.uri
                    is com.etched.browser.engineapi.UrlClassification.Blocked,
                    is com.etched.browser.engineapi.UrlClassification.UnknownScheme,
                    -> toastController.show(
                        message = "Can't open this address",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                        isError = true,
                    )
                }
            }
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() } ?: return
                when (
                    val classified = com.etched.browser.engineapi.UrlParser.classify(
                        shared,
                        source = com.etched.browser.engineapi.InputSource.SHARE_IN,
                    )
                ) {
                    is com.etched.browser.engineapi.UrlClassification.Url ->
                        tabManager.openNewTab(classified.url, isPrivate = false, source = com.etched.browser.engineapi.InputSource.SHARE_IN)
                    is com.etched.browser.engineapi.UrlClassification.Search ->
                        tabManager.openNewTab(shared, isPrivate = false, source = com.etched.browser.engineapi.InputSource.SHARE_IN)
                    is com.etched.browser.engineapi.UrlClassification.ExternalIntent ->
                        pendingExternalUri = classified.uri
                    is com.etched.browser.engineapi.UrlClassification.Blocked,
                    is com.etched.browser.engineapi.UrlClassification.UnknownScheme,
                    -> toastController.show(
                        message = "Can't open this address",
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                        isError = true,
                    )
                }
            }
        }
    }

    private fun applyEngineSettings() {
        settingsStore.migrateGpcDefaultOnce()
        val s = settingsStore.state.value
        engine.settings.setTrackingProtection(s.trackingProtection)
        engine.settings.setCookieBlockingPolicy(s.cookieBlockingPolicy)
        engine.settings.setDnsOverHttps(s.dohMode, s.dohProvider.resolveUri(s.dohCustomUrl))
        engine.settings.setHttpsOnly(s.httpsOnly)
        engine.settings.setGlobalPrivacyControl(s.gpcEnabled)
        engine.settings.setDarkThemePreference(
            if (s.forceDarkWeb) true
            else when (s.themeMode) {
                com.etched.browser.browser.ThemeMode.DARK,
                com.etched.browser.browser.ThemeMode.BLACK,
                -> true
                com.etched.browser.browser.ThemeMode.LIGHT -> false
                com.etched.browser.browser.ThemeMode.SYSTEM -> null
            },
        )
        engine.settings.setTextZoomPercent(s.textZoomPercent)
        engine.settings.setBackgroundAudioEnabled(s.backgroundAudioEnabled)
    }

    private fun schedulePillBackdropCapture(delayMs: Long = 150L) {
        pillCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            val activeUrl = tabManager.currentState()?.url
            if (activeUrl == null || activeUrl == "about:blank") {
                pillGlassController.invalidate()
                pillBackdropState = pillGlassController.state
                return@Runnable
            }
            pillGlassController.onCaptureRequested()
            pillBackdropState = pillGlassController.state
            // Scheduled captures (navigation, tab switch, reveal) are already
            // debounced by the postDelayed above — always force the capture.
            backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = true)
        }
        pillCaptureRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun captureOverlayAndThumbnail() {
        val activeUrl = tabManager.currentState()?.url
        if (activeUrl == "about:blank") {
            overlayGlassController.invalidate()
            overlayBackdropState = overlayGlassController.state
            overlayBackdropArgb = null
            return
        }
        val id = tabManager.selectedTabId.value
        overlayGlassController.onCaptureRequested()
        overlayBackdropState = overlayGlassController.state
        // Live backdrop via the shared source (region capture, downscaled).
        backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
        // Tab thumbnail still uses a full capturePixels readback (full-res copy).
        captureThumbnailOnly(id)
    }

    private fun captureThumbnailOnly(tabId: String?) {
        if (tabId == null) return
        engine.captureVisiblePixels { bmp ->
            if (bmp != null && !bmp.isRecycled) {
                tabManager.saveThumbnail(tabId, bmp)
            }
        }
    }

    private fun captureCurrentThumbnail() {
        val id = tabManager.selectedTabId.value ?: return
        engine.captureVisiblePixels { bmp ->
            if (bmp != null) tabManager.saveThumbnail(id, bmp)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        themeRefreshTick++
        engine.refreshSystemLocales()
        backdropLifecycle.onConfigurationOrThemeChanged()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        pillGlassController.invalidate()
        overlayGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayBackdropState = overlayGlassController.state
        schedulePillBackdropCapture(60L)
        if (backdropSourceCreated && backdropLifecycle.isForeground &&
            tabManager.currentState()?.url != "about:blank"
        ) {
            mainHandler.postDelayed({
                if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface) {
                    overlayGlassController.onCaptureRequested()
                    overlayBackdropState = overlayGlassController.state
                    backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
                }
            }, 60L)
        }
    }

    private fun scheduleThemeSettleSampling(tabId: String, url: String, includeSeries: Boolean) {
        pendingThemeSampleRunnables.forEach(mainHandler::removeCallbacks)
        pendingThemeSampleRunnables.clear()
        val settingsNow = settingsStore.state.value
        if (!settingsNow.statusBarFollowsPage && !settingsNow.matchActiveTabColors) return
        if (!backdropLifecycle.isForeground) return
        if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(url)) return
        val gen = ++themeSettleGeneration
        val delays = if (includeSeries) longArrayOf(150L, 400L, 1_000L, 2_500L) else longArrayOf(120L)
        delays.forEach { delayMs ->
            val r = Runnable {
                if (gen != themeSettleGeneration || !backdropLifecycle.isForeground) return@Runnable
                if (tabManager.selectedTabId.value != tabId) return@Runnable
                engine.requestThemeProbe()
                sampleActiveTabTopStrip(tabId, url)
            }
            pendingThemeSampleRunnables += r
            mainHandler.postDelayed(r, delayMs)
        }
    }

    private fun sampleActiveTabTopStrip(tabId: String, url: String) {
        if (!backdropLifecycle.isForeground || !engine.isStarted) return
        if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(url)) return
        val isPrivate = tabManager.tabs.value.firstOrNull { it.id == tabId }?.isPrivate == true
        mediaScope.launch {
            val sampled = engine.sampleTopStripColor(topOffsetPx = 0)
            themeColorResolver.onRenderedTopStripSampled(tabId, url, isPrivate, sampled)
        }
    }

    private fun maybeDispatchResumeBackdropCapture() {
        val activeId = tabManager.selectedTabId.value
        val activeUrlNow = tabManager.currentState()?.url ?: "about:blank"
        if (activeId != null) {
            scheduleThemeSettleSampling(activeId, activeUrlNow, includeSeries = false)
        }
        if (!backdropLifecycle.shouldCaptureNow()) return
        val activeUrl = tabManager.currentState()?.url
        if (activeUrl == null || activeUrl == "about:blank") {
            backdropLifecycle.markCaptureDispatched()
            return
        }
        backdropLifecycle.markCaptureDispatched()
        pillGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayGlassController.invalidate()
        overlayBackdropState = overlayGlassController.state
        schedulePillBackdropCapture(80L)
        mainHandler.postDelayed({
            if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface &&
                tabManager.currentState()?.url != "about:blank"
            ) {
                overlayGlassController.onCaptureRequested()
                overlayBackdropState = overlayGlassController.state
                backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
            }
        }, 80L)
    }

    private fun ownerKeyFrom(ms: com.etched.browser.engineapi.MediaPlaybackState): MediaOwnerKey =
        MediaOwnerKey(
            tabId = ms.tabId,
            profileId = ms.profileId,
            sessionToken = ms.sessionToken,
            viewToken = ms.viewToken,
            navigationGeneration = ms.navigationGeneration,
            isPrivate = ms.isPrivate,
        )

    private fun buildServiceSnapshot(ms: com.etched.browser.engineapi.MediaPlaybackState?): BoundedMediaSnapshot? {
        if (ms == null || !ms.isActive || ms.isPrivate) return null
        val owner = ownerKeyFrom(ms)
        if (!owner.isValid) return null
        val durationSec = if (ms.durationMs > 0L) ms.durationMs / 1000.0 else Double.POSITIVE_INFINITY
        val positionSec = if (ms.positionMs >= 0L) ms.positionMs / 1000.0 else -1.0
        val base = MediaIdentityRules.buildBoundedSnapshot(
            owner = owner,
            rawTitle = ms.title,
            rawUrl = ms.origin.ifBlank { tabManager.runtimeStates.value[ms.tabId]?.url.orEmpty() },
            positionSeconds = positionSec,
            durationSeconds = durationSec,
            playbackRate = ms.playbackRate.toDouble(),
            isPlaying = ms.isPlaying,
            hasVideo = ms.hasVideo,
            videoWidth = ms.videoWidth,
            videoHeight = ms.videoHeight,
        ) ?: return null
        return if (ms.canSeek && ms.durationMs > 0L) base else base.copy(canSeek = false)
    }

    private fun enterInAppPipWithBackdrop() {
        val prev = inAppPipPageSnapshot
        var entered = false
        val activate = {
            if (!entered) {
                entered = true
                inAppPipState.value = true
                inAppPipActive = true
            }
        }
        val fallback = Runnable { activate() }
        mainHandler.postDelayed(fallback, 180L)
        engine.captureVisiblePixels { bmp ->
            mainHandler.removeCallbacks(fallback)
            if (bmp != null && !bmp.isRecycled) {
                val copy = runCatching {
                    bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
                }.getOrNull()
                if (!bmp.isRecycled) bmp.recycle()
                runOnUiThread {
                    inAppPipPageSnapshot = copy
                    if (prev != null && prev !== copy && !prev.isRecycled) {
                        mainHandler.postDelayed({ if (!prev.isRecycled) prev.recycle() }, 250L)
                    }
                    activate()
                }
            } else {
                runOnUiThread { activate() }
            }
        }
    }

    private fun clearInAppPipState() {
        clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
        clearInAppPipRunnable = null
        inAppPipState.value = false
        inAppPipActive = false
        val old = inAppPipPageSnapshot
        inAppPipPageSnapshot = null
        if (old != null && !old.isRecycled) {
            mainHandler.postDelayed({ if (!old.isRecycled) old.recycle() }, 250L)
        }
    }

    override fun onDestroy() {
        clearInAppPipState()
        updaterManager?.destroy()
        if (backdropSourceCreated) backdropSource.destroy()
        if (::translationController.isInitialized) translationController.destroy()
        downloadNetworkMonitor?.unregister()
        downloadNetworkMonitor = null
        downloadManagerInstance?.shutdown()
        downloadManagerInstance = null
        engine.cancelAllPrompts()
        engine.destroy()
        if (::tabManager.isInitialized) tabManager.destroy()
        runCatching { placesDb.close() }
        mainHandler.removeCallbacksAndMessages(null)
        mediaScope.cancel()
        mediaCommandGateway.clearOnTeardown()
        MediaPlaybackService.clearCommandSinks()
        MediaPlaybackService.stop(this)
        if (::pipController.isInitialized) pipController.onDestroy()
        runCatching { unregisterReceiver(pipActionReceiver) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            wallpaperColorsListener?.let { listener ->
                runCatching {
                    WallpaperManager.getInstance(applicationContext).removeOnColorsChangedListener(listener)
                }
            }
            wallpaperColorsListener = null
        }
        super.onDestroy()
        if (BuildConfig.DEBUG) {
            runCatching {
                Class.forName("com.etched.browser.debug.DebugObjectWatcher")
                    .getMethod("watch", Any::class.java, String::class.java)
                    .invoke(null, this, "MainActivity")
            }
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notifPermissionRequested) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionRequested = true
            runCatching { requestNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipController.onModeChanged(isInPictureInPictureMode, newConfig, tabManager.selectedTabId.value)
    }

    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        pipController.onUiStateChanged(pipState, tabManager.selectedTabId.value)
    }

    override fun onPictureInPictureRequested(): Boolean =
        pipController.onPictureInPictureRequested(
            mediaState = engine.media.state.value,
            selectedTabId = tabManager.selectedTabId.value,
            switchToTab = { tabId -> tabManager.selectTab(tabId) },
        )

    override fun onUserLeaveHint() {
        if (!isInPictureInPictureMode) {
            pipController.prepareAutomaticEntry(engine.media.state.value, tabManager.selectedTabId.value)
        }
        super.onUserLeaveHint()
    }

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY = "${BuildConfig.APPLICATION_ID}.pip.TOGGLE_PLAY"
        private const val ACTION_PIP_NEXT = "${BuildConfig.APPLICATION_ID}.pip.NEXT"
    }

    override fun onStart() {
        super.onStart()
        toastController.setForeground(true)
        updaterManager?.onAppForegrounded()
        if (syncManager.isEnabledFast) syncManager.onAppStart()
        backdropLifecycle.onStart()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        runCatching {
            val wm = getSystemService(android.view.WindowManager::class.java)
            if (wm != null && crossWindowBlurListener == null) {
                val listener = java.util.function.Consumer<Boolean> { _ ->
                    themeRefreshTick++
                    backdropLifecycle.onConfigurationOrThemeChanged()
                    backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                    pillGlassController.invalidate()
                    overlayGlassController.invalidate()
                    pillBackdropState = pillGlassController.state
                    overlayBackdropState = overlayGlassController.state
                    maybeDispatchResumeBackdropCapture()
                }
                wm.addCrossWindowBlurEnabledListener(mainExecutor, listener)
                crossWindowBlurListener = listener
            }
        }
        maybeDispatchResumeBackdropCapture()
    }

    override fun onResume() {
        super.onResume()
        ViewCompat.getRootWindowInsets(window.decorView)?.let(engine::onRootWindowInsetsChanged)
        ViewCompat.requestApplyInsets(window.decorView)
        pipController.reconcileOnResume(tabManager.selectedTabId.value)
        engine.onActivityResume()
        updaterManager?.onHostResumed()
        backdropLifecycle.onResume()
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        maybeDispatchResumeBackdropCapture()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        backdropLifecycle.onWindowFocusChanged(hasFocus)
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        if (hasFocus) {
            ViewCompat.getRootWindowInsets(window.decorView)?.let(engine::onRootWindowInsetsChanged)
            ViewCompat.requestApplyInsets(window.decorView)
            maybeDispatchResumeBackdropCapture()
        }
    }

    /** Records exit/back diagnostics (no URLs) so unexpected closes are visible without a PC. */
    private fun recordDiag(event: String) {
        runCatching {
            val prefs = getSharedPreferences("etched_diag", MODE_PRIVATE)
            prefs.edit()
                .putString("last_event", event)
                .putLong("last_event_ms", System.currentTimeMillis())
                .apply()
        }
    }

    override fun onStop() {
        super.onStop()
        toastController.setForeground(false)
        updaterManager?.onAppBackgrounded(isChangingConfigurations)
        if (!isChangingConfigurations && syncManager.isEnabledFast) {
            syncManager.onAppBackground(clearOnExitEnabled = false)
        }
        downloadToastCoalescer.resetBurst()
        recordDiag("onStop finishing=$isFinishing changingConfigs=$isChangingConfigurations")
        crossWindowBlurListener?.let { listener ->
            runCatching { getSystemService(android.view.WindowManager::class.java)?.removeCrossWindowBlurEnabledListener(listener) }
            crossWindowBlurListener = null
        }
        backdropLifecycle.onStopOrTrimMemory(releaseBitmaps = true)
        backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
        if (backdropSourceCreated) backdropSource.clear()
        pillBackdropSnapshot = null
        overlaySnapshot = null
        if (::thumbnailStore.isInitialized) thumbnailStore.trimMemory(aggressive = false)
        if (::blurredThumbnailCache.isInitialized) blurredThumbnailCache.trimMemory(aggressive = false)
        pillGlassController.invalidate()
        overlayGlassController.invalidate()
        pillBackdropState = pillGlassController.state
        overlayBackdropState = overlayGlassController.state
        captureCurrentThumbnail()
        engine.onActivityStop()
        tabManager.finalizeAllPendingCloses()
        tabManager.archiveIdleTabsNow()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            if (backdropSourceCreated) backdropSource.clear()
            pillBackdropSnapshot = null
            overlaySnapshot = null
            if (::thumbnailStore.isInitialized) thumbnailStore.trimMemory(aggressive = true)
            if (::blurredThumbnailCache.isInitialized) blurredThumbnailCache.trimMemory(aggressive = true)
            if (::faviconStore.isInitialized) faviconStore.trimMemory(aggressive = true)
            pillGlassController.invalidate()
            overlayGlassController.invalidate()
            pillBackdropState = pillGlassController.state
            overlayBackdropState = overlayGlassController.state
            if (backdropLifecycle.isForeground) {
                backdropLifecycle.onTrimMemoryWhileVisible()
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
                maybeDispatchResumeBackdropCapture()
            } else {
                backdropLifecycle.onStopOrTrimMemory(releaseBitmaps = true)
                backdropLifecycleEpoch = backdropLifecycle.lifecycleEpoch
            }
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if (::thumbnailStore.isInitialized) thumbnailStore.trimMemory(aggressive = false)
            if (::faviconStore.isInitialized) faviconStore.trimMemory(aggressive = false)
            tabManager.finalizeAllPendingCloses()
        }
    }
}
