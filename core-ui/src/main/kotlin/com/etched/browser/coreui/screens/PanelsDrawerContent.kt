// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.PanelsDrawerConfig
import com.etched.browser.browser.PanelsDrawerPage
import com.etched.browser.coreui.ShellDownloadCallbacks
import com.etched.browser.coreui.ShellNavigationCallbacks
import com.etched.browser.coreui.ShellTabState
import com.etched.browser.coreui.ShellUiState
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.FaviconImage
import com.etched.browser.coreui.components.LocalEtchedPageBottomReserve
import com.etched.browser.coreui.components.LocalEtchedPageDrawsBackdrop
import com.etched.browser.coreui.components.LocalEtchedPageHazeState
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAdaptiveDimens
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.EssentialRecord
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/**
 * Right-edge panels drawer hosting Bookmarks, Essentials & Spaces (including Zen-synced spaces),
 * History, and Downloads inside a horizontal pager with a frosted bottom switcher bar.
 */
@Composable
internal fun PanelsDrawerContent(
    drawer: PanelsDrawerState,
    settings: BrowserSettings,
    tabState: ShellTabState,
    ui: ShellUiState,
    navCallbacks: ShellNavigationCallbacks,
    downloadCallbacks: ShellDownloadCallbacks,
    syncCallbacks: ShellSyncCallbacks,
    contentStartInset: Dp,
    onOpenUrl: (String) -> Unit,
    onOpenSettingsPage: (SettingsDestination) -> Unit,
    isProfileLocked: Boolean = false,
    onUnlockProfile: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val config = remember(
        settings.panelsDrawerOrder,
        settings.panelsDrawerHidden,
        settings.panelsDrawerLastPage,
    ) {
        PanelsDrawerConfig.decode(
            settings.panelsDrawerOrder,
            settings.panelsDrawerHidden,
            settings.panelsDrawerLastPage,
        )
    }
    val visiblePages = config.visiblePages
    val initialIndex = remember(visiblePages) {
        visiblePages.indexOf(config.resolvedInitialPage()).coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { visiblePages.size },
    )
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentVisiblePages by rememberUpdatedState(visiblePages)
    val currentOnUpdateSettings by rememberUpdatedState(navCallbacks.onUpdateSettings)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { pageIdx ->
            val page = currentVisiblePages.getOrNull(pageIdx) ?: return@collect
            if (settings.panelsDrawerLastPage != page.id) {
                currentOnUpdateSettings { it.copy(panelsDrawerLastPage = page.id) }
            }
        }
    }

    LaunchedEffect(visiblePages) {
        val wanted = visiblePages.indexOf(config.resolvedInitialPage()).coerceAtLeast(0)
        if (pagerState.currentPage != wanted && wanted in visiblePages.indices) {
            pagerState.scrollToPage(wanted)
        }
    }

    val isPrivate = tabState.currentState.isPrivate
    val hazeState = rememberHazeState()
    val scheme = MaterialTheme.colorScheme
    var showCustomizer by remember { mutableStateOf(false) }

    if (isProfileLocked) {
        EtchedAmbientBackdrop(hazeState = hazeState, modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawerClosePanDirect(drawer)
                    .padding(start = contentStartInset),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 320.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SolarIcon(
                        icon = SolarIcons.LOCK,
                        contentDescription = "Profile is locked",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(ControlTier.LARGE.iconSize),
                    )
                    Text(
                        text = "Profile is locked",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Unlock to view bookmarks, spaces, history, and downloads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    EtchedActionPill(
                        label = "Unlock",
                        tier = ControlTier.MEDIUM,
                        style = EtchedPillStyle.PRIMARY,
                        onClick = onUnlockProfile,
                    )
                }
            }
        }
        return
    }

    EtchedAmbientBackdrop(
        hazeState = hazeState,
        modifier = modifier
            .fillMaxSize()
            .then(
                rememberDrawerClosePan(
                    drawer = drawer,
                    canStart = pagerState.currentPage == 0,
                ),
            ),
    ) {
        CompositionLocalProvider(
            LocalEtchedPageDrawsBackdrop provides false,
            LocalEtchedPageHazeState provides hazeState,
            LocalEtchedPageBottomReserve provides 88.dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentStartInset),
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                val page = visiblePages.getOrNull(pageIndex) ?: return@HorizontalPager
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = EtchedAdaptiveDimens.MaxContentWidth)
                            .fillMaxSize(),
                    ) {
                        when (page) {
                            PanelsDrawerPage.BOOKMARKS -> BookmarksScreen(
                                bookmarks = tabState.bookmarks,
                                glassEnabled = settings.glassEnabled,
                                faviconFor = navCallbacks.faviconFor,
                                onOpenUrl = { url ->
                                    drawer.close()
                                    onOpenUrl(url)
                                },
                                onDeleteBookmark = navCallbacks.onDeleteBookmark,
                                onRenameBookmark = navCallbacks.onRenameBookmark,
                                onSetBookmarkFolder = navCallbacks.onSetBookmarkFolder,
                                onImportBookmarks = navCallbacks.onImportBookmarks,
                                onExportBookmarks = navCallbacks.onExportBookmarks,
                                onBack = { drawer.close() },
                            )
                            PanelsDrawerPage.SPACES -> PanelsSpacesPage(
                                tabState = tabState,
                                isPrivate = isPrivate,
                                glassEnabled = settings.glassEnabled,
                                syncCallbacks = syncCallbacks,
                                navCallbacks = navCallbacks,
                                onOpenUrl = { url ->
                                    drawer.close()
                                    onOpenUrl(url)
                                },
                                onOpenZenSync = {
                                    drawer.close()
                                    onOpenSettingsPage(SettingsDestination.ZEN_SYNC)
                                },
                                onBack = { drawer.close() },
                            )
                            PanelsDrawerPage.HISTORY -> HistoryScreen(
                                history = tabState.history,
                                isPrivate = isPrivate,
                                glassEnabled = settings.glassEnabled,
                                faviconStateFor = navCallbacks.faviconStateFor,
                                onOpenUrl = { url ->
                                    drawer.close()
                                    onOpenUrl(url)
                                },
                                onOpenUrlInNewTab = { url ->
                                    drawer.close()
                                    navCallbacks.onOpenUrlInNewTab(url)
                                },
                                onDeleteHistory = navCallbacks.onDeleteHistory,
                                onClearHistory = {
                                    navCallbacks.onClearData(
                                        setOf(com.etched.browser.engineapi.ClearDataOption.HISTORY),
                                        com.etched.browser.browser.ClearTimeRange.ALL_TIME,
                                    )
                                },
                                onBack = { drawer.close() },
                            )
                            PanelsDrawerPage.DOWNLOADS -> DownloadsScreen(
                                downloads = tabState.downloads,
                                glassEnabled = settings.glassEnabled,
                                onPageOpened = downloadCallbacks.onDownloadsPageOpened,
                                onOpen = downloadCallbacks.onOpenCompletedDownload,
                                onShare = downloadCallbacks.onShareCompletedDownload,
                                onPause = downloadCallbacks.onPauseDownload,
                                onResume = downloadCallbacks.onResumeDownload,
                                onCancel = downloadCallbacks.onCancelDownload,
                                onRename = downloadCallbacks.onRenameDownload,
                                onManualUrl = downloadCallbacks.onManualDownloadUrl,
                                onDeleteRequest = { ui.downloadDeleteCandidate = it },
                                onClearFinishedRequest = { ui.showClearDownloadsConfirm = true },
                                onOptionsRequest = { ui.downloadOptionsItem = it },
                                onOpenSettings = {
                                    drawer.close()
                                    onOpenSettingsPage(SettingsDestination.DOWNLOADS)
                                },
                                onBack = { drawer.close() },
                            )
                        }
                    }
                }
            }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSurface(
                        hazeState = hazeState,
                        glassEnabled = settings.glassEnabled,
                        shape = CircleShape,
                        elevated = true,
                        modifier = Modifier
                            .widthIn(max = EtchedAdaptiveDimens.MaxContentWidth)
                            .etchedCombinedClickable(
                                shape = CircleShape,
                                onClickLabel = "Panels switcher",
                                onLongClickLabel = "Customize panels",
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showCustomizer = true
                                },
                                onClick = {},
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            visiblePages.forEachIndexed { idx, page ->
                                val selectedPage = pagerState.currentPage == idx
                                val icon = when (page) {
                                    PanelsDrawerPage.BOOKMARKS -> SolarIcons.BOOKMARK
                                    PanelsDrawerPage.SPACES -> SolarIcons.TABS
                                    PanelsDrawerPage.HISTORY -> SolarIcons.HISTORY
                                    PanelsDrawerPage.DOWNLOADS -> SolarIcons.DOWNLOAD
                                }
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = EtchedUiTokens.TouchTargetSize,
                                            minHeight = EtchedUiTokens.MediumControlHeight,
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            if (selectedPage) scheme.primaryContainer else scheme.surfaceContainerHigh.copy(alpha = 0f),
                                        )
                                        .etchedCombinedClickable(
                                            shape = CircleShape,
                                            onClickLabel = page.label,
                                            onLongClickLabel = "Customize panels",
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showCustomizer = true
                                            },
                                            onClick = {
                                                if (pagerState.currentPage != idx) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                                }
                                            },
                                        )
                                        .semantics {
                                            selected = selectedPage
                                            role = Role.Tab
                                            contentDescription = page.label
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        icon = icon,
                                        contentDescription = null,
                                        tint = if (selectedPage) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomizer) {
        EtchedDialog(
            title = "Customize panels",
            confirmLabel = "Done",
            dismissLabel = null,
            onConfirm = { showCustomizer = false },
            onDismiss = { showCustomizer = false },
        ) {
            Text(
                text = "Reorder or hide panels. At least one panel stays visible.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            PanelsCustomizerList(
                config = config,
                onUpdateSettings = navCallbacks.onUpdateSettings,
            )
        }
    }
}

