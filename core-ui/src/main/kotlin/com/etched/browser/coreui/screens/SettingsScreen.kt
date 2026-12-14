// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.ThemeMode
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.SearchEngine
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
    EXTENSIONS,
    DOWNLOADS,
    SITE_SETTINGS,
    DATA_STORAGE,
    ADVANCED,
    ABOUT,
}

private data class SearchableSetting(
    val id: String,
    val title: String,
    val keywords: String,
    val destination: SettingsDestination,
    val pageLabel: String,
    val summary: (BrowserSettings, Int) -> String,
)

private val SETTINGS_INDEX = listOf(
    SearchableSetting("theme", "Theme", "dark light system appearance", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.themeMode.label() }),
    SearchableSetting("accent", "Material You & Accent", "color palette dynamic seed", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.useMaterialYou) "Dynamic" else EtchedPalette.preset(s.accentIndex).name }),
    SearchableSetting("glass", "Frosted Glass & Intensity", "haze blur transparency alpha", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> if (s.glassEnabled) "Glass ${(s.glassIntensity * 100).roundToInt()}%" else "Classic" }),
    SearchableSetting("tab_layout", "Tab Switcher Style", "stack grid layout", SettingsDestination.APPEARANCE, "Appearance", { s, _ -> s.tabLayout.label() }),
    SearchableSetting("toolbar_pos", "Toolbar Position", "bottom top pill bar", SettingsDestination.APPEARANCE, "Appearance", { _, _ -> "Bottom · Soon" }),
    SearchableSetting("etp", "Tracking Protection", "privacy blocker standard strict", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> s.trackingProtection.label() }),
    SearchableSetting("https_only", "HTTPS-Only Mode", "secure encryption ssl", SettingsDestination.PRIVACY, "Privacy & security", { s, _ -> if (s.httpsOnly) "On" else "Off" }),
    SearchableSetting("gpc", "Global Privacy Control", "gpc signal", SettingsDestination.PRIVACY, "Privacy & security", { _, _ -> "On (runtime) · Soon" }),
    SearchableSetting("archive_hours", "Archive Inactive Tabs", "idle tabs hours days", SettingsDestination.TABS, "Tabs & startup", { s, _ -> formatArchiveHours(s.archiveAfterHours) }),
    SearchableSetting("restore_launch", "Restore Tabs on Launch", "startup session lazy", SettingsDestination.TABS, "Tabs & startup", { _, _ -> "Always on · Soon" }),
    SearchableSetting("closed_size", "Closed-Tab History Size", "reopen buffer 25", SettingsDestination.TABS, "Tabs & startup", { _, _ -> "25 tabs · Soon" }),
    SearchableSetting("new_tab_behavior", "New Tab Behavior", "start page blank", SettingsDestination.TABS, "Tabs & startup", { _, _ -> "Start page · Soon" }),
    SearchableSetting("undo_window", "Undo Close Window", "snackbar timer 6s", SettingsDestination.TABS, "Tabs & startup", { _, _ -> "6s · Soon" }),
    SearchableSetting("search_engine", "Default Search Engine", "duckduckgo google brave startpage kagi ecosia", SettingsDestination.SEARCH, "Search", { s, _ -> SearchEngine.byId(s.searchEngineId).name }),
    SearchableSetting("search_suggestions", "Search Suggestions", "autocomplete omnibox", SettingsDestination.SEARCH, "Search", { _, _ -> "Off · Soon" }),
    SearchableSetting("custom_engine", "Custom Search Engine", "url template", SettingsDestination.SEARCH, "Search", { _, _ -> "Built-in only · Soon" }),
    SearchableSetting("extensions", "Installed Extensions", "ublock xpi addons", SettingsDestination.EXTENSIONS, "Extensions", { _, extCount -> "$extCount installed" }),
    SearchableSetting("downloads_loc", "Download Location", "folder storage", SettingsDestination.DOWNLOADS, "Downloads", { _, _ -> "System Downloads · Soon" }),
    SearchableSetting("site_perms", "Site Permissions", "camera microphone location notifications", SettingsDestination.SITE_SETTINGS, "Site settings", { _, _ -> "Clear site data · Per-site Soon" }),
    SearchableSetting("clear_data", "Clear Browsing Data", "cookies cache history storage", SettingsDestination.DATA_STORAGE, "Data & storage", { _, _ -> "Select categories" }),
    SearchableSetting("desktop_default", "Desktop Site by Default", "user agent", SettingsDestination.ADVANCED, "Advanced", { _, _ -> "Off · Soon" }),
    SearchableSetting("force_dark", "Force Dark Web Pages", "night shade", SettingsDestination.ADVANCED, "Advanced", { _, _ -> "Off · Soon" }),
    SearchableSetting("text_zoom", "Text Zoom", "font size accessibility", SettingsDestination.ADVANCED, "Advanced", { _, _ -> "100% · Soon" }),
    SearchableSetting("onboarding", "Show Onboarding", "welcome setup", SettingsDestination.ADVANCED, "Advanced", { _, _ -> "Replay intro" }),
    SearchableSetting("about", "About Etched", "version geckoview licenses changelog debug", SettingsDestination.ABOUT, "About", { _, _ -> "Version & diagnostics" }),
)

