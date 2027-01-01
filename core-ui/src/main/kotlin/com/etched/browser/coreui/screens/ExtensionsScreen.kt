// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedChipTone
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedEmptyState
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedListRow
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedStatusChip
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedSheet
import com.etched.browser.coreui.theme.EtchedUiTokens
import dev.chrisbanes.haze.hazeSource
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionPermissionLabels
import com.etched.browser.engineapi.ExtensionPromptKind

data class RecommendedExtension(
    val idMatch: String,
    val name: String,
    val summary: String,
    val xpiUrl: String,
    val icon: SolarIcons,
    val isUBlock: Boolean = false,
) {
    fun isInstalledIn(extensions: List<ExtensionInfo>): Boolean =
        extensions.any { ext ->
            ext.id.contains(idMatch, ignoreCase = true) ||
                ext.name.equals(name, ignoreCase = true)
        }
}

val RECOMMENDED_EXTENSIONS: List<RecommendedExtension> = listOf(
    RecommendedExtension(
        idMatch = "ublock",
        name = "uBlock Origin",
        summary = "Wide-spectrum content blocker",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi",
        icon = SolarIcons.SHIELD,
        isUBlock = true,
    ),
    RecommendedExtension(
        idMatch = "darkreader",
        name = "Dark Reader",
        summary = "Dark mode for every website",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi",
        icon = SolarIcons.MOON,
    ),
    RecommendedExtension(
        idMatch = "privacy-badger",
        name = "Privacy Badger",
        summary = "Stops invisible trackers automatically",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/privacy-badger17/latest.xpi",
        icon = SolarIcons.LOCK,
    ),
    RecommendedExtension(
        idMatch = "446900e4-71c2-419f-a6a7-df9c091e268b",
        name = "Bitwarden",
        summary = "Open-source password manager",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/bitwarden-password-manager/latest.xpi",
        icon = SolarIcons.LOCK,
    ),
    RecommendedExtension(
        idMatch = "sponsorblocker",
        name = "SponsorBlock",
        summary = "Skip YouTube sponsor segments",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/sponsorblock/latest.xpi",
        icon = SolarIcons.PLAY,
    ),
    RecommendedExtension(
        idMatch = "consent-o-matic",
        name = "Consent-O-Matic",
        summary = "Answers cookie pop-ups automatically",
        xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/consent-o-matic/latest.xpi",
        icon = SolarIcons.SHIELD,
    ),
)

