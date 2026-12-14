// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt

/**
 * Draws a soft outer drop shadow with the shape interior clipped out (`ClipOp.Difference`),
 * so zero shadow bleeds through translucent glass and zero outlines/borders are used.
 */
fun Modifier.etchedSoftShadow(
    shape: Shape,
    elevation: Dp = 8.dp,
    yOffset: Dp = 3.dp,
    shadowColor: Color? = null,
): Modifier = composed {
    val isDark = EtchedThemeTokens.colors.isDark
    val baseColor = shadowColor ?: MaterialTheme.colorScheme.scrim
    val alpha = if (isDark) 0.30f else 0.13f
    val resolvedColor = baseColor.copy(alpha = alpha).toArgb()

    this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clipPath = Path().apply { addOutline(outline) }
        val nativeShadowPath = android.graphics.Path()
        val rect = android.graphics.RectF(0f, 0f, size.width, size.height)
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rounded -> {
                val rr = outline.roundRect
                val radii = floatArrayOf(
                    rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y,
                    rr.topRightCornerRadius.x, rr.topRightCornerRadius.y,
                    rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y,
                    rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y,
                )
                nativeShadowPath.addRoundRect(rect, radii, android.graphics.Path.Direction.CW)
            }
            is androidx.compose.ui.graphics.Outline.Rectangle -> {
                nativeShadowPath.addRect(rect, android.graphics.Path.Direction.CW)
            }
            is androidx.compose.ui.graphics.Outline.Generic -> {
                nativeShadowPath.addRect(rect, android.graphics.Path.Direction.CW)
            }
        }
        val blurPx = elevation.toPx().coerceAtLeast(1f)
        val dy = yOffset.toPx()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedColor
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        onDrawBehind {
            clipPath(clipPath, clipOp = ClipOp.Difference) {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.save()
                    canvas.nativeCanvas.translate(0f, dy)
                    canvas.nativeCanvas.drawPath(nativeShadowPath, paint)
                    canvas.nativeCanvas.restore()
                }
            }
        }
    }
}

/**
 * Smart-Launcher-style high-frost glass surface (36dp–40dp blur, micro-grain noise,
 * accent-harmonized translucent tint, soft outer shadow, and subtle internal frost sheen)
 * with automatic solid fallback when Classic mode, battery saver, or reduce-transparency
 * is active (RULE-05).
 */
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    shape: Shape = RoundedCornerShape(20.dp),
    hasHazeSource: Boolean = true,
    blurRadius: Dp = 36.dp,
    elevated: Boolean = false,
    @Suppress("UNUSED_PARAMETER") showBorder: Boolean = false,
    tintOverride: Color? = null,
    backdropSnapshot: Bitmap? = null,
    innerModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberAnimationsEnabled()
    val reduceTransparency = remember(glassEnabled) {
        !glassEnabled || isReduceTransparencyOrPowerSave(context)
    }
    val allowHazeBlur = !reduceTransparency && hazeState != null && hasHazeSource
    val hasValidSnapshot = backdropSnapshot != null && !backdropSnapshot.isRecycled
    val allowSnapshotBlur = !reduceTransparency && !allowHazeBlur && hasValidSnapshot

    val tokens = EtchedThemeTokens.colors
    val scheme = MaterialTheme.colorScheme
    val tintColor = tokens.glassTint
    val fallbackBg = scheme.surfaceContainerHigh
    val sheenBrush = remember(scheme.surface, tokens.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                scheme.surface.copy(alpha = if (tokens.isDark) 0.10f else 0.28f),
                Color.Transparent,
            ),
        )
    }

    val shadowMod = if (elevated && (!animationsEnabled || glassEnabled)) {
        Modifier.etchedSoftShadow(shape = shape, elevation = 8.dp, yOffset = 3.dp)
    } else if (elevated) {
        Modifier.etchedSoftShadow(shape = shape, elevation = 6.dp, yOffset = 2.dp)
    } else {
        Modifier
    }

    var posInRoot by remember { mutableStateOf(Offset.Zero) }
    val rootView = LocalView.current
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .then(shadowMod)
            .onGloballyPositioned { coords ->
                if (allowSnapshotBlur) {
                    posInRoot = coords.positionInRoot()
                }
            }
            .clip(shape),
    ) {
        when {
            allowHazeBlur && hazeState != null -> {
                val effectiveTint = tintOverride ?: tintColor.copy(
                    alpha = (glassIntensity - 0.06f).coerceIn(0.58f, 0.72f),
                )
                val tintBase = effectiveTint.copy(alpha = 1f)
                Box(
                    modifier = Modifier
                        .matchParentSize()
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
                        .background(sheenBrush),
                )
            }
            allowSnapshotBlur && backdropSnapshot != null -> {
                val effectiveTint = tintOverride ?: tintColor.copy(
                    alpha = (glassIntensity - 0.04f).coerceIn(0.60f, 0.74f),
                )
                val imageBitmap = remember(backdropSnapshot) {
                    backdropSnapshot.asImageBitmap()
                }
                val statusTopPx = WindowInsets.statusBars.getTop(density)
                val rootW = rootView.width.coerceAtLeast(1)
                val geckoH = (rootView.height - statusTopPx).coerceAtLeast(1)
                val rootWDp = with(density) { rootW.toDp() }
                val geckoHDp = with(density) { geckoH.toDp() }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true),
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = rootWDp, height = geckoHDp)
                            .graphicsLayer {
                                translationX = -posInRoot.x
                                translationY = -(posInRoot.y - statusTopPx)
                            }
                            .blur(radius = 22.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(effectiveTint)
                        .background(sheenBrush),
                )
            }
            glassEnabled -> {
                val effectiveTint = tintOverride ?: tintColor.copy(
                    alpha = (glassIntensity + 0.14f).coerceIn(0.84f, 0.92f),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(effectiveTint)
                        .background(sheenBrush),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(fallbackBg),
                )
            }
        }

        Box(modifier = innerModifier) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                content()
            }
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
 * Renders the 1/4-scale captured GeckoView snapshot bitmap inside a `HazeState` source
 * for fullscreen overlays (`OmniboxOverlay`, `TabSwitcherScreen`), applying 24dp GPU
 * RenderEffect blur + scrim so cards on top get genuine Smart-Launcher frosted depth.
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
