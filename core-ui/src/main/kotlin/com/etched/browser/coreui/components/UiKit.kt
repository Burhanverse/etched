// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import dev.chrisbanes.haze.HazeState

enum class SegmentPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM,
}

fun segmentShape(position: SegmentPosition): RoundedCornerShape = when (position) {
    SegmentPosition.SINGLE -> RoundedCornerShape(EtchedUiTokens.CardCornerRadius)
    SegmentPosition.TOP -> RoundedCornerShape(
        topStart = EtchedUiTokens.CardCornerRadius,
        topEnd = EtchedUiTokens.CardCornerRadius,
        bottomStart = EtchedUiTokens.SegmentedInnerCornerRadius,
        bottomEnd = EtchedUiTokens.SegmentedInnerCornerRadius,
    )
    SegmentPosition.MIDDLE -> RoundedCornerShape(EtchedUiTokens.SegmentedInnerCornerRadius)
    SegmentPosition.BOTTOM -> RoundedCornerShape(
        topStart = EtchedUiTokens.SegmentedInnerCornerRadius,
        topEnd = EtchedUiTokens.SegmentedInnerCornerRadius,
        bottomStart = EtchedUiTokens.CardCornerRadius,
        bottomEnd = EtchedUiTokens.CardCornerRadius,
    )
}

fun segmentPositionFor(index: Int, count: Int): SegmentPosition = when {
    count <= 1 -> SegmentPosition.SINGLE
    index == 0 -> SegmentPosition.TOP
    index == count - 1 -> SegmentPosition.BOTTOM
    else -> SegmentPosition.MIDDLE
}

enum class EtchedBadgeRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    NEUTRAL,
    DANGER,
}

/**
 * Bounded rounded press-spring + accent-tinted ripple so touch feedback never looks
 * square, crude, or unclipped.
 */
fun Modifier.etchedClickable(
    shape: Shape,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animationsEnabled = rememberAnimationsEnabled()
    val pressSpec = EtchedMotion.specOrSnap<Float>(
        animationsEnabled = animationsEnabled,
        dampingRatio = EtchedMotion.DampingTilePress,
        stiffness = EtchedMotion.StiffnessTilePress,
    )
    val scaleState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressScale else 1f,
        animationSpec = pressSpec,
        label = "etchedPressScale",
    )
    val alphaState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressAlpha else 1f,
        animationSpec = pressSpec,
        label = "etchedPressAlpha",
    )
    val rippleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
            alpha = alphaState.value
        }
        .clip(shape)
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = rippleColor),
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.etchedCombinedClickable(
    shape: Shape,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animationsEnabled = rememberAnimationsEnabled()
    val pressSpec = EtchedMotion.specOrSnap<Float>(
        animationsEnabled = animationsEnabled,
        dampingRatio = EtchedMotion.DampingTilePress,
        stiffness = EtchedMotion.StiffnessTilePress,
    )
    val scaleState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressScale else 1f,
        animationSpec = pressSpec,
        label = "etchedCombinedPressScale",
    )
    val alphaState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressAlpha else 1f,
        animationSpec = pressSpec,
        label = "etchedCombinedPressAlpha",
    )
    val rippleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
            alpha = alphaState.value
        }
        .clip(shape)
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = rippleColor),
            enabled = enabled,
            onClickLabel = onClickLabel,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/**
 * Press-scale modifier driven by a shared [interactionSource] so touch feedback stays synced
 * with an outer 48dp invisible hit target while scaling only the visual surface.
 * Values are read inside [graphicsLayer] so press frames avoid recomposition and offscreen layers.
 */
fun Modifier.etchedPressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val animationsEnabled = rememberAnimationsEnabled()
    val pressSpec = EtchedMotion.specOrSnap<Float>(
        animationsEnabled = animationsEnabled,
        dampingRatio = EtchedMotion.DampingTilePress,
        stiffness = EtchedMotion.StiffnessTilePress,
    )
    val scaleState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressScale else 1f,
        animationSpec = pressSpec,
        label = "etchedPressScale",
    )
    val alphaState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) EtchedMotion.TilePressAlpha else 1f,
        animationSpec = pressSpec,
        label = "etchedPressAlpha",
    )
    this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
        alpha = alphaState.value
    }
}

/**
 * Bounded accent-tinted ripple driven by [interactionSource], intended to sit directly on the
 * visual surface (after its background/glass tint and before its content padding).
 */
fun Modifier.etchedRipple(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this
    val rippleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    this.indication(
        interactionSource = interactionSource,
        indication = ripple(bounded = true, color = rippleColor),
    )
}

