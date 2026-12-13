// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.app.Activity
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ThemeMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class EtchedColors(
    val canvas: Color,
    val card: Color,
    val isDark: Boolean,
)

private val LocalEtchedColors = staticCompositionLocalOf {
    EtchedColors(
        canvas = Color(0xFFF3E6EA),
        card = Color.White,
        isDark = false,
    )
}

object EtchedThemeTokens {
    val colors: EtchedColors
        @Composable get() = LocalEtchedColors.current
}

data class AccentPreset(
    val name: String,
    val accentArgb: Int,
    val lightCanvasArgb: Int,
    val darkCanvasArgb: Int,
)

object EtchedPalette {
    val PRESETS = listOf(
        AccentPreset("Rose", 0xFFB86B7E.toInt(), 0xFFF3E6EA.toInt(), 0xFF1D171A.toInt()),
        AccentPreset("Ocean", 0xFF4F88B8.toInt(), 0xFFE9F0F6.toInt(), 0xFF151B21.toInt()),
        AccentPreset("Indigo", 0xFF6B77BA.toInt(), 0xFFECEEF7.toInt(), 0xFF171822.toInt()),
        AccentPreset("Coral", 0xFFC77185.toInt(), 0xFFF6EAED.toInt(), 0xFF20171A.toInt()),
        AccentPreset("Crimson", 0xFFBA5151.toInt(), 0xFFF5E9E9.toInt(), 0xFF211616.toInt()),
        AccentPreset("Terracotta", 0xFFCC6E4B.toInt(), 0xFFF6ECE8.toInt(), 0xFF211815.toInt()),
        AccentPreset("Amber", 0xFFD99E32.toInt(), 0xFFF6F1E5.toInt(), 0xFF201C14.toInt()),
        AccentPreset("Emerald", 0xFF3DA678.toInt(), 0xFFE8F4EE.toInt(), 0xFF141E19.toInt()),
        AccentPreset("Slate", 0xFF83898E.toInt(), 0xFFEDF0F2.toInt(), 0xFF17191B.toInt()),
    )

    fun preset(index: Int): AccentPreset = PRESETS.getOrElse(index) { PRESETS.first() }
}

object EtchedContrast {
    fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun ensureContrast(fgArgb: Int, bgArgb: Int, darkSurface: Boolean): Int {
        return if (contrastRatio(fgArgb, bgArgb) >= 4.5) fgArgb
        else if (darkSurface) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    private fun relativeLuminance(argb: Int): Double {
        val r = linearize(((argb shr 16) and 0xFF) / 255.0)
        val g = linearize(((argb shr 8) and 0xFF) / 255.0)
        val b = linearize((argb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearize(c: Double): Double =
        if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EtchedTheme(
    settings: BrowserSettings,
    isPrivate: Boolean = false,
    syncSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = isPrivate || when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val scheme: ColorScheme
    val etchedColors: EtchedColors
    when {
        isPrivate -> {
            scheme = darkColorScheme(
                primary = Color(0xFFB7A6E8),
                onPrimary = Color(0xFF16151A),
                background = Color(0xFF16131D),
                surface = Color(0xFF211F27),
                surfaceContainerHigh = Color(0xFF2B2833),
                onSurface = Color(0xFFF3EFF4),
                onSurfaceVariant = Color(0xFFB7B1BC),
                outlineVariant = Color(0x40FFFFFF),
            )
            etchedColors = EtchedColors(
                canvas = Color(0xFF16131D),
                card = Color(0xFF252030),
                isDark = true,
            )
        }
        settings.useMaterialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme = dynamic
            etchedColors = if (dark) {
                EtchedColors(
                    canvas = dynamic.surfaceContainerLowest,
                    card = dynamic.surfaceContainerHigh,
                    isDark = true,
                )
            } else {
                EtchedColors(
                    canvas = dynamic.surfaceContainer,
                    card = Color.White,
                    isDark = false,
                )
            }
        }
        else -> {
            val preset = EtchedPalette.preset(settings.accentIndex)
            if (dark) {
                scheme = darkColorScheme(
                    primary = Color(preset.accentArgb),
                    background = Color(preset.darkCanvasArgb),
                    surface = Color(0xFF242228),
                    surfaceContainerHigh = Color(0xFF2E2B33),
                    onSurface = Color(0xFFF3EFF4),
                    onSurfaceVariant = Color(0xFFB7B1BC),
                    outlineVariant = Color(0x40FFFFFF),
                )
                etchedColors = EtchedColors(
                    canvas = Color(preset.darkCanvasArgb),
                    card = Color(0xFF26232B),
                    isDark = true,
                )
            } else {
                scheme = lightColorScheme(
                    primary = Color(preset.accentArgb),
                    background = Color(preset.lightCanvasArgb),
                    surface = Color.White,
                    surfaceContainerHigh = Color(0xFFF7F4F6),
                    onSurface = Color(0xFF19181C),
                    onSurfaceVariant = Color(0xFF6B6570),
                    outlineVariant = Color(0x407A727B),
                )
                etchedColors = EtchedColors(
                    canvas = Color(preset.lightCanvasArgb),
                    card = Color.White,
                    isDark = false,
                )
            }
        }
    }

    val view = LocalView.current
    if (syncSystemBars && !view.isInEditMode) {
        DisposableEffect(dark, view) {
            val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>()
                .firstOrNull()
                ?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            val prevLightStatus = controller?.isAppearanceLightStatusBars ?: !dark
            val prevLightNav = controller?.isAppearanceLightNavigationBars ?: !dark
            controller?.apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            onDispose {
                controller?.apply {
                    isAppearanceLightStatusBars = prevLightStatus
                    isAppearanceLightNavigationBars = prevLightNav
                }
            }
        }
    }

    val expressiveShapes = Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(34.dp),
    )

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = expressiveShapes,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onSurface,
            LocalEtchedColors provides etchedColors,
        ) {
            content()
        }
    }
}
