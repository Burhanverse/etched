// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedCardGroup
import com.etched.browser.coreui.components.EtchedDivider
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionInfo>,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onInstallUrl: (String, (Result<ExtensionInfo>) -> Unit) -> Unit,
    onSetEnabled: (String, Boolean) -> Unit,
    onSetAllowedInPrivate: (String, Boolean) -> Unit,
    onSetPinned: (String, Boolean) -> Unit,
    onUpdate: (String) -> Unit,
    onOpenOptions: (String) -> Unit,
    onTriggerAction: (String) -> Unit,
    onRemove: (String) -> Unit,
    onBack: () -> Unit,
) {
    var installing by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var customXpiUrl by remember { mutableStateOf("") }
    val ublockInstalled = extensions.any { it.id.contains("ublock", ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtchedThemeTokens.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EtchedHeaderBar(title = "Extensions", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            EtchedSectionLabel("Recommended")
            EtchedCardGroup {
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
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SolarIcon(
                                SolarIcons.CHECK,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Installed",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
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
                EtchedDivider(insetStart = 16.dp)
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    OutlinedTextField(
                        value = customXpiUrl,
                        onValueChange = { customXpiUrl = it },
                        label = { Text("Install signed .xpi URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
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
                    ) {
                        Text("Install .xpi")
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

            EtchedSectionLabel("Installed (${extensions.size})")
            if (extensions.isEmpty()) {
                EtchedCardGroup {
                    Text(
                        "No extensions installed yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                extensions.forEach { ext ->
                    EtchedCardGroup {
                        EtchedToggleRow(
                            icon = SolarIcons.EXTENSIONS,
                            badgeColor = Color(0xFF3DA678),
                            title = "${ext.name} (${ext.version})",
                            checked = ext.enabled,
                            onCheckedChange = { onSetEnabled(ext.id, it) },
                        )
                        EtchedDivider()
                        EtchedToggleRow(
                            icon = SolarIcons.PRIVATE,
                            badgeColor = Color(0xFF6B77BA),
                            title = "Allow in Private",
                            checked = ext.allowedInPrivate,
                            onCheckedChange = { onSetAllowedInPrivate(ext.id, it) },
                        )
                        EtchedDivider()
                        EtchedToggleRow(
                            icon = SolarIcons.BOOKMARK,
                            badgeColor = Color(0xFFD99E32),
                            title = "Pin to Toolbar",
                            checked = ext.pinned,
                            onCheckedChange = { onSetPinned(ext.id, it) },
                        )
                        if (ext.hasAction) {
                            EtchedDivider()
                            EtchedNavRow(SolarIcons.EXTENSIONS, MaterialTheme.colorScheme.primary, "Open Popup") {
                                onTriggerAction(ext.id)
                            }
                        }
                        if (!ext.optionsPageUrl.isNullOrBlank()) {
                            EtchedDivider()
                            EtchedNavRow(SolarIcons.SETTINGS, Color(0xFF83898E), "Options") {
                                onOpenOptions(ext.id)
                            }
                        }
                        EtchedDivider()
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
                    Spacer(Modifier.height(6.dp))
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
