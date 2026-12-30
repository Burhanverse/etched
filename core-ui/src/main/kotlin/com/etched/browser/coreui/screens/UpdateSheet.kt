// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import android.text.format.Formatter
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdateState
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.resolveOverlayBackdrop
import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberBackdropLayer
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

internal data class ReleaseNoteSection(
    val heading: String?,
    val items: List<String>,
)

internal fun parseReleaseNotes(raw: String): List<ReleaseNoteSection> {
    if (raw.isBlank()) return emptyList()
    val sections = mutableListOf<ReleaseNoteSection>()
    var currentHeading: String? = null
    val currentItems = mutableListOf<String>()

    fun flush() {
        if (currentItems.isNotEmpty()) {
            sections += ReleaseNoteSection(currentHeading, currentItems.toList())
        }
        currentItems.clear()
    }

    raw.lineSequence().forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.startsWith("## ") -> {
                flush()
                currentHeading = trimmed.removePrefix("## ").trim().takeIf { it.isNotEmpty() }
            }
            trimmed.startsWith("- ") -> {
                val body = trimmed.removePrefix("- ").trim()
                if (body.isNotEmpty()) currentItems += "• $body"
            }
            trimmed.isNotEmpty() -> {
                currentItems += trimmed
            }
        }
    }
    flush()
    return sections
}

