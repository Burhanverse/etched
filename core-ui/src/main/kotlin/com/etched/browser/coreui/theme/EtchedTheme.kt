// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ThemeMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Material baseline error roles shared by generated (tab-seeded) palettes. */
internal val BaselineErrorLight = intArrayOf(0xFFBA1A1A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFDAD6.toInt(), 0xFF93000A.toInt())
internal val BaselineErrorDark = intArrayOf(0xFFFFB4AB.toInt(), 0xFF690005.toInt(), 0xFF93000A.toInt(), 0xFFFFDAD6.toInt())

enum class SampleAccentSeed(val label: String) {
    ROSE("Rose"),
    TEAL("Teal"),
    VIOLET("Violet"),
}

data class EtchedRolePalette(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val surface: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val scrim: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val isDark: Boolean,
) {
    fun toColorScheme(): ColorScheme = if (isDark) {
        darkColorScheme(
            primary = Color(primary),
            onPrimary = Color(onPrimary),
            primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(onPrimaryContainer),
            secondary = Color(secondary),
            onSecondary = Color(onSecondary),
            secondaryContainer = Color(secondaryContainer),
            onSecondaryContainer = Color(onSecondaryContainer),
            tertiary = Color(tertiary),
            onTertiary = Color(onTertiary),
            tertiaryContainer = Color(tertiaryContainer),
            onTertiaryContainer = Color(onTertiaryContainer),
            background = Color(surface),
            onBackground = Color(onSurface),
            surface = Color(surface),
            onSurface = Color(onSurface),
            surfaceVariant = Color(surfaceContainerHighest),
            onSurfaceVariant = Color(onSurfaceVariant),
            surfaceContainerLowest = Color(surface),
            surfaceContainerLow = Color(surfaceContainer),
            surfaceContainer = Color(surfaceContainer),
            surfaceContainerHigh = Color(surfaceContainerHigh),
            surfaceContainerHighest = Color(surfaceContainerHighest),
            outline = Color(outline),
            outlineVariant = Color(outlineVariant),
            scrim = Color(scrim),
            error = Color(error),
            onError = Color(onError),
            errorContainer = Color(errorContainer),
            onErrorContainer = Color(onErrorContainer),
        )
    } else {
        lightColorScheme(
            primary = Color(primary),
            onPrimary = Color(onPrimary),
            primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(onPrimaryContainer),
            secondary = Color(secondary),
            onSecondary = Color(onSecondary),
            secondaryContainer = Color(secondaryContainer),
            onSecondaryContainer = Color(onSecondaryContainer),
            tertiary = Color(tertiary),
            onTertiary = Color(onTertiary),
            tertiaryContainer = Color(tertiaryContainer),
            onTertiaryContainer = Color(onTertiaryContainer),
            background = Color(surface),
            onBackground = Color(onSurface),
            surface = Color(surface),
            onSurface = Color(onSurface),
            surfaceVariant = Color(surfaceContainerHighest),
            onSurfaceVariant = Color(onSurfaceVariant),
            surfaceContainerLowest = Color(surface),
            surfaceContainerLow = Color(surfaceContainer),
            surfaceContainer = Color(surfaceContainer),
            surfaceContainerHigh = Color(surfaceContainerHigh),
            surfaceContainerHighest = Color(surfaceContainerHighest),
            outline = Color(outline),
            outlineVariant = Color(outlineVariant),
            scrim = Color(scrim),
            error = Color(error),
            onError = Color(onError),
            errorContainer = Color(errorContainer),
            onErrorContainer = Color(onErrorContainer),
        )
    }

    fun toAmoledBlack(): EtchedRolePalette = copy(
        surface = 0xFF000000.toInt(),
        surfaceContainer = 0xFF0C0C0E.toInt(),
        surfaceContainerHigh = 0xFF141418.toInt(),
        surfaceContainerHighest = 0xFF1E1E24.toInt(),
        scrim = 0xFF000000.toInt(),
        isDark = true,
    )

    fun toEtchedColors(glassAlpha: Float = 0.78f, amoledBlack: Boolean = false): EtchedColors {
        val clampedGlass = glassAlpha.coerceIn(0.66f, 0.78f)
        val cometDeep = when {
            amoledBlack -> ProgressCometAmoledDeep
            isDark -> ProgressCometDarkDeep
            else -> ProgressCometLightDeep
        }
        val cometBright = when {
            amoledBlack -> ProgressCometAmoledBright
            isDark -> ProgressCometDarkBright
            else -> ProgressCometLightBright
        }
        return EtchedColors(
            canvas = if (amoledBlack) Color(0xFF000000) else Color(surface),
            card = Color(surfaceContainerHigh),
            glassTint = Color(surfaceContainerHigh).copy(alpha = clampedGlass),
            tileFill = Color(surfaceContainerHighest).copy(alpha = if (amoledBlack) 0.68f else if (isDark) 0.55f else 0.72f),
            dockFill = Color(surfaceContainerHigh).copy(alpha = (clampedGlass + 0.02f).coerceIn(0.66f, 0.78f)),
            ambientOrb1 = if (amoledBlack) Color.Transparent else Color(primary).copy(alpha = if (isDark) 0.34f else 0.28f),
            ambientOrb2 = if (amoledBlack) Color.Transparent else Color(tertiary).copy(alpha = if (isDark) 0.26f else 0.22f),
            ambientOrb3 = if (amoledBlack) Color.Transparent else Color(primaryContainer).copy(alpha = if (isDark) 0.42f else 0.46f),
            progressCometDeep = cometDeep,
            progressCometBright = cometBright,
            glassGrainAlpha = when {
                amoledBlack -> GLASS_GRAIN_AMOLED
                isDark -> GLASS_GRAIN_DARK
                else -> GLASS_GRAIN_LIGHT
            },
            isDark = isDark,
            isAmoledBlack = amoledBlack,
        )
    }

    companion object {
        @RequiresApi(Build.VERSION_CODES.S)
        fun fromSystemTones(context: Context, dark: Boolean): EtchedRolePalette {
            fun c(resId: Int): Int = context.getColor(resId)
            return if (dark) {
                EtchedRolePalette(
                    primary = c(android.R.color.system_accent1_200),
                    onPrimary = c(android.R.color.system_accent1_800),
                    primaryContainer = c(android.R.color.system_accent1_700),
                    onPrimaryContainer = c(android.R.color.system_accent1_100),
                    secondary = c(android.R.color.system_accent2_200),
                    onSecondary = c(android.R.color.system_accent2_800),
                    secondaryContainer = c(android.R.color.system_accent2_700),
                    onSecondaryContainer = c(android.R.color.system_accent2_100),
                    tertiary = c(android.R.color.system_accent3_200),
                    onTertiary = c(android.R.color.system_accent3_800),
                    tertiaryContainer = c(android.R.color.system_accent3_700),
                    onTertiaryContainer = c(android.R.color.system_accent3_100),
                    surface = c(android.R.color.system_neutral1_900),
                    surfaceContainer = c(android.R.color.system_neutral1_800),
                    surfaceContainerHigh = c(android.R.color.system_neutral1_800),
                    surfaceContainerHighest = c(android.R.color.system_neutral1_700),
                    onSurface = c(android.R.color.system_neutral1_100),
                    onSurfaceVariant = c(android.R.color.system_neutral2_200),
                    outline = c(android.R.color.system_neutral2_400),
                    outlineVariant = c(android.R.color.system_neutral2_700),
                    scrim = 0xFF000000.toInt(),
                    error = 0xFFF2B8B5.toInt(),
                    onError = 0xFF601410.toInt(),
                    errorContainer = 0xFF8C1D18.toInt(),
                    onErrorContainer = 0xFFF9DEDC.toInt(),
                    isDark = true,
                )
            } else {
                EtchedRolePalette(
                    primary = c(android.R.color.system_accent1_600),
                    onPrimary = c(android.R.color.system_accent1_0),
                    primaryContainer = c(android.R.color.system_accent1_100),
                    onPrimaryContainer = c(android.R.color.system_accent1_900),
                    secondary = c(android.R.color.system_accent2_600),
                    onSecondary = c(android.R.color.system_accent2_0),
                    secondaryContainer = c(android.R.color.system_accent2_100),
                    onSecondaryContainer = c(android.R.color.system_accent2_900),
                    tertiary = c(android.R.color.system_accent3_600),
                    onTertiary = c(android.R.color.system_accent3_0),
                    tertiaryContainer = c(android.R.color.system_accent3_100),
                    onTertiaryContainer = c(android.R.color.system_accent3_900),
                    surface = c(android.R.color.system_neutral1_10),
                    surfaceContainer = c(android.R.color.system_neutral1_50),
                    surfaceContainerHigh = c(android.R.color.system_neutral1_100),
                    surfaceContainerHighest = c(android.R.color.system_neutral1_100),
                    onSurface = c(android.R.color.system_neutral1_900),
                    onSurfaceVariant = c(android.R.color.system_neutral2_700),
                    outline = c(android.R.color.system_neutral2_500),
                    outlineVariant = c(android.R.color.system_neutral2_200),
                    scrim = 0xFF000000.toInt(),
                    error = 0xFFB3261E.toInt(),
                    onError = 0xFFFFFFFF.toInt(),
                    errorContainer = 0xFFF9DEDC.toInt(),
                    onErrorContainer = 0xFF410E0B.toInt(),
                    isDark = false,
                )
            }
        }
    }
}

