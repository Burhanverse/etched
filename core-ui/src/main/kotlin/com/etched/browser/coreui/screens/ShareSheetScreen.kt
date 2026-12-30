// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface

@Composable
fun ShareSheetScreen(
    settings: BrowserSettings,
    title: String,
    targetUrl: String,
    canSaveBookmark: Boolean,
    peerDeviceName: String?,
    onOpenInEtched: () -> Unit,
    onOpenPrivate: () -> Unit,
    onSaveBookmark: () -> Unit,
    onSendToPeer: () -> Unit,
    onDismiss: () -> Unit,
) {
    EtchedTheme(settings = settings, isPrivate = false, syncSystemBars = false) {
        val scheme = MaterialTheme.colorScheme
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
                glassEnabled = settings.glassEnabled,
                shape = RoundedCornerShape(
                    topStart = EtchedUiTokens.SheetCornerRadius,
                    topEnd = EtchedUiTokens.SheetCornerRadius,
                ),
                elevated = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = EtchedUiTokens.ScreenMargin, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                ) {
                    Text(
                        text = title.ifBlank { targetUrl },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = targetUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    ShareActionRow(
                        icon = SolarIcons.GLOBE,
                        label = "Open in Etched",
                        onClick = onOpenInEtched,
                    )
                    ShareActionRow(
                        icon = SolarIcons.PRIVATE,
                        label = "Open in private tab",
                        onClick = onOpenPrivate,
                    )
                    if (canSaveBookmark) {
                        ShareActionRow(
                            icon = SolarIcons.BOOKMARK,
                            label = "Save bookmark",
                            onClick = onSaveBookmark,
                        )
                    }
                    if (!peerDeviceName.isNullOrBlank() && canSaveBookmark) {
                        ShareActionRow(
                            icon = SolarIcons.SHARE,
                            label = "Send to $peerDeviceName",
                            onClick = onSendToPeer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareActionRow(
    icon: SolarIcons,
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = EtchedUiTokens.ControlHeight)
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.7f))
            .etchedClickable(shape, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurface,
        )
    }
}