@Composable
fun UpdateSheet(
    state: UpdateState,
    installedVersionName: String,
    showUnknownSourcesDialog: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onStartDownload: (UpdateRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallReady: () -> Unit,
    onSkipVersion: (UpdateRelease) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismissUnknownSourcesDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors

    // Back closes the sheet without cancelling an active download.
    RegisterBackHandler(BackPriority.POPUP) {
        onDismiss()
    }

    val release: UpdateRelease? = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.Verifying -> state.release
        is UpdateState.ReadyToInstall -> state.release
        is UpdateState.Installing -> state.release
        is UpdateState.Error -> state.release
        else -> null
    }

    val liveAnnouncement = when (state) {
        is UpdateState.Verifying -> stringResource(R.string.updater_verifying)
        is UpdateState.ReadyToInstall -> "Etched ${state.release.versionName} ready to install"
        is UpdateState.Installing -> stringResource(R.string.updater_action_installing)
        is UpdateState.Error -> state.message
        else -> ""
    }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp
    val sheetHaze = rememberHazeState()
    val layerEntry = rememberBackdropLayer(
        id = "update_sheet",
        kind = BackdropLayerKind.SHEET,
        source = BackdropLayerSource.LiveHaze(sheetHaze),
    )
    val resolvedBackdrop = resolveOverlayBackdrop(
        layerId = "update_sheet",
        kind = BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val sheetFill = if (glassEnabled) {
        val adaptedAlpha = if (resolvedBackdrop.averageArgb != null) {
            EtchedContrast.safeGlassAlpha(
                textArgb = scheme.onSurface.toArgb(),
                glassBaseArgb = scheme.surfaceContainerHigh.toArgb(),
                backdropArgb = resolvedBackdrop.averageArgb,
                baseAlpha = tokens.glassTint.alpha,
            )
        } else {
            tokens.glassTint.alpha
        }
        tokens.glassTint.copy(alpha = adaptedAlpha)
    } else {
        scheme.surfaceContainerHigh
    }

    Box(modifier = Modifier.fillMaxSize().hazeSource(sheetHaze)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = sheetShape,
            blurRadius = 36.dp,
            elevated = true,
            includeBackdropGrain = true,
            tintOverride = sheetFill,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (liveAnnouncement.isNotEmpty()) {
                    Text(
                        text = liveAnnouncement,
                        modifier = Modifier
                            .size(1.dp)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = liveAnnouncement
                            },
                    )
                }

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        icon = SolarIcons.DOWNLOAD,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.updater_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceVariant.copy(alpha = 0.55f))
                            .etchedClickable(CircleShape, onClickLabel = "Close") { onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.CLOSE,
                            contentDescription = "Close",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (release != null) {
                    val sizeText = Formatter.formatShortFileSize(context, release.apkSizeBytes)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$installedVersionName → ${release.versionName}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.primary,
                        )
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }

                    val sections = remember(release.releaseNotes) { parseReleaseNotes(release.releaseNotes) }
                    if (sections.isNotEmpty()) {
                        val notesScroll = rememberScrollState()
                        val containerTint = scheme.surfaceVariant.copy(alpha = 0.35f)
                        val thumbColor = scheme.onSurfaceVariant.copy(alpha = 0.35f)
                        val edgeBg = scheme.surfaceContainerHigh
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(containerTint)
                                .drawWithContent {
                                    drawContent()
                                    if (notesScroll.canScrollBackward) {
                                        val fadeH = 16.dp.toPx()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(edgeBg.copy(alpha = 0.72f), Color.Transparent),
                                                startY = 0f,
                                                endY = fadeH,
                                            ),
                                            size = Size(size.width, fadeH),
                                        )
                                    }
                                    if (notesScroll.canScrollForward) {
                                        val fadeH = 28.dp.toPx()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, edgeBg.copy(alpha = 0.85f)),
                                                startY = size.height - fadeH,
                                                endY = size.height,
                                            ),
                                            topLeft = Offset(0f, size.height - fadeH),
                                            size = Size(size.width, fadeH),
                                        )
                                    }
                                    val maxScroll = notesScroll.maxValue
                                    if (maxScroll > 0) {
                                        val trackPad = 8.dp.toPx()
                                        val trackH = (size.height - trackPad * 2f).coerceAtLeast(16f)
                                        val thumbH = (trackH * (size.height / (size.height + maxScroll))).coerceIn(20.dp.toPx(), trackH)
                                        val fraction = notesScroll.value.toFloat() / maxScroll.toFloat()
                                        val thumbTop = trackPad + (trackH - thumbH) * fraction
                                        val thumbW = 3.dp.toPx()
                                        drawRoundRect(
                                            color = thumbColor,
                                            topLeft = Offset(size.width - thumbW - 5.dp.toPx(), thumbTop),
                                            size = Size(thumbW, thumbH),
                                            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
                                        )
                                    }
                                },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(notesScroll)
                                    .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                sections.forEach { section ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        section.heading?.let { heading ->
                                            Text(
                                                text = heading,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = scheme.onSurface,
                                            )
                                        }
                                        section.items.forEach { item ->
                                            Text(
                                                text = item,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (section.heading != null) scheme.onSurface else scheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenUrl(release.htmlUrl)
                        },
                    ) {
                        Text(stringResource(R.string.updater_view_github))
                    }
                }

                when (state) {
                    is UpdateState.Checking -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.updater_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                            )
                        }
                    }
                    is UpdateState.Available -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.secondaryContainer,
                                    contentColor = scheme.onSecondaryContainer,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.updater_action_later))
                            }
                            Button(
                                onClick = { onStartDownload(state.release) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.primary,
                                    contentColor = scheme.onPrimary,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.updater_action_update))
                            }
                        }
                        TextButton(
                            onClick = {
                                onSkipVersion(state.release)
                                onDismiss()
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(stringResource(R.string.updater_action_skip))
                        }
                    }
                    is UpdateState.Downloading -> {
                        val doneStr = Formatter.formatShortFileSize(context, state.bytesDownloaded)
                        val totalStr = Formatter.formatShortFileSize(context, state.totalBytes)
                        val pct = (state.progressFraction * 100).toInt()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "$doneStr / $totalStr ($pct%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onCancelDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.updater_action_cancel))
                        }
                    }
                    is UpdateState.Verifying -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.updater_verifying),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                            )
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        Button(
                            onClick = onInstallReady,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.updater_action_install))
                        }
                    }
                    is UpdateState.Installing -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.updater_action_installing))
                        }
                    }
                    is UpdateState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenUrl(state.releasePageUrl)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.secondaryContainer,
                                    contentColor = scheme.onSecondaryContainer,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.updater_open_release_page))
                            }
                            val errRelease = state.release
                            if (errRelease != null) {
                                Button(
                                    onClick = { onStartDownload(errRelease) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.primary,
                                        contentColor = scheme.onPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.updater_action_retry))
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    if (showUnknownSourcesDialog) {
        EtchedDialog(
            title = stringResource(R.string.updater_unknown_sources_title),
            message = stringResource(R.string.updater_unknown_sources_body),
            icon = SolarIcons.DOWNLOAD,
            confirmLabel = stringResource(R.string.updater_open_settings),
            dismissLabel = stringResource(R.string.updater_action_cancel),
            onConfirm = {
                onDismissUnknownSourcesDialog()
                onOpenUnknownSourcesSettings()
            },
            onDismiss = onDismissUnknownSourcesDialog,
        )
    }
}
