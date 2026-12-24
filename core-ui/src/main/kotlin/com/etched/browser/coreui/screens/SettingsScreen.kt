// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.ImmersiveScrollingMode
import com.etched.browser.browser.NewTabBehavior
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.ThemeMode
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPickerSheet
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.GlassAuditScreen
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import java.io.File
import kotlin.math.roundToInt

enum class SettingsDestination {
    MAIN,
    APPEARANCE,
    PRIVACY,
    TABS,
    SEARCH,
    HOMEPAGE,
    EXTENSIONS,
    ETCHED_XT,
    DOWNLOADS,
    TRANSLATION,
    PROFILES,
    WEB_APPS,
    SYNC,
    SITE_SETTINGS,
    DATA_STORAGE,
    ETCHED_SHIELD,
    ADVANCED,
    ABOUT,
    GLASS_AUDIT,
}

internal data class SearchableSetting(
    val id: String,
    val title: String,
    val keywords: String,
    val destination: SettingsDestination,
    val pageLabel: String,
    val summary: (BrowserSettings, Int) -> String,
)

internal val SETTINGS_INDEX = listOf(
    SearchableSetting("theme", "Theme", "dark light system appearance", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.themeMode.label() }),
    SearchableSetting("accent", "Material You & Accent", "color palette dynamic seed", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.useMaterialYou) "Dynamic" else EtchedPalette.preset(s.accentIndex).name }),
    SearchableSetting("glass", "Frosted Glass & Intensity", "haze blur transparency alpha", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.glassEnabled) "Glass ${(s.glassIntensity * 100).roundToInt()}%" else "Classic" }),
    SearchableSetting("match_tab_colors", "Match Active Tab Colors", "tab theme color accent page follow site", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.matchActiveTabColors) "On" else "Off" }),
    SearchableSetting("statusbar_follows_page", "Status Bar Follows Page Color", "status bar backdrop page color seamless strip", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.statusBarFollowsPage) "On" else "Off" }),
    SearchableSetting("tab_layout", "Tab Switcher Style", "cover flow grid list stack layout", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.tabLayout.label }),
    SearchableSetting("toolbar_pos", "Toolbar Position", "bottom top pill bar", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.toolbarPosition.name.lowercase().replaceFirstChar { c -> c.uppercase() } }),
    SearchableSetting("immersive_scroll", "Immersive Scrolling", "auto hide pill scroll fullscreen bars", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.immersiveScrolling.label }),
    SearchableSetting("pull_to_refresh", "Pull to Refresh", "swipe down reload gesture", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.pullToRefreshEnabled) "On" else "Off" }),
    SearchableSetting("edge_to_edge_sites", "Edge-to-Edge Websites", "safe area status bar cutout viewport-fit cover", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.edgeToEdgeWebsites) "On" else "Safe area" }),
    SearchableSetting("page_under_pill", "Page Extends Under Pill", "floating pill reservation bottom bar dynamic toolbar", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.pageExtendsUnderPill) "On" else "Off" }),
    SearchableSetting("bottom_bar_style", "Bottom Bar Style", "floating docked auto pill page bottom bar youtube tabs", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.bottomBarStyle.label }),
    SearchableSetting("etp", "Tracking Protection", "privacy blocker standard strict", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> s.trackingProtection.label() }),
    SearchableSetting("cookies", "Third-Party Cookies", "cookie blocking isolate tracker", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> s.cookieBlockingPolicy.label }),
    SearchableSetting("etched_shield", "Etched Shield", "etched shield easylist easyprivacy adblock tracker privacy x-ray filter studio custom rules hosts github remote subscription list", SettingsDestination.ETCHED_SHIELD, "Etched Shield", { _, _ -> "EasyList, EasyPrivacy & remote hosts" }),
    SearchableSetting("doh", "DNS over HTTPS", "doh encrypted dns cloudflare quad9 mullvad adguard nextdns", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> if (s.dohMode == DohMode.OFF) "Off" else "${s.dohMode.label} · ${s.dohProvider.label}" }),
    SearchableSetting("https_only", "HTTPS-Only Mode", "secure encryption ssl", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> if (s.httpsOnly) "On" else "Off" }),
    SearchableSetting("gpc", "Global Privacy Control", "gpc signal", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> if (s.gpcEnabled) "On" else "Off" }),
    SearchableSetting("archive_hours", "Archive Inactive Tabs", "idle tabs hours days", SettingsDestination.TABS, "Tabs & startup", { s, _ -> formatArchiveHours(s.archiveAfterHours) }),
    SearchableSetting("restore_launch", "Restore Tabs on Launch", "startup session lazy", SettingsDestination.TABS, "Tabs & startup", { s, _ -> if (s.restoreTabsOnLaunch) "On" else "Off" }),
    SearchableSetting("external_link_preview", "External Link Preview", "preview peek temporary private links", SettingsDestination.TABS, "Tabs & startup", { s, _ -> if (s.externalLinkPreviewEnabled) "On" else "Off" }),
    SearchableSetting("closed_size", "Closed-Tab History Size", "reopen buffer 25", SettingsDestination.TABS, "Tabs & startup", { s, _ -> "${s.closedTabHistoryLimit} tabs" }),
    SearchableSetting("new_tab_behavior", "New Tab Behavior", "start page blank", SettingsDestination.TABS, "Tabs & startup", { s, _ -> if (s.newTabBehavior == NewTabBehavior.START_PAGE) "Start page" else "Blank" }),
    SearchableSetting("undo_window", "Undo Close Window", "snackbar timer 6s", SettingsDestination.TABS, "Tabs & startup", { s, _ -> "${s.undoCloseWindowSeconds}s" }),
    SearchableSetting("search_engine", "Default Search Engine", "duckduckgo google brave startpage kagi ecosia", SettingsDestination.SEARCH, "Search", { s, _ -> SearchEngine.resolve(s.searchEngineId, s.customSearchName, s.customSearchUrlTemplate).name }),
    SearchableSetting("search_suggestions", "Search Suggestions", "autocomplete omnibox", SettingsDestination.SEARCH, "Search", { s, _ -> if (s.searchSuggestionsEnabled) "On" else "Off" }),
    SearchableSetting("custom_engine", "Custom Search Engine", "url template", SettingsDestination.SEARCH, "Search", { s, _ -> if (s.customSearchUrlTemplate.contains("{q}")) s.customSearchName.ifBlank { "Configured" } else "Not set" }),
    SearchableSetting("translation", "Translation", "translate language yandex offline models", SettingsDestination.TRANSLATION, "Translation", { s, _ -> com.etched.browser.engineapi.TranslationProvider.fromId(s.translationDefaultProvider).displayName }),
    SearchableSetting("homepage_shortcuts", "Homepage Shortcuts", "home start page tiles sites", SettingsDestination.HOMEPAGE, "Homepage", { s, _ -> if (s.homepageShortcutsEnabled) "${s.homepageShortcutsRows} rows" else "Off" }),
    SearchableSetting("homepage_recent", "Recently Closed on Homepage", "home reopen closed tabs restore", SettingsDestination.HOMEPAGE, "Homepage", { s, _ -> if (s.homepageRecentClosedEnabled) "${s.homepageRecentClosedCount} shown" else "Off" }),
    SearchableSetting("homepage_fill", "Fill Shortcuts with Most Visited", "home top sites frecency fill empty slots", SettingsDestination.HOMEPAGE, "Homepage", { s, _ -> if (s.homepageFillMostVisited) "On" else "Off" }),
    SearchableSetting("extensions", "Installed Extensions", "ublock xpi addons", SettingsDestination.EXTENSIONS, "Extensions", { _, extCount -> "$extCount installed" }),
    SearchableSetting("etched_xt", "Etched XT", "built-in bundled extensions shield media pip xt", SettingsDestination.ETCHED_XT, "Etched XT", { _, _ -> "${BuiltInExtensions.ALL.size} built-in" }),
    SearchableSetting("downloads_loc", "Download Location", "folder storage", SettingsDestination.DOWNLOADS, "Downloads", { s, _ -> s.downloadLocation }),
    SearchableSetting("site_perms", "Site Permissions", "camera microphone location notifications", SettingsDestination.SITE_SETTINGS, "Site settings", { _, _ -> "Per-site permissions" }),
    SearchableSetting("bookmarks_io", "Import / Export Bookmarks", "bookmarks html import export backup", SettingsDestination.DATA_STORAGE, "Data & storage", { _, _ -> "bookmarks.html" }),
    SearchableSetting("clear_data", "Clear Browsing Data", "cookies cache history storage", SettingsDestination.DATA_STORAGE, "Data & storage", { _, _ -> "Select categories & range" }),
    SearchableSetting("desktop_default", "Desktop Site by Default", "user agent", SettingsDestination.ADVANCED, "Advanced", { s, _ -> if (s.desktopByDefault) "On" else "Off" }),
    SearchableSetting("force_dark", "Force Dark Web Pages", "night shade", SettingsDestination.ADVANCED, "Advanced", { s, _ -> if (s.forceDarkWeb) "On" else "Off" }),
    SearchableSetting("text_zoom", "Text Zoom", "font size accessibility", SettingsDestination.ADVANCED, "Advanced", { s, _ -> "${s.textZoomPercent}%" }),
    SearchableSetting("onboarding", "Show Onboarding", "welcome setup", SettingsDestination.ADVANCED, "Advanced", { _, _ -> "Replay intro" }),
    SearchableSetting("about", "About Etched", "version geckoview licenses changelog debug", SettingsDestination.ABOUT, "About", { _, _ -> "Version & diagnostics" }),
    SearchableSetting("sync", "Sync", "folder passphrase devices bookmarks history tabs send", SettingsDestination.SYNC, "Sync", { _, _ -> "Encrypted folder sync" }),
    SearchableSetting("profiles", "Profiles", "profile work personal cookies isolated context switch", SettingsDestination.PROFILES, "Profiles", { _, _ -> "Separate browsing spaces" }),
    SearchableSetting("web_apps", "Web apps", "pwa install standalone shortcut app", SettingsDestination.WEB_APPS, "Web apps", { _, _ -> "Installed web apps" }),
    SearchableSetting("default_browser", "Default browser", "system default apps browser", SettingsDestination.MAIN, "Settings", { _, _ -> "System default apps" }),
    SearchableSetting("glass_audit", "Glass Audit", "overlay dialog sheet menu snackbar audit", SettingsDestination.GLASS_AUDIT, "Glass Audit", { _, _ -> "Overlay kit preview" }),
)

