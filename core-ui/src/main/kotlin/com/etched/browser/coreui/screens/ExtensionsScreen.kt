// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedBadgeRole
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import dev.chrisbanes.haze.rememberHazeState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionInfo>,
    glassEnabled: Boolean = true,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onInstallUrl: (String, (Result<ExtensionInfo>) -> Unit) -> Unit,
    onSetEnabled: (String, Boolean) -> Unit,
    onSetAllowedInPrivate: (String, Boolean) -> Unit,
    onSetPinned: (String, Boolean) -> Unit,
    onUpdate: (String) -> Unit,
    onOpenOptions: (String) -> Unit,
    onTriggerAction: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenEtchedXt: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    var installing by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var customXpiUrl by remember { mutableStateOf("") }
    val userExtensions = remember(extensions) { BuiltInExtensions.filterUserExtensions(extensions) }
    val activeBuiltInCount = remember(extensions) { BuiltInExtensions.activeBuiltInCount(extensions) }
    val ublockInstalled = userExtensions.any { it.id.contains("ublock", ignoreCase = true) }
    val hazeState = rememberHazeState()

    EtchedAmbientBackdrop(hazeState = hazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            EtchedHeaderBar(
                title = "Extensions",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                onBack = onBack,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                EtchedSectionLabel("Built-in")
                EtchedFrostedSection {
                    EtchedNavRow(
                        icon = SolarIcons.SHIELD,
                        role = EtchedBadgeRole.TERTIARY,
                        title = "Etched XT",
                        value = "$activeBuiltInCount active",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.SINGLE,
                        onClick = onOpenEtchedXt,
                    )
                }

                EtchedSectionLabel("Recommended")
                EtchedFrostedSection {
                    EtchedFrostedCard(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.TOP,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("uBlock Origin", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Wide-spectrum content blocker",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (installing) {
                                LoadingIndicator(modifier = Modifier.size(32.dp))
                            } else if (ublockInstalled) {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SolarIcon(
                                        SolarIcons.CHECK,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Installed",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        installing = true
                                        statusMsg = null
                                        onInstallUBlock { res ->
                                            installing = false
                                            statusMsg = res.fold(
                                                onSuccess = { "Installed ${it.name}" },
                                                onFailure = { "Install failed: ${it.message}" },
                                            )
                                        }
                                    },
                                ) {
                                    Text("Install")
                                }
                            }
                        }
                    }

                    EtchedFrostedCard(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.BOTTOM,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (customXpiUrl.isEmpty()) {
                                    Text(
                                        text = "Install signed .xpi URL",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BasicTextField(
                                    value = customXpiUrl,
                                    onValueChange = { customXpiUrl = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                enabled = !installing && customXpiUrl.isNotBlank(),
                                onClick = {
                                    installing = true
                                    statusMsg = null
                                    onInstallUrl(customXpiUrl.trim()) { res ->
                                        installing = false
                                        statusMsg = res.fold(
                                            onSuccess = { "Installed ${it.name}" },
                                            onFailure = { "Install failed: ${it.message}" },
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Install .xpi")
                            }
                        }
                    }
                }

                if (statusMsg != null) {
                    Text(
                        text = statusMsg!!,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }

                EtchedSectionLabel("Installed (${userExtensions.size})")
                if (userExtensions.isEmpty()) {
                    EtchedFrostedSection {
                        EtchedFrostedCard(hazeState, glassEnabled) {
                            Text(
                                "No extensions installed yet.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    userExtensions.forEach { ext ->
                        EtchedFrostedSection {
                            EtchedToggleRow(
                                icon = SolarIcons.EXTENSIONS,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "${ext.name} (${ext.version})",
                                checked = ext.enabled,
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.TOP,
                                onCheckedChange = { onSetEnabled(ext.id, it) },
                            )
                            EtchedToggleRow(
                                icon = SolarIcons.PRIVATE,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "Allow in Private",
                                checked = ext.allowedInPrivate,
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.MIDDLE,
                                onCheckedChange = { onSetAllowedInPrivate(ext.id, it) },
                            )
                            EtchedToggleRow(
                                icon = SolarIcons.BOOKMARK,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "Pin to Toolbar",
                                checked = ext.pinned,
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.MIDDLE,
                                onCheckedChange = { onSetPinned(ext.id, it) },
                            )
                            if (ext.hasAction) {
                                EtchedNavRow(
                                    SolarIcons.EXTENSIONS,
                                    EtchedBadgeRole.PRIMARY,
                                    "Open Popup",
                                    hazeState = hazeState,
                                    glassEnabled = glassEnabled,
                                    position = SegmentPosition.MIDDLE,
                                ) { onTriggerAction(ext.id) }
                            }
                            if (!ext.optionsPageUrl.isNullOrBlank()) {
                                EtchedNavRow(
                                    SolarIcons.SETTINGS,
                                    EtchedBadgeRole.PRIMARY,
                                    "Options",
                                    hazeState = hazeState,
                                    glassEnabled = glassEnabled,
                                    position = SegmentPosition.MIDDLE,
                                ) { onOpenOptions(ext.id) }
                            }
                            EtchedFrostedCard(
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.BOTTOM,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TextButton(onClick = { onUpdate(ext.id) }) { Text("Check Update") }
                                    TextButton(onClick = { onRemove(ext.id) }) {
                                        Text("Remove", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ExtensionInstallPromptDialog(prompt: ExtensionInstallPrompt) {
    var allowPrivate by remember(prompt.extensionId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { prompt.onResult(false, false) },
        title = { Text("Add ${prompt.name}?") },
        text = {
            Column {
                if (prompt.permissions.isNotEmpty()) {
                    Text("Permissions requested:", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    prompt.permissions.take(6).forEach { p ->
                        Text("• $p", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowPrivate, onCheckedChange = { allowPrivate = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Allow in Private Tabs")
                }
            }
        },
        confirmButton = {
            Button(onClick = { prompt.onResult(true, allowPrivate) }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = { prompt.onResult(false, false) }) {
                Text("Cancel")
            }
        },
    )
}
