// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedChipTone
import com.etched.browser.coreui.components.EtchedEmptyState
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedStatusChip
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionPermissionLabels
import com.etched.browser.engineapi.ExtensionPromptKind

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionInfo>,
    glassEnabled: Boolean = true,
    initialExtensionId: String? = null,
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
    onBrowseAmo: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    var selectedExtensionId by remember(initialExtensionId) { mutableStateOf(initialExtensionId) }
    var installing by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var customXpiUrl by remember { mutableStateOf("") }
    val userExtensions = remember(extensions) { BuiltInExtensions.filterUserExtensions(extensions) }
    val activeBuiltInCount = remember(extensions) { BuiltInExtensions.activeBuiltInCount(extensions) }
    val ublockInstalled = userExtensions.any { it.id.contains("ublock", ignoreCase = true) }
    val selectedExt = selectedExtensionId?.let { id -> userExtensions.firstOrNull { it.id == id } }
    val scheme = MaterialTheme.colorScheme

    BackHandler(enabled = selectedExtensionId != null) {
        selectedExtensionId = null
    }

    if (selectedExt != null) {
        ExtensionDetailPage(
            ext = selectedExt,
            glassEnabled = glassEnabled,
            onSetEnabled = { onSetEnabled(selectedExt.id, it) },
            onSetAllowedInPrivate = { onSetAllowedInPrivate(selectedExt.id, it) },
            onSetPinned = { onSetPinned(selectedExt.id, it) },
            onTriggerAction = { onTriggerAction(selectedExt.id) },
            onOpenOptions = { onOpenOptions(selectedExt.id) },
            onUpdate = { onUpdate(selectedExt.id) },
            onRemove = {
                onRemove(selectedExt.id)
                selectedExtensionId = null
            },
            onBack = { selectedExtensionId = null },
        )
        return
    }

    EtchedPage(
        title = "Extensions",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        EtchedCard(glassEnabled = glassEnabled) {
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = "Browse Firefox Add-ons",
                summary = "addons.mozilla.org · Install with Add to Firefox",
                showChevron = true,
                onClick = onBrowseAmo,
            )
        }

        EtchedSection(title = "Built-in", glassEnabled = glassEnabled) {
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = "Etched XT",
                summary = "Core blocking, reader view, and PiP bridge",
                statusChip = "$activeBuiltInCount active" to EtchedChipTone.POSITIVE,
                showChevron = true,
                onClick = onOpenEtchedXt,
            )
        }

        EtchedSection(title = "Recommended", glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "uBlock Origin",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        "Wide-spectrum content blocker",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (installing) {
                    LoadingIndicator(modifier = Modifier.size(32.dp))
                } else if (ublockInstalled) {
                    EtchedStatusChip(text = "Installed", tone = EtchedChipTone.POSITIVE)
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
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Install")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            EtchedTonalField(
                value = customXpiUrl,
                onValueChange = { customXpiUrl = it },
                placeholder = "Install signed .xpi URL",
                leadingIcon = SolarIcons.GLOBE,
            )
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

        if (statusMsg != null) {
            Text(
                text = statusMsg!!,
                color = scheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (userExtensions.isEmpty()) {
            EtchedEmptyState(
                icon = SolarIcons.EXTENSIONS,
                title = "No user extensions installed",
                message = "Install uBlock Origin above or add a signed Firefox extension.",
                glassEnabled = glassEnabled,
            )
        } else {
            EtchedSection(title = "Installed (${userExtensions.size})", glassEnabled = glassEnabled) {
                userExtensions.forEach { ext ->
                    EtchedRow(
                        icon = SolarIcons.EXTENSIONS,
                        title = ext.name,
                        summary = "v${ext.version}${if (ext.allowedInPrivate) " · Private allowed" else ""}",
                        statusChip = (if (ext.enabled) "Active" else "Off") to (
                            if (ext.enabled) EtchedChipTone.POSITIVE else EtchedChipTone.NEUTRAL
                        ),
                        showChevron = true,
                        onClick = { selectedExtensionId = ext.id },
                    )
                }
            }
        }

        EtchedFooterNote("Tap an extension to manage permissions, private browsing, or remove it.")
    }
}

@Composable
private fun ExtensionDetailPage(
    ext: ExtensionInfo,
    glassEnabled: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onSetAllowedInPrivate: (Boolean) -> Unit,
    onSetPinned: (Boolean) -> Unit,
    onTriggerAction: () -> Unit,
    onOpenOptions: () -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedPage(
        title = ext.name,
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        EtchedCard(glassEnabled = glassEnabled) {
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
                        icon = SolarIcons.EXTENSIONS,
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
                            text = ext.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        if (ext.version.isNotBlank()) {
                            EtchedStatusChip(text = "v${ext.version}", tone = EtchedChipTone.NEUTRAL)
                        }
                    }
                    if (ext.description.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = ext.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                EtchedStatusChip(
                    text = if (ext.enabled) "Active" else "Off",
                    tone = if (ext.enabled) EtchedChipTone.POSITIVE else EtchedChipTone.NEUTRAL,
                )
            }
        }

        EtchedCard(glassEnabled = glassEnabled) {
            EtchedSwitchRow(
                icon = SolarIcons.EXTENSIONS,
                title = "Enabled",
                summary = if (ext.enabled) "Active on browser sessions" else "Turned off",
                checked = ext.enabled,
                onCheckedChange = onSetEnabled,
            )
            EtchedSwitchRow(
                icon = SolarIcons.PRIVATE,
                title = "Allow in private",
                summary = if (ext.allowedInPrivate) "Runs in private tabs" else "Blocked in private tabs",
                checked = ext.allowedInPrivate,
                onCheckedChange = onSetAllowedInPrivate,
            )
            EtchedSwitchRow(
                icon = SolarIcons.BOOKMARK,
                title = "Pin to toolbar",
                summary = if (ext.pinned) "Shown in Extensions quick actions" else "Unpinned",
                checked = ext.pinned,
                onCheckedChange = onSetPinned,
            )
        }

        EtchedCard(glassEnabled = glassEnabled) {
            if (ext.hasAction) {
                EtchedRow(
                    icon = SolarIcons.EXTENSIONS,
                    title = "Open popup",
                    summary = "Show extension browser action",
                    showChevron = true,
                    onClick = onTriggerAction,
                )
            }
            if (!ext.optionsPageUrl.isNullOrBlank()) {
                EtchedRow(
                    icon = SolarIcons.SETTINGS,
                    title = "Extension options",
                    summary = "Open add-on settings page",
                    showChevron = true,
                    onClick = onOpenOptions,
                )
            }
            EtchedRow(
                icon = SolarIcons.RELOAD,
                title = "Check for updates",
                summary = "Query add-on update manifest",
                showChevron = true,
                onClick = onUpdate,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onRemove,
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Remove extension")
            }
        }
    }
}

