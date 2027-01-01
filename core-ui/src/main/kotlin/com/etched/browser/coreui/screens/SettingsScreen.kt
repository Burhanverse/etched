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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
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
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPickerSheet
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.GlassAuditScreen
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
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
    SYNC_BACKUP,
    SYNC,
    ZEN_SYNC,
    SITE_SETTINGS,
    DATA_STORAGE,
    ETCHED_SHIELD,
    SHIELD_LISTS,
    SHIELD_RULES,
    SHIELD_ALLOWLIST,
    WEBSITE_BLOCKER,
    ADVANCED,
    ABOUT,
    GLASS_AUDIT,
}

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
    blockedCategoryCounts: Map<com.etched.browser.engineapi.BlockedRequestCategory, Int> = emptyMap(),
    syncingRemoteIds: Set<String> = emptySet(),
    permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    archivedCount: Int = 0,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    initialPage: SettingsDestination = SettingsDestination.MAIN,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit = { en -> onUpdateSettings { it.copy(appLockEnabled = en) } },
    onUpdateFilterConfig: ((FilterRuleConfig) -> FilterRuleConfig) -> Unit = {},
    onToggleShieldMaster: (Boolean) -> Unit = {},
    onAddRemoteList: (url: String, name: String, onError: (String?) -> Unit) -> Unit = { _, _, _ -> },
    onToggleRemoteList: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onRefreshRemoteList: (id: String) -> Unit = {},
    onRefreshAllRemoteLists: () -> Unit = {},
    onRemoveRemoteList: (id: String) -> Unit = {},
    onTestShieldUrl: (String) -> String? = { null },
    websiteBlockerState: com.etched.browser.browser.blocker.WebsiteBlockerUiState =
        com.etched.browser.browser.blocker.WebsiteBlockerUiState(),
    onSetBlockerEnabled: (Boolean) -> Unit = {},
    onSetBlockerCategoryEnabled: (categoryId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onAddBlockerCustomSite: (String) -> Boolean = { false },
    onRemoveBlockerCustomSite: (String) -> Unit = {},
    onRefreshBlockerLists: () -> Unit = {},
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
    rememberedAppLinkCount: Int = 0,
    onClearRememberedAppLinks: () -> Unit = {},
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
    searchEssentialsCustom: List<com.etched.browser.engineapi.EssentialRecord> = emptyList(),
    searchEssentialsZen: List<com.etched.browser.browser.SearchEssentialItem> = emptyList(),
    zenSignedIn: Boolean = false,
    searchEssentialsFaviconStateFor: (String) -> com.etched.browser.browser.FaviconLoadState = { com.etched.browser.browser.FaviconLoadState.None },
    onAddSearchEssential: (String, String) -> Unit = { _, _ -> },
    onRenameSearchEssential: (String, String) -> Unit = { _, _ -> },
    onMoveSearchEssential: (String, Int) -> Unit = { _, _ -> },
    onRemoveSearchEssential: (String) -> Unit = {},
    onRemoveTranslationNeverSite: (String) -> Unit = {},
    updaterState: com.etched.browser.coreui.ShellUpdaterState = com.etched.browser.coreui.ShellUpdaterState(),
    updaterCallbacks: com.etched.browser.coreui.ShellUpdaterCallbacks = com.etched.browser.coreui.ShellUpdaterCallbacks(),
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    syncCallbacks: ShellSyncCallbacks = ShellSyncCallbacks(),
    zenSyncState: ZenSyncUiState = ZenSyncUiState(),
    zenSyncCallbacks: ShellZenSyncCallbacks = ShellZenSyncCallbacks(),
    profilesState: ShellProfilesState = ShellProfilesState(),
    profilesCallbacks: ShellProfilesCallbacks = ShellProfilesCallbacks(),
    webAppsState: ShellWebAppsState = ShellWebAppsState(),
    webAppsCallbacks: ShellWebAppsCallbacks = ShellWebAppsCallbacks(),
    onOpenUpdateSheet: () -> Unit = {},
    onClose: () -> Unit,
) {
    var backStack by remember(initialPage) { mutableStateOf(listOf(initialPage)) }
    val page = backStack.last()
    val navigateTo: (SettingsDestination) -> Unit = { dest ->
        if (backStack.lastOrNull() != dest) {
            backStack = backStack + dest
        }
    }
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val useListDetail = com.etched.browser.browser.EtchedAdaptiveLayout.shouldUseSettingsListDetail(windowInfo.widthClass)
    val navigateBack: () -> Unit = {
        if (useListDetail && backStack.size <= 2) {
            onClose()
        } else if (backStack.size > 1) {
            backStack = backStack.dropLast(1)
        } else {
            onClose()
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = if (useListDetail) backStack.size > 2 else backStack.size > 1,
    ) {
        navigateBack()
    }

    val detailPage = if (page == SettingsDestination.MAIN && useListDetail) {
        SettingsDestination.APPEARANCE
    } else {
        page
    }
    val renderDetail: @Composable (SettingsDestination) -> Unit = { target ->
    when (target) {
        SettingsDestination.MAIN -> SettingsMainPage(
            settings = settings,
            extensionCount = extensionCount,
            downloadsCount = downloads.size,
            hasPendingUpdate = updaterState.enabled && updaterState.hasPendingUpdate,
            syncState = syncState,
            zenSyncState = zenSyncState,
            profilesState = profilesState,
            webAppsCount = webAppsState.installedApps.size,
            onNavigate = navigateTo,
            onClose = onClose,
        )
        SettingsDestination.APPEARANCE -> AppearancePage(
            settings = settings,
            highlightedItemId = null,
            onUpdateSettings = onUpdateSettings,
            onBack = navigateBack,
        )
        SettingsDestination.PRIVACY -> PrivacyPage(
            settings = settings,
            filterConfig = filterConfig,
            highlightedItemId = null,
            onUpdateSettings = onUpdateSettings,
            onSetAppLockEnabled = onSetAppLockEnabled,
            onOpenEtchedShield = { navigateTo(SettingsDestination.ETCHED_SHIELD) },
            websiteBlockerState = websiteBlockerState,
            activeProfileName = profilesState.activeProfile.name,
            activeProfileId = profilesState.activeProfileId,
            onOpenDataStorage = { navigateTo(SettingsDestination.DATA_STORAGE) },
            onOpenSiteSettings = { navigateTo(SettingsDestination.SITE_SETTINGS) },
            onBack = navigateBack,
        )
        SettingsDestination.TABS -> TabsStartupPage(
            settings = settings,
            archivedCount = archivedCount,
            rememberedAppLinkCount = rememberedAppLinkCount,
            highlightedItemId = null,
            onUpdateSettings = onUpdateSettings,
            onOpenArchive = onOpenArchive,
            onClearRememberedAppLinks = onClearRememberedAppLinks,
            onBack = navigateBack,
        )
        SettingsDestination.HOMEPAGE -> HomepageSettingsPage(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onClearClosedTabs = onClearClosedTabs,
            onBack = navigateBack,
        )
        SettingsDestination.SEARCH -> SearchPage(
            settings = settings,
            highlightedItemId = null,
            searchEssentialsCustom = searchEssentialsCustom,
            searchEssentialsZen = searchEssentialsZen,
            zenSignedIn = zenSignedIn,
            searchEssentialsFaviconStateFor = searchEssentialsFaviconStateFor,
            onAddSearchEssential = onAddSearchEssential,
            onRenameSearchEssential = onRenameSearchEssential,
            onMoveSearchEssential = onMoveSearchEssential,
            onRemoveSearchEssential = onRemoveSearchEssential,
            onUpdateSettings = onUpdateSettings,
            onClearSearchHistory = onClearSearchHistory,
            onBack = navigateBack,
        )
        SettingsDestination.EXTENSIONS -> ExtensionsSettingsPage(
            settings = settings,
            extensions = extensions,
            onRefresh = onRefreshExtensions,
            onInstallUBlock = onInstallUBlock,
            onBrowseAmo = { onOpenUrl(AmoOriginPolicy.AMO_ANDROID_URL) },
            onOpenEtchedXt = { navigateTo(SettingsDestination.ETCHED_XT) },
            onOpenExtensionsManager = onOpenExtensions,
            onBack = navigateBack,
        )
        SettingsDestination.ETCHED_XT -> EtchedXtScreen(
            extensions = extensions,
            glassEnabled = settings.glassEnabled,
            onRefresh = onRefreshExtensions,
            onSetEnabled = onSetExtensionEnabled,
            onSetAllowedInPrivate = onSetExtensionPrivate,
            onOpenOptions = onOpenExtensionOptions,
            onOpenBuiltInSettings = { route ->
                if (route == "etched_shield") navigateTo(SettingsDestination.ETCHED_SHIELD)
            },
            onBack = navigateBack,
        )
        SettingsDestination.DOWNLOADS -> DownloadsSettingsPage(
            settings = settings,
            downloads = downloads,
            onUpdateSettings = onUpdateSettings,
            onBack = navigateBack,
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
            onBack = navigateBack,
        )
        SettingsDestination.SITE_SETTINGS -> SiteSettingsPage(
            settings = settings,
            state = currentState,
            sitePermissions = sitePermissions,
            permissionRadarLog = permissionRadarLog,
            onSetPermission = onSetSitePermission,
            onClearSiteData = { onClearData(setOf(ClearDataOption.COOKIES, ClearDataOption.SITE_DATA), ClearTimeRange.ALL_TIME) },
            onBack = navigateBack,
        )
        SettingsDestination.PROFILES -> ProfilesSettingsScreen(
            profilesState = profilesState,
            callbacks = profilesCallbacks,
            glassEnabled = settings.glassEnabled,
            onBack = navigateBack,
        )
        SettingsDestination.WEB_APPS -> WebAppsSettingsScreen(
            webAppsState = webAppsState,
            profilesState = profilesState,
            callbacks = webAppsCallbacks,
            glassEnabled = settings.glassEnabled,
            onBack = navigateBack,
        )
        SettingsDestination.SYNC_BACKUP -> SyncAndBackupPage(
            syncState = syncState,
            zenSyncState = zenSyncState,
            glassEnabled = settings.glassEnabled,
            onOpenZenSync = { navigateTo(SettingsDestination.ZEN_SYNC) },
            onOpenBackup = { navigateTo(SettingsDestination.SYNC) },
            onBack = navigateBack,
        )
        SettingsDestination.SYNC -> SyncSettingsScreen(
            syncState = syncState,
            callbacks = syncCallbacks,
            glassEnabled = settings.glassEnabled,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
            zenSyncSignedIn = zenSyncState.signedIn,
            onOpenZenSync = { navigateTo(SettingsDestination.ZEN_SYNC) },
            onBack = navigateBack,
        )
        SettingsDestination.ZEN_SYNC -> ZenSyncSettingsScreen(
            state = zenSyncState,
            callbacks = zenSyncCallbacks,
            glassEnabled = settings.glassEnabled,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
            onBack = navigateBack,
        )
        SettingsDestination.ETCHED_SHIELD -> EtchedShieldPage(
            settings = settings,
            config = filterConfig,
            totalBlockedCount = totalBlockedCount,
            blockedCategoryCounts = blockedCategoryCounts,
            websiteBlockerState = websiteBlockerState,
            glassEnabled = settings.glassEnabled,
            activeProfileId = profilesState.activeProfileId,
            activeProfileName = profilesState.activeProfile.name,
            ublockInstalled = com.etched.browser.engineapi.BuiltInExtensions
                .filterUserExtensions(extensions)
                .any { it.id.contains("ublock", ignoreCase = true) && it.enabled },
            onToggleMaster = onToggleShieldMaster,
            onUpdateSettings = onUpdateSettings,
            onUpdateConfig = onUpdateFilterConfig,
            onOpenLists = { navigateTo(SettingsDestination.SHIELD_LISTS) },
            onOpenCustomRules = { navigateTo(SettingsDestination.SHIELD_RULES) },
            onOpenAllowlist = { navigateTo(SettingsDestination.SHIELD_ALLOWLIST) },
            onOpenWebsiteBlocker = { navigateTo(SettingsDestination.WEBSITE_BLOCKER) },
            onBack = navigateBack,
        )
        SettingsDestination.SHIELD_LISTS -> ShieldRemoteListsPage(
            config = filterConfig,
            glassEnabled = settings.glassEnabled,
            syncingRemoteIds = syncingRemoteIds,
            onAddRemoteList = onAddRemoteList,
            onToggleRemoteList = onToggleRemoteList,
            onRefreshRemoteList = onRefreshRemoteList,
            onRefreshAllRemoteLists = onRefreshAllRemoteLists,
            onRemoveRemoteList = onRemoveRemoteList,
            onBack = navigateBack,
        )
        SettingsDestination.SHIELD_RULES -> ShieldCustomRulesPage(
            config = filterConfig,
            glassEnabled = settings.glassEnabled,
            onTestUrl = onTestShieldUrl,
            onUpdateConfig = onUpdateFilterConfig,
            onBack = navigateBack,
        )
        SettingsDestination.SHIELD_ALLOWLIST -> ShieldAllowlistPage(
            config = filterConfig,
            activeProfileId = profilesState.activeProfileId,
            activeProfileName = profilesState.activeProfile.name,
            glassEnabled = settings.glassEnabled,
            onUpdateConfig = onUpdateFilterConfig,
            onBack = navigateBack,
        )
        SettingsDestination.WEBSITE_BLOCKER -> WebsiteBlockerPage(
            state = websiteBlockerState,
            profileId = profilesState.activeProfileId,
            profileName = profilesState.activeProfile.name,
            glassEnabled = settings.glassEnabled,
            onSetEnabled = onSetBlockerEnabled,
            onSetCategoryEnabled = onSetBlockerCategoryEnabled,
            onAddCustomSite = onAddBlockerCustomSite,
            onRemoveCustomSite = onRemoveBlockerCustomSite,
            onRefreshLists = onRefreshBlockerLists,
            onBack = navigateBack,
        )
        SettingsDestination.DATA_STORAGE -> DataStoragePage(
            settings = settings,
            highlightedItemId = null,
            onClearData = onClearData,
            onOpenLegacyClearData = onOpenClearData,
            onImportBookmarks = onImportBookmarks,
            onExportBookmarks = onExportBookmarks,
            onBack = navigateBack,
        )
        SettingsDestination.ADVANCED -> AdvancedSettingsPage(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onOpenOnboarding = onOpenOnboarding,
            onOpenAbout = { navigateTo(SettingsDestination.ABOUT) },
            onOpenGlassAudit = { navigateTo(SettingsDestination.GLASS_AUDIT) },
            onBack = navigateBack,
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
            onBack = navigateBack,
        )
        SettingsDestination.GLASS_AUDIT -> GlassAuditScreen(
            settings = settings,
            onBack = navigateBack,
        )
    }
    }
    if (useListDetail) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            Box(
                modifier = Modifier
                    .width(com.etched.browser.coreui.theme.EtchedAdaptiveDimens.SettingsListPaneWidth)
                    .fillMaxHeight(),
            ) {
                SettingsMainPage(
                    settings = settings,
                    extensionCount = extensionCount,
                    downloadsCount = downloads.size,
                    hasPendingUpdate = updaterState.enabled && updaterState.hasPendingUpdate,
                    syncState = syncState,
                    zenSyncState = zenSyncState,
                    profilesState = profilesState,
                    webAppsCount = webAppsState.installedApps.size,
                    applyHorizontalCutout = false,
                    onNavigate = { dest ->
                        backStack = listOf(SettingsDestination.MAIN, dest)
                    },
                    onClose = onClose,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                renderDetail(detailPage)
            }
        }
    } else {
        renderDetail(page)
    }
}

