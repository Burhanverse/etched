// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedChoiceSheet
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val LocalEtchedPageHazeState = compositionLocalOf<HazeState?> { null }

enum class EtchedChipTone {
    NEUTRAL,
    PRIMARY,
    POSITIVE,
    ERROR,
}

@Composable
fun EtchedPage(
    title: String,
    glassEnabled: Boolean,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    showHeader: Boolean = true,
    scrollEnabled: Boolean = true,
    horizontalContentPadding: Dp = EtchedUiTokens.ScreenMargin,
    applyImePadding: Boolean = false,
    maxContentWidth: Dp = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth,
    applyHorizontalCutout: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    hazeState: HazeState = rememberHazeState(),
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    EtchedAmbientBackdrop(hazeState = hazeState) {
        CompositionLocalProvider(LocalEtchedPageHazeState provides hazeState) {
            val baseMod = if (scrollEnabled) {
                Modifier.fillMaxSize().verticalScroll(scrollState)
            } else {
                Modifier.fillMaxSize()
            }
            val bottomInsetMod = if (applyImePadding) {
                Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            } else {
                Modifier.navigationBarsPadding()
            }
            val cutoutMod = if (applyHorizontalCutout) {
                Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            } else {
                Modifier
            }
            Box(
                modifier = baseMod
                    .statusBarsPadding()
                    .then(cutoutMod)
                    .padding(top = 12.dp)
                    .then(bottomInsetMod)
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                val widthMod = if (maxContentWidth != Dp.Unspecified) {
                    Modifier.fillMaxWidth().widthIn(max = maxContentWidth)
                } else {
                    Modifier.fillMaxWidth()
                }
                Column(
                    modifier = widthMod,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (showHeader) {
                        val tier = ControlTier.MEDIUM
                        val startPad = if (onBack != null) {
                            (EtchedUiTokens.ScreenMargin - tier.touchInset).coerceAtLeast(0.dp)
                        } else {
                            EtchedUiTokens.ScreenMargin
                        }
                        val endPad = if (trailingAction != null || (onClose != null && onBack == null)) {
                            (EtchedUiTokens.ScreenMargin - tier.touchInset).coerceAtLeast(0.dp)
                        } else {
                            EtchedUiTokens.ScreenMargin
                        }
                        Box(modifier = Modifier.padding(start = startPad, end = endPad)) {
                            EtchedHeader(
                                title = title,
                                glassEnabled = glassEnabled,
                                hazeState = hazeState,
                                onBack = onBack,
                                onClose = onClose,
                                trailingAction = trailingAction,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalContentPadding),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
fun EtchedHeader(
    title: String,
    glassEnabled: Boolean,
    hazeState: HazeState? = LocalEtchedPageHazeState.current,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tier = ControlTier.MEDIUM
    EtchedControlRow(
        tier = tier,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap - tier.touchInset),
    ) {
        if (onBack != null) {
            GlassIconButton(
                icon = SolarIcons.LINEAR_BACK,
                contentDescription = "Back",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tier = tier,
                onClick = onBack,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingAction != null) {
            trailingAction()
        } else if (onClose != null && onBack == null) {
            GlassIconButton(
                icon = SolarIcons.OUTLINE_CLOSE,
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
fun EtchedCard(
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    verticalPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hazeState = LocalEtchedPageHazeState.current
    val shape = RoundedCornerShape(24.dp)
    val clickMod = if (onClick != null) {
        Modifier.etchedClickable(shape = shape, onClickLabel = onClickLabel, onClick = onClick)
    } else {
        Modifier
    }

    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        blurRadius = 36.dp,
        elevated = true,
        tintOverride = if (highlighted) scheme.primaryContainer.copy(alpha = 0.65f) else null,
        innerModifier = clickMod,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = verticalPadding),
            content = content,
        )
    }
}

@Composable
fun EtchedSection(
    title: String? = null,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    EtchedCard(
        glassEnabled = glassEnabled,
        modifier = modifier.semantics { isTraversalGroup = true },
        highlighted = highlighted,
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

@Composable
fun EtchedStatusChip(
    text: String,
    tone: EtchedChipTone = EtchedChipTone.NEUTRAL,
    modifier: Modifier = Modifier,
    horizontalPaddingDp: Int = 10,
    verticalPaddingDp: Int = 4,
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        EtchedChipTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        EtchedChipTone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        EtchedChipTone.POSITIVE -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        EtchedChipTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = horizontalPaddingDp.dp, vertical = verticalPaddingDp.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
        )
    }
}

@Composable
fun EtchedRow(
    icon: SolarIcons? = null,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    valueText: String? = null,
    statusChip: Pair<String, EtchedChipTone>? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    titleMaxLines: Int = 1,
    summaryMaxLines: Int = 2,
    role: Role? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val clickMod = if (onClick != null) {
        Modifier.etchedClickable(
            shape = RoundedCornerShape(16.dp),
            enabled = enabled,
            onClickLabel = onClickLabel ?: listOfNotNull(title, summary).joinToString(", "),
            role = role ?: Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = EtchedUiTokens.CapsuleHeight)
            .alpha(if (enabled) 1f else 0.56f)
            .then(clickMod)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            SolarIcon(
                icon = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = summaryMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (statusChip != null) {
            Spacer(Modifier.width(8.dp))
            EtchedStatusChip(text = statusChip.first, tone = statusChip.second)
        }
        if (!valueText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        } else if (showChevron) {
            Spacer(Modifier.width(8.dp))
            SolarIcon(
                icon = SolarIcons.CHEVRON_RIGHT,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )
        }
    }
}

@Composable
fun EtchedSwitchRow(
    icon: SolarIcons,
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean = true,
    titleMaxLines: Int = 1,
    summaryMaxLines: Int = 2,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = EtchedUiTokens.CapsuleHeight)
            .alpha(if (enabled) 1f else 0.56f)
            .etchedClickable(
                shape = RoundedCornerShape(16.dp),
                enabled = enabled,
                onClickLabel = title,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            )
            .semantics(mergeDescendants = true) {
                stateDescription = if (!enabled) "Disabled" else if (checked) "On" else "Off"
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = summaryMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = scheme.outline,
                uncheckedTrackColor = scheme.surfaceContainerHighest,
                uncheckedBorderColor = Color.Transparent,
                disabledCheckedThumbColor = scheme.onPrimary.copy(alpha = 0.6f),
                disabledCheckedTrackColor = scheme.primary.copy(alpha = 0.4f),
                disabledCheckedBorderColor = Color.Transparent,
                disabledUncheckedThumbColor = scheme.outline.copy(alpha = 0.6f),
                disabledUncheckedTrackColor = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                disabledUncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun EtchedEmptyState(
    icon: SolarIcons,
    title: String,
    message: String,
    glassEnabled: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedCard(glassEnabled = glassEnabled) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.ControlHeight)
                    .clip(CircleShape)
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = icon,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(12.dp))
                EtchedActionPill(
                    label = actionLabel,
                    tier = ControlTier.SMALL,
                    style = EtchedPillStyle.TONAL,
                    onClick = onAction,
                )
            }
        }
    }
}

@Composable
fun EtchedFooterNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun <T> EtchedSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val animationsEnabled = rememberAnimationsEnabled()
    val duration = if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0
    val containerShape = RoundedCornerShape(20.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.52f)
            .clip(containerShape)
            .selectableGroup()
            // No tonal track fill: the selected chip alone carries the surface,
            // so no track outline/edge shows against glass sheets.
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val chipBg by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest.copy(alpha = 0f),
                animationSpec = tween(duration),
                label = "etchedSegBg",
            )
            val chipFg by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                animationSpec = tween(duration),
                label = "etchedSegFg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = EtchedUiTokens.ControlHeight)
                    .semantics {
                        this.selected = isSelected
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    }
                    .etchedClickable(
                        shape = RoundedCornerShape(16.dp),
                        enabled = enabled,
                        onClickLabel = label,
                        role = Role.RadioButton,
                        onClick = { onSelect(value) },
                    )
                    .background(chipBg)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = chipFg,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun <T> EtchedPickerSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    @Suppress("UNUSED_PARAMETER") glassEnabled: Boolean,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    EtchedChoiceSheet(
        title = title,
        options = options,
        selectedIds = setOf(selected),
        multiSelect = false,
        onConfirm = { picked -> picked.firstOrNull()?.let(onSelect) },
        onDismiss = onDismiss,
    )
}

@Composable
fun EtchedTonalField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: SolarIcons? = null,
    isPassword: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            SolarIcon(
                icon = leadingIcon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
            )
            Spacer(Modifier.width(10.dp))
        }
        val textState = rememberSyncedTextFieldState(value = value, onValueChange = onValueChange)
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val decorator = @Composable { innerTextField: @Composable () -> Unit ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (textState.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            }
            if (isPassword) {
                BasicSecureTextField(
                    state = textState,
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorator = { inner -> decorator(inner) },
                )
            } else {
                BasicTextField(
                    state = textState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorator = { inner -> decorator(inner) },
                )
            }
        }
        if (textState.text.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Clear input") {
                        textState.clearText()
                        onValueChange("")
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
}

internal object SyncedTextFieldPolicy {
    fun shouldApplyExternalValue(
        incomingValue: String,
        lastEmittedValue: String,
        currentStateText: String,
    ): Boolean = incomingValue != lastEmittedValue && currentStateText != incomingValue
}

@Composable
internal fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(initialText = value)
    var lastEmittedValue by remember { mutableStateOf(value) }
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (
            SyncedTextFieldPolicy.shouldApplyExternalValue(
                incomingValue = value,
                lastEmittedValue = lastEmittedValue,
                currentStateText = state.text.toString(),
            )
        ) {
            lastEmittedValue = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                lastEmittedValue = text
                if (text != latestValue) {
                    latestOnValueChange(text)
                }
            }
    }
    return state
}
