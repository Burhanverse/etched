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
import androidx.compose.ui.graphics.lerp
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
    val glassTint: Color,
    val glassRimTop: Color,
    val glassRimBottom: Color,
    val ambientOrb1: Color,
    val ambientOrb2: Color,
    val ambientOrb3: Color,
    val isDark: Boolean,
)

private val LocalEtchedColors = staticCompositionLocalOf {
    EtchedColors(
        canvas = Color(0xFFF3E6EA),
        card = Color.White,
        glassTint = Color(0xFFFDF7F9).copy(alpha = 0.42f),
        glassRimTop = Color.White.copy(alpha = 0.85f),
        glassRimBottom = Color(0xFFB86B7E).copy(alpha = 0.24f),
        ambientOrb1 = Color(0xFFB86B7E).copy(alpha = 0.28f),
        ambientOrb2 = Color(0xFFD99E32).copy(alpha = 0.18f),
        ambientOrb3 = Color(0xFF6B77BA).copy(alpha = 0.20f),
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
            val primary = Color(0xFFC4B0FF)
            val secondary = Color(0xFF9F8CE0)
            val tertiary = Color(0xFFE29CEB)
            val canvas = Color(0xFF14101D)
            val card = Color(0xFF211B2E)
            scheme = darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF1C1333),
                primaryContainer = Color(0xFF3E2E63),
                onPrimaryContainer = Color(0xFFECE4FF),
                secondary = secondary,
                onSecondary = Color(0xFF1A132B),
                secondaryContainer = Color(0xFF32274A),
                onSecondaryContainer = Color(0xFFE3DCFF),
                tertiary = tertiary,
                onTertiary = Color(0xFF2E1233),
                tertiaryContainer = Color(0xFF4A2552),
                onTertiaryContainer = Color(0xFFFCE2FF),
                background = canvas,
                surface = card,
                surfaceContainer = Color(0xFF1D1829),
                surfaceContainerHigh = Color(0xFF282138),
                surfaceContainerHighest = Color(0xFF332B47),
                onSurface = Color(0xFFF4EFF9),
                onSurfaceVariant = Color(0xFFBDB3CC),
                outlineVariant = Color(0x4DFFFFFF),
            )
            etchedColors = EtchedColors(
                canvas = canvas,
                card = card,
                glassTint = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.22f).copy(alpha = 0.46f),
                glassRimTop = Color.White.copy(alpha = 0.28f),
                glassRimBottom = primary.copy(alpha = 0.22f),
                ambientOrb1 = primary.copy(alpha = 0.26f),
                ambientOrb2 = tertiary.copy(alpha = 0.20f),
                ambientOrb3 = Color(0xFF6B5CE7).copy(alpha = 0.22f),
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
                    glassTint = lerp(dynamic.surfaceContainerHigh, dynamic.primaryContainer, 0.18f).copy(alpha = 0.46f),
                    glassRimTop = Color.White.copy(alpha = 0.26f),
                    glassRimBottom = dynamic.primary.copy(alpha = 0.20f),
                    ambientOrb1 = dynamic.primary.copy(alpha = 0.24f),
                    ambientOrb2 = dynamic.tertiary.copy(alpha = 0.18f),
                    ambientOrb3 = dynamic.secondaryContainer.copy(alpha = 0.30f),
                    isDark = true,
                )
            } else {
                EtchedColors(
                    canvas = dynamic.surfaceContainer,
                    card = dynamic.surfaceContainerLowest,
                    glassTint = lerp(Color.White, dynamic.primaryContainer, 0.24f).copy(alpha = 0.42f),
                    glassRimTop = Color.White.copy(alpha = 0.85f),
                    glassRimBottom = dynamic.primary.copy(alpha = 0.22f),
                    ambientOrb1 = dynamic.primary.copy(alpha = 0.22f),
                    ambientOrb2 = dynamic.tertiary.copy(alpha = 0.16f),
                    ambientOrb3 = dynamic.secondaryContainer.copy(alpha = 0.45f),
                    isDark = false,
                )
            }
        }
        else -> {
            val preset = EtchedPalette.preset(settings.accentIndex)
            val companion = EtchedPalette.preset((settings.accentIndex + 2) % EtchedPalette.PRESETS.size)
            val accent = Color(preset.accentArgb)
            val tertiaryAccent = Color(companion.accentArgb)
            if (dark) {
                val canvas = Color(preset.darkCanvasArgb)
                val card = lerp(canvas, Color.White, 0.06f)
                val primary = lerp(accent, Color.White, 0.30f)
                val primaryContainer = lerp(accent, canvas, 0.56f)
                val secondary = lerp(accent, Color.White, 0.18f)
                val secondaryContainer = lerp(accent, canvas, 0.68f)
                val tertiary = lerp(tertiaryAccent, Color.White, 0.28f)
                val tertiaryContainer = lerp(tertiaryAccent, canvas, 0.58f)
                scheme = darkColorScheme(
                    primary = primary,
                    onPrimary = lerp(accent, Color.Black, 0.72f),
                    primaryContainer = primaryContainer,
                    onPrimaryContainer = lerp(accent, Color.White, 0.86f),
                    secondary = secondary,
                    onSecondary = lerp(accent, Color.Black, 0.72f),
                    secondaryContainer = secondaryContainer,
                    onSecondaryContainer = lerp(accent, Color.White, 0.84f),
                    tertiary = tertiary,
                    onTertiary = lerp(tertiaryAccent, Color.Black, 0.72f),
                    tertiaryContainer = tertiaryContainer,
                    onTertiaryContainer = lerp(tertiaryAccent, Color.White, 0.86f),
                    background = canvas,
                    surface = card,
                    surfaceContainer = lerp(canvas, Color.White, 0.04f),
                    surfaceContainerHigh = lerp(canvas, Color.White, 0.08f),
                    surfaceContainerHighest = lerp(canvas, Color.White, 0.13f),
                    onSurface = Color(0xFFF3EFF6),
                    onSurfaceVariant = lerp(Color(0xFFB8B2C0), accent, 0.14f),
                    outlineVariant = Color(0x45FFFFFF),
                )
                etchedColors = EtchedColors(
                    canvas = canvas,
                    card = card,
                    glassTint = lerp(scheme.surfaceContainerHigh, primaryContainer, 0.18f).copy(alpha = 0.46f),
                    glassRimTop = Color.White.copy(alpha = 0.26f),
                    glassRimBottom = primary.copy(alpha = 0.22f),
                    ambientOrb1 = primary.copy(alpha = 0.24f),
                    ambientOrb2 = tertiary.copy(alpha = 0.18f),
                    ambientOrb3 = primaryContainer.copy(alpha = 0.32f),
                    isDark = true,
                )
            } else {
                val canvas = Color(preset.lightCanvasArgb)
                val card = Color.White
                val primary = accent
                val primaryContainer = lerp(accent, Color.White, 0.76f)
                val secondary = lerp(accent, Color(0xFF44404A), 0.28f)
                val secondaryContainer = lerp(accent, Color.White, 0.82f)
                val tertiary = tertiaryAccent
                val tertiaryContainer = lerp(tertiaryAccent, Color.White, 0.78f)
                scheme = lightColorScheme(
                    primary = primary,
                    onPrimary = Color.White,
                    primaryContainer = primaryContainer,
                    onPrimaryContainer = lerp(accent, Color.Black, 0.62f),
                    secondary = secondary,
                    onSecondary = Color.White,
                    secondaryContainer = secondaryContainer,
                    onSecondaryContainer = lerp(accent, Color.Black, 0.60f),
                    tertiary = tertiary,
                    onTertiary = Color.White,
                    tertiaryContainer = tertiaryContainer,
                    onTertiaryContainer = lerp(tertiaryAccent, Color.Black, 0.62f),
                    background = canvas,
                    surface = card,
                    surfaceContainer = canvas,
                    surfaceContainerHigh = lerp(canvas, Color.White, 0.45f),
                    surfaceContainerHighest = lerp(canvas, accent, 0.10f),
                    onSurface = Color(0xFF19181C),
                    onSurfaceVariant = lerp(Color(0xFF625C68), accent, 0.14f),
                    outlineVariant = accent.copy(alpha = 0.28f),
                )
                etchedColors = EtchedColors(
                    canvas = canvas,
                    card = card,
                    glassTint = lerp(Color.White, primaryContainer, 0.24f).copy(alpha = 0.42f),
                    glassRimTop = Color.White.copy(alpha = 0.86f),
                    glassRimBottom = primary.copy(alpha = 0.22f),
                    ambientOrb1 = primary.copy(alpha = 0.24f),
                    ambientOrb2 = tertiary.copy(alpha = 0.18f),
                    ambientOrb3 = secondaryContainer.copy(alpha = 0.55f),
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