@Composable
fun ExtensionInstallPromptDialog(
    prompt: ExtensionInstallPrompt,
    glassEnabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var allowPrivate by remember(prompt.extensionId) { mutableStateOf(false) }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
    val sheetFill = if (glassEnabled) tokens.glassTint else scheme.surfaceContainerHigh
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    BackHandler {
        prompt.onResult(false, false)
    }

    val titleText = when (prompt.kind) {
        ExtensionPromptKind.INSTALL -> "Add ${prompt.name}?"
        ExtensionPromptKind.UPDATE -> "Update ${prompt.name}?"
        ExtensionPromptKind.OPTIONAL -> "Allow permissions for ${prompt.name}?"
    }
    val confirmLabel = when (prompt.kind) {
        ExtensionPromptKind.INSTALL -> "Add"
        ExtensionPromptKind.UPDATE -> "Update"
        ExtensionPromptKind.OPTIONAL -> "Allow"
    }
    val allPerms = remember(prompt.permissions, prompt.origins) {
        (prompt.permissions + prompt.origins)
            .distinct()
            .map { ExtensionPermissionLabels.describe(it) }
    }
    val dataPerms = remember(prompt.dataCollectionPermissions) {
        prompt.dataCollectionPermissions
            .distinct()
            .map { ExtensionPermissionLabels.describeDataCollection(it) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = EtchedMotion.SCRIM_ALPHA))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { prompt.onResult(false, false) },
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxH)
                .clip(sheetShape)
                .background(sheetFill)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                    .align(Alignment.CenterHorizontally),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.EXTENSIONS,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    if (!prompt.creatorName.isNullOrBlank()) {
                        Text(
                            text = "By ${prompt.creatorName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (prompt.version.isNotBlank()) {
                    EtchedStatusChip(text = "v${prompt.version}", tone = EtchedChipTone.NEUTRAL)
                }
            }

            if (allPerms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "This add-on can:",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.primary,
                    )
                    allPerms.take(8).forEach { desc ->
                        Text(
                            text = "• $desc",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                    }
                }
            } else {
                Text(
                    text = "No extra permissions requested.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }

            if (dataPerms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Data collection:",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.primary,
                    )
                    dataPerms.forEach { desc ->
                        Text(
                            text = "• $desc",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                    }
                }
            }

            if (prompt.kind == ExtensionPromptKind.INSTALL) {
                EtchedSwitchRow(
                    icon = SolarIcons.PRIVATE,
                    title = "Allow in private browsing",
                    summary = if (allowPrivate) "Extension will run in private tabs" else "Blocked in private tabs",
                    checked = allowPrivate,
                    onCheckedChange = { allowPrivate = it },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = { prompt.onResult(false, false) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { prompt.onResult(true, allowPrivate) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}
