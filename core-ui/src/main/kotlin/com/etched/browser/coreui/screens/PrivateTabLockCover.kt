// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface

/**
 * Opaque cover rendered over a locked private tab until the user authenticates.
 * Consumes all pointer events so touches never leak to the underlying engine view.
 */
@Composable
fun PrivateTabLockCover(
    glassEnabled: Boolean,
    authenticating: Boolean,
    onUnlock: () -> Unit,
    onOpenTabs: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            hazeState = null,
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(28.dp),
            elevated = true,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(EtchedUiTokens.CapsuleHeight)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.LOCK,
                        contentDescription = "Private tab locked",
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
                Text(
                    text = "Private tab locked",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Authenticate to view this private tab",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                EtchedActionPill(
                    label = if (authenticating) "Unlocking..." else "Unlock",
                    style = EtchedPillStyle.PRIMARY,
                    enabled = !authenticating,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onUnlock,
                )
                EtchedActionPill(
                    label = "Switch tabs",
                    style = EtchedPillStyle.SECONDARY,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenTabs,
                )
            }
        }
    }
}
