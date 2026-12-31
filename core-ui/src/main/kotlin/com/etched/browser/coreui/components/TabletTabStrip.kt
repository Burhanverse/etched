// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAdaptiveDimens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.etchedSoftShadow
import com.etched.browser.engineapi.ProfileInfo
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState

/**
 * Glass tab strip displayed on expanded-width windows (840dp+) when enabled.
 * Reuses TabManager collections and respects profile, private, and Space scoping.
 */
@Composable
fun TabletTabStrip(
    tabs: List<TabRecord>,
    selectedTabId: String?,
    isPrivate: Boolean,
    activeSpaceName: String?,
    activeProfile: ProfileInfo?,
    showProfileIndicator: Boolean,
    faviconStateFor: (String, Boolean) -> FaviconLoadState,
    glassEnabled: Boolean,
    hazeState: HazeState? = null,
    backdropState: GlassBlurState = GlassBlurState.READY,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    LaunchedEffect(selectedTabId, tabs.size) {
        val idx = tabs.indexOfFirst { it.id == selectedTabId }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = RoundedCornerShape(0.dp),
        hasHazeSource = hazeState != null,
        backdropState = backdropState,
        blurRadius = 36.dp,
        elevated = true,
        shadowYOffset = 2.dp,
        tintOverride = scheme.surfaceContainerHigh,
        tintAlphaOverride = DockedBarGeometry.DOCK_TINT_ALPHA,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .height(EtchedAdaptiveDimens.TabStripHeight)
                .padding(horizontal = EtchedUiTokens.ControlGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
        ) {
            val badgeLabel = when {
                isPrivate -> "Private"
                !activeSpaceName.isNullOrBlank() -> activeSpaceName
                showProfileIndicator && activeProfile != null && !activeProfile.isDefault -> activeProfile.name
                else -> null
            }
            if (badgeLabel != null) {
                Box(
                    modifier = Modifier
                        .height(EtchedUiTokens.TouchTargetSize)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Open tabs and spaces", onClick = onOpenTabSwitcher),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .height(EtchedUiTokens.MediumControlHeight)
                            .clip(CircleShape)
                            .background(
                                if (isPrivate) scheme.tertiaryContainer else scheme.secondaryContainer,
                            )
                            .padding(horizontal = EtchedUiTokens.MediumPaddingHorizontal),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.MediumIconTextGap),
                    ) {
                        SolarIcon(
                            icon = if (isPrivate) SolarIcons.PRIVATE else SolarIcons.TABS,
                            contentDescription = null,
                            tint = if (isPrivate) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isPrivate) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(items = tabs, key = { it.id }, contentType = { if (it.pinned) "pinned" else "tab" }) { tab ->
                    TabletStripTabChip(
                        tab = tab,
                        selected = tab.id == selectedTabId,
                        faviconState = faviconStateFor(tab.url, tab.isPrivate),
                        onSelect = { onSelectTab(tab.id) },
                        onClose = { onCloseTab(tab.id) },
                    )
                }
            }

            GlassIconButton(
                icon = SolarIcons.ADD,
                contentDescription = "New tab",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tier = ControlTier.MEDIUM,
                onClick = onNewTab,
            )
        }
    }
}

@Composable
private fun TabletStripTabChip(
    tab: TabRecord,
    selected: Boolean,
    faviconState: FaviconLoadState,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = CircleShape
    val bg: Color = when {
        selected -> scheme.primaryContainer
        else -> scheme.surfaceContainerHighest.copy(alpha = 0.62f)
    }
    val fg: Color = if (selected) scheme.onPrimaryContainer else scheme.onSurface
    val label = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "Etched" } }

    Box(
        modifier = Modifier
            .height(EtchedUiTokens.MediumControlHeight)
            .then(
                if (selected) {
                    Modifier.etchedSoftShadow(shape = shape, elevation = 4.dp, yOffset = 1.dp)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(bg)
            .then(
                if (tab.pinned) {
                    Modifier.width(EtchedUiTokens.MediumControlHeight)
                } else {
                    Modifier.widthIn(min = 112.dp, max = 216.dp)
                },
            )
            .etchedClickable(shape, onClickLabel = label, onClick = onSelect)
            .semantics { contentDescription = if (selected) "$label, active tab" else label },
        contentAlignment = Alignment.Center,
    ) {
        if (tab.pinned) {
            FaviconImage(
                state = faviconState,
                size = EtchedUiTokens.InlineIndicatorSize,
                cornerRadius = EtchedUiTokens.FaviconCornerRadius,
                chipBackgroundColor = bg,
                fallback = {
                    SolarIcon(
                        icon = SolarIcons.GLOBE,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                },
            )
        } else {
            Row(
                modifier = Modifier.padding(
                    start = EtchedUiTokens.MediumPaddingHorizontal,
                    end = 4.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.MediumIconTextGap),
            ) {
                FaviconImage(
                    state = faviconState,
                    size = EtchedUiTokens.InlineIndicatorSize,
                    cornerRadius = EtchedUiTokens.FaviconCornerRadius,
                    chipBackgroundColor = bg,
                    fallback = {
                        SolarIcon(
                            icon = if (tab.isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                    },
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .size(EtchedUiTokens.SmallControlHeight)
                        .clip(CircleShape)
                        .etchedClickable(CircleShape, onClickLabel = "Close $label", onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.OUTLINE_CLOSE,
                        contentDescription = "Close $label",
                        tint = fg.copy(alpha = 0.78f),
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                }
            }
        }
    }
}
