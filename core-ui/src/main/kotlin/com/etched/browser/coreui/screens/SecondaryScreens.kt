// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedBadgeRole
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.segmentPositionFor
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.GlassSurface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.rememberHazeState

/**
 * One site per host: pinned first (pin order), then bookmarks, then most recent history.
 * Hosts the user removed are skipped unless pinned.
 */
internal fun startPageShortcuts(
    bookmarks: List<BookmarkRecord>,
    history: List<HistoryRecord>,
    max: Int = 8,
    pinned: List<String> = emptyList(),
    hiddenHosts: Set<String> = emptySet(),
): List<Pair<String, String>> =
    (pinned + (bookmarks.map { it.url } + history.map { it.url })
        .filter { UrlParser.displayHost(it) !in hiddenHosts })
        .filter { it.startsWith("http") }
        .distinctBy { UrlParser.displayHost(it) }
        .take(max)
        .map { it to UrlParser.displayHost(it) }

@Composable
fun StartPage(
    glassEnabled: Boolean = true,
    isPrivate: Boolean = false,
    searchEngineName: String = "",
    bookmarks: List<BookmarkRecord> = emptyList(),
    history: List<HistoryRecord> = emptyList(),
    closedTabs: List<ClosedTabRecord> = emptyList(),
    pinnedShortcuts: List<String> = emptyList(),
    hiddenShortcutHosts: Set<String> = emptySet(),
    faviconFor: (String) -> android.graphics.Bitmap? = { null },
    onTogglePinShortcut: (String) -> Unit = {},
    onRemoveShortcut: (String) -> Unit = {},
    onRestoreShortcuts: () -> Unit = {},
    onOpenOmnibox: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenUrl: (String) -> Unit = {},
    onReopenClosed: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val hazeState = rememberHazeState()
    val shortcuts = remember(bookmarks, history, pinnedShortcuts, hiddenShortcutHosts) {
        startPageShortcuts(bookmarks, history, pinned = pinnedShortcuts, hiddenHosts = hiddenShortcutHosts)
    }
    val recentClosed = remember(closedTabs) {
        closedTabs.filter { !it.record.isPrivate && it.record.url != "about:blank" }.take(3)
    }
    val greeting = remember {
        when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    var shortcutMenuTarget by remember { mutableStateOf<String?>(null) }

    EtchedAmbientBackdrop(hazeState = hazeState, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                // Leave room for the floating pill bar.
                .padding(top = 56.dp, bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = RoundedCornerShape(28.dp),
                blurRadius = 38.dp,
                elevated = true,
                modifier = Modifier.size(84.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (isPrivate) {
                        SolarIcon(
                            SolarIcons.PRIVATE,
                            "Private tab",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.ic_etched_logo),
                            contentDescription = "Etched",
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (isPrivate) "Private tab" else greeting,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (isPrivate) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "History, cookies and tabs from this tab are not saved.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(22.dp))

            // Search field (opens the omnibox overlay).
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 34.dp,
                elevated = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .etchedClickable(CircleShape, onClick = onOpenOmnibox),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        SolarIcons.SEARCH,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (searchEngineName.isBlank()) "Search or enter URL"
                        else "Search $searchEngineName or enter URL",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!isPrivate && shortcuts.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { EtchedSectionLabel("Shortcuts") }
                    if (hiddenShortcutHosts.isNotEmpty()) {
                        androidx.compose.material3.TextButton(onClick = onRestoreShortcuts) {
                            Text("Restore removed", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                shortcuts.chunked(4).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (url, host) ->
                            StartShortcut(
                                host = host,
                                icon = faviconFor(url),
                                pinned = url in pinnedShortcuts,
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                onClick = { onOpenUrl(url) },
                                onOpenMenu = { shortcutMenuTarget = url },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            if (!isPrivate && recentClosed.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth()) { EtchedSectionLabel("Recently closed") }
                Spacer(Modifier.height(8.dp))
                EtchedFrostedSection {
                    recentClosed.forEachIndexed { i, closed ->
                        EtchedNavRow(
                            SolarIcons.UNDO,
                            EtchedBadgeRole.PRIMARY,
                            closed.record.title.ifBlank { UrlParser.displayHost(closed.record.url) },
                            UrlParser.displayHost(closed.record.url),
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            position = segmentPositionFor(i, recentClosed.size),
                        ) { onReopenClosed(closed.record.id) }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 32.dp,
                modifier = Modifier.etchedClickable(CircleShape, onClick = onOpenExtensions),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        SolarIcons.EXTENSIONS,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Extensions & uBlock Origin",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        val activeTarget = shortcutMenuTarget
        if (activeTarget != null) {
            val isPinned = activeTarget in pinnedShortcuts
            EtchedAnchoredMenu(
                expanded = true,
                items = listOf(
                    EtchedMenuOption(
                        id = "pin",
                        label = if (isPinned) "Unpin" else "Pin to front",
                        icon = SolarIcons.OUTLINE_PIN,
                        onClick = { onTogglePinShortcut(activeTarget) },
                    ),
                    EtchedMenuOption(
                        id = "remove",
                        label = "Remove",
                        icon = SolarIcons.OUTLINE_TRASH,
                        isDestructive = true,
                        onClick = { onRemoveShortcut(activeTarget) },
                    ),
                ),
                alignment = Alignment.Center,
                onDismiss = { shortcutMenuTarget = null },
            )
        }
    }
}

/** Site icon if loaded, otherwise the host's first letter. */
@Composable
internal fun SiteIcon(host: String, icon: android.graphics.Bitmap?, size: androidx.compose.ui.unit.Dp) {
    if (icon != null && !icon.isRecycled) {
        Image(
            bitmap = icon.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4)),
        )
    } else {
        Text(
            host.firstOrNull()?.uppercase() ?: "?",
            style = if (size >= 28.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StartShortcut(
    host: String,
    icon: android.graphics.Bitmap?,
    pinned: Boolean,
    hazeState: dev.chrisbanes.haze.HazeState,
    glassEnabled: Boolean,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClickLabel = "Open $host",
                onLongClickLabel = "Shortcut options",
                onLongClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onOpenMenu()
                },
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = RoundedCornerShape(18.dp),
                blurRadius = 28.dp,
                modifier = Modifier.size(56.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SiteIcon(host, icon, 32.dp)
                }
            }
            if (pinned) {
                SolarIcon(
                    SolarIcons.OUTLINE_PIN,
                    "Pinned",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).size(14.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            host.substringBeforeLast('.').substringAfterLast('.').ifBlank { host },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
fun SitePanelSheet(
    state: TabRuntimeState,
    sitePermissions: List<SitePermissionRecord> = emptyList(),
    blockedEvents: List<BlockedRequestEvent> = emptyList(),
    permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    customRules: List<String> = emptyList(),
    isAllowlisted: Boolean = false,
    glassEnabled: Boolean = true,
    onSetPermission: (String, SitePermissionType, Boolean) -> Unit = { _, _, _ -> },
    onToggleAllowlist: (String) -> Unit = {},
    onBlockHostRule: (String) -> Unit = {},
    onAllowHostRule: (String) -> Unit = {},
    onOpenEtchedShield: () -> Unit = {},
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    val host = UrlParser.displayHost(state.url).ifBlank { "Current page" }
    var section by remember(state.url) { mutableStateOf("shield") }
    EtchedPage(
        title = "Etched Shield",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        EtchedSegmented(
            options = listOf("shield" to "Shield", "permissions" to "Permissions"),
            selected = section,
            onSelect = { section = it },
        )

        if (section == "shield") {
            EtchedShieldCard(
                host = host,
                isSecure = state.isSecure,
                events = blockedEvents,
                customRules = customRules,
                isAllowlisted = isAllowlisted,
                glassEnabled = glassEnabled,
                onToggleAllowlist = { onToggleAllowlist(host) },
                onBlockHostRule = onBlockHostRule,
                onAllowHostRule = onAllowHostRule,
                onOpenEtchedShield = onOpenEtchedShield,
            )

            EtchedCard(glassEnabled = glassEnabled, onClick = onClearSiteData, onClickLabel = "Clear Site Data") {
                Text(
                    text = if (state.isSecure) "Connection is secure (HTTPS)" else "Connection is not secure",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Clear Site Data",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            EtchedSection(title = "Permissions for $host", glassEnabled = glassEnabled) {
                SitePermissionType.entries.forEach { permType ->
                    val allowed = sitePermissions.firstOrNull {
                        it.origin == host && it.type == permType
                    }?.allowed ?: false
                    EtchedSwitchRow(
                        icon = SolarIcons.SHIELD,
                        title = permType.label,
                        summary = if (allowed) "Allowed" else "Blocked",
                        checked = allowed,
                        onCheckedChange = { onSetPermission(host, permType, it) },
                    )
                }
            }

            PermissionRadarCard(
                events = permissionRadarLog.filter { it.origin == host || host == "Current page" },
                glassEnabled = glassEnabled,
            )
        }
    }
}

@Composable
fun ClearDataScreen(
    glassEnabled: Boolean = true,
    onClear: (Set<ClearDataOption>) -> Unit,
    onBack: () -> Unit,
) {
    var selected by remember {
        mutableStateOf(setOf(ClearDataOption.HISTORY, ClearDataOption.CACHE))
    }
    val scheme = MaterialTheme.colorScheme

    EtchedPage(
        title = "Clear Browsing Data",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        EtchedSection(title = "Clear", glassEnabled = glassEnabled) {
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
                        selected = if (checked) selected + opt else selected - opt
                    },
                )
            }
        }
        Button(
            enabled = selected.isNotEmpty(),
            onClick = { onClear(selected) },
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.errorContainer,
                contentColor = scheme.onErrorContainer,
            ),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Clear Data")
        }
    }
}

@Composable
fun OnboardingScreen(
    glassEnabled: Boolean = true,
    onInstallUBlock: ((Result<com.etched.browser.engineapi.ExtensionInfo>) -> Unit) -> Unit,
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var uBlockStatus by remember { mutableStateOf("Tap") }

    EtchedPage(
        title = "Welcome",
        glassEnabled = glassEnabled,
        onBack = if (step > 0) ({ step-- }) else null,
    ) {
        when (step) {
            0 -> {
                EtchedCard(glassEnabled = glassEnabled) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_etched_logo),
                            contentDescription = "Etched",
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(72.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Meet your new\nfavorite browser",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Fast, frosted-glass Android browsing on GeckoView with extensions.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            1 -> {
                EtchedSection(title = "Built for privacy & extensions", glassEnabled = glassEnabled) {
                    EtchedRow(
                        icon = SolarIcons.SHIELD,
                        title = "Tracking Protection Active",
                        summary = "Standard blocking enabled by default",
                    )
                    EtchedRow(
                        icon = SolarIcons.EXTENSIONS,
                        title = "Install uBlock Origin",
                        summary = "Wide-spectrum content blocker",
                        valueText = uBlockStatus,
                        showChevron = true,
                        onClick = {
                            if (uBlockStatus == "Tap" || uBlockStatus == "Retry") {
                                uBlockStatus = "Installing…"
                                onInstallUBlock { res ->
                                    uBlockStatus = if (res.isSuccess) "Installed" else "Retry"
                                }
                            }
                        },
                    )
                }
            }
            else -> {
                EtchedSection(title = "You're all set!", glassEnabled = glassEnabled) {
                    EtchedRow(icon = SolarIcons.ADD, title = "Tap + for a new tab")
                    EtchedRow(icon = SolarIcons.TABS, title = "Swipe pill up for Tabs")
                    EtchedRow(icon = SolarIcons.UNDO, title = "Long-press tab count to reopen")
                }
            }
        }
        Button(
            onClick = { if (step < 2) step++ else onFinish() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(if (step == 0) "Get Started" else if (step < 2) "Continue" else "Start Browsing")
        }
    }
}
