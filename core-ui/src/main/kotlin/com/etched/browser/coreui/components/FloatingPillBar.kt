// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState

/**
 * Floating bottom glass pill with M3 Expressive wavy progress indicator,
 * swipe gestures (left/right tab, up switcher, down menu), and tap/long-press equivalents.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingPillBar(
    url: String,
    tabCount: Int,
    isSecure: Boolean,
    isLoading: Boolean,
    progress: Int,
    isPrivate: Boolean,
    hazeState: HazeState?,
    hasHazeSource: Boolean = false,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onOpenTabSwitcher: () -> Unit,
    onLongPressTabs: () -> Unit,
    onOpenOmnibox: () -> Unit,
    onOpenMenu: () -> Unit,
    onNewTab: () -> Unit,
    onSwipeTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Left: Tab count button (long-press reopens closed tab)
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = RoundedCornerShape(18.dp),
            hasHazeSource = hasHazeSource,
            elevated = true,
            modifier = Modifier
                .size(48.dp)
                .combinedClickable(
                    onClick = onOpenTabSwitcher,
                    onLongClick = onLongPressTabs,
                    onClickLabel = "Open Tabs",
                    onLongClickLabel = "Reopen closed tab",
                ),
        ) {
            Box(modifier = Modifier.align(Alignment.Center)) {
                Text(
                    text = tabCount.coerceAtLeast(1).toString(),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Center: Floating glass pill with swipe gestures & M3 Expressive wavy progress
        var dragX by remember { mutableFloatStateOf(0f) }
        var dragY by remember { mutableFloatStateOf(0f) }

        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            elevated = true,
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                        },
                        onDrag = { _, amount ->
                            dragX += amount.x
                            dragY += amount.y
                        },
                        onDragEnd = {
                            val threshold = 70f
                            when {
                                kotlin.math.abs(dragX) > threshold && kotlin.math.abs(dragX) > kotlin.math.abs(dragY) -> {
                                    onSwipeTab(if (dragX < 0) 1 else -1)
                                }
                                dragY < -threshold -> onOpenTabSwitcher()
                                dragY > threshold -> onOpenMenu()
                            }
                        },
                    )
                }
                .combinedClickable(onClick = onOpenOmnibox, onClickLabel = "Search or enter URL"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (isLoading && progress in 1..99) {
                    LinearWavyProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        icon = if (isPrivate) SolarIcons.PRIVATE else SolarIcons.SHIELD,
                        contentDescription = if (isPrivate) "Private tab" else "Tracking protection",
                        tint = if (isSecure) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = UrlParser.displayHost(url),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onOpenMenu, modifier = Modifier.size(44.dp)) {
                        SolarIcon(
                            icon = SolarIcons.MENU,
                            contentDescription = "Command sheet",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Right: New Tab button
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            elevated = true,
            modifier = Modifier
                .size(48.dp)
                .combinedClickable(onClick = onNewTab, onClickLabel = "New Tab"),
        ) {
            Box(modifier = Modifier.align(Alignment.Center)) {
                SolarIcon(
                    icon = SolarIcons.ADD,
                    contentDescription = "New Tab",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
