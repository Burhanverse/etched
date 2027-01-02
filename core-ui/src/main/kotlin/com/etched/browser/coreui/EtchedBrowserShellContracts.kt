// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.browser.updater.UpdateChannel
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdateState
import com.etched.browser.coreui.theme.EtchedRolePalette
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.BottomBarReport
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.PullGestureHandler
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SearchSuggestionProvider
import com.etched.browser.engineapi.ShortcutRecord
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptRequest

/** Tab collection, active page runtime state, and user browsing records shown by the shell. */
@Stable
data class ShellTabState(
    val tabs: List<TabRecord>,
    val selectedTabId: String?,
    val currentState: TabRuntimeState,
    val closedTabs: List<ClosedTabRecord>,
    val archivedTabs: List<ArchivedTabRecord>,
    val undoTab: TabRecord?,
    val bookmarks: List<BookmarkRecord>,
    val isBookmarked: Boolean,
    val history: List<HistoryRecord>,
    val downloads: List<DownloadItem>,
    val shortcuts: List<ShortcutRecord> = emptyList(),
    val activeScrollY: Int = 0,
    val activeScrollYProvider: () -> Int = { activeScrollY },
    val quickSearchTrigger: Int = 0,
    val splitViewState: com.etched.browser.browser.SplitViewState =
        com.etched.browser.browser.SplitViewState(),
    val spacesState: com.etched.browser.browser.SpacesUiState =
        com.etched.browser.browser.SpacesUiState(),
    val startupMode: com.etched.browser.engineapi.StartupShellMode =
        com.etched.browser.engineapi.StartupShellMode.HOME_PAGE,
)

/** Extension, site-permission, and content-shield state rendered by the shell and overlays. */
@Stable
data class ShellSecurityState(
    val extensions: List<ExtensionInfo>,
    val pendingExtensionPrompt: ExtensionInstallPrompt?,
    val extensionInstallEvent: ExtensionInstallEvent? = null,
    val sitePermissions: List<SitePermissionRecord> = emptyList(),
    val pendingSitePermissionPrompt: SitePermissionPrompt? = null,
    val blockedRequests: Map<String, List<BlockedRequestEvent>> = emptyMap(),
    val permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    val filterConfig: FilterRuleConfig = FilterRuleConfig(),
    val privateAllowlistedHosts: Set<String> = emptySet(),
    val syncingRemoteIds: Set<String> = emptySet(),
    val activePopupTitle: String?,
    val extensionIcons: Map<String, Bitmap> = emptyMap(),
    val tabActions: Map<String, Map<String, com.etched.browser.engineapi.ExtensionActionState>> = emptyMap(),
    val extensionProcessDisabled: Boolean = false,
    val profileLockState: com.etched.browser.browser.ProfileLockState =
        com.etched.browser.browser.ProfileLockState(),
    val websiteBlockerState: com.etched.browser.browser.blocker.WebsiteBlockerUiState =
        com.etched.browser.browser.blocker.WebsiteBlockerUiState(),
    val devToolsState: ShellDevToolsState = ShellDevToolsState(),
)

/**
 * Live backdrop bitmaps, held outside [ShellVisualState] so a new captured
 * frame (33 ms while scrolling, 66 ms during video) invalidates only the
 * scopes that draw a backdrop instead of recomposing route and shell.
 * Written by the app-side bridge; read by pill/mini/find/pull glass and the
 * overlay backdrop context. Null means tint-only (no matching frame yet).
 */
@Stable
class ShellBackdropSnapshots {
    var pillBackdropSnapshot by mutableStateOf<Bitmap?>(null)
    var overlaySnapshot by mutableStateOf<Bitmap?>(null)
}

/** Dynamic theming, backdrop snapshots, and startup safe-mode banner state for the shell. */
@Stable
data class ShellVisualState(
    val paletteOverride: EtchedRolePalette? = null,
    val themeRefreshKey: Int = 0,
    val pageStatusBarColor: Int? = null,
    val showUnpaintedWebCover: Boolean = false,
    val backdropSnapshots: ShellBackdropSnapshots = ShellBackdropSnapshots(),
    val inAppPipPageSnapshot: Bitmap? = null,
    val bottomBarReport: BottomBarReport? = null,
    val pillBackdropState: GlassBlurState = GlassBlurState.READY,
    val overlayBackdropArgb: Int? = null,
    val glassDebugLines: List<String> = emptyList(),
    val safeModeNotice: String? = null,
)

