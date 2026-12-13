// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState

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
    snapshot: Bitmap?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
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
    var showOverflow by remember { mutableStateOf(false) }
    var showRecentlyClosed by remember { mutableStateOf(false) }
    var showArchive by remember(initialShowArchive) { mutableStateOf(initialShowArchive) }

    BackHandler(enabled = showRecentlyClosed || showArchive) {
        showRecentlyClosed = false
        showArchive = false
    }

    val filtered = remember(tabs, privateFilter, searchQuery) {
        val q = searchQuery.trim()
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

    EtchedTheme(settings = settings, isPrivate = privateFilter, syncSystemBars = true) {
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
                    Box {
                        GlassIconButton(
                            icon = SolarIcons.MENU,
                            contentDescription = "More",
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            onClick = { showOverflow = true },
                        )
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                text = { Text("Recently Closed (${closedTabs.size})") },
                                onClick = {
                                    showOverflow = false
                                    showRecentlyClosed = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Archive (${archivedTabs.size})") },
                                onClick = {
                                    showOverflow = false
                                    showArchive = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("New Private Tab") },
                                onClick = {
                                    showOverflow = false
                                    onNewTab(true)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Close All Tabs", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showOverflow = false
                                    onCloseAllTabs(privateFilter)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = {
                                    showOverflow = false
                                    onOpenSettings()
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = SolarIcons.CLOSE,
                        contentDescription = "Close Tabs",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onClick = onCloseSwitcher,
                    )
                }

            if (undoTab != null) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Closed ${undoTab.title}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onUndoClose) {
                            Text("Undo", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showRecentlyClosed -> {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                TextButton(onClick = { showRecentlyClosed = false }) { Text("← Back to Tabs") }
                            }
                            items(closedTabs.reversed(), key = { it.record.id }) { closed ->
                                GlassSurface(hazeState, glassEnabled, glassIntensity, RoundedCornerShape(18.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onReopenClosed(closed.record.id)
                                                showRecentlyClosed = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(SolarIcons.UNDO, null, modifier = Modifier.size(18.dp))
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
                                GlassSurface(hazeState, glassEnabled, glassIntensity, RoundedCornerShape(18.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onRestoreArchived(item.id)
                                                showArchive = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(SolarIcons.ARCHIVE, null, modifier = Modifier.size(18.dp))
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
                                if (privateFilter) "No Private Tabs" else "No Open Tabs",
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
                    layoutMode == TabLayoutMode.GRID -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filtered, key = { it.id }) { tab ->
                                TabCard(
                                    tab = tab,
                                    isSelected = tab.id == selectedTabId,
                                    isGrid = true,
                                    thumbnail = thumbnailProvider(tab.id),
                                    hazeState = hazeState,
                                    glassEnabled = glassEnabled,
                                    onSelect = { onSelectTab(tab.id) },
                                    onClose = { onCloseTab(tab.id) },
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
                                        hazeState = hazeState,
                                        glassEnabled = glassEnabled,
                                        onSelect = { onSelectTab(tab.id) },
                                        onClose = { onCloseTab(tab.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Dock: [Private Toggle] [Search Tabs] [+]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    blurRadius = 38.dp,
                    elevated = true,
                    showBorder = true,
                    modifier = Modifier
                        .size(48.dp)
                        .etchedClickable(CircleShape, onClickLabel = "Toggle Private Tabs") {
                            privateFilter = !privateFilter
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (privateFilter) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                                else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            SolarIcons.PRIVATE,
                            "Toggle Private Tabs",
                            tint = if (privateFilter) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    blurRadius = 38.dp,
                    elevated = true,
                    showBorder = true,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SolarIcon(
                            SolarIcons.SEARCH,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (searchQuery.isEmpty()) {
                                    Text("Search Tabs", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                inner()
                            },
                        )
                    }
                }

                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    blurRadius = 38.dp,
                    elevated = true,
                    showBorder = true,
                    modifier = Modifier
                        .size(48.dp)
                        .etchedClickable(CircleShape, onClickLabel = "New Tab") {
                            onNewTab(privateFilter)
                        },
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SolarIcon(SolarIcons.ADD, "New Tab", modifier = Modifier.size(22.dp))
                    }
                }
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
    thumbnail: Bitmap?,
    hazeState: HazeState,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)

    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = isSelected,
        modifier = Modifier
            .fillMaxWidth()
            .etchedClickable(shape, onClick = onSelect),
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
                        .size(34.dp)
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
            val previewHeight = if (isGrid) 140.dp else 172.dp
            if (thumbnail != null && !thumbnail.isRecycled) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(previewHeight)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isGrid) 100.dp else 96.dp)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = if (tab.isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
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