@Composable
private fun SettingsMainPage(
    settings: BrowserSettings,
    extensionCount: Int,
    downloadsCount: Int,
    hasPendingUpdate: Boolean = false,
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    zenSyncState: ZenSyncUiState = ZenSyncUiState(),
    profilesState: ShellProfilesState = ShellProfilesState(),
    webAppsCount: Int = 0,
    applyHorizontalCutout: Boolean = true,
    onNavigate: (SettingsDestination) -> Unit,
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

    val appearanceSummary = buildString {
        append(if (glass) "Glass" else "Classic")
        append(" · ")
        append(settings.themeMode.label())
    }
    val homepageSummary = listOfNotNull(
        if (settings.homepageShortcutsEnabled) "Shortcuts" else null,
        if (settings.homepageRecentClosedEnabled) "Recently closed" else null,
    ).joinToString(" · ").ifBlank { "Sections hidden" }
    val profilesSummary = if (profilesState.profiles.size > 1) "${profilesState.profiles.size} profiles" else "Default"
    val tabsSummary = "${formatArchiveHours(settings.archiveAfterHours)} · ${settings.tabLayout.label}"
    val searchSummary = settings.resolveSearchEngine(isPrivate = false).name
    val translationSummary = com.etched.browser.engineapi.TranslationProvider.fromId(settings.translationDefaultProvider).displayName
    val downloadsSummary = if (downloadsCount > 0) "$downloadsCount in session" else "System Downloads"
    val webAppsSummary = if (webAppsCount == 1) "1 installed" else "$webAppsCount installed"
    val privacySummary = "${settings.trackingProtection.label()} · HTTPS-Only ${if (settings.httpsOnly) "on" else "off"}"
    val extSummary = "$extensionCount installed"

    EtchedPage(
        title = "Settings",
        glassEnabled = glass,
        applyHorizontalCutout = applyHorizontalCutout,
        onClose = onClose,
    ) {
        SettingsCategoryLabel("Personalize")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.TUNING,
                title = "Appearance",
                summary = appearanceSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.APPEARANCE) },
            )
            SettingsGroupRow(
                icon = SolarIcons.PROFILE_HOME,
                title = "Homepage",
                summary = homepageSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.HOMEPAGE) },
            )
            SettingsGroupRow(
                icon = SolarIcons.PROFILES,
                title = "Profiles",
                summary = profilesSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.PROFILES) },
            )
        }

        SettingsCategoryLabel("Browsing")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.TABS,
                title = "Tabs & startup",
                summary = tabsSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.TABS) },
            )
            SettingsGroupRow(
                icon = SolarIcons.SEARCH,
                title = "Search",
                summary = searchSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.SEARCH) },
            )
            SettingsGroupRow(
                icon = SolarIcons.GLOBE,
                title = "Translation",
                summary = translationSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.TRANSLATION) },
            )
            SettingsGroupRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Downloads",
                summary = downloadsSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.DOWNLOADS) },
            )
            SettingsGroupRow(
                icon = SolarIcons.LAYOUT_GRID,
                title = "Web apps",
                summary = webAppsSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.WEB_APPS) },
            )
            SettingsGroupRow(
                icon = SolarIcons.EXTENSIONS,
                title = "Extensions",
                summary = extSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.EXTENSIONS) },
            )
            SettingsGroupRow(
                icon = SolarIcons.SHIELD,
                title = "Privacy & security",
                summary = privacySummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.PRIVACY) },
            )
        }

        SettingsCategoryLabel("System")
        SettingsGroupedCard(glassEnabled = glass) {
            val zenShort = when {
                zenSyncState.signedIn && zenSyncState.writesPausedAfterRestore -> "Mozilla paused"
                zenSyncState.signedIn -> "Mozilla signed in"
                else -> null
            }
            val folderOn = syncState.backendState(com.etched.browser.browser.sync.SyncBackendKind.FOLDER).enabled
            val webDavOn = syncState.backendState(com.etched.browser.browser.sync.SyncBackendKind.WEBDAV).enabled
            val backupShort = when {
                folderOn && webDavOn -> "Local & WebDAV"
                folderOn -> "Local folder"
                webDavOn -> "WebDAV"
                else -> null
            }
            val syncBackupSummary = listOfNotNull(zenShort, backupShort)
                .joinToString(" · ")
                .ifBlank { "Mozilla sync & backups" }
            SettingsGroupRow(
                icon = SolarIcons.RELOAD,
                title = "Sync & backup",
                summary = syncBackupSummary,
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.SYNC_BACKUP) },
            )
            SettingsGroupRow(
                icon = SolarIcons.PHONE,
                title = "Default browser",
                summary = "System default apps",
                showChevron = true,
                onClick = { openDefaultApps() },
            )
            SettingsGroupRow(
                icon = SolarIcons.DESKTOP,
                title = "Advanced",
                summary = "Zoom & developer",
                showChevron = true,
                onClick = { onNavigate(SettingsDestination.ADVANCED) },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = EtchedUiTokens.ControlHeight)
                    .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                    .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = "About Etched") {
                        onNavigate(SettingsDestination.ABOUT)
                    }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_etched_logo),
                    contentDescription = null,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(scheme.primary),
                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "About Etched",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Version, licenses & diagnostics",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasPendingUpdate) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(scheme.primary),
                    )
                }
                SolarIcon(
                    icon = SolarIcons.CHEVRON_RIGHT,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                )
            }
        }
    }
}

