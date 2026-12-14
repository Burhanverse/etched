// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val LocalSettingsHazeState = compositionLocalOf<HazeState?> { null }

@Composable
fun SettingsPageScaffold(
    title: String,
    glassEnabled: Boolean,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    scrollState: ScrollState = rememberScrollState(),
    hazeState: HazeState = rememberHazeState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    EtchedAmbientBackdrop(hazeState = hazeState) {
        CompositionLocalProvider(LocalSettingsHazeState provides hazeState) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        GlassSurface(
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            shape = CircleShape,
                            blurRadius = 36.dp,
                            elevated = true,
                            innerModifier = Modifier.etchedClickable(CircleShape, onClickLabel = "Back", onClick = onBack),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SolarIcon(
                                    icon = SolarIcons.LINEAR_BACK,
                                    contentDescription = "Back",
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (onClose != null && onBack == null) {
                        Spacer(Modifier.width(12.dp))
                        GlassSurface(
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            shape = CircleShape,
                            blurRadius = 36.dp,
                            elevated = true,
                            innerModifier = Modifier.etchedClickable(CircleShape, onClickLabel = "Close", onClick = onClose),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_CLOSE,
                                    contentDescription = "Close",
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                content()
            }
        }
    }
}

@Composable
fun SettingsGlassCard(
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hazeState = LocalSettingsHazeState.current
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
                .padding(16.dp),
            content = content,
        )
    }
}

@Composable
fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
fun SoonTag(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(scheme.tertiaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = "Soon",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onTertiaryContainer,
        )
    }
}

@Composable
fun <T> SettingsSegmentedChips(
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
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.65f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val chipBg by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest.copy(alpha = 0f),
                animationSpec = tween(duration),
                label = "chipBg",
            )
            val chipFg by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                animationSpec = tween(duration),
                label = "chipFg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics {
                        this.selected = isSelected
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    }
                    .etchedClickable(
                        shape = RoundedCornerShape(16.dp),
                        enabled = enabled,
                        onClickLabel = label,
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun SettingsSwitchRow(
    icon: SolarIcons,
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.56f)
            .etchedClickable(
                shape = RoundedCornerShape(16.dp),
                enabled = enabled,
                onClickLabel = title,
                onClick = { onCheckedChange(!checked) },
            )
            .semantics {
                stateDescription = if (!enabled) "Coming soon" else if (checked) "On" else "Off"
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!enabled) SoonTag()
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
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
fun SettingsSliderRow(
    icon: SolarIcons,
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.56f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SolarIcon(
                icon = icon,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (!enabled) {
                SoonTag()
                Spacer(Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = scheme.primary,
                activeTrackColor = scheme.primary,
                inactiveTrackColor = scheme.surfaceContainerHighest,
            ),
        )
    }
}

@Composable
fun SettingsNavRow(
    icon: SolarIcons,
    title: String,
    summary: String,
    enabled: Boolean = true,
    showSoon: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.56f)
            .etchedClickable(
                shape = RoundedCornerShape(16.dp),
                enabled = enabled,
                onClickLabel = "$title, $summary",
                onClick = onClick,
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showSoon) SoonTag()
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        SolarIcon(
            icon = SolarIcons.CHEVRON_RIGHT,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun <T> SettingsGlassPickerSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    glassEnabled: Boolean,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val animationsEnabled = rememberAnimationsEnabled()
    val scope = rememberCoroutineScope()
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var isDismissing by remember { mutableStateOf(false) }
    val sheetOffsetY = remember { Animatable(if (animationsEnabled) 900f else 0f) }
    val scrimAlpha = remember { Animatable(if (animationsEnabled) 0f else EtchedMotion.SCRIM_ALPHA) }

    fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        if (!animationsEnabled) {
            onDismiss()
            return
        }
        scope.launch {
            val target = if (sheetHeightPx > 0) sheetHeightPx.toFloat() else 900f
            launch {
                scrimAlpha.animateTo(0f, tween(EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing))
            }
            sheetOffsetY.animateTo(target, tween(EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing))
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            val measured = snapshotFlow { sheetHeightPx }.first { it > 0 }
            sheetOffsetY.snapTo(measured.toFloat())
            launch {
                scrimAlpha.animateTo(EtchedMotion.SCRIM_ALPHA, tween(EtchedMotion.SCRIM_FADE_MS))
            }
            launch {
                sheetOffsetY.animateTo(0f, EtchedMotion.SheetOpenSpring)
            }
        }
    }

    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
    val sheetFill = if (glassEnabled) tokens.glassTint else scheme.surfaceContainerHigh
    val scrimColor = scheme.scrim

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = scrimAlpha.value
                    if (a > 0f) drawRect(scrimColor, alpha = a)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissAnimated() },
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxH)
                .onSizeChanged { sheetHeightPx = it.height }
                .graphicsLayer {
                    translationY = sheetOffsetY.value
                    compositingStrategy = if (sheetOffsetY.isRunning || isDismissing) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                }
                .clip(sheetShape)
                .background(sheetFill)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                    .align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .etchedClickable(
                            shape = RoundedCornerShape(18.dp),
                            onClickLabel = label,
                            onClick = {
                                onSelect(value)
                                dismissAnimated()
                            },
                        )
                        .background(
                            if (isSelected) scheme.primaryContainer
                            else scheme.surfaceContainerHighest.copy(alpha = 0.56f),
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        SolarIcon(
                            icon = SolarIcons.CHECK,
                            contentDescription = "Selected",
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
