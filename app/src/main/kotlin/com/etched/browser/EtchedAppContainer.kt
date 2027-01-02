// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.BlurredThumbnailCache
import com.etched.browser.browser.BottomBarProbeStore
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.DownloadStore
import com.etched.browser.browser.FaviconStore
import com.etched.browser.browser.FilterRuleStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.HostThemeColorCache
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThemeColorResolver
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.browser.ProviderAvailability
import com.etched.browser.browser.TranslationController
import com.etched.browser.browser.TranslationSession
import com.etched.browser.browser.download.AndroidDownloadNotifications
import com.etched.browser.browser.download.DownloadDbStore
import com.etched.browser.browser.download.DownloadHub
import com.etched.browser.browser.download.DownloadManager
import com.etched.browser.browser.download.DownloadNetworkMonitor
import com.etched.browser.browser.download.MediaStoreDownloadStorage
import com.etched.browser.browser.download.toDownloadManagerSettings
import com.etched.browser.browser.sync.BackupClosedTabEntry
import com.etched.browser.browser.sync.BackupSitePermission
import com.etched.browser.browser.sync.BackupTabEntry
import com.etched.browser.browser.sync.BackupWebAppEntry
import com.etched.browser.browser.sync.DeviceBackupCodec
import com.etched.browser.browser.sync.DeviceBackupSnapshot
import com.etched.browser.browser.sync.EtchedSyncManager
import com.etched.browser.browser.sync.SafSyncFolderBackend
import com.etched.browser.browser.sync.SyncAmoPolicy
import com.etched.browser.browser.sync.SyncExtensionEntry
import com.etched.browser.browser.sync.SyncFolderBackend
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncOpenTab
import com.etched.browser.browser.updater.AppUpdaterManager
import com.etched.browser.browser.updater.UpdateNotifications
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdaterConfig
import com.etched.browser.coreui.overlays.DownloadToastCoalescer
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.coreui.viewmodel.PlacesRepositoryPort
import com.etched.browser.coreui.viewmodel.ProfilesRepositoryPort
import com.etched.browser.coreui.viewmodel.SettingsStorePort
import com.etched.browser.coreui.viewmodel.ShieldFilterPort
import com.etched.browser.coreui.viewmodel.SyncManagerPort
import com.etched.browser.coreui.viewmodel.TabsRepositoryPort
import com.etched.browser.coreui.viewmodel.TranslationEnginePort
import com.etched.browser.coreui.viewmodel.TranslationTabPort
import com.etched.browser.coreui.viewmodel.UpdaterPort
import com.etched.browser.coreui.viewmodel.WebAppsRepositoryPort
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TranslationLanguageSetting
import com.etched.browser.engineapi.TranslationLanguageSupport
import com.etched.browser.engineapi.TranslationModel
import com.etched.browser.engineapi.TranslationProvider
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.ProfileInfo
import com.etched.browser.engineapi.ShortcutRecord
import com.etched.browser.enginegecko.GeckoEngine
import com.etched.browser.synconline.AndroidKeyStoreWebDavCredentialStore
import com.etched.browser.synconline.WebDavConfig
import com.etched.browser.synconline.WebDavSyncBackend
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.StateFlow

/**
 * Process-scoped dependency container holding `applicationContext`-backed stores, the single
 * [GeckoEngine] / `GeckoRuntime`, [TabManager], [DownloadManager], [EtchedSyncManager], and
 * [TranslationController]. Survives Activity recreation (rotation, Don't Keep Activities) without
 * creating duplicate runtimes or retaining any Activity/View context.
 */
class EtchedAppContainer(private val app: Application) {

    @Volatile
    var coldStartSplashPlayed: Boolean = false

    /**
     * Narrow callback bridge attached while a [MainActivity] is alive and cleared in `onDestroy()`.
     * Never retains the Activity instance once detached.
     */
    interface ActivityUiBridge {
        fun onOpenExtensionOptions(extId: String, url: String?)
        fun onExternalUriRequested(uri: String)
        fun onExternalAppPrompt(request: com.etched.browser.coreui.viewmodel.PendingExternalAppRequest)
        fun onNoAppAvailableToast()
        fun onHistoryUpdated(profileId: String, items: List<HistoryRecord>)
        fun onPlacesUpdated(
            profileId: String,
            bookmarks: List<BookmarkRecord>,
            history: List<HistoryRecord>,
            shortcuts: List<ShortcutRecord>,
        )
        fun onProfilesAndPlacesRestored(
            profiles: List<ProfileInfo>,
            activeProfileId: String,
            bookmarks: List<BookmarkRecord>,
            history: List<HistoryRecord>,
            shortcuts: List<ShortcutRecord>,
        )
        fun onSettingsUpdated()
        fun onToast(
            message: String,
            actionLabel: String? = null,
            kind: GlassToastKind = GlassToastKind.INFO,
            isError: Boolean = false,
            leadingDownloadIcon: Boolean = false,
            durationMs: Long? = null,
            onAction: (() -> Unit)? = null,
        )
        fun onDownloadStarted(item: DownloadItem)
        fun onDownloadCompleted(item: DownloadItem)
        fun onDownloadFailed(item: DownloadItem)
        fun onAlreadyDownloading(filename: String)
        fun onExternalDownload(request: ExternalDownloadRequest)
        fun onLinkLongPress(request: LinkPeekRequest)
        fun onScheduleThemeSettleSampling(tabId: String, url: String, includeSeries: Boolean)
        fun onFirstContentPaint()
        fun onSessionAttached(tabId: String)
        fun onSchedulePillBackdropCapture(delayMs: Long)
        fun onUnknownSourcesPermissionNeeded()
        fun onRequestNotificationPermission()
        fun onRestoreTabsToast(count: Int)
        fun getActiveProfileContextId(profileId: String): String
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val appContext: Context = app.applicationContext

    @Volatile
    private var uiBridge: ActivityUiBridge? = null

    @Volatile
    var pendingWebDavConfig: WebDavConfig? = null

    fun attachActivityBridge(bridge: ActivityUiBridge) {
        uiBridge = bridge
    }

