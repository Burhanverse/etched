// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Bitmap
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.MediaPlaybackState
import dev.chrisbanes.haze.HazeState

/**
 * Frosted glass Media Mini-Player capsule floating above `FloatingPillBar` when media
 * is active, offering Play/Pause, Next, PiP, Cast, and Stop controls.
 */
@Composable
fun MediaMiniPlayer(
    state: MediaPlaybackState,
    hazeState: HazeState?,
    hasHazeSource: Boolean,
    backdropSnapshot: Bitmap?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onFocusMediaTab: () -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenCast: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        hazeState = hazeState,
        hasHazeSource = hasHazeSource,
        backdropSnapshot = backdropSnapshot,
        glassEnabled = glassEnabled,
        glassIntensity = glassIntensity,
        shape = RoundedCornerShape(24.dp),
        blurRadius = 38.dp,
        elevated = true,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "Switch to media tab", onClick = onFocusMediaTab)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.MUSIC_NOTE,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title.ifBlank { "Playing media" },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.artist.isNotBlank()) {
                        Text(
                            text = state.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            MiniPlayerButton(
                icon = if (state.isPlaying) SolarIcons.PAUSE else SolarIcons.PLAY,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                onClick = onTogglePlayPause,
            )
            MiniPlayerButton(
                icon = SolarIcons.SKIP_NEXT,
                contentDescription = "Next track",
                onClick = onNextTrack,
            )
            MiniPlayerButton(
                icon = SolarIcons.PIP,
                contentDescription = "Picture-in-Picture",
                onClick = onEnterPip,
            )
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
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun CastRouteSheet(
    routes: List<CastRouteInfo>,
    backdropSnapshot: Bitmap?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onRefresh: () -> Unit = {},
    onSelectRoute: (String) -> Unit,
    onOpenSystemCast: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Box(modifier = Modifier.fillMaxSize()) {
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
            hazeState = null,
            hasHazeSource = false,
            backdropSnapshot = backdropSnapshot,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = sheetShape,
            blurRadius = 40.dp,
            elevated = true,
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
