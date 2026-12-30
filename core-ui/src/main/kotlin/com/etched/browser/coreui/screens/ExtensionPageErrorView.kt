// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.UrlParser

data class ExtensionPageErrorState(
    val title: String,
    val message: String,
    val showManageExtensions: Boolean,
)

fun resolveExtensionPageError(
    url: String,
    errorMessage: String?,
    extensions: List<ExtensionInfo>,
    extensionsLoaded: Boolean,
): ExtensionPageErrorState? {
    if (!UrlParser.isExtensionPage(url)) return null
    if (!errorMessage.isNullOrBlank()) {
        return ExtensionPageErrorState(
            title = "Extension page didn't load",
            message = errorMessage,
            showManageExtensions = true,
        )
    }
    if (!extensionsLoaded) return null
    val ext = UrlParser.findExtensionForUrl(url, extensions)
    return when {
        ext != null && !ext.enabled -> ExtensionPageErrorState(
            title = "${ext.name} is disabled",
            message = "Enable this extension to view its page.",
            showManageExtensions = true,
        )
        ext == null -> ExtensionPageErrorState(
            title = "Extension unavailable",
            message = "This extension may have been removed or is not ready yet.",
            showManageExtensions = true,
        )
        else -> null
    }
}

@Composable
fun ExtensionPageErrorView(
    state: ExtensionPageErrorState,
    onRetry: () -> Unit,
    onOpenExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.CapsuleHeight)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.EXTENSIONS,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            EtchedControlRow(verticalAlignment = Alignment.CenterVertically) {
                EtchedActionPill(
                    label = "Retry",
                    style = EtchedPillStyle.PRIMARY,
                    onClick = onRetry,
                )
                if (state.showManageExtensions) {
                    EtchedActionPill(
                        label = "Extensions",
                        style = EtchedPillStyle.TONAL,
                        onClick = onOpenExtensions,
                    )
                }
            }
        }
    }
}
