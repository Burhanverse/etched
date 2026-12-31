// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — download request/duplicate/options dialogs (rebuilt for Etched glass kit; no Compose port)

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.download.DownloadEta
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.LocalEtchedPageHazeState
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.EtchedSheet
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.DownloadWaitReason
import com.etched.browser.engineapi.ExternalDownloadRequest
import java.net.URI
import java.util.Locale

internal fun formatDownloadBytes(bytes: Long): String = when {
    bytes < 0L -> "Unknown size"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

internal fun formatDownloadSpeed(bytesPerSec: Long): String =
    if (bytesPerSec <= 0L) "" else "${formatDownloadBytes(bytesPerSec)}/s"

internal fun formatDownloadEta(seconds: Long?): String = when {
    seconds == null -> ""
    seconds < 60L -> "${seconds}s left"
    seconds < 3600L -> "${seconds / 60}m left"
    else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
}

internal fun filterAndSortDownloads(items: List<DownloadItem>, query: String): List<DownloadItem> {
    val trimmed = query.trim()
    val filtered = if (trimmed.isEmpty()) {
        items
    } else {
        items.filter { item ->
            item.filename.contains(trimmed, ignoreCase = true) ||
                item.host.contains(trimmed, ignoreCase = true)
        }
    }
    return filtered.sortedByDescending { it.createdAt }
}

internal fun shouldShowDownloadProgress(item: DownloadItem): Boolean =
    item.status in DownloadStatus.NOT_FINISHED &&
        (item.progressPercent >= 0 || item.status == DownloadStatus.FINALIZING)

internal fun hasFinishedDownloads(items: List<DownloadItem>): Boolean =
    items.any { it.status == DownloadStatus.COMPLETE || it.status == DownloadStatus.FAILED }

internal fun hostOf(request: ExternalDownloadRequest): String =
    runCatching { URI(request.url).host }.getOrNull().takeUnless { it.isNullOrBlank() }
        ?: runCatching { URI(request.url).authority }.getOrNull().orEmpty()

@Composable
fun DownloadConfirmSheet(
    request: ExternalDownloadRequest,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val nameState = rememberTextFieldState(initialText = request.filename)
    var tapped by remember(request.requestId) { mutableStateOf(false) }
    LaunchedEffect(request.requestId, request.filename) {
        if (nameState.text.toString() != request.filename) {
            nameState.edit { replace(0, length, request.filename) }
        }
    }
    EtchedDialog(
        title = "Download file?",
        message = listOfNotNull(
            hostOf(request).takeIf { it.isNotBlank() },
            request.totalBytes.takeIf { it > 0L }?.let { formatDownloadBytes(it) },
            request.mimeType,
            if (request.isPrivate) "Private tab" else null,
        ).joinToString(" · "),
        icon = SolarIcons.DOWNLOAD,
        confirmLabel = "Download",
        dismissLabel = "Cancel",
        confirmEnabled = !tapped,
        onConfirm = {
            tapped = true
            onConfirm(nameState.text.toString())
        },
        onDismiss = onDismiss,
    ) {
        BasicTextField(
            state = nameState,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EtchedUiTokens.ControlHeight)
                .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .semantics { contentDescription = "File name" },
        )
    }
}

@Composable
fun DuplicateDownloadSheet(
    existingName: String,
    onOpenExisting: () -> Unit,
    onDownloadAgain: () -> Unit,
    onCancel: () -> Unit,
) {
    EtchedDialog(
        title = "File already exists",
        message = "\"$existingName\" is already in your downloads.",
        icon = SolarIcons.DOWNLOAD,
        showActions = false,
        onDismiss = onCancel,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap)) {
            EtchedActionPill(
                label = "Open existing",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenExisting,
            )
            EtchedActionPill(
                label = "Download again",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.TONAL,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDownloadAgain,
            )
            EtchedActionPill(
                label = "Cancel",
                tier = ControlTier.SMALL,
                style = EtchedPillStyle.SECONDARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = onCancel,
            )
        }
    }
}

