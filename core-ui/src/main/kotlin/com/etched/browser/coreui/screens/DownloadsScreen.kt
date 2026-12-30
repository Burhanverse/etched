// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — download request/duplicate/options dialogs (rebuilt for Etched glass kit; no Compose port)

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.EtchedSheet
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExternalDownloadRequest
import dev.chrisbanes.haze.HazeState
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

internal enum class DownloadCategory(val label: String) {
    ALL("All"), ACTIVE("Active"), MEDIA("Media"), DOCS("Docs"), APKS("APKs")
}

internal enum class DownloadSort(val label: String) {
    NEWEST("Newest"), OLDEST("Oldest"), NAME("Name"), LARGEST("Largest")
}

internal fun sortDownloads(items: List<DownloadItem>, sort: DownloadSort): List<DownloadItem> = when (sort) {
    DownloadSort.NEWEST -> items.sortedByDescending { it.createdAt }
    DownloadSort.OLDEST -> items.sortedBy { it.createdAt }
    DownloadSort.NAME -> items.sortedWith(
        compareBy<DownloadItem> { it.filename.lowercase(Locale.ROOT) }
            .thenByDescending { it.createdAt },
    )
    DownloadSort.LARGEST -> items.sortedWith(
        compareByDescending<DownloadItem> { it.totalBytes.takeIf { size -> size >= 0L } ?: Long.MIN_VALUE }
            .thenByDescending { it.createdAt },
    )
}

