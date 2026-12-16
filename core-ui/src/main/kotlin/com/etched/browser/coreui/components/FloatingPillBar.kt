// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 4-pill Smart-Launcher-frosted floating bottom bar matching the Etched concept:
 * `[+]  [ (badge) domain ]  [ [count] ]  [⋮]`
 * with perimeter comet + morphing M3 Expressive LoadingIndicator, bounded rounded spring ripples,
 * and swipe gestures on the center pill.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingPillBar(
    url: String,
    tabCount: Int,
    isSecure: Boolean,
    isLoading: Boolean,
    @Suppress("UNUSED_PARAMETER") progress: Int,
    downloadProgress: Float? = null,
    isPrivate: Boolean,
    searchEngineName: String = "DuckDuckGo",
    hazeState: HazeState?,
    hasHazeSource: Boolean = true,
    backdropSnapshot: android.graphics.Bitmap? = null,
    backdropState: GlassBlurState = GlassBlurState.READY,
    isCroppedBackdrop: Boolean = false,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    onOpenTabSwitcher: () -> Unit,
    onLongPressTabs: () -> Unit,
    onOpenOmnibox: () -> Unit,
    onOpenMenu: () -> Unit,
    onNewTab: () -> Unit,
    onSwipeTab: (Int) -> Unit,
    isTopToolbar: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = 12.dp,
                top = if (isTopToolbar) 10.dp else 0.dp,
                end = 12.dp,
                bottom = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 1. Far Left: New Tab (+)
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            backdropSnapshot = backdropSnapshot,
            backdropState = backdropState,
            isCroppedBackdrop = isCroppedBackdrop,
            blurRadius = 38.dp,
            elevated = true,
            innerModifier = Modifier.etchedCombinedClickable(
                shape = CircleShape,
                onClick = onNewTab,
                onClickLabel = "New Tab",
            ),
            modifier = Modifier.size(48.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_ADD,
                    contentDescription = "New Tab",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // 2. Center: High-frost URL / Search Pill with nested initial badge + perimeter comet
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val horizontalThresholdPx = with(density) { 42.dp.toPx() }
        val verticalThresholdPx = with(density) { 30.dp.toPx() }
        val maxDragVisualX = with(density) { 18.dp.toPx() }
        val maxDragVisualY = with(density) { 12.dp.toPx() }
        val pillOffsetX = remember { Animatable(0f) }
        val pillOffsetY = remember { Animatable(0f) }
        val currentOnSwipeTab by rememberUpdatedState(onSwipeTab)
        val currentOnOpenTabSwitcher by rememberUpdatedState(onOpenTabSwitcher)
        val currentOnOpenMenu by rememberUpdatedState(onOpenMenu)
        var dragX by remember { mutableFloatStateOf(0f) }
        var dragY by remember { mutableFloatStateOf(0f) }

        val animationsEnabled = rememberAnimationsEnabled()
        val primary = MaterialTheme.colorScheme.primary
        val tertiary = MaterialTheme.colorScheme.tertiary

        val cometFraction: Float
        val auraAlpha: Float
        if (isLoading && animationsEnabled) {
            val cometTransition = rememberInfiniteTransition(label = "etchedComet")
            cometFraction = cometTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1350, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "cometFraction",
            ).value
            auraAlpha = cometTransition.animateFloat(
                initialValue = 0.08f,
                targetValue = 0.20f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "auraAlpha",
            ).value
        } else {
            cometFraction = 0f
            auraAlpha = if (isLoading) 0.14f else 0f
        }

        val outlinePath = remember { Path() }
        val segPath = remember { Path() }
        val pathMeasure = remember { PathMeasure() }

        val cometModifier = if (isLoading) {
            Modifier.drawWithCache {
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                val strokePx = 2.5.dp.toPx()
                val inset = strokePx / 2f
                outlinePath.reset()
                outlinePath.addRoundRect(
                    RoundRect(
                        left = inset,
                        top = inset,
                        right = size.width - inset,
                        bottom = size.height - inset,
                        cornerRadius = corner,
                    ),
                )
                pathMeasure.setPath(outlinePath, forceClosed = true)
                val totalLen = pathMeasure.length
                val cometBrush = Brush.linearGradient(
                    colors = listOf(primary.copy(alpha = 0.35f), tertiary, primary),
                )
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(
                        color = primary.copy(alpha = auraAlpha),
                        cornerRadius = corner,
                    )
                    if (totalLen > 0f && animationsEnabled) {
                        val segLen = totalLen * 0.26f
                        val start = (cometFraction * totalLen) % totalLen
                        val end = start + segLen
                        segPath.reset()
                        if (end <= totalLen) {
                            pathMeasure.getSegment(start, end, segPath, startWithMoveTo = true)
                        } else {
                            pathMeasure.getSegment(start, totalLen, segPath, startWithMoveTo = true)
                            pathMeasure.getSegment(0f, end - totalLen, segPath, startWithMoveTo = true)
                        }
                        drawPath(path = segPath, brush = cometBrush, style = stroke)
                    }
                }
            }
        } else {
            Modifier
        }

        val isStartPage = url == "about:blank"
        val host = if (isStartPage) "" else UrlParser.displayHost(url)
        val badgeLetter = remember(url, searchEngineName) {
            val source = if (isStartPage) searchEngineName else host
            source.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "E"
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                        },
                        onDrag = { _, amount ->
                            dragX += amount.x
                            dragY += amount.y
                            scope.launch {
                                if (abs(dragX) >= abs(dragY)) {
                                    pillOffsetX.snapTo((dragX * 0.22f).coerceIn(-maxDragVisualX, maxDragVisualX))
                                    pillOffsetY.snapTo(0f)
                                } else {
                                    pillOffsetY.snapTo((dragY * 0.22f).coerceIn(-maxDragVisualY, maxDragVisualY))
                                    pillOffsetX.snapTo(0f)
                                }
                            }
                        },
                        onDragEnd = {
                            val dx = dragX
                            val dy = dragY
                            dragX = 0f
                            dragY = 0f
                            scope.launch {
                                pillOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            scope.launch {
                                pillOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            when {
                                abs(dx) > horizontalThresholdPx && abs(dx) >= abs(dy) -> {
                                    currentOnSwipeTab(if (dx < 0) 1 else -1)
                                }
                                dy < -verticalThresholdPx && abs(dy) > abs(dx) -> currentOnOpenTabSwitcher()
                                dy > verticalThresholdPx && abs(dy) > abs(dx) -> currentOnOpenMenu()
                            }
                        },
                        onDragCancel = {
                            dragX = 0f
                            dragY = 0f
                            scope.launch {
                                pillOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            scope.launch {
                                pillOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                        },
                    )
                },
        ) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            backdropSnapshot = backdropSnapshot,
            backdropState = backdropState,
            isCroppedBackdrop = isCroppedBackdrop,
            blurRadius = 40.dp,
            elevated = true,
            innerModifier = Modifier
                .etchedCombinedClickable(
                    shape = CircleShape,
                    onClick = onOpenOmnibox,
                    onClickLabel = "Search or enter URL",
                )
                .then(cometModifier),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = pillOffsetX.value
                    translationY = pillOffsetY.value
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(targetState = isLoading, label = "pillLoaderMorph") { loading ->
                        if (loading) {
                            LoadingIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (isPrivate) {
                            SolarIcon(
                                icon = SolarIcons.PRIVATE,
                                contentDescription = "Private tab",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text(
                                text = badgeLetter,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                ),
                                color = if (isSecure || isStartPage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (isStartPage) "Search $searchEngineName" else host,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (isStartPage) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // Thin download progress hugging the pill bottom (transform only; no relayout,
        // no haze/tint disturbance). Null when no transfer is active.
        if (downloadProgress != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .graphicsLayer {
                        scaleX = downloadProgress.coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
            )
        }
        }

        // 3. Right-of-center: Tab Count Pill ([1])
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            backdropSnapshot = backdropSnapshot,
            backdropState = backdropState,
            isCroppedBackdrop = isCroppedBackdrop,
            blurRadius = 38.dp,
            elevated = true,
            innerModifier = Modifier.etchedCombinedClickable(
                shape = CircleShape,
                onClick = onOpenTabSwitcher,
                onLongClick = onLongPressTabs,
                onClickLabel = "Open Tabs",
                onLongClickLabel = "Reopen closed tab",
            ),
            modifier = Modifier.size(48.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_TABS,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = tabCount.coerceAtLeast(1).toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // 4. Far Right: Vertical Menu Pill (⋮)
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = CircleShape,
            hasHazeSource = hasHazeSource,
            backdropSnapshot = backdropSnapshot,
            backdropState = backdropState,
            isCroppedBackdrop = isCroppedBackdrop,
            blurRadius = 38.dp,
            elevated = true,
            innerModifier = Modifier.etchedClickable(
                shape = CircleShape,
                onClickLabel = "Command sheet",
                onClick = onOpenMenu,
            ),
            modifier = Modifier.size(48.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_MENU_VERTICAL,
                    contentDescription = "Command sheet",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

sealed interface PillTabSwipeAction {
    data class SelectTab(val tabId: String) : PillTabSwipeAction
    data object OpenNewTab : PillTabSwipeAction
    data object None : PillTabSwipeAction
}

/**
 * Resolves a horizontal swipe on the pill bar without wrapping around:
 * - Swipe right (`delta < 0`): previous tab, or [PillTabSwipeAction.None] at the first tab.
 * - Swipe left (`delta > 0`): next tab, or [PillTabSwipeAction.OpenNewTab] past the last tab.
 */
fun resolvePillTabSwipe(
    tabIds: List<String>,
    selectedTabId: String?,
    delta: Int,
): PillTabSwipeAction {
    if (delta == 0) return PillTabSwipeAction.None
    val currentIndex = tabIds.indexOfFirst { it == selectedTabId }.let { idx ->
        if (idx >= 0) idx else if (tabIds.isNotEmpty()) 0 else -1
    }
    return when {
        delta < 0 -> {
            if (currentIndex > 0) {
                PillTabSwipeAction.SelectTab(tabIds[currentIndex - 1])
            } else {
                PillTabSwipeAction.None
            }
        }
        else -> {
            if (currentIndex >= 0 && currentIndex + 1 < tabIds.size) {
                PillTabSwipeAction.SelectTab(tabIds[currentIndex + 1])
            } else {
                PillTabSwipeAction.OpenNewTab
            }
        }
    }
}
