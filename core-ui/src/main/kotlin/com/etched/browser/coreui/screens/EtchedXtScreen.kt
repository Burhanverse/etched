// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionInfo

/**
 * Etched XT: borderless frosted-glass management screen for built-in bundled extensions.
 */
@Composable
fun EtchedXtScreen(
    extensions: List<ExtensionInfo>,
    glassEnabled: Boolean,
    onRefresh: () -> Unit,
    onSetEnabled: (String, Boolean) -> Unit,
    onSetAllowedInPrivate: (String, Boolean) -> Unit,
    onOpenOptions: (String) -> Unit,
    onOpenBuiltInSettings: (String) -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onRefresh()
    }

    val scheme = MaterialTheme.colorScheme
    val activeCount = BuiltInExtensions.activeBuiltInCount(extensions)

    SettingsPageScaffold(
        title = "Etched XT",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.SHIELD,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Built-in extensions ($activeCount/${BuiltInExtensions.ALL.size} active)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Core extensions bundled directly inside Etched for blocking, reader mode, and PiP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        BuiltInExtensions.ALL.forEach { spec ->
            val ext = extensions.firstOrNull { it.id == spec.id }
            val icon = when (spec.iconKey) {
                "shield" -> SolarIcons.SHIELD
                "pip" -> SolarIcons.PIP
                else -> SolarIcons.EXTENSIONS
            }
            val displayName = ext?.name?.ifBlank { spec.displayName } ?: spec.displayName
            val displayVersion = ext?.version?.ifBlank { spec.version } ?: spec.version
            val errorReason = ext?.installError
            val isLoaded = ext != null
            val isEnabled = ext?.enabled ?: spec.defaultEnabled
            val isPrivateAllowed = ext?.allowedInPrivate ?: spec.allowedInPrivateDefault

            val statusLabel: String
            val statusBg: androidx.compose.ui.graphics.Color
            val statusFg: androidx.compose.ui.graphics.Color
            when {
                errorReason != null -> {
                    statusLabel = "Error"
                    statusBg = scheme.errorContainer
                    statusFg = scheme.onErrorContainer
                }
                !isLoaded -> {
                    statusLabel = "Loading"
                    statusBg = scheme.surfaceContainerHighest
                    statusFg = scheme.onSurfaceVariant
                }
                isEnabled -> {
                    statusLabel = "Active"
                    statusBg = scheme.tertiaryContainer
                    statusFg = scheme.onTertiaryContainer
                }
                else -> {
                    statusLabel = "Disabled"
                    statusBg = scheme.surfaceContainerHighest
                    statusFg = scheme.onSurfaceVariant
                }
            }

            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = icon,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(scheme.surfaceContainerHighest)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "v$displayVersion",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = spec.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusFg,
                        )
                    }
                }

                if (errorReason != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }

                Spacer(Modifier.height(10.dp))

                SettingsSwitchRow(
                    icon = SolarIcons.EXTENSIONS,
                    title = "Enabled",
                    summary = if (isEnabled) "Active on browser sessions" else "Turned off",
                    checked = isEnabled,
                    enabled = isLoaded && errorReason == null,
                    onCheckedChange = { onSetEnabled(spec.id, it) },
                )

                SettingsSwitchRow(
                    icon = SolarIcons.PRIVATE,
                    title = "Allow in private",
                    summary = if (isPrivateAllowed) "Runs in private tabs" else "Disabled in private tabs",
                    checked = isPrivateAllowed,
                    enabled = isLoaded && errorReason == null,
                    onCheckedChange = { onSetAllowedInPrivate(spec.id, it) },
                )

                val hasOptionsPage = !ext?.optionsPageUrl.isNullOrBlank()
                if (spec.settingsRoute != null || hasOptionsPage) {
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = {
                            if (spec.settingsRoute != null) {
                                onOpenBuiltInSettings(spec.settingsRoute!!)
                            } else {
                                onOpenOptions(spec.id)
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.primaryContainer,
                            contentColor = scheme.onPrimaryContainer,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        SolarIcon(
                            icon = SolarIcons.SETTINGS,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Open settings")
                    }
                }
            }
        }

        Text(
            text = "These extensions are bundled with Etched and update automatically with the app.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
