// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

@Composable
fun TabSwitcherScreen(
    settings: BrowserSettings,
    tabs: List<TabRecord>,
    selectedTabId: String?,
    closedTabs: List<ClosedTabRecord>,
    archivedTabs: List<ArchivedTabRecord>,
    undoTab: TabRecord?,
    layoutMode: TabLayoutMode,
    initialShowArchive: Boolean = false,
    thumbnailProvider: (String) -> Bitmap?,
    faviconFor: (String) -> Bitmap? = { null },
    snapshot: Bitmap?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTogglePinTab: (String) -> Unit = {},
    onChangeLayoutMode: (TabLayoutMode) -> Unit = {},
    onCloseAllTabs: (Boolean) -> Unit = {},
    onUndoClose: () -> Unit,
    onReopenClosed: (String) -> Unit,
    onRestoreArchived: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSwitcher: () -> Unit,
) {
    val hazeState = rememberHazeState()
    var privateFilter by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }
    val searchKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchQuery) {
        kotlinx.coroutines.delay(100L)
        debouncedQuery = searchQuery
    }
    fun collapseSearch() {
        searchExpanded = false
        searchQuery = ""
        debouncedQuery = ""
        searchKeyboard?.hide()
    }
    var showOverflow by remember { mutableStateOf(false) }
    var showRecentlyClosed by remember { mutableStateOf(false) }
    var showArchive by remember(initialShowArchive) { mutableStateOf(initialShowArchive) }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.TAB_OVERVIEW,
        enabled = showRecentlyClosed || showArchive || searchExpanded,
    ) {
        if (searchExpanded) {
            collapseSearch()
        } else {
            showRecentlyClosed = false
            showArchive = false
        }
    }

    val filtered = remember(tabs, privateFilter, debouncedQuery) {
        val q = debouncedQuery.trim()
        tabs.filter { t ->
            t.isPrivate == privateFilter &&
                (q.isEmpty() || t.title.contains(q, ignoreCase = true) || t.url.contains(q, ignoreCase = true))
        }
    }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedTabId, privateFilter, showArchive, showRecentlyClosed) {
        if (!showArchive && !showRecentlyClosed) {
            val idx = filtered.indexOfFirst { it.id == selectedTabId }
            if (idx >= 0) {
                if (layoutMode == TabLayoutMode.GRID) gridState.scrollToItem(idx)
                else listState.scrollToItem(idx)
            }
        }
    }

    val content: @Composable () -> Unit = {
        val tokens = EtchedThemeTokens.colors
        val scheme = MaterialTheme.colorScheme
        Box(modifier = Modifier.fillMaxSize()) {
            SnapshotBlurBackdrop(
                snapshot = snapshot,
                hazeState = hazeState,
                blurFullScreen = true,
                glassEnabled = glassEnabled,
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (privateFilter) "Private Tabs" else "Tabs",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    // Single style switcher: shows the CURRENT style icon,
                    // tap cycles Cover -> Grid -> List -> Stack.
                    Box(
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = "${layoutMode.label} layout"
                        },
                    ) {
                        val styleHaptic = LocalHapticFeedback.current
                        val styleAnimations = com.etched.browser.coreui.theme.rememberAnimationsEnabled()
                        AnimatedContent(
                            targetState = layoutMode,
                            transitionSpec = {
                                (fadeIn(tween(if (styleAnimations) 150 else 0)) +
                                    scaleIn(tween(if (styleAnimations) 150 else 0), initialScale = 0.8f)) togetherWith
                                    (fadeOut(tween(if (styleAnimations) 150 else 0)) +
                                        scaleOut(tween(if (styleAnimations) 150 else 0), targetScale = 0.8f))
                            },
                            label = "tabStyleIcon",
                        ) { mode ->
                            GlassIconButton(
                                icon = tabLayoutIcon(mode),
                                contentDescription = "Tab layout: ${layoutMode.label}. Tap to switch to ${layoutMode.next().label}",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                onClick = {
                                    styleHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChangeLayoutMode(layoutMode.next())
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = SolarIcons.MENU,
                        contentDescription = "More",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onClick = { showOverflow = true },
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = SolarIcons.CLOSE,
                        contentDescription = "Close Tabs",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onClick = onCloseSwitcher,
                    )
                }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showRecentlyClosed -> {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                TextButton(onClick = { showRecentlyClosed = false }) { Text("← Back to Tabs") }
                            }
                            items(closedTabs.reversed(), key = { it.record.id }) { closed ->
                                GlassSurface(hazeState, glassEnabled, glassIntensity, RoundedCornerShape(20.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .etchedClickable(RoundedCornerShape(20.dp)) {
                                                onReopenClosed(closed.record.id)
                                                showRecentlyClosed = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(
                                            SolarIcons.UNDO,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(closed.record.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(closed.record.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    showArchive -> {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                TextButton(onClick = { showArchive = false }) { Text("← Back to Tabs") }
                            }
                            items(archivedTabs, key = { it.id }) { item ->
                                GlassSurface(hazeState, glassEnabled, glassIntensity, RoundedCornerShape(20.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .etchedClickable(RoundedCornerShape(20.dp)) {
                                                onRestoreArchived(item.id)
                                                showArchive = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(
                                            SolarIcons.ARCHIVE,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(item.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    filtered.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (searchExpanded && debouncedQuery.isNotBlank()) {
                                    "No tabs found"
                                } else if (privateFilter) {
                                    "No Private Tabs"
                                } else {
                                    "No Open Tabs"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                            if (privateFilter) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Private tabs aren't saved to your history or disk.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.COVER_FLOW -> {
                        val initialPage = filtered.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)
                        val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { filtered.size })
                        val screenW = LocalConfiguration.current.screenWidthDp.dp
                        val cardW = (screenW * 0.68f).coerceAtMost(330.dp)
                        val density = LocalDensity.current.density
                        val dismissThresholdPx = with(LocalDensity.current) { 90.dp.toPx() }
                        val scope = rememberCoroutineScope()
                        val currentOnCloseTab by rememberUpdatedState(onCloseTab)
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val cardPreviewH = (maxHeight * 0.72f).coerceIn(300.dp, 490.dp)
                            HorizontalPager(
                                state = pagerState,
                                pageSize = PageSize.Fixed(cardW),
                                contentPadding = PaddingValues(
                                    horizontal = ((screenW - cardW) / 2f).coerceAtLeast(16.dp),
                                    vertical = 16.dp,
                                ),
                                pageSpacing = 14.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) { page ->
                                val tab = filtered[page]
                                val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                val absOffset = abs(pageOffset).coerceIn(0f, 1.5f)
                                val scale = (1f - 0.10f * absOffset).coerceIn(0.86f, 1f)
                                val rotY = (-6f * pageOffset).coerceIn(-10f, 10f)
                                val baseAlpha = (1f - 0.22f * absOffset).coerceIn(0.68f, 1f)
                                val dismissOffsetY = remember(tab.id) { Animatable(0f) }
                                val dismissFraction = (abs(dismissOffsetY.value) / dismissThresholdPx).coerceIn(0f, 1f)
                                val cardAlpha = (baseAlpha * (1f - 0.55f * dismissFraction)).coerceIn(0.25f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pointerInput(tab.id) {
                                            detectVerticalDragGestures(
                                                onVerticalDrag = { _, dragAmount ->
                                                    scope.launch {
                                                        val next = (dismissOffsetY.value + dragAmount).coerceAtMost(0f)
                                                        dismissOffsetY.snapTo(next)
                                                    }
                                                },
                                                onDragEnd = {
                                                    if (dismissOffsetY.value <= -dismissThresholdPx) {
                                                        currentOnCloseTab(tab.id)
                                                    } else {
                                                        scope.launch {
                                                            dismissOffsetY.animateTo(
                                                                0f,
                                                                spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
                                                            )
                                                        }
                                                    }
                                                },
                                                onDragCancel = {
                                                    scope.launch {
                                                        dismissOffsetY.animateTo(
                                                            0f,
                                                            spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            rotationY = rotY
                                            translationY = dismissOffsetY.value
                                            alpha = cardAlpha
                                            cameraDistance = 12f * density
                                        },
                                ) {
                                    CoverFlowTabCard(
                                        tab = tab,
                                        isSelected = tab.id == selectedTabId,
                                        previewHeight = cardPreviewH,
                                        thumbnail = thumbnailProvider(tab.id),
                                        icon = if (tab.isPrivate) null else faviconFor(tab.url),
                                        onSelect = { onSelectTab(tab.id) },
                                        onTogglePin = { onTogglePinTab(tab.id) },
                                    )
                                }
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.LIST -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filtered, key = { it.id }) { tab ->
                                val dismissState = rememberSwipeToDismissBoxState()
                                LaunchedEffect(dismissState.currentValue) {
                                    if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                        onCloseTab(tab.id)
                                    }
                                }
                                SwipeToDismissBox(
                                    state = dismissState,
                                    backgroundContent = {},
                                ) {
                                    TabListRow(
                                        tab = tab,
                                        isSelected = tab.id == selectedTabId,
                                        thumbnail = thumbnailProvider(tab.id),
                                        icon = if (tab.isPrivate) null else faviconFor(tab.url),
                                        hazeState = hazeState,
                                        glassEnabled = glassEnabled,
                                        onSelect = { onSelectTab(tab.id) },
                                        onClose = { onCloseTab(tab.id) },
                                        onTogglePin = { onTogglePinTab(tab.id) },
                                    )
                                }
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.GRID -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filtered, key = { it.id }) { tab ->
                                GridTabCard(
                                    tab = tab,
                                    isSelected = tab.id == selectedTabId,
                                    thumbnail = thumbnailProvider(tab.id),
                                    icon = if (tab.isPrivate) null else faviconFor(tab.url),
                                    hazeState = hazeState,
                                    glassEnabled = glassEnabled,
                                    onSelect = { onSelectTab(tab.id) },
                                    onClose = { onCloseTab(tab.id) },
                                    onTogglePin = { onTogglePinTab(tab.id) },
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filtered, key = { it.id }) { tab ->
                                val dismissState = rememberSwipeToDismissBoxState()
                                LaunchedEffect(dismissState.currentValue) {
                                    if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                        onCloseTab(tab.id)
                                    }
                                }
                                SwipeToDismissBox(
                                    state = dismissState,
                                    backgroundContent = {},
                                ) {
                                    TabCard(
                                        tab = tab,
                                        isSelected = tab.id == selectedTabId,
                                        isGrid = false,
                                        thumbnail = thumbnailProvider(tab.id),
                                        icon = if (tab.isPrivate) null else faviconFor(tab.url),
                                        hazeState = hazeState,
                                        glassEnabled = glassEnabled,
                                        onSelect = { onSelectTab(tab.id) },
                                        onClose = { onCloseTab(tab.id) },
                                        onTogglePin = { onTogglePinTab(tab.id) },
                                    )
                                }
                            }
                        }
                    }
                }
                    // Tap-outside collapse while the query is empty (first
                    // tap defocuses/collapses instead of selecting a tab).
                    if (searchExpanded && debouncedQuery.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember {
                                        androidx.compose.foundation.interaction.MutableInteractionSource()
                                    },
                                    indication = null,
                                ) { collapseSearch() },
                        )
                    }
            }

            // Bottom controls: compact glass cluster (idle) that expands
            // in place into the search row (searching). Same 48dp glass
            // circles as the pill; the Column's imePadding keeps the row
            // flush above the keyboard with no window pan.
            if (searchExpanded) {
                TabSearchFieldRow(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = { collapseSearch() },
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .then(
                                    if (privateFilter) Modifier.background(scheme.primaryContainer, CircleShape)
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassIconButton(
                                icon = SolarIcons.PRIVATE,
                                contentDescription = "Toggle Private Tabs",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                tint = if (privateFilter) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                onClick = { privateFilter = !privateFilter },
                            )
                        }
                        GlassIconButton(
                            icon = SolarIcons.SEARCH,
                            contentDescription = "Search Tabs",
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            tint = scheme.onSurfaceVariant,
                            onClick = { searchExpanded = true },
                        )
                        GlassIconButton(
                            icon = SolarIcons.ADD,
                            contentDescription = "New Tab",
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            tint = scheme.onSurfaceVariant,
                            onClick = { onNewTab(privateFilter) },
                        )
                    }
                }
            }
        }
        EtchedAnchoredMenu(
            expanded = showOverflow,
            items = listOf(
                EtchedMenuOption("recently_closed", "Recently Closed (${closedTabs.size})", SolarIcons.HISTORY) {
                    showRecentlyClosed = true
                },
                EtchedMenuOption("archive", "Archive (${archivedTabs.size})", SolarIcons.ARCHIVE) {
                    showArchive = true
                },
                EtchedMenuOption("new_private_tab", "New Private Tab", SolarIcons.PRIVATE) {
                    onNewTab(true)
                },
                EtchedMenuOption("close_all_tabs", "Close All Tabs", SolarIcons.CLOSE, isDestructive = true) {
                    onCloseAllTabs(privateFilter)
                },
                EtchedMenuOption("settings", "Settings", SolarIcons.SETTINGS) {
                    onOpenSettings()
                },
            ),
            alignment = Alignment.TopEnd,
            onDismiss = { showOverflow = false },
        )
    }
    }
    if (privateFilter) {
        EtchedTheme(settings = settings, isPrivate = true, syncSystemBars = true, content = content)
    } else {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverFlowTabCard(
    tab: TabRecord,
    isSelected: Boolean,
    previewHeight: androidx.compose.ui.unit.Dp,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(26.dp)
    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Floating header above the full-bleed card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            TabFaviconBadge(icon = icon, isPrivate = tab.isPrivate, sizeDp = 22)
            Spacer(Modifier.width(8.dp))
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (tab.pinned) {
                Spacer(Modifier.width(6.dp))
                SolarIcon(
                    SolarIcons.OUTLINE_PIN,
                    "Pinned",
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (isSelected) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
                .shadow(elevation = if (isSelected) 14.dp else 6.dp, shape = shape)
                .clip(shape)
                .background(scheme.surfaceContainerHigh)
                .combinedClickable(
                    onClickLabel = "Switch to $titleText",
                    onLongClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab",
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePin()
                    },
                    onClick = onSelect,
                ),
        ) {
            TabPreviewContent(
                tab = tab,
                thumbnail = thumbnail,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridTabCard(
    tab: TabRecord,
    isSelected: Boolean,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }
    val pillTint = if (isSelected) {
        scheme.primaryContainer.copy(alpha = 0.92f)
    } else {
        scheme.surfaceContainerHigh.copy(alpha = 0.86f)
    }
    val pillContentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.73f)
            .shadow(elevation = if (isSelected) 12.dp else 4.dp, shape = shape)
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .combinedClickable(
                onClickLabel = "Switch to $titleText",
                onLongClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTogglePin()
                },
                onClick = onSelect,
            ),
    ) {
        TabPreviewContent(
            tab = tab,
            thumbnail = thumbnail,
            modifier = Modifier.fillMaxSize(),
        )

        // Soft top scrim for floating pill legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(scheme.scrim.copy(alpha = 0.24f), Color.Transparent),
                    ),
                ),
        )

        // Floating frosted title pill + circular close button
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 8.dp, top = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 24.dp,
                tintOverride = pillTint,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TabFaviconBadge(icon = icon, isPrivate = tab.isPrivate, sizeDp = 18)
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = pillContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (tab.pinned) {
                        SolarIcon(
                            SolarIcons.OUTLINE_PIN,
                            "Pinned",
                            tint = if (isSelected) scheme.onPrimaryContainer else scheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Close tab", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    shape = CircleShape,
                    blurRadius = 24.dp,
                    tintOverride = pillTint,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SolarIcon(
                            SolarIcons.CLOSE,
                            "Close tab",
                            tint = pillContentColor,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabFaviconBadge(
    icon: Bitmap?,
    isPrivate: Boolean,
    sizeDp: Int,
) {
    val scheme = MaterialTheme.colorScheme
    if (icon != null && !icon.isRecycled) {
        Image(
            bitmap = icon.asImageBitmap(),
            contentDescription = null,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape((sizeDp / 4).coerceAtLeast(4).dp)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape((sizeDp / 4).coerceAtLeast(4).dp))
                .background(scheme.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            SolarIcon(
                icon = if (isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size((sizeDp * 0.68f).dp),
            )
        }
    }
}

@Composable
private fun TabPreviewContent(
    tab: TabRecord,
    thumbnail: Bitmap?,
    modifier: Modifier = Modifier,
) {
    val isNewTab = tab.url == "about:blank" || tab.url == "about:empty"
    val showThumb = !isNewTab && thumbnail != null && !thumbnail.isRecycled
    if (showThumb && thumbnail != null) {
        Image(
            bitmap = thumbnail.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            filterQuality = FilterQuality.High,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SolarIcon(
                    icon = when {
                        tab.isPrivate -> SolarIcons.PRIVATE
                        isNewTab -> SolarIcons.SEARCH
                        else -> SolarIcons.GLOBE
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    modifier = Modifier.size(34.dp),
                )
                if (isNewTab) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Start page",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabCard(
    tab: TabRecord,
    isSelected: Boolean,
    isGrid: Boolean,
    isCoverFlow: Boolean = false,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val shape = RoundedCornerShape(20.dp)

    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = true,
        innerModifier = Modifier.etchedClickable(shape, onClick = onSelect),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (icon != null && !icon.isRecycled) {
                    Image(
                        bitmap = icon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = tab.title.ifBlank { "New Tab" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .etchedClickable(
                            CircleShape,
                            onClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab",
                            onClick = onTogglePin,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        SolarIcons.OUTLINE_PIN,
                        if (tab.pinned) "Unpin tab" else "Pin tab",
                        tint = if (tab.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .etchedClickable(CircleShape, onClickLabel = "Close tab", onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        SolarIcons.CLOSE,
                        "Close tab",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            val previewHeight = when {
                isCoverFlow -> 280.dp
                isGrid -> 140.dp
                else -> 172.dp
            }
            TabPreviewContent(
                tab = tab,
                thumbnail = thumbnail,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeight)
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Text(
                text = UrlParser.displayHost(tab.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun TabListRow(
    tab: TabRecord,
    isSelected: Boolean,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = true,
        tintOverride = if (isSelected) scheme.primaryContainer.copy(alpha = 0.55f) else null,
        innerModifier = Modifier.etchedClickable(shape, onClick = onSelect),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showThumb = tab.url != "about:blank" && thumbnail != null && !thumbnail.isRecycled
            if (showThumb && thumbnail != null) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .size(width = 48.dp, height = 48.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (icon != null && !icon.isRecycled) {
                        Image(
                            bitmap = icon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        SolarIcon(
                            icon = if (tab.isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tab.title.ifBlank { "New Tab" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = UrlParser.displayHost(tab.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab", onClick = onTogglePin),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    SolarIcons.OUTLINE_PIN,
                    if (tab.pinned) "Unpin tab" else "Pin tab",
                    tint = if (tab.pinned) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Close tab", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    SolarIcons.CLOSE,
                    "Close tab",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Solar icon for each tab layout (switcher shows the CURRENT style). */
private fun tabLayoutIcon(mode: TabLayoutMode): SolarIcons = when (mode) {
    TabLayoutMode.COVER_FLOW -> SolarIcons.LAYOUT_COVER
    TabLayoutMode.GRID -> SolarIcons.LAYOUT_GRID
    TabLayoutMode.LIST -> SolarIcons.LAYOUT_LIST
    TabLayoutMode.STACK -> SolarIcons.LAYOUT_STACK
}

/**
 * Expanded tab-search row: full-width glass bar with [close] [field]
 * (search icon + clear X). Focused on expand; sits flush above the
 * keyboard via the parent Column's imePadding (no window pan).
 */
@Composable
private fun TabSearchFieldRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    hazeState: dev.chrisbanes.haze.HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float,
) {
    val scheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        glassIntensity = glassIntensity,
        shape = RoundedCornerShape(28.dp),
        blurRadius = 38.dp,
        elevated = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                icon = SolarIcons.OUTLINE_CLOSE,
                contentDescription = "Close search",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tint = scheme.onSurfaceVariant,
                onClick = onClose,
            )
            Spacer(Modifier.width(4.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.56f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SolarIcon(
                    icon = SolarIcons.SEARCH,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text("Search tabs", color = scheme.onSurfaceVariant, maxLines = 1)
                            }
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .etchedClickable(CircleShape, onClickLabel = "Clear search") {
                                onQueryChange("")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Clear search",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
