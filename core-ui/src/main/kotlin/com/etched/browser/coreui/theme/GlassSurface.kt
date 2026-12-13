// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/**
 * Haze frosted glass container with automatic solid-tint fallback when Classic mode,
 * battery saver, or reduce-transparency is active (RULE-05), and translucent elevated
 * glass fallback when rendering directly over a live SurfaceView without a HazeSource.
 */
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    shape: Shape = RoundedCornerShape(24.dp),
    hasHazeSource: Boolean = true,
    blurRadius: Dp = 22.dp,
    elevated: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val allowBlur = remember(glassEnabled, hazeState, hasHazeSource) {
        glassEnabled && hazeState != null && hasHazeSource && !isReduceTransparencyOrPowerSave(context)
    }
    val isDark = EtchedThemeTokens.colors.isDark
    val rimBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (isDark) 0.22f else 0.72f),
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
        ),
    )
    val tintBase = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White
    val fallbackBg = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val glassAlpha = (glassIntensity * 0.84f).coerceIn(0.48f, 0.80f)

    val styled = when {
        allowBlur && hazeState != null -> {
            val baseMod = if (elevated) modifier.shadow(10.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = tintBase,
                        tint = HazeTint(tintBase.copy(alpha = glassAlpha)),
                        blurRadius = blurRadius,
                        noiseFactor = 0.06f,
                        fallbackTint = HazeTint(fallbackBg),
                    ),
                )
                .border(1.dp, rimBrush, shape)
        }
        glassEnabled -> {
            val topAlpha = glassIntensity.coerceIn(0.80f, 0.92f)
            val botAlpha = (glassIntensity - 0.04f).coerceIn(0.76f, 0.88f)
            val baseMod = if (elevated) modifier.shadow(10.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            tintBase.copy(alpha = topAlpha),
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = botAlpha),
                        ),
                    ),
                )
                .border(1.dp, rimBrush, shape)
        }
        else -> {
            val baseMod = if (elevated) modifier.shadow(6.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
        }
    }

    Box(modifier = styled) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * Renders the captured GeckoView snapshot bitmap (or tonal canvas gradient when on StartPage)
 * as a Haze source behind frosted sheets/switcher/omnibox.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    hazeState: HazeState,
    blurFullScreen: Boolean = false,
    glassEnabled: Boolean = true,
    scrimAlpha: Float = 0.56f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val canvas = EtchedThemeTokens.colors.canvas
    val primary = MaterialTheme.colorScheme.primary
    val allowBlur = remember(glassEnabled) {
        glassEnabled && !isReduceTransparencyOrPowerSave(context)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .background(canvas),
        ) {
            if (snapshot != null && !snapshot.isRecycled) {
                Image(
                    bitmap = snapshot.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primary.copy(alpha = 0.18f),
                                    canvas,
                                ),
                            ),
                        ),
                )
            }
        }

        if (blurFullScreen) {
            if (allowBlur) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeEffect(
                            state = hazeState,
                            style = HazeStyle(
                                backgroundColor = canvas,
                                tint = HazeTint(canvas.copy(alpha = scrimAlpha)),
                                blurRadius = 28.dp,
                                noiseFactor = 0.04f,
                                fallbackTint = HazeTint(canvas.copy(alpha = 0.94f)),
                            ),
                        ),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(canvas.copy(alpha = 0.94f)),
                )
            }
        }
    }
}

private fun isReduceTransparencyOrPowerSave(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (pm?.isPowerSaveMode == true) return true
    val animScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return animScale == 0f
}
