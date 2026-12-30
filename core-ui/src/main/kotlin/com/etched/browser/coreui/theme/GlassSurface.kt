// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.etched.browser.browser.BgExecutors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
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

internal data class SnapshotLayerGeometry(
    val widthPx: Float,
    val heightPx: Float,
    val translationXPx: Float,
    val translationYPx: Float,
)

internal fun computeSnapshotLayerGeometry(
    isCroppedBackdrop: Boolean,
    posInRootX: Float,
    posInRootY: Float,
    selfWidthPx: Float,
    selfHeightPx: Float,
    rootWidthPx: Float,
    rootHeightPx: Float,
    statusTopPx: Float,
    croppedStripFraction: Float = 0.16f,
): SnapshotLayerGeometry {
    val safeRootW = rootWidthPx.coerceAtLeast(selfWidthPx).coerceAtLeast(1f)
    val safeRootH = rootHeightPx.coerceAtLeast(selfHeightPx).coerceAtLeast(1f)
    if (!isCroppedBackdrop) {
        val h = (safeRootH - statusTopPx).coerceAtLeast(selfHeightPx).coerceAtLeast(1f)
        return SnapshotLayerGeometry(
            widthPx = safeRootW,
            heightPx = h,
            translationXPx = -posInRootX,
            translationYPx = -(posInRootY - statusTopPx),
        )
    }
    val stripH = (safeRootH * croppedStripFraction).coerceAtLeast(selfHeightPx).coerceAtLeast(1f)
    val stripTop = if (posInRootY < safeRootH * 0.5f) {
        0f
    } else {
        (safeRootH - stripH).coerceAtLeast(0f)
    }
    val maxTy = (stripH - selfHeightPx).coerceAtLeast(0f)
    return SnapshotLayerGeometry(
        widthPx = safeRootW,
        heightPx = stripH,
        translationXPx = -posInRootX,
        translationYPx = -(posInRootY - stripTop).coerceIn(0f, maxTy),
    )
}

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
            is androidx.compose.ui.graphics.Outline.Rectangle,
            is androidx.compose.ui.graphics.Outline.Generic,
            -> {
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

internal data class CachedShadowKey(
    val widthPx: Int,
    val heightPx: Int,
    val cornerPx: Int,
    val blurPx: Int,
    val dyPx: Int,
    val colorArgb: Int,
)

/**
 * Pre-renders a 1/4-scale soft outer drop shadow with interior cutout once per
 * card size/theme and draws it as a cached [ImageBitmap] — zero per-frame
 * [BlurMaskFilter] or path clipping during carousel animations.
 */
fun Modifier.etchedCachedSoftShadow(
    cornerRadius: Dp,
    elevation: Dp = 12.dp,
    yOffset: Dp = 3.dp,
    shadowColor: Color? = null,
): Modifier = composed {
    val isDark = EtchedThemeTokens.colors.isDark
    val baseColor = shadowColor ?: MaterialTheme.colorScheme.scrim
    val alpha = if (isDark) 0.30f else 0.13f
    val resolvedColor = baseColor.copy(alpha = alpha).toArgb()
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerRadius.toPx() }
    val blurPx = with(density) { elevation.toPx().coerceAtLeast(1f) }
    val dyPx = with(density) { yOffset.toPx() }
    val cacheHolder = remember { arrayOfNulls<Pair<CachedShadowKey, androidx.compose.ui.graphics.ImageBitmap>>(1) }
    val shadowRecycleHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    DisposableEffect(Unit) {
        onDispose {
            val bmp = cacheHolder[0]?.second?.asAndroidBitmap()
            cacheHolder[0] = null
            if (bmp != null && !bmp.isRecycled) {
                runCatching {
                    shadowRecycleHandler.postDelayed(
                        { if (!bmp.isRecycled) bmp.recycle() },
                        250L,
                    )
                }.onFailure { if (!bmp.isRecycled) bmp.recycle() }
            }
        }
    }

    this.drawWithCache {
        val w = size.width
        val h = size.height
        val pad = (blurPx * 2.2f + kotlin.math.abs(dyPx)).coerceAtLeast(4f)
        val key = CachedShadowKey(
            widthPx = w.roundToInt(),
            heightPx = h.roundToInt(),
            cornerPx = cornerPx.roundToInt(),
            blurPx = blurPx.roundToInt(),
            dyPx = dyPx.roundToInt(),
            colorArgb = resolvedColor,
        )
        val cached = cacheHolder[0]?.takeIf {
            it.first == key && !it.second.asAndroidBitmap().isRecycled
        }?.second ?: run {
            val scale = 0.25f
            val totalW = ((w + pad * 2f) * scale).roundToInt().coerceAtLeast(8)
            val totalH = ((h + pad * 2f) * scale).roundToInt().coerceAtLeast(8)
            val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val sx = pad * scale
            val sy = pad * scale
            val sw = w * scale
            val sh = h * scale
            val sr = cornerPx * scale
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = resolvedColor
                maskFilter = BlurMaskFilter((blurPx * scale).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
            }
            c.save()
            c.translate(0f, dyPx * scale)
            c.drawRoundRect(sx, sy, sx + sw, sy + sh, sr, sr, shadowPaint)
            c.restore()
            val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            val inset = 0.5f
            val clearR = (sr - inset).coerceAtLeast(0f)
            c.drawRoundRect(sx + inset, sy + inset, sx + sw - inset, sy + sh - inset, clearR, clearR, clearPaint)
            val img = bmp.asImageBitmap()
            val replaced = cacheHolder[0]?.second
            cacheHolder[0] = key to img
            // The previous size's shadow bitmap leaves the holder here;
            // recycle it (delayed, mirroring BackdropSource) instead of
            // leaking its native pixels on every size/theme change.
            val replacedBmp = replaced?.asAndroidBitmap()
            if (replacedBmp != null && replacedBmp !== bmp && !replacedBmp.isRecycled) {
                runCatching {
                    shadowRecycleHandler.postDelayed(
                        { if (!replacedBmp.isRecycled) replacedBmp.recycle() },
                        250L,
                    )
                }.onFailure { if (!replacedBmp.isRecycled) replacedBmp.recycle() }
            }
            img
        }
        val dstOffset = IntOffset((-pad).roundToInt(), (-pad).roundToInt())
        val dstSize = IntSize((w + pad * 2f).roundToInt(), (h + pad * 2f).roundToInt())
        onDrawBehind {
            drawImage(
                image = cached,
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
        }
    }
}

internal object GlassFilmGrainGenerator {
    const val TILE_SIZE = 128
    const val CELL_PX = 2
    const val GRID_SIZE = TILE_SIZE / CELL_PX

    // Decimal SplitMix64 constants (kept hex-free for UI color guardrails).
    private const val GRAIN_SEED = 6840219234768384318L
    private const val SPLITMIX_INC = -7046029254386353131L
    private const val SPLITMIX_M1 = -4658895280553007687L
    private const val SPLITMIX_M2 = -7723592293110705685L

    fun generateMonochromeTileArgb(size: Int = TILE_SIZE, seed: Long = GRAIN_SEED): IntArray {
        val grid = (size / CELL_PX).coerceAtLeast(16)
        val gridCount = grid * grid
        val white = FloatArray(gridCount)
        var state = seed
        for (i in 0 until gridCount) {
            state += SPLITMIX_INC
            var z = state
            z = (z xor (z ushr 30)) * SPLITMIX_M1
            z = (z xor (z ushr 27)) * SPLITMIX_M2
            z = z xor (z ushr 31)
            val unit = ((z ushr 40).toInt() and 16777215) / 16777215f
            white[i] = unit * 2f - 1f
        }

        // Periodic wrap-around 3x3 high-pass on the 2px grain grid removes
        // low-frequency clumps (banding/shimmer) while keeping edges seamless.
        val hp = FloatArray(gridCount)
        var sumSq = 0.0
        for (y in 0 until grid) {
            val ym = (y - 1 + grid) % grid
            val yp = (y + 1) % grid
            for (x in 0 until grid) {
                val xm = (x - 1 + grid) % grid
                val xp = (x + 1) % grid
                val sum = white[ym * grid + xm] + white[ym * grid + x] + white[ym * grid + xp] +
                    white[y * grid + xm] + white[y * grid + x] + white[y * grid + xp] +
                    white[yp * grid + xm] + white[yp * grid + x] + white[yp * grid + xp]
                val v = white[y * grid + x] - (sum / 9f)
                hp[y * grid + x] = v
                sumSq += (v * v).toDouble()
            }
        }

        val scale = (2.5f * sqrt((sumSq / gridCount).toFloat())).coerceAtLeast(0.001f)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val gy = (y / CELL_PX).coerceIn(0, grid - 1)
            for (x in 0 until size) {
                val gx = (x / CELL_PX).coerceIn(0, grid - 1)
                val norm = (hp[gy * grid + gx] / scale).coerceIn(-1f, 1f)
                val v = if (norm >= 0f) 255 else 0
                val a = (abs(norm) * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * size + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return pixels
    }
}

private object GlassFilmGrain {
    val shader: BitmapShader by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val size = GlassFilmGrainGenerator.TILE_SIZE
        val pixels = GlassFilmGrainGenerator.generateMonochromeTileArgb(size)
        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
}

private fun Modifier.glassFilmGrain(alpha: Float): Modifier = drawWithCache {
    val paint = Paint().apply {
        shader = GlassFilmGrain.shader
        this.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        isFilterBitmap = false
        isDither = true
        isAntiAlias = false
    }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

internal fun computeBackdropBlurRadiusPx(
    blurRadiusDp: Float,
    density: Float,
    minViewportDimPx: Float,
): Float {
    val dpPx = blurRadiusDp * density.coerceAtLeast(1f)
    if (minViewportDimPx <= 0f) return dpPx.coerceAtLeast(1f)
    val minBound = minViewportDimPx * 0.045f
    val maxBound = minViewportDimPx * 0.11f
    return dpPx.coerceIn(minBound, maxBound).coerceAtLeast(1f)
}

internal fun shouldRenderBackdropGrain(
    includeBackdropGrain: Boolean,
    hasActiveBlur: Boolean,
    grainAlpha: Float,
): Boolean = includeBackdropGrain && hasActiveBlur && grainAlpha > 0f

/**
 * Smart-Launcher-style high-frost glass surface (borderless, soft outer shadow,
 * guaranteed base tint 66-78% + 92% solid `surfaceContainerHigh` fallback whenever blur
 * is unavailable, pending, failed, or stale) so no surface can ever render transparent.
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
    /** Soft shadow offset; negative draws the shadow upward (docked bottom bar). */
    shadowYOffset: Dp = 3.dp,
    /** Base tint alpha override (dock uses a stronger floor than the pill clamp). */
    tintAlphaOverride: Float? = null,
    /** Set when this surface sits over an already-blurred [SnapshotBlurBackdrop] to avoid redundant Haze passes. */
    preBlurredBackdrop: Boolean = false,
    @Suppress("UNUSED_PARAMETER") showBorder: Boolean = false,
    tintOverride: Color? = null,
    grainAlphaOverride: Float? = null,
    includeBackdropGrain: Boolean = false,
    backdropSnapshot: Bitmap? = null,
    backdropState: GlassBlurState = GlassBlurState.READY,
    isCroppedBackdrop: Boolean = false,
    innerModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val animationsEnabled = rememberAnimationsEnabled()
    val reduceTransparency = remember(glassEnabled, configuration.uiMode, EtchedThemeTokens.roles) {
        !glassEnabled || isReduceTransparencyOrPowerSave(context)
    }
    val allowHazeBlur = !reduceTransparency && !preBlurredBackdrop && hazeState != null && hasHazeSource
    val hasValidSnapshot = backdropSnapshot != null &&
        !backdropSnapshot.isRecycled &&
        backdropState != GlassBlurState.FAILED
    val allowSnapshotBlur = !reduceTransparency && !preBlurredBackdrop && !allowHazeBlur && hasValidSnapshot

    val tokens = EtchedThemeTokens.colors
    val scheme = MaterialTheme.colorScheme
    val clampedBaseAlpha = tintAlphaOverride?.coerceIn(0.66f, 0.92f)
        ?: glassIntensity.coerceIn(0.66f, 0.78f)
    val effectiveTint = (tintOverride ?: tokens.glassTint).let {
        it.copy(alpha = it.alpha.coerceIn(0.66f, 0.92f))
    }
    val fallbackBg = scheme.surfaceContainerHigh
    val solidFallbackColor = if (glassEnabled) fallbackBg.copy(alpha = 0.92f) else fallbackBg
    val effectiveGrainAlpha = (grainAlphaOverride ?: tokens.glassGrainAlpha).coerceIn(0f, 0.25f)
    val sheenBrush = remember(scheme.surface, tokens.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                scheme.surface.copy(alpha = if (tokens.isDark) 0.10f else 0.24f),
                Color.Transparent,
            ),
        )
    }

    val shadowMod = if (elevated && (!animationsEnabled || glassEnabled)) {
        Modifier.etchedSoftShadow(shape = shape, elevation = 8.dp, yOffset = shadowYOffset)
    } else if (elevated) {
        Modifier.etchedSoftShadow(shape = shape, elevation = 6.dp, yOffset = shadowYOffset)
    } else {
        Modifier
    }

    var posInRoot by remember { mutableStateOf(Offset.Zero) }
    var selfSize by remember { mutableStateOf(IntSize.Zero) }
    val rootView = LocalView.current
    val density = LocalDensity.current
    val blurPx = computeBackdropBlurRadiusPx(
        blurRadiusDp = blurRadius.value.coerceAtLeast(22f) * 0.65f,
        density = density.density,
        minViewportDimPx = minOf(rootView.width, rootView.height).toFloat(),
    )
    val snapshotFadeAlpha by animateFloatAsState(
        targetValue = if (allowSnapshotBlur) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
        label = "glassSnapshotFade",
    )

    Box(
        modifier = modifier
            .then(shadowMod)
            .onGloballyPositioned { coords ->
                if (allowSnapshotBlur) {
                    posInRoot = coords.positionInRoot()
                    selfSize = coords.size
                }
            }
            .onSizeChanged { selfSize = it }
            .graphicsLayer {
                clip = true
                this.shape = shape
            }
            .clip(shape),
    ) {
        when {
            preBlurredBackdrop && glassEnabled && !reduceTransparency -> {
                // Sitting over an already-blurred SnapshotBlurBackdrop: paint the frosted
                // base tint + specular sheen without re-blurring on every frame.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(effectiveTint.copy(alpha = clampedBaseAlpha))
                        .background(sheenBrush),
                )
            }
            allowHazeBlur && hazeState != null -> {
                val baseFill = effectiveTint.copy(alpha = clampedBaseAlpha)
                val tintBase = baseFill.copy(alpha = 1f)
                val renderGrain = shouldRenderBackdropGrain(
                    includeBackdropGrain = includeBackdropGrain,
                    hasActiveBlur = true,
                    grainAlpha = effectiveGrainAlpha,
                )
                val hazeStyle = androidx.compose.runtime.remember(
                    tintBase,
                    baseFill,
                    blurRadius,
                    solidFallbackColor,
                    renderGrain,
                ) {
                    HazeStyle(
                        backgroundColor = tintBase,
                        tint = HazeTint(if (renderGrain) Color.Transparent else baseFill),
                        blurRadius = blurRadius,
                        noiseFactor = 0f,
                        fallbackTint = HazeTint(solidFallbackColor),
                    )
                }
                // Always paint base tint underneath so a detached Haze source never leaves transparent glass.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(baseFill)
                        .hazeEffect(
                            state = hazeState,
                            style = hazeStyle,
                        ),
                )
                if (renderGrain) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .glassFilmGrain(effectiveGrainAlpha),
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(if (renderGrain) Modifier.background(baseFill) else Modifier)
                        .background(sheenBrush),
                )
            }
            allowSnapshotBlur && backdropSnapshot != null -> {
                // Solid fallback underneath; blurred GPU RenderEffect backdrop fades in over it
                // inside the exact clipped shape, topped by optional backdrop grain and the 66-78% tint.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(solidFallbackColor),
                )
                val snapImage = remember(backdropSnapshot) {
                    backdropSnapshot.takeIf { !it.isRecycled }?.asImageBitmap()
                }
                val renderGrain = snapImage != null && shouldRenderBackdropGrain(
                    includeBackdropGrain = includeBackdropGrain,
                    hasActiveBlur = true,
                    grainAlpha = effectiveGrainAlpha,
                )
                if (snapImage != null) {
                    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
                    val geom = computeSnapshotLayerGeometry(
                        isCroppedBackdrop = isCroppedBackdrop,
                        posInRootX = posInRoot.x,
                        posInRootY = posInRoot.y,
                        selfWidthPx = selfSize.width.toFloat(),
                        selfHeightPx = selfSize.height.toFloat(),
                        rootWidthPx = rootView.width.toFloat(),
                        rootHeightPx = rootView.height.toFloat(),
                        statusTopPx = statusTopPx,
                    )
                    val layerWDp = with(density) { geom.widthPx.toDp() }
                    val layerHDp = with(density) { geom.heightPx.toDp() }
                    val snapshotBlurEffect = remember(blurPx) {
                        if (blurPx > 0.5f) {
                            RenderEffect
                                .createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                                .asComposeRenderEffect()
                        } else {
                            null
                        }
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                clip = true
                                this.shape = shape
                            }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true),
                    ) {
                        Image(
                            bitmap = snapImage,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .size(width = layerWDp, height = layerHDp)
                                .graphicsLayer {
                                    alpha = snapshotFadeAlpha
                                    translationX = geom.translationXPx
                                    translationY = geom.translationYPx
                                    renderEffect = snapshotBlurEffect
                                },
                        )
                    }
                    if (renderGrain) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = snapshotFadeAlpha }
                                .glassFilmGrain(effectiveGrainAlpha),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(effectiveTint.copy(alpha = clampedBaseAlpha))
                        .background(sheenBrush),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(solidFallbackColor)
                        .then(if (glassEnabled) Modifier.background(sheenBrush) else Modifier),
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
 * Settings, Extensions, StartPage, SitePanel, ClearData, and Onboarding.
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