@Composable
internal fun ExtensionIconBadge(
    ext: ExtensionInfo,
    bitmap: Bitmap?,
    size: Dp = EtchedUiTokens.LargeControlIconSize,
    cornerRadius: Dp = EtchedUiTokens.FaviconCornerRadius,
) {
    val scheme = MaterialTheme.colorScheme
    if (bitmap != null && !bitmap.isRecycled) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = ext.name.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.onPrimaryContainer,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionInfo>,
    extensionIcons: Map<String, Bitmap> = emptyMap(),
    glassEnabled: Boolean = true,
    initialExtensionId: String? = null,
    extensionProcessDisabled: Boolean = false,
    onRestartExtensionProcess: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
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
    var installingKey by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var customXpiUrl by remember { mutableStateOf("") }
    val userExtensions = remember(extensions) { BuiltInExtensions.filterUserExtensions(extensions) }
    val activeBuiltInCount = remember(extensions) { BuiltInExtensions.activeBuiltInCount(extensions) }
    val selectedExt = selectedExtensionId?.let { id -> userExtensions.firstOrNull { it.id == id } }
    val scheme = MaterialTheme.colorScheme

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = selectedExtensionId != null,
    ) {
        selectedExtensionId = null
    }

    if (selectedExt != null) {
        ExtensionDetailPage(
            ext = selectedExt,
            iconBitmap = extensionIcons[selectedExt.id],
            glassEnabled = glassEnabled,
            onSetEnabled = { onSetEnabled(selectedExt.id, it) },
            onSetAllowedInPrivate = { onSetAllowedInPrivate(selectedExt.id, it) },
            onSetPinned = { onSetPinned(selectedExt.id, it) },
            onTriggerAction = { onTriggerAction(selectedExt.id) },
            onOpenOptions = { onOpenOptions(selectedExt.id) },
            onUpdate = { onUpdate(selectedExt.id) },
            onOpenUrl = onOpenUrl,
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
        if (extensionProcessDisabled) {
            EtchedCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Extension process paused",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.error,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Gecko paused extension spawning after repeated crashes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                EtchedActionPill(
                    label = "Restart extensions",
                    tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                    style = EtchedPillStyle.PRIMARY,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRestartExtensionProcess,
                )
            }
        }
        EtchedCard(glassEnabled = glassEnabled) {
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = "Browse add-ons",
                summary = "addons.mozilla.org · Tap Add to install",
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
            RECOMMENDED_EXTENSIONS.forEach { rec ->
                val isInstalled = rec.isInstalledIn(userExtensions)
                val isRowInstalling = installingKey == rec.idMatch
                EtchedListRow(
                    icon = rec.icon,
                    title = rec.name,
                    summary = rec.summary,
                    trailing = {
                        when {
                            isRowInstalling -> LoadingIndicator(modifier = Modifier.size(EtchedUiTokens.ControlIconSize))
                            isInstalled -> EtchedStatusChip(text = "Installed", tone = EtchedChipTone.POSITIVE)
                            else -> EtchedActionPill(
                                label = "Install",
                                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                                style = EtchedPillStyle.PRIMARY,
                                enabled = installingKey == null,
                                onClick = {
                                    installingKey = rec.idMatch
                                    statusMsg = null
                                    val callback: (Result<ExtensionInfo>) -> Unit = { res ->
                                        installingKey = null
                                        statusMsg = res.fold(
                                            onSuccess = { "Installed ${it.name}" },
                                            onFailure = { "Install failed: ${it.message}" },
                                        )
                                    }
                                    if (rec.isUBlock) {
                                        onInstallUBlock(callback)
                                    } else {
                                        onInstallUrl(rec.xpiUrl, callback)
                                    }
                                },
                            )
                        }
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            EtchedTonalField(
                value = customXpiUrl,
                onValueChange = { customXpiUrl = it },
                placeholder = "Install signed .xpi URL",
                leadingIcon = SolarIcons.GLOBE,
            )
            Spacer(Modifier.height(8.dp))
            EtchedActionPill(
                label = "Install .xpi",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.TONAL,
                enabled = installingKey == null && customXpiUrl.isNotBlank(),
                onClick = {
                    installingKey = "custom_url"
                    statusMsg = null
                    onInstallUrl(customXpiUrl.trim()) { res ->
                        installingKey = null
                        statusMsg = res.fold(
                            onSuccess = { "Installed ${it.name}" },
                            onFailure = { "Install failed: ${it.message}" },
                        )
                    }
                },
            )
        }

        statusMsg?.let { msg ->
            Text(
                text = msg,
                color = scheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (userExtensions.isEmpty()) {
            EtchedEmptyState(
                icon = SolarIcons.EXTENSIONS,
                title = "No user extensions installed",
                message = "Install a recommended add-on above or add a signed .xpi URL.",
                glassEnabled = glassEnabled,
            )
        } else {
            EtchedSection(title = "Installed (${userExtensions.size})", glassEnabled = glassEnabled) {
                userExtensions.forEach { ext ->
                    EtchedListRow(
                        leadingContent = {
                            ExtensionIconBadge(
                                ext = ext,
                                bitmap = extensionIcons[ext.id],
                                size = EtchedUiTokens.LargeControlIconSize,
                            )
                        },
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
    iconBitmap: Bitmap? = null,
    glassEnabled: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onSetAllowedInPrivate: (Boolean) -> Unit,
    onSetPinned: (Boolean) -> Unit,
    onTriggerAction: () -> Unit,
    onOpenOptions: () -> Unit,
    onUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit = {},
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
                        .size(EtchedUiTokens.ListThumbSize)
                        .clip(CircleShape)
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (iconBitmap != null && !iconBitmap.isRecycled) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(EtchedUiTokens.MediumControlHeight)
                                .clip(RoundedCornerShape(EtchedUiTokens.AppIconCornerRadius)),
                        )
                    } else {
                        SolarIcon(
                            icon = SolarIcons.EXTENSIONS,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                        )
                    }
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
                Box(modifier = if (ext.enabled) Modifier else Modifier.alpha(0.55f)) {
                    EtchedRow(
                        icon = SolarIcons.SETTINGS,
                        title = "Extension options",
                        summary = if (ext.enabled) {
                            "Open add-on settings page"
                        } else {
                            "Enable this extension to open options"
                        },
                        showChevron = ext.enabled,
                        onClick = onOpenOptions,
                    )
                }
            }
            EtchedRow(
                icon = SolarIcons.RELOAD,
                title = "Check for updates",
                summary = "Query add-on update manifest",
                showChevron = true,
                onClick = onUpdate,
            )
            if (!ext.amoListingUrl.isNullOrBlank()) {
                EtchedRow(
                    icon = SolarIcons.GLOBE,
                    title = "View in add-on store",
                    summary = "Open add-on listing page",
                    showChevron = true,
                    onClick = { onOpenUrl(ext.amoListingUrl.orEmpty()) },
                )
            }
            val grantedPerms = remember(ext.permissions, ext.origins, ext.grantedOptionalPermissions) {
                (ext.permissions + ext.origins + ext.grantedOptionalPermissions)
                    .distinct()
                    .map { ExtensionPermissionLabels.describe(it) }
            }
            if (grantedPerms.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Permissions",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                grantedPerms.take(10).forEach { desc ->
                    Text(
                        text = "• $desc",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            EtchedActionPill(
                label = "Remove extension",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.DESTRUCTIVE,
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemove,
            )
        }
    }
}

@Composable
fun ExtensionInstallPromptDialog(
    prompt: ExtensionInstallPrompt,
    @Suppress("UNUSED_PARAMETER") glassEnabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    var allowPrivate by remember(prompt.extensionId) { mutableStateOf(false) }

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

    com.etched.browser.coreui.overlays.EtchedDialog(
        title = titleText,
        message = buildString {
            prompt.creatorName?.let { append("By $it") }
            if (prompt.version.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append("v${prompt.version}")
            }
        }.ifBlank { null },
        icon = SolarIcons.EXTENSIONS,
        confirmLabel = confirmLabel,
        dismissLabel = "Cancel",
        onConfirm = { prompt.onResult(true, allowPrivate) },
        onDismiss = { prompt.onResult(false, false) },
    ) {
        if (allPerms.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (prompt.kind == ExtensionPromptKind.UPDATE) {
                        "New permissions requested:"
                    } else {
                        "This add-on can:"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (prompt.kind == ExtensionPromptKind.UPDATE) scheme.tertiary else scheme.primary,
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
    }
}

/**
 * Interactive glass sheet hosting a WebExtension popup or inline options GeckoSession.
 * Drag-to-dismiss is scoped strictly to the header bar so web content scrolling inside
 * the GeckoView never conflicts with sheet dismissal.
 */
@Composable
fun ExtensionPopupSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val maxHeight = com.etched.browser.browser.EtchedAdaptiveLayout.maxOverlayHeightDp(
        windowHeightDp = windowInfo.heightDp,
        defaultFraction = 0.84f,
        isShortHeight = windowInfo.isShortHeight,
    ).dp
    val layerId = remember { "ext_popup_sheet" }
    val sheetHaze = dev.chrisbanes.haze.rememberHazeState()
    val layerEntry = com.etched.browser.coreui.theme.rememberBackdropLayer(
        id = layerId,
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        source = com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(sheetHaze),
    )
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = layerId,
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    var offsetY by remember { mutableFloatStateOf(0f) }

    com.etched.browser.coreui.theme.RegisterBackHandler(com.etched.browser.browser.BackPriority.POPUP) {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(sheetHaze),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = com.etched.browser.coreui.theme.EtchedMotion.SCRIM_ALPHA))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        com.etched.browser.coreui.theme.GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = resolvedBackdrop.glassEnabled,
            glassIntensity = resolvedBackdrop.glassIntensity,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            elevated = true,
            includeBackdropGrain = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                .fillMaxWidth()
                .heightIn(min = minOf(320.dp, maxHeight), max = maxHeight)
                .imePadding()
                .graphicsLayer { translationY = offsetY },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                offsetY = (offsetY + delta).coerceAtLeast(0f)
                            },
                            onDragStopped = { velocity ->
                                if (offsetY > 180f || velocity > 700f) {
                                    onDismiss()
                                } else {
                                    offsetY = 0f
                                }
                            },
                        )
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SolarIcon(
                        icon = SolarIcons.EXTENSIONS,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    EtchedRoundButton(
                        icon = SolarIcons.CLOSE,
                        contentDescription = "Close",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        containerColor = scheme.surfaceVariant.copy(alpha = 0.55f),
                        contentColor = scheme.onSurfaceVariant,
                        onClick = onDismiss,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 260.dp, max = maxHeight - 64.dp),
                ) {
                    content()
                }
            }
        }
    }
}
