// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import dev.chrisbanes.haze.hazeSource
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.MediaPlaybackState
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay

/**
 * Compact frosted-glass control overlay mounted over the single-renderer in-app video mini-player.
 * Controls auto-fade after idle playback so the floating video stays unobstructed; tapping reveals
 * controls or expands back to the full page when already visible.
 */
@Composable
fun VideoMiniPlayerChrome(
    state: MediaPlaybackState,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onEnterPip: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.isPlaying, interactionTick) {
        if (state.isPlaying) {
            delay(2_400L)
            controlsVisible = false
        } else {
            controlsVisible = true
        }
    }

    val controlsAlpha by animateFloatAsState(
        targetValue = if (controlsVisible || !state.isPlaying) 1f else 0f,
        animationSpec = tween(if (animationsEnabled) 180 else 0),
        label = "miniVideoControlsAlpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .etchedClickable(
                RoundedCornerShape(20.dp),
                onClickLabel = if (controlsVisible || !state.isPlaying) "Expand video" else "Show video controls",
                onClick = {
                    if (controlsVisible || !state.isPlaying) {
                        onExpand()
                    } else {
                        controlsVisible = true
                        interactionTick++
                    }
                },
            ),
    ) {
        if (controlsAlpha > 0.02f) {
            GlassSurface(
                hazeState = null,
                hasHazeSource = false,
                backdropSnapshot = null,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = CircleShape,
                blurRadius = 24.dp,
                elevated = true,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .graphicsLayer { alpha = controlsAlpha },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MiniPlayerCompactIconButton(
                        icon = if (state.isPlaying) SolarIcons.PAUSE else SolarIcons.PLAY,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        onClick = {
                            interactionTick++
                            onTogglePlayPause()
                        },
                    )
                    MiniPlayerCompactIconButton(
                        icon = SolarIcons.PIP,
                        contentDescription = "Picture-in-Picture",
                        onClick = onEnterPip,
                    )
                    MiniPlayerCompactIconButton(
                        icon = SolarIcons.OUTLINE_CLOSE,
                        contentDescription = "Stop media",
                        onClick = onStop,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerCompactIconButton(
    icon: SolarIcons,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .etchedClickable(CircleShape, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Compact frosted-glass floating media capsule floating above `FloatingPillBar` with four direct
 * action buttons and zero text clutter.
 */
@Composable
fun MediaMiniPlayer(
    state: MediaPlaybackState,
    hazeState: HazeState?,
    hasHazeSource: Boolean,
    backdropSnapshot: Bitmap?,
    backdropState: GlassBlurState = if (backdropSnapshot != null) GlassBlurState.READY else GlassBlurState.NONE,
    isCroppedBackdrop: Boolean = false,
    glassEnabled: Boolean,
    glassIntensity: Float,
    @Suppress("UNUSED_PARAMETER") onFocusMediaTab: () -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenCast: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        hazeState = hazeState,
        hasHazeSource = hasHazeSource,
        backdropSnapshot = backdropSnapshot,
        backdropState = backdropState,
        isCroppedBackdrop = isCroppedBackdrop,
        glassEnabled = glassEnabled,
        glassIntensity = glassIntensity,
        shape = CircleShape,
        blurRadius = 38.dp,
        elevated = true,
        modifier = modifier.wrapContentWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MiniPlayerButton(
                icon = if (state.isPlaying) SolarIcons.PAUSE else SolarIcons.PLAY,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                onClick = onTogglePlayPause,
            )
            if (state.hasVideo) {
                MiniPlayerButton(
                    icon = SolarIcons.PIP,
                    contentDescription = "Picture-in-Picture",
                    onClick = onEnterPip,
                )
            } else {
                MiniPlayerButton(
                    icon = SolarIcons.SKIP_NEXT,
                    contentDescription = "Next track",
                    onClick = onNextTrack,
                )
            }
            MiniPlayerButton(
                icon = SolarIcons.CAST,
                contentDescription = "Cast to device",
                onClick = onOpenCast,
            )
            MiniPlayerButton(
                icon = SolarIcons.OUTLINE_CLOSE,
                contentDescription = "Stop media",
                onClick = onStop,
            )
        }
    }
}

@Composable
private fun MiniPlayerButton(
    icon: SolarIcons,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .etchedClickable(CircleShape, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun CastRouteSheet(
    routes: List<CastRouteInfo>,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onRefresh: () -> Unit = {},
    onSelectRoute: (String) -> Unit,
    onOpenSystemCast: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetHaze = dev.chrisbanes.haze.rememberHazeState()
    val layerEntry = com.etched.browser.coreui.theme.rememberBackdropLayer(
        id = "cast_route_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        source = com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(sheetHaze),
    )
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "cast_route_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(sheetHaze),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = EtchedMotion.SCRIM_ALPHA))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = sheetShape,
            blurRadius = 40.dp,
            elevated = true,
            includeBackdropGrain = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Cast to device",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    MiniPlayerButton(
                        icon = SolarIcons.LINEAR_RELOAD,
                        contentDescription = "Refresh routes",
                        onClick = onRefresh,
                    )
                }
                if (routes.isEmpty()) {
                    Text(
                        text = "No active Cast or wireless audio routes detected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    routes.forEach { route ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (route.isSelected) scheme.primaryContainer
                                    else scheme.surfaceContainerHighest.copy(alpha = 0.65f),
                                )
                                .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = route.name) {
                                    onSelectRoute(route.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = route.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (route.isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                )
                                Text(
                                    text = route.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (route.isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                )
                            }
                            if (route.isSelected) {
                                SolarIcon(
                                    icon = SolarIcons.CHECK,
                                    contentDescription = "Selected",
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        onDismiss()
                        onOpenSystemCast()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open System Cast Picker")
                }
            }
        }
    }
}