@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    currentState: TabRuntimeState = TabRuntimeState(tabId = "init"),
    extensionCount: Int,
    extensions: List<ExtensionInfo> = emptyList(),
    downloads: List<DownloadItem> = emptyList(),
    sitePermissions: List<SitePermissionRecord> = emptyList(),
    filterConfig: FilterRuleConfig = FilterRuleConfig(),
    totalBlockedCount: Int = 0,
    syncingRemoteIds: Set<String> = emptySet(),
    permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    archivedCount: Int = 0,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    initialPage: SettingsDestination = SettingsDestination.MAIN,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onUpdateFilterConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit = {},
    onAddRemoteList: (url: String, name: String, onError: (String?) -> Unit) -> Unit = { _, _, _ -> },
    onToggleRemoteList: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onRefreshRemoteList: (id: String) -> Unit = {},
    onRefreshAllRemoteLists: () -> Unit = {},
    onRemoveRemoteList: (id: String) -> Unit = {},
    onTestShieldUrl: (String) -> String? = { null },
    onOpenArchive: () -> Unit = {},
    onOpenExtensions: () -> Unit,
    onRefreshExtensions: () -> Unit = {},
    onSetExtensionEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onSetExtensionPrivate: (String, Boolean) -> Unit = { _, _ -> },
    onOpenExtensionOptions: (String) -> Unit = {},
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit = {},
    onSetSitePermission: (String, SitePermissionType, Boolean) -> Unit = { _, _, _ -> },
    onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit = { _, _ -> },
    onClearClosedTabs: () -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    onOpenClearData: () -> Unit = {},
    onImportBookmarks: () -> Unit = {},
    onExportBookmarks: () -> Unit = {},
    onOpenOnboarding: () -> Unit,
    onOpenUrl: (String) -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit = onOpenUrl,
    onShowToast: (String) -> Unit = {},
    translationOnDeviceSupported: Boolean = false,
    translationLanguages: com.etched.browser.engineapi.TranslationLanguageSupport = com.etched.browser.engineapi.TranslationLanguageSupport(),
    translationModels: List<com.etched.browser.engineapi.TranslationModel> = emptyList(),
    translationLanguageSettings: Map<String, com.etched.browser.engineapi.TranslationLanguageSetting> = emptyMap(),
    translationNeverSites: List<String> = emptyList(),
    onSetTranslationOffer: (Boolean) -> Unit = {},
    onSetTranslationProvider: (com.etched.browser.engineapi.TranslationProvider) -> Unit = {},
    onSetTranslationTarget: (String) -> Unit = {},
    onSetTranslationWifiOnly: (Boolean) -> Unit = {},
    onSetTranslationYandexConsent: (Boolean) -> Unit = {},
    onDownloadTranslationModel: (String) -> Unit = {},
    onDeleteTranslationModel: (String) -> Unit = {},
    onDeleteAllTranslationModels: () -> Unit = {},
    onClearTranslationLanguageSetting: (String) -> Unit = {},
    onRemoveTranslationNeverSite: (String) -> Unit = {},
    updaterState: com.etched.browser.coreui.ShellUpdaterState = com.etched.browser.coreui.ShellUpdaterState(),
    updaterCallbacks: com.etched.browser.coreui.ShellUpdaterCallbacks = com.etched.browser.coreui.ShellUpdaterCallbacks(),
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    syncCallbacks: ShellSyncCallbacks = ShellSyncCallbacks(),
    profilesState: ShellProfilesState = ShellProfilesState(),
    profilesCallbacks: ShellProfilesCallbacks = ShellProfilesCallbacks(),
    webAppsState: ShellWebAppsState = ShellWebAppsState(),
    webAppsCallbacks: ShellWebAppsCallbacks = ShellWebAppsCallbacks(),
    onOpenUpdateSheet: () -> Unit = {},
    onClose: () -> Unit,
) {
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var searchQuery by remember { mutableStateOf("") }
    var highlightedItemId by remember { mutableStateOf<String?>(null) }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = page != SettingsDestination.MAIN || searchQuery.isNotEmpty(),
    ) {
        if (page != SettingsDestination.MAIN) {
            page = SettingsDestination.MAIN
            highlightedItemId = null
        } else {
            searchQuery = ""
        }
    }

    when (page) {
        SettingsDestination.MAIN -> SettingsMainPage(
            settings = settings,
            currentState = currentState,
            extensionCount = extensionCount,
            downloadsCount = downloads.size,
            hasPendingUpdate = updaterState.enabled && updaterState.hasPendingUpdate,
            syncState = syncState,
            profilesState = profilesState,
            webAppsCount = webAppsState.installedApps.size,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            onNavigate = { dest, itemId ->
                highlightedItemId = itemId
                page = dest
            },
            onClose = onClose,
        )
        SettingsDestination.APPEARANCE -> AppearancePage(
            settings = settings,
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.PRIVACY -> PrivacyPage(
            settings = settings,
            filterConfig = filterConfig,
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
            onOpenEtchedShield = { page = SettingsDestination.ETCHED_SHIELD },
            onOpenDataStorage = { page = SettingsDestination.DATA_STORAGE },
            onOpenSiteSettings = { page = SettingsDestination.SITE_SETTINGS },
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.TABS -> TabsStartupPage(
            settings = settings,
            archivedCount = archivedCount,
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
            onOpenArchive = onOpenArchive,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.HOMEPAGE -> HomepageSettingsPage(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onClearClosedTabs = onClearClosedTabs,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.SEARCH -> SearchPage(
            settings = settings,
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
            onClearSearchHistory = onClearSearchHistory,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.EXTENSIONS -> ExtensionsSettingsPage(
            settings = settings,
            extensions = extensions,
            onRefresh = onRefreshExtensions,
            onInstallUBlock = onInstallUBlock,
            onBrowseAmo = { onOpenUrl(AmoOriginPolicy.AMO_ANDROID_URL) },
            onOpenEtchedXt = { page = SettingsDestination.ETCHED_XT },
            onOpenExtensionsManager = onOpenExtensions,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ETCHED_XT -> EtchedXtScreen(
            extensions = extensions,
            glassEnabled = settings.glassEnabled,
            onRefresh = onRefreshExtensions,
            onSetEnabled = onSetExtensionEnabled,
            onSetAllowedInPrivate = onSetExtensionPrivate,
            onOpenOptions = onOpenExtensionOptions,
            onOpenBuiltInSettings = { route ->
                if (route == "etched_shield") page = SettingsDestination.ETCHED_SHIELD
            },
            onBack = {
                if (initialPage == SettingsDestination.ETCHED_XT) onClose()
                else page = SettingsDestination.EXTENSIONS
            },
        )
        SettingsDestination.DOWNLOADS -> DownloadsSettingsPage(
            settings = settings,
            downloads = downloads,
            onUpdateSettings = onUpdateSettings,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.TRANSLATION -> TranslationSettingsScreen(
            settings = settings,
            isOnDeviceSupported = translationOnDeviceSupported,
            onDeviceLanguages = translationLanguages,
            models = translationModels,
            languageSettings = translationLanguageSettings,
            neverTranslateSites = translationNeverSites,
            onSetOfferEnabled = onSetTranslationOffer,
            onSetDefaultProvider = onSetTranslationProvider,
            onSetTargetLanguage = onSetTranslationTarget,
            onSetWifiOnly = onSetTranslationWifiOnly,
            onSetYandexConsent = onSetTranslationYandexConsent,
            onDownloadModel = onDownloadTranslationModel,
            onDeleteModel = onDeleteTranslationModel,
            onDeleteAllModels = onDeleteAllTranslationModels,
            onClearLanguageSetting = onClearTranslationLanguageSetting,
            onRemoveNeverSite = onRemoveTranslationNeverSite,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.SITE_SETTINGS -> SiteSettingsPage(
            settings = settings,
            state = currentState,
            sitePermissions = sitePermissions,
            permissionRadarLog = permissionRadarLog,
            onSetPermission = onSetSitePermission,
            onClearSiteData = { onClearData(setOf(ClearDataOption.COOKIES, ClearDataOption.SITE_DATA), ClearTimeRange.ALL_TIME) },
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.PROFILES -> ProfilesSettingsScreen(
            profilesState = profilesState,
            callbacks = profilesCallbacks,
            glassEnabled = settings.glassEnabled,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.WEB_APPS -> WebAppsSettingsScreen(
            webAppsState = webAppsState,
            profilesState = profilesState,
            callbacks = webAppsCallbacks,
            glassEnabled = settings.glassEnabled,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.SYNC -> SyncSettingsScreen(
            syncState = syncState,
            callbacks = syncCallbacks,
            glassEnabled = settings.glassEnabled,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ETCHED_SHIELD -> EtchedShieldPage(
            config = filterConfig,
            totalBlockedCount = totalBlockedCount,
            glassEnabled = settings.glassEnabled,
            syncingRemoteIds = syncingRemoteIds,
            onTestUrl = onTestShieldUrl,
            onUpdateConfig = onUpdateFilterConfig,
            onAddRemoteList = onAddRemoteList,
            onToggleRemoteList = onToggleRemoteList,
            onRefreshRemoteList = onRefreshRemoteList,
            onRefreshAllRemoteLists = onRefreshAllRemoteLists,
            onRemoveRemoteList = onRemoveRemoteList,
            onBack = { page = SettingsDestination.PRIVACY },
        )
        SettingsDestination.DATA_STORAGE -> DataStoragePage(
            settings = settings,
            highlightedItemId = highlightedItemId,
            onClearData = onClearData,
            onOpenLegacyClearData = onOpenClearData,
            onImportBookmarks = onImportBookmarks,
            onExportBookmarks = onExportBookmarks,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ADVANCED -> AdvancedSettingsPage(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onOpenOnboarding = onOpenOnboarding,
            onOpenAbout = { page = SettingsDestination.ABOUT },
            onOpenGlassAudit = { page = SettingsDestination.GLASS_AUDIT },
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ABOUT -> AboutScreen(
            glassEnabled = settings.glassEnabled,
            aboutInfo = aboutInfo,
            extensionCount = extensionCount,
            onOpenUrl = onOpenUrl,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
            onShowToast = onShowToast,
            updaterEnabled = updaterState.enabled,
            updateState = updaterState.state,
            lastCheckedAtMs = updaterState.lastCheckedAtMs,
            hasPendingUpdate = updaterState.hasPendingUpdate,
            autoCheckEnabled = settings.updaterAutoCheckEnabled,
            notifyOnLaunch = settings.updaterNotifyOnLaunch,
            channel = settings.updaterChannel,
            allowMetered = settings.updaterAllowMetered,
            onCheckUpdates = updaterCallbacks.onCheckUpdates,
            onOpenUpdateSheet = onOpenUpdateSheet,
            onSetAutoCheck = updaterCallbacks.onSetAutoCheck,
            onSetNotifyOnLaunch = updaterCallbacks.onSetNotifyOnLaunch,
            onSetChannel = updaterCallbacks.onSetChannel,
            onSetAllowMetered = updaterCallbacks.onSetAllowMetered,
            openChangelogSignal = updaterState.openChangelogSignal,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.GLASS_AUDIT -> GlassAuditScreen(
            settings = settings,
            onBack = { page = SettingsDestination.ADVANCED },
        )
    }
}

@Composable
private fun SettingsMainPage(
    settings: BrowserSettings,
    currentState: TabRuntimeState,
    extensionCount: Int,
    downloadsCount: Int,
    hasPendingUpdate: Boolean = false,
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    profilesState: ShellProfilesState = ShellProfilesState(),
    webAppsCount: Int = 0,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNavigate: (SettingsDestination, String?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val openDefaultApps = {
        val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    val searchResults = remember(searchQuery, settings, extensionCount) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else SETTINGS_INDEX.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.keywords.contains(q, ignoreCase = true) ||
                it.pageLabel.contains(q, ignoreCase = true)
        }
    }

    EtchedPage(
        title = "Settings",
        glassEnabled = glass,
        onClose = onClose,
    ) {
        // Inline settings search pill (Live Preview lives exclusively on AppearancePage)
        SettingsSearchPill(
            query = searchQuery,
            glassEnabled = glass,
            onQueryChange = onSearchQueryChange,
            onClear = { onSearchQueryChange("") },
        )

        if (searchQuery.isNotBlank()) {
            EtchedCard(glassEnabled = glass) {
                if (searchResults.isEmpty()) {
                    Text(
                        text = "No settings matching \"$searchQuery\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        searchResults.forEach { item ->
                            EtchedRow(
                                icon = SolarIcons.SEARCH,
                                title = item.title,
                                summary = "${item.pageLabel} · ${item.summary(settings, extensionCount)}",
                                showChevron = true,
                                onClick = {
                                    if (item.id == "default_browser") {
                                        openDefaultApps()
                                    } else {
                                        onNavigate(item.destination, item.id)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        } else {
            val appearanceSummary = buildString {
                append(if (glass) "Glass ${(settings.glassIntensity * 100).roundToInt()}%" else "Classic")
                append(" · ")
                append(settings.themeMode.label())
            }
            val privacySummary = "${settings.trackingProtection.label()} · HTTPS-Only ${if (settings.httpsOnly) "on" else "off"}"
            val tabsSummary = "${formatArchiveHours(settings.archiveAfterHours)} · ${settings.tabLayout.label}"
            val searchSummary = SearchEngine.byId(settings.searchEngineId).name
            val extSummary = "$extensionCount installed"
            val downloadsSummary = if (downloadsCount > 0) "$downloadsCount in session" else "System Downloads"
            val host = UrlParser.displayHost(currentState.url).ifBlank { "Current site" }
            val siteSummary = "$host · ${if (currentState.isSecure) "Secure" else "Not secure"}"

            val categories = listOf(
                Triple(SolarIcons.TUNING, "Appearance", appearanceSummary) to SettingsDestination.APPEARANCE,
                Triple(SolarIcons.SHIELD, "Privacy", privacySummary) to SettingsDestination.PRIVACY,
                Triple(SolarIcons.TABS, "Tabs & startup", tabsSummary) to SettingsDestination.TABS,
                Triple(SolarIcons.SEARCH, "Search", searchSummary) to SettingsDestination.SEARCH,
                Triple(
                    SolarIcons.GLOBE,
                    "Homepage",
                    listOfNotNull(
                        if (settings.homepageShortcutsEnabled) "Shortcuts" else null,
                        if (settings.homepageRecentClosedEnabled) "Recently closed" else null,
                    ).joinToString(" · ").ifBlank { "Sections hidden" },
                ) to SettingsDestination.HOMEPAGE,
                Triple(SolarIcons.EXTENSIONS, "Extensions", extSummary) to SettingsDestination.EXTENSIONS,
                Triple(SolarIcons.DOWNLOAD, "Downloads", downloadsSummary) to SettingsDestination.DOWNLOADS,
                Triple(SolarIcons.GLOBE, "Translation", com.etched.browser.engineapi.TranslationProvider.fromId(settings.translationDefaultProvider).displayName) to SettingsDestination.TRANSLATION,
                Triple(SolarIcons.PROFILES, "Profiles", if (profilesState.profiles.size > 1) "${profilesState.profiles.size} profiles" else "Default") to SettingsDestination.PROFILES,
                Triple(SolarIcons.LAYOUT_GRID, "Web apps", if (webAppsCount == 1) "1 installed" else "$webAppsCount installed") to SettingsDestination.WEB_APPS,
                Triple(SolarIcons.RELOAD, "Sync", if (syncState.enabled) "On" else "Off") to SettingsDestination.SYNC,
                Triple(SolarIcons.LOCK, "Site settings", siteSummary) to SettingsDestination.SITE_SETTINGS,
                Triple(SolarIcons.TRASH, "Data & storage", "Cache & site data") to SettingsDestination.DATA_STORAGE,
                Triple(SolarIcons.DESKTOP, "Advanced", "Zoom & developer") to SettingsDestination.ADVANCED,
                Triple(SolarIcons.PHONE, "Default browser", "System default apps") to null,
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                categories.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { (meta, dest) ->
                            CategoryTile(
                                icon = meta.first,
                                title = meta.second,
                                summary = meta.third,
                                glassEnabled = glass,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (dest != null) {
                                        onNavigate(dest, null)
                                    } else {
                                        openDefaultApps()
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Compact About Etched row at bottom
            SettingsGlassCard(
                glassEnabled = glass,
                onClick = { onNavigate(SettingsDestination.ABOUT, null) },
                onClickLabel = "About Etched",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_etched_logo),
                        contentDescription = null,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "About Etched",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "Built on GeckoView 162 · Licenses & diagnostics",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasPendingUpdate) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(scheme.primary),
                        )
                    }
                    SolarIcon(
                        icon = SolarIcons.CHEVRON_RIGHT,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsHeroPreviewCard(settings: BrowserSettings) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val glass = settings.glassEnabled
    val pillFill = if (glass) tokens.dockFill else scheme.surfaceContainerHigh
    val tileFill = if (glass) tokens.tileFill else scheme.surfaceContainerHighest

    SettingsGlassCard(glassEnabled = glass) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Live Preview",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = scheme.primary,
            )
            Text(
                text = buildString {
                    append(if (settings.useMaterialYou) "Dynamic" else EtchedPalette.preset(settings.accentIndex).name)
                    append(" · ")
                    append(if (glass) "${(settings.glassIntensity * 100).roundToInt()}% glass" else "Classic")
                },
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        // Mini 2-tile row preview + mini 4-pill bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tileFill)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SolarIcon(SolarIcons.SEARCH, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Find", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primaryContainer)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SolarIcon(SolarIcons.DESKTOP, null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Desktop", style = MaterialTheme.typography.labelLarge, color = scheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillFill),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(SolarIcons.OUTLINE_ADD, null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(pillFill)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "e",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "etched.app",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillFill),
                contentAlignment = Alignment.Center,
            ) {
                Text("2", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = scheme.primary)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillFill),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(SolarIcons.OUTLINE_MENU_VERTICAL, null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSearchPill(
    query: String,
    glassEnabled: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hazeState = LocalSettingsHazeState.current
    val shape = CircleShape

    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = true,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        SolarIcon(
            icon = SolarIcons.SEARCH,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (query.isEmpty()) {
                    Text("Search settings", color = scheme.onSurfaceVariant)
                }
                inner()
            },
        )
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .etchedClickable(CircleShape, onClickLabel = "Clear search", onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(SolarIcons.LINEAR_STOP, "Clear search", tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    icon: SolarIcons,
    title: String,
    summary: String,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SettingsGlassCard(
        glassEnabled = glassEnabled,
        modifier = modifier.heightIn(min = 104.dp),
        onClick = onClick,
        onClickLabel = "$title, $summary",
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AppearancePage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled

    EtchedPage(title = "Appearance", glassEnabled = glass, onBack = onBack) {
        SettingsHeroPreviewCard(settings = settings)

        EtchedSection(title = "Theme", glassEnabled = glass, highlighted = highlightedItemId == "theme") {
            EtchedSegmented(
                options = listOf(
                    ThemeMode.SYSTEM to "System",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark",
                ),
                selected = settings.themeMode,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
            )
        }

        EtchedSection(title = "Back Button", glassEnabled = glass) {
            EtchedSwitchRow(
                icon = SolarIcons.BACK,
                title = "Exit on back at homepage",
                summary = "Off: back at the last tab sends Etched to the background. On: press back again to exit.",
                checked = settings.exitOnBackAtHomepage,
                onCheckedChange = { v -> onUpdateSettings { it.copy(exitOnBackAtHomepage = v) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "accent") {
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Material You",
                summary = if (settings.useMaterialYou) "Using system wallpaper colors" else "Using ${EtchedPalette.preset(settings.accentIndex).name} seed",
                checked = settings.useMaterialYou,
                onCheckedChange = { onUpdateSettings { s -> s.copy(useMaterialYou = it) } },
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                EtchedPalette.PRESETS.forEachIndexed { idx, preset ->
                    val selected = !settings.useMaterialYou && settings.accentIndex == idx
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(Color(preset.accentArgb), CircleShape)
                            .etchedClickable(CircleShape, onClickLabel = preset.name) {
                                onUpdateSettings { s -> s.copy(useMaterialYou = false, accentIndex = idx) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            SolarIcon(
                                icon = SolarIcons.CHECK,
                                contentDescription = "Selected",
                                tint = scheme.surface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "match_tab_colors") {
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Match active tab colors",
                summary = if (settings.matchActiveTabColors) {
                    "App accent follows the current tab"
                } else {
                    "Use the system accent everywhere"
                },
                checked = settings.matchActiveTabColors,
                onCheckedChange = { onUpdateSettings { s -> s.copy(matchActiveTabColors = it) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "statusbar_follows_page") {
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Status bar follows page color",
                summary = if (settings.statusBarFollowsPage) {
                    "Backdrop blends into the page"
                } else {
                    "Backdrop uses the app surface"
                },
                checked = settings.statusBarFollowsPage,
                onCheckedChange = { onUpdateSettings { s -> s.copy(statusBarFollowsPage = it) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "glass") {
            EtchedSwitchRow(
                icon = SolarIcons.SUN,
                title = "Frosted Glass",
                summary = if (glass) "Translucent blur & soft shadow" else "Classic solid panels",
                checked = glass,
                onCheckedChange = { onUpdateSettings { s -> s.copy(glassEnabled = it) } },
            )
            Spacer(Modifier.height(8.dp))
            SettingsSliderRow(
                icon = SolarIcons.TUNING,
                title = "Glass Intensity",
                valueLabel = "${(settings.glassIntensity * 100).roundToInt()}%",
                value = settings.glassIntensity.coerceIn(0.66f, 0.78f),
                valueRange = 0.66f..0.78f,
                enabled = glass,
                onValueChange = { alpha -> onUpdateSettings { s -> s.copy(glassIntensity = alpha) } },
            )
        }

        EtchedSection(title = "Tab Switcher Style", glassEnabled = glass, highlighted = highlightedItemId == "tab_layout") {
            EtchedSegmented(
                options = TabLayoutMode.entries.map { it to it.shortLabel },
                selected = settings.tabLayout,
                onSelect = { mode -> onUpdateSettings { it.copy(tabLayout = mode, tabLayoutExplicit = true) } },
            )
        }

        EtchedSection(title = "Toolbar Position", glassEnabled = glass, highlighted = highlightedItemId == "toolbar_pos") {
            EtchedSegmented(
                options = listOf(ToolbarPosition.BOTTOM to "Bottom", ToolbarPosition.TOP to "Top"),
                selected = settings.toolbarPosition,
                onSelect = { pos -> onUpdateSettings { it.copy(toolbarPosition = pos) } },
            )
        }

        EtchedSection(title = "Immersive Scrolling", glassEnabled = glass, highlighted = highlightedItemId == "immersive_scroll") {
            EtchedSegmented(
                options = ImmersiveScrollingMode.entries.map { it to it.label },
                selected = settings.immersiveScrolling,
                onSelect = { mode -> onUpdateSettings { it.copy(immersiveScrolling = mode) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "pull_to_refresh") {
            EtchedSwitchRow(
                icon = SolarIcons.RELOAD,
                title = "Pull to Refresh",
                summary = "Swipe down from the top of a page to reload",
                checked = settings.pullToRefreshEnabled,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(pullToRefreshEnabled = enabled) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "edge_to_edge_sites") {
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Edge-to-Edge Websites",
                summary = "Off (default): pages start below the status bar and cutout. On: sites may draw under the status bar and receive real safe-area insets. Per-site override lives in the site panel.",
                checked = settings.edgeToEdgeWebsites,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(edgeToEdgeWebsites = enabled) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "page_under_pill") {
            EtchedSwitchRow(
                icon = SolarIcons.MENU,
                title = "Page Extends Under Pill",
                summary = "Off (default): bottom viewport follows the pill (reserves pill space when visible, expands to screen bottom when hidden). On: pages always use full height behind the pill.",
                checked = settings.pageExtendsUnderPill,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(pageExtendsUnderPill = enabled) } },
            )
        }

        EtchedSection(title = "Bottom Bar Style", glassEnabled = glass, highlighted = highlightedItemId == "bottom_bar_style") {
            EtchedSegmented(
                options = com.etched.browser.browser.BottomBarStyle.entries.map { it to it.label },
                selected = settings.bottomBarStyle,
                onSelect = { style -> onUpdateSettings { it.copy(bottomBarStyle = style) } },
            )
            Text(
                text = "Auto docks the bar edge-to-edge only on pages with their own bottom bar (like YouTube).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun PrivacyPage(
    settings: BrowserSettings,
    filterConfig: FilterRuleConfig,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenEtchedShield: () -> Unit,
    onOpenDataStorage: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showCookiePicker by remember { mutableStateOf(false) }
    var showDohProviderPicker by remember { mutableStateOf(false) }
    var customDohDraft by remember(settings.dohCustomUrl) { mutableStateOf(settings.dohCustomUrl) }
    val shieldSummary = remember(filterConfig) {
        val enabledRemotes = filterConfig.remoteLists.count { it.enabled }
        val parts = buildList {
            if (filterConfig.easyListEnabled) add("EasyList")
            if (filterConfig.easyPrivacyEnabled) add("EasyPrivacy")
            if (enabledRemotes > 0) add("$enabledRemotes remote")
            if (filterConfig.customRules.isNotEmpty()) add("${filterConfig.customRules.size} custom")
        }
        if (parts.isEmpty()) "Off" else parts.joinToString(" · ")
    }

    EtchedPage(title = "Privacy & security", glassEnabled = glass, onBack = onBack) {
        EtchedSection(title = "Tracking Protection", glassEnabled = glass, highlighted = highlightedItemId == "etp") {
            EtchedSegmented(
                options = listOf(
                    TrackingProtectionLevel.OFF to "Off",
                    TrackingProtectionLevel.STANDARD to "Standard",
                    TrackingProtectionLevel.STRICT to "Strict",
                ),
                selected = settings.trackingProtection,
                onSelect = { lvl -> onUpdateSettings { it.copy(trackingProtection = lvl) } },
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "cookies" || highlightedItemId == "etched_shield") {
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = "Third-Party Cookies",
                summary = settings.cookieBlockingPolicy.label,
                showChevron = true,
                onClick = { showCookiePicker = true },
            )
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = "Etched Shield",
                summary = shieldSummary,
                showChevron = true,
                onClick = onOpenEtchedShield,
            )
        }

        EtchedSection(title = "DNS over HTTPS (DoH)", glassEnabled = glass, highlighted = highlightedItemId == "doh") {
            EtchedSegmented(
                options = DohMode.entries.map { it to it.label },
                selected = settings.dohMode,
                onSelect = { mode -> onUpdateSettings { it.copy(dohMode = mode) } },
            )
            if (settings.dohMode != DohMode.OFF) {
                Spacer(Modifier.height(10.dp))
                EtchedRow(
                    icon = SolarIcons.GLOBE,
                    title = "Resolver Provider",
                    summary = settings.dohProvider.label,
                    showChevron = true,
                    onClick = { showDohProviderPicker = true },
                )
                if (settings.dohProvider == DohProvider.CUSTOM) {
                    val isValid = DohProvider.isValidCustomUrl(customDohDraft)
                    Spacer(Modifier.height(8.dp))
                    EtchedTonalField(
                        value = customDohDraft,
                        onValueChange = { customDohDraft = it },
                        placeholder = "https://dns.example.org/dns-query",
                        leadingIcon = SolarIcons.GLOBE,
                    )
                    if (customDohDraft.isNotBlank() && !isValid) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Enter a valid https:// DoH URL",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (isValid) {
                                onUpdateSettings { it.copy(dohCustomUrl = customDohDraft.trim()) }
                            }
                        },
                        enabled = isValid,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Save Custom Resolver")
                    }
                }
            }
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "https_only" || highlightedItemId == "gpc") {
            EtchedSwitchRow(
                icon = SolarIcons.LOCK,
                title = "HTTPS-Only Mode",
                summary = if (settings.httpsOnly) "Upgrading connections to HTTPS" else "Allow HTTP and HTTPS",
                checked = settings.httpsOnly,
                onCheckedChange = { onUpdateSettings { s -> s.copy(httpsOnly = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Global Privacy Control",
                summary = if (settings.gpcEnabled) "Sending Sec-GPC: 1 header" else "Disabled",
                checked = settings.gpcEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(gpcEnabled = it) } },
            )
        }

        EtchedCard(glassEnabled = glass) {
            EtchedRow(
                icon = SolarIcons.TRASH,
                title = "Clear Browsing Data",
                summary = "History, cache, cookies & site data",
                showChevron = true,
                onClick = onOpenDataStorage,
            )
            EtchedRow(
                icon = SolarIcons.INFO,
                title = "Site Permissions & Radar",
                summary = "Manage per-site data & permission log",
                showChevron = true,
                onClick = onOpenSiteSettings,
            )
        }
    }

    if (showCookiePicker) {
        EtchedPickerSheet(
            title = "Third-Party Cookies",
            options = CookieBlockingPolicy.entries.map { it to it.label },
            selected = settings.cookieBlockingPolicy,
            glassEnabled = glass,
            onSelect = { policy -> onUpdateSettings { it.copy(cookieBlockingPolicy = policy) } },
            onDismiss = { showCookiePicker = false },
        )
    }

    if (showDohProviderPicker) {
        EtchedPickerSheet(
            title = "DoH Resolver",
            options = DohProvider.entries.map { it to it.label },
            selected = settings.dohProvider,
            glassEnabled = glass,
            onSelect = { provider -> onUpdateSettings { it.copy(dohProvider = provider) } },
            onDismiss = { showDohProviderPicker = false },
        )
    }
}

@Composable
private fun TabsStartupPage(
    settings: BrowserSettings,
    archivedCount: Int,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenArchive: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showArchivePicker by remember { mutableStateOf(false) }
    var showClosedLimitPicker by remember { mutableStateOf(false) }
    var showUndoWindowPicker by remember { mutableStateOf(false) }

    EtchedPage(title = "Tabs & startup", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "archive_hours") {
            EtchedRow(
                icon = SolarIcons.ARCHIVE,
                title = "Archive Inactive Tabs",
                summary = formatArchiveHours(settings.archiveAfterHours),
                showChevron = true,
                onClick = { showArchivePicker = true },
            )
            EtchedRow(
                icon = SolarIcons.TABS,
                title = "Archived Tabs",
                summary = if (archivedCount > 0) "$archivedCount archived" else "None archived yet",
                showChevron = true,
                onClick = onOpenArchive,
            )
        }

        EtchedCard(glassEnabled = glass) {
            EtchedSwitchRow(
                icon = SolarIcons.UNDO,
                title = "Restore Tabs on Launch",
                summary = if (settings.restoreTabsOnLaunch) "Lazy restore previous session" else "Start with a fresh tab",
                checked = settings.restoreTabsOnLaunch,
                onCheckedChange = { onUpdateSettings { s -> s.copy(restoreTabsOnLaunch = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "External link preview",
                summary = "Open links from other apps in a temporary private view. Sites appear signed out.",
                checked = settings.externalLinkPreviewEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(externalLinkPreviewEnabled = it) } },
            )
            EtchedRow(
                icon = SolarIcons.HISTORY,
                title = "Closed-Tab History Size",
                summary = "${settings.closedTabHistoryLimit} tabs",
                showChevron = true,
                onClick = { showClosedLimitPicker = true },
            )
            Spacer(Modifier.height(8.dp))
            SettingsSectionHeader("New Tab Behavior")
            Spacer(Modifier.height(8.dp))
            EtchedSegmented(
                options = listOf(
                    NewTabBehavior.START_PAGE to "Start Page",
                    NewTabBehavior.BLANK to "Blank",
                ),
                selected = settings.newTabBehavior,
                onSelect = { b -> onUpdateSettings { it.copy(newTabBehavior = b) } },
            )
            Spacer(Modifier.height(8.dp))
            EtchedRow(
                icon = SolarIcons.INFO,
                title = "Undo Close Window",
                summary = "${settings.undoCloseWindowSeconds} seconds",
                showChevron = true,
                onClick = { showUndoWindowPicker = true },
            )
        }
    }

    if (showArchivePicker) {
        SettingsGlassPickerSheet(
            title = "Archive Inactive Tabs",
            options = listOf(
                1 to "After 1 hour",
                12 to "After 12 hours",
                24 to "After 1 day",
                168 to "After 7 days",
                0 to "Never",
            ),
            selected = settings.archiveAfterHours,
            glassEnabled = glass,
            onSelect = { hours -> onUpdateSettings { it.copy(archiveAfterHours = hours) } },
            onDismiss = { showArchivePicker = false },
        )
    }

    if (showClosedLimitPicker) {
        SettingsGlassPickerSheet(
            title = "Closed-Tab History Size",
            options = listOf(10 to "10 tabs", 25 to "25 tabs", 50 to "50 tabs", 100 to "100 tabs"),
            selected = settings.closedTabHistoryLimit,
            glassEnabled = glass,
            onSelect = { limit -> onUpdateSettings { it.copy(closedTabHistoryLimit = limit) } },
            onDismiss = { showClosedLimitPicker = false },
        )
    }

    if (showUndoWindowPicker) {
        SettingsGlassPickerSheet(
            title = "Undo Close Window",
            options = listOf(3 to "3 seconds", 6 to "6 seconds", 10 to "10 seconds", 15 to "15 seconds"),
            selected = settings.undoCloseWindowSeconds,
            glassEnabled = glass,
            onSelect = { sec -> onUpdateSettings { it.copy(undoCloseWindowSeconds = sec) } },
            onDismiss = { showUndoWindowPicker = false },
        )
    }
}

@Composable
private fun HomepageSettingsPage(
    settings: BrowserSettings,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearClosedTabs: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    EtchedPage(title = "Homepage", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass) {
            EtchedSwitchRow(
                icon = SolarIcons.ADD,
                title = "Shortcuts",
                summary = if (settings.homepageShortcutsEnabled) "Your saved sites section" else "Section hidden",
                checked = settings.homepageShortcutsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageShortcutsEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.UNDO,
                title = "Recently closed",
                summary = if (settings.homepageRecentClosedEnabled) "Restore closed tabs" else "Section hidden",
                checked = settings.homepageRecentClosedEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageRecentClosedEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.HISTORY,
                title = "Fill with most visited",
                summary = if (settings.homepageFillMostVisited) "Empty slots show top sites" else "Only your shortcuts",
                checked = settings.homepageFillMostVisited,
                onCheckedChange = { onUpdateSettings { s -> s.copy(homepageFillMostVisited = it) } },
            )
        }

        EtchedSection(title = "Layout", glassEnabled = glass) {
            Text(
                "Shortcut rows",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            EtchedSegmented(
                options = listOf(1 to "1 row", 2 to "2 rows", 3 to "3 rows"),
                selected = settings.homepageShortcutsRows,
                enabled = settings.homepageShortcutsEnabled,
                onSelect = { rows -> onUpdateSettings { it.copy(homepageShortcutsRows = rows) } },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Section order",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            EtchedSegmented(
                options = listOf(true to "Shortcuts first", false to "Recently closed first"),
                selected = settings.homepageShortcutsFirst,
                onSelect = { first -> onUpdateSettings { it.copy(homepageShortcutsFirst = first) } },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Recently closed shown",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            EtchedSegmented(
                options = listOf(3 to "3", 5 to "5", 8 to "8"),
                selected = settings.homepageRecentClosedCount,
                enabled = settings.homepageRecentClosedEnabled,
                onSelect = { count -> onUpdateSettings { it.copy(homepageRecentClosedCount = count) } },
            )
        }

        EtchedCard(glassEnabled = glass) {
            EtchedRow(
                icon = SolarIcons.OUTLINE_TRASH,
                title = "Clear recently closed",
                summary = "Removes all closed-tab entries",
                onClick = onClearClosedTabs,
            )
        }
    }
}

@Composable
private fun SearchPage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearSearchHistory: () -> Unit = {},
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showEnginePicker by remember { mutableStateOf(false) }
    var showCustomEngineEditor by remember { mutableStateOf(false) }
    var customName by remember(settings.customSearchName) { mutableStateOf(settings.customSearchName) }
    var customTemplate by remember(settings.customSearchUrlTemplate) { mutableStateOf(settings.customSearchUrlTemplate) }
    var customSuggestTemplate by remember(settings.customSuggestUrlTemplate) {
        mutableStateOf(settings.customSuggestUrlTemplate)
    }
    val currentEngine = SearchEngine.resolve(
        settings.searchEngineId,
        settings.customSearchName,
        settings.customSearchUrlTemplate,
        settings.customSuggestUrlTemplate,
    )

    EtchedPage(title = "Search", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "search_engine") {
            EtchedRow(
                icon = SolarIcons.SEARCH,
                title = "Default Search Engine",
                summary = currentEngine.name,
                showChevron = true,
                onClick = { showEnginePicker = true },
            )
        }

        EtchedCard(glassEnabled = glass) {
            EtchedSwitchRow(
                icon = SolarIcons.SEARCH,
                title = "Search Suggestions",
                summary = if (settings.remoteSuggestionsEnabled) "Live suggestions from ${currentEngine.name}" else "Remote suggestions off — local only",
                checked = settings.remoteSuggestionsEnabled,
                onCheckedChange = {
                    onUpdateSettings { s ->
                        s.copy(remoteSuggestionsEnabled = it, searchSuggestionsEnabled = it)
                    }
                },
            )
            EtchedSwitchRow(
                icon = SolarIcons.HISTORY,
                title = "History Suggestions",
                summary = if (settings.historySuggestionsEnabled) "Visited pages in the address bar" else "History hidden",
                checked = settings.historySuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(historySuggestionsEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.BOOKMARK,
                title = "Bookmark Suggestions",
                summary = if (settings.bookmarkSuggestionsEnabled) "Bookmarks in the address bar" else "Bookmarks hidden",
                checked = settings.bookmarkSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(bookmarkSuggestionsEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.TABS,
                title = "Open Tab Suggestions",
                summary = if (settings.openTabSuggestionsEnabled) "Switch to a matching open tab" else "Open tabs hidden",
                checked = settings.openTabSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(openTabSuggestionsEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.LINEAR_FORWARD,
                title = "Inline URL Autocomplete",
                summary = if (settings.inlineAutocompleteEnabled) "Completes frequent hosts as you type" else "No inline completion",
                checked = settings.inlineAutocompleteEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(inlineAutocompleteEnabled = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.PRIVATE,
                title = "Suggestions in Private Tabs",
                summary = if (settings.privateTabRemoteSuggestionsEnabled) "Remote suggestions allowed in private tabs" else "No remote requests in private tabs",
                checked = settings.privateTabRemoteSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(privateTabRemoteSuggestionsEnabled = it) } },
            )
            EtchedRow(
                icon = SolarIcons.TRASH,
                title = "Clear Search History",
                summary = "Removes search-result pages from history",
                onClick = onClearSearchHistory,
            )
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = "Custom Search Engine",
                summary = if (settings.customSearchUrlTemplate.contains("{q}")) settings.customSearchName.ifBlank { "Custom" } else "Add {q} URL template",
                showChevron = true,
                onClick = { showCustomEngineEditor = !showCustomEngineEditor },
            )
            if (showCustomEngineEditor) {
                Spacer(Modifier.height(8.dp))
                EtchedTonalField(
                    value = customName,
                    onValueChange = { customName = it },
                    placeholder = "Engine name",
                )
                Spacer(Modifier.height(8.dp))
                EtchedTonalField(
                    value = customTemplate,
                    onValueChange = { customTemplate = it },
                    placeholder = "https://example.org/search?q={q}",
                )
                Spacer(Modifier.height(8.dp))
                EtchedTonalField(
                    value = customSuggestTemplate,
                    onValueChange = { customSuggestTemplate = it },
                    placeholder = "Suggestions URL (optional) …?q={searchTerms}",
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showCustomEngineEditor = false }) { Text("Cancel") }
                    val trimmedTemplate = customTemplate.trim()
                    val validSearchUrl = (trimmedTemplate.startsWith("https://", ignoreCase = true) ||
                        trimmedTemplate.startsWith("http://", ignoreCase = true)) &&
                        trimmedTemplate.contains("{q}")
                    val trimmedSuggest = customSuggestTemplate.trim()
                    val validSuggestUrl = trimmedSuggest.isEmpty() ||
                        (trimmedSuggest.startsWith("https://", ignoreCase = true) && trimmedSuggest.contains("{searchTerms}"))
                    Button(
                        enabled = validSearchUrl && validSuggestUrl,
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    searchEngineId = "custom",
                                    customSearchName = customName.trim().ifBlank { "Custom" },
                                    customSearchUrlTemplate = trimmedTemplate,
                                    customSuggestUrlTemplate = trimmedSuggest
                                        .takeIf { t -> t.contains("{searchTerms}") } ?: "",
                                )
                            }
                            showCustomEngineEditor = false
                        },
                    ) { Text("Save & Select") }
                }
            }
        }
    }

    if (showEnginePicker) {
        val base = SearchEngine.BUILT_IN.map { it.id to it.name }
        val all = if (settings.customSearchUrlTemplate.contains("{q}")) {
            base + ("custom" to settings.customSearchName.ifBlank { "Custom" })
        } else {
            base
        }
        EtchedPickerSheet(
            title = "Default Search Engine",
            options = all,
            selected = settings.searchEngineId,
            glassEnabled = glass,
            onSelect = { id -> onUpdateSettings { it.copy(searchEngineId = id) } },
            onDismiss = { showEnginePicker = false },
        )
    }
}

@Composable
private fun ExtensionsSettingsPage(
    settings: BrowserSettings,
    extensions: List<ExtensionInfo>,
    onRefresh: () -> Unit,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onBrowseAmo: () -> Unit,
    onOpenEtchedXt: () -> Unit,
    onOpenExtensionsManager: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val userExtensions = remember(extensions) { BuiltInExtensions.filterUserExtensions(extensions) }
    val activeBuiltInCount = remember(extensions) { BuiltInExtensions.activeBuiltInCount(extensions) }
    val ublockInstalled = userExtensions.any { it.id.contains("ublock", ignoreCase = true) }
    val privateCount = userExtensions.count { it.allowedInPrivate }
    var statusText by remember { mutableStateOf<String?>(null) }

    EtchedPage(title = "Extensions", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass) {
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = "Browse Firefox Add-ons",
                summary = "addons.mozilla.org · Install with Add to Firefox",
                showChevron = true,
                onClick = onBrowseAmo,
            )
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = "Etched XT",
                summary = "$activeBuiltInCount active · Built-in extensions",
                showChevron = true,
                onClick = onOpenEtchedXt,
            )
            EtchedRow(
                icon = SolarIcons.EXTENSIONS,
                title = "Installed Extensions",
                summary = "${userExtensions.size} installed · $privateCount allowed in Private",
                showChevron = true,
                onClick = onOpenExtensionsManager,
            )
        }

        EtchedSection(title = "Recommended", glassEnabled = glass) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "uBlock Origin",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        "Wide-spectrum content blocker",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (ublockInstalled) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(scheme.tertiaryContainer)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "Installed",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onTertiaryContainer,
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            onInstallUBlock { res ->
                                statusText = res.fold(
                                    onSuccess = { "Installed ${it.name}" },
                                    onFailure = { "Install failed: ${it.message}" },
                                )
                            }
                        },
                    ) {
                        Text("Install")
                    }
                }
            }
            statusText?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = scheme.primary)
            }
        }
    }
}

@Composable
private fun DownloadsSettingsPage(
    settings: BrowserSettings,
    downloads: List<DownloadItem>,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showFolderPicker by remember { mutableStateOf(false) }
    var showSpeedPicker by remember { mutableStateOf(false) }
    var showRetryPicker by remember { mutableStateOf(false) }
    var showPartsPicker by remember { mutableStateOf(false) }
    var showConcurrentPicker by remember { mutableStateOf(false) }

    EtchedPage(title = "Downloads", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass) {
            EtchedRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Download Location",
                summary = settings.downloadLocation,
                showChevron = true,
                onClick = { showFolderPicker = true },
            )
            EtchedSwitchRow(
                icon = SolarIcons.INFO,
                title = "Ask Each Time",
                summary = if (settings.downloadAskEachTime) "Confirm before saving" else "Save immediately",
                checked = settings.downloadAskEachTime,
                onCheckedChange = { onUpdateSettings { s ->
                    s.copy(downloadAskEachTime = it, downloadAutoStart = !it)
                } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Unmetered networks only",
                summary = if (settings.downloadUnmeteredOnly) "Wait for Wi-Fi / unmetered" else "Download on any network",
                checked = settings.downloadUnmeteredOnly,
                onCheckedChange = { onUpdateSettings { s -> s.copy(downloadUnmeteredOnly = it) } },
            )
            EtchedRow(
                icon = SolarIcons.TUNING,
                title = "Speed limit",
                summary = if (settings.downloadGlobalSpeedLimitBytesPerSec <= 0L) "No limit"
                else formatDownloadBytes(settings.downloadGlobalSpeedLimitBytesPerSec) + "/s",
                showChevron = true,
                onClick = { showSpeedPicker = true },
            )
            EtchedRow(
                icon = SolarIcons.RELOAD,
                title = "Retries",
                summary = "${settings.downloadMaxRetries} automatic retries",
                showChevron = true,
                onClick = { showRetryPicker = true },
            )
            EtchedRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Simultaneous downloads",
                summary = "${settings.maxConcurrentDownloads} at a time",
                showChevron = true,
                onClick = { showConcurrentPicker = true },
            )
            EtchedRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Parallel parts",
                summary = if (settings.downloadManualParts == 0) "Auto" else "${settings.downloadManualParts} parts",
                showChevron = true,
                onClick = { showPartsPicker = true },
            )
        }
        EtchedCard(glassEnabled = glass) {
            Text(
                text = if (downloads.isEmpty()) "No downloads recorded yet." else "${downloads.size} download(s) recorded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showFolderPicker) {
        EtchedPickerSheet(
            title = "Download Location",
            options = listOf(
                "Downloads" to "System Downloads",
                "Downloads/Etched" to "Downloads / Etched",
            ),
            selected = settings.downloadLocation,
            glassEnabled = glass,
            onSelect = { loc -> onUpdateSettings { it.copy(downloadLocation = loc) } },
            onDismiss = { showFolderPicker = false },
        )
    }

    if (showSpeedPicker) {
        EtchedPickerSheet(
            title = "Speed limit",
            options = listOf(
                0L to "No limit",
                256L * 1024 to "256 KB/s",
                1024L * 1024 to "1 MB/s",
                5L * 1024 * 1024 to "5 MB/s",
            ),
            selected = settings.downloadGlobalSpeedLimitBytesPerSec,
            glassEnabled = glass,
            onSelect = { v -> onUpdateSettings { it.copy(downloadGlobalSpeedLimitBytesPerSec = v) } },
            onDismiss = { showSpeedPicker = false },
        )
    }
    if (showRetryPicker) {
        EtchedPickerSheet(
            title = "Retries",
            options = listOf(0 to "No retries", 3 to "3 retries", 5 to "5 retries", 10 to "10 retries"),
            selected = settings.downloadMaxRetries,
            glassEnabled = glass,
            onSelect = { v -> onUpdateSettings { it.copy(downloadMaxRetries = v) } },
            onDismiss = { showRetryPicker = false },
        )
    }
    if (showConcurrentPicker) {
        EtchedPickerSheet(
            title = "Simultaneous downloads",
            options = listOf(
                1 to "1 download",
                2 to "2 downloads",
                3 to "3 downloads",
                5 to "5 downloads",
            ),
            selected = settings.maxConcurrentDownloads,
            glassEnabled = glass,
            onSelect = { v -> onUpdateSettings { it.copy(maxConcurrentDownloads = v) } },
            onDismiss = { showConcurrentPicker = false },
        )
    }
    if (showPartsPicker) {
        EtchedPickerSheet(
            title = "Parallel parts",
            options = listOf(
                0 to "Auto",
                1 to "1 part",
                2 to "2 parts",
                4 to "4 parts",
                8 to "8 parts",
                16 to "16 parts",
            ),
            selected = settings.downloadManualParts,
            glassEnabled = glass,
            onSelect = { v -> onUpdateSettings { it.copy(downloadManualParts = v) } },
            onDismiss = { showPartsPicker = false },
        )
    }
}


@Composable
private fun SiteSettingsPage(
    settings: BrowserSettings,
    state: TabRuntimeState,
    sitePermissions: List<SitePermissionRecord>,
    permissionRadarLog: List<PermissionRadarEvent>,
    onSetPermission: (String, SitePermissionType, Boolean) -> Unit,
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val host = UrlParser.displayHost(state.url).ifBlank { "Current page" }
    var cleared by remember { mutableStateOf(false) }

    EtchedPage(title = "Site settings", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass) {
            Text(
                text = host,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
            )
            Text(
                text = if (state.isSecure) "Secure HTTPS connection" else "Not secure (HTTP)",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    onClearSiteData()
                    cleared = true
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (cleared) "Site cookies & data cleared" else "Clear cookies & site data")
            }
        }

        EtchedSection(title = "Permissions for $host", glassEnabled = glass) {
            SitePermissionType.entries.forEach { permType ->
                val allowed = sitePermissions.firstOrNull {
                    it.origin == host && it.type == permType
                }?.allowed ?: false
                EtchedSwitchRow(
                    icon = SolarIcons.SHIELD,
                    title = permType.label,
                    summary = if (allowed) "Allowed for $host" else "Blocked / prompt",
                    checked = allowed,
                    onCheckedChange = { onSetPermission(host, permType, it) },
                )
            }
        }

        PermissionRadarCard(
            events = permissionRadarLog,
            glassEnabled = glass,
        )
    }
}

@Composable
private fun DataStoragePage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenLegacyClearData: () -> Unit,
    onImportBookmarks: () -> Unit = {},
    onExportBookmarks: () -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var timeRange by remember { mutableStateOf(ClearTimeRange.ALL_TIME) }
    var showTimeRangePicker by remember { mutableStateOf(false) }
    var selected by remember {
        mutableStateOf(setOf(ClearDataOption.HISTORY, ClearDataOption.CACHE))
    }
    var clearedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        BgExecutors.io.execute {
            val total = directorySizeBytes(context.cacheDir)
            cacheBytes = total
        }
    }

    EtchedPage(title = "Data & storage", glassEnabled = glass, onBack = onBack) {
        EtchedSection(title = "Storage", glassEnabled = glass) {
            Text(
                text = cacheBytes?.let { "Cache size: ${formatBytes(it)}" } ?: "Calculating cache size…",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
            )
        }

        EtchedSection(title = "Bookmarks", glassEnabled = glass, highlighted = highlightedItemId == "bookmarks_io") {
            EtchedRow(
                icon = SolarIcons.BOOKMARK,
                title = "Import bookmarks",
                summary = "From a bookmarks.html file (Firefox, Chrome, Safari)",
                showChevron = true,
                onClick = onImportBookmarks,
            )
            EtchedRow(
                icon = SolarIcons.SHARE,
                title = "Export bookmarks",
                summary = "Save as bookmarks.html",
                showChevron = true,
                onClick = onExportBookmarks,
            )
        }

        EtchedCard(glassEnabled = glass, highlighted = highlightedItemId == "clear_data") {
            EtchedRow(
                icon = SolarIcons.HISTORY,
                title = "Time Range",
                summary = timeRange.label,
                showChevron = true,
                onClick = { showTimeRangePicker = true },
            )
            ClearDataOption.entries.forEach { opt ->
                val label = when (opt) {
                    ClearDataOption.HISTORY -> "History"
                    ClearDataOption.CACHE -> "Cache"
                    ClearDataOption.COOKIES -> "Cookies"
                    ClearDataOption.SITE_DATA -> "Site Data"
                    ClearDataOption.SITE_SETTINGS -> "Site Permissions"
                }
                EtchedSwitchRow(
                    icon = SolarIcons.TRASH,
                    title = label,
                    summary = if (opt in selected) "Included" else "Excluded",
                    checked = opt in selected,
                    onCheckedChange = { checked ->
                        clearedFeedback = false
                        selected = if (checked) selected + opt else selected - opt
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                enabled = selected.isNotEmpty(),
                onClick = {
                    onClearData(selected, timeRange)
                    clearedFeedback = true
                    BgExecutors.io.execute { cacheBytes = directorySizeBytes(context.cacheDir) }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (clearedFeedback) "Cleared selected data (${timeRange.label})" else "Clear selected data")
            }
        }
    }

    if (showTimeRangePicker) {
        EtchedPickerSheet(
            title = "Time Range",
            options = ClearTimeRange.entries.map { it to it.label },
            selected = timeRange,
            glassEnabled = glass,
            onSelect = { timeRange = it },
            onDismiss = { showTimeRangePicker = false },
        )
    }
}

@Composable
private fun AdvancedSettingsPage(
    settings: BrowserSettings,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenGlassAudit: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    EtchedPage(title = "Advanced", glassEnabled = glass, onBack = onBack) {
        EtchedCard(glassEnabled = glass) {
            EtchedSwitchRow(
                icon = SolarIcons.DESKTOP,
                title = "Desktop Site by Default",
                summary = if (settings.desktopByDefault) "New tabs request desktop site" else "Mobile user-agent",
                checked = settings.desktopByDefault,
                onCheckedChange = { onUpdateSettings { s -> s.copy(desktopByDefault = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.MOON,
                title = "Force Dark Web Pages",
                summary = if (settings.forceDarkWeb) "Always prefer dark content" else "Follow app theme",
                checked = settings.forceDarkWeb,
                onCheckedChange = { onUpdateSettings { s -> s.copy(forceDarkWeb = it) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.TUNING,
                title = "Background Audio",
                summary = if (settings.backgroundAudioEnabled) "Keep media playing in background" else "Pause media when switching tabs or leaving",
                checked = settings.backgroundAudioEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(backgroundAudioEnabled = it) } },
            )
            SettingsSliderRow(
                icon = SolarIcons.TUNING,
                title = "Text Zoom",
                valueLabel = "${settings.textZoomPercent}%",
                value = settings.textZoomPercent.toFloat().coerceIn(75f, 200f),
                valueRange = 75f..200f,
                onValueChange = { z -> onUpdateSettings { s -> s.copy(textZoomPercent = (z / 5f).roundToInt() * 5) } },
            )
            EtchedSwitchRow(
                icon = SolarIcons.INFO,
                title = "Debug Info Overlay",
                summary = if (settings.showDebugOverlay) "Showing live tab/memory HUD" else "Hidden",
                checked = settings.showDebugOverlay,
                onCheckedChange = { onUpdateSettings { s -> s.copy(showDebugOverlay = it) } },
            )
        }

        EtchedCard(glassEnabled = glass) {
            EtchedRow(
                icon = SolarIcons.SUN,
                title = "Show Onboarding",
                summary = "Replay intro screens",
                showChevron = true,
                onClick = onOpenOnboarding,
            )
            EtchedRow(
                icon = SolarIcons.INFO,
                title = "Device & Engine Diagnostics",
                summary = "Open About Etched",
                showChevron = true,
                onClick = onOpenAbout,
            )
            if (settings.showDebugOverlay) {
                EtchedRow(
                    icon = SolarIcons.SUN,
                    title = "Glass Audit",
                    summary = "Preview all overlay kit surfaces",
                    showChevron = true,
                    onClick = onOpenGlassAudit,
                )
            }
        }
    }
}

private fun ThemeMode.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }
private fun TrackingProtectionLevel.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }

private fun formatArchiveHours(hours: Int): String = when {
    hours <= 0 -> "Never"
    hours < 24 -> "After ${hours}h"
    hours == 24 -> "After 1 day"
    else -> "After ${hours / 24} days"
}

private fun directorySizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var sum = 0L
    dir.walkTopDown().forEach { if (it.isFile) sum += it.length() }
    return sum
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
