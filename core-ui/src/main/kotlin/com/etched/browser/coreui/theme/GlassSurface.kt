// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
    shape: Shape = RoundedCornerShape(20.dp),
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
    val rimBrush = remember(tokens.glassRimTop, tokens.glassRimBottom) {
        Brush.linearGradient(
            colors = listOf(tokens.glassRimTop, tokens.glassRimBottom),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
        )
    }
    val tintColor = tokens.glassTint
    val tintBase = remember(tintColor) { tintColor.copy(alpha = 1f) }
    val fallbackBg = MaterialTheme.colorScheme.surfaceContainerHigh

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
                .then(if (showBorder) Modifier.border(1.dp, rimBrush, shape) else Modifier)
        }
        glassEnabled -> {
            val baseMod = if (elevated) modifier.shadow(10.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(tintColor)
                .then(if (showBorder) Modifier.border(1.dp, rimBrush, shape) else Modifier)
        }
        else -> {
            val baseMod = if (elevated) modifier.shadow(6.dp, shape, clip = false) else modifier
            baseMod
                .clip(shape)
                .background(fallbackBg)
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
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val c1 = Offset(w * 0.18f, h * 0.16f)
                    val r1 = w * 0.75f
                    val b1 = Brush.radialGradient(
                        colors = listOf(tokens.ambientOrb1, Color.Transparent),
                        center = c1,
                        radius = r1,
                    )
                    val c2 = Offset(w * 0.88f, h * 0.42f)
                    val r2 = w * 0.70f
                    val b2 = Brush.radialGradient(
                        colors = listOf(tokens.ambientOrb2, Color.Transparent),
                        center = c2,
                        radius = r2,
                    )
                    val c3 = Offset(w * 0.32f, h * 0.84f)
                    val r3 = w * 0.80f
                    val b3 = Brush.radialGradient(
                        colors = listOf(tokens.ambientOrb3, Color.Transparent),
                        center = c3,
                        radius = r3,
                    )
                    onDrawBehind {
                        drawCircle(brush = b1, center = c1, radius = r1)
                        drawCircle(brush = b2, center = c2, radius = r2)
                        drawCircle(brush = b3, center = c3, radius = r3)
                    }
                },
        )
        content()
    }
}

/**
 * Renders the 1/4-scale captured GeckoView snapshot bitmap blurred once on the GPU via
 * RenderEffect (`Modifier.blur`), cross-fading in over 120ms when ready so sheet open never waits.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    @Suppress("UNUSED_PARAMETER") hazeState: HazeState? = null,
    blurFullScreen: Boolean = false,
    glassEnabled: Boolean = true,
    scrimAlpha: Float? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberAnimationsEnabled()
    val allowBlur = remember(glassEnabled) {
        glassEnabled && !isReduceTransparencyOrPowerSave(context)
    }
    val hasSnapshot = snapshot != null && !snapshot.isRecycled && allowBlur
    val imageBitmap = remember(snapshot) {
        if (snapshot != null && !snapshot.isRecycled) snapshot.asImageBitmap() else null
    }
    val backdropAlphaState = animateFloatAsState(
        targetValue = if (hasSnapshot && imageBitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
        label = "snapshotBlurFade",
    )

    if (!allowBlur && blurFullScreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (imageBitmap != null && allowBlur) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlphaState.value },
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .blur(radius = 18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                )
            }
        }
        if (blurFullScreen) {
            val effectiveScrim = scrimAlpha ?: if (EtchedThemeTokens.colors.isDark) 0.44f else 0.36f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = effectiveScrim)),
            )
        }
    }
}