/** Media playback, PiP, cast routes, link-peek, download prompts, and web prompt requests. */
@Stable
data class ShellMediaAndPromptsState(
    val mediaState: MediaPlaybackState? = null,
    val castRoutes: List<CastRouteInfo> = emptyList(),
    val isInPipMode: Boolean = false,
    val isInAppPip: Boolean = false,
    val isRestorationCoverVisible: Boolean = false,
    val activeLinkPeek: LinkPeekRequest? = null,
    val peekState: TabRuntimeState = TabRuntimeState(tabId = "peek"),
    val pendingDownloadConfirm: ExternalDownloadRequest? = null,
    val duplicateDownloadPrompt: DuplicatePrompt? = null,
    val openDownloadsNonce: Int = 0,
    val openFindNonce: Int = 0,
    val activeWebPrompt: WebPromptRequest? = null,
    val extraOverlaySlot: (@Composable () -> Unit)? = null,
)

/** Tab, navigation, history, bookmark, shortcut, find, settings, and back-navigation callbacks. */
@Stable
data class ShellNavigationCallbacks(
    val thumbnailProvider: (String) -> Bitmap?,
    val blurredThumbnailProvider: (String) -> Bitmap? = { null },
    val onPrefetchBlurredThumbnails: (List<String>) -> Unit = {},
    val faviconFor: (String) -> Bitmap? = { null },
    val faviconForTab: (String, Boolean) -> Bitmap? = { url, isPrivate ->
        if (isPrivate) null else faviconFor(url)
    },
    val faviconStateFor: (String, Boolean) -> com.etched.browser.browser.FaviconLoadState = { _, _ ->
        com.etched.browser.browser.FaviconLoadState.None
    },
    val cachedFaviconStateFor: (String, Boolean) -> com.etched.browser.browser.FaviconLoadState = { _, _ ->
        com.etched.browser.browser.FaviconLoadState.None
    },
    val pageColorFor: (String) -> Int? = { null },
    val onCaptureOverlaySnapshot: () -> Unit,
    val onSelectTab: (String) -> Unit,
    val onCloseTab: (String) -> Unit,
    val onTogglePinTab: (String) -> Unit = {},
    val onToggleKeepTabOpen: (String) -> Unit = {},
    val onUndoClose: () -> Unit,
    val onReopenClosed: (String?) -> Unit,
    val onRestoreArchived: (String) -> Unit,
    val onNewTab: (Boolean) -> Unit,
    val onCloseAllTabs: (Boolean) -> Unit = {},
    val onNavigate: (String) -> Unit,
    val onBack: () -> Unit,
    val onExitFullscreen: () -> Unit = {},
    val onForward: () -> Unit,
    val onReloadOrStop: () -> Unit,
    val onCopyLink: () -> Unit,
    val onShare: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onDeleteBookmark: (String) -> Unit = {},
    val onRenameBookmark: (String, String) -> Unit = { _, _ -> },
    val onSetBookmarkFolder: (String, String) -> Unit = { _, _ -> },
    val onImportBookmarks: () -> Unit = {},
    val onExportBookmarks: () -> Unit = {},
    val onToggleReader: () -> Unit = {},
    val onDeleteHistory: (String) -> Unit = {},
    val onFindInPage: (String, Boolean) -> Unit,
    val onClearFind: () -> Unit,
    val onClearFindForTab: (String) -> Unit = {},
    val onToggleDesktop: (Boolean) -> Unit,
    val onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    val onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit,
    val suggestionProviderFactory: (() -> SearchSuggestionProvider?)? = null,
    val onClearSearchHistory: () -> Unit = {},
    val rememberedAppLinkCount: Int = 0,
    val onClearRememberedAppLinks: () -> Unit = {},
    val onSetDefaultSearchEngine: (SearchEngine) -> Unit = {},
    val onToggleShortcutForCurrent: (String, String) -> Unit = { _, _ -> },
    val onAddShortcut: (String, String) -> Unit = { _, _ -> },
    val onEditShortcut: (String, String, String, Int?) -> Unit = { _, _, _, _ -> },
    val onRemoveShortcut: (String) -> Unit = {},
    val onReorderShortcuts: (List<String>) -> Unit = {},
    val onOpenUrlInNewTab: (String) -> Unit = {},
    val onRemoveClosedTab: (String) -> Unit = {},
    val onClearClosedTabs: () -> Unit = {},
    val onMoveTaskToBack: () -> Unit = {},
    val onFinishActivity: () -> Unit = {},
    val onBackDecision: (String) -> Unit = {},
    val onDismissSafeMode: () -> Unit = {},
    val onToggleSplitView: () -> Unit = {},
    val onFocusSplitPane: (com.etched.browser.browser.SplitPane) -> Unit = {},
    val onSwapSplitPanes: () -> Unit = {},
    val onSetSplitRatio: (Float) -> Unit = {},
    val onSettleSplitRatio: () -> Unit = {},
    val onExitSplitView: () -> Unit = {},
    val secondaryEngineContentSlot: (@Composable () -> Unit)? = null,
    val onSelectSpace: (String) -> Unit = {},
    val onCreateSpace: (String) -> Unit = {},
    val onDeleteSpace: (String) -> Unit = {},
    val onCreateFolder: (String) -> Unit = {},
    val onToggleFolderExpanded: (String) -> Unit = {},
    val onDeleteFolder: (String) -> Unit = {},
    val onMoveTabToSpace: (String, String?) -> Unit = { _, _ -> },
    val onMoveTabToFolder: (String, String?) -> Unit = { _, _ -> },
    val onAddEssential: (String, String) -> Unit = { _, _ -> },
    val onRemoveEssential: (String) -> Unit = {},
    val onRenameEssential: (String, String) -> Unit = { _, _ -> },
    val onMoveEssential: (String, Int) -> Unit = { _, _ -> },
)