@Composable
private fun AppearancePage(
    settings: BrowserSettings,
    @Suppress("UNUSED_PARAMETER") highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val immersiveHelper = when (settings.immersiveScrolling) {
        ImmersiveScrollingMode.OFF -> "Toolbar stays visible while scrolling."
        ImmersiveScrollingMode.PILL_ONLY -> "Hides the address pill as you scroll down."
        ImmersiveScrollingMode.PILL_AND_BARS -> "Hides the pill and system bars while scrolling."
    }

    EtchedPage(title = "Appearance", glassEnabled = glass, onBack = onBack) {
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
        val themeColumns = if (config.fontScale >= 1.2f || windowInfo.widthDp < 380) 2 else 4

        SettingsCategoryLabel("Theme & colors")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsPreviewTiles(
                title = "Theme",
                columns = themeColumns,
                options = listOf(
                    PreviewTileOption(ThemeMode.SYSTEM, "System") { _, _ -> ThemePreviewGraphic(ThemeMode.SYSTEM) },
                    PreviewTileOption(ThemeMode.LIGHT, "Light") { _, _ -> ThemePreviewGraphic(ThemeMode.LIGHT) },
                    PreviewTileOption(ThemeMode.DARK, "Dark") { _, _ -> ThemePreviewGraphic(ThemeMode.DARK) },
                    PreviewTileOption(ThemeMode.BLACK, "Black") { _, _ -> ThemePreviewGraphic(ThemeMode.BLACK) },
                ),
                selected = settings.themeMode,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Material You",
                summary = if (settings.useMaterialYou) "Using system wallpaper colors" else "Using ${EtchedPalette.preset(settings.accentIndex).name} seed",
                checked = settings.useMaterialYou,
                onCheckedChange = { onUpdateSettings { s -> s.copy(useMaterialYou = it) } },
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = EtchedUiTokens.ControlHeight),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtchedPalette.PRESETS.forEachIndexed { idx, preset ->
                    val selected = !settings.useMaterialYou && settings.accentIndex == idx
                    Box(
                        modifier = Modifier
                            .size(EtchedUiTokens.ControlHeight)
                            .clip(CircleShape)
                            .etchedClickable(CircleShape, onClickLabel = preset.name) {
                                onUpdateSettings { s -> s.copy(useMaterialYou = false, accentIndex = idx) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(EtchedUiTokens.PillInnerBadgeSize)
                                .background(Color(preset.accentArgb), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                SolarIcon(
                                    icon = SolarIcons.CHECK,
                                    contentDescription = "Selected",
                                    tint = scheme.surface,
                                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                                )
                            }
                        }
                    }
                }
            }
            SettingsGroupSwitchRow(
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
            SettingsGroupSwitchRow(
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

        SettingsCategoryLabel("Glass")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.SUN,
                title = "Frosted Glass",
                summary = if (glass) "Translucent blur & soft shadow" else "Classic solid panels",
                checked = glass,
                onCheckedChange = { onUpdateSettings { s -> s.copy(glassEnabled = it) } },
            )
        }

        SettingsCategoryLabel("Layout")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsPreviewTiles(
                title = "Tab Switcher Style",
                columns = 2,
                options = TabLayoutMode.entries.map { mode ->
                    PreviewTileOption(mode, mode.label) { _, fg ->
                        TabSwitcherPreviewGraphic(mode, fg)
                    }
                },
                selected = settings.tabLayout,
                onSelect = { mode -> onUpdateSettings { it.copy(tabLayout = mode, tabLayoutExplicit = true) } },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsPreviewTiles(
                title = "Toolbar Position",
                columns = 2,
                options = listOf(
                    PreviewTileOption(ToolbarPosition.BOTTOM, "Bottom") { _, fg ->
                        ToolbarPositionPreviewGraphic(ToolbarPosition.BOTTOM, fg)
                    },
                    PreviewTileOption(ToolbarPosition.TOP, "Top") { _, fg ->
                        ToolbarPositionPreviewGraphic(ToolbarPosition.TOP, fg)
                    },
                ),
                selected = settings.toolbarPosition,
                onSelect = { pos -> onUpdateSettings { it.copy(toolbarPosition = pos) } },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsPreviewTiles(
                title = "Bottom Bar Style",
                columns = 3,
                options = com.etched.browser.browser.BottomBarStyle.entries.map { style ->
                    PreviewTileOption(style, style.label) { _, fg ->
                        BottomBarStylePreviewGraphic(style, fg)
                    }
                },
                selected = settings.bottomBarStyle,
                onSelect = { style -> onUpdateSettings { it.copy(bottomBarStyle = style) } },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Auto docks the bar edge-to-edge only on pages with their own bottom bar (like YouTube).",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsExpandingPill(
                title = "Immersive Scrolling",
                options = ImmersiveScrollingMode.entries.map { it to it.label },
                selected = settings.immersiveScrolling,
                helperText = immersiveHelper,
                onSelect = { mode -> onUpdateSettings { it.copy(immersiveScrolling = mode) } },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "Edge-to-Edge Websites",
                summary = "Off (default): pages start below the status bar and cutout. On: sites may draw under the status bar and receive real safe-area insets. Per-site override lives in the site panel.",
                checked = settings.edgeToEdgeWebsites,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(edgeToEdgeWebsites = enabled) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.MENU,
                title = "Page Extends Under Pill",
                summary = "Off (default): bottom viewport follows the pill (reserves pill space when visible, expands to screen bottom when hidden). On: pages always use full height behind the pill.",
                checked = settings.pageExtendsUnderPill,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(pageExtendsUnderPill = enabled) } },
            )
        }
    }
}

internal fun shouldWarnCookiePolicy(
    current: CookieBlockingPolicy,
    target: CookieBlockingPolicy,
): Boolean = target == CookieBlockingPolicy.BLOCK_ALL && current != CookieBlockingPolicy.BLOCK_ALL

