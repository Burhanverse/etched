// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import dev.chrisbanes.haze.HazeState

/** True inside [EtchedControlRow] so sibling controls share one tier and grow safely under large font. */
internal val LocalInControlRow = compositionLocalOf { false }

/** Active role-based control tier inherited by controls inside an [EtchedControlRow]. */
val LocalControlTier = compositionLocalOf { ControlTier.LARGE }

/**
 * Places a visual control centered inside a minimum [EtchedUiTokens.TouchTargetSize] (48dp)
 * interactive hit box without stretching the visual surface vertically, while still passing
 * horizontal width constraints through so `fillMaxWidth()` and `weight(1f)` work on pills.
 */
@Composable
internal fun TouchTargetLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val minTouchPx = with(LocalDensity.current) { EtchedUiTokens.TouchTargetSize.roundToPx() }
    val measurePolicy = object : MeasurePolicy {
        override fun MeasureScope.measure(
            measurables: List<Measurable>,
            constraints: Constraints,
        ): MeasureResult {
            val child = measurables.firstOrNull()?.measure(constraints.copy(minHeight = 0))
                ?: return layout(minTouchPx, minTouchPx) {}
            val width = maxOf(child.width, minTouchPx, constraints.minWidth)
                .coerceAtMost(constraints.maxWidth)
            val height = maxOf(child.height, minTouchPx, constraints.minHeight)
                .coerceAtMost(constraints.maxHeight)
            return layout(width, height) {
                child.placeRelative((width - child.width) / 2, (height - child.height) / 2)
            }
        }

        override fun IntrinsicMeasureScope.minIntrinsicWidth(
            measurables: List<IntrinsicMeasurable>,
            height: Int,
        ): Int = maxOf(minTouchPx, measurables.firstOrNull()?.minIntrinsicWidth(height) ?: 0)

        override fun IntrinsicMeasureScope.maxIntrinsicWidth(
            measurables: List<IntrinsicMeasurable>,
            height: Int,
        ): Int = maxOf(minTouchPx, measurables.firstOrNull()?.maxIntrinsicWidth(height) ?: 0)

        override fun IntrinsicMeasureScope.minIntrinsicHeight(
            measurables: List<IntrinsicMeasurable>,
            width: Int,
        ): Int = maxOf(minTouchPx, measurables.firstOrNull()?.minIntrinsicHeight(width) ?: 0)

        override fun IntrinsicMeasureScope.maxIntrinsicHeight(
            measurables: List<IntrinsicMeasurable>,
            width: Int,
        ): Int = maxOf(minTouchPx, measurables.firstOrNull()?.maxIntrinsicHeight(width) ?: 0)
    }
    Layout(content = content, modifier = modifier, measurePolicy = measurePolicy)
}

/**
 * Finite control row whose children share [tier] and [EtchedUiTokens.ControlGap].
 * Never wrap lazy/subcomposed containers inside this row.
 */
@Composable
fun EtchedControlRow(
    modifier: Modifier = Modifier,
    tier: ControlTier = LocalControlTier.current,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(
        LocalInControlRow provides true,
        LocalControlTier provides tier,
    ) {
        Row(
            modifier = modifier.height(IntrinsicSize.Min),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
            content = content,
        )
    }
}

/**
 * Shared circular icon button sized by [tier] (`48/24`, `40/20`, or `32/18`) with a guaranteed
 * 48dp touch target via invisible padding.
 */