internal fun downloadCategoryOf(item: DownloadItem): Set<DownloadCategory> {
    val ext = item.filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val mime = item.mimeType?.lowercase(Locale.ROOT).orEmpty()
    val out = mutableSetOf<DownloadCategory>()
    if (item.status in DownloadStatus.NOT_FINISHED) out += DownloadCategory.ACTIVE
    if (mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/") ||
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "mp4", "mkv", "webm", "mp3", "wav", "flac", "m4a")
    ) out += DownloadCategory.MEDIA
    if (ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "epub", "csv") ||
        mime == "application/pdf"
    ) out += DownloadCategory.DOCS
    if (ext == "apk" || ext == "apks" || mime.contains("android.package")) out += DownloadCategory.APKS
    return out
}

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
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenExisting,
            )
            EtchedActionPill(
                label = "Download again",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.TONAL,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDownloadAgain,
            )
            EtchedActionPill(
                label = "Cancel",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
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
            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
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
            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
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

@Composable
fun DownloadsDrawerContent(
    downloads: List<DownloadItem>,
    eta: DownloadEta,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onOpen: (DownloadItem) -> Unit,
    onShare: (DownloadItem) -> Unit = {},
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onClearFinished: () -> Unit,
    onManualUrl: (String) -> Unit,
    onSetSpeedLimit: (String, Long) -> Unit,
    onSetParts: (String, Int) -> Unit,
    onDismissSheet: () -> Unit = {},
    onDeleteRequest: (DownloadItem) -> Unit = {},
    onClearRequest: () -> Unit = {},
    onOptionsRequest: (DownloadItem) -> Unit = {},
) {
    var category by remember { mutableStateOf(DownloadCategory.ALL) }
    var sort by remember { mutableStateOf(DownloadSort.NEWEST) }
    var query by remember { mutableStateOf("") }
    var manualUrl by remember { mutableStateOf("") }
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    // Dialogs/sheets are hoisted to the shell overlay slot (DL-15): fillMaxSize
    // overlays rendered inside this scrollable drawer would land off-screen.

    val scheme = MaterialTheme.colorScheme
    val filtered = sortDownloads(downloads.filter { item ->
        val inCategory = category == DownloadCategory.ALL || category in downloadCategoryOf(item)
        val matchesQuery = query.isBlank() ||
            item.filename.contains(query, ignoreCase = true) ||
            item.host.contains(query, ignoreCase = true)
        inCategory && matchesQuery
    }, sort)
    val hasFinished = downloads.any { it.status == DownloadStatus.COMPLETE || it.status == DownloadStatus.FAILED }

    // Category chips
    EtchedControlRow(
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        DownloadCategory.entries.forEach { cat ->
            val selected = cat == category
            EtchedGlassChip(
                label = cat.label,
                containerColor = if (selected) scheme.primaryContainer
                else scheme.surfaceContainerHigh.copy(alpha = 0.72f),
                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                onClick = { category = cat },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    EtchedControlRow(
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Sort", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        DownloadSort.entries.forEach { option ->
            val selected = option == sort
            EtchedGlassChip(
                label = option.label,
                containerColor = if (selected) scheme.secondaryContainer
                else scheme.surfaceContainerHigh.copy(alpha = 0.72f),
                contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                onClick = { sort = option },
            )
        }
    }
    Spacer(Modifier.height(10.dp))

    // Search + manual URL (borderless glass fields)
    val queryState = rememberSyncedTextFieldState(value = query, onValueChange = { query = it })
    BasicTextField(
        state = queryState,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = EtchedUiTokens.ControlHeight)
            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = "Search downloads" },
        decorator = { inner ->
            if (queryState.text.isEmpty()) {
                Text("Search downloads", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            inner()
        },
    )
    Spacer(Modifier.height(10.dp))
    EtchedControlRow(
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val manualUrlState = rememberSyncedTextFieldState(value = manualUrl, onValueChange = { manualUrl = it })
        BasicTextField(
            state = manualUrlState,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = EtchedUiTokens.ControlHeight)
                .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .semantics { contentDescription = "Download URL" },
            decorator = { inner ->
                if (manualUrlState.text.isEmpty()) {
                    Text("Paste a download URL", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                inner()
            },
        )
        EtchedRoundButton(
            icon = SolarIcons.DOWNLOAD,
            contentDescription = "Add download URL",
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            onClick = {
                val url = manualUrlState.text.toString()
                if (url.isNotBlank()) {
                    onManualUrl(url.trim())
                    manualUrlState.clearText()
                    manualUrl = ""
                }
            },
        )
    }

    if (hasFinished) {
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            EtchedActionPill(
                label = "Clear finished",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.DESTRUCTIVE,
                onClick = onClearRequest,
            )
        }
    }
    Spacer(Modifier.height(12.dp))

    if (filtered.isEmpty()) {
        EtchedFrostedCard(hazeState, glassEnabled) {
            Text("No downloads yet.", modifier = Modifier.padding(16.dp))
        }
    } else {
        filtered.forEachIndexed { index, item ->
            val position = when {
                filtered.size == 1 -> SegmentPosition.SINGLE
                index == 0 -> SegmentPosition.TOP
                index == filtered.lastIndex -> SegmentPosition.BOTTOM
                else -> SegmentPosition.MIDDLE
            }
            DownloadRow(
                item = item,
                position = position,
                etaSeconds = eta.secondsLeft(item),
                hazeState = hazeState,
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
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    position: SegmentPosition,
    etaSeconds: Long?,
    hazeState: HazeState?,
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
    val statusText = when (item.status) {
        DownloadStatus.COMPLETE -> "Saved · ${formatDownloadBytes(item.bytesDownloaded)}"
        DownloadStatus.FAILED -> item.failure?.message ?: "Failed"
        DownloadStatus.CANCELLED -> "Cancelled"
        DownloadStatus.PAUSED -> when (item.waitReason) {
            com.etched.browser.engineapi.DownloadWaitReason.OFFLINE ->
                "Waiting for network · ${formatDownloadBytes(item.bytesDownloaded)}"
            com.etched.browser.engineapi.DownloadWaitReason.UNMETERED_ONLY ->
                "Waiting for Wi-Fi · ${formatDownloadBytes(item.bytesDownloaded)}"
            else -> "Paused · ${formatDownloadBytes(item.bytesDownloaded)}"
        }
        DownloadStatus.FINALIZING -> "Finishing… ${item.finalizingProgress}%"
        DownloadStatus.QUEUED -> "Queued"
        DownloadStatus.CONNECTING -> "Connecting…"
        DownloadStatus.RETRYING -> "Retrying…"
        DownloadStatus.DOWNLOADING -> listOfNotNull(
            "${formatDownloadBytes(item.bytesDownloaded)}" +
                if (item.totalBytes > 0L) " / ${formatDownloadBytes(item.totalBytes)}" else "",
            formatDownloadSpeed(item.speedBytesPerSec).takeIf { it.isNotEmpty() },
            formatDownloadEta(etaSeconds).takeIf { it.isNotEmpty() },
            percent.takeIf { it >= 0 }?.let { "$it%" },
        ).joinToString(" · ")
    }
    EtchedFrostedCard(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        position = position,
        onClick = if (item.status == DownloadStatus.COMPLETE) onOpen else null,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(EtchedUiTokens.ListThumbSize).clip(CircleShape).background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.status == DownloadStatus.COMPLETE) {
                        SolarIcon(SolarIcons.CHECK, contentDescription = "Download complete", modifier = Modifier.size(EtchedUiTokens.ControlIconSize))
                    } else {
                        SolarIcon(
                            SolarIcons.DOWNLOAD,
                            contentDescription = null,
                            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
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
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .semantics { contentDescription = "New file name" },
                        )
                    } else {
                        Text(
                            text = item.filename,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
            // Thin progress bar (transform only, no relayout)
            if (percent >= 0 || item.status == DownloadStatus.FINALIZING) {
                val fraction = if (item.status == DownloadStatus.FINALIZING) {
                    item.finalizingProgress / 100f
                } else {
                    percent.coerceAtLeast(0) / 100f
                }
                Spacer(Modifier.height(8.dp))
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
                                if (item.waitReason == com.etched.browser.engineapi.DownloadWaitReason.UNMETERED_ONLY) {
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
}

@Composable
private fun DownloadIconButton(icon: SolarIcons, description: String, onClick: () -> Unit) {
    EtchedRoundButton(
        icon = icon,
        contentDescription = description,
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        onClick = onClick,
    )
}
