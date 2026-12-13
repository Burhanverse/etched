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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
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
 * Smart-Launcher-style high-frost glass surface (36dp–40dp blur, micro-grain noise,
 * accent-harmonized translucent tint, and physical specular rim) with automatic
 * solid fallback when Classic mode, battery saver, or reduce-transparency is active (RULE-05).
 */
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") glassIntensity: Float = 0.78f,
    shape: Shape = RoundedCornerShape(24.dp),
    hasHazeSource: Boolean = true,
    blurRadius: Dp = 36.dp,
    elevated: Boolean = false,
    showBorder: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val allowBlur = remember(glassEnabled, hazeState, hasHazeSource) {
        glassEnabled && hazeState != null && hasHazeSource && !isReduceTransparencyOrPowerSave(context)
    }
    val tokens = EtchedThemeTokens.colors
    val rimBrush = Brush.linearGradient(
        colors = listOf(tokens.glassRimTop, tokens.glassRimBottom),
        start = Offset.Zero,
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
    val tintColor = tokens.glassTint
    val tintBase = tintColor.copy(alpha = 1f)
    val fallbackBg = tokens.card.copy(alpha = 0.94f)

    val styled = when {
        allowBlur && hazeState != null -> {
            val baseMod = if (elevated) {
                modifier.shadow(
                    elevation = 14.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                )
            } else {
                modifier
            }
            baseMod
                .clip(shape)
                .hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = tintBase,
                        tint = HazeTint(tintColor),
                        blurRadius = blurRadius,
                        noiseFactor = 0.14f,
                        fallbackTint = HazeTint(fallbackBg),
                    ),
                )
                .then(if (showBorder) Modifier.border(1.2.dp, rimBrush, shape) else Modifier)
        }
        glassEnabled -> {
            val baseMod = if (elevated) modifier.shadow(10.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            tintBase.copy(alpha = 0.84f),
                            tokens.card.copy(alpha = 0.78f),
                        ),
                    ),
                )
                .then(if (showBorder) Modifier.border(1.2.dp, rimBrush, shape) else Modifier)
        }
        else -> {
            val baseMod = if (elevated) modifier.shadow(6.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(tokens.card)
                .then(
                    if (showBorder) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
                    else Modifier,
                )
        }
    }

    Box(modifier = styled) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * Full-screen accent-harmonized multi-orb ambient mesh acting as a Haze source behind
 * Settings, Extensions, StartPage, SitePanel, ClearData, and Onboarding so every
 * card and button exhibits real Smart-Launcher frosted glass depth.
 */
@Composable
fun EtchedAmbientBackdrop(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val tokens = EtchedThemeTokens.colors
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .background(tokens.canvas)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tokens.ambientOrb1, Color.Transparent),
                            center = Offset(w * 0.18f, h * 0.16f),
                            radius = w * 0.75f,
                        ),
                        center = Offset(w * 0.18f, h * 0.16f),
                        radius = w * 0.75f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tokens.ambientOrb2, Color.Transparent),
                            center = Offset(w * 0.88f, h * 0.42f),
                            radius = w * 0.70f,
                        ),
                        center = Offset(w * 0.88f, h * 0.42f),
                        radius = w * 0.70f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tokens.ambientOrb3, Color.Transparent),
                            center = Offset(w * 0.32f, h * 0.84f),
                            radius = w * 0.80f,
                        ),
                        center = Offset(w * 0.32f, h * 0.84f),
                        radius = w * 0.80f,
                    )
                },
        )
        content()
    }
}

/**
 * Renders the captured GeckoView snapshot bitmap (or ambient accent mesh when on StartPage)
 * as a high-frost Haze source behind frosted sheets/switcher/omnibox.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    hazeState: HazeState,
    blurFullScreen: Boolean = false,
    glassEnabled: Boolean = true,
    scrimAlpha: Float? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tokens = EtchedThemeTokens.colors
    val canvas = tokens.canvas
    val effectiveScrim = scrimAlpha ?: if (tokens.isDark) 0.44f else 0.36f
    val allowBlur = remember(glassEnabled) {
        glassEnabled && !isReduceTransparencyOrPowerSave(context)
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (snapshot != null && !snapshot.isRecycled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState)
                    .background(canvas),
            ) {
                Image(
                    bitmap = snapshot.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                )
            }
        } else {
            EtchedAmbientBackdrop(hazeState = hazeState)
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
                                tint = HazeTint(canvas.copy(alpha = effectiveScrim)),
                                blurRadius = 34.dp,
                                noiseFactor = 0.10f,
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
