// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.SplitPane
import com.etched.browser.browser.SplitViewState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons

/**
 * Dual-pane Split View container with draggable/snappable divider.
 * Side-by-side in landscape, top-bottom in portrait.
 */
@Composable
fun SplitViewLayout(
    splitState: SplitViewState,
    onFocusPane: (SplitPane) -> Unit,
    onRatioChange: (Float) -> Unit,
    onRatioSettle: () -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
    primaryContent: @Composable () -> Unit,
    secondaryContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background),
    ) {
        val isLandscape = maxWidth > maxHeight
        val dividerDp = 14.dp
        val totalSpanPx = with(density) {
            ((if (isLandscape) maxWidth else maxHeight) - dividerDp).toPx().coerceAtLeast(1f)
        }
        val ratio = splitState.ratio.coerceIn(0.2f, 0.8f)

        if (isLandscape) {
            Row(modifier = Modifier.fillMaxSize()) {
                SplitPaneBox(
                    focused = splitState.focusedPane == SplitPane.PRIMARY,
                    onFocus = { onFocusPane(SplitPane.PRIMARY) },
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(ratio),
                    content = primaryContent,
                )
                SplitDividerBar(
                    isLandscape = true,
                    totalSpanPx = totalSpanPx,
                    currentRatio = ratio,
                    onRatioChange = onRatioChange,
                    onRatioSettle = onRatioSettle,
                    onSwapPanes = onSwapPanes,
                    onExitSplit = onExitSplit,
                )
                SplitPaneBox(
                    focused = splitState.focusedPane == SplitPane.SECONDARY,
                    onFocus = { onFocusPane(SplitPane.SECONDARY) },
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f - ratio),
                    content = secondaryContent,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                SplitPaneBox(
                    focused = splitState.focusedPane == SplitPane.PRIMARY,
                    onFocus = { onFocusPane(SplitPane.PRIMARY) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(ratio),
                    content = primaryContent,
                )
                SplitDividerBar(
                    isLandscape = false,
                    totalSpanPx = totalSpanPx,
                    currentRatio = ratio,
                    onRatioChange = onRatioChange,
                    onRatioSettle = onRatioSettle,
                    onSwapPanes = onSwapPanes,
                    onExitSplit = onExitSplit,
                )
                SplitPaneBox(
                    focused = splitState.focusedPane == SplitPane.SECONDARY,
                    onFocus = { onFocusPane(SplitPane.SECONDARY) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f - ratio),
                    content = secondaryContent,
                )
            }
        }
    }
}

@Composable
private fun SplitPaneBox(
    focused: Boolean,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    onFocus()
                    tryAwaitRelease()
                })
            },
    ) {
        content()
        if (focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .width(36.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}

@Composable
private fun SplitDividerBar(
    isLandscape: Boolean,
    totalSpanPx: Float,
    currentRatio: Float,
    onRatioChange: (Float) -> Unit,
    onRatioSettle: () -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val barModifier = if (isLandscape) {
        Modifier
            .width(14.dp)
            .fillMaxHeight()
    } else {
        Modifier
            .height(14.dp)
            .fillMaxWidth()
    }
    Box(
        modifier = barModifier
            .pointerInput(isLandscape, totalSpanPx, currentRatio) {
                detectDragGestures(
                    onDragEnd = { onRatioSettle() },
                    onDragCancel = { onRatioSettle() },
                ) { change, dragAmount ->
                    change.consume()
                    val delta = if (isLandscape) dragAmount.x else dragAmount.y
                    onRatioChange(currentRatio + delta / totalSpanPx)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onRatioChange(0.5f) })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isLandscape) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Swap panes", onClick = onSwapPanes),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(SolarIcons.RELOAD, "Swap", tint = scheme.onSurfaceVariant, modifier = Modifier.size(10.dp))
                }
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.55f)),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Exit split view", onClick = onExitSplit),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(SolarIcons.CLOSE, "Exit split", tint = scheme.onSurfaceVariant, modifier = Modifier.size(10.dp))
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Swap panes", onClick = onSwapPanes),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(SolarIcons.RELOAD, "Swap", tint = scheme.onSurfaceVariant, modifier = Modifier.size(10.dp))
                }
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.55f)),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Exit split view", onClick = onExitSplit),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(SolarIcons.CLOSE, "Exit split", tint = scheme.onSurfaceVariant, modifier = Modifier.size(10.dp))
                }
            }
        }
    }
}
