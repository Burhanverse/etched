// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BottomBarStyle
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.ThemeMode
import com.etched.browser.browser.ToolbarPosition
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled

/**
 * Shared Settings design components derived from Material You theme roles:
 * - Zero outlines or borders; frosted glass with solid fallback via [GlassSurface].
 * - RadioGroup / Switch semantics, >= 48dp touch targets, RTL-safe, reduced-motion aware.
 */

/** Small accent label placed directly above a grouped settings card. */
@Composable
internal fun SettingsCategoryLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
    )
}

/** Rounded grouped card with frosted glass / solid fallback and zero outline. */
@Composable
internal fun SettingsGroupedCard(
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(EtchedUiTokens.CardCornerRadius)
    GlassSurface(
        hazeState = null,
        glassEnabled = glassEnabled,
        shape = shape,
        elevated = highlighted,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(EtchedUiTokens.CardInnerInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/** Navigation or action row inside a [SettingsGroupedCard]. Destructive rows render in error color. */
@Composable
internal fun SettingsGroupRow(
    title: String,
    summary: String? = null,
    icon: SolarIcons? = null,
    showChevron: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val titleColor = when {
        destructive -> scheme.error
        else -> scheme.onSurface
    }
    val iconTint = when {
        destructive -> scheme.error
        else -> scheme.onSurfaceVariant
    }
    val rowShape = RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(rowShape)
            .then(
                if (onClick != null && enabled) {
                    Modifier.etchedClickable(rowShape, onClickLabel = title, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            SolarIcon(
                icon = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showChevron) {
            SolarIcon(
                icon = SolarIcons.CHEVRON_RIGHT,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )
        }
    }
}

/** Switch row inside a [SettingsGroupedCard] with accessible Switch role and 48dp+ target. */
@Composable
internal fun SettingsGroupSwitchRow(
    title: String,
    summary: String? = null,
    icon: SolarIcons? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(rowShape)
            .etchedClickable(
                shape = rowShape,
                enabled = enabled,
                onClickLabel = title,
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            SolarIcon(
                icon = icon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimaryContainer,
                checkedTrackColor = scheme.primaryContainer,
                uncheckedThumbColor = scheme.onSurfaceVariant,
                uncheckedTrackColor = scheme.surfaceContainerHighest,
                uncheckedBorderColor = Color.Transparent,
                checkedBorderColor = Color.Transparent,
            ),
        )
    }
}

/**
 * Expanding pill switcher for 2–4 short text options:
 * - Selected pill grows smoothly with accent fill and a leading dot.
 * - Optional helper text below describes the current choice inside a stable-height slot.
 * - Full `selectableGroup` + `Role.RadioButton` accessibility semantics.
 */
@Composable
internal fun <T> SettingsExpandingPill(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    helperText: String? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val animationsEnabled = rememberAnimationsEnabled()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        EtchedControlRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val weight by animateFloatAsState(
                    targetValue = if (isSelected) 1.55f else 1f,
                    animationSpec = if (animationsEnabled) {
                        spring(stiffness = Spring.StiffnessMediumLow)
                    } else {
                        tween(0)
                    },
                    label = "pillWeight",
                )
                val bg by animateColorAsState(
                    targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                    animationSpec = tween(if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0),
                    label = "pillBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0),
                    label = "pillFg",
                )
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(value) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.SmallControlHeight)
                            .clip(CircleShape)
                            .background(bg)
                            .padding(
                                horizontal = EtchedUiTokens.SmallPaddingHorizontal,
                                vertical = EtchedUiTokens.SmallPaddingVertical,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(fg),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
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
        if (helperText != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 20.dp)
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal data class PreviewTileOption<T>(
    val value: T,
    val label: String,
    val preview: @Composable (isSelected: Boolean, contentColor: Color) -> Unit,
)

/**
 * Visual preview tile selector (1 row of 2–3 tiles, or 2x2 when [columns] = 2 with 4 options).
 * Selected tile uses accent container fill with zero outline.
 */
@Composable
internal fun <T> SettingsPreviewTiles(
    options: List<PreviewTileOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    columns: Int = options.size.coerceIn(1, 3),
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val animationsEnabled = rememberAnimationsEnabled()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.chunked(columns.coerceAtLeast(1)).forEach { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                ) {
                    rowItems.forEach { opt ->
                        val isSelected = opt.value == selected
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                            animationSpec = tween(if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0),
                            label = "previewTileBg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            animationSpec = tween(if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0),
                            label = "previewTileFg",
                        )
                        val tileShape = RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minHeight = 82.dp)
                                .clip(tileShape)
                                .background(bg)
                                .selectable(
                                    selected = isSelected,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(opt.value) },
                                )
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        ) {
                            opt.preview(isSelected, fg)
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    repeat((columns - rowItems.size).coerceAtLeast(0)) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Mini phone graphic for ThemeMode (System = split light/dark, Light, Dark, Black). */
@Composable
internal fun ThemePreviewGraphic(mode: ThemeMode) {
    val scheme = MaterialTheme.colorScheme
    val lightBg = if (scheme.surface.luminance() > 0.5f) scheme.surface else scheme.onSurface
    val darkBg = if (scheme.surface.luminance() > 0.5f) scheme.onSurface else scheme.surface
    val cardTint = scheme.outlineVariant
    val blackBg = scheme.scrim
    Canvas(
        modifier = Modifier
            .size(width = 40.dp, height = 56.dp)
            .clip(RoundedCornerShape(10.dp)),
    ) {
        when (mode) {
            ThemeMode.LIGHT -> drawRoundRect(color = lightBg, cornerRadius = CornerRadius(10.dp.toPx()))
            ThemeMode.DARK -> drawRoundRect(color = darkBg, cornerRadius = CornerRadius(10.dp.toPx()))
            ThemeMode.BLACK -> drawRoundRect(color = blackBg, cornerRadius = CornerRadius(10.dp.toPx()))
            ThemeMode.SYSTEM -> {
                drawRoundRect(color = lightBg, cornerRadius = CornerRadius(10.dp.toPx()))
                val path = Path().apply {
                    moveTo(size.width * 0.72f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(size.width * 0.28f, size.height)
                    close()
                }
                drawPath(path, color = darkBg)
            }
        }
        val pad = size.width * 0.16f
        val innerW = size.width - pad * 2f
        drawRoundRect(
            color = cardTint.copy(alpha = 0.7f),
            topLeft = Offset(pad, size.height * 0.14f),
            size = Size(innerW * 0.45f, size.height * 0.08f),
            cornerRadius = CornerRadius(4f, 4f),
        )
        drawRoundRect(
            color = cardTint.copy(alpha = 0.6f),
            topLeft = Offset(pad, size.height * 0.30f),
            size = Size(innerW, size.height * 0.24f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        drawRoundRect(
            color = cardTint.copy(alpha = 0.6f),
            topLeft = Offset(pad, size.height * 0.62f),
            size = Size(innerW, size.height * 0.24f),
            cornerRadius = CornerRadius(6f, 6f),
        )
    }
}

/** Dots grid graphic for Homepage Shortcut Rows (1, 2, or 3 rows of 3 dots). */
@Composable
internal fun ShortcutRowsPreviewGraphic(rows: Int, color: Color) {
    Column(
        modifier = Modifier.height(EtchedUiTokens.PreviewGraphicHeight),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(rows.coerceIn(1, 3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}

/** Dots + bars graphic for Homepage Section Order. */
@Composable
internal fun SectionOrderPreviewGraphic(shortcutsFirst: Boolean, color: Color) {
    val dots: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
    }
    val bars: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.65f)),
                )
            }
        }
    }
    Column(
        modifier = Modifier.height(EtchedUiTokens.PreviewGraphicHeight),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (shortcutsFirst) {
            dots()
            bars()
        } else {
            bars()
            dots()
        }
    }
}

/** Mini card layout graphic for Tab Switcher Style (2x2 preview tiles). */
@Composable
internal fun TabSwitcherPreviewGraphic(mode: TabLayoutMode, color: Color) {
    Box(
        modifier = Modifier.size(width = 48.dp, height = 34.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (mode) {
            TabLayoutMode.COVER_FLOW -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(width = 10.dp, height = 22.dp).clip(RoundedCornerShape(3.dp)).background(color.copy(alpha = 0.45f)))
                    Box(Modifier.size(width = 18.dp, height = 30.dp).clip(RoundedCornerShape(5.dp)).background(color))
                    Box(Modifier.size(width = 10.dp, height = 22.dp).clip(RoundedCornerShape(3.dp)).background(color.copy(alpha = 0.45f)))
                }
            }
            TabLayoutMode.GRID -> {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(2) {
                                Box(Modifier.size(width = 18.dp, height = 14.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.8f)))
                            }
                        }
                    }
                }
            }
            TabLayoutMode.LIST -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(3) {
                        Box(Modifier.size(width = 42.dp, height = 7.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.8f)))
                    }
                }
            }
            TabLayoutMode.STACK -> {
                Box(modifier = Modifier.size(width = 36.dp, height = 32.dp)) {
                    Box(Modifier.align(Alignment.TopCenter).size(width = 28.dp, height = 14.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.4f)))
                    Box(Modifier.align(Alignment.Center).size(width = 32.dp, height = 16.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.65f)))
                    Box(Modifier.align(Alignment.BottomCenter).size(width = 36.dp, height = 18.dp).clip(RoundedCornerShape(5.dp)).background(color))
                }
            }
        }
    }
}

/** Mini phone graphic for Toolbar Position (Bottom vs Top). */
@Composable
internal fun ToolbarPositionPreviewGraphic(pos: ToolbarPosition, color: Color) {
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 46.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .align(if (pos == ToolbarPosition.TOP) Alignment.TopCenter else Alignment.BottomCenter)
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/** Mini bottom-edge graphic for Bottom Bar Style (Auto / Floating / Docked). */
@Composable
internal fun BottomBarStylePreviewGraphic(style: BottomBarStyle, color: Color) {
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f)),
    ) {
        when (style) {
            BottomBarStyle.FLOATING -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp, start = 6.dp, end = 6.dp)
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
            BottomBarStyle.DOCKED -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(10.dp)
                        .background(color),
                )
            }
            BottomBarStyle.AUTO -> {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp, start = 4.dp, end = 4.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(color))
                    Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(2.dp)).background(color.copy(alpha = 0.6f)))
                }
            }
        }
    }
}
