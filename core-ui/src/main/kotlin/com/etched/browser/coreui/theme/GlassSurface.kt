// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
 * accent-harmonized translucent tint, and subtle internal frost sheen) with automatic
 * solid fallback when Classic mode, battery saver, or reduce-transparency is active (RULE-05).
 */
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    shape: Shape = RoundedCornerShape(20.dp),
    hasHazeSource: Boolean = true,
    blurRadius: Dp = 36.dp,
    @Suppress("UNUSED_PARAMETER") elevated: Boolean = false,
    @Suppress("UNUSED_PARAMETER") showBorder: Boolean = false,
    tintOverride: Color? = null,
    innerModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val allowBlur = remember(glassEnabled, hazeState, hasHazeSource) {
        glassEnabled && hazeState != null && hasHazeSource && !isReduceTransparencyOrPowerSave(context)
    }
    val tokens = EtchedThemeTokens.colors
    val scheme = MaterialTheme.colorScheme
    val tintColor = tokens.glassTint
    val fallbackBg = scheme.surfaceContainerHigh
    val sheenBrush = remember(scheme.surface, tokens.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                scheme.surface.copy(alpha = if (tokens.isDark) 0.08f else 0.22f),
                Color.Transparent,
            ),
        )
    }

    val styled = when {
        allowBlur && hazeState != null -> {
            val effectiveTint = tintOverride ?: tintColor.copy(
                alpha = (glassIntensity - 0.06f).coerceIn(0.58f, 0.72f),
            )
            val tintBase = effectiveTint.copy(alpha = 1f)
            modifier
                .clip(shape)
                .hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = tintBase,
                        tint = HazeTint(effectiveTint),
                        blurRadius = blurRadius,
                        noiseFactor = 0.16f,
                        fallbackTint = HazeTint(fallbackBg),
                    ),
                )
                .background(sheenBrush)
                .then(innerModifier)
        }
        glassEnabled -> {
            val effectiveTint = tintOverride ?: tintColor.copy(
                alpha = (glassIntensity + 0.14f).coerceIn(0.84f, 0.92f),
            )
            modifier
                .clip(shape)
                .background(effectiveTint)
                .background(sheenBrush)
                .then(innerModifier)
        }
        else -> {
            modifier
                .clip(shape)
                .background(fallbackBg)
                .then(innerModifier)
        }
    }

    Box(modifier = styled) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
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
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val tokens = EtchedThemeTokens.colors
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier)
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
 * Renders the 1/4-scale captured GeckoView snapshot bitmap inside a `HazeState` source:
 * - For fullscreen overlays (`blurFullScreen = true`), applies 24dp GPU RenderEffect blur + scrim
 *   and feeds `hazeState` so cards on top get genuine Smart-Launcher frosted depth.
 * - For bottom sheets (`blurFullScreen = false`), keeps the dimmed webpage clean above the sheet
 *   while feeding `hazeState` so the sheet itself blurs the webpage behind it.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    hazeState: HazeState? = null,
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (hazeState != null && allowBlur) Modifier.hazeSource(hazeState) else Modifier),
    ) {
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
                        .then(
                            if (blurFullScreen) {
                                Modifier.blur(radius = 24.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        } else if (blurFullScreen && allowBlur) {
            EtchedAmbientBackdrop(hazeState = null)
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