@Composable
fun EtchedRoundButton(
    icon: SolarIcons,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tier: ControlTier = LocalControlTier.current,
    enabled: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    showBadgeDot: Boolean = false,
    badgeColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedTint = contentColor ?: if (enabled) scheme.onSurface else scheme.onSurfaceVariant
    val bgMod = if (containerColor != null) {
        Modifier.background(containerColor, CircleShape)
    } else {
        Modifier
    }
    val hitMod = if (onLongClick != null) {
        Modifier.etchedCombinedHitTarget(
            interactionSource = interactionSource,
            enabled = enabled,
            onClickLabel = contentDescription,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.etchedHitTarget(
            interactionSource = interactionSource,
            enabled = enabled,
            onClickLabel = contentDescription,
            onClick = onClick,
        )
    }
    TouchTargetLayout(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .then(hitMod),
    ) {
        Box(
            modifier = Modifier
                .size(tier.height)
                .etchedPressScale(interactionSource, enabled)
                .clip(CircleShape)
                .then(bgMod)
                .etchedRipple(interactionSource, enabled),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalInControlRow provides false) {
                SolarIcon(
                    icon = icon,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(tier.iconSize),
                )
                if (showBadgeDot) {
                    val dotPad = if (tier == ControlTier.SMALL) 6.dp else 10.dp
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = dotPad, end = dotPad)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeColor ?: scheme.tertiary),
                    )
                }
            }
        }
    }
}

/**
 * Shared frosted-glass or tonal pill chip sized by [tier] (`48/24`, `40/20`, or `32/18`) with a
 * guaranteed 48dp touch target via invisible padding.
 */
@Composable
fun EtchedGlassChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tier: ControlTier = LocalControlTier.current,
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
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedFg = contentColor ?: scheme.onSurface
    val semanticsMod = if (selected != null) {
        Modifier.semantics { this.selected = selected }
    } else {
        Modifier
    }
    val hitMod = if (onLongClick != null) {
        Modifier.etchedCombinedHitTarget(
            interactionSource = interactionSource,
            onClickLabel = onClickLabel,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.etchedHitTarget(
            interactionSource = interactionSource,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
    }

    val chipContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalInControlRow provides false) {
            Row(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = EtchedUiTokens.TouchTargetSize,
                        minHeight = tier.height,
                    )
                    .padding(
                        horizontal = tier.horizontalPadding,
                        vertical = tier.verticalPadding,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tier.iconTextGap, Alignment.CenterHorizontally),
            ) {
                if (leadingContent != null) {
                    leadingContent()
                } else if (leadingIcon != null) {
                    SolarIcon(
                        icon = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint ?: resolvedFg,
                        modifier = Modifier.size(tier.iconSize),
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

    TouchTargetLayout(
        modifier = modifier
            .then(semanticsMod)
            .then(hitMod),
    ) {
        if (containerColor != null) {
            Box(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = EtchedUiTokens.TouchTargetSize,
                        minHeight = tier.height,
                    )
                    .etchedPressScale(interactionSource)
                    .clip(CircleShape)
                    .background(containerColor)
                    .etchedRipple(interactionSource),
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
                innerModifier = Modifier
                    .clip(CircleShape)
                    .etchedRipple(interactionSource),
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = EtchedUiTokens.TouchTargetSize,
                        minHeight = tier.height,
                    )
                    .etchedPressScale(interactionSource),
            ) {
                chipContent()
            }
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
 * Shared action pill button sized by [tier] (`48/24`, `40/20`, or `32/18`) with a guaranteed
 * 48dp touch target via invisible padding.
 */
@Composable
fun EtchedActionPill(
    label: String,
    modifier: Modifier = Modifier,
    tier: ControlTier = LocalControlTier.current,
    style: EtchedPillStyle = EtchedPillStyle.PRIMARY,
    enabled: Boolean = true,
    leadingIcon: SolarIcons? = null,
    onClickLabel: String? = label,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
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

    val interactionSource = remember { MutableInteractionSource() }
    TouchTargetLayout(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .then(
                if (enabled) {
                    Modifier.etchedHitTarget(
                        interactionSource = interactionSource,
                        onClickLabel = onClickLabel,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(
                    minWidth = EtchedUiTokens.TouchTargetSize,
                    minHeight = tier.height,
                )
                .etchedPressScale(interactionSource, enabled)
                .clip(CircleShape)
                .background(bg)
                .etchedRipple(interactionSource, enabled)
                .padding(
                    horizontal = tier.horizontalPadding,
                    vertical = tier.verticalPadding,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalInControlRow provides false) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tier.iconTextGap),
                ) {
                    if (leadingIcon != null) {
                        SolarIcon(
                            icon = leadingIcon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(tier.iconSize),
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
}