internal object SnapshotBlurCache {
    private const val MAX_ENTRIES = 4
    private const val MAX_DIM_PX = 480
    private const val BLUR_RADIUS = 14

    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    // Value pairs a weak ref to the source snapshot with its blurred copy.
    // The weak ref guards the identity-hash key: after a snapshot is recycled
    // and collected, a different bitmap may reuse its identity hash (and the
    // usual capture dimensions), which must never hit another page's blur.
    private val cache = object : LruCache<Long, Pair<java.lang.ref.WeakReference<Bitmap>, Bitmap>>(MAX_ENTRIES) {
        override fun entryRemoved(evicted: Boolean, key: Long, oldValue: Pair<java.lang.ref.WeakReference<Bitmap>, Bitmap>, newValue: Pair<java.lang.ref.WeakReference<Bitmap>, Bitmap>?) {
            recycleDelayed(oldValue.second)
            super.entryRemoved(evicted, key, oldValue, newValue)
        }
    }

    private fun recycleDelayed(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled) return
        runCatching { mainHandler.postDelayed({ if (!bmp.isRecycled) bmp.recycle() }, 250L) }
            .onFailure { if (!bmp.isRecycled) bmp.recycle() }
    }

    private fun keyFor(snapshot: Bitmap): Long =
        (System.identityHashCode(snapshot).toLong() shl 32) xor
            ((snapshot.width.toLong() shl 16) or (snapshot.height.toLong() and 0xFFFFL))

    @Synchronized
    fun get(snapshot: Bitmap): Bitmap? {
        if (snapshot.isRecycled || snapshot.width <= 0 || snapshot.height <= 0) return null
        val cached = cache.get(keyFor(snapshot)) ?: return null
        val blurred = cached.second
        if (cached.first.get() !== snapshot || blurred.isRecycled) {
            cache.remove(keyFor(snapshot))
            return null
        }
        return blurred
    }

    fun computeDownscaledDimensions(width: Int, height: Int, maxDim: Int = MAX_DIM_PX): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        val currentMax = maxOf(width, height)
        val scale = if (currentMax > maxDim) maxDim.toFloat() / currentMax.toFloat() else 1f
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    fun computeFallbackBlurRadius(width: Int, height: Int): Int =
        (minOf(width, height) * 0.06f).roundToInt().coerceIn(8, 22)

    fun getOrCompute(snapshot: Bitmap): Bitmap? {
        get(snapshot)?.let { return it }
        if (snapshot.isRecycled || snapshot.width <= 0 || snapshot.height <= 0) return null
        val (targetW, targetH) = computeDownscaledDimensions(snapshot.width, snapshot.height)
        val scaled = Bitmap.createScaledBitmap(snapshot, targetW, targetH, true)
        val argb = if (scaled.config == Bitmap.Config.ARGB_8888 && scaled !== snapshot) {
            scaled
        } else {
            val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
            if (scaled !== snapshot) scaled.recycle()
            copy
        } ?: return null
        boxBlur3Pass(argb, computeFallbackBlurRadius(argb.width, argb.height))
        synchronized(this) {
            cache.put(keyFor(snapshot), java.lang.ref.WeakReference(snapshot) to argb)
        }
        return argb
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
    }

    fun blurArgbPixels3Pass(pixels: IntArray, w: Int, h: Int, radius: Int = BLUR_RADIUS) {
        if (w < 2 || h < 2 || radius < 1 || pixels.size < w * h) return
        val tmp = IntArray(w * h)
        repeat(3) {
            blurHorizontal(pixels, tmp, w, h, radius)
            blurVertical(tmp, pixels, w, h, radius)
        }
        applyOrderedDither(pixels, w, h)
    }

    private fun applyOrderedDither(pixels: IntArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val rowOff = y * w
            val yParity = y and 1
            for (x in 0 until w) {
                val delta = when ((yParity shl 1) or (x and 1)) {
                    0 -> -1
                    3 -> 1
                    else -> 0
                }
                if (delta == 0) continue
                val c = pixels[rowOff + x]
                val a = (c ushr 24) and 255
                val r = (((c ushr 16) and 255) + delta).coerceIn(0, 255)
                val g = (((c ushr 8) and 255) + delta).coerceIn(0, 255)
                val b = ((c and 255) + delta).coerceIn(0, 255)
                pixels[rowOff + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun boxBlur3Pass(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        if (w < 2 || h < 2 || radius < 1) return
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        blurArgbPixels3Pass(pixels, w, h, radius)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun blurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        val halfDiv = div / 2
        for (y in 0 until h) {
            val rowOff = y * w
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val c = src[rowOff + i.coerceIn(0, w - 1)]
                sa += (c ushr 24) and 255
                sr += (c ushr 16) and 255
                sg += (c ushr 8) and 255
                sb += c and 255
            }
            for (x in 0 until w) {
                dst[rowOff + x] =
                    (((sa + halfDiv) / div) shl 24) or
                        (((sr + halfDiv) / div) shl 16) or
                        (((sg + halfDiv) / div) shl 8) or
                        ((sb + halfDiv) / div)
                val addIdx = rowOff + (x + r + 1).coerceAtMost(w - 1)
                val remIdx = rowOff + (x - r).coerceAtLeast(0)
                val add = src[addIdx]
                val rem = src[remIdx]
                sa += ((add ushr 24) and 255) - ((rem ushr 24) and 255)
                sr += ((add ushr 16) and 255) - ((rem ushr 16) and 255)
                sg += ((add ushr 8) and 255) - ((rem ushr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }

    private fun blurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        val halfDiv = div / 2
        for (x in 0 until w) {
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                sa += (c ushr 24) and 255
                sr += (c ushr 16) and 255
                sg += (c ushr 8) and 255
                sb += c and 255
            }
            for (y in 0 until h) {
                dst[y * w + x] =
                    (((sa + halfDiv) / div) shl 24) or
                        (((sr + halfDiv) / div) shl 16) or
                        (((sg + halfDiv) / div) shl 8) or
                        ((sb + halfDiv) / div)
                val addIdx = (y + r + 1).coerceAtMost(h - 1) * w + x
                val remIdx = (y - r).coerceAtLeast(0) * w + x
                val add = src[addIdx]
                val rem = src[remIdx]
                sa += ((add ushr 24) and 255) - ((rem ushr 24) and 255)
                sr += ((add ushr 16) and 255) - ((rem ushr 16) and 255)
                sg += ((add ushr 8) and 255) - ((rem ushr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }
}

/**
 * Renders the downscaled captured GeckoView snapshot bitmap inside a `HazeState` source
 * for fullscreen overlays (`OmniboxOverlay`, `TabSwitcherScreen`), using a cached
 * pre-blurred bitmap for fullscreen backdrops over a guaranteed non-transparent fallback.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    hazeState: HazeState? = null,
    blurFullScreen: Boolean = false,
    glassEnabled: Boolean = true,
    scrimAlpha: Float? = null,
    grainAlphaOverride: Float? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val rootView = LocalView.current
    val animationsEnabled = rememberAnimationsEnabled()
    val allowBlur = remember(glassEnabled, configuration.uiMode, EtchedThemeTokens.roles) {
        glassEnabled && !isReduceTransparencyOrPowerSave(context)
    }
    val hasSnapshot = snapshot != null && !snapshot.isRecycled && allowBlur
    val effectiveGrainAlpha = (grainAlphaOverride ?: EtchedThemeTokens.colors.glassGrainAlpha).coerceIn(0f, 0.25f)
    val useGpuRenderEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    if (!allowBlur && blurFullScreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        return
    }

    val cachedBlurred = remember(snapshot, blurFullScreen, hasSnapshot, useGpuRenderEffect) {
        if (blurFullScreen && hasSnapshot && !useGpuRenderEffect && snapshot != null) {
            SnapshotBlurCache.get(snapshot)
        } else {
            null
        }
    }
    var blurredBitmap by remember(snapshot, blurFullScreen, hasSnapshot, useGpuRenderEffect) {
        mutableStateOf(cachedBlurred)
    }
    LaunchedEffect(snapshot, blurFullScreen, hasSnapshot, useGpuRenderEffect) {
        if (blurFullScreen && hasSnapshot && !useGpuRenderEffect && snapshot != null && blurredBitmap == null) {
            BgExecutors.io.execute {
                val computed = SnapshotBlurCache.getOrCompute(snapshot)
                if (computed != null) {
                    blurredBitmap = computed
                }
            }
        }
    }
    val fullScreenImage = remember(snapshot, blurredBitmap, blurFullScreen, useGpuRenderEffect) {
        if (!blurFullScreen) null
        else if (useGpuRenderEffect) snapshot?.takeIf { !it.isRecycled }?.asImageBitmap()
        else blurredBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val fullBlurRadiusPx = computeBackdropBlurRadiusPx(
        blurRadiusDp = 34f,
        density = density.density,
        minViewportDimPx = minOf(rootView.width, rootView.height).toFloat(),
    )
    val backdropReady = if (blurFullScreen) fullScreenImage != null else hasSnapshot
    val backdropAlphaState = animateFloatAsState(
        targetValue = if (backdropReady) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) EtchedMotion.BACKDROP_FADE_MS else 0),
        label = "snapshotBlurFade",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (hazeState != null && allowBlur) Modifier.hazeSource(hazeState) else Modifier),
    ) {
        if (blurFullScreen && allowBlur && (fullScreenImage == null || backdropAlphaState.value < 0.99f)) {
            EtchedAmbientBackdrop(hazeState = null)
        }
        if (blurFullScreen && fullScreenImage != null) {
            val fullBlurEffect = remember(useGpuRenderEffect, fullBlurRadiusPx) {
                if (useGpuRenderEffect && fullBlurRadiusPx > 0.5f) {
                    RenderEffect
                        .createBlurEffect(fullBlurRadiusPx, fullBlurRadiusPx, Shader.TileMode.CLAMP)
                        .asComposeRenderEffect()
                } else {
                    null
                }
            }
            Image(
                bitmap = fullScreenImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = backdropAlphaState.value
                        clip = true
                        renderEffect = fullBlurEffect
                    },
            )
            if (shouldRenderBackdropGrain(
                    includeBackdropGrain = true,
                    hasActiveBlur = allowBlur,
                    grainAlpha = effectiveGrainAlpha,
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = backdropAlphaState.value }
                        .glassFilmGrain(effectiveGrainAlpha),
                )
            }
        } else if (!blurFullScreen && hasSnapshot && snapshot != null) {
            val rawImage = remember(snapshot) {
                snapshot.takeIf { !it.isRecycled }?.asImageBitmap()
            }
            if (rawImage != null) {
                Image(
                    bitmap = rawImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = backdropAlphaState.value },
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