const val DEFAULT_GLASS_INTENSITY: Float = 0.78f

private val ProgressCometLightDeep = Color(0xFF270707)
private val ProgressCometLightBright = Color(0xFF860000)
private val ProgressCometDarkDeep = Color(0xFF7A1F22)
private val ProgressCometDarkBright = Color(0xFFD62828)
private val ProgressCometAmoledDeep = Color(0xFF8A2226)
private val ProgressCometAmoledBright = Color(0xFFE53232)

const val GLASS_GRAIN_DARK = 0.07f
const val GLASS_GRAIN_LIGHT = 0.05f
const val GLASS_GRAIN_AMOLED = 0.05f

data class EtchedColors(
    val canvas: Color,
    val card: Color,
    val glassTint: Color,
    val tileFill: Color,
    val dockFill: Color,
    val ambientOrb1: Color,
    val ambientOrb2: Color,
    val ambientOrb3: Color,
    val progressCometDeep: Color,
    val progressCometBright: Color,
    val glassGrainAlpha: Float = GLASS_GRAIN_DARK,
    val isDark: Boolean,
    val isAmoledBlack: Boolean = false,
)

private val DefaultRolePalette = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = false)

private val LocalEtchedRoles = staticCompositionLocalOf { DefaultRolePalette }
private val LocalEtchedColors = staticCompositionLocalOf { DefaultRolePalette.toEtchedColors() }