@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    currentState: TabRuntimeState = TabRuntimeState(tabId = "init"),
    extensionCount: Int,
    extensions: List<ExtensionInfo> = emptyList(),
    downloads: List<DownloadRecord> = emptyList(),
    archivedCount: Int = 0,
    initialPage: SettingsDestination = SettingsDestination.MAIN,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenArchive: () -> Unit = {},
    onOpenExtensions: () -> Unit,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit = {},
    onClearData: (Set<ClearDataOption>) -> Unit = {},
    onOpenClearData: () -> Unit = {},
    onOpenOnboarding: () -> Unit,
    onOpenUrl: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchField by remember { mutableStateOf(false) }
    var highlightedItemId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = page != SettingsDestination.MAIN || showSearchField) {
        if (page != SettingsDestination.MAIN) {
            page = SettingsDestination.MAIN
            highlightedItemId = null
        } else {
            showSearchField = false
            searchQuery = ""
        }
    }

    when (page) {
        SettingsDestination.MAIN -> SettingsMainPage(
            settings = settings,
            currentState = currentState,
            extensionCount = extensionCount,
            downloadsCount = downloads.size,
            searchQuery = searchQuery,
            showSearchField = showSearchField,
            onToggleSearch = {
                showSearchField = !showSearchField
                if (!showSearchField) searchQuery = ""
            },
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
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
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
        SettingsDestination.SEARCH -> SearchPage(
            settings = settings,
            highlightedItemId = highlightedItemId,
            onUpdateSettings = onUpdateSettings,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.EXTENSIONS -> ExtensionsSettingsPage(
            settings = settings,
            extensions = extensions,
            onInstallUBlock = onInstallUBlock,
            onOpenExtensionsManager = onOpenExtensions,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.DOWNLOADS -> DownloadsSettingsPage(
            settings = settings,
            downloads = downloads,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.SITE_SETTINGS -> SiteSettingsPage(
            settings = settings,
            state = currentState,
            onClearSiteData = { onClearData(setOf(ClearDataOption.COOKIES, ClearDataOption.SITE_DATA)) },
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.DATA_STORAGE -> DataStoragePage(
            settings = settings,
            highlightedItemId = highlightedItemId,
            onClearData = onClearData,
            onOpenLegacyClearData = onOpenClearData,
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ADVANCED -> AdvancedSettingsPage(
            settings = settings,
            onOpenOnboarding = onOpenOnboarding,
            onOpenAbout = { page = SettingsDestination.ABOUT },
            onBack = { page = SettingsDestination.MAIN },
        )
        SettingsDestination.ABOUT -> AboutScreen(
            glassEnabled = settings.glassEnabled,
            extensionCount = extensionCount,
            onOpenUrl = onOpenUrl,
            onBack = { page = SettingsDestination.MAIN },
        )
    }
}

@Composable
private fun SettingsMainPage(
    settings: BrowserSettings,
    currentState: TabRuntimeState,
    extensionCount: Int,
    downloadsCount: Int,
    searchQuery: String,
    showSearchField: Boolean,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNavigate: (SettingsDestination, String?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled

    val searchResults = remember(searchQuery, settings, extensionCount) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else SETTINGS_INDEX.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.keywords.contains(q, ignoreCase = true) ||
                it.pageLabel.contains(q, ignoreCase = true)
        }
    }

    SettingsPageScaffold(
        title = "Settings",
        glassEnabled = glass,
        onClose = onClose,
        onSearchClick = onToggleSearch,
    ) {
        // Hero card: live mini preview of pill + menu tiles in current theme/accent/glass
        SettingsHeroPreviewCard(settings = settings)

        // Settings search pill (always visible or expanded on search tap)
        SettingsSearchPill(
            query = searchQuery,
            expanded = showSearchField,
            glassEnabled = glass,
            onQueryChange = onSearchQueryChange,
            onClear = { onSearchQueryChange("") },
        )

        if (searchQuery.isNotBlank()) {
            SettingsGlassCard(glassEnabled = glass) {
                if (searchResults.isEmpty()) {
                    Text(
                        text = "No settings matching \"$searchQuery\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        searchResults.forEach { item ->
                            SettingsNavRow(
                                icon = SolarIcons.SEARCH,
                                title = item.title,
                                summary = "${item.pageLabel} · ${item.summary(settings, extensionCount)}",
                                onClick = { onNavigate(item.destination, item.id) },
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
            val tabsSummary = "${formatArchiveHours(settings.archiveAfterHours)} · ${settings.tabLayout.label()}"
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
                Triple(SolarIcons.EXTENSIONS, "Extensions", extSummary) to SettingsDestination.EXTENSIONS,
                Triple(SolarIcons.DOWNLOAD, "Downloads", downloadsSummary) to SettingsDestination.DOWNLOADS,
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
                                        val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(intent) }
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
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SolarIcon(SolarIcons.FIND, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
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
                    .background(pillFill)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(SolarIcons.ADD, null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(pillFill)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.25f), CircleShape)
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
                    .background(pillFill)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("2", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = scheme.primary)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillFill)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(SolarIcons.MENU_VERTICAL, null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSearchPill(
    query: String,
    @Suppress("UNUSED_PARAMETER") expanded: Boolean,
    glassEnabled: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val shape = CircleShape
    val fill = if (glassEnabled) tokens.dockFill else scheme.surfaceContainerHigh

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.24f), shape)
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

    SettingsPageScaffold(title = "Appearance", glassEnabled = glass, onBack = onBack) {
        SettingsHeroPreviewCard(settings = settings)

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "theme") {
            SettingsSectionHeader("Theme")
            Spacer(Modifier.height(10.dp))
            SettingsSegmentedChips(
                options = listOf(
                    ThemeMode.SYSTEM to "System",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark",
                ),
                selected = settings.themeMode,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
            )
        }

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "accent") {
            SettingsSwitchRow(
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
                            .etchedClickable(CircleShape, onClickLabel = preset.name) {
                                onUpdateSettings { s -> s.copy(useMaterialYou = false, accentIndex = idx) }
                            }
                            .background(Color(preset.accentArgb), CircleShape)
                            .then(
                                if (selected) Modifier.border(3.dp, scheme.onSurface, CircleShape)
                                else Modifier,
                            ),
                    )
                }
            }
        }

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "glass") {
            SettingsSwitchRow(
                icon = SolarIcons.SUN,
                title = "Frosted Glass",
                summary = if (glass) "Translucent blur & 1dp rim" else "Classic solid panels",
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

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "tab_layout") {
            SettingsSectionHeader("Tab Switcher Style")
            Spacer(Modifier.height(10.dp))
            SettingsSegmentedChips(
                options = listOf(
                    TabLayoutMode.STACK to "Stack",
                    TabLayoutMode.GRID to "Grid",
                ),
                selected = settings.tabLayout,
                onSelect = { mode -> onUpdateSettings { it.copy(tabLayout = mode) } },
            )
        }

        // PLACEHOLDER(RM-12): Top toolbar placement option
        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "toolbar_pos") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SettingsSectionHeader("Toolbar Position")
                SoonTag()
            }
            Spacer(Modifier.height(10.dp))
            SettingsSegmentedChips(
                options = listOf("bottom" to "Bottom", "top" to "Top"),
                selected = "bottom",
                enabled = false,
                onSelect = {},
            )
        }
    }
}

@Composable
private fun PrivacyPage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenDataStorage: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    SettingsPageScaffold(title = "Privacy & security", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "etp") {
            SettingsSectionHeader("Tracking Protection")
            Spacer(Modifier.height(10.dp))
            SettingsSegmentedChips(
                options = listOf(
                    TrackingProtectionLevel.OFF to "Off",
                    TrackingProtectionLevel.STANDARD to "Standard",
                    TrackingProtectionLevel.STRICT to "Strict",
                ),
                selected = settings.trackingProtection,
                onSelect = { lvl -> onUpdateSettings { it.copy(trackingProtection = lvl) } },
            )
        }

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "https_only" || highlightedItemId == "gpc") {
            SettingsSwitchRow(
                icon = SolarIcons.LOCK,
                title = "HTTPS-Only Mode",
                summary = if (settings.httpsOnly) "Upgrading connections to HTTPS" else "Allow HTTP and HTTPS",
                checked = settings.httpsOnly,
                onCheckedChange = { onUpdateSettings { s -> s.copy(httpsOnly = it) } },
            )
            // PLACEHOLDER(RM-09): Per-user Global Privacy Control toggle (runtime enables GPC unconditionally)
            SettingsSwitchRow(
                icon = SolarIcons.SHIELD,
                title = "Global Privacy Control",
                summary = "Always enabled in GeckoRuntime",
                checked = true,
                enabled = false,
                onCheckedChange = {},
            )
        }

        SettingsGlassCard(glassEnabled = glass) {
            SettingsNavRow(
                icon = SolarIcons.TRASH,
                title = "Clear Browsing Data",
                summary = "History, cache, cookies & site data",
                onClick = onOpenDataStorage,
            )
            SettingsNavRow(
                icon = SolarIcons.INFO,
                title = "Site Permissions",
                summary = "Manage per-site data & permissions",
                onClick = onOpenSiteSettings,
            )
        }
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

    SettingsPageScaffold(title = "Tabs & startup", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "archive_hours") {
            SettingsNavRow(
                icon = SolarIcons.ARCHIVE,
                title = "Archive Inactive Tabs",
                summary = formatArchiveHours(settings.archiveAfterHours),
                onClick = { showArchivePicker = true },
            )
            SettingsNavRow(
                icon = SolarIcons.TABS,
                title = "Archived Tabs",
                summary = if (archivedCount > 0) "$archivedCount archived" else "None archived yet",
                onClick = onOpenArchive,
            )
        }

        SettingsGlassCard(glassEnabled = glass) {
            // PLACEHOLDER(RM-13): Configurable restore-on-launch behavior
            SettingsSwitchRow(
                icon = SolarIcons.UNDO,
                title = "Restore Tabs on Launch",
                summary = "Lazy restore enabled by default",
                checked = true,
                enabled = false,
                onCheckedChange = {},
            )
            // PLACEHOLDER(RM-14): Configurable closed-tab history buffer size
            SettingsNavRow(
                icon = SolarIcons.HISTORY,
                title = "Closed-Tab History Size",
                summary = "25 tabs (fixed ring buffer)",
                enabled = false,
                showSoon = true,
                onClick = {},
            )
            // PLACEHOLDER(RM-15): Configurable new tab destination
            SettingsNavRow(
                icon = SolarIcons.ADD,
                title = "New Tab Behavior",
                summary = "Etched Start Page",
                enabled = false,
                showSoon = true,
                onClick = {},
            )
            // PLACEHOLDER(RM-16): Configurable Tier-1 undo snackbar duration
            SettingsNavRow(
                icon = SolarIcons.INFO,
                title = "Undo Close Window",
                summary = "6 seconds",
                enabled = false,
                showSoon = true,
                onClick = {},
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
}

@Composable
private fun SearchPage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    var showEnginePicker by remember { mutableStateOf(false) }
    val currentEngine = SearchEngine.byId(settings.searchEngineId)

    SettingsPageScaffold(title = "Search", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "search_engine") {
            SettingsNavRow(
                icon = SolarIcons.SEARCH,
                title = "Default Search Engine",
                summary = currentEngine.name,
                onClick = { showEnginePicker = true },
            )
        }

        SettingsGlassCard(glassEnabled = glass) {
            // PLACEHOLDER(RM-17): Live search suggestions toggle
            SettingsSwitchRow(
                icon = SolarIcons.FIND,
                title = "Search Suggestions",
                summary = "Local history suggestions active",
                checked = false,
                enabled = false,
                onCheckedChange = {},
            )
            // PLACEHOLDER(RM-18): Custom search engine template entry
            SettingsNavRow(
                icon = SolarIcons.GLOBE,
                title = "Custom Search Engine",
                summary = "Add {q} URL template",
                enabled = false,
                showSoon = true,
                onClick = {},
            )
        }
    }

    if (showEnginePicker) {
        SettingsGlassPickerSheet(
            title = "Default Search Engine",
            options = SearchEngine.BUILT_IN.map { it.id to it.name },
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
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onOpenExtensionsManager: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val ublockInstalled = extensions.any { it.id.contains("ublock", ignoreCase = true) }
    val privateCount = extensions.count { it.allowedInPrivate }
    var statusText by remember { mutableStateOf<String?>(null) }

    SettingsPageScaffold(title = "Extensions", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass) {
            SettingsNavRow(
                icon = SolarIcons.EXTENSIONS,
                title = "Installed Extensions",
                summary = "${extensions.size} installed · $privateCount allowed in Private",
                onClick = onOpenExtensionsManager,
            )
        }

        SettingsGlassCard(glassEnabled = glass) {
            SettingsSectionHeader("Recommended")
            Spacer(Modifier.height(10.dp))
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
            if (statusText != null) {
                Spacer(Modifier.height(8.dp))
                Text(statusText!!, style = MaterialTheme.typography.bodySmall, color = scheme.primary)
            }
        }
    }
}

