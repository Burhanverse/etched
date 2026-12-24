// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.etched.browser.browser.CommandSheetLayout
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import kotlinx.coroutines.launch

/** Runtime rendering descriptor for one registered `CommandSheet` tile. */
internal data class CommandTileBinding(
    val id: String,
    val label: String,
    val icon: SolarIcons,
    val enabled: Boolean = true,
    val isToggle: Boolean = false,
    val checked: Boolean = false,
    val contentDescription: String = label,
    val onActivate: () -> Unit,
)

private val GRID_TILE_HEIGHT = 80.dp
private val GRID_ROW_GAP = 10.dp
private val GRID_FIXED_HEIGHT = GRID_TILE_HEIGHT * 2 + GRID_ROW_GAP

/**
 * Fixed-height, horizontally paged 4x2 tile grid with ColorOS-style Edit Mode:
 * - Same exact height on every page (never jumps during swipes).
 * - Long-press or Edit button enters edit mode; drag reorders with live shifting, haptics,
 *   and automatic edge page flipping.
 * - Full non-drag TalkBack controls (Move left/right/to page, Remove, Add).
 * - Protected tiles (`settings`) show no remove badge and can never be lost.
 * - Unavailable tiles stay in place dimmed (`alpha = 0.38f`) so positions never jump.
 */