object EtchedThemeTokens {
    val roles: EtchedRolePalette
        @Composable get() = LocalEtchedRoles.current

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
        AccentPreset("Rose", 0xFF984061.toInt(), 0xFFFFF8F8.toInt(), 0xFF1A1114.toInt()),
        AccentPreset("Ocean", 0xFF2D628C.toInt(), 0xFFF8F9FF.toInt(), 0xFF111418.toInt()),
        AccentPreset("Indigo", 0xFF4F5B92.toInt(), 0xFFFAF8FF.toInt(), 0xFF12131A.toInt()),
        AccentPreset("Coral", 0xFF9C4146.toInt(), 0xFFFFF8F7.toInt(), 0xFF1A1111.toInt()),
        AccentPreset("Crimson", 0xFF9E3A3B.toInt(), 0xFFFFF8F7.toInt(), 0xFF1A1111.toInt()),
        AccentPreset("Terracotta", 0xFF96492B.toInt(), 0xFFFFF8F6.toInt(), 0xFF1A120E.toInt()),
        AccentPreset("Amber", 0xFF7D5700.toInt(), 0xFFFFF8F0.toInt(), 0xFF17130B.toInt()),
        AccentPreset("Emerald", 0xFF196B48.toInt(), 0xFFF5FBF6.toInt(), 0xFF0E1511.toInt()),
        AccentPreset("Slate", 0xFF535F66.toInt(), 0xFFF8F9FA.toInt(), 0xFF121415.toInt()),
    )

    fun preset(index: Int): AccentPreset = PRESETS.getOrElse(index) { PRESETS.first() }

    fun sampleRolePalette(seed: SampleAccentSeed, dark: Boolean): EtchedRolePalette = when (seed) {
        SampleAccentSeed.ROSE -> if (dark) {
            EtchedRolePalette(
                primary = 0xFFFFB0C8.toInt(),
                onPrimary = 0xFF5E1133.toInt(),
                primaryContainer = 0xFF7B2949.toInt(),
                onPrimaryContainer = 0xFFFFD9E2.toInt(),
                secondary = 0xFFE2BDC6.toInt(),
                onSecondary = 0xFF422931.toInt(),
                secondaryContainer = 0xFF5A3F47.toInt(),
                onSecondaryContainer = 0xFFFFD9E2.toInt(),
                tertiary = 0xFFF0BC94.toInt(),
                onTertiary = 0xFF48290C.toInt(),
                tertiaryContainer = 0xFF623F20.toInt(),
                onTertiaryContainer = 0xFFFFDCC2.toInt(),
                surface = 0xFF191114.toInt(),
                surfaceContainer = 0xFF22191C.toInt(),
                surfaceContainerHigh = 0xFF2D2226.toInt(),
                surfaceContainerHighest = 0xFF392C30.toInt(),
                onSurface = 0xFFEFDFE2.toInt(),
                onSurfaceVariant = 0xFFD5C2C7.toInt(),
                outline = 0xFF9D8C91.toInt(),
                outlineVariant = 0xFF514347.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFF2B8B5.toInt(),
                onError = 0xFF601410.toInt(),
                errorContainer = 0xFF8C1D18.toInt(),
                onErrorContainer = 0xFFF9DEDC.toInt(),
                isDark = true,
            )
        } else {
            EtchedRolePalette(
                primary = 0xFF984061.toInt(),
                onPrimary = 0xFFFFFFFF.toInt(),
                primaryContainer = 0xFFFFD9E2.toInt(),
                onPrimaryContainer = 0xFF3E001D.toInt(),
                secondary = 0xFF74565F.toInt(),
                onSecondary = 0xFFFFFFFF.toInt(),
                secondaryContainer = 0xFFFFD9E2.toInt(),
                onSecondaryContainer = 0xFF2B151C.toInt(),
                tertiary = 0xFF7C5635.toInt(),
                onTertiary = 0xFFFFFFFF.toInt(),
                tertiaryContainer = 0xFFFFDCC2.toInt(),
                onTertiaryContainer = 0xFF2E1500.toInt(),
                surface = 0xFFFFF8F8.toInt(),
                surfaceContainer = 0xFFFAECEF.toInt(),
                surfaceContainerHigh = 0xFFF4E6E9.toInt(),
                surfaceContainerHighest = 0xFFEEE0E3.toInt(),
                onSurface = 0xFF22191C.toInt(),
                onSurfaceVariant = 0xFF514347.toInt(),
                outline = 0xFF837377.toInt(),
                outlineVariant = 0xFFD5C2C7.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFB3261E.toInt(),
                onError = 0xFFFFFFFF.toInt(),
                errorContainer = 0xFFF9DEDC.toInt(),
                onErrorContainer = 0xFF410E0B.toInt(),
                isDark = false,
            )
        }
        SampleAccentSeed.TEAL -> if (dark) {
            EtchedRolePalette(
                primary = 0xFF80D5D4.toInt(),
                onPrimary = 0xFF003737.toInt(),
                primaryContainer = 0xFF004F50.toInt(),
                onPrimaryContainer = 0xFF9CF1F0.toInt(),
                secondary = 0xFFB0CCCB.toInt(),
                onSecondary = 0xFF1B3534.toInt(),
                secondaryContainer = 0xFF324B4B.toInt(),
                onSecondaryContainer = 0xFFCCE8E7.toInt(),
                tertiary = 0xFFB3C8E8.toInt(),
                onTertiary = 0xFF1C314B.toInt(),
                tertiaryContainer = 0xFF334863.toInt(),
                onTertiaryContainer = 0xFFD3E4FF.toInt(),
                surface = 0xFF0E1515.toInt(),
                surfaceContainer = 0xFF161D1D.toInt(),
                surfaceContainerHigh = 0xFF202828.toInt(),
                surfaceContainerHighest = 0xFF2B3333.toInt(),
                onSurface = 0xFFDDE4E3.toInt(),
                onSurfaceVariant = 0xFFBEC9C8.toInt(),
                outline = 0xFF889392.toInt(),
                outlineVariant = 0xFF3F4949.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFF2B8B5.toInt(),
                onError = 0xFF601410.toInt(),
                errorContainer = 0xFF8C1D18.toInt(),
                onErrorContainer = 0xFFF9DEDC.toInt(),
                isDark = true,
            )
        } else {
            EtchedRolePalette(
                primary = 0xFF006A6A.toInt(),
                onPrimary = 0xFFFFFFFF.toInt(),
                primaryContainer = 0xFF9CF1F0.toInt(),
                onPrimaryContainer = 0xFF002020.toInt(),
                secondary = 0xFF4A6363.toInt(),
                onSecondary = 0xFFFFFFFF.toInt(),
                secondaryContainer = 0xFFCCE8E7.toInt(),
                onSecondaryContainer = 0xFF051F1F.toInt(),
                tertiary = 0xFF4B607C.toInt(),
                onTertiary = 0xFFFFFFFF.toInt(),
                tertiaryContainer = 0xFFD3E4FF.toInt(),
                onTertiaryContainer = 0xFF041C35.toInt(),
                surface = 0xFFF4FBF9.toInt(),
                surfaceContainer = 0xFFE8F1F0.toInt(),
                surfaceContainerHigh = 0xFFE2ECEB.toInt(),
                surfaceContainerHighest = 0xFFDCE6E5.toInt(),
                onSurface = 0xFF161D1D.toInt(),
                onSurfaceVariant = 0xFF3F4949.toInt(),
                outline = 0xFF6F7979.toInt(),
                outlineVariant = 0xFFBEC9C8.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFB3261E.toInt(),
                onError = 0xFFFFFFFF.toInt(),
                errorContainer = 0xFFF9DEDC.toInt(),
                onErrorContainer = 0xFF410E0B.toInt(),
                isDark = false,
            )
        }
        SampleAccentSeed.VIOLET -> if (dark) {
            EtchedRolePalette(
                primary = 0xFFCDBDFE.toInt(),
                onPrimary = 0xFF34275E.toInt(),
                primaryContainer = 0xFF4B3E76.toInt(),
                onPrimaryContainer = 0xFFE8DDFF.toInt(),
                secondary = 0xFFCBC3DC.toInt(),
                onSecondary = 0xFF322E41.toInt(),
                secondaryContainer = 0xFF494458.toInt(),
                onSecondaryContainer = 0xFFE7DFF8.toInt(),
                tertiary = 0xFFEFB8C8.toInt(),
                onTertiary = 0xFF492532.toInt(),
                tertiaryContainer = 0xFF633B48.toInt(),
                onTertiaryContainer = 0xFFFFD9E3.toInt(),
                surface = 0xFF141218.toInt(),
                surfaceContainer = 0xFF1D1A22.toInt(),
                surfaceContainerHigh = 0xFF27242D.toInt(),
                surfaceContainerHighest = 0xFF322F38.toInt(),
                onSurface = 0xFFE6E0E9.toInt(),
                onSurfaceVariant = 0xFFCAC4D0.toInt(),
                outline = 0xFF938F99.toInt(),
                outlineVariant = 0xFF49454E.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFF2B8B5.toInt(),
                onError = 0xFF601410.toInt(),
                errorContainer = 0xFF8C1D18.toInt(),
                onErrorContainer = 0xFFF9DEDC.toInt(),
                isDark = true,
            )
        } else {
            EtchedRolePalette(
                primary = 0xFF63568F.toInt(),
                onPrimary = 0xFFFFFFFF.toInt(),
                primaryContainer = 0xFFE8DDFF.toInt(),
                onPrimaryContainer = 0xFF1F1047.toInt(),
                secondary = 0xFF615B71.toInt(),
                onSecondary = 0xFFFFFFFF.toInt(),
                secondaryContainer = 0xFFE7DFF8.toInt(),
                onSecondaryContainer = 0xFF1D192B.toInt(),
                tertiary = 0xFF7D5260.toInt(),
                onTertiary = 0xFFFFFFFF.toInt(),
                tertiaryContainer = 0xFFFFD9E3.toInt(),
                onTertiaryContainer = 0xFF31101D.toInt(),
                surface = 0xFFFEF7FF.toInt(),
                surfaceContainer = 0xFFF2ECF4.toInt(),
                surfaceContainerHigh = 0xFFECE6EE.toInt(),
                surfaceContainerHighest = 0xFFE6E0E9.toInt(),
                onSurface = 0xFF1D1B20.toInt(),
                onSurfaceVariant = 0xFF49454E.toInt(),
                outline = 0xFF7A757F.toInt(),
                outlineVariant = 0xFFCAC4D0.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFB3261E.toInt(),
                onError = 0xFFFFFFFF.toInt(),
                errorContainer = 0xFFF9DEDC.toInt(),
                onErrorContainer = 0xFF410E0B.toInt(),
                isDark = false,
            )
        }
    }

    fun presetRolePalette(index: Int, dark: Boolean): EtchedRolePalette {
        val preset = preset(index)
        val companion = preset((index + 2) % PRESETS.size)
        val accent = Color(preset.accentArgb)
        val tertiaryAccent = Color(companion.accentArgb)
        return if (dark) {
            val surface = Color(preset.darkCanvasArgb)
            EtchedRolePalette(
                primary = Color.White.lerpWith(accent, 0.30f).toArgb(),
                onPrimary = Color.Black.lerpWith(accent, 0.25f).toArgb(),
                primaryContainer = surface.lerpWith(accent, 0.42f).toArgb(),
                onPrimaryContainer = Color.White.lerpWith(accent, 0.14f).toArgb(),
                secondary = Color.White.lerpWith(accent, 0.45f).toArgb(),
                onSecondary = Color.Black.lerpWith(accent, 0.25f).toArgb(),
                secondaryContainer = surface.lerpWith(accent, 0.30f).toArgb(),
                onSecondaryContainer = Color.White.lerpWith(accent, 0.14f).toArgb(),
                tertiary = Color.White.lerpWith(tertiaryAccent, 0.32f).toArgb(),
                onTertiary = Color.Black.lerpWith(tertiaryAccent, 0.25f).toArgb(),
                tertiaryContainer = surface.lerpWith(tertiaryAccent, 0.40f).toArgb(),
                onTertiaryContainer = Color.White.lerpWith(tertiaryAccent, 0.14f).toArgb(),
                surface = surface.toArgb(),
                surfaceContainer = surface.lerpWith(Color.White, 0.04f).toArgb(),
                surfaceContainerHigh = surface.lerpWith(Color.White, 0.08f).toArgb(),
                surfaceContainerHighest = surface.lerpWith(Color.White, 0.13f).toArgb(),
                onSurface = 0xFFEDE8EC.toInt(),
                onSurfaceVariant = 0xFFCFC7CD.toInt(),
                outline = 0xFF968E94.toInt(),
                outlineVariant = 0xFF4C454A.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFF2B8B5.toInt(),
                onError = 0xFF601410.toInt(),
                errorContainer = 0xFF8C1D18.toInt(),
                onErrorContainer = 0xFFF9DEDC.toInt(),
                isDark = true,
            )
        } else {
            val surface = Color(preset.lightCanvasArgb)
            EtchedRolePalette(
                primary = accent.toArgb(),
                onPrimary = Color.White.toArgb(),
                primaryContainer = Color.White.lerpWith(accent, 0.22f).toArgb(),
                onPrimaryContainer = Color.Black.lerpWith(accent, 0.35f).toArgb(),
                secondary = Color(0xFF4A4448).lerpWith(accent, 0.30f).toArgb(),
                onSecondary = Color.White.toArgb(),
                secondaryContainer = Color.White.lerpWith(accent, 0.18f).toArgb(),
                onSecondaryContainer = Color.Black.lerpWith(accent, 0.35f).toArgb(),
                tertiary = tertiaryAccent.toArgb(),
                onTertiary = Color.White.toArgb(),
                tertiaryContainer = Color.White.lerpWith(tertiaryAccent, 0.22f).toArgb(),
                onTertiaryContainer = Color.Black.lerpWith(tertiaryAccent, 0.35f).toArgb(),
                surface = surface.toArgb(),
                surfaceContainer = surface.lerpWith(Color.Black, 0.04f).toArgb(),
                surfaceContainerHigh = surface.lerpWith(Color.Black, 0.06f).toArgb(),
                surfaceContainerHighest = surface.lerpWith(Color.Black, 0.09f).toArgb(),
                onSurface = 0xFF1B191B.toInt(),
                onSurfaceVariant = 0xFF4E474C.toInt(),
                outline = 0xFF7D747A.toInt(),
                outlineVariant = 0xFFCDC4CA.toInt(),
                scrim = 0xFF000000.toInt(),
                error = 0xFFB3261E.toInt(),
                onError = 0xFFFFFFFF.toInt(),
                errorContainer = 0xFFF9DEDC.toInt(),
                onErrorContainer = 0xFF410E0B.toInt(),
                isDark = false,
            )
        }
    }

    fun privateRolePalette(): EtchedRolePalette = sampleRolePalette(SampleAccentSeed.VIOLET, dark = true)
}

