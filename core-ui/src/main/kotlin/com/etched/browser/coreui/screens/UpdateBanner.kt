// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import dev.chrisbanes.haze.HazeState

@Composable
fun UpdateBanner(
    visible: Boolean,
    versionName: String,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "update_banner",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.BANNER,
    )
    val animationsEnabled = rememberAnimationsEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = if (animationsEnabled) {
            fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 }
        } else {
            fadeIn(tween(0))
        },
        exit = if (animationsEnabled) {
            fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 }
        } else {
            fadeOut(tween(0))
        },
        modifier = modifier,
    ) {
        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = RoundedCornerShape(24.dp),
            blurRadius = 24.dp,
            elevated = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SolarIcon(
                    icon = SolarIcons.DOWNLOAD,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.updater_banner_available, versionName),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onUpdateClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.updater_action_update),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                ) {
                    SolarIcon(
                        icon = SolarIcons.CLOSE,
                        contentDescription = stringResource(R.string.updater_action_later),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
