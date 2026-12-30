// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import dev.chrisbanes.haze.HazeState

/**
 * True inside [EtchedControlRow] so sibling pills, chips, and round buttons all grow together
 * when large font scales text, while remaining [EtchedUiTokens.ControlHeight] (48dp) at 1.0x.
 */
internal val LocalInControlRow = compositionLocalOf { false }

/**
 * Finite control row whose children share [EtchedUiTokens.ControlGap] and grow to equal height
 * under large font scaling. Never wrap lazy/subcomposed containers inside this row.
 */
@Composable
fun EtchedControlRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(LocalInControlRow provides true) {
        Row(
            modifier = modifier.height(IntrinsicSize.Min),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
            content = content,
        )
    }
}

/**
 * Shared circular 48dp icon button (tonal/flat/surface/bar). When inside [EtchedControlRow],
 * matches sibling pill heights cleanly under large font scaling.
 */
@Composable
fun EtchedRoundButton(
    icon: SolarIcons,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    showBadgeDot: Boolean = false,
    badgeColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val inRow = LocalInControlRow.current
    val resolvedTint = contentColor ?: if (enabled) scheme.onSurface else scheme.onSurfaceVariant
    val sizeMod = if (inRow) {
        Modifier
            .defaultMinSize(
                minWidth = EtchedUiTokens.ControlHeight,
                minHeight = EtchedUiTokens.ControlHeight,
            )
            .fillMaxHeight()
            .aspectRatio(1f, matchHeightConstraintsFirst = true)
    } else {
        Modifier.size(EtchedUiTokens.ControlHeight)
    }
    val bgMod = if (containerColor != null) {
        Modifier.background(containerColor, CircleShape)
    } else {
        Modifier
    }
    val clickMod = if (onLongClick != null) {
        Modifier.etchedCombinedClickable(
            shape = CircleShape,
            enabled = enabled,
            onClickLabel = contentDescription,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.etchedClickable(
            shape = CircleShape,
            enabled = enabled,
            onClickLabel = contentDescription,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .then(sizeMod)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .then(bgMod)
            .then(clickMod),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalInControlRow provides false) {
            SolarIcon(
                icon = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
            )
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 10.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(badgeColor ?: scheme.tertiary),
                )
            }
        }
    }
}

/**
 * Shared frosted-glass or tonal pill chip (`48dp` min height, `CircleShape`, unified `16/12`
 * padding, `24dp` leading icon, vertically centered text).
 */
@Composable
fun EtchedGlassChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    glassEnabled: Boolean = true,
    preBlurredBackdrop: Boolean = false,
    tintOverride: Color? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    leadingIcon: SolarIcons? = null,
    leadingIconTint: Color? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    selected: Boolean? = null,
    onClickLabel: String? = label,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val inRow = LocalInControlRow.current
    val resolvedFg = contentColor ?: scheme.onSurface
    val heightMod = if (inRow) {
        Modifier
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .fillMaxHeight()
    } else {
        Modifier.defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
    }
    val semanticsMod = if (selected != null) {
        Modifier.semantics { this.selected = selected }
    } else {
        Modifier
    }
    val clickMod = if (onLongClick != null) {
        Modifier.etchedCombinedClickable(
            shape = CircleShape,
            onClickLabel = onClickLabel,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.etchedClickable(
            shape = CircleShape,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
    }

    val chipContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalInControlRow provides false) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                    .padding(
                        horizontal = EtchedUiTokens.ControlPaddingHorizontal,
                        vertical = EtchedUiTokens.ControlPaddingVertical,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlIconTextGap),
            ) {
                if (leadingContent != null) {
                    leadingContent()
                } else if (leadingIcon != null) {
                    SolarIcon(
                        icon = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint ?: resolvedFg,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = resolvedFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showChevron) {
                    SolarIcon(
                        icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                        contentDescription = null,
                        tint = resolvedFg.copy(alpha = 0.78f),
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                }
            }
        }
    }

    if (containerColor != null) {
        Box(
            modifier = modifier
                .then(heightMod)
                .then(semanticsMod)
                .clip(CircleShape)
                .background(containerColor)
                .then(clickMod),
            contentAlignment = Alignment.Center,
        ) {
            chipContent()
        }
    } else {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = CircleShape,
            preBlurredBackdrop = preBlurredBackdrop,
            tintOverride = tintOverride,
            elevated = false,
            innerModifier = clickMod,
            modifier = modifier
                .then(heightMod)
                .then(semanticsMod),
        ) {
            chipContent()
        }
    }
}

enum class EtchedPillStyle {
    PRIMARY,
    SECONDARY,
    TONAL,
    DESTRUCTIVE,
}

/**
 * Shared action pill button (`48dp` min height, `CircleShape`, unified `16/12` padding,
 * `24dp` optional leading icon, vertically centered label, uniform growth inside [EtchedControlRow]).
 */
@Composable
fun EtchedActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: EtchedPillStyle = EtchedPillStyle.PRIMARY,
    enabled: Boolean = true,
    leadingIcon: SolarIcons? = null,
    onClickLabel: String? = label,
) {
    val scheme = MaterialTheme.colorScheme
    val inRow = LocalInControlRow.current
    val bg = when {
        !enabled -> scheme.surfaceVariant
        style == EtchedPillStyle.PRIMARY -> scheme.primary
        style == EtchedPillStyle.TONAL -> scheme.primaryContainer
        style == EtchedPillStyle.DESTRUCTIVE -> scheme.errorContainer
        else -> scheme.surfaceVariant
    }
    val fg = when {
        !enabled -> scheme.onSurfaceVariant
        style == EtchedPillStyle.PRIMARY -> scheme.onPrimary
        style == EtchedPillStyle.TONAL -> scheme.onPrimaryContainer
        style == EtchedPillStyle.DESTRUCTIVE -> scheme.onErrorContainer
        else -> scheme.onSurface
    }
    val heightMod = if (inRow) {
        Modifier
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .fillMaxHeight()
    } else {
        Modifier.defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
    }

    Box(
        modifier = modifier
            .then(heightMod)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(CircleShape)
            .background(bg)
            .then(
                if (enabled) {
                    Modifier.etchedClickable(CircleShape, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(
                horizontal = EtchedUiTokens.ControlPaddingHorizontal,
                vertical = EtchedUiTokens.ControlPaddingVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalInControlRow provides false) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlIconTextGap),
            ) {
                if (leadingIcon != null) {
                    SolarIcon(
                        icon = leadingIcon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