@Composable
private fun DownloadsSettingsPage(
    settings: BrowserSettings,
    downloads: List<DownloadRecord>,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    SettingsPageScaffold(title = "Downloads", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass) {
            // PLACEHOLDER(RM-03): Custom download folder & Android DownloadManager handoff
            SettingsNavRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Download Location",
                summary = "System Downloads",
                enabled = false,
                showSoon = true,
                onClick = {},
            )
            // PLACEHOLDER(RM-03): Ask before downloading toggle
            SettingsSwitchRow(
                icon = SolarIcons.INFO,
                title = "Ask Each Time",
                summary = "Confirm filename & location",
                checked = false,
                enabled = false,
                onCheckedChange = {},
            )
        }
        SettingsGlassCard(glassEnabled = glass) {
            Text(
                text = if (downloads.isEmpty()) "No downloads in this session." else "${downloads.size} file(s) recorded this session.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SiteSettingsPage(
    settings: BrowserSettings,
    state: TabRuntimeState,
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    val host = UrlParser.displayHost(state.url).ifBlank { "Current page" }
    var cleared by remember { mutableStateOf(false) }

    SettingsPageScaffold(title = "Site settings", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass) {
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

        // PLACEHOLDER(RM-08): Per-site permission overrides (GeckoSession.PermissionDelegate)
        SettingsGlassCard(glassEnabled = glass) {
            SettingsSectionHeader("Permissions")
            Spacer(Modifier.height(6.dp))
            listOf("Camera", "Microphone", "Location", "Notifications").forEach { perm ->
                SettingsNavRow(
                    icon = SolarIcons.SHIELD,
                    title = perm,
                    summary = "Prompt per request",
                    enabled = false,
                    showSoon = true,
                    onClick = {},
                )
            }
        }
    }
}

@Composable
private fun DataStoragePage(
    settings: BrowserSettings,
    highlightedItemId: String?,
    onClearData: (Set<ClearDataOption>) -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenLegacyClearData: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val glass = settings.glassEnabled
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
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

    SettingsPageScaffold(title = "Data & storage", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass) {
            SettingsSectionHeader("Storage")
            Spacer(Modifier.height(8.dp))
            Text(
                text = cacheBytes?.let { "Cache size: ${formatBytes(it)}" } ?: "Calculating cache size…",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
            )
        }

        SettingsGlassCard(glassEnabled = glass, highlighted = highlightedItemId == "clear_data") {
            // PLACEHOLDER(RM-10): Time-range filtering for data deletion
            SettingsNavRow(
                icon = SolarIcons.HISTORY,
                title = "Time Range",
                summary = "All time",
                enabled = false,
                showSoon = true,
                onClick = {},
            )
            ClearDataOption.entries.forEach { opt ->
                val label = when (opt) {
                    ClearDataOption.HISTORY -> "History"
                    ClearDataOption.CACHE -> "Cache"
                    ClearDataOption.COOKIES -> "Cookies"
                    ClearDataOption.SITE_DATA -> "Site Data"
                    ClearDataOption.SITE_SETTINGS -> "Site Permissions"
                }
                SettingsSwitchRow(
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
                    onClearData(selected)
                    clearedFeedback = true
                    BgExecutors.io.execute { cacheBytes = directorySizeBytes(context.cacheDir) }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (clearedFeedback) "Cleared selected data" else "Clear selected data")
            }
        }
    }
}