/** Engine viewport, safe-area inset, IME ownership, and pull-gesture hooks. */
@Stable
data class ShellViewportCallbacks(
    val onRevealPillRequest: () -> Unit = {},
    val onDynamicToolbarChanged: (reservationPx: Int, clippingPx: Int) -> Unit = { _, _ -> },
    val onSafeAreaInsetsChanged: (topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int) -> Unit = { _, _, _, _ -> },
    val onBrowserChromeOwnsImeChanged: (Boolean) -> Unit = {},
    val onRegisterPullTouchHandler: ((PullGestureHandler?) -> Unit) = {},
    val onRegisterViewportTapHandler: ((() -> Unit)?) -> Unit = {},
    /** Reports which backdrop channels currently have a visible consumer, so periodic refresh can skip hidden ones. */
    val onBackdropConsumersChanged: (pillActive: Boolean, fullActive: Boolean) -> Unit = { _, _ -> },
    /** Reports when the homepage [StartPage] has completed its first real draw pass. */
    val onHomepageDrawn: () -> Unit = {},
)

/** Download manager lifecycle, transfer actions, and prompt resolution callbacks. */
@Stable
data class ShellDownloadCallbacks(
    val onOpenSystemDownloads: () -> Unit = {},
    val onConfirmPendingDownload: (String) -> Unit = {},
    val onDismissPendingDownload: () -> Unit = {},
    val onDuplicateOpenExisting: () -> Unit = {},
    val onDuplicateDownloadAgain: () -> Unit = {},
    val onDuplicateCancel: () -> Unit = {},
    val onOpenCompletedDownload: (DownloadItem) -> Unit = {},
    val onShareCompletedDownload: (DownloadItem) -> Unit = {},
    val onDownloadLink: (String) -> Unit = {},
    val onPauseDownload: (String) -> Unit = {},
    val onResumeDownload: (String) -> Unit = {},
    val onCancelDownload: (String) -> Unit = {},
    val onDeleteDownload: (String) -> Unit = {},
    val onRenameDownload: (String, String) -> Unit = { _, _ -> },
    val onClearFinishedDownloads: () -> Unit = {},
    val onManualDownloadUrl: (String) -> Unit = {},
    val onSetDownloadSpeedLimit: (String, Long) -> Unit = { _, _ -> },
    val onSetDownloadParts: (String, Int) -> Unit = { _, _ -> },
    val onDownloadsPageOpened: () -> Unit = {},
)

