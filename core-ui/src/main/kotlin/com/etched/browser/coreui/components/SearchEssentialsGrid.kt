// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.browser.SearchEssentialItem
import com.etched.browser.browser.SearchEssentialsRules
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.theme.EtchedUiTokens

private val EssentialTileShape = RoundedCornerShape(16.dp)

/**
 * Balanced grid of search essentials (up to 5 columns per row) used above the omnibox
 * before typing and inside Search settings. Uses tonal surfaces only (zero dashed outlines).
 */
@Composable
fun SearchEssentialsGrid(
    essentials: List<SearchEssentialItem>,
    faviconStateFor: (String) -> FaviconLoadState,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    showsAddTile: Boolean = false,
    onOpen: (SearchEssentialItem) -> Unit = {},
    onAdd: () -> Unit = {},
    onRename: ((SearchEssentialItem) -> Unit)? = null,
    onMove: ((SearchEssentialItem, Int) -> Unit)? = null,
    onRemove: ((SearchEssentialItem) -> Unit)? = null,
) {
    val cells: List<SearchEssentialItem?> = essentials + if (showsAddTile) listOf(null) else emptyList()
    val columns = SearchEssentialsRules.columnCount(cells.size)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        for (row in cells.chunked(columns)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                for (cell in row) {
                    Box(Modifier.weight(1f)) {
                        if (cell == null) {
                            TonalAddTile(onAdd = onAdd)
                        } else {
                            SearchEssentialTile(
                                essential = cell,
                                faviconState = faviconStateFor(cell.url),
                                isFirst = essentials.firstOrNull()?.id == cell.id,
                                isLast = essentials.lastOrNull()?.id == cell.id,
                                onOpen = { onOpen(cell) },
                                onRename = onRename?.let { { it(cell) } },
                                onMove = onMove?.let { move -> { offset -> move(cell, offset) } },
                                onRemove = onRemove?.let { { it(cell) } },
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SearchEssentialTile(
    essential: SearchEssentialItem,
    faviconState: FaviconLoadState,
    isFirst: Boolean,
    isLast: Boolean,
    onOpen: () -> Unit,
    onRename: (() -> Unit)?,
    onMove: ((Int) -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = essential.isCustom && (onRename != null || onMove != null || onRemove != null)

    Box {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = EtchedUiTokens.LargeControlHeight)
                .clip(EssentialTileShape)
                .background(scheme.surfaceContainerHighest)
                .etchedCombinedClickable(
                    shape = EssentialTileShape,
                    onClickLabel = essential.displayTitle,
                    onLongClick = if (hasMenu) ({ menuOpen = true }) else null,
                    onClick = onOpen,
                )
                .semantics { contentDescription = essential.displayTitle },
            contentAlignment = Alignment.Center,
        ) {
            FaviconImage(
                state = faviconState,
                size = EtchedUiTokens.MediumControlIconSize,
                fallback = {
                    Text(
                        text = essential.initial,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                    )
                },
            )
        }
        EtchedAnchoredMenu(
            expanded = menuOpen,
            items = buildList {
                if (onRename != null) {
                    add(EtchedMenuOption("rename", "Rename", SolarIcons.OUTLINE_EDIT) { onRename() })
                }
                if (onMove != null) {
                    if (!isFirst) {
                        add(EtchedMenuOption("move_left", "Move left", SolarIcons.LINEAR_BACK) { onMove(-1) })
                    }
                    if (!isLast) {
                        add(EtchedMenuOption("move_right", "Move right", SolarIcons.LINEAR_FORWARD) { onMove(1) })
                    }
                }
                if (onRemove != null) {
                    add(EtchedMenuOption("remove", "Remove", SolarIcons.OUTLINE_TRASH, isDestructive = true) { onRemove() })
                }
            },
            onDismiss = { menuOpen = false },
        )
    }
}

/** Tonal add tile replacing the dashed outline button. */
@Composable
private fun TonalAddTile(onAdd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.LargeControlHeight)
            .clip(EssentialTileShape)
            .background(scheme.primaryContainer.copy(alpha = 0.55f))
            .etchedClickable(
                shape = EssentialTileShape,
                onClickLabel = "Add essential",
                onClick = onAdd,
            )
            .semantics { contentDescription = "Add essential" },
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = SolarIcons.OUTLINE_ADD,
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
        )
    }
}