@Composable
internal fun PanelsCustomizerList(
    config: PanelsDrawerConfig,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        config.order.forEachIndexed { idx, page ->
            val isVisible = config.isVisible(page)
            val canHide = config.canHide(page)
            val icon = when (page) {
                PanelsDrawerPage.BOOKMARKS -> SolarIcons.BOOKMARK
                PanelsDrawerPage.SPACES -> SolarIcons.TABS
                PanelsDrawerPage.HISTORY -> SolarIcons.HISTORY
                PanelsDrawerPage.DOWNLOADS -> SolarIcons.DOWNLOAD
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(com.etched.browser.coreui.components.EtchedRowMetrics.IconTitleGap),
            ) {
                Box(
                    modifier = Modifier.size(com.etched.browser.coreui.components.EtchedRowMetrics.IconSlotSize),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = icon,
                        contentDescription = null,
                        tint = if (isVisible) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                    )
                }
                Text(
                    text = page.label,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                EtchedRoundButton(
                    icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                    contentDescription = "Move ${page.label} up",
                    tier = ControlTier.SMALL,
                    enabled = idx > 0,
                    modifier = Modifier.graphicsLayer { rotationZ = 180f },
                    onClick = {
                        val next = config.move(page, -1)
                        onUpdateSettings {
                            it.copy(
                                panelsDrawerOrder = next.encodeOrder(),
                                panelsDrawerLastPage = next.lastPage.id,
                            )
                        }
                    },
                )
                EtchedRoundButton(
                    icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                    contentDescription = "Move ${page.label} down",
                    tier = ControlTier.SMALL,
                    enabled = idx < config.order.lastIndex,
                    onClick = {
                        val next = config.move(page, 1)
                        onUpdateSettings {
                            it.copy(
                                panelsDrawerOrder = next.encodeOrder(),
                                panelsDrawerLastPage = next.lastPage.id,
                            )
                        }
                    },
                )
                com.etched.browser.coreui.components.EtchedSwitch(
                    checked = isVisible,
                    enabled = !isVisible || canHide,
                    onCheckedChange = { checked ->
                        val next = config.setVisible(page, checked)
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
}

@Composable
private fun PanelsSpacesPage(
    tabState: ShellTabState,
    isPrivate: Boolean,
    glassEnabled: Boolean,
    syncCallbacks: ShellSyncCallbacks,
    navCallbacks: ShellNavigationCallbacks,
    onOpenUrl: (String) -> Unit,
    onOpenZenSync: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spacesState = tabState.spacesState
    val zenState = syncCallbacks.zenSyncState
    val defaultSpaceId = spacesState.spaces.firstOrNull { it.isDefault }?.id
    val currentUrl = tabState.currentState.url
    val canAddCurrent = !isPrivate &&
        (currentUrl.startsWith("http://", ignoreCase = true) || currentUrl.startsWith("https://", ignoreCase = true))

    var newSpaceName by remember { mutableStateOf("") }
    var showCreateSpace by remember { mutableStateOf(false) }

    EtchedPage(
        title = "Spaces",
        glassEnabled = glassEnabled,
        scrollEnabled = false,
        horizontalContentPadding = 0.dp,
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = EtchedUiTokens.ScreenMargin,
                end = EtchedUiTokens.ScreenMargin,
                top = 8.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isPrivate) {
                item(key = "essentials_section") {
                    EtchedCard(glassEnabled = glassEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Essentials",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                )
                                if (canAddCurrent) {
                                    EtchedActionPill(
                                        label = "Add page",
                                        tier = ControlTier.SMALL,
                                        style = EtchedPillStyle.SECONDARY,
                                    ) {
                                        navCallbacks.onAddEssential(
                                            currentUrl,
                                            tabState.currentState.title.ifBlank { currentUrl },
                                        )
                                    }
                                }
                            }
                            if (spacesState.essentials.isEmpty()) {
                                Text(
                                    text = "Pin favorite sites from the tab switcher or the current page.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            } else {
                                DrawerEssentialsGrid(
                                    essentials = spacesState.essentials,
                                    faviconStateFor = { url -> navCallbacks.faviconStateFor(url, false) },
                                    onOpenUrl = onOpenUrl,
                                    onRemoveEssential = navCallbacks.onRemoveEssential,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "spaces_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isPrivate) "Spaces (private tab active)" else "Spaces",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                    )
                    if (!isPrivate) {
                        EtchedRoundButton(
                            icon = SolarIcons.OUTLINE_ADD,
                            contentDescription = "New space",
                            tier = ControlTier.SMALL,
                            onClick = { showCreateSpace = !showCreateSpace },
                        )
                    }
                }
            }

            if (showCreateSpace && !isPrivate) {
                item(key = "create_space_form") {
                    EtchedCard(glassEnabled = glassEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            EtchedTonalField(
                                value = newSpaceName,
                                onValueChange = { newSpaceName = it },
                                placeholder = "Space name",
                            )
                            EtchedControlRow(tier = ControlTier.SMALL) {
                                EtchedActionPill(
                                    label = "Create",
                                    style = EtchedPillStyle.PRIMARY,
                                    enabled = newSpaceName.isNotBlank(),
                                ) {
                                    navCallbacks.onCreateSpace(newSpaceName.trim())
                                    newSpaceName = ""
                                    showCreateSpace = false
                                }
                                EtchedActionPill(label = "Cancel", style = EtchedPillStyle.SECONDARY) {
                                    newSpaceName = ""
                                    showCreateSpace = false
                                }
                            }
                        }
                    }
                }
            }

            items(spacesState.spaces, key = { "space_${it.id}" }) { space ->
                val active = space.id == spacesState.activeSpaceId
                val spaceTabs = remember(tabState.tabs, spacesState.profileId, space.id, defaultSpaceId) {
                    com.etched.browser.browser.ProfileTabRules
                        .visibleTabs(tabState.tabs, spacesState.profileId, isPrivate = false)
                        .count { (it.spaceId ?: defaultSpaceId) == space.id }
                }
                EtchedCard(glassEnabled = glassEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                            .clip(RoundedCornerShape(16.dp))
                            .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = space.name) {
                                navCallbacks.onSelectSpace(space.id)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(EtchedUiTokens.MediumControlHeight)
                                .clip(CircleShape)
                                .background(
                                    if (active) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = SolarIcons.TABS,
                                contentDescription = null,
                                tint = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier.size(EtchedUiTokens.SmallControlIconSize),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = space.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) scheme.primary else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$spaceTabs tab(s)" + if (active) " · Active" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        if (!isPrivate && !space.isDefault) {
                            EtchedRoundButton(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Delete ${space.name}",
                                tier = ControlTier.SMALL,
                                onClick = { navCallbacks.onDeleteSpace(space.id) },
                            )
                        }
                    }
                }
            }

            if (zenState.signedIn && (zenState.sharedEssentials.isNotEmpty() || zenState.spaces.isNotEmpty())) {
                item(key = "zen_spaces_header") {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Synced Spaces",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (zenState.sharedEssentials.isNotEmpty()) {
                    item(key = "zen_shared_essentials") {
                        EtchedCard(glassEnabled = glassEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Shared essentials",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                )
                                zenState.sharedEssentials.take(12).forEach { tab ->
                                    val url = tab.url
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                            .clip(RoundedCornerShape(12.dp))
                                            .etchedClickable(RoundedCornerShape(12.dp), onClickLabel = tab.title) {
                                                onOpenUrl(url)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FaviconImage(
                                            state = navCallbacks.faviconStateFor(url, isPrivate),
                                            size = 20.dp,
                                            fallback = {
                                                Text(
                                                    text = tab.title.ifBlank { url }.take(1).uppercase(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = scheme.onSurfaceVariant,
                                                )
                                            },
                                        )
                                        Text(
                                            text = tab.title.ifBlank { url },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                items(zenState.spaces, key = { "zen_${it.id}" }) { syncedSpace ->
                    val syncedTabs = remember(syncedSpace) {
                        syncedSpace.essentials + syncedSpace.pinnedTabs + syncedSpace.normalTabs
                    }
                    EtchedCard(glassEnabled = glassEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = syncedSpace.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                            syncedTabs.take(12).forEach { tab ->
                                val url = tab.url
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                        .clip(RoundedCornerShape(12.dp))
                                        .etchedClickable(RoundedCornerShape(12.dp), onClickLabel = tab.title) {
                                            onOpenUrl(url)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FaviconImage(
                                        state = navCallbacks.faviconStateFor(url, isPrivate),
                                        size = 20.dp,
                                        fallback = {
                                            Text(
                                                text = tab.title.ifBlank { url }.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onSurfaceVariant,
                                            )
                                        },
                                    )
                                    Text(
                                        text = tab.title.ifBlank { url },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "zen_sync_shortcut") {
                    EtchedCard(glassEnabled = glassEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                .clip(RoundedCornerShape(14.dp))
                                .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Mozilla sync") {
                                    onOpenZenSync()
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.RELOAD,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (zenState.signedIn) "Mozilla sync connected" else "Sign in for synced spaces",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                )
                                Text(
                                    text = "Unofficial · Manage in Settings → Mozilla sync",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerEssentialsGrid(
    essentials: List<EssentialRecord>,
    faviconStateFor: (String) -> com.etched.browser.browser.FaviconLoadState,
    onOpenUrl: (String) -> Unit,
    onRemoveEssential: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val columns = 4
    var removeCandidate by remember { mutableStateOf<EssentialRecord?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        essentials.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { ess ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = EtchedUiTokens.LargeControlHeight)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceContainerHighest)
                            .then(
                                Modifier.etchedCombinedClickable(
                                    shape = RoundedCornerShape(16.dp),
                                    onClickLabel = ess.title,
                                    onLongClick = { removeCandidate = ess },
                                    onClick = { onOpenUrl(ess.url) },
                                ),
                            )
                            .semantics { contentDescription = ess.title },
                        contentAlignment = Alignment.Center,
                    ) {
                        FaviconImage(
                            state = faviconStateFor(ess.url),
                            size = 22.dp,
                            fallback = {
                                Text(
                                    text = ess.title.ifBlank { ess.url }.removePrefix("https://").removePrefix("http://").removePrefix("www.").take(1).uppercase(),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    removeCandidate?.let { ess ->
        com.etched.browser.coreui.overlays.EtchedDialog(
            title = "Remove essential?",
            message = "Remove \"${ess.title.ifBlank { ess.url }}\" from Essentials?",
            confirmLabel = "Remove",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                removeCandidate = null
                onRemoveEssential(ess.id)
            },
            onDismiss = { removeCandidate = null },
        )
    }
}