/** Invisible hit-target click handler paired with [etchedPressScale] and [etchedRipple]. */
fun Modifier.etchedHitTarget(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = this.clickable(
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    onClickLabel = onClickLabel,
    role = role,
    onClick = onClick,
)

/** Invisible combined hit-target handler paired with [etchedPressScale] and [etchedRipple]. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.etchedCombinedHitTarget(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = this.combinedClickable(
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    onClickLabel = onClickLabel,
    onLongClickLabel = onLongClickLabel,
    onLongClick = onLongClick,
    onClick = onClick,
)

@Composable
fun GlassIconButton(
    icon: SolarIcons,
    contentDescription: String?,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    enabled: Boolean = true,
    tint: Color? = null,
    tintOverride: Color? = null,
    modifier: Modifier = Modifier,
    tier: ControlTier = LocalControlTier.current,
    size: androidx.compose.ui.unit.Dp = tier.height,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    TouchTargetLayout(
        modifier = modifier.etchedHitTarget(
            interactionSource = interactionSource,
            enabled = enabled,
            onClickLabel = contentDescription,
            onClick = onClick,
        ),
    ) {
        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            shape = CircleShape,
            tintOverride = tintOverride,
            elevated = false,
            innerModifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .etchedRipple(interactionSource, enabled),
            modifier = Modifier
                .size(size)
                .etchedPressScale(interactionSource, enabled),
        ) {
            CompositionLocalProvider(LocalInControlRow provides false) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val resolvedTint = tint ?: if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    }
                    SolarIcon(
                        icon = icon,
                        contentDescription = contentDescription,
                        tint = resolvedTint,
                        modifier = Modifier.size(tier.iconSize),
                    )
                }
            }
        }
    }
}

@Composable
fun EtchedHeaderBar(
    title: String,
    hazeState: HazeState? = null,
    glassEnabled: Boolean = true,
    tier: ControlTier = ControlTier.MEDIUM,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val startPad = if (onBack != null) (EtchedUiTokens.ScreenMargin - tier.touchInset).coerceAtLeast(0.dp) else EtchedUiTokens.ScreenMargin
    val endPad = if (onClose != null) (EtchedUiTokens.ScreenMargin - tier.touchInset).coerceAtLeast(0.dp) else EtchedUiTokens.ScreenMargin
    EtchedControlRow(
        tier = tier,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPad, end = endPad, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy((EtchedUiTokens.ControlGap - tier.touchInset).coerceAtLeast(0.dp)),
    ) {
        if (onBack != null) {
            GlassIconButton(
                icon = SolarIcons.BACK,
                contentDescription = "Back",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tier = tier,
                onClick = onBack,
            )
        }
        Text(
            text = title,
            style = if (onBack == null) {
                MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            },
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClose != null) {
            GlassIconButton(
                icon = SolarIcons.CLOSE,
                contentDescription = "Close",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tier = tier,
                onClick = onClose,
            )
        }
    }
}

@Composable
fun EtchedSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
fun EtchedFrostedSection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = EtchedUiTokens.ScreenMargin, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
fun EtchedFrostedCard(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    position: SegmentPosition = SegmentPosition.SINGLE,
    preBlurredBackdrop: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = segmentShape(position)
    val clickMod = if (onClick != null) {
        Modifier.etchedClickable(shape = shape, onClick = onClick)
    } else {
        Modifier
    }
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        preBlurredBackdrop = preBlurredBackdrop,
        elevated = true,
        innerModifier = clickMod,
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
fun EtchedBadge(icon: SolarIcons, role: EtchedBadgeRole, contentDescription: String?) {
    val container: Color
    val iconTint: Color
    when (role) {
        EtchedBadgeRole.TERTIARY -> {
            container = MaterialTheme.colorScheme.tertiaryContainer
            iconTint = MaterialTheme.colorScheme.onTertiaryContainer
        }
        EtchedBadgeRole.DANGER -> {
            container = MaterialTheme.colorScheme.errorContainer
            iconTint = MaterialTheme.colorScheme.onErrorContainer
        }
        EtchedBadgeRole.PRIMARY,
        EtchedBadgeRole.SECONDARY,
        EtchedBadgeRole.NEUTRAL,
        -> {
            container = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
            iconTint = MaterialTheme.colorScheme.primary
        }
    }
    Box(
        modifier = Modifier
            .size(EtchedUiTokens.PillInnerBadgeSize)
            .clip(RoundedCornerShape(12.dp))
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(EtchedUiTokens.FaviconBadgeSize),
        )
    }
}

@Composable
fun EtchedNavRow(
    icon: SolarIcons?,
    role: EtchedBadgeRole = EtchedBadgeRole.PRIMARY,
    title: String,
    value: String? = null,
    hazeState: HazeState? = null,
    glassEnabled: Boolean = true,
    position: SegmentPosition = SegmentPosition.SINGLE,
    onClick: () -> Unit,
) {
    EtchedFrostedCard(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        position = position,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EtchedUiTokens.CapsuleHeight)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                EtchedBadge(icon, role, title)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!value.isNullOrEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            SolarIcon(
                icon = SolarIcons.CHEVRON_RIGHT,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )
        }
    }
}

@Composable
fun EtchedToggleRow(
    icon: SolarIcons?,
    role: EtchedBadgeRole = EtchedBadgeRole.PRIMARY,
    title: String,
    checked: Boolean,
    hazeState: HazeState? = null,
    glassEnabled: Boolean = true,
    position: SegmentPosition = SegmentPosition.SINGLE,
    onCheckedChange: (Boolean) -> Unit,
) {
    EtchedFrostedCard(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        position = position,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EtchedUiTokens.CapsuleHeight)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (icon != null) {
                    EtchedBadge(icon, role, title)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            EtchedSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@Composable
fun EtchedChoiceRow(
    label: String,
    selected: Boolean,
    hazeState: HazeState? = null,
    glassEnabled: Boolean = true,
    position: SegmentPosition = SegmentPosition.SINGLE,
    onClick: () -> Unit,
) {
    EtchedFrostedCard(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        position = position,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EtchedUiTokens.CapsuleHeight)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        SolarIcons.CHECK,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                }
            }
        }
    }
}
