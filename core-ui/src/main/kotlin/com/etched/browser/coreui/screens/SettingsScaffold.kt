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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPickerSheet
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.LocalEtchedPageHazeState
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState

val LocalSettingsHazeState = LocalEtchedPageHazeState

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
    EtchedPage(
        title = title,
        glassEnabled = glassEnabled,
        onBack = onBack,
        onClose = onClose,
        scrollState = scrollState,
        hazeState = hazeState,
        content = content,
    )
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
    EtchedCard(
        glassEnabled = glassEnabled,
        modifier = modifier,
        highlighted = highlighted,
        onClick = onClick,
        onClickLabel = onClickLabel,
        content = content,
    )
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
    EtchedSegmented(
        options = options,
        selected = selected,
        enabled = enabled,
        onSelect = onSelect,
        modifier = modifier,
    )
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
    EtchedSwitchRow(
        icon = icon,
        title = title,
        summary = summary,
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange,
    )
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
                modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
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
        @OptIn(ExperimentalMaterial3Api::class)
        run {
            val sliderState = remember(valueRange) {
                SliderState(
                    value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    trackRange = valueRange,
                )
            }
            val latestOnValueChange by rememberUpdatedState(onValueChange)
            val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
            if (sliderState.value != coerced) {
                sliderState.value = coerced
            }
            Slider(
                state = sliderState,
                onValueChange = { latestOnValueChange(it) },
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = scheme.primary,
                    activeTrackColor = scheme.primary,
                    inactiveTrackColor = scheme.surfaceContainerHighest,
                ),
            )
        }
    }
}

@Composable
fun SettingsNavRow(
    icon: SolarIcons,
    title: String,
    summary: String,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") showSoon: Boolean = false,
    onClick: () -> Unit,
) {
    EtchedRow(
        icon = icon,
        title = title,
        summary = summary,
        enabled = enabled,
        showChevron = true,
        onClick = onClick,
    )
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
    EtchedPickerSheet(
        title = title,
        options = options,
        selected = selected,
        glassEnabled = glassEnabled,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}