@Composable
private fun SyncAndBackupPage(
    syncState: com.etched.browser.browser.sync.SyncUiState,
    zenSyncState: ZenSyncUiState,
    glassEnabled: Boolean,
    onOpenZenSync: () -> Unit,
    onOpenBackup: () -> Unit,
    onBack: () -> Unit,
) {
    val zenSummary = when {
        zenSyncState.signedIn && zenSyncState.writesPausedAfterRestore -> "Signed in · Writes paused"
        zenSyncState.signedIn -> "Signed in"
        else -> "Off"
    }
    val folderOn = syncState.backendState(com.etched.browser.browser.sync.SyncBackendKind.FOLDER).enabled
    val webDavOn = syncState.backendState(com.etched.browser.browser.sync.SyncBackendKind.WEBDAV).enabled
    val backupSummary = when {
        folderOn && webDavOn -> "Local & WebDAV"
        folderOn -> "Local folder"
        webDavOn -> "WebDAV"
        else -> "Local & WebDAV"
    }

    SettingsPageScaffold(
        title = "Sync & backup",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupRow(
                icon = SolarIcons.RELOAD,
                title = "Mozilla sync",
                summary = zenSummary,
                showChevron = true,
                onClick = onOpenZenSync,
            )
            SettingsGroupRow(
                icon = SolarIcons.LOCK,
                title = "Backup & restore",
                summary = backupSummary,
                showChevron = true,
                onClick = onOpenBackup,
            )
        }
    }
}

@Composable
private fun PrivacyPage(
    settings: BrowserSettings,
    filterConfig: FilterRuleConfig,
    @Suppress("UNUSED_PARAMETER") highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit = { en -> onUpdateSettings { it.copy(appLockEnabled = en) } },
    onOpenEtchedShield: () -> Unit,
    websiteBlockerState: com.etched.browser.browser.blocker.WebsiteBlockerUiState =
        com.etched.browser.browser.blocker.WebsiteBlockerUiState(),
    activeProfileName: String = "Default",
    activeProfileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    onOpenDataStorage: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showCookiePicker by remember { mutableStateOf(false) }
    var pendingBlockAllCookiesConfirm by remember { mutableStateOf(false) }
    var showDohProviderPicker by remember { mutableStateOf(false) }
    var showAppLockTimeoutPicker by remember { mutableStateOf(false) }
    var showClipboardTimeoutPicker by remember { mutableStateOf(false) }
    var customDohDraft by remember(settings.dohCustomUrl) { mutableStateOf(settings.dohCustomUrl) }
    val shieldSummary = remember(filterConfig, settings.linkCleaningEnabled, settings.popupBlockingEnabled, websiteBlockerState, activeProfileId) {
        val status = filterConfig.shieldStatus(
            linkCleaningEnabled = settings.linkCleaningEnabled,
            popupBlockingEnabled = settings.popupBlockingEnabled,
        )
        val blockerOn = websiteBlockerState.config.forProfile(activeProfileId).enabled
        val parts = buildList {
            if (filterConfig.easyListEnabled || filterConfig.easyPrivacyEnabled) add("Ads & trackers")
            if (filterConfig.cookieBannerMode != com.etched.browser.engineapi.CookieBannerMode.OFF) add("Cookies")
            if (settings.popupBlockingEnabled) add("Popups")
            if (settings.linkCleaningEnabled) add("Links")
            if (blockerOn) add("Blocker on")
        }
        if (parts.isEmpty()) status.label else "${status.label} · ${parts.joinToString(" · ")}"
    }
    val etpHelper = when (settings.trackingProtection) {
        TrackingProtectionLevel.OFF -> "No tracker blocking applied."
        TrackingProtectionLevel.STANDARD -> "Blocks common trackers."
        TrackingProtectionLevel.STRICT -> "Strongest protection; may break some sites."
    }
    val dohHelper = when (settings.dohMode) {
        DohMode.OFF -> "Uses your network's DNS."
        DohMode.AUTOMATIC -> "Encrypts DNS with fallback to your network."
        DohMode.STRICT -> "Always uses encrypted DNS without fallback."
    }

    EtchedPage(title = "Privacy & security", glassEnabled = glass, onBack = onBack) {
        SettingsCategoryLabel("Protection")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsExpandingPill(
                title = "Tracking protection",
                options = listOf(
                    TrackingProtectionLevel.OFF to "Off",
                    TrackingProtectionLevel.STANDARD to "Standard",
                    TrackingProtectionLevel.STRICT to "Strict",
                ),
                selected = settings.trackingProtection,
                helperText = etpHelper,
                onSelect = { lvl -> onUpdateSettings { it.copy(trackingProtection = lvl) } },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.SHIELD,
                title = "Third-party cookies",
                summary = settings.cookieBlockingPolicy.label,
                showChevron = true,
                onClick = { showCookiePicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.SHIELD,
                title = "Etched Shield",
                summary = shieldSummary,
                showChevron = true,
                onClick = onOpenEtchedShield,
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Global Privacy Control",
                summary = "Ask sites not to sell or share data",
                checked = settings.gpcEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(gpcEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Fingerprinting protection",
                summary = "Limit browser fingerprinting signals",
                checked = settings.fingerprintingProtectionEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(fingerprintingProtectionEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "WebRTC leak protection",
                summary = "Restrict local IP discovery in calls and streams",
                checked = settings.webrtcProtectionEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(webrtcProtectionEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Site isolation (Fission)",
                summary = "Isolate sites in separate processes · Restart to apply",
                checked = settings.fissionEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(fissionEnabled = it) } },
            )
        }

        SettingsCategoryLabel("Connection")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsExpandingPill(
                title = "DNS over HTTPS",
                options = DohMode.entries.map { it to it.label },
                selected = settings.dohMode,
                helperText = dohHelper,
                onSelect = { mode -> onUpdateSettings { it.copy(dohMode = mode) } },
            )
            if (settings.dohMode != DohMode.OFF) {
                Spacer(Modifier.height(6.dp))
                SettingsGroupRow(
                    icon = SolarIcons.GLOBE,
                    title = "Resolver provider",
                    summary = settings.dohProvider.label,
                    showChevron = true,
                    onClick = { showDohProviderPicker = true },
                )
                if (settings.dohProvider == DohProvider.CUSTOM) {
                    val isValid = DohProvider.isValidCustomUrl(customDohDraft)
                    Spacer(Modifier.height(6.dp))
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
                    EtchedActionPill(
                        label = "Save Custom Resolver",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        style = EtchedPillStyle.PRIMARY,
                        enabled = isValid,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (isValid) {
                                onUpdateSettings { it.copy(dohCustomUrl = customDohDraft.trim()) }
                            }
                        },
                    )
                }
            }
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "HTTPS-Only mode",
                summary = if (settings.httpsOnly) "Upgrading connections to HTTPS" else "Warn before insecure sites",
                checked = settings.httpsOnly,
                onCheckedChange = { onUpdateSettings { s -> s.copy(httpsOnly = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "Strict certificates",
                summary = "Disallow bypassing TLS certificate errors",
                checked = settings.strictCertificatesEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(strictCertificatesEnabled = it) } },
            )
        }

        SettingsCategoryLabel("Device privacy")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "App lock",
                summary = "Require biometrics or screen lock to open Etched",
                checked = settings.appLockEnabled,
                onCheckedChange = onSetAppLockEnabled,
            )
            if (settings.appLockEnabled) {
                SettingsGroupRow(
                    icon = SolarIcons.HISTORY,
                    title = "Lock timeout",
                    summary = com.etched.browser.browser.DevicePrivacyPolicy.formatDurationLabel(settings.appLockTimeoutSeconds),
                    showChevron = true,
                    onClick = { showAppLockTimeoutPicker = true },
                )
            }
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Block screenshots",
                summary = "Hide app content from screenshots and Recents",
                checked = settings.screenshotBlockingEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(screenshotBlockingEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LOCK,
                title = "Incognito keyboard",
                summary = "Ask keyboards not to learn typed text",
                checked = settings.incognitoKeyboardEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(incognitoKeyboardEnabled = it) } },
            )
            SettingsGroupRow(
                icon = SolarIcons.HISTORY,
                title = "Clipboard auto-clear",
                summary = com.etched.browser.browser.DevicePrivacyPolicy.formatClipboardLabel(settings.clipboardAutoClearSeconds),
                showChevron = true,
                onClick = { showClipboardTimeoutPicker = true },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.TRASH,
                title = "Clear data on exit",
                summary = "Wipe selected data when closing or leaving Etched",
                checked = settings.clearOnExitEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(clearOnExitEnabled = it) } },
            )
            if (settings.clearOnExitEnabled) {
                SettingsGroupSwitchRow(
                    icon = SolarIcons.HISTORY,
                    title = "Exit: history & closed tabs",
                    summary = "Clear browsing history across profiles",
                    checked = settings.clearOnExitHistory,
                    onCheckedChange = { onUpdateSettings { s -> s.copy(clearOnExitHistory = it) } },
                )
                SettingsGroupSwitchRow(
                    icon = SolarIcons.SHIELD,
                    title = "Exit: cookies & site data",
                    summary = "Sign out and clear stored site data",
                    checked = settings.clearOnExitCookies,
                    onCheckedChange = { onUpdateSettings { s -> s.copy(clearOnExitCookies = it) } },
                )
                SettingsGroupSwitchRow(
                    icon = SolarIcons.TRASH,
                    title = "Exit: cache",
                    summary = "Remove cached pages and images",
                    checked = settings.clearOnExitCache,
                    onCheckedChange = { onUpdateSettings { s -> s.copy(clearOnExitCache = it) } },
                )
                SettingsGroupSwitchRow(
                    icon = SolarIcons.TRASH,
                    title = "Exit: open tabs",
                    summary = "Discard saved tabs on next launch",
                    checked = settings.clearOnExitTabs,
                    onCheckedChange = { onUpdateSettings { s -> s.copy(clearOnExitTabs = it) } },
                )
            }
        }

        SettingsCategoryLabel("Data & permissions")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.TRASH,
                title = "Clear browsing data",
                summary = "History, cache, cookies & site data",
                showChevron = true,
                onClick = onOpenDataStorage,
            )
            SettingsGroupRow(
                icon = SolarIcons.INFO,
                title = "Site permissions",
                summary = "Per-site data & permission log",
                showChevron = true,
                onClick = onOpenSiteSettings,
            )
        }
    }

    if (showCookiePicker) {
        EtchedPickerSheet(
            title = "Third-party cookies",
            options = CookieBlockingPolicy.entries.map { it to it.label },
            selected = settings.cookieBlockingPolicy,
            glassEnabled = glass,
            onSelect = { policy ->
                if (shouldWarnCookiePolicy(settings.cookieBlockingPolicy, policy)) {
                    pendingBlockAllCookiesConfirm = true
                } else {
                    onUpdateSettings { it.copy(cookieBlockingPolicy = policy) }
                }
            },
            onDismiss = { showCookiePicker = false },
        )
    }

    if (pendingBlockAllCookiesConfirm) {
        com.etched.browser.coreui.overlays.EtchedDialog(
            title = "Block all cookies?",
            message = "Blocking all cookies will sign you out and stop website sign-ins from working.",
            confirmLabel = "Block all",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                pendingBlockAllCookiesConfirm = false
                onUpdateSettings { it.copy(cookieBlockingPolicy = CookieBlockingPolicy.BLOCK_ALL) }
            },
            onDismiss = { pendingBlockAllCookiesConfirm = false },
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

    if (showAppLockTimeoutPicker) {
        EtchedPickerSheet(
            title = "App lock timeout",
            options = com.etched.browser.browser.DevicePrivacyPolicy.APP_LOCK_TIMEOUT_OPTIONS.map {
                it to com.etched.browser.browser.DevicePrivacyPolicy.formatDurationLabel(it)
            },
            selected = settings.appLockTimeoutSeconds,
            glassEnabled = glass,
            onSelect = { sec -> onUpdateSettings { it.copy(appLockTimeoutSeconds = sec) } },
            onDismiss = { showAppLockTimeoutPicker = false },
        )
    }

    if (showClipboardTimeoutPicker) {
        EtchedPickerSheet(
            title = "Clipboard auto-clear",
            options = com.etched.browser.browser.DevicePrivacyPolicy.CLIPBOARD_CLEAR_OPTIONS.map {
                it to com.etched.browser.browser.DevicePrivacyPolicy.formatClipboardLabel(it)
            },
            selected = settings.clipboardAutoClearSeconds,
            glassEnabled = glass,
            onSelect = { sec -> onUpdateSettings { it.copy(clipboardAutoClearSeconds = sec) } },
            onDismiss = { showClipboardTimeoutPicker = false },
        )
    }
}

