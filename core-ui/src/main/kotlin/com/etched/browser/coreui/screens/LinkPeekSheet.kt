// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinkPeekSheet(
    request: LinkPeekRequest,
    peekState: TabRuntimeState,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onOpenInTab: (String) -> Unit,
    onOpenInBackground: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String, String) -> Unit,
    onDismiss: () -> Unit,
    onDownloadLink: (String) -> Unit = {},
    onAddShortcutLink: ((String, String) -> Unit)? = null,
    onReverseImageSearch: ((String) -> Unit)? = null,
    peekContentSlot: @Composable () -> Unit,
) {
    com.etched.browser.coreui.theme.RegisterBackHandler(com.etched.browser.browser.BackPriority.POPUP) {
        onDismiss()
    }

    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val sheetHaze = dev.chrisbanes.haze.rememberHazeState()
    val layerEntry = com.etched.browser.coreui.theme.rememberBackdropLayer(
        id = "link_peek_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        source = com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(sheetHaze),
    )
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "link_peek_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val maxH = com.etched.browser.browser.EtchedAdaptiveLayout.maxOverlayHeightDp(
        windowHeightDp = windowInfo.heightDp,
        defaultFraction = 0.78f,
        isShortHeight = windowInfo.isShortHeight,
    ).dp
    val sheetShape = RoundedCornerShape(topStart = EtchedUiTokens.SheetCornerRadius, topEnd = EtchedUiTokens.SheetCornerRadius)
    val resolvedUrl = peekState.url.takeIf { it.isNotBlank() && it != "about:blank" } ?: request.url
    val host = UrlParser.displayHost(resolvedUrl)
    val title = peekState.title.takeIf { it.isNotBlank() && it != "New Tab" }
        ?: request.linkText?.takeIf { it.isNotBlank() }
        ?: host

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(sheetHaze),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = EtchedMotion.SCRIM_ALPHA))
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
            blurRadius = 40.dp,
            elevated = true,
            includeBackdropGrain = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                .fillMaxWidth()
                .height(maxH),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(top = 10.dp, bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = EtchedUiTokens.DragHandleWidth, height = EtchedUiTokens.DragHandleHeight)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                        .align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(10.dp))

                // Header
                EtchedControlRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = EtchedUiTokens.ScreenMargin),
                    horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                ) {
                    Box(
                        modifier = Modifier
                            .size(EtchedUiTokens.ControlHeight)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (peekState.isLoading) {
                            LoadingIndicator(
                                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                                color = scheme.onPrimaryContainer,
                            )
                        } else {
                            SolarIcon(
                                icon = SolarIcons.GLOBE,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CLOSE,
                        contentDescription = "Close preview",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        contentColor = scheme.onSurface,
                        onClick = onDismiss,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Live GeckoView preview surface
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = EtchedUiTokens.ScreenMargin)
                        .clip(RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius))
                        .background(scheme.surface),
                ) {
                    peekContentSlot()
                }

                Spacer(Modifier.height(10.dp))

                // Bottom action dock
                if (request.isExternalPreview) {
                    Text(
                        text = "Temporary private preview — sites appear signed out. Nothing is saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = EtchedUiTokens.ScreenMargin),
                    )
                    Spacer(Modifier.height(6.dp))
                    EtchedControlRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = EtchedUiTokens.ScreenMargin)
                            .clip(RoundedCornerShape(EtchedUiTokens.SheetCornerRadius))
                            .background(tokens.dockFill)
                            .padding(horizontal = EtchedUiTokens.CompactCapsuleInset, vertical = EtchedUiTokens.CompactCapsuleInset),
                        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                    ) {
                        Spacer(Modifier.width(EtchedUiTokens.ControlGap))
                        SolarIcon(
                            icon = if (peekState.isSecure) SolarIcons.LOCK else SolarIcons.BROKEN_SHIELD,
                            contentDescription = if (peekState.isSecure) "Secure" else "Not secure",
                            tint = if (peekState.isSecure) scheme.primary else scheme.error,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                        Text(
                            text = host,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        PeekDockAction(
                            icon = SolarIcons.OUTLINE_ADD,
                            label = "Open",
                            onClick = { onOpenInTab(resolvedUrl) },
                        )
                        PeekDockAction(
                            icon = SolarIcons.SHARE,
                            label = "Share",
                            onClick = { onShareUrl(title, resolvedUrl) },
                        )
                        EtchedRoundButton(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Close preview",
                            contentColor = scheme.onSurface,
                            onClick = onDismiss,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = EtchedUiTokens.ScreenMargin)
                            .height(EtchedUiTokens.CapsuleHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.SheetCornerRadius))
                            .background(tokens.dockFill)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = EtchedUiTokens.CompactCapsuleInset),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        PeekDockAction(
                            icon = SolarIcons.OUTLINE_ADD,
                            label = "Open Tab",
                            onClick = { onOpenInTab(resolvedUrl) },
                        )
                        PeekDockAction(
                            icon = SolarIcons.OUTLINE_TABS,
                            label = "Background",
                            onClick = { onOpenInBackground(resolvedUrl) },
                        )
                        PeekDockAction(
                            icon = SolarIcons.COPY,
                            label = "Copy",
                            onClick = { onCopyUrl(resolvedUrl) },
                        )
                        PeekDockAction(
                            icon = SolarIcons.SHARE,
                            label = "Share",
                            onClick = { onShareUrl(title, resolvedUrl) },
                        )
                        val imageUri = request.imageUri
                        if (onReverseImageSearch != null && !imageUri.isNullOrBlank()) {
                            PeekDockAction(
                                icon = SolarIcons.SEARCH,
                                label = "Search image",
                                onClick = { onReverseImageSearch(imageUri) },
                            )
                        }
                        PeekDockAction(
                            icon = SolarIcons.DOWNLOAD,
                            label = "Download",
                            onClick = { onDownloadLink(request.imageUri ?: resolvedUrl) },
                        )
                        if (onAddShortcutLink != null && !peekState.isPrivate) {
                            PeekDockAction(
                                icon = SolarIcons.ADD,
                                label = "Shortcut",
                                onClick = {
                                    onAddShortcutLink(title, resolvedUrl)
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeekDockAction(
    icon: SolarIcons,
    label: String,
    onClick: () -> Unit,
) {
    com.etched.browser.coreui.components.EtchedGlassChip(
        label = label,
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.0f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        leadingIcon = icon,
        onClickLabel = label,
        onClick = onClick,
    )
}