@Composable
private fun AdvancedSettingsPage(
    settings: BrowserSettings,
    onOpenOnboarding: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
) {
    val glass = settings.glassEnabled
    SettingsPageScaffold(title = "Advanced", glassEnabled = glass, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glass) {
            // PLACEHOLDER(RM-19): Default desktop user-agent for new tabs
            SettingsSwitchRow(
                icon = SolarIcons.DESKTOP,
                title = "Desktop Site by Default",
                summary = "Per-tab toggle available in Command Sheet",
                checked = false,
                enabled = false,
                onCheckedChange = {},
            )
            // PLACEHOLDER(RM-20): Force dark content override (Night Shade)
            SettingsSwitchRow(
                icon = SolarIcons.MOON,
                title = "Force Dark Web Pages",
                summary = "System/theme dark preference active",
                checked = false,
                enabled = false,
                onCheckedChange = {},
            )
            // PLACEHOLDER(RM-21): Custom page text zoom level
            SettingsSliderRow(
                icon = SolarIcons.TUNING,
                title = "Text Zoom",
                valueLabel = "100%",
                value = 100f,
                valueRange = 75f..200f,
                enabled = false,
                onValueChange = {},
            )
            // PLACEHOLDER(RM-22): In-app debug metrics overlay toggle
            SettingsSwitchRow(
                icon = SolarIcons.INFO,
                title = "Debug Info Overlay",
                summary = "View diagnostics in About",
                checked = false,
                enabled = false,
                onCheckedChange = {},
            )
        }

        SettingsGlassCard(glassEnabled = glass) {
            SettingsNavRow(
                icon = SolarIcons.SUN,
                title = "Show Onboarding",
                summary = "Replay intro screens",
                onClick = onOpenOnboarding,
            )
            SettingsNavRow(
                icon = SolarIcons.INFO,
                title = "Device & Engine Diagnostics",
                summary = "Open About Etched",
                onClick = onOpenAbout,
            )
        }
    }
}

@Composable
fun AboutScreen(
    glassEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") extensionCount: Int = 0,
    @Suppress("UNUSED_PARAMETER") onOpenUrl: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    SettingsPageScaffold(title = "About Etched", glassEnabled = glassEnabled, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Text(
                text = "Etched Browser · Built on GeckoView 162",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
                text = "Full diagnostics, licenses, and changelog loading in Task 4.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun ThemeMode.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }
private fun TabLayoutMode.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }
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
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