    fun detachActivityBridge(bridge: ActivityUiBridge) {
        if (uiBridge === bridge) {
            uiBridge = null
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    val settingsStore: BrowserSettingsStore by lazy { BrowserSettingsStore(appContext) }
    val devToolsStore = com.etched.browser.browser.devtools.DevToolsSessionStore()
    val devToolsPickedElement = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, List<Int>>?>(null)
    internal val splashTimingStore: StartupSplashTimingStore by lazy {
        StartupSplashTimingStore(appContext)
    }
    val engine: GeckoEngine by lazy {
        val initialSettings = settingsStore.state.value
        GeckoEngine(
            appContext = appContext,
            isDebug = BuildConfig.DEBUG,
            initialFissionEnabled = initialSettings.fissionEnabled,
            initialFingerprintingProtection = initialSettings.fingerprintingProtectionEnabled,
            initialRemoteDebuggingEnabled = initialSettings.remoteDebuggingEnabled,
            initialAboutConfigEnabled = initialSettings.aboutConfigEnabled,
        ).also { eng ->
            eng.devTools.setEventSink(
                onConsole = { ev ->
                    if (!settingsStore.state.value.devToolsEnabled) return@setEventSink
                    val tab = tabManager.tabs.value.firstOrNull { it.id == ev.tabId } ?: return@setEventSink
                    val locked = profileLockController.state.value.isLocked(tab.profileId)
                    devToolsStore.recordConsole(ev, tab.profileId, tab.isPrivate, locked)
                },
                onNetwork = { ev ->
                    if (!settingsStore.state.value.devToolsEnabled) return@setEventSink
                    val tab = tabManager.tabs.value.firstOrNull { it.id == ev.tabId } ?: return@setEventSink
                    val locked = profileLockController.state.value.isLocked(tab.profileId)
                    devToolsStore.recordNetwork(ev, tab.profileId, tab.isPrivate, locked)
                },
                onElementPicked = { tabId, path ->
                    if (!settingsStore.state.value.devToolsEnabled) return@setEventSink
                    val tab = tabManager.tabs.value.firstOrNull { it.id == tabId } ?: return@setEventSink
                    if (profileLockController.state.value.isLocked(tab.profileId)) return@setEventSink
                    devToolsPickedElement.value = tabId to path
                },
            )
            eng.onOpenExtensionOptionsPage = { extId, url ->
                runOnMain { uiBridge?.onOpenExtensionOptions(extId, url) }
            }
            eng.onClearExtensionHistory = { sinceMs ->
                val pid = settingsStore.state.value.activeProfileId
                BgExecutors.io.execute {
                    if (sinceMs <= 0L) placesDb.clearHistory(pid) else placesDb.clearHistorySince(pid, sinceMs)
                    val updated = placesDb.listHistory(pid)
                    runOnMain { uiBridge?.onHistoryUpdated(pid, updated) }
                }
            }
            eng.onClearExtensionDownloads = {
                downloadManagerInstance?.clearFinished()
            }
            eng.onExternalUriRequested = { uri ->
                runOnMain { uiBridge?.onExternalUriRequested(uri) }
            }
            eng.onAppLinkNavigation = { req ->
                appLinkHandler.handleNavigation(req)
            }
        }
    }

    val appLinkPreferenceStore: com.etched.browser.browser.AppLinkPreferenceStore by lazy {
        com.etched.browser.browser.AppLinkPreferenceStore(appContext)
    }

    internal val appLinkHandler: AppLinkHandler by lazy {
        AppLinkHandler(
            appContext = appContext,
            settingsStore = settingsStore,
            appLinkPreferenceStore = appLinkPreferenceStore,
            profileIdForTab = { tabId ->
                tabManager.tabs.value.firstOrNull { it.id == tabId }?.profileId
                    ?: settingsStore.state.value.activeProfileId
            },
            onPromptUser = { req ->
                runOnMain { uiBridge?.onExternalAppPrompt(req) }
            },
            onShowNoAppToast = {
                runOnMain { uiBridge?.onNoAppAvailableToast() }
            },
        )
    }

    val placesDb: HistoryBookmarkDb by lazy { HistoryBookmarkDb(appContext) }
    val tabStore: TabStore by lazy { TabStore(appContext.filesDir) }
    val thumbnailStore: ThumbnailStore by lazy { ThumbnailStore(appContext.cacheDir) }
    val blurredThumbnailCache: BlurredThumbnailCache by lazy { BlurredThumbnailCache() }
    val downloadStore: DownloadStore by lazy { DownloadStore(appContext.filesDir) }
    val hostThemeCache: HostThemeColorCache by lazy { HostThemeColorCache(appContext) }
    val bottomBarProbeStore: BottomBarProbeStore by lazy {
        BottomBarProbeStore(
            debugLogger = if (BuildConfig.DEBUG) { msg -> android.util.Log.d("EtchedBottomBar", msg) } else null,
        )
    }

    val faviconStore: FaviconStore by lazy {
        FaviconStore(
            cacheDir = appContext.cacheDir,
            canFetch = { engine.isStarted },
            fetcher = { url, origin, isPrivate -> engine.fetchFavicon(url, origin, isPrivate) },
            userAgentProvider = { engine.currentUserAgent() },
        )
    }

    val filterRuleStore: FilterRuleStore by lazy {
        FilterRuleStore(
            appContext,
            appContext.filesDir,
            userAgentProvider = { engine.currentUserAgent() },
        )
    }

    val themeColorResolver: ThemeColorResolver by lazy {
        ThemeColorResolver(
            hostCache = hostThemeCache,
            debugLogger = if (BuildConfig.DEBUG) {
                { msg -> android.util.Log.d("etched.theme", msg) }
            } else {
                null
            },
        )
    }

    val webDavCredentialStore: AndroidKeyStoreWebDavCredentialStore by lazy {
        AndroidKeyStoreWebDavCredentialStore(appContext)
    }

    val profileLockController: com.etched.browser.browser.ProfileLockController by lazy {
        com.etched.browser.browser.ProfileLockController().apply {
            syncLockedProfiles(settingsStore.state.value.lockedProfileIds)
        }
    }

    val devicePrivacyGuard: com.etched.browser.browser.DevicePrivacyGuard by lazy {
        com.etched.browser.browser.DevicePrivacyGuard(
            settingsStore = settingsStore,
            profileLockController = profileLockController,
            isRuntimeReady = { engine.isStarted },
            clearEngineData = { opts, onComplete -> engine.storage.clear(opts, onComplete) },
            clearHistoryAndClosedAllProfiles = {
                placesDb.listProfiles().forEach { profile ->
                    placesDb.clearHistory(profile.id)
                    placesDb.clearSearchHistory(profile.id)
                }
                tabStore.clearClosed()
            },
            clearPersistedTabsOnColdStart = {
                tabStore.clearAllTabs()
            },
            clearCachesAfterExit = {
                runCatching { faviconStore.clearAll() }
                runCatching { themeColorResolver.clearPersistedHostCache() }
            },
        )
    }

    val splitViewController: com.etched.browser.browser.SplitViewController by lazy {
        com.etched.browser.browser.SplitViewController()
    }

    @Volatile
    private var spacesStoreInstance: com.etched.browser.browser.SpacesStore? = null

    val isSpacesStoreInitialized: Boolean
        get() = spacesStoreInstance != null

    val spacesStore: com.etched.browser.browser.SpacesStore by lazy {
        com.etched.browser.browser.SpacesStore(
            filesDir = appContext.filesDir,
            loadSynchronously = false,
        ).also { store ->
            spacesStoreInstance = store
        }
    }

    val websiteBlockerManager: com.etched.browser.browser.blocker.WebsiteBlockerManager by lazy {
        com.etched.browser.browser.blocker.WebsiteBlockerManager(
            filesDir = appContext.filesDir,
            userAgentProvider = { engine.currentUserAgent(desktopMode = false) },
            onConfigMirrored = { encoded ->
                settingsStore.update { s ->
                    if (s.websiteBlockerJson == encoded) s else s.copy(websiteBlockerJson = encoded)
                }
            },
        ).also { mgr ->
            mgr.restoreFromBackupJsonIfEmpty(settingsStore.state.value.websiteBlockerJson)
        }
    }

    val tabManager: TabManager by lazy {
        TabManager(
            engine = engine,
            store = tabStore,
            thumbnails = thumbnailStore,
            settings = settingsStore,
            themeResolver = themeColorResolver,
            blurredThumbnails = blurredThumbnailCache,
            bottomBarStore = bottomBarProbeStore,
            faviconStore = faviconStore,
            onPrivateTabsClearedCallback = {
                filterRuleStore.clearPrivateAllowlist()
                engine.settings.setPrivateAllowlist(emptySet())
                appLinkHandler.clearAllTabSessions()
            },
            onNavigationSettledTrigger = { settledTabId, settledUrl ->
                uiBridge?.onScheduleThemeSettleSampling(
                    tabId = settledTabId,
                    url = settledUrl,
                    includeSeries = !ThemeColorResolver.isSpecialOrInternalPage(settledUrl),
                )
            },
            onFirstContentPaint = {
                uiBridge?.onFirstContentPaint()
            },
            onVisitRecorded = { visitProfileId, url, title ->
                placesDb.recordVisit(visitProfileId, url, title)
                val updatedHistory = placesDb.listHistory(visitProfileId, 2_000)
                runOnMain { uiBridge?.onHistoryUpdated(visitProfileId, updatedHistory) }
                uiBridge?.onSchedulePillBackdropCapture(100L)
            },
            onDownload = { url, fileName, bytes ->
                val activeTab = runCatching { tabManager.currentState() }.getOrNull()
                val activePid = activeTab?.tabId?.let { id ->
                    tabManager.tabs.value.firstOrNull { it.id == id }?.profileId
                } ?: settingsStore.state.value.activeProfileId
                uiBridge?.onExternalDownload(
                    ExternalDownloadRequest(
                        requestId = UUID.randomUUID().toString(),
                        tabId = activeTab?.tabId.orEmpty(),
                        url = url,
                        filename = fileName,
                        totalBytes = bytes,
                        isPrivate = activeTab?.isPrivate == true,
                        profileId = activePid,
                    ),
                )
            },
            onExternalDownloadCallback = { request ->
                val resolvedPid = request.tabId
                    .takeIf { it.isNotBlank() }
                    ?.let { id -> tabManager.tabs.value.firstOrNull { it.id == id }?.profileId }
                    ?: request.profileId.takeIf { it.isNotBlank() }
                    ?: settingsStore.state.value.activeProfileId
                uiBridge?.onExternalDownload(request.copy(profileId = resolvedPid))
            },
            onTabClosedForDownloads = { tabId ->
                downloadManagerInstance?.cancelTransfersForTab(tabId)
                appLinkHandler.clearTabSession(tabId)
                devToolsStore.onTabClosed(tabId)
            },
            smallestScreenWidthDpProvider = {
                appContext.resources?.configuration?.smallestScreenWidthDp ?: 0
            },
            onLinkLongPressCallback = { req ->
                uiBridge?.onLinkLongPress(req)
            },
            onNavigationBlockedCallback = { tabId, event ->
                runOnMain {
                    uiBridge?.onToast(
                        message = event.message,
                        actionLabel = com.etched.browser.engineapi.PopupBlockingPolicy.OPEN_ANYWAY,
                        kind = GlassToastKind.ACTION,
                        durationMs = 5_000L,
                        onAction = { tabManager.allowBlockedNavigation(tabId, event) },
                    )
                }
            },
            isWebsiteBlocked = { url, profileId ->
                websiteBlockerManager.isBlocked(url, profileId)
            },
            onWebsiteBlockedCallback = { _, host ->
                runOnMain {
                    uiBridge?.onToast(
                        message = "Blocked: $host",
                        actionLabel = null,
                        kind = GlassToastKind.INFO,
                        durationMs = 3_000L,
                        onAction = null,
                    )
                }
            },
            onPrivateTabOpenedCallback = { _, _ -> },
            onFrontTabChangedCallback = { _, _ -> },
            onSplitTabInvalidated = { tabId ->
                splitViewController.onTabClosed(tabId)
                if (!splitViewController.state.value.isActive) {
                    engine.destroySecondaryView()
                }
            },
            onSessionAttachedCallback = { attachedTabId ->
                uiBridge?.onSessionAttached(attachedTabId)
            },
        ).also { tm ->
            if (BuildConfig.DEBUG) {
                runCatching {
                    val rec = Class.forName("com.etched.browser.progress.ProgressDebugRecorder")
                    val instance = rec.getField("INSTANCE").get(null)
                    val recordMethod = rec.getMethod(
                        "record",
                        String::class.java,
                        PageLoadEvent::class.java,
                        Boolean::class.javaPrimitiveType,
                        LoadProgressPhase::class.java,
                        Int::class.javaPrimitiveType,
                        Boolean::class.javaPrimitiveType,
                    )
                    tm.setProgressDebugObserver { tabId, event, isSelected, result ->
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
        }
    }

    val translationController: TranslationController by lazy {
        TranslationController(
            engine = engine.translations,
            settingsStore = settingsStore,
            sessionPageTranslation = tabManager::sessionPageTranslation,
            navigateReplacingHistory = tabManager::navigateReplacingHistory,
            isNetworkMetered = {
                appContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
            },
            onToast = { msg -> runOnMain { uiBridge?.onToast(msg) } },
        ).also { tc ->
            tabManager.translationController = tc
        }
    }

    val translationTabPort: TranslationTabPort by lazy {
        object : TranslationTabPort {
            override val selectedTabId: StateFlow<String?> get() = tabManager.selectedTabId
            override fun currentState(): TabRuntimeState? = tabManager.currentState()
        }
    }

    val translationEnginePort: TranslationEnginePort by lazy {
        object : TranslationEnginePort {
            override val tabStates get() = translationController.tabStates
            override val isOnDeviceSupported get() = translationController.isOnDeviceSupported
            override val onDeviceLanguages get() = translationController.onDeviceLanguages
            override val models get() = translationController.models
            override val languageSettings get() = translationController.languageSettings
            override val neverTranslateSites get() = translationController.neverTranslateSites
            override fun defaultProvider(): TranslationProvider = translationController.defaultProvider()
            override fun defaultTargetLanguage(): String = translationController.defaultTargetLanguage()
            override fun providerAvailability(
                provider: TranslationProvider,
                isPrivate: Boolean,
                pageUrl: String,
            ): ProviderAvailability = translationController.providerAvailability(provider, isPrivate, pageUrl)
            override fun translate(tabId: String, provider: TranslationProvider, fromLang: String, toLang: String) =
                translationController.translate(tabId, provider, fromLang, toLang)
            override fun cancelTranslation(tabId: String) = translationController.cancelTranslation(tabId)
            override fun restoreOriginal(tabId: String) = translationController.restoreOriginal(tabId)
            override fun dismissOffer(tabId: String) = translationController.dismissOffer(tabId)
            override fun confirmConsent(tabId: String, allowAlways: Boolean) =
                translationController.confirmConsent(tabId, allowAlways)
            override fun cancelConsent(tabId: String) = translationController.cancelConsent(tabId)
            override fun confirmMeteredDownload(tabId: String) =
                translationController.confirmMeteredDownload(tabId)
            override fun cancelMeteredDownload(tabId: String) =
                translationController.cancelMeteredDownload(tabId)
            override fun setOfferEnabled(enabled: Boolean) = translationController.setOfferEnabled(enabled)
            override fun setProviderConsent(provider: TranslationProvider, allowed: Boolean) =
                translationController.setProviderConsent(provider, allowed)
            override fun downloadModel(code: String) = translationController.downloadModel(code)
            override fun deleteModel(code: String) = translationController.deleteModel(code)
            override fun deleteAllModels() = translationController.deleteAllModels()
            override fun setLanguageSetting(code: String, setting: TranslationLanguageSetting) =
                translationController.setLanguageSetting(code, setting)
            override fun setNeverTranslateSite(tabId: String, never: Boolean) =
                translationController.setNeverTranslateSite(tabId, never)
            override fun removeNeverTranslateSite(host: String) =
                translationController.removeNeverTranslateSite(host)
            override fun refreshModels() = translationController.refreshModels()
            override fun refreshSettingsLists() = translationController.refreshSettingsLists()
            override fun refreshRuntimeSupport() = translationController.refreshRuntimeSupport()
        }
    }

    val updaterEffectiveEnabled: Boolean =
        UpdaterConfig.isUpdaterAllowedForApplicationId(
            buildFlagEnabled = BuildConfig.UPDATER_ENABLED,
            applicationId = BuildConfig.APPLICATION_ID,
        )

    val updaterManager: AppUpdaterManager? by lazy {
        if (!updaterEffectiveEnabled) {
            null
        } else {
            val debugMockProvider: () -> String? = if (BuildConfig.DEBUG) {
                {
                    runCatching {
                        val hook = Class.forName("com.etched.browser.updater.UpdaterDebugHook")
                        val instance = hook.getField("INSTANCE").get(null)
                        val method = hook.getMethod("mockBaseUrl", Context::class.java)
                        method.invoke(instance, appContext) as? String
                    }.getOrNull()
                }
            } else {
                { null }
            }
            AppUpdaterManager(
                appContext = appContext,
                updaterEnabled = true,
                installedVersionName = BuildConfig.VERSION_NAME,
                installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
                settingsStore = settingsStore,
                isNetworkMetered = {
                    appContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
                },
                notifications = UpdateNotifications(
                    context = appContext,
                    iconResId = R.drawable.ic_launcher_monochrome,
                    launchIntentFactory = {
                        Intent(appContext, MainActivity::class.java).apply {
                            action = UpdateNotifications.actionOpenUpdate(appContext.packageName)
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                    },
                ),
                debugMockBaseUrlProvider = debugMockProvider,
                onUnknownSourcesPermissionNeeded = { runOnMain { uiBridge?.onUnknownSourcesPermissionNeeded() } },
                onRequestNotificationPermission = { runOnMain { uiBridge?.onRequestNotificationPermission() } },
                onToast = { msg -> runOnMain { uiBridge?.onToast(msg) } },
            )
        }
    }

    val tabsRepositoryPort: TabsRepositoryPort by lazy {
        object : TabsRepositoryPort {
            override val tabs get() = tabManager.tabs
            override val selectedTabId get() = tabManager.selectedTabId
            override val runtimeStates get() = tabManager.runtimeStates
            override val closedTabs get() = tabManager.closedTabs
            override val archivedTabs get() = tabManager.archivedTabs
            override val undoBannerTab get() = tabManager.undoBannerTab
            override fun selectTab(tabId: String) = tabManager.selectTab(tabId)
            override fun closeTab(tabId: String) = tabManager.closeTab(tabId)
            override fun togglePinTab(tabId: String) = tabManager.togglePinTab(tabId)
            override fun toggleKeepTabOpen(tabId: String) = tabManager.toggleKeepTabOpen(tabId)
            override fun reopenClosedTab(closedId: String?) = tabManager.reopenClosedTab(closedId)
            override fun restoreArchivedTab(archiveId: String) = tabManager.restoreArchivedTab(archiveId)
            override fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean =
                tabManager.setTabDesktopMode(tabId, enabled)
            override fun dismissUndoBanner() = tabManager.clearUndoBanner()
            override fun undoCloseLast() = tabManager.undoLastClose()
        }
    }

    internal fun syncShieldForActiveProfile(profileId: String, contextId: String? = null) {
        val pid = profileId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
        val ctx = contextId?.trim()?.ifBlank { null }
            ?: if (pid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) {
                com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            } else {
                tabManager.profileContextIdResolver(pid)?.ifBlank { pid } ?: pid
            }
        engine.settings.setActiveAllowlistContext(ctx)
        engine.settings.setCosmeticHostResolver { host ->
            filterRuleStore.cosmeticPayloadForHost(host, pid, isPrivate = false)
        }
        val cfg = filterRuleStore.config.value
        engine.settings.setCookieBannerConfig(
            cfg.cookieBannerMode,
            cfg.cookieBannerSitesOffFor(pid).toSet(),
        )
    }

    internal fun pushCompiledFilters(compiled: com.etched.browser.browser.CompiledFilters) {
        val ctxToProfileId = LinkedHashMap<String, String>()
        runCatching {
            placesDb.listProfiles().forEach { p ->
                ctxToProfileId[p.contextId] = p.id
            }
        }
        val byContext = LinkedHashMap<String, Set<String>>()
        compiled.profileAllowlistedHosts.forEach { (pid, hosts) ->
            val ctx = if (pid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) {
                com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            } else {
                tabManager.profileContextIdResolver(pid)?.ifBlank { pid } ?: pid
            }
            ctxToProfileId.putIfAbsent(ctx, pid)
            byContext[ctx] = (byContext[ctx].orEmpty() + hosts)
        }
        val activePid = settingsStore.state.value.activeProfileId
        val activeCtx = if (activePid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) {
            com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        } else {
            tabManager.profileContextIdResolver(activePid)?.ifBlank { activePid } ?: activePid
        }
        engine.settings.setCosmeticHostResolver { host ->
            filterRuleStore.cosmeticPayloadForHost(host, activePid, isPrivate = false)
        }
        engine.settings.setScopedCosmeticHostResolver { host, contextId, isPrivate ->
            val resolvedPid = if (contextId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) {
                com.etched.browser.engineapi.DEFAULT_PROFILE_ID
            } else {
                ctxToProfileId[contextId] ?: contextId
            }
            filterRuleStore.cosmeticPayloadForHost(host, resolvedPid, isPrivate)
        }
        engine.settings.setProfileAllowlists(byContext, activeCtx)
        engine.settings.setPrivateAllowlist(filterRuleStore.privateAllowlistedHosts.value)
        engine.settings.updateFilterRules(
            compiled.blockedDomains,
            compiled.blockedPatterns,
            compiled.globalAllowlistedHosts,
        )
        val cfg = filterRuleStore.config.value
        engine.settings.setCookieBannerConfig(
            cfg.cookieBannerMode,
            cfg.cookieBannerSitesOffFor(activePid).toSet(),
        )
        engine.settings.setCosmeticFiltersEnabled(filterRuleStore.config.value.cosmeticFiltersEnabled)
    }

    val shieldFilterPort: ShieldFilterPort by lazy {
        object : ShieldFilterPort {
            override val config get() = filterRuleStore.config
            override val syncingListIds get() = filterRuleStore.syncingListIds
            override val privateAllowlistedHosts get() = filterRuleStore.privateAllowlistedHosts

            private fun pushCompiled(compiled: com.etched.browser.browser.CompiledFilters) {
                pushCompiledFilters(compiled)
            }

            override fun update(transform: (com.etched.browser.engineapi.FilterRuleConfig) -> com.etched.browser.engineapi.FilterRuleConfig) {
                filterRuleStore.update(transform) { pushCompiled(it) }
            }

            override fun togglePrivateAllowlist(site: String) {
                filterRuleStore.togglePrivateAllowlist(site)
                engine.settings.setPrivateAllowlist(filterRuleStore.privateAllowlistedHosts.value)
            }

            override fun addRemoteList(url: String, name: String, onError: (String?) -> Unit) {
                filterRuleStore.addRemoteList(url, name) { result, compiled ->
                    if (compiled != null) pushCompiled(compiled)
                    runOnMain { onError(result.exceptionOrNull()?.message) }
                }
            }

            override fun toggleRemoteList(id: String, enabled: Boolean) {
                filterRuleStore.toggleRemoteList(id, enabled) { pushCompiled(it) }
            }

            override fun refreshRemoteList(id: String) {
                filterRuleStore.refreshRemoteList(id) { _, compiled ->
                    if (compiled != null) pushCompiled(compiled)
                }
            }

            override fun refreshAllRemoteLists() {
                filterRuleStore.refreshAllRemoteLists { pushCompiled(it) }
            }

            override fun removeRemoteList(id: String) {
                filterRuleStore.removeRemoteList(id) { pushCompiled(it) }
            }

            override fun testUrl(url: String): String? = filterRuleStore.testUrl(url)
        }
    }

    val syncManagerPort: SyncManagerPort by lazy {
        object : SyncManagerPort {
            override val uiState get() = syncManager.uiState
            override fun syncNow() = syncManager.syncNow()
            override fun setBackendKind(kind: com.etched.browser.browser.sync.SyncBackendKind) = syncManager.setBackendKind(kind)
            override fun setToggle(key: String, enabled: Boolean) = syncManager.setToggle(key, enabled)
            override fun setDeviceName(name: String) = syncManager.setDeviceName(name)
            override fun sendTabToDevice(deviceId: String, url: String, title: String) = syncManager.sendTabToDevice(deviceId, url, title)
            override fun consumeIncomingTab(id: String) = syncManager.consumeIncomingTab(id)
            override fun dismissIncomingTab(id: String) = syncManager.dismissIncomingTab(id)
            override fun clearRestoreSummary() = syncManager.clearRestoreSummary()
            override fun clearNoticeMessage() = syncManager.clearNoticeMessage()
            override fun clearExtensionRestorePrompt() = syncManager.clearExtensionRestorePrompt()
            override fun clearShortcutRestorePrompt() = syncManager.clearShortcutRestorePrompt()
            override fun cancelDifferentVault() = syncManager.cancelDifferentVault()
            override fun cancelRestoreJoin() = syncManager.cancelRestoreJoin()
            override fun unlockWithPassphrase(passphrase: String, onDone: (Result<Unit>) -> Unit) =
                syncManager.unlockWithPassphrase(passphrase, onDone)
            override fun unlockDifferentVault(passphrase: String, onDone: (Result<Unit>) -> Unit) =
                syncManager.unlockDifferentVault(passphrase) { res -> onDone(res.map { }) }
            override fun confirmMergeDifferentVault(onDone: (Result<Unit>) -> Unit) =
                syncManager.confirmMergeDifferentVault(onDone)
            override fun removeDevice(deviceId: String, onDone: (Result<Unit>) -> Unit) = syncManager.removeDevice(deviceId, onDone)
            override fun disconnectBackend(
                kind: com.etched.browser.browser.sync.SyncBackendKind,
                deleteRemote: Boolean,
                onDone: (Result<Unit>) -> Unit,
            ) = syncManager.disconnectBackend(kind, deleteRemote, onDone)
            override fun changePassphrase(oldPassphrase: String, newPassphrase: String, onDone: (Result<Unit>) -> Unit) =
                syncManager.changePassphrase(oldPassphrase, newPassphrase, onDone)
            override fun turnOff(deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit) = syncManager.turnOff(deleteRemote, onDone)
            override fun backupNow(onDone: ((Result<List<com.etched.browser.browser.sync.AvailableBackupItem>>) -> Unit)?) =
                syncManager.backupNow(onlyKind = null, onDone = onDone)
            override fun backupBackendNow(
                kind: com.etched.browser.browser.sync.SyncBackendKind,
                onDone: ((Result<List<com.etched.browser.browser.sync.AvailableBackupItem>>) -> Unit)?,
            ) = syncManager.backupNow(onlyKind = kind, onDone = onDone)
            override fun refreshAvailableBackups() = syncManager.refreshAvailableBackups()
            override fun setBackupSchedule(schedule: com.etched.browser.browser.sync.BackupSchedule) =
                syncManager.setBackupSchedule(schedule)
            override fun setKeepLastN(count: Int) = syncManager.setKeepLastN(count)
            override fun validateBackupForPreview(
                item: com.etched.browser.browser.sync.AvailableBackupItem,
                onDone: (Result<com.etched.browser.browser.sync.ValidatedBackupPreview>) -> Unit,
            ) = syncManager.validateBackupForPreview(item, onDone)
            override fun confirmApplyValidatedRestore(
                mode: com.etched.browser.browser.sync.RestoreMode,
                linkDestinationIfUnconfigured: Boolean,
                onDone: (Result<com.etched.browser.browser.sync.RestoreSummary>) -> Unit,
            ) = syncManager.confirmApplyValidatedRestore(mode, linkDestinationIfUnconfigured, onDone)
            override fun cancelValidatedRestore() = syncManager.cancelValidatedRestore()
        }
    }

    val webAppsRepositoryPort: WebAppsRepositoryPort by lazy {
        object : WebAppsRepositoryPort {
            override fun listAllWebApps() = placesDb.listAllWebApps()
        }
    }

    val profilesRepositoryPort: ProfilesRepositoryPort by lazy {
        object : ProfilesRepositoryPort {
            override fun listProfiles() = placesDb.listProfiles()
            override fun createProfile(name: String, colorIndex: Int, icon: String, emoji: String) =
                placesDb.createProfile(name, colorIndex, icon, emoji)
            override fun updateProfile(
                profileId: String,
                name: String,
                colorIndex: Int,
                icon: String?,
                emoji: String?,
            ) = placesDb.updateProfile(profileId, name, colorIndex, icon, emoji)
            override fun setProfileLocked(profileId: String, locked: Boolean) =
                placesDb.setProfileLocked(profileId, locked)
        }
    }

    val placesRepositoryPort: PlacesRepositoryPort by lazy {
        object : PlacesRepositoryPort {
            override fun listBookmarksForProfile(profileId: String) = placesDb.listBookmarksForProfile(profileId)
            override fun listHistory(profileId: String, limit: Int) = placesDb.listHistory(profileId, limit)
            override fun listShortcuts(profileId: String) = placesDb.listShortcuts(profileId)
            override fun addBookmark(profileId: String, url: String, title: String) =
                placesDb.addBookmark(profileId, url, title)
            override fun removeBookmark(profileId: String, url: String) = placesDb.removeBookmark(profileId, url)
            override fun updateBookmarkTitle(profileId: String, url: String, title: String) =
                placesDb.updateBookmarkTitle(profileId, url, title)
            override fun setBookmarkFolder(profileId: String, url: String, folder: String) =
                placesDb.setBookmarkFolder(profileId, url, folder)
            override fun getHistoryEntry(profileId: String, url: String) = placesDb.getHistoryEntry(profileId, url)
            override fun deleteHistory(profileId: String, url: String) = placesDb.deleteHistory(profileId, url)
            override fun restoreHistory(profileId: String, record: HistoryRecord) =
                placesDb.restoreHistory(profileId, record)
            override fun clearHistory(profileId: String) = placesDb.clearHistory(profileId)
            override fun clearHistorySince(profileId: String, cutoffEpochMs: Long) =
                placesDb.clearHistorySince(profileId, cutoffEpochMs)
            override fun clearSearchHistory(profileId: String) = placesDb.clearSearchHistory(profileId)
            override fun addShortcut(profileId: String, record: ShortcutRecord) =
                placesDb.addShortcut(profileId, record)
            override fun removeShortcut(profileId: String, id: String) = placesDb.removeShortcut(profileId, id)
            override fun restoreShortcut(profileId: String, record: ShortcutRecord) =
                placesDb.restoreShortcut(profileId, record)
            override fun updateShortcut(profileId: String, id: String, title: String, url: String, colorArgb: Int?) =
                placesDb.updateShortcut(profileId, id, title, url, colorArgb)
            override fun reorderShortcuts(profileId: String, orderedIds: List<String>) =
                placesDb.reorderShortcuts(profileId, orderedIds)
        }
    }

    val settingsStorePort: SettingsStorePort by lazy {
        object : SettingsStorePort {
            override val state: StateFlow<BrowserSettings> get() = settingsStore.state
            override fun update(transform: (BrowserSettings) -> BrowserSettings) =
                settingsStore.update(transform)
        }
    }

    val updaterPort: UpdaterPort? by lazy {
        updaterManager?.let { manager ->
            object : UpdaterPort {
                override val state get() = manager.state
                override val bannerRelease get() = manager.bannerRelease
                override val lastCheckedAtMs get() = manager.lastCheckedAtMs
                override val hasPendingUpdate get() = manager.hasPendingUpdate
                override val showWhatsNewBanner get() = manager.showWhatsNewBanner
                override val launchToastRelease get() = manager.launchToastRelease
                override val skippedVersionFlow get() = manager.skippedVersionFlow
                override val isFirstLaunchFreshInstall get() = manager.isFirstLaunchFreshInstall
                override val launchShownThisLaunch get() = manager.launchShownThisLaunch
                override val launchDismissedThisSession get() = manager.launchDismissedThisSession
                override fun checkForUpdates(manual: Boolean) = manager.checkForUpdates(manual)
                override fun startDownload(release: UpdateRelease) = manager.startDownload(release)
                override fun cancelDownload() = manager.cancelDownload()
                override fun installReadyApk() = manager.installReadyApk()
                override fun skipVersion(release: UpdateRelease) = manager.skipVersion(release)
                override fun dismissBanner(markShown: Boolean) = manager.dismissBanner(markShown)
                override fun dismissWhatsNewBanner() = manager.dismissWhatsNewBanner()
                override fun markLaunchToastShown() = manager.markLaunchToastShown()
                override fun consumeLaunchToast(dismissed: Boolean) = manager.consumeLaunchToast(dismissed)
                override fun onHostResumed() = manager.onHostResumed()
                override fun onAppIdleAfterFirstFrame() = manager.onAppIdleAfterFirstFrame()
                override fun onAppForegrounded() = manager.onAppForegrounded()
                override fun onAppBackgrounded(isChangingConfigurations: Boolean) =
                    manager.onAppBackgrounded(isChangingConfigurations)
            }
        }
    }

    @Volatile
    var downloadManagerInstance: DownloadManager? = null
        private set

    private var downloadNetworkMonitor: DownloadNetworkMonitor? = null

    fun ensureDownloadManager(): DownloadManager {
        settingsStore.migrateUnmeteredDefaultOnce()
        downloadManagerInstance?.let { return it }
        synchronized(this) {
            downloadManagerInstance?.let { return it }
            val monitor = DownloadNetworkMonitor(appContext) {
                downloadManagerInstance?.resumeWaiting()
            }
            downloadNetworkMonitor = monitor
            val manager = DownloadManager(
                transportProvider = { engine.downloadTransport },
                storage = MediaStoreDownloadStorage(appContext),
                store = DownloadDbStore(appContext),
                settingsProvider = { settingsStore.state.value.toDownloadManagerSettings() },
                notificationSink = AndroidDownloadNotifications(appContext),
                serviceController = DownloadServiceControllerImpl(appContext),
                networkProvider = { monitor.state() },
                onExtensionInstall = { url ->
                    runOnMain { engine.extensions.installFromUrl(url) { } }
                },
                onDownloadStarted = { item ->
                    runOnMain { uiBridge?.onDownloadStarted(item) }
                },
                onDownloadCompleted = { item ->
                    runOnMain { uiBridge?.onDownloadCompleted(item) }
                },
                onDownloadFailed = { item ->
                    runOnMain { uiBridge?.onDownloadFailed(item) }
                },
                onAlreadyDownloading = { name ->
                    runOnMain { uiBridge?.onAlreadyDownloading(name) }
                },
                isDebug = BuildConfig.DEBUG,
            )
            downloadManagerInstance = manager
            DownloadHub.manager = manager
            monitor.register()
            manager.ensureInitialized()
            return manager
        }
    }

    val syncManager: EtchedSyncManager by lazy {
        EtchedSyncManager(
            context = appContext,
            placesDb = placesDb,
            settingsStore = settingsStore,
            openTabsProvider = {
                tabManager.tabs.value
                    .filter {
                        !it.isPrivate &&
                            it.profileId == DEFAULT_PROFILE_ID &&
                            SyncIds.isAllowedSyncUrl(it.url)
                    }
                    .map {
                        SyncOpenTab(
                            url = it.url,
                            title = it.title,
                            lastActiveMs = it.lastActiveEpochMs,
                        )
                    }
            },
            onPlacesUpdated = {
                val defaultPid = DEFAULT_PROFILE_ID
                BgExecutors.io.execute {
                    val b = placesDb.listBookmarksForProfile(defaultPid)
                    val h = placesDb.listHistory(defaultPid, 2_000)
                    val s = placesDb.listShortcuts(defaultPid)
                    runOnMain { uiBridge?.onPlacesUpdated(defaultPid, b, h, s) }
                }
            },
            onSettingsUpdated = {
                runOnMain { uiBridge?.onSettingsUpdated() }
            },
            onScheduleBackends = { folderEnabled, webDavEnabled ->
                val intervalMs = syncManager.uiState.value.backupSchedule.intervalMs
                EtchedSyncJobService.updateSchedule(
                    appContext,
                    folderEnabled = folderEnabled,
                    webDavEnabled = webDavEnabled,
                    intervalMs = intervalMs,
                )
            },
            onRestoreSummary = { msg ->
                runOnMain { uiBridge?.onToast(msg, kind = GlassToastKind.INFO) }
            },
            onlineBackendFactory = {
                val cfg = pendingWebDavConfig ?: webDavCredentialStore.load()
                cfg?.let { WebDavSyncBackend(it) }
            },
            hasNetwork = {
                val cm = appContext.getSystemService(ConnectivityManager::class.java)
                val net = cm?.activeNetwork
                val caps = net?.let { cm.getNetworkCapabilities(it) }
                caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            },
            onClearOnlineCredentials = {
                pendingWebDavConfig = null
                webDavCredentialStore.clear()
            },
            androidIdProvider = {
                runCatching {
                    Settings.Secure.getString(
                        appContext.contentResolver,
                        Settings.Secure.ANDROID_ID,
                    )
                }.getOrNull()
            },
            extensionsProvider = {
                runCatching {
                    engine.extensions.extensions.value
                        .filter { !BuiltInExtensions.isBuiltIn(it) }
                        .mapNotNull { ext ->
                            val amo = ext.amoListingUrl
                            if (amo != null && SyncAmoPolicy.isAllowedAmoListingUrl(amo)) {
                                SyncExtensionEntry(
                                    id = ext.id,
                                    name = ext.name,
                                    amoListingUrl = amo,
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
                runOnMain {
                    val count = tabManager.restoreTabsLazily(tabs, DEFAULT_PROFILE_ID)
                    if (count > 0) {
                        uiBridge?.onRestoreTabsToast(count)
                    }
                }
            },
            backupSnapshotBuilder = { vaultId, deviceId, nowMs, toggles ->
                val profiles = runCatching { placesDb.listProfiles() }.getOrDefault(emptyList())
                val selectedId = tabManager.selectedTabId.value
                val nonPrivateTabs = tabManager.tabs.value.filter { !it.isPrivate }
                val backupTabs = nonPrivateTabs.mapIndexedNotNull { idx, tab ->
                    if (!SyncIds.isAllowedSyncUrl(tab.url) && tab.url != "about:blank") {
                        null
                    } else {
                        BackupTabEntry(
                            url = tab.url,
                            title = tab.title,
                            profileId = tab.profileId,
                            order = idx,
                            pinned = tab.pinned,
                            desktopMode = tab.desktopMode,
                            isActive = tab.id == selectedId,
                            lastActiveMs = tab.lastActiveEpochMs,
                            spaceId = tab.spaceId,
                            folderId = tab.folderId,
                        )
                    }
                }
                val backupClosed = tabManager.closedTabs.value
                    .filter { !it.record.isPrivate && SyncIds.isAllowedSyncUrl(it.record.url) }
                    .map {
                        BackupClosedTabEntry(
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
                            BackupSitePermission(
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
                    .map { BackupWebAppEntry.fromRecord(it) }
                val allowedExts = runCatching {
                    engine.extensions.extensions.value
                        .filter { !BuiltInExtensions.isBuiltIn(it) }
                        .mapNotNull { ext ->
                            val amo = ext.amoListingUrl
                            if (amo != null && SyncAmoPolicy.isAllowedAmoListingUrl(amo)) {
                                SyncExtensionEntry(ext.id, ext.name, amo)
                            } else {
                                null
                            }
                        }
                }.getOrDefault(emptyList())
                val spacesBackup = spacesStore.exportAllForBackup()
                DeviceBackupSnapshot(
                    vaultId = vaultId,
                    deviceId = deviceId,
                    backedUpAtMs = nowMs,
                    activeProfileId = settingsStore.state.value.activeProfileId,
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
                    spaces = spacesBackup.spaces,
                    spaceFolders = spacesBackup.folders,
                    essentials = spacesBackup.essentials,
                    activeSpaceByProfile = spacesBackup.activeSpaceByProfile,
                )
            },
            onApplyFullBackup = { backup ->
                val restored = ArrayList<String>()
                val skipped = ArrayList<String>()

                var restoredProfiles = 0
                for (p in backup.profiles) {
                    runCatching {
                        placesDb.upsertRestoredProfile(p)
                        restoredProfiles++
                    }
                }
                val loadedProfiles = runCatching { placesDb.listProfiles() }.getOrDefault(emptyList())
                val mergedLocked = settingsStore.state.value.lockedProfileIds +
                    loadedProfiles.filter { it.locked }.map { it.id } +
                    backup.profiles.filter { it.locked }.map { it.id }
                if (mergedLocked != settingsStore.state.value.lockedProfileIds) {
                    settingsStore.update { it.copy(lockedProfileIds = mergedLocked) }
                }
                profileLockController.syncLockedProfiles(mergedLocked)
                if (mergedLocked.isNotEmpty()) profileLockController.lockAll(left = true)
                val knownProfileIds = loadedProfiles.map { it.id }.toSet().ifEmpty {
                    setOf(DEFAULT_PROFILE_ID)
                }
                val targetActiveProfile = backup.activeProfileId.takeIf { it in knownProfileIds }
                    ?: DEFAULT_PROFILE_ID
                if (restoredProfiles > 0) {
                    restored.add("$restoredProfiles ${if (restoredProfiles == 1) "profile" else "profiles"}")
                }

                val settingsCount = settingsStore.applyRestoredSnapshotSettings(backup.settings)
                if (settingsCount > 0) {
                    restored.add("$settingsCount settings")
                }

                val permGrouped = DeviceBackupCodec.toSitePermissionRecords(backup.sitePermissions)
                val permCount = engine.sitePermissions.importPermissions(permGrouped)
                if (permCount > 0) {
                    restored.add("$permCount site ${if (permCount == 1) "permission" else "permissions"}")
                }

                if (backup.translationLanguageSettings.isNotEmpty() || backup.translationNeverSites.isNotEmpty()) {
                    translationController.applyRestoredExclusions(
                        backup.translationLanguageSettings,
                        backup.translationNeverSites,
                    )
                    val totalTrans = backup.translationLanguageSettings.size + backup.translationNeverSites.size
                    restored.add("$totalTrans translation ${if (totalTrans == 1) "rule" else "rules"}")
                }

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

                if (backup.spaces.isNotEmpty() || backup.spaceFolders.isNotEmpty() || backup.essentials.isNotEmpty()) {
                    val spacesRestored = spacesStore.mergeRestoredSpaces(
                        spaces = backup.spaces,
                        folders = backup.spaceFolders,
                        essentials = backup.essentials,
                        activeByProfile = backup.activeSpaceByProfile,
                        knownProfileIds = knownProfileIds,
                    )
                    if (spacesRestored > 0) {
                        restored.add("$spacesRestored space items")
                    }
                }
                val b = placesDb.listBookmarksForProfile(targetActiveProfile)
                val h = placesDb.listHistory(targetActiveProfile, 2_000)
                val s = placesDb.listShortcuts(targetActiveProfile)
                val tabRestoreLatch = CountDownLatch(1)
                var tabsRestoredCount = 0
                var closedRestoredCount = 0
                var skippedUnknownTabs = 0
                runOnMain {
                    try {
                        tabManager.profileContextIdResolver = { pid ->
                            loadedProfiles.firstOrNull { it.id == pid }?.contextId ?: pid
                        }
                        tabManager.profileIdForContextIdResolver = { ctx ->
                            loadedProfiles.firstOrNull { it.contextId == ctx }?.id ?: ctx
                        }
                        val activeCtx = loadedProfiles.firstOrNull { it.id == targetActiveProfile }?.contextId
                            ?: targetActiveProfile
                        tabManager.activeProfileId = targetActiveProfile
                        engine.sitePermissions.setActiveContext(activeCtx)
                        syncShieldForActiveProfile(targetActiveProfile, activeCtx)
                        spacesStore.loadForProfile(targetActiveProfile)
                        settingsStore.update { it.copy(activeProfileId = targetActiveProfile) }
                        uiBridge?.onProfilesAndPlacesRestored(loadedProfiles, targetActiveProfile, b, h, s)
                        uiBridge?.onSettingsUpdated()
                        val openRes = tabManager.restoreFullTabsSnapshotDetailed(
                            tabsToRestore = backup.openTabs,
                            knownProfileIds = knownProfileIds,
                            restoredActiveProfileId = targetActiveProfile,
                        )
                        val closedRes = tabManager.restoreClosedTabsSnapshotDetailed(
                            items = backup.closedTabs,
                            knownProfileIds = knownProfileIds,
                        )
                        tabsRestoredCount = openRes.restoredCount
                        closedRestoredCount = closedRes.restoredCount
                        skippedUnknownTabs = openRes.skippedUnknownProfileCount + closedRes.skippedUnknownProfileCount
                        tabManager.attachSelectedIfReady()
                    } finally {
                        tabRestoreLatch.countDown()
                    }
                }
                tabRestoreLatch.await(5, TimeUnit.SECONDS)
                if (tabsRestoredCount > 0) {
                    restored.add("$tabsRestoredCount open ${if (tabsRestoredCount == 1) "tab" else "tabs"}")
                    skipped.add("Open tab back/forward history (not stored in backups)")
                }
                if (closedRestoredCount > 0) {
                    restored.add("$closedRestoredCount recently closed ${if (closedRestoredCount == 1) "tab" else "tabs"}")
                }
                if (skippedUnknownTabs > 0) {
                    skipped.add("$skippedUnknownTabs tab ${if (skippedUnknownTabs == 1) "item" else "items"} from unknown profiles")
                }
                if (backup.extensions.isNotEmpty()) {
                    skipped.add("${backup.extensions.size} AMO ${if (backup.extensions.size == 1) "extension" else "extensions"} (offered for reinstall with confirmation)")
                }
                restored to skipped
            },
            onApplyBackupPayload = { payload, mode ->
                val isReplace = mode == com.etched.browser.browser.sync.RestoreMode.REPLACE
                val backup = payload.deviceSnapshot
                val restored = ArrayList<String>()
                val skipped = ArrayList<String>()

                val placeCounts = placesDb.applyBackupPlaces(
                    profiles = backup.profiles,
                    places = payload.places,
                    webApps = backup.webApps.map { it.toRecord() },
                    mode = mode,
                )
                val loadedProfiles = runCatching { placesDb.listProfiles() }.getOrDefault(emptyList())
                val mergedLocked = settingsStore.state.value.lockedProfileIds +
                    loadedProfiles.filter { it.locked }.map { it.id } +
                    backup.profiles.filter { it.locked }.map { it.id }
                if (mergedLocked != settingsStore.state.value.lockedProfileIds) {
                    settingsStore.update { it.copy(lockedProfileIds = mergedLocked) }
                }
                profileLockController.syncLockedProfiles(mergedLocked)
                if (mergedLocked.isNotEmpty()) profileLockController.lockAll(left = true)
                val knownProfileIds = loadedProfiles.map { it.id }.toSet().ifEmpty {
                    setOf(DEFAULT_PROFILE_ID)
                }
                val targetActiveProfile = backup.activeProfileId.takeIf { it in knownProfileIds }
                    ?: DEFAULT_PROFILE_ID
                if (placeCounts.profiles > 0) {
                    restored.add("${placeCounts.profiles} ${if (placeCounts.profiles == 1) "profile" else "profiles"}")
                }
                if (placeCounts.bookmarks > 0) restored.add("${placeCounts.bookmarks} bookmarks")
                if (placeCounts.folders > 0) restored.add("${placeCounts.folders} folders")
                if (placeCounts.shortcuts > 0) restored.add("${placeCounts.shortcuts} shortcuts")
                if (placeCounts.history > 0) restored.add("${placeCounts.history} history")

                val settingsCount = settingsStore.applyRestoredSnapshotSettings(backup.settings, replaceMode = isReplace)
                if (settingsCount > 0) {
                    restored.add("$settingsCount settings")
                }

                val permGrouped = DeviceBackupCodec.toSitePermissionRecords(backup.sitePermissions)
                val permCount = if (isReplace) {
                    engine.sitePermissions.replacePermissions(permGrouped)
                } else {
                    engine.sitePermissions.importPermissions(permGrouped)
                }
                if (permCount > 0) {
                    restored.add("$permCount site ${if (permCount == 1) "permission" else "permissions"}")
                }

                if (isReplace || backup.translationLanguageSettings.isNotEmpty() || backup.translationNeverSites.isNotEmpty()) {
                    translationController.applyRestoredExclusions(
                        backup.translationLanguageSettings,
                        backup.translationNeverSites,
                        replaceMode = isReplace,
                    )
                    val totalTrans = backup.translationLanguageSettings.size + backup.translationNeverSites.size
                    if (totalTrans > 0) {
                        restored.add("$totalTrans translation ${if (totalTrans == 1) "rule" else "rules"}")
                    }
                }

                if (placeCounts.webApps > 0) {
                    restored.add("${placeCounts.webApps} web ${if (placeCounts.webApps == 1) "app" else "apps"} (metadata)")
                    skipped.add("Web app icons & home-screen shortcuts (re-pin from each app)")
                }
                if (placeCounts.skippedUnknownProfile > 0) {
                    skipped.add("${placeCounts.skippedUnknownProfile} data items from unknown profiles")
                }

                if (isReplace || backup.spaces.isNotEmpty() || backup.spaceFolders.isNotEmpty() || backup.essentials.isNotEmpty()) {
                    val spacesRestored = if (isReplace) {
                        spacesStore.replaceRestoredSpaces(
                            spaces = backup.spaces,
                            folders = backup.spaceFolders,
                            essentials = backup.essentials,
                            activeByProfile = backup.activeSpaceByProfile,
                            knownProfileIds = knownProfileIds,
                        )
                    } else {
                        spacesStore.mergeRestoredSpaces(
                            spaces = backup.spaces,
                            folders = backup.spaceFolders,
                            essentials = backup.essentials,
                            activeByProfile = backup.activeSpaceByProfile,
                            knownProfileIds = knownProfileIds,
                        )
                    }
                    if (spacesRestored > 0) {
                        restored.add("$spacesRestored space items")
                    }
                }

                val b = placesDb.listBookmarksForProfile(targetActiveProfile)
                val h = placesDb.listHistory(targetActiveProfile, 2_000)
                val s = placesDb.listShortcuts(targetActiveProfile)
                val tabRestoreLatch = CountDownLatch(1)
                var tabsRestoredCount = 0
                var closedRestoredCount = 0
                var skippedUnknownTabs = 0
                runOnMain {
                    try {
                        tabManager.profileContextIdResolver = { pid ->
                            loadedProfiles.firstOrNull { it.id == pid }?.contextId ?: pid
                        }
                        tabManager.profileIdForContextIdResolver = { ctx ->
                            loadedProfiles.firstOrNull { it.contextId == ctx }?.id ?: ctx
                        }
                        val activeCtx = loadedProfiles.firstOrNull { it.id == targetActiveProfile }?.contextId
                            ?: targetActiveProfile
                        tabManager.activeProfileId = targetActiveProfile
                        engine.sitePermissions.setActiveContext(activeCtx)
                        syncShieldForActiveProfile(targetActiveProfile, activeCtx)
                        spacesStore.loadForProfile(targetActiveProfile)
                        settingsStore.update { it.copy(activeProfileId = targetActiveProfile) }
                        uiBridge?.onProfilesAndPlacesRestored(loadedProfiles, targetActiveProfile, b, h, s)
                        uiBridge?.onSettingsUpdated()
                        val openRes = tabManager.restoreFullTabsSnapshotDetailed(
                            tabsToRestore = backup.openTabs,
                            knownProfileIds = knownProfileIds,
                            restoredActiveProfileId = targetActiveProfile,
                            replaceMode = isReplace,
                        )
                        val closedRes = tabManager.restoreClosedTabsSnapshotDetailed(
                            items = backup.closedTabs,
                            knownProfileIds = knownProfileIds,
                            replaceMode = isReplace,
                        )
                        tabsRestoredCount = openRes.restoredCount
                        closedRestoredCount = closedRes.restoredCount
                        skippedUnknownTabs = openRes.skippedUnknownProfileCount + closedRes.skippedUnknownProfileCount
                        tabManager.attachSelectedIfReady()
                    } finally {
                        tabRestoreLatch.countDown()
                    }
                }
                tabRestoreLatch.await(5, TimeUnit.SECONDS)
                if (tabsRestoredCount > 0) {
                    restored.add("$tabsRestoredCount open ${if (tabsRestoredCount == 1) "tab" else "tabs"}")
                    skipped.add("Open tab back/forward history (not stored in backups)")
                }
                if (closedRestoredCount > 0) {
                    restored.add("$closedRestoredCount recently closed ${if (closedRestoredCount == 1) "tab" else "tabs"}")
                }
                if (skippedUnknownTabs > 0) {
                    skipped.add("$skippedUnknownTabs tab ${if (skippedUnknownTabs == 1) "item" else "items"} from unknown profiles")
                }
                if (backup.extensions.isNotEmpty()) {
                    skipped.add("${backup.extensions.size} AMO ${if (backup.extensions.size == 1) "extension" else "extensions"} (offered for reinstall with confirmation)")
                }
                restored to skipped
            },
            onBackupRestoredPauseZen = {
                pauseZenWritesAfterRestore()
            },
            backendFactory = { uri ->
                if (BuildConfig.DEBUG && uri.scheme == "file") {
                    runCatching {
                        val cls = Class.forName("com.etched.browser.sync.SyncDebugHarness")
                        val instance = cls.getField("INSTANCE").get(null)
                        val method = cls.getMethod("createDebugBackend", Uri::class.java)
                        method.invoke(instance, uri) as? SyncFolderBackend
                    }.getOrNull() ?: SafSyncFolderBackend(appContext, uri)
                } else {
                    SafSyncFolderBackend(appContext, uri)
                }
            },
        ).also { mgr ->
            EtchedSyncJobService.activeManager = mgr
        }
    }

    fun pauseZenWritesAfterRestore() {
        com.etched.browser.syncmozilla.ZenSyncManager.markWritesPausedAfterRestore(appContext)
        zenSyncManagerInstance?.pauseWritesAfterRestore()
    }

    @Volatile
    private var zenSyncManagerInstance: com.etched.browser.syncmozilla.ZenSyncManager? = null

    val zenSyncManagerOrNull: com.etched.browser.syncmozilla.ZenSyncManager?
        get() = zenSyncManagerInstance

    val isZenSyncConfigured: Boolean
        get() = zenSyncManagerInstance != null ||
            appContext.getSharedPreferences("etched_mozilla_account", Context.MODE_PRIVATE).all.isNotEmpty()

    fun refreshZenConflictFlagsIfLoaded() {
        zenSyncManagerInstance?.refreshConflictFlags()
    }

    val zenSyncManager: com.etched.browser.syncmozilla.ZenSyncManager by lazy {
        com.etched.browser.syncmozilla.ZenSyncManager(
            context = appContext,
            spacesStore = spacesStore,
            nonPrivateTabsProvider = {
                tabManager.tabs.value.filter { !it.isPrivate && it.profileId == DEFAULT_PROFILE_ID }
            },
            defaultBookmarksProvider = {
                placesDb.listBookmarksForProfile(DEFAULT_PROFILE_ID)
            },
            onImportTabs = { records ->
                runOnMain { tabManager.importLazyTabs(records) }
            },
            webDavFlagsProvider = {
                com.etched.browser.syncmozilla.WebDavSyncFlags(
                    enabled = false,
                    syncBookmarks = false,
                    syncOpenTabs = false,
                )
            },
            hasNetwork = {
                val cm = appContext.getSystemService(ConnectivityManager::class.java)
                val net = cm?.activeNetwork
                val caps = net?.let { cm.getNetworkCapabilities(it) }
                caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            },
            onSchedulePeriodic = { on ->
                EtchedSyncJobService.updateZenSchedule(appContext, enabled = on)
            },
            onWipeSignInWebSession = {
                MozillaSignInWebSession.wipe()
            },
            onIncomingTabs = { fresh ->
                if (fresh.isNotEmpty()) {
                    val label = if (fresh.size == 1) "Received 1 tab from Mozilla Sync" else "Received ${fresh.size} tabs from Mozilla Sync"
                    runOnMain { uiBridge?.onToast(label, kind = GlassToastKind.INFO) }
                }
            },
        ).also { mgr ->
            zenSyncManagerInstance = mgr
            EtchedSyncJobService.activeZenManager = mgr
        }
    }

    /** Trim caches under memory pressure without destroying the live runtime. */
    fun onTrimMemory(level: Int) {
        if (level >= Application.TRIM_MEMORY_UI_HIDDEN) {
            val aggressive = level >= Application.TRIM_MEMORY_BACKGROUND
            thumbnailStore.trimMemory(aggressive)
            blurredThumbnailCache.trimMemory(aggressive)
        }
    }
}