/** Extension management, site permission, and filter-rule action callbacks. */
@Stable
data class ShellSecurityCallbacks(
    val onDismissExtensionEvent: () -> Unit = {},
    val onSetSitePermission: (String, SitePermissionType, Boolean) -> Unit = { _, _, _ -> },
    val onListSiteCookies: (url: String, isPrivate: Boolean, onResult: (List<com.etched.browser.engineapi.SiteCookie>?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    val onDeleteSiteCookie: (url: String, cookie: com.etched.browser.engineapi.SiteCookie, isPrivate: Boolean, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, cb -> cb(false) },
    val onDeleteAllSiteCookies: (url: String, isPrivate: Boolean, onResult: (Int) -> Unit) -> Unit = { _, _, cb -> cb(0) },
    val onUpdateFilterConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit = {},
    val onToggleShieldMaster: (Boolean) -> Unit = {},
    val onTogglePrivateAllowlist: (String) -> Unit = {},
    val onAddRemoteList: (url: String, name: String, onError: (String?) -> Unit) -> Unit = { _, _, _ -> },
    val onToggleRemoteList: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onRefreshRemoteList: (id: String) -> Unit = {},
    val onRefreshAllRemoteLists: () -> Unit = {},
    val onRemoveRemoteList: (id: String) -> Unit = {},
    val onTestShieldUrl: (String) -> String? = { null },
    val onSetBlockerEnabled: (Boolean) -> Unit = {},
    val onSetBlockerCategoryEnabled: (categoryId: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onAddBlockerCustomSite: (String) -> Boolean = { false },
    val onRemoveBlockerCustomSite: (String) -> Unit = {},
    val onRefreshBlockerLists: () -> Unit = {},
    val onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    val onInstallExtensionUrl: (String, (Result<ExtensionInfo>) -> Unit) -> Unit,
    val onPickLocalExtensionFile: ((Result<ExtensionInfo>) -> Unit) -> Unit = {},
    val onSetExtensionEnabled: (String, Boolean) -> Unit,
    val onSetExtensionPrivate: (String, Boolean) -> Unit,
    val onSetExtensionPinned: (String, Boolean) -> Unit,
    val onUpdateExtension: (String) -> Unit,
    val onOpenExtensionOptions: (String) -> Boolean,
    val onRefreshExtensions: () -> Unit = {},
    val onTriggerExtensionAction: (String) -> Unit,
    val onRemoveExtension: (String) -> Unit,
    val onDismissPopup: () -> Unit,
    val onRestartExtensionProcess: () -> Unit = {},
    val onUnlockProfile: (String) -> Unit = {},
    val onSetProfileLocked: (profileId: String, locked: Boolean) -> Unit = { _, _ -> },
    val onSetAppLockEnabled: (Boolean) -> Unit = {},
    val onDismissLegacyLockNotice: () -> Unit = {},
    val devToolsCallbacks: ShellDevToolsCallbacks = ShellDevToolsCallbacks(),
)

/** Media controls, PiP transitions, cast route selection, link peek, and web prompt callbacks. */
@Stable
data class ShellMediaAndPromptsCallbacks(
    val onVideoBoundsChanged: (Rect) -> Unit = {},
    val onMiniPlayerActiveChanged: (Boolean, String?) -> Unit = { _, _ -> },
    val onFocusMediaTab: (String) -> Unit = {},
    val onMediaTogglePlayPause: () -> Unit = {},
    val onMediaNext: () -> Unit = {},
    val onMediaStop: () -> Unit = {},
    val onEnterInAppPip: (String) -> Unit = {},
    val onExitInAppPip: () -> Unit = {},
    val onEnterSystemPip: () -> Unit = {},
    val onRefreshCastRoutes: () -> Unit = {},
    val onSelectCastRoute: (String) -> Unit = {},
    val onOpenSystemCast: () -> Unit = {},
    val onOpenPeekInTab: (String) -> Unit = {},
    val onOpenPeekInBackground: (String) -> Unit = {},
    val onDismissLinkPeek: () -> Unit = {},
    val onCompleteWebPrompt: (String, WebPromptOutcome) -> Unit = { _, _ -> },
)

@Immutable
data class ShellTranslationState(
    val tabState: com.etched.browser.browser.TranslationSession = com.etched.browser.browser.TranslationSession(),
    val isOnDeviceSupported: Boolean = false,
    val defaultProvider: com.etched.browser.engineapi.TranslationProvider = com.etched.browser.engineapi.TranslationProvider.ON_DEVICE,
    val defaultTargetLang: String = "en",
    val onDeviceLanguages: com.etched.browser.engineapi.TranslationLanguageSupport = com.etched.browser.engineapi.TranslationLanguageSupport(),
    val models: List<com.etched.browser.engineapi.TranslationModel> = emptyList(),
    val languageSettings: Map<String, com.etched.browser.engineapi.TranslationLanguageSetting> = emptyMap(),
    val neverTranslateSites: List<String> = emptyList(),
)

@Stable
data class ShellTranslationCallbacks(
    val providerAvailability: (com.etched.browser.engineapi.TranslationProvider) -> com.etched.browser.browser.ProviderAvailability =
        { com.etched.browser.browser.ProviderAvailability(false) },
    val onTranslate: (provider: com.etched.browser.engineapi.TranslationProvider, fromLang: String, toLang: String) -> Unit = { _, _, _ -> },
    val onCancelTranslation: () -> Unit = {},
    val onShowOriginal: () -> Unit = {},
    val onDismissOffer: () -> Unit = {},
    val onConfirmConsent: (allowAlways: Boolean) -> Unit = {},
    val onCancelConsent: () -> Unit = {},
    val onConfirmMeteredDownload: () -> Unit = {},
    val onCancelMeteredDownload: () -> Unit = {},
    val onSetOfferEnabled: (Boolean) -> Unit = {},
    val onSetDefaultProvider: (com.etched.browser.engineapi.TranslationProvider) -> Unit = {},
    val onSetTargetLanguage: (String) -> Unit = {},
    val onSetWifiOnly: (Boolean) -> Unit = {},
    val onSetYandexConsent: (Boolean) -> Unit = {},
    val onDownloadModel: (String) -> Unit = {},
    val onDeleteModel: (String) -> Unit = {},
    val onDeleteAllModels: () -> Unit = {},
    val onSetAlwaysLanguage: (String, Boolean) -> Unit = { _, _ -> },
    val onSetNeverLanguage: (String, Boolean) -> Unit = { _, _ -> },
    val onClearLanguageSetting: (String) -> Unit = {},
    val onSetNeverSite: (Boolean) -> Unit = {},
    val onRemoveNeverSite: (String) -> Unit = {},
    val onRefreshSettings: () -> Unit = {},
)

@Immutable
data class ShellUpdaterState(
    val enabled: Boolean = false,
    val state: UpdateState = UpdateState.Idle,
    val bannerRelease: UpdateRelease? = null,
    val lastCheckedAtMs: Long = 0L,
    val hasPendingUpdate: Boolean = false,
    val installedVersionName: String = "0.7.2-beta.1",
    val showUnknownSourcesDialog: Boolean = false,
    val openSheetSignal: Int = 0,
    val openChangelogSignal: Int = 0,
    val launchToastRelease: UpdateRelease? = null,
    val skippedVersion: String? = null,
    val launchToastShownThisLaunch: Boolean = false,
    val launchToastDismissedThisSession: Boolean = false,
    val isFirstLaunchAfterFreshInstall: Boolean = false,
)

@Stable
data class ShellUpdaterCallbacks(
    val onCheckUpdates: () -> Unit = {},
    val onStartDownload: (UpdateRelease) -> Unit = {},
    val onCancelDownload: () -> Unit = {},
    val onInstallReady: () -> Unit = {},
    val onSkipVersion: (UpdateRelease) -> Unit = {},
    val onDismissBanner: () -> Unit = {},
    val onOpenUnknownSourcesSettings: () -> Unit = {},
    val onDismissUnknownSourcesDialog: () -> Unit = {},
    val onSetAutoCheck: (Boolean) -> Unit = {},
    val onSetChannel: (UpdateChannel) -> Unit = {},
    val onSetAllowMetered: (Boolean) -> Unit = {},
    val onSetNotifyOnLaunch: (Boolean) -> Unit = {},
    val onMarkLaunchToastShown: () -> Unit = {},
    val onConsumeLaunchToast: (Boolean) -> Unit = {},
)

/** In-memory Developer Tools state for the active tab (cleared on lock/close). */
@Stable
data class ShellDevToolsState(
    val tabStates: Map<String, com.etched.browser.browser.devtools.DevToolsTabState> = emptyMap(),
    val pickedElementEvent: Pair<String, List<Int>>? = null,
)

/** Actions for the Developer Tools panel. */
@Stable
data class ShellDevToolsCallbacks(
    val onAttachToTab: (tabId: String, url: String, isPrivate: Boolean) -> Unit = { _, _, _ -> },
    val onSetPreserveLog: (tabId: String, preserve: Boolean, isPrivate: Boolean) -> Unit = { _, _, _ -> },
    val onClearConsole: (tabId: String) -> Unit = {},
    val onClearNetwork: (tabId: String) -> Unit = {},
    val onEvalJs: (tabId: String, url: String, isPrivate: Boolean, expression: String) -> Unit = { _, _, _, _ -> },
    val onQueryDom: (tabId: String, url: String, isPrivate: Boolean, op: String, path: List<Int>, name: String?, value: String?, onResult: (String?) -> Unit) -> Unit = { _, _, _, _, _, _, _, cb -> cb(null) },
    val onQueryStorage: (tabId: String, url: String, isPrivate: Boolean, op: String, area: String, key: String?, value: String?, onResult: (com.etched.browser.engineapi.DevToolsStorageSnapshot?) -> Unit) -> Unit = { _, _, _, _, _, _, _, cb -> cb(null) },
    val onQuerySource: (tabId: String, url: String, isPrivate: Boolean, onResult: (String?) -> Unit) -> Unit = { _, _, _, cb -> cb(null) },
    val onCopyText: (label: String, text: String) -> Unit = { _, _ -> },
    val onConsumePickedElement: () -> Unit = {},
)