@Composable
fun DownloadOptionsSheet(
    item: DownloadItem,
    onSetSpeedLimit: (Long) -> Unit,
    onSetParts: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val speedOptions = listOf(
        0L to "No limit", 256L * 1024 to "256 KB/s", 1024L * 1024 to "1 MB/s", 5L * 1024 * 1024 to "5 MB/s",
    )
    val partOptions = listOf(0 to "Auto", 1 to "1 part", 2 to "2 parts", 4 to "4 parts", 8 to "8 parts", 16 to "16 parts")
    EtchedSheet(
        title = item.filename,
        subtitle = "Speed limit and parallel parts for this download",
        icon = SolarIcons.TUNING,
        onDismiss = onDismiss,
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Speed limit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        EtchedControlRow(
            tier = ControlTier.SMALL,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            speedOptions.forEach { (value, label) ->
                val selected = item.speedLimitBytesPerSec == value
                EtchedGlassChip(
                    label = label,
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    onClick = { onSetSpeedLimit(value) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Parallel parts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        EtchedControlRow(
            tier = ControlTier.SMALL,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            partOptions.forEach { (value, label) ->
                val selected = item.multithreadingParts == value
                EtchedGlassChip(
                    label = label,
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    onClick = { onSetParts(value) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Changes apply on the next (re)start of this transfer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Full-screen frosted-glass Downloads page matching Etched XT's layout and spacing.
 */
@Composable
fun DownloadsScreen(
    downloads: List<DownloadItem>,
    glassEnabled: Boolean,
    onPageOpened: () -> Unit,
    onOpen: (DownloadItem) -> Unit,
    onShare: (DownloadItem) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onManualUrl: (String) -> Unit,
    onDeleteRequest: (DownloadItem) -> Unit,
    onClearFinishedRequest: () -> Unit,
    onOptionsRequest: (DownloadItem) -> Unit,
    onOpenSettings: () -> Unit = {},
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onPageOpened()
    }

    val scheme = MaterialTheme.colorScheme
    val downloadEta = remember { DownloadEta() }
    LaunchedEffect(downloads) {
        downloads.forEach { downloadEta.observe(it) }
    }

    var query by remember { mutableStateOf("") }
    val manualUrlState = rememberTextFieldState(initialText = "")
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

    val filtered = remember(downloads, query) { filterAndSortDownloads(downloads, query) }
    val hasFinished = remember(downloads) { hasFinishedDownloads(downloads) }

    EtchedPage(
        title = "Downloads",
        glassEnabled = glassEnabled,
        scrollEnabled = false,
        horizontalContentPadding = 0.dp,
        applyImePadding = true,
        onBack = onBack,
        trailingAction = {
            GlassIconButton(
                icon = SolarIcons.SETTINGS,
                contentDescription = "Download settings",
                hazeState = LocalEtchedPageHazeState.current,
                glassEnabled = glassEnabled,
                tier = ControlTier.MEDIUM,
                onClick = onOpenSettings,
            )
        },
    ) {
        EtchedTonalField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search downloads",
            leadingIcon = SolarIcons.SEARCH,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EtchedUiTokens.ScreenMargin)
                .semantics { contentDescription = "Search downloads" },
        )

        EtchedControlRow(
            tier = ControlTier.LARGE,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EtchedUiTokens.ScreenMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                    .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    BasicTextField(
                        state = manualUrlState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Download URL" },
                        decorator = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (manualUrlState.text.isEmpty()) {
                                    Text(
                                        text = "Paste a download URL",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                if (manualUrlState.text.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(EtchedUiTokens.SmallControlHeight)
                            .etchedClickable(CircleShape, onClickLabel = "Clear download URL") {
                                manualUrlState.clearText()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Clear",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                    }
                }
            }
            EtchedRoundButton(
                icon = SolarIcons.DOWNLOAD,
                contentDescription = "Download URL",
                tier = ControlTier.LARGE,
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                onClick = {
                    val url = manualUrlState.text.toString().trim()
                    if (url.isNotEmpty()) {
                        onManualUrl(url)
                        manualUrlState.clearText()
                    }
                },
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = EtchedUiTokens.ScreenMargin,
                end = EtchedUiTokens.ScreenMargin,
                top = 8.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                downloads.isEmpty() -> {
                    item(key = "empty_state") {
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
                                    SolarIcon(
                                        icon = SolarIcons.DOWNLOAD,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No downloads yet",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Files you download will appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                filtered.isEmpty() -> {
                    item(key = "no_results_state") {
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
                                    SolarIcon(
                                        icon = SolarIcons.SEARCH,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No matching downloads",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "No downloads match \"$query\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Clear search") {
                                        query = ""
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Clear search",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.primary,
                                )
                            }
                        }
                    }
                }
                else -> {
                    items(items = filtered, key = { it.id }) { item ->
                        DownloadRow(
                            item = item,
                            etaSeconds = downloadEta.secondsLeft(item),
                            glassEnabled = glassEnabled,
                            isRenaming = renamingId == item.id,
                            renameText = renameText,
                            onRenameTextChange = { renameText = it },
                            onOpen = { onOpen(item) },
                            onShare = { onShare(item) },
                            onPause = { onPause(item.id) },
                            onResume = { onResume(item.id) },
                            onCancel = { onCancel(item.id) },
                            onDelete = { onDeleteRequest(item) },
                            onRenameStart = {
                                renamingId = item.id
                                renameText = item.filename
                            },
                            onRenameConfirm = {
                                onRename(item.id, renameText)
                                renamingId = null
                            },
                            onRenameCancel = { renamingId = null },
                            onOptions = { onOptionsRequest(item) },
                        )
                    }
                }
            }

            if (hasFinished) {
                item(key = "clear_finished") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Clear finished downloads") {
                                    onClearFinishedRequest()
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear finished",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    etaSeconds: Long?,
    glassEnabled: Boolean,
    isRenaming: Boolean,
    renameText: String,
    onRenameTextChange: (String) -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRenameStart: () -> Unit,
    onRenameConfirm: () -> Unit,
    onRenameCancel: () -> Unit,
    onOptions: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val percent = item.progressPercent
    val showProgress = shouldShowDownloadProgress(item)
    val statusText = when (item.status) {
        DownloadStatus.COMPLETE -> "Saved · ${formatDownloadBytes(item.bytesDownloaded)}"
        DownloadStatus.FAILED -> item.failure?.message ?: "Failed"
        DownloadStatus.CANCELLED -> "Cancelled"
        DownloadStatus.PAUSED -> when (item.waitReason) {
            DownloadWaitReason.OFFLINE ->
                "Waiting for network · ${formatDownloadBytes(item.bytesDownloaded)}"
            DownloadWaitReason.UNMETERED_ONLY ->
                "Waiting for Wi-Fi · ${formatDownloadBytes(item.bytesDownloaded)}"
            else -> "Paused · ${formatDownloadBytes(item.bytesDownloaded)}"
        }
        DownloadStatus.FINALIZING -> "Finishing… ${item.finalizingProgress}%"
        DownloadStatus.QUEUED -> "Queued"
        DownloadStatus.CONNECTING -> "Connecting…"
        DownloadStatus.RETRYING -> "Retrying…"
        DownloadStatus.DOWNLOADING -> listOfNotNull(
            formatDownloadBytes(item.bytesDownloaded) +
                if (item.totalBytes > 0L) " / ${formatDownloadBytes(item.totalBytes)}" else "",
            formatDownloadSpeed(item.speedBytesPerSec).takeIf { it.isNotEmpty() },
            formatDownloadEta(etaSeconds).takeIf { it.isNotEmpty() },
            percent.takeIf { it >= 0 }?.let { "$it%" },
        ).joinToString(" · ")
    }
    EtchedCard(
        glassEnabled = glassEnabled,
        verticalPadding = 14.dp,
        onClick = if (item.status == DownloadStatus.COMPLETE && !isRenaming) onOpen else null,
        onClickLabel = if (item.status == DownloadStatus.COMPLETE && !isRenaming) "Open ${item.filename}" else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.ListThumbSize)
                    .clip(CircleShape)
                    .background(if (item.status == DownloadStatus.COMPLETE) scheme.primaryContainer else scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (item.status == DownloadStatus.COMPLETE) {
                    SolarIcon(
                        SolarIcons.CHECK,
                        contentDescription = "Download complete",
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                } else {
                    SolarIcon(
                        SolarIcons.DOWNLOAD,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                if (isRenaming) {
                    val renameState = rememberSyncedTextFieldState(
                        value = renameText,
                        onValueChange = onRenameTextChange,
                    )
                    BasicTextField(
                        state = renameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                            .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .semantics { contentDescription = "New file name" },
                    )
                } else {
                    Text(
                        text = item.filename,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == DownloadStatus.FAILED) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showProgress) {
            val fraction = if (item.status == DownloadStatus.FINALIZING) {
                item.finalizingProgress / 100f
            } else {
                percent.coerceAtLeast(0) / 100f
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .graphicsLayer {
                            scaleX = fraction.coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isRenaming) {
                DownloadIconButton(SolarIcons.CHECK, "Save name", onRenameConfirm)
                DownloadIconButton(SolarIcons.OUTLINE_CLOSE, "Cancel rename", onRenameCancel)
            } else {
                when (item.status) {
                    DownloadStatus.COMPLETE -> {
                        DownloadIconButton(SolarIcons.SHARE, "Share download", onShare)
                        DownloadIconButton(SolarIcons.OUTLINE_EDIT, "Rename download", onRenameStart)
                        DownloadIconButton(SolarIcons.OUTLINE_TRASH, "Delete download", onDelete)
                    }
                    DownloadStatus.FAILED -> {
                        if (item.retryEnabled) {
                            DownloadIconButton(SolarIcons.PLAY, "Retry download", onResume)
                        }
                        DownloadIconButton(SolarIcons.OUTLINE_TRASH, "Delete download", onDelete)
                    }
                    DownloadStatus.CANCELLED -> {
                        DownloadIconButton(SolarIcons.OUTLINE_TRASH, "Delete download", onDelete)
                    }
                    DownloadStatus.PAUSED -> {
                        DownloadIconButton(
                            SolarIcons.PLAY,
                            if (item.waitReason == DownloadWaitReason.UNMETERED_ONLY) {
                                "Download anyway"
                            } else {
                                "Resume download"
                            },
                            onResume,
                        )
                        DownloadIconButton(SolarIcons.OUTLINE_CLOSE, "Cancel download", onCancel)
                        DownloadIconButton(SolarIcons.TUNING, "Download options", onOptions)
                    }
                    else -> {
                        if (item.status in DownloadStatus.ACTIVELY_WORKING || item.status == DownloadStatus.QUEUED) {
                            DownloadIconButton(SolarIcons.PAUSE, "Pause download", onPause)
                        }
                        DownloadIconButton(SolarIcons.OUTLINE_CLOSE, "Cancel download", onCancel)
                        DownloadIconButton(SolarIcons.TUNING, "Download options", onOptions)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadIconButton(icon: SolarIcons, description: String, onClick: () -> Unit) {
    EtchedRoundButton(
        icon = icon,
        contentDescription = description,
        tier = ControlTier.SMALL,
        onClick = onClick,
    )
}