private fun Color.lerpWith(other: Color, fraction: Float): Color =
    androidx.compose.ui.graphics.lerp(this, other, fraction)

object EtchedContrast {
    fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun compositeOver(fgArgb: Int, bgArgb: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        val inv = 1f - a
        val fr = (fgArgb ushr 16) and 0xFF
        val fg = (fgArgb ushr 8) and 0xFF
        val fb = fgArgb and 0xFF
        val br = (bgArgb ushr 16) and 0xFF
        val bg = (bgArgb ushr 8) and 0xFF
        val bb = bgArgb and 0xFF
        val r = (fr * a + br * inv).toInt().coerceIn(0, 255)
        val g = (fg * a + bg * inv).toInt().coerceIn(0, 255)
        val b = (fb * a + bb * inv).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun safeGlassAlpha(
        textArgb: Int,
        glassBaseArgb: Int,
        backdropArgb: Int,
        baseAlpha: Float = 0.70f,
        minRatio: Double = 4.5,
    ): Float {
        var alpha = baseAlpha.coerceIn(0.66f, 0.96f)
        while (alpha < 0.96f) {
            val blended = compositeOver(glassBaseArgb, backdropArgb, alpha)
            if (contrastRatio(textArgb, blended) >= minRatio) return alpha
            alpha = (alpha + 0.04f).coerceAtMost(0.96f)
        }
        return 0.96f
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

/**
 * Resolves the active theme's opaque surface ARGB color for window backgrounds,
 * platform splash transitions, and GeckoView's pre-first-paint cover.
 */
fun resolveSurfaceColorArgb(
    context: Context,
    settings: BrowserSettings,
    systemDark: Boolean,
): Int {
    val amoledBlack = settings.themeMode == ThemeMode.BLACK
    val dark = when (settings.themeMode) {
        ThemeMode.DARK, ThemeMode.BLACK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val base = if (settings.useMaterialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        EtchedRolePalette.fromSystemTones(context, dark)
    } else {
        EtchedPalette.presetRolePalette(settings.accentIndex, dark)
    }
    return if (amoledBlack) base.toAmoledBlack().surface else base.surface
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EtchedTheme(
    settings: BrowserSettings,
    isPrivate: Boolean = false,
    syncSystemBars: Boolean = true,
    paletteOverride: EtchedRolePalette? = null,
    refreshKey: Int = 0,
    /** Icon appearance for the status-bar backdrop; null = follow palette darkness. */
    statusBarUseDarkIcons: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val amoledBlack = paletteOverride == null && !isPrivate && settings.themeMode == ThemeMode.BLACK
    val dark = paletteOverride?.isDark ?: (isPrivate || when (settings.themeMode) {
        ThemeMode.DARK, ThemeMode.BLACK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    })

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val roles = remember(
        paletteOverride,
        isPrivate,
        amoledBlack,
        settings.useMaterialYou,
        settings.accentIndex,
        dark,
        refreshKey,
        configuration.uiMode,
    ) {
        val base = when {
            paletteOverride != null -> paletteOverride
            isPrivate -> EtchedPalette.privateRolePalette()
            settings.useMaterialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                EtchedRolePalette.fromSystemTones(context, dark)
            }
            else -> EtchedPalette.presetRolePalette(settings.accentIndex, dark)
        }
        if (amoledBlack) base.toAmoledBlack() else base
    }

    val scheme = remember(roles) { roles.toColorScheme() }
    val useAmoledComet = amoledBlack || (!isPrivate && settings.themeMode == ThemeMode.BLACK && dark)
    val etchedColors = remember(roles, amoledBlack, useAmoledComet) {
        val baseColors = roles.toEtchedColors(DEFAULT_GLASS_INTENSITY, amoledBlack = amoledBlack)
        if (useAmoledComet && !amoledBlack) {
            baseColors.copy(
                progressCometDeep = ProgressCometAmoledDeep,
                progressCometBright = ProgressCometAmoledBright,
            )
        } else {
            baseColors
        }
    }

    val view = LocalView.current
    if (syncSystemBars && !view.isInEditMode) {
        DisposableEffect(dark, amoledBlack, statusBarUseDarkIcons, roles.surface, view) {
            val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>()
                .firstOrNull()
                ?.window
            window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(roles.surface))
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            val prevLightStatus = controller?.isAppearanceLightStatusBars ?: !dark
            val prevLightNav = controller?.isAppearanceLightNavigationBars ?: !dark
            controller?.apply {
                // isAppearanceLightStatusBars=true asks the system for dark glyphs.
                // When no page color owns the status bar (app screens, sheets,
                // tab overview), derive glyph appearance from the surface
                // actually behind the icons — the theme's own surface role —
                // not from a stale page color or the system dark flag.
                isAppearanceLightStatusBars = statusBarUseDarkIcons
                    ?: com.etched.browser.engineapi.StatusBarColorRules.useDarkIcons(roles.surface)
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
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = expressiveShapes,
    ) {
        ProvideEtchedWindowInfo {
            CompositionLocalProvider(
                LocalContentColor provides scheme.onSurface,
                LocalEtchedRoles provides roles,
                LocalEtchedColors provides etchedColors,
            ) {
                content()
            }
        }
    }
}

/** Colors solely for original sample-page Canvas illustrations inside onboarding demos. */
object OnboardingDemoPalette {
    val PaperLight = Color.White
    val InkOnPaper = Color(0xFF14181F)
    val SoftOnPaper = Color(0xFF64707D)
    val LinkBlue = Color(0xFF1D5BC4)
    val LinkTint = Color(0xFF3B82F6)
    val NightTop = Color(0xFF0A1633)
    val NightMid = Color(0xFF15385A)
    val NightLow = Color(0xFF1D6270)
    val SkyGlowMint = Color(0xFF56F0C0)
    val SkyGlowBlue = Color(0xFF60B2F7)
    val RidgeBack = Color(0xFF0A1D2C)
    val RidgeFront = Color(0xFF050C17)
    val CafeTop = Color(0xFFF3DEC4)
    val CafeLow = Color(0xFFDFB992)
    val CafePageBg = Color(0xFFFBF4E8)
    val CafeCup = Color(0xFF6A3D22)
    val CafeCream = Color(0xFFFFF5E7)
    val CafeCrema = Color(0xFF9E5A2E)
    val CafeInk = Color(0xFF43291A)
    val CafeAccent = Color(0xFFB5652E)
    val SaleStart = Color(0xFFFA733D)
    val SaleEnd = Color(0xFFE6336B)
    val SaleText = Color(0xFFD94533)
    val AdSand = Color(0xFFEBE6DB)
    val AdGreen = Color(0xFF1A804D)
    val AdBlue = Color(0xFF2966D9)
    val VideoStart = Color(0xFF212B59)
    val VideoEnd = Color(0xFF61338C)
    val StreamRed = Color(0xFFDC4C64)
    val StreamBlueA = Color(0xFF3E7CB1)
    val StreamBlueB = Color(0xFF284B6E)
    val TrailTop = Color(0xFF1F5D4E)
    val TrailLow = Color(0xFF398C70)
    val TrailBg = Color(0xFFFAFAF5)
    val TrailInk = Color(0xFF1E2924)
    val NoteLight = Color(0xFFFFF2C2)
    val NoteDark = Color(0xFF473B14)
    val AvatarPurple = Color(0xFF6B59A8)
    val AvatarCopper = Color(0xFFA86137)
    val DotBlue = Color(0xFF4F7CE6)
    val DotGreen = Color(0xFF3DA87B)
    val DotCoral = Color(0xFFE07A5F)
    val DotViolet = Color(0xFF8B62D9)
    val DotAmber = Color(0xFFE09F3E)
    val KbDarkGround = Color(0xFF1F2124)
    val KbDarkKey = Color(0xFF3C3F43)
    val KbLightGround = Color(0xFFE8EAED)
    val AppDarkBg = Color(0xFF141517)
    val AppDarkInk = Color(0xFFE7E8EC)
    val AppDarkSoft = Color(0xFFA5AAB5)
    val AppDarkFill = Color(0xFF282B31)
    val AppLightFill = Color(0xFFEEF2F8)
    val AppDarkLink = Color(0xFFA8C7FA)
    val Scrim = Color.Black
}