@Composable
internal fun CommandSheetPagedGrid(
    layout: CommandSheetLayout,
    bindings: Map<String, CommandTileBinding>,
    editMode: Boolean,
    allowEdit: Boolean = true,
    onEnterEditMode: () -> Unit,
    onExitEditMode: () -> Unit,
    onLayoutChange: (CommandSheetLayout) -> Unit,
    onResetLayout: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val animationsEnabled = rememberAnimationsEnabled()
    val pageCount = layout.pages.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    var draggingTileId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedForA11y by remember(editMode) { mutableStateOf<String?>(null) }
    var lastEdgeFlipMs by remember { mutableStateOf(0L) }
    val density = LocalDensity.current

    LaunchedEffect(pageCount) {
        if (pagerState.currentPage >= pageCount) {
            pagerState.scrollToPage((pageCount - 1).coerceAtLeast(0))
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Edit mode header bar (Done / Reset / Add page / Delete empty page)
        AnimatedVisibility(
            visible = editMode,
            enter = if (animationsEnabled) fadeIn(tween(160)) + expandVertically() else fadeIn(tween(0)),
            exit = if (animationsEnabled) fadeOut(tween(120)) + shrinkVertically() else fadeOut(tween(0)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Edit tiles",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (layout.pages.size < CommandSheetLayout.MAX_PAGES) {
                    CompactEditPill(label = "+ Page") {
                        val next = layout.addPage()
                        onLayoutChange(next)
                        scope.launch { pagerState.animateScrollToPage(next.pages.lastIndex) }
                    }
                }
                val curPage = pagerState.currentPage.coerceIn(0, layout.pages.lastIndex)
                if (layout.pages.size > 1 && layout.pages[curPage].isEmpty()) {
                    CompactEditPill(label = "Del page") {
                        onLayoutChange(layout.deleteEmptyPage(curPage))
                    }
                }
                CompactEditPill(label = "Reset") {
                    selectedForA11y = null
                    onResetLayout()
                }
                CompactEditPill(label = "Done", primary = true) {
                    selectedForA11y = null
                    onExitEditMode()
                }
            }
        }

        // Fixed-height horizontal pager (same exact height on every page).
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = draggingTileId == null,
            modifier = Modifier
                .fillMaxWidth()
                .height(GRID_FIXED_HEIGHT)
                .onSizeChanged { gridSize = it },
        ) { pageIndex ->
            val pageIds = layout.pages.getOrNull(pageIndex).orEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GRID_FIXED_HEIGHT)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(GRID_ROW_GAP),
            ) {
                for (row in 0 until CommandSheetLayout.ROWS) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(GRID_TILE_HEIGHT),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (col in 0 until CommandSheetLayout.COLUMNS) {
                            val slotIndex = row * CommandSheetLayout.COLUMNS + col
                            val tileId = pageIds.getOrNull(slotIndex)
                            val binding = tileId?.let { bindings[it] }
                            if (tileId != null && binding != null) {
                                val isDragging = draggingTileId == tileId
                                val isProtected = tileId in CommandSheetLayout.PROTECTED_IDS
                                val isSelected = editMode && selectedForA11y == tileId
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(GRID_TILE_HEIGHT)
                                        .zIndex(if (isDragging) 10f else 0f)
                                        .graphicsLayer {
                                            if (isDragging) {
                                                translationX = dragOffsetX
                                                translationY = dragOffsetY
                                                scaleX = 1.06f
                                                scaleY = 1.06f
                                            }
                                        }
                                        .then(
                                            if (editMode) {
                                                Modifier.pointerInput(tileId, layout, pageIndex, gridSize) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            draggingTileId = tileId
                                                            dragOffsetX = 0f
                                                            dragOffsetY = 0f
                                                            selectedForA11y = tileId
                                                        },
                                                        onDragCancel = {
                                                            draggingTileId = null
                                                            dragOffsetX = 0f
                                                            dragOffsetY = 0f
                                                        },
                                                        onDragEnd = {
                                                            draggingTileId = null
                                                            dragOffsetX = 0f
                                                            dragOffsetY = 0f
                                                        },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragOffsetX += dragAmount.x
                                                            dragOffsetY += dragAmount.y
                                                            val cellW = (gridSize.width - with(density) { 32.dp.toPx() }).coerceAtLeast(1f) / CommandSheetLayout.COLUMNS
                                                            val cellH = with(density) { (GRID_TILE_HEIGHT + GRID_ROW_GAP).toPx() }.coerceAtLeast(1f)
                                                            val curLoc = layout.locate(tileId) ?: return@detectDragGesturesAfterLongPress
                                                            val curCol = curLoc.second % CommandSheetLayout.COLUMNS
                                                            val curRow = curLoc.second / CommandSheetLayout.COLUMNS
                                                            val absX = (curCol + 0.5f) * cellW + dragOffsetX
                                                            val absY = (curRow + 0.5f) * cellH + dragOffsetY
                                                            // Auto page flip at left/right edges while dragging.
                                                            val now = System.currentTimeMillis()
                                                            if (now - lastEdgeFlipMs > 550L) {
                                                                val edgePx = with(density) { 20.dp.toPx() }
                                                                if (absX > gridSize.width - edgePx && curLoc.first < layout.pages.lastIndex) {
                                                                    lastEdgeFlipMs = now
                                                                    val nextPage = curLoc.first + 1
                                                                    val moved = layout.moveTile(tileId, nextPage, 0)
                                                                    onLayoutChange(moved)
                                                                    dragOffsetX = 0f
                                                                    dragOffsetY = 0f
                                                                    scope.launch { pagerState.animateScrollToPage(nextPage) }
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    return@detectDragGesturesAfterLongPress
                                                                } else if (absX < edgePx && curLoc.first > 0) {
                                                                    lastEdgeFlipMs = now
                                                                    val prevPage = curLoc.first - 1
                                                                    val moved = layout.moveTile(tileId, prevPage, layout.pages[prevPage].size)
                                                                    onLayoutChange(moved)
                                                                    dragOffsetX = 0f
                                                                    dragOffsetY = 0f
                                                                    scope.launch { pagerState.animateScrollToPage(prevPage) }
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    return@detectDragGesturesAfterLongPress
                                                                }
                                                            }
                                                            val targetCol = (absX / cellW).toInt().coerceIn(0, CommandSheetLayout.COLUMNS - 1)
                                                            val targetRow = (absY / cellH).toInt().coerceIn(0, CommandSheetLayout.ROWS - 1)
                                                            val targetSlot = (targetRow * CommandSheetLayout.COLUMNS + targetCol)
                                                                .coerceIn(0, (layout.pages[curLoc.first].size - 1).coerceAtLeast(0))
                                                            if (targetSlot != curLoc.second) {
                                                                val moved = layout.moveTile(tileId, curLoc.first, targetSlot)
                                                                onLayoutChange(moved)
                                                                dragOffsetX -= (targetCol - curCol) * cellW
                                                                dragOffsetY -= (targetRow - curRow) * cellH
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        },
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) {
                                    PagedTileItem(
                                        binding = binding,
                                        editMode = editMode,
                                        highlighted = isSelected,
                                        onClick = {
                                            if (editMode) {
                                                selectedForA11y = if (selectedForA11y == tileId) null else tileId
                                            } else if (binding.enabled) {
                                                binding.onActivate()
                                            }
                                        },
                                        onLongClick = if (allowEdit) {
                                            {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!editMode) {
                                                    onEnterEditMode()
                                                }
                                                selectedForA11y = tileId
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    if (editMode && !isProtected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(2.dp)
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(scheme.errorContainer)
                                                .etchedClickable(CircleShape, onClickLabel = "Remove ${binding.label}") {
                                                    if (selectedForA11y == tileId) selectedForA11y = null
                                                    onLayoutChange(layout.removeTile(tileId))
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SolarIcon(
                                                icon = SolarIcons.OUTLINE_CLOSE,
                                                contentDescription = "Remove ${binding.label}",
                                                tint = scheme.onErrorContainer,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(GRID_TILE_HEIGHT),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Page indicator dots
        if (layout.pages.size > 1) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(layout.pages.size) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(width = if (active) 16.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.32f),
                            )
                            .etchedClickable(CircleShape, onClickLabel = "Page ${idx + 1}") {
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            },
                    )
                }
            }
        }

        // Non-drag TalkBack controls for the selected tile in edit mode
        val selId = selectedForA11y
        val selBinding = selId?.let { bindings[it] }
        if (editMode && selId != null && selBinding != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tokens.dockFill)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = selBinding.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CompactEditPill(label = "←") {
                    onLayoutChange(layout.shiftTile(selId, -1))
                }
                CompactEditPill(label = "→") {
                    onLayoutChange(layout.shiftTile(selId, 1))
                }
                if (layout.pages.size > 1) {
                    val loc = layout.locate(selId)
                    val nextPage = if (loc != null) (loc.first + 1) % layout.pages.size else 0
                    CompactEditPill(label = "P${nextPage + 1}") {
                        onLayoutChange(layout.moveTile(selId, nextPage, 0))
                        scope.launch { pagerState.animateScrollToPage(nextPage) }
                    }
                }
                if (selId !in CommandSheetLayout.PROTECTED_IDS) {
                    CompactEditPill(label = "Remove") {
                        selectedForA11y = null
                        onLayoutChange(layout.removeTile(selId))
                    }
                }
            }
        }

        // Available tray in edit mode (removed tiles + newly added update tiles)
        val available = layout.availableIds()
        if (editMode && available.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(tokens.dockFill)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Available",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                val rows = available.chunked(3)
                rows.forEach { rowIds ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowIds.forEach { aid ->
                            val ab = bindings[aid]
                            if (ab != null) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(tokens.tileFill)
                                        .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Add ${ab.label}") {
                                            val updated = layout.addTile(aid, preferredPage = pagerState.currentPage)
                                            onLayoutChange(updated)
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.ADD,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = ab.label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        repeat((3 - rowIds.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedTileItem(
    binding: CommandTileBinding,
    editMode: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val shape = RoundedCornerShape(20.dp)
    val animationsEnabled = rememberAnimationsEnabled()
    val duration = if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0
    val targetFill = when {
        highlighted -> scheme.secondaryContainer
        binding.isToggle && binding.checked -> scheme.primaryContainer
        else -> tokens.tileFill
    }
    val fill by animateColorAsState(targetFill, tween(duration), label = "pagedTileFill")
    val fg by animateColorAsState(
        targetValue = when {
            highlighted -> scheme.onSecondaryContainer
            binding.isToggle && binding.checked -> scheme.onPrimaryContainer
            else -> scheme.onSurface
        },
        animationSpec = tween(duration),
        label = "pagedTileFg",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            highlighted -> scheme.onSecondaryContainer
            binding.isToggle && binding.checked -> scheme.onPrimaryContainer
            else -> scheme.primary
        },
        animationSpec = tween(duration),
        label = "pagedTileIcon",
    )
    val dimAlpha = if (editMode || binding.enabled) 1f else 0.38f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(GRID_TILE_HEIGHT)
            .alpha(dimAlpha)
            .clip(shape)
            .background(fill)
            .semantics {
                contentDescription = binding.contentDescription
                if (binding.isToggle && !editMode) {
                    toggleableState = if (binding.checked) ToggleableState.On else ToggleableState.Off
                    stateDescription = if (binding.checked) "On" else "Off"
                }
            }
            .etchedCombinedClickable(
                shape = shape,
                enabled = editMode || binding.enabled,
                onClickLabel = if (editMode) "Select ${binding.label}" else binding.label,
                onLongClickLabel = if (onLongClick != null) "Edit tiles" else null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SolarIcon(
            icon = binding.icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = binding.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactEditPill(
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (primary) scheme.primary else scheme.surfaceContainerHighest)
            .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = label, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (primary) scheme.onPrimary else scheme.onSurface,
            maxLines = 1,
        )
    }
}