@Composable
private fun TabsStartupPage(
    settings: BrowserSettings,
    archivedCount: Int,
    rememberedAppLinkCount: Int,
    @Suppress("UNUSED_PARAMETER") highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenArchive: () -> Unit,
    onClearRememberedAppLinks: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showArchivePicker by remember { mutableStateOf(false) }
    var showClosedLimitPicker by remember { mutableStateOf(false) }
    var showUndoWindowPicker by remember { mutableStateOf(false) }
    var showAppLinksPicker by remember { mutableStateOf(false) }
    val newTabHelper = if (settings.newTabBehavior == NewTabBehavior.START_PAGE) {
        "Opens your shortcuts and recently closed tabs."
    } else {
        "Opens an empty page."
    }

    EtchedPage(title = "Tabs & startup", glassEnabled = glass, onBack = onBack) {
        SettingsCategoryLabel("Tabs")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.ARCHIVE,
                title = "Archive Inactive Tabs",
                summary = formatArchiveHours(settings.archiveAfterHours),
                showChevron = true,
                onClick = { showArchivePicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.TABS,
                title = "Archived Tabs",
                summary = if (archivedCount > 0) "$archivedCount archived" else "None archived yet",
                showChevron = true,
                onClick = onOpenArchive,
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.UNDO,
                title = "Restore Tabs on Launch",
                summary = if (settings.restoreTabsOnLaunch) "Lazy restore previous session" else "Start with a fresh tab",
                checked = settings.restoreTabsOnLaunch,
                onCheckedChange = { onUpdateSettings { s -> s.copy(restoreTabsOnLaunch = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LAYOUT_GRID,
                title = "Show tab strip on tablets",
                summary = if (settings.tabletTabStripEnabled) "Glass tab bar on wide windows (840dp+)" else "Hidden; use tab switcher",
                checked = settings.tabletTabStripEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(tabletTabStripEnabled = it) } },
            )
            SettingsGroupRow(
                icon = SolarIcons.HISTORY,
                title = "Closed-Tab History Size",
                summary = "${settings.closedTabHistoryLimit} tabs",
                showChevron = true,
                onClick = { showClosedLimitPicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.INFO,
                title = "Undo Close Window",
                summary = "${settings.undoCloseWindowSeconds} seconds",
                showChevron = true,
                onClick = { showUndoWindowPicker = true },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsExpandingPill(
                title = "New Tab Behavior",
                options = listOf(
                    NewTabBehavior.START_PAGE to "Start page",
                    NewTabBehavior.BLANK to "Blank",
                ),
                selected = settings.newTabBehavior,
                helperText = newTabHelper,
                onSelect = { b -> onUpdateSettings { it.copy(newTabBehavior = b) } },
            )
        }

        val drawerConfig = remember(
            settings.panelsDrawerOrder,
            settings.panelsDrawerHidden,
            settings.panelsDrawerLastPage,
        ) {
            com.etched.browser.browser.PanelsDrawerConfig.decode(
                settings.panelsDrawerOrder,
                settings.panelsDrawerHidden,
                settings.panelsDrawerLastPage,
            )
        }
        SettingsCategoryLabel("Panels drawer")
        SettingsGroupedCard(glassEnabled = glass) {
            drawerConfig.order.forEachIndexed { idx, page ->
                val isVisible = drawerConfig.isVisible(page)
                val canHide = drawerConfig.canHide(page)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = page.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    com.etched.browser.coreui.components.EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                        contentDescription = "Move ${page.label} up",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        enabled = idx > 0,
                        modifier = Modifier.graphicsLayer { rotationZ = 180f },
                        onClick = {
                            val next = drawerConfig.move(page, -1)
                            onUpdateSettings {
                                it.copy(
                                    panelsDrawerOrder = next.encodeOrder(),
                                    panelsDrawerLastPage = next.lastPage.id,
                                )
                            }
                        },
                    )
                    com.etched.browser.coreui.components.EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                        contentDescription = "Move ${page.label} down",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        enabled = idx < drawerConfig.order.lastIndex,
                        onClick = {
                            val next = drawerConfig.move(page, 1)
                            onUpdateSettings {
                                it.copy(
                                    panelsDrawerOrder = next.encodeOrder(),
                                    panelsDrawerLastPage = next.lastPage.id,
                                )
                            }
                        },
                    )
                    androidx.compose.material3.Switch(
                        checked = isVisible,
                        enabled = !isVisible || canHide,
                        onCheckedChange = { checked ->
                            val next = drawerConfig.setVisible(page, checked)
                            onUpdateSettings {
                                it.copy(
                                    panelsDrawerHidden = next.encodeHidden(),
                                    panelsDrawerLastPage = next.lastPage.id,
                                )
                            }
                        },
                    )
                }
            }
        }

        SettingsCategoryLabel("Navigation")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.BACK,
                title = "Exit on back at homepage",
                summary = "Off: back at the last tab sends Etched to the background. On: press back again to exit.",
                checked = settings.exitOnBackAtHomepage,
                onCheckedChange = { v -> onUpdateSettings { it.copy(exitOnBackAtHomepage = v) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.RELOAD,
                title = "Pull to Refresh",
                summary = "Swipe down from the top of a page to reload",
                checked = settings.pullToRefreshEnabled,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(pullToRefreshEnabled = enabled) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.GLOBE,
                title = "External link preview",
                summary = "Open links from other apps in a temporary private view. Sites appear signed out.",
                checked = settings.externalLinkPreviewEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(externalLinkPreviewEnabled = it) } },
            )
            SettingsGroupRow(
                icon = SolarIcons.SHARE,
                title = "Open links in apps",
                summary = settings.appLinksMode.label,
                showChevron = true,
                onClick = { showAppLinksPicker = true },
            )
            if (rememberedAppLinkCount > 0) {
                SettingsGroupRow(
                    icon = SolarIcons.TRASH,
                    title = "Clear remembered app choices",
                    summary = "$rememberedAppLinkCount site(s) remembered",
                    destructive = true,
                    onClick = onClearRememberedAppLinks,
                )
            }
        }
    }

    if (showAppLinksPicker) {
        SettingsGlassPickerSheet(
            title = "Open links in apps",
            options = com.etched.browser.engineapi.AppLinksMode.entries.map { it to it.label },
            selected = settings.appLinksMode,
            glassEnabled = glass,
            onSelect = { mode -> onUpdateSettings { it.copy(appLinksMode = mode) } },
            onDismiss = { showAppLinksPicker = false },
        )
    }

    if (showArchivePicker) {
        SettingsGlassPickerSheet(
            title = "Archive Inactive Tabs",
            options = listOf(
                1 to "After 1 hour",
                12 to "After 12 hours",
                24 to "After 1 day",
                168 to "After 7 days",
                720 to "After 30 days",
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

/**
 * Shared Homepage customization content used by both [HomepageSettingsPage] and
 * the bottom-bar customize sheet so both surfaces stay identical.
 */
@Composable
internal fun HomepageSettingsContent(
    settings: BrowserSettings,
    glassEnabled: Boolean,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearClosedTabs: () -> Unit,
) {
    SettingsGroupedCard(glassEnabled = glassEnabled) {
        SettingsGroupSwitchRow(
            title = "Shortcuts",
            summary = "Show your saved sites",
            checked = settings.homepageShortcutsEnabled,
            onCheckedChange = { onUpdateSettings { s -> s.copy(homepageShortcutsEnabled = it) } },
        )
        SettingsGroupSwitchRow(
            title = "Recently closed",
            summary = "Restore closed tabs",
            checked = settings.homepageRecentClosedEnabled,
            onCheckedChange = { onUpdateSettings { s -> s.copy(homepageRecentClosedEnabled = it) } },
        )
        SettingsGroupSwitchRow(
            title = "Fill with most visited",
            summary = "Add frequent sites to empty slots",
            checked = settings.homepageFillMostVisited,
            onCheckedChange = { onUpdateSettings { s -> s.copy(homepageFillMostVisited = it) } },
        )
    }

    SettingsGroupedCard(glassEnabled = glassEnabled) {
        SettingsPreviewTiles(
            title = "Shortcut rows",
            enabled = settings.homepageShortcutsEnabled,
            options = listOf(
                PreviewTileOption(1, "1 row") { _, fg -> ShortcutRowsPreviewGraphic(1, fg) },
                PreviewTileOption(2, "2 rows") { _, fg -> ShortcutRowsPreviewGraphic(2, fg) },
                PreviewTileOption(3, "3 rows") { _, fg -> ShortcutRowsPreviewGraphic(3, fg) },
            ),
            selected = settings.homepageShortcutsRows,
            onSelect = { rows -> onUpdateSettings { it.copy(homepageShortcutsRows = rows) } },
        )
        Spacer(Modifier.height(14.dp))
        SettingsPreviewTiles(
            title = "Section order",
            columns = 2,
            options = listOf(
                PreviewTileOption(true, "Shortcuts first") { _, fg -> SectionOrderPreviewGraphic(true, fg) },
                PreviewTileOption(false, "Closed tabs first") { _, fg -> SectionOrderPreviewGraphic(false, fg) },
            ),
            selected = settings.homepageShortcutsFirst,
            onSelect = { first -> onUpdateSettings { it.copy(homepageShortcutsFirst = first) } },
        )
        Spacer(Modifier.height(14.dp))
        SettingsExpandingPill(
            title = "Closed tabs to show",
            enabled = settings.homepageRecentClosedEnabled,
            options = listOf(3 to "3", 5 to "5", 8 to "8"),
            selected = settings.homepageRecentClosedCount,
            onSelect = { count -> onUpdateSettings { it.copy(homepageRecentClosedCount = count) } },
        )
    }

    SettingsGroupedCard(glassEnabled = glassEnabled) {
        SettingsGroupRow(
            icon = SolarIcons.OUTLINE_TRASH,
            title = "Clear recently closed",
            summary = "Removes all closed-tab entries",
            destructive = true,
            onClick = onClearClosedTabs,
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
    EtchedPage(title = "Homepage", glassEnabled = settings.glassEnabled, onBack = onBack) {
        HomepageSettingsContent(
            settings = settings,
            glassEnabled = settings.glassEnabled,
            onUpdateSettings = onUpdateSettings,
            onClearClosedTabs = onClearClosedTabs,
        )
    }
}

@Composable
private fun SearchPage(
    settings: BrowserSettings,
    @Suppress("UNUSED_PARAMETER") highlightedItemId: String?,
    searchEssentialsCustom: List<com.etched.browser.engineapi.EssentialRecord> = emptyList(),
    searchEssentialsZen: List<com.etched.browser.browser.SearchEssentialItem> = emptyList(),
    zenSignedIn: Boolean = false,
    searchEssentialsFaviconStateFor: (String) -> com.etched.browser.browser.FaviconLoadState = { com.etched.browser.browser.FaviconLoadState.None },
    onAddSearchEssential: (String, String) -> Unit = { _, _ -> },
    onRenameSearchEssential: (String, String) -> Unit = { _, _ -> },
    onMoveSearchEssential: (String, Int) -> Unit = { _, _ -> },
    onRemoveSearchEssential: (String) -> Unit = {},
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearSearchHistory: () -> Unit = {},
    rememberedAppLinkCount: Int = 0,
    onClearRememberedAppLinks: () -> Unit = {},
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showEnginePicker by remember { mutableStateOf(false) }
    var showImageSearchConsent by remember { mutableStateOf(false) }
    var showImageEnginePicker by remember { mutableStateOf(false) }
    var showPrivateEnginePicker by remember { mutableStateOf(false) }
    var showCustomEngineEditor by remember { mutableStateOf(false) }
    var customName by remember(settings.customSearchName) { mutableStateOf(settings.customSearchName) }
    var customTemplate by remember(settings.customSearchUrlTemplate) { mutableStateOf(settings.customSearchUrlTemplate) }
    var customSuggestTemplate by remember(settings.customSuggestUrlTemplate) {
        mutableStateOf(settings.customSuggestUrlTemplate)
    }
    val currentEngine = settings.resolveSearchEngine(isPrivate = false)
    val privateEngineSummary = if (settings.privateSearchEngineId.isBlank()) {
        "Same as normal tabs"
    } else {
        settings.resolveSearchEngine(isPrivate = true).name
    }

    EtchedPage(title = "Search", glassEnabled = glass, onBack = onBack) {
        SettingsCategoryLabel("Engine")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.SEARCH,
                title = "Default Search Engine",
                summary = currentEngine.name,
                showChevron = true,
                onClick = { showEnginePicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.PRIVATE,
                title = "Private tab search engine",
                summary = privateEngineSummary,
                showChevron = true,
                onClick = { showPrivateEnginePicker = true },
            )
            SettingsGroupRow(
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

        val customEssentialItems = remember(searchEssentialsCustom) {
            searchEssentialsCustom.map { com.etched.browser.browser.SearchEssentialItem.ofCustom(it) }
        }
        val storedEssSource = com.etched.browser.browser.SearchEssentialsSource.fromStorage(settings.searchEssentialsSource)
        val activeEssSource = com.etched.browser.browser.SearchEssentialsRules.effectiveSource(storedEssSource, zenSignedIn)
        val previewEssItems = remember(activeEssSource, customEssentialItems, searchEssentialsZen) {
            com.etched.browser.browser.SearchEssentialsRules.previewItems(activeEssSource, customEssentialItems, searchEssentialsZen)
        }
        var showAddEssentialDialog by remember { mutableStateOf(false) }
        var essentialRefusedMsg by remember { mutableStateOf<String?>(null) }
        var renamingEssentialItem by remember { mutableStateOf<com.etched.browser.browser.SearchEssentialItem?>(null) }

        SettingsCategoryLabel("Search essentials")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.TABS,
                title = "Show in search",
                summary = "Display quick essential tiles above the search bar before typing (hidden in private tabs)",
                checked = settings.searchEssentialsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(searchEssentialsEnabled = it) } },
            )
            if (settings.searchEssentialsEnabled) {
                SettingsExpandingPill(
                    title = "Essentials source",
                    options = listOf(
                        "custom" to "Custom",
                        "zen" to "Synced",
                    ),
                    selected = activeEssSource.storageValue,
                    helperText = if (!zenSignedIn && storedEssSource == com.etched.browser.browser.SearchEssentialsSource.ZEN) {
                        "Signed out — showing your custom essentials until you sign back in."
                    } else if (activeEssSource == com.etched.browser.browser.SearchEssentialsSource.ZEN) {
                        "Showing synced essentials from Mozilla sync (read-only here)."
                    } else {
                        "Long-press a tile to rename, reorder, or remove it."
                    },
                    onSelect = { choice ->
                        if (choice == "zen" && !zenSignedIn) return@SettingsExpandingPill
                        onUpdateSettings { s -> s.copy(searchEssentialsSource = choice) }
                    },
                )
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val editable = activeEssSource == com.etched.browser.browser.SearchEssentialsSource.CUSTOM
                    val canAdd = editable && customEssentialItems.size < com.etched.browser.browser.SearchEssentialsRules.CUSTOM_LIMIT
                    if (!editable && previewEssItems.isEmpty()) {
                        Text(
                            text = "No synced essentials found yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        com.etched.browser.coreui.components.SearchEssentialsGrid(
                            essentials = previewEssItems,
                            faviconStateFor = searchEssentialsFaviconStateFor,
                            showsAddTile = canAdd,
                            onAdd = { showAddEssentialDialog = true },
                            onRename = if (editable) ({ item -> renamingEssentialItem = item }) else null,
                            onMove = if (editable) {
                                { item, offset -> item.customId?.let { id -> onMoveSearchEssential(id, offset) } }
                            } else {
                                null
                            },
                            onRemove = if (editable) {
                                { item -> item.customId?.let { id -> onRemoveSearchEssential(id) } }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        if (showAddEssentialDialog) {
            var addressDraft by remember { mutableStateOf("") }
            var nameDraft by remember { mutableStateOf("") }
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "Add essential",
                confirmLabel = "Add",
                dismissLabel = "Cancel",
                confirmEnabled = addressDraft.isNotBlank(),
                onConfirm = {
                    val normalized = com.etched.browser.browser.SearchEssentialsRules.normalizeTypedUrl(addressDraft)
                    showAddEssentialDialog = false
                    when {
                        normalized == null -> essentialRefusedMsg = "Enter a valid http or https website address."
                        com.etched.browser.browser.SearchEssentialsRules.containsUrl(customEssentialItems, normalized) ->
                            essentialRefusedMsg = "That site is already in your essentials."
                        else -> onAddSearchEssential(normalized, nameDraft.trim())
                    }
                },
                onDismiss = { showAddEssentialDialog = false },
            ) {
                EtchedTonalField(
                    value = addressDraft,
                    onValueChange = { addressDraft = it },
                    placeholder = "example.com",
                )
                Spacer(Modifier.height(8.dp))
                EtchedTonalField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Name (optional)",
                )
            }
        }
        essentialRefusedMsg?.let { msg ->
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "Could not add essential",
                message = msg,
                confirmLabel = "OK",
                dismissLabel = null,
                onConfirm = { essentialRefusedMsg = null },
                onDismiss = { essentialRefusedMsg = null },
            )
        }
        renamingEssentialItem?.let { item ->
            var draft by remember(item.id) { mutableStateOf(item.title) }
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "Rename essential",
                confirmLabel = "Save",
                dismissLabel = "Cancel",
                onConfirm = {
                    item.customId?.let { id -> onRenameSearchEssential(id, draft) }
                    renamingEssentialItem = null
                },
                onDismiss = { renamingEssentialItem = null },
            ) {
                EtchedTonalField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = "Name",
                )
            }
        }

        SettingsCategoryLabel("Suggestions")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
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
            SettingsGroupSwitchRow(
                icon = SolarIcons.HISTORY,
                title = "History Suggestions",
                summary = if (settings.historySuggestionsEnabled) "Visited pages in the address bar" else "History hidden",
                checked = settings.historySuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(historySuggestionsEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.BOOKMARK,
                title = "Bookmark Suggestions",
                summary = if (settings.bookmarkSuggestionsEnabled) "Bookmarks in the address bar" else "Bookmarks hidden",
                checked = settings.bookmarkSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(bookmarkSuggestionsEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.TABS,
                title = "Open Tab Suggestions",
                summary = if (settings.openTabSuggestionsEnabled) "Switch to a matching open tab" else "Open tabs hidden",
                checked = settings.openTabSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(openTabSuggestionsEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.LINEAR_FORWARD,
                title = "Inline URL Autocomplete",
                summary = if (settings.inlineAutocompleteEnabled) "Completes frequent hosts as you type" else "No inline completion",
                checked = settings.inlineAutocompleteEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(inlineAutocompleteEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.PRIVATE,
                title = "Suggestions in Private Tabs",
                summary = if (settings.privateTabRemoteSuggestionsEnabled) "Remote suggestions allowed in private tabs" else "No remote requests in private tabs",
                checked = settings.privateTabRemoteSuggestionsEnabled,
                onCheckedChange = { onUpdateSettings { s -> s.copy(privateTabRemoteSuggestionsEnabled = it) } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SEARCH,
                title = "Reverse image search",
                summary = "Search images from the long-press menu",
                checked = settings.reverseImageSearchEnabled,
                onCheckedChange = { enabled ->
                    if (enabled && !settings.reverseImageSearchConsentGiven) {
                        showImageSearchConsent = true
                    } else {
                        onUpdateSettings { s -> s.copy(reverseImageSearchEnabled = enabled) }
                    }
                },
            )
            if (settings.reverseImageSearchEnabled) {
                SettingsGroupRow(
                    icon = SolarIcons.GLOBE,
                    title = "Image search engine",
                    summary = com.etched.browser.browser.ReverseImageSearchEngine
                        .fromId(settings.reverseImageSearchEngine).label,
                    showChevron = true,
                    onClick = { showImageEnginePicker = true },
                )
            }
        }

        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.TRASH,
                title = "Clear Search History",
                summary = "Removes search-result pages from history",
                destructive = true,
                onClick = onClearSearchHistory,
            )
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

    if (showPrivateEnginePicker) {
        val base = listOf("" to "Same as normal tabs") + SearchEngine.BUILT_IN.map { it.id to it.name }
        val all = if (settings.customSearchUrlTemplate.contains("{q}")) {
            base + ("custom" to settings.customSearchName.ifBlank { "Custom" })
        } else {
            base
        }
        EtchedPickerSheet(
            title = "Private tab search engine",
            options = all,
            selected = settings.privateSearchEngineId,
            glassEnabled = glass,
            onSelect = { id -> onUpdateSettings { it.copy(privateSearchEngineId = id) } },
            onDismiss = { showPrivateEnginePicker = false },
        )
    }

    if (showImageSearchConsent) {
        com.etched.browser.coreui.overlays.EtchedDialog(
            title = "Enable reverse image search?",
            message = "When you use Search image from the long-press menu, the image's web address is sent to a third-party service (Google Lens or Bing).",
            icon = SolarIcons.SEARCH,
            confirmLabel = "Enable",
            dismissLabel = "Cancel",
            onConfirm = {
                showImageSearchConsent = false
                onUpdateSettings {
                    it.copy(
                        reverseImageSearchEnabled = true,
                        reverseImageSearchConsentGiven = true,
                    )
                }
            },
            onDismiss = { showImageSearchConsent = false },
        )
    }

    if (showImageEnginePicker) {
        EtchedPickerSheet(
            title = "Image Search Engine",
            options = com.etched.browser.browser.ReverseImageSearchEngine.entries.map { it.id to it.label },
            selected = settings.reverseImageSearchEngine,
            glassEnabled = glass,
            onSelect = { id -> onUpdateSettings { it.copy(reverseImageSearchEngine = id) } },
            onDismiss = { showImageEnginePicker = false },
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
        SettingsCategoryLabel("Manage")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.GLOBE,
                title = "Browse add-ons",
                summary = "addons.mozilla.org · Tap Add to install",
                showChevron = true,
                onClick = onBrowseAmo,
            )
            SettingsGroupRow(
                icon = SolarIcons.SHIELD,
                title = "Etched XT",
                summary = "$activeBuiltInCount active · Built-in extensions",
                showChevron = true,
                onClick = onOpenEtchedXt,
            )
            SettingsGroupRow(
                icon = SolarIcons.EXTENSIONS,
                title = "Installed Extensions",
                summary = "${userExtensions.size} installed · $privateCount allowed in Private",
                showChevron = true,
                onClick = onOpenExtensionsManager,
            )
        }

        SettingsCategoryLabel("Recommended")
        SettingsGroupedCard(glassEnabled = glass) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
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
                Spacer(Modifier.height(6.dp))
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
        SettingsCategoryLabel("Saving")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Download Location",
                summary = settings.downloadLocation,
                showChevron = true,
                onClick = { showFolderPicker = true },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.INFO,
                title = "Ask Each Time",
                summary = if (settings.downloadAskEachTime) "Confirm before saving" else "Save immediately",
                checked = settings.downloadAskEachTime,
                onCheckedChange = { onUpdateSettings { s ->
                    s.copy(downloadAskEachTime = it, downloadAutoStart = !it)
                } },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Unmetered networks only",
                summary = if (settings.downloadUnmeteredOnly) "Wait for Wi-Fi / unmetered" else "Download on any network",
                checked = settings.downloadUnmeteredOnly,
                onCheckedChange = { onUpdateSettings { s -> s.copy(downloadUnmeteredOnly = it) } },
            )
        }

        SettingsCategoryLabel("Transfers")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.TUNING,
                title = "Speed limit",
                summary = if (settings.downloadGlobalSpeedLimitBytesPerSec <= 0L) "No limit"
                else formatDownloadBytes(settings.downloadGlobalSpeedLimitBytesPerSec) + "/s",
                showChevron = true,
                onClick = { showSpeedPicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.RELOAD,
                title = "Retries",
                summary = "${settings.downloadMaxRetries} automatic retries",
                showChevron = true,
                onClick = { showRetryPicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Simultaneous downloads",
                summary = "${settings.maxConcurrentDownloads} at a time",
                showChevron = true,
                onClick = { showConcurrentPicker = true },
            )
            SettingsGroupRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Parallel parts",
                summary = if (settings.downloadManualParts == 0) "Auto" else "${settings.downloadManualParts} parts",
                showChevron = true,
                onClick = { showPartsPicker = true },
            )
        }

        SettingsGroupedCard(glassEnabled = glass) {
            Text(
                text = if (downloads.isEmpty()) "No downloads recorded yet." else "${downloads.size} download(s) recorded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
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
        SettingsGroupedCard(glassEnabled = glass) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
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
            }
            Spacer(Modifier.height(10.dp))
            EtchedActionPill(
                label = if (cleared) "Site cookies & data cleared" else "Clear cookies & site data",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.DESTRUCTIVE,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onClearSiteData()
                    cleared = true
                },
            )
        }

        SettingsCategoryLabel("Permissions for $host")
        SettingsGroupedCard(glassEnabled = glass) {
            SitePermissionType.entries.forEach { permType ->
                val allowed = sitePermissions.firstOrNull {
                    it.origin == host && it.type == permType
                }?.allowed ?: false
                SettingsGroupSwitchRow(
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
internal fun DataStoragePage(
    settings: BrowserSettings,
    @Suppress("UNUSED_PARAMETER") highlightedItemId: String? = null,
    onClearData: (Set<ClearDataOption>, ClearTimeRange) -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenLegacyClearData: () -> Unit = {},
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
        SettingsCategoryLabel("Storage")
        SettingsGroupedCard(glassEnabled = glass) {
            Text(
                text = cacheBytes?.let { "Cache size: ${formatBytes(it)}" } ?: "Calculating cache size…",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }

        SettingsCategoryLabel("Bookmarks")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
                icon = SolarIcons.BOOKMARK,
                title = "Import bookmarks",
                summary = "From a standard bookmarks.html file",
                showChevron = true,
                onClick = onImportBookmarks,
            )
            SettingsGroupRow(
                icon = SolarIcons.SHARE,
                title = "Export bookmarks",
                summary = "Save as bookmarks.html",
                showChevron = true,
                onClick = onExportBookmarks,
            )
        }

        SettingsCategoryLabel("Clear browsing data")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupRow(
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
                SettingsGroupSwitchRow(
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
            EtchedActionPill(
                label = if (clearedFeedback) "Cleared selected data (${timeRange.label})" else "Clear selected data",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.DESTRUCTIVE,
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onClearData(selected, timeRange)
                    clearedFeedback = true
                    BgExecutors.io.execute { cacheBytes = directorySizeBytes(context.cacheDir) }
                },
            )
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
    val context = LocalContext.current
    val smallestWidthDp = context.resources?.configuration?.smallestScreenWidthDp ?: 0
    val effectiveDesktopDefault = settings.effectiveDesktopByDefault(smallestWidthDp)
    EtchedPage(title = "Advanced", glassEnabled = glass, onBack = onBack) {
        SettingsCategoryLabel("Display & media")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.DESKTOP,
                title = "Desktop Site by Default",
                summary = when {
                    effectiveDesktopDefault && !settings.desktopByDefaultUserSet -> "Default on large screens (desktop site)"
                    effectiveDesktopDefault -> "New tabs request desktop site"
                    else -> "Mobile user-agent"
                },
                checked = effectiveDesktopDefault,
                onCheckedChange = {
                    onUpdateSettings { s ->
                        s.copy(desktopByDefault = it, desktopByDefaultUserSet = true)
                    }
                },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.MOON,
                title = "Force Dark Web Pages",
                summary = if (settings.forceDarkWeb) "Always prefer dark content" else "Follow app theme",
                checked = settings.forceDarkWeb,
                onCheckedChange = { onUpdateSettings { s -> s.copy(forceDarkWeb = it) } },
            )
            SettingsGroupSwitchRow(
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
        }

        SettingsCategoryLabel("Diagnostics")
        SettingsGroupedCard(glassEnabled = glass) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.INFO,
                title = "Debug Info Overlay",
                summary = if (settings.showDebugOverlay) "Showing live tab/memory HUD" else "Hidden",
                checked = settings.showDebugOverlay,
                onCheckedChange = { onUpdateSettings { s -> s.copy(showDebugOverlay = it) } },
            )
            SettingsGroupRow(
                icon = SolarIcons.SUN,
                title = "Show Onboarding",
                summary = "Replay intro screens",
                showChevron = true,
                onClick = onOpenOnboarding,
            )
            SettingsGroupRow(
                icon = SolarIcons.INFO,
                title = "Device & Engine Diagnostics",
                summary = "Open About Etched",
                showChevron = true,
                onClick = onOpenAbout,
            )
            if (settings.showDebugOverlay) {
                SettingsGroupRow(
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

@Composable
private fun WebsiteBlockerPage(
    state: com.etched.browser.browser.blocker.WebsiteBlockerUiState,
    profileId: String,
    profileName: String,
    glassEnabled: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onSetCategoryEnabled: (categoryId: String, enabled: Boolean) -> Unit,
    onAddCustomSite: (String) -> Boolean,
    onRemoveCustomSite: (String) -> Unit,
    onRefreshLists: () -> Unit,
    onBack: () -> Unit,
) {
    val profileCfg = state.config.forProfile(profileId)
    var siteDraft by remember { mutableStateOf("") }
    var siteError by remember { mutableStateOf<String?>(null) }

    EtchedPage(title = "Website blocker", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsCategoryLabel("Profile: $profileName")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Enable website blocker",
                summary = if (state.nativeReady) {
                    "Blocks matching sites for $profileName"
                } else {
                    "Custom site rules active (native lists unavailable)"
                },
                checked = profileCfg.enabled,
                onCheckedChange = onSetEnabled,
            )
            if (profileCfg.enabled && profileCfg.enabledCategories.isNotEmpty() && state.nativeReady) {
                Spacer(Modifier.height(8.dp))
                EtchedActionPill(
                    label = if (state.updatingCategoryIds.isNotEmpty()) "Updating lists..." else "Update enabled lists",
                    tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                    style = EtchedPillStyle.SECONDARY,
                    enabled = state.updatingCategoryIds.isEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRefreshLists,
                )
            }
        }

        SettingsCategoryLabel("Category lists")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            com.etched.browser.browser.blocker.WebsiteBlockerCategoryId.entries.forEach { cat ->
                val meta = state.config.categoryMeta[cat.id]
                val isUpdating = cat.id in state.updatingCategoryIds
                val checked = cat.id in profileCfg.enabledCategories
                val status = when {
                    isUpdating -> "Downloading over HTTPS..."
                    meta?.lastError != null && meta.isDownloaded ->
                        "${meta.domainCount} domains · Update failed (keeping previous)"
                    meta?.lastError != null -> "Update failed: ${meta.lastError}"
                    meta?.isDownloaded == true -> "${meta.domainCount} domains"
                    checked -> "Will download when enabled"
                    else -> cat.summary
                }
                SettingsGroupSwitchRow(
                    icon = SolarIcons.GLOBE,
                    title = cat.label,
                    summary = status,
                    checked = checked,
                    onCheckedChange = { en -> onSetCategoryEnabled(cat.id, en) },
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Lists provided by HaGeZi DNS Blocklists (GPL-3.0). Lists download only when enabled, over HTTPS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCategoryLabel("Custom blocked sites")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            EtchedTonalField(
                value = siteDraft,
                onValueChange = {
                    siteDraft = it
                    siteError = null
                },
                placeholder = "example.com",
                leadingIcon = SolarIcons.GLOBE,
            )
            if (siteError != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = siteError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            EtchedActionPill(
                label = "Add site",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                enabled = siteDraft.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val ok = onAddCustomSite(siteDraft)
                    if (ok) {
                        siteDraft = ""
                        siteError = null
                    } else {
                        siteError = "Enter a valid domain like example.com"
                    }
                },
            )
            if (profileCfg.customBlockedSites.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                profileCfg.customBlockedSites.forEach { site ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = site,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        com.etched.browser.coreui.components.EtchedRoundButton(
                            icon = SolarIcons.TRASH,
                            contentDescription = "Remove $site",
                            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                            onClick = { onRemoveCustomSite(site) },
                        )
                    }
                }
            }
        }
    }
}
