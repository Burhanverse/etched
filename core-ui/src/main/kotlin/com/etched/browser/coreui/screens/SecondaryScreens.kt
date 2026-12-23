// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedChipTone
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedStatusChip
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.LocalEtchedPageHazeState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.rememberHazeState

/** Homepage rhythm (8dp grid): search bar to first shortcut row, section gap. */
object HomepageLayout {
    val SEARCH_TO_GRID = 48.dp
    val SECTION_GAP = 24.dp
    val LOGO_TO_GREETING = 16.dp
    val GREETING_TO_SEARCH = 24.dp
    /** Pill region reserved at the bottom (120dp) plus 16dp breathing room. */
    val BOTTOM_PADDING = 136.dp
    /** Customize button offset below the status-bar inset. */
    val CUSTOMIZE_TOP = 12.dp
    /** Hero visual center as a fraction of the status-to-pill band. */
    const val HERO_CENTER_FRACTION = 0.36f
}

@Composable
fun StartPage(
    glassEnabled: Boolean = true,
    isPrivate: Boolean = false,
    searchEngineName: String = "",
    bookmarks: List<BookmarkRecord> = emptyList(),
    history: List<HistoryRecord> = emptyList(),
    closedTabs: List<ClosedTabRecord> = emptyList(),
    shortcuts: List<com.etched.browser.engineapi.ShortcutRecord> = emptyList(),
    shortcutsRows: Int = 2,
    fillMostVisited: Boolean = false,
    showShortcutsSection: Boolean = true,
    showRecentClosedSection: Boolean = true,
    shortcutsFirst: Boolean = true,
    recentClosedCount: Int = 3,
    thumbnailFor: (String) -> android.graphics.Bitmap? = { null },
    onRemoveClosed: (String) -> Unit = {},
    onClearClosed: () -> Unit = {},
    homepageSettings: BrowserSettings? = null,
    onUpdateHomepageSettings: ((BrowserSettings) -> BrowserSettings) -> Unit = {},
    pickerTabs: List<TabRecord> = emptyList(),
    faviconFor: (String) -> android.graphics.Bitmap? = { null },
    onAddShortcut: (String, String) -> Unit = { _, _ -> },
    onEditShortcut: (String, String, String, Int?) -> Unit = { _, _, _, _ -> },
    onRemoveShortcut: (String) -> Unit = {},
    onReorderShortcuts: (List<String>) -> Unit = {},
    onOpenOmnibox: () -> Unit,
    onShowCustomizeSheet: () -> Unit = {},
    onShowAddSheet: () -> Unit = {},
    onShowEditShortcut: (com.etched.browser.engineapi.ShortcutRecord) -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit = {},
    onReopenClosed: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val hazeState = rememberHazeState()
    val capacity = 4 * shortcutsRows.coerceIn(1, 3)
    val sortedShortcuts = remember(shortcuts) {
        com.etched.browser.engineapi.ShortcutRules.sorted(
            com.etched.browser.engineapi.ShortcutRules.dedupe(shortcuts),
        )
    }
    val displayShortcuts = remember(sortedShortcuts, history, fillMostVisited, capacity) {
        if (fillMostVisited) {
            com.etched.browser.engineapi.ShortcutRules.fillWithMostVisited(
                sortedShortcuts, history.map { it.url }, capacity,
            )
        } else {
            sortedShortcuts.take(capacity)
        }
    }
    val showAddTile = !isPrivate && displayShortcuts.size < capacity
    val recentClosed = remember(closedTabs, recentClosedCount) {
        closedTabs.filter { !it.record.isPrivate && it.record.url != "about:blank" }
            .take(recentClosedCount.coerceIn(1, 8))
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
        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            var heroHeightPx by remember { mutableIntStateOf(0) }
            val statusTopDp = with(density) {
                androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density).toDp().value
            }
            val availDp = (maxHeight.value - statusTopDp - HomepageLayout.BOTTOM_PADDING.value)
                .coerceAtLeast(0f)
            val heroHeightDp = if (heroHeightPx > 0) heroHeightPx / density.density else 212f
            val heroTopDp = ((availDp * HomepageLayout.HERO_CENTER_FRACTION) - heroHeightDp / 2f)
                .coerceAtLeast(16f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = HomepageLayout.BOTTOM_PADDING),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(heroTopDp.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.onSizeChanged { heroHeightPx = it.height },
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
            Spacer(Modifier.height(HomepageLayout.LOGO_TO_GREETING))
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
            Spacer(Modifier.height(HomepageLayout.GREETING_TO_SEARCH))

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
            } // hero block (logo + greeting + search), measured for optical placement

            val shortcutsSection: @Composable () -> Unit = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(HomepageLayout.SEARCH_TO_GRID))
                    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val cellDp = (maxWidth.value / 4f)
                        val tiles: List<ShortcutTile> = displayShortcuts.map { ShortcutTile.Record(it) } +
                            if (showAddTile) listOf(ShortcutTile.Add) else emptyList()
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            tiles.chunked(4).forEach { row ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    row.forEach { tile ->
                                        when (tile) {
                                            is ShortcutTile.Add -> StartShortcutAddTile(
                                                hazeState = hazeState,
                                                glassEnabled = glassEnabled,
                                                onClick = onShowAddSheet,
                                                modifier = Modifier.weight(1f),
                                            )
                                            is ShortcutTile.Record -> {
                                                val record = tile.record
                                                val isFill = record.id.startsWith("fill:")
                                                StartShortcut(
                                                    record = record,
                                                    icon = faviconFor(record.url),
                                                    hazeState = hazeState,
                                                    glassEnabled = glassEnabled,
                                                    cellDp = cellDp,
                                                    dragEnabled = !isFill,
                                                    onClick = { onOpenUrl(record.url) },
                                                    onOpenMenu = {
                                                        if (!isFill) shortcutMenuTarget = record.id
                                                    },
                                                    onDragStart = { shortcutMenuTarget = null },
                                                    onDragEnd = { dxDp, dyDp ->
                                                        val fromIndex = sortedShortcuts.indexOfFirst { it.id == record.id }
                                                        if (fromIndex >= 0) {
                                                            val target = com.etched.browser.engineapi.ShortcutRules.dropIndex(
                                                                fromIndex, dxDp, dyDp, columns = 4,
                                                                cellDp = cellDp, count = sortedShortcuts.size,
                                                            )
                                                            val reordered = com.etched.browser.engineapi.ShortcutRules.reorder(
                                                                sortedShortcuts, fromIndex, target,
                                                            )
                                                            onReorderShortcuts(reordered.map { it.id })
                                                        }
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
            val recentSection: @Composable () -> Unit = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(HomepageLayout.SECTION_GAP))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClearClosed) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                EtchedFrostedSection {
                    recentClosed.forEachIndexed { i, closed ->
                        val closedId = closed.record.id
                        val thumb = thumbnailFor(closedId)
                        EtchedFrostedCard(
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            position = segmentPositionFor(i, recentClosed.size),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .etchedCombinedClickable(
                                        shape = RoundedCornerShape(16.dp),
                                        onClickLabel = "Restore ${closed.record.title}",
                                        onLongClickLabel = "Remove from recently closed",
                                        onLongClick = { onRemoveClosed(closedId) },
                                        onClick = { onReopenClosed(closedId) },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb != null && !thumb.isRecycled) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        SolarIcon(
                                            SolarIcons.UNDO,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        closed.record.title.ifBlank { UrlParser.displayHost(closed.record.url) },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        UrlParser.displayHost(closed.record.url),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .etchedClickable(CircleShape, onClickLabel = "Remove") {
                                            onRemoveClosed(closedId)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        SolarIcons.OUTLINE_CLOSE,
                                        "Remove",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
            val sectionEnter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 6 }
            val sectionExit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 6 }
            if (shortcutsFirst) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showShortcutsSection && !isPrivate && (displayShortcuts.isNotEmpty() || showAddTile),
                    enter = sectionEnter, exit = sectionExit,
                ) { shortcutsSection() }
                androidx.compose.animation.AnimatedVisibility(
                    visible = showRecentClosedSection && recentClosed.isNotEmpty(),
                    enter = sectionEnter, exit = sectionExit,
                ) { recentSection() }
            } else {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showRecentClosedSection && recentClosed.isNotEmpty(),
                    enter = sectionEnter, exit = sectionExit,
                ) { recentSection() }
                androidx.compose.animation.AnimatedVisibility(
                    visible = showShortcutsSection && !isPrivate && (displayShortcuts.isNotEmpty() || showAddTile),
                    enter = sectionEnter, exit = sectionExit,
                ) { shortcutsSection() }
            }

        }

        if (!isPrivate && homepageSettings != null) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 32.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = HomepageLayout.CUSTOMIZE_TOP, end = 20.dp)
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Customize homepage") {
                        onShowCustomizeSheet()
                    },
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SolarIcon(
                        SolarIcons.TUNING,
                        "Customize homepage",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        val activeTarget = shortcutMenuTarget
        val activeRecord = sortedShortcuts.firstOrNull { it.id == activeTarget }
        if (activeRecord != null) {
            EtchedAnchoredMenu(
                expanded = true,
                items = listOf(
                    EtchedMenuOption(
                        id = "open",
                        label = "Open",
                        icon = SolarIcons.LINEAR_FORWARD,
                        onClick = { onOpenUrl(activeRecord.url) },
                    ),
                    EtchedMenuOption(
                        id = "open_new",
                        label = "Open in new tab",
                        icon = SolarIcons.OUTLINE_ADD,
                        onClick = { onOpenUrlInNewTab(activeRecord.url) },
                    ),
                    EtchedMenuOption(
                        id = "edit",
                        label = "Edit",
                        icon = SolarIcons.OUTLINE_EDIT,
                        onClick = { onShowEditShortcut(activeRecord) },
                    ),
                    EtchedMenuOption(
                        id = "remove",
                        label = "Remove",
                        icon = SolarIcons.OUTLINE_TRASH,
                        isDestructive = true,
                        onClick = { onRemoveShortcut(activeRecord.id) },
                    ),
                ),
                alignment = Alignment.Center,
                onDismiss = { shortcutMenuTarget = null },
            )
        }
        } // BoxWithConstraints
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

private sealed interface ShortcutTile {
    data class Record(val record: com.etched.browser.engineapi.ShortcutRecord) : ShortcutTile
    data object Add : ShortcutTile
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StartShortcut(
    record: com.etched.browser.engineapi.ShortcutRecord,
    icon: android.graphics.Bitmap?,
    hazeState: dev.chrisbanes.haze.HazeState,
    glassEnabled: Boolean,
    cellDp: Float = 80f,
    dragEnabled: Boolean = true,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: (Float, Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    var dragOffsetX by remember(record.id) { mutableFloatStateOf(0f) }
    var dragOffsetY by remember(record.id) { mutableFloatStateOf(0f) }
    var dragging by remember(record.id) { mutableStateOf(false) }
    // One gesture surface: tap opens, long-press-and-hold opens the menu on
    // release, long-press-and-drag reorders. Detectors run concurrently in a
    // single pointerInput so tap/long-press/drag arbitrate correctly.
    val gestureModifier = if (dragEnabled) {
        Modifier.pointerInput(record.id) {
            coroutineScope {
                launch {
                    detectTapGestures(
                        onTap = { onClick() },
                        onLongPress = { onOpenMenu() },
                    )
                }
                launch {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            onDragStart()
                            dragging = true
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        },
                        onDrag = { change, amount ->
                            dragOffsetX += amount.x
                            dragOffsetY += amount.y
                            change.consume()
                        },
                        onDragEnd = {
                            val dxDp = dragOffsetX / density
                            val dyDp = dragOffsetY / density
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            dragging = false
                            onDragEnd(dxDp, dyDp)
                        },
                        onDragCancel = {
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            dragging = false
                        },
                    )
                }
            }
        }
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .then(gestureModifier)
            .graphicsLayer {
                translationX = dragOffsetX
                translationY = dragOffsetY
                alpha = if (dragging) 0.85f else 1f
            }
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (dragEnabled) Modifier else Modifier.combinedClickable(
                    onClickLabel = "Open ${record.title}",
                    onClick = onClick,
                ),
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(18.dp),
            blurRadius = 28.dp,
            modifier = Modifier.size(56.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ShortcutTileIcon(record = record, icon = icon)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            record.title,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun ShortcutTileIcon(record: com.etched.browser.engineapi.ShortcutRecord, icon: android.graphics.Bitmap?) {
    val scheme = MaterialTheme.colorScheme
    if (icon != null && !icon.isRecycled) {
        Image(
            bitmap = icon.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
        )
        return
    }
    val custom = record.colorArgb
    val containers = listOf(
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
        scheme.surfaceContainerHighest to scheme.onSurface,
    )
    val (bg, fg) = if (custom != null) {
        val luminance = (0.299 * ((custom shr 16) and 0xFF) + 0.587 * ((custom shr 8) and 0xFF) +
            0.114 * (custom and 0xFF)) / 255.0
        androidx.compose.ui.graphics.Color(custom) to
            if (luminance > 0.6) scheme.onSurface else scheme.background
    } else {
        containers[com.etched.browser.engineapi.ShortcutRules.hostColorIndex(record.url, containers.size)]
    }
    Box(
        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = com.etched.browser.engineapi.ShortcutRules.letterFor(record.title, record.url),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun StartShortcutAddTile(
    hazeState: dev.chrisbanes.haze.HazeState,
    glassEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "Add shortcut", onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(18.dp),
            blurRadius = 28.dp,
            modifier = Modifier.size(56.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SolarIcon(
                    SolarIcons.ADD,
                    "Add shortcut",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Add",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ShortcutEditorSheet(
    editing: com.etched.browser.engineapi.ShortcutRecord?,
    bookmarks: List<BookmarkRecord>,
    history: List<HistoryRecord>,
    pickerTabs: List<TabRecord>,
    onDismiss: () -> Unit,
    onSave: (String, String, Int?) -> Unit,
) {
    var title by remember(editing?.id) { mutableStateOf(editing?.title ?: "") }
    var url by remember(editing?.id) { mutableStateOf(editing?.url ?: "") }
    val normalized = remember(url) { com.etched.browser.engineapi.ShortcutRules.normalizeUrl(url) }
    val valid = normalized != null && title.isNotBlank()
    com.etched.browser.coreui.overlays.EtchedSheet(
        title = if (editing != null) "Edit shortcut" else "Add shortcut",
        onDismiss = onDismiss,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EtchedTonalField(value = title, onValueChange = { title = it }, placeholder = "Title")
            EtchedTonalField(value = url, onValueChange = { url = it }, placeholder = "https://example.com")
            if (url.isNotBlank() && normalized == null) {
                Text(
                    "Enter a valid http(s) URL",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = valid,
                    onClick = { onSave(title.trim(), normalized.orEmpty(), editing?.colorArgb) },
                ) { Text(if (editing != null) "Save" else "Add") }
            }
            if (editing == null) {
                fun valid(entries: List<Pair<String, String>>) =
                    entries.filter { com.etched.browser.engineapi.ShortcutRules.normalizeUrl(it.second) != null }
                ShortcutPickerRow("Bookmarks", valid(bookmarks.take(5).map { it.title to it.url })) { t, u ->
                    title = t; url = u
                }
                ShortcutPickerRow("History", valid(history.take(5).map { it.title to it.url })) { t, u ->
                    title = t; url = u
                }
                ShortcutPickerRow(
                    "Open tabs",
                    valid(pickerTabs.filter { !it.isPrivate }.take(5).map { it.title to it.url }),
                ) { t, u -> title = t; url = u }
            }
        }
    }
}

@Composable
internal fun HomepageCustomizeSheet(
    settings: BrowserSettings,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClearClosed: () -> Unit,
    onDismiss: () -> Unit,
) {
    com.etched.browser.coreui.overlays.EtchedSheet(
        title = "Customize homepage",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EtchedSwitchRow(
                icon = SolarIcons.BOOKMARK,
                title = "Shortcuts",
                summary = if (settings.homepageShortcutsEnabled) "Your saved sites" else "Section hidden",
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
            Text(
                "Shortcut rows",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            EtchedSegmented(
                options = listOf(1 to "1 row", 2 to "2 rows", 3 to "3 rows"),
                selected = settings.homepageShortcutsRows,
                enabled = settings.homepageShortcutsEnabled,
                onSelect = { rows -> onUpdateSettings { it.copy(homepageShortcutsRows = rows) } },
            )
            Text(
                "Section order",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            EtchedSegmented(
                options = listOf(true to "Shortcuts first", false to "Recently closed first"),
                selected = settings.homepageShortcutsFirst,
                onSelect = { first -> onUpdateSettings { it.copy(homepageShortcutsFirst = first) } },
            )
            Text(
                "Recently closed shown",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            EtchedSegmented(
                options = listOf(3 to "3", 5 to "5", 8 to "8"),
                selected = settings.homepageRecentClosedCount,
                enabled = settings.homepageRecentClosedEnabled,
                onSelect = { count -> onUpdateSettings { it.copy(homepageRecentClosedCount = count) } },
            )
            EtchedRow(
                icon = SolarIcons.OUTLINE_TRASH,
                title = "Clear recently closed",
                summary = "Removes all closed-tab entries",
                onClick = {
                    onClearClosed()
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun ShortcutPickerRow(label: String, entries: List<Pair<String, String>>, onPick: (String, String) -> Unit) {
    if (entries.isEmpty()) return
    Text(
        label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    entries.forEach { (t, u) ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .etchedClickable(RoundedCornerShape(12.dp), onClickLabel = t) { onPick(t, u) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(t.ifBlank { UrlParser.displayHost(u) }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(u, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SitePanelSheet(
    state: TabRuntimeState,
    extensions: List<com.etched.browser.engineapi.ExtensionInfo> = emptyList(),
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
    /** Null = follow the global "Edge-to-edge websites" setting. */
    edgeToEdgeOverride: Boolean? = null,
    onSetEdgeToEdgeOverride: (Boolean?) -> Unit = {},
    translationState: com.etched.browser.browser.TranslationSession? = null,
    onShowOriginalTranslation: () -> Unit = {},
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    val displayUrl = translationState?.originalUrl?.takeIf { it.isNotBlank() } ?: state.url
    val compactDisplay = UrlParser.formatCompactDisplay(displayUrl, extensions)
    val host = if (compactDisplay.isExtensionPage) {
        compactDisplay.primaryText
    } else {
        UrlParser.displayHost(displayUrl).ifBlank { "Current page" }
    }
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
                isExtensionPage = compactDisplay.isExtensionPage,
                events = blockedEvents,
                customRules = customRules,
                isAllowlisted = isAllowlisted,
                glassEnabled = glassEnabled,
                onToggleAllowlist = { onToggleAllowlist(host) },
                onBlockHostRule = onBlockHostRule,
                onAllowHostRule = onAllowHostRule,
                onOpenEtchedShield = onOpenEtchedShield,
            )

            if (translationState?.isTranslated == true) {
                EtchedSection(title = "Translation", glassEnabled = glassEnabled) {
                    val provider = translationState.activeProvider ?: com.etched.browser.engineapi.TranslationProvider.ON_DEVICE
                    val targetName = translationState.toLang?.let {
                        com.etched.browser.engineapi.TranslationLanguages.displayName(it)
                    }.orEmpty()
                    val statusMsg = if (provider == com.etched.browser.engineapi.TranslationProvider.ON_DEVICE) {
                        "Translated on-device ($targetName)"
                    } else {
                        "Translated by ${provider.displayName} — loaded through provider"
                    }
                    Text(
                        text = statusMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Button(
                        onClick = {
                            onShowOriginalTranslation()
                            onBack()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Show original")
                    }
                }
            }

            EtchedSection(title = "Edge-to-Edge Display", glassEnabled = glassEnabled) {
                val edgeSelection = when (edgeToEdgeOverride) {
                    null -> "global"
                    true -> "edge"
                    false -> "safe"
                }
                EtchedSegmented(
                    options = listOf(
                        "global" to "Default",
                        "safe" to "Safe area",
                        "edge" to "Edge-to-edge",
                    ),
                    selected = edgeSelection,
                    onSelect = { picked ->
                        onSetEdgeToEdgeOverride(
                            when (picked) {
                                "edge" -> true
                                "safe" -> false
                                else -> null
                            },
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when (edgeSelection) {
                        "edge" -> "This site may draw under the status bar. Sites that use env(safe-area-inset-*) get the real inset."
                        "safe" -> "This site always starts below the status bar and cutout, even if edge-to-edge is allowed globally."
                        else -> "Follows the global Edge-to-edge websites setting (safe area by default)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            EtchedCard(glassEnabled = glassEnabled, onClick = onClearSiteData, onClickLabel = "Clear Site Data") {
                Text(
                    text = when {
                        compactDisplay.isExtensionPage -> "Extension page"
                        translationState?.isTranslated == true &&
                            translationState.activeProvider == com.etched.browser.engineapi.TranslationProvider.YANDEX ->
                            "Translated via Yandex proxy (HTTPS to proxy)"
                        state.isSecure -> "Connection is secure (HTTPS)"
                        else -> "Connection is not secure"
                    },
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
                    ClearDataOption.CACHE -> "Cache & site icons"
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
    syncState: com.etched.browser.browser.sync.SyncUiState = com.etched.browser.browser.sync.SyncUiState(),
    syncCallbacks: ShellSyncCallbacks = ShellSyncCallbacks(),
    onImportBookmarks: () -> Unit = {},
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var uBlockStatus by remember { mutableStateOf("Tap") }
    val scheme = MaterialTheme.colorScheme
    val totalSteps = 4

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = step > 0,
    ) {
        step--
    }

    EtchedPage(
        title = "Welcome",
        glassEnabled = glassEnabled,
        showHeader = false,
        scrollEnabled = false,
        onBack = if (step > 0) ({ step-- }) else null,
    ) {
        val hazeState = LocalEtchedPageHazeState.current

        // Top navigation & progress indicator row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier.width(80.dp).height(48.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (step > 0) {
                    GlassSurface(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        shape = CircleShape,
                        blurRadius = 36.dp,
                        elevated = true,
                        innerModifier = Modifier.etchedClickable(CircleShape, onClickLabel = "Back") { step-- },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SolarIcon(
                                icon = SolarIcons.LINEAR_BACK,
                                contentDescription = "Back",
                                tint = scheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(totalSteps) { idx ->
                    val active = idx == step
                    Box(
                        modifier = Modifier
                            .width(if (active) 28.dp else 8.dp)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) scheme.primary
                                else scheme.onSurfaceVariant.copy(alpha = 0.28f),
                            ),
                    )
                }
            }

            Box(
                modifier = Modifier.width(80.dp).height(48.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (step < totalSteps - 1) {
                    GlassSurface(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        shape = CircleShape,
                        blurRadius = 32.dp,
                        innerModifier = Modifier.etchedClickable(CircleShape, onClickLabel = "Skip onboarding") {
                            onFinish()
                        },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Vertically centered hero + unique feature showcase
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (step) {
                0 -> {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_etched_logo),
                            contentDescription = "Etched",
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(scheme.primary),
                            modifier = Modifier.size(60.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Etched",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Frosted-glass GeckoView browser built for Material You.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    EtchedStatusChip(
                        text = "GeckoView 162 · Extensions · Zero Telemetry",
                        tone = EtchedChipTone.PRIMARY,
                        horizontalPaddingDp = 14,
                        verticalPaddingDp = 6,
                    )
                    Spacer(Modifier.height(22.dp))
                    EtchedSection(
                        title = "What makes Etched different",
                        glassEnabled = glassEnabled,
                    ) {
                        EtchedRow(
                            icon = SolarIcons.SHIELD,
                            title = "Etched Shield & DoH",
                            summary = "EasyList filtering, GitHub blocklists & Permission Radar",
                        )
                        EtchedRow(
                            icon = SolarIcons.EXTENSIONS,
                            title = "Firefox Add-ons (AMO)",
                            summary = "Install uBlock Origin, Dark Reader & custom .xpi files",
                        )
                        EtchedRow(
                            icon = SolarIcons.PIP,
                            title = "Frosted Glass & Media",
                            summary = "Translucent pills, Cover Flow tabs, Link Peek & PiP",
                        )
                    }
                }
                1 -> {
                    OnboardingRestoreStep(
                        syncState = syncState,
                        callbacks = syncCallbacks,
                        glassEnabled = glassEnabled,
                        onImportBookmarks = onImportBookmarks,
                        onStartFresh = { step = 2 },
                        onRestoreComplete = { step = 2 },
                    )
                }
                2 -> {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.SHIELD,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Privacy & Add-ons",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Built-in protection works locally before pages even load.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    EtchedSection(title = "Protection & extensions", glassEnabled = glassEnabled) {
                        EtchedRow(
                            icon = SolarIcons.SHIELD,
                            title = "Tracking Protection Active",
                            summary = "Standard ETP, GPC & HTTPS-Only ready",
                        )
                        EtchedRow(
                            icon = SolarIcons.LOCK,
                            title = "Etched XT Built-ins Ready",
                            summary = "Etched Shield & Media Bridge enabled",
                        )
                        EtchedRow(
                            icon = SolarIcons.EXTENSIONS,
                            title = "Install uBlock Origin",
                            summary = "Wide-spectrum content blocker from AMO",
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
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_etched_logo),
                            contentDescription = "Etched",
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(scheme.primary),
                            modifier = Modifier.size(46.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "You're all set!",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Master Etched's gesture shell and signature features.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    EtchedSection(title = "Signature gestures & tools", glassEnabled = glassEnabled) {
                        EtchedRow(
                            icon = SolarIcons.SEARCH,
                            title = "Gesture Pill Bar",
                            summary = "Swipe pill left/right for tabs, or up for Tab Switcher",
                        )
                        EtchedRow(
                            icon = SolarIcons.UNDO,
                            title = "6s Undo & Reopen",
                            summary = "Long-press tab count to restore recently closed tabs",
                        )
                        EtchedRow(
                            icon = SolarIcons.TABS,
                            title = "Link Peek & Reader",
                            summary = "Long-press any link to preview; strip clutter in Command Sheet",
                        )
                        EtchedRow(
                            icon = SolarIcons.SUN,
                            title = "Live Material You Glass",
                            summary = "Wallpaper-matched frosted tint with auto-hide scrolling",
                        )
                    }
                }
            }
        }

        // Bottom primary CTA
        Button(
            onClick = { if (step < totalSteps - 1) step++ else onFinish() },
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Text(
                text = if (step == 0) "Get Started" else if (step < totalSteps - 1) "Continue" else "Start Browsing",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}
