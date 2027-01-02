// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.UrlParser

internal fun bookmarkFolders(bookmarks: List<BookmarkRecord>): List<String> =
    bookmarks.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()

internal fun filterBookmarks(
    bookmarks: List<BookmarkRecord>,
    folderFilter: String?,
    query: String,
): List<BookmarkRecord> {
    val trimmed = query.trim()
    return bookmarks.filter { bookmark ->
        val matchesFolder = folderFilter == null || bookmark.folder == folderFilter
        val matchesQuery = trimmed.isEmpty() ||
            bookmark.title.contains(trimmed, ignoreCase = true) ||
            bookmark.url.contains(trimmed, ignoreCase = true)
        matchesFolder && matchesQuery
    }
}

/**
 * Full-screen frosted-glass Bookmarks page matching Etched XT's layout and spacing.
 */
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkRecord>,
    glassEnabled: Boolean,
    faviconFor: (String) -> Bitmap?,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onRenameBookmark: (String, String) -> Unit,
    onSetBookmarkFolder: (String, String) -> Unit,
    onImportBookmarks: () -> Unit = {},
    onExportBookmarks: () -> Unit = {},
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    // null = all folders, "" = unsorted
    var folderFilter by remember { mutableStateOf<String?>(null) }
    var editingBookmarkUrl by remember { mutableStateOf<String?>(null) }
    var editingBookmarkTitle by remember { mutableStateOf("") }
    var editingBookmarkFolder by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    val folders = remember(bookmarks) { bookmarkFolders(bookmarks) }
    val filtered = remember(bookmarks, folderFilter, query) {
        filterBookmarks(bookmarks, folderFilter, query)
    }

    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val useBookmarkGrid = com.etched.browser.browser.EtchedAdaptiveLayout.shouldUseBookmarkGrid(windowInfo)

    EtchedPage(
        title = "Bookmarks",
        glassEnabled = glassEnabled,
        scrollEnabled = false,
        horizontalContentPadding = 0.dp,
        applyImePadding = true,
        maxContentWidth = androidx.compose.ui.unit.Dp.Unspecified,
        trailingAction = {
            Box {
                EtchedRoundButton(
                    icon = SolarIcons.OUTLINE_MENU_VERTICAL,
                    contentDescription = "Bookmark options",
                    tier = ControlTier.MEDIUM,
                    onClick = { menuOpen = true },
                )
                EtchedAnchoredMenu(
                    expanded = menuOpen,
                    items = listOf(
                        EtchedMenuOption("import", "Import bookmarks", SolarIcons.DOWNLOAD) {
                            onImportBookmarks()
                        },
                        EtchedMenuOption("export", "Export bookmarks", SolarIcons.COPY) {
                            onExportBookmarks()
                        },
                    ),
                    onDismiss = { menuOpen = false },
                )
            }
        },
        onBack = onBack,
    ) {
        EtchedTonalField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search bookmarks",
            leadingIcon = SolarIcons.SEARCH,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                .padding(horizontal = EtchedUiTokens.ScreenMargin)
                .semantics { contentDescription = "Search bookmarks" },
        )

        if (folders.isNotEmpty()) {
            EtchedControlRow(
                tier = ControlTier.SMALL,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = EtchedUiTokens.ScreenMargin),
            ) {
                (listOf<String?>(null, "") + folders).forEach { folder ->
                    val active = folderFilter == folder
                    EtchedGlassChip(
                        label = when (folder) {
                            null -> "All"
                            "" -> "Unsorted"
                            else -> folder
                        },
                        containerColor = if (active) {
                            scheme.primaryContainer
                        } else {
                            scheme.surfaceContainerHighest.copy(alpha = 0.6f)
                        },
                        contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        selected = active,
                        onClick = { folderFilter = folder },
                    )
                }
            }
        }

        if (useBookmarkGrid && bookmarks.isNotEmpty() && filtered.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(
                    minSize = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.AdaptiveGridCellMin,
                ),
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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                gridItems(items = filtered, key = { it.url }) { bookmark ->
                    val isEditing = editingBookmarkUrl == bookmark.url
                    val icon = remember(bookmark.url) { faviconFor(bookmark.url) }
                    BookmarkRow(
                        bookmark = bookmark,
                        showFolderPrefix = bookmark.folder.isNotBlank() && folderFilter == null,
                        icon = icon,
                        folders = folders,
                        glassEnabled = glassEnabled,
                        isEditing = isEditing,
                        editingTitle = editingBookmarkTitle,
                        editingFolder = editingBookmarkFolder,
                        onEditingTitleChange = { editingBookmarkTitle = it },
                        onEditingFolderChange = { editingBookmarkFolder = it },
                        onOpen = { onOpenUrl(bookmark.url) },
                        onToggleEdit = {
                            editingBookmarkUrl = if (isEditing) null else bookmark.url
                            editingBookmarkTitle = bookmark.title
                            editingBookmarkFolder = bookmark.folder
                        },
                        onSaveEdit = {
                            if (editingBookmarkTitle != bookmark.title) {
                                onRenameBookmark(bookmark.url, editingBookmarkTitle)
                            }
                            if (editingBookmarkFolder.trim() != bookmark.folder) {
                                onSetBookmarkFolder(bookmark.url, editingBookmarkFolder)
                            }
                            editingBookmarkUrl = null
                        },
                        onDelete = { onDeleteBookmark(bookmark.url) },
                    )
                }
            }
        } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                .weight(1f),
            contentPadding = PaddingValues(
                start = EtchedUiTokens.ScreenMargin,
                end = EtchedUiTokens.ScreenMargin,
                top = 8.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                bookmarks.isEmpty() -> {
                    item(key = "empty_state") {
                        EtchedCard(glassEnabled = glassEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(EtchedUiTokens.ListThumbSize)
                                        .clip(CircleShape)
                                        .background(scheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.BOOKMARK,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No bookmarks yet",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Sites you bookmark will appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                filtered.isEmpty() -> {
                    item(key = "no_results_state") {
                        val hasQuery = query.isNotBlank()
                        EtchedCard(glassEnabled = glassEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(EtchedUiTokens.ListThumbSize)
                                        .clip(CircleShape)
                                        .background(scheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.SEARCH,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No matching bookmarks",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (hasQuery) {
                                            "No bookmarks match \"$query\"."
                                        } else {
                                            "No bookmarks in this folder."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                    .clip(CircleShape)
                                    .etchedClickable(
                                        CircleShape,
                                        onClickLabel = if (hasQuery) "Clear search" else "Show all bookmarks",
                                    ) {
                                        if (hasQuery) {
                                            query = ""
                                        } else {
                                            folderFilter = null
                                        }
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (hasQuery) "Clear search" else "Show all bookmarks",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.primary,
                                )
                            }
                        }
                    }
                }
                else -> {
                    items(items = filtered, key = { it.url }) { bookmark ->
                        val isEditing = editingBookmarkUrl == bookmark.url
                        val icon = remember(bookmark.url) { faviconFor(bookmark.url) }
                        BookmarkRow(
                            bookmark = bookmark,
                            showFolderPrefix = bookmark.folder.isNotBlank() && folderFilter == null,
                            icon = icon,
                            folders = folders,
                            glassEnabled = glassEnabled,
                            isEditing = isEditing,
                            editingTitle = editingBookmarkTitle,
                            editingFolder = editingBookmarkFolder,
                            onEditingTitleChange = { editingBookmarkTitle = it },
                            onEditingFolderChange = { editingBookmarkFolder = it },
                            onOpen = { onOpenUrl(bookmark.url) },
                            onToggleEdit = {
                                editingBookmarkUrl = if (isEditing) null else bookmark.url
                                editingBookmarkTitle = bookmark.title
                                editingBookmarkFolder = bookmark.folder
                            },
                            onSaveEdit = {
                                if (editingBookmarkTitle != bookmark.title) {
                                    onRenameBookmark(bookmark.url, editingBookmarkTitle)
                                }
                                if (editingBookmarkFolder.trim() != bookmark.folder) {
                                    onSetBookmarkFolder(bookmark.url, editingBookmarkFolder)
                                }
                                editingBookmarkUrl = null
                            },
                            onDelete = { onDeleteBookmark(bookmark.url) },
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun BookmarkRow(
    bookmark: BookmarkRecord,
    showFolderPrefix: Boolean,
    icon: Bitmap?,
    folders: List<String>,
    glassEnabled: Boolean,
    isEditing: Boolean,
    editingTitle: String,
    editingFolder: String,
    onEditingTitleChange: (String) -> Unit,
    onEditingFolderChange: (String) -> Unit,
    onOpen: () -> Unit,
    onToggleEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val host = UrlParser.displayHost(bookmark.url)
    val subtitle = if (showFolderPrefix) "${bookmark.folder} · $host" else host
    EtchedCard(
        glassEnabled = glassEnabled,
        verticalPadding = 14.dp,
        onClick = if (!isEditing) onOpen else null,
        onClickLabel = if (!isEditing) "Open ${bookmark.title}" else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.ListThumbSize)
                    .clip(CircleShape)
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null && !icon.isRecycled) {
                    Image(
                        bitmap = icon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(EtchedUiTokens.MediumControlIconSize)
                            .clip(RoundedCornerShape(EtchedUiTokens.FaviconCornerRadius)),
                    )
                } else {
                    SolarIcon(
                        icon = SolarIcons.BOOKMARK,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EtchedRoundButton(
                icon = SolarIcons.OUTLINE_EDIT,
                contentDescription = "Edit bookmark",
                tier = ControlTier.SMALL,
                contentColor = scheme.onSurfaceVariant,
                onClick = onToggleEdit,
            )
            EtchedRoundButton(
                icon = SolarIcons.OUTLINE_TRASH,
                contentDescription = "Delete bookmark",
                tier = ControlTier.SMALL,
                contentColor = scheme.error,
                onClick = onDelete,
            )
        }
        if (isEditing) {
            Spacer(Modifier.height(10.dp))
            EtchedTonalField(
                value = editingTitle,
                onValueChange = onEditingTitleChange,
                placeholder = "Name",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            EtchedControlRow(
                tier = ControlTier.SMALL,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtchedTonalField(
                    value = editingFolder,
                    onValueChange = onEditingFolderChange,
                    placeholder = "Folder (empty = unsorted)",
                    modifier = Modifier.weight(1f),
                )
                EtchedActionPill(
                    label = "Save",
                    tier = ControlTier.SMALL,
                    style = EtchedPillStyle.TONAL,
                    onClick = onSaveEdit,
                )
            }
            if (folders.isNotEmpty()) {
                EtchedControlRow(
                    tier = ControlTier.SMALL,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                ) {
                    folders.forEach { folder ->
                        EtchedGlassChip(
                            label = folder,
                            containerColor = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                            contentColor = scheme.primary,
                            onClick = { onEditingFolderChange(folder) },
                        )
                    }
                }
            }
        }
    }
}
