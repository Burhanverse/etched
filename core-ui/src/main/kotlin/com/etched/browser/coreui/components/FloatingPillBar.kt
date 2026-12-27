// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import com.etched.browser.coreui.overlays.AnchoredRectPx
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.FaviconSurfaceKind
import com.etched.browser.engineapi.FaviconUrlPolicy
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TabLoadProgress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 4-pill Smart-Launcher-frosted floating bottom bar matching the Etched concept:
 * `[+]  [ (badge) domain ]  [ [count] ]  [⋮]`
 * with perimeter comet + morphing M3 Expressive LoadingIndicator, bounded rounded spring ripples,
 * and swipe gestures on the center pill.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingPillBar(
    url: String,
    isRestoring: Boolean = false,
    tabCount: Int,
    isSecure: Boolean,
    isLoading: Boolean,
    progress: Int,
    tabId: String = "",
    loadProgress: TabLoadProgress = TabLoadProgress(),
    suppressProgressBar: Boolean = false,
    downloadProgress: Float? = null,
    isPrivate: Boolean,
    activeProfile: com.etched.browser.engineapi.ProfileInfo? = null,
    showProfileIndicator: Boolean = false,
    onLongPressProfiles: (() -> Unit)? = null,
    onTabButtonBoundsChanged: (AnchoredRectPx) -> Unit = {},
    tabButtonFocusRequester: FocusRequester? = null,
    searchEngineName: String = "DuckDuckGo",
    searchEngine: SearchEngine = SearchEngine.BUILT_IN.first(),
    extensions: List<ExtensionInfo> = emptyList(),
    extensionIcons: Map<String, Bitmap> = emptyMap(),
    faviconStateFor: (url: String, isPrivate: Boolean) -> FaviconLoadState = { _, _ -> FaviconLoadState.None },
    hazeState: HazeState?,
    hasHazeSource: Boolean = true,
    backdropSnapshot: android.graphics.Bitmap? = null,
    backdropState: GlassBlurState = GlassBlurState.READY,
    isCroppedBackdrop: Boolean = false,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    onOpenTabSwitcher: () -> Unit,
    onLongPressTabs: () -> Unit,
    onOpenOmnibox: () -> Unit,
    onOpenMenu: () -> Unit,
    onNewTab: () -> Unit,
    onSwipeTab: (Int) -> Unit,
    onPasteAndGo: (String) -> Unit = {},
    onCopyLink: () -> Unit = {},
    isTopToolbar: Boolean = false,
    /** 0 = floating pill, 1 = docked edge-to-edge bar; contents stay composed. */
    dockedFraction: Float = 0f,
    isTranslated: Boolean = false,
    translatedOriginalUrl: String? = null,
    onDragActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val morphFraction = if (isTopToolbar) 0f else dockedFraction.coerceIn(0f, 1f)
    val circleGlassAlpha = DockedBarGeometry.circleGlassAlpha(morphFraction)
    val barDensity = LocalDensity.current
    val navBottomDp = with(barDensity) { WindowInsets.navigationBars.getBottom(barDensity).toDp() }

    val animationsEnabled = rememberAnimationsEnabled()
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cometPalette = remember(primary, secondary, tertiary, isDarkTheme) {
        PillProgressRingGeometry.boostCometPalette(
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
            isDark = isDarkTheme,
        )
    }
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
        androidx.compose.ui.unit.LayoutDirection.Rtl

    val effectiveProgress = remember(loadProgress, isLoading, progress) {
        when {
            loadProgress.generation > 0L || loadProgress.phase != LoadProgressPhase.IDLE -> loadProgress
            isLoading -> TabLoadProgress(
                phase = LoadProgressPhase.LOADING,
                progress = progress.coerceIn(8, 99),
                visible = true,
            )
            else -> TabLoadProgress()
        }
    }
    val showLoaderIndicator = !suppressProgressBar && effectiveProgress.phase == LoadProgressPhase.LOADING
    val isRingActive = effectiveProgress.phase != LoadProgressPhase.IDLE

    val displayProgress = remember(tabId) {
        mutableFloatStateOf(
            PillProgressRingGeometry.initialVisualProgress(
                effectiveProgress,
                android.os.SystemClock.elapsedRealtime(),
            ),
        )
    }
    val barAlpha = remember(tabId) {
        mutableFloatStateOf(PillProgressRingGeometry.initialVisualAlpha(effectiveProgress))
    }
    val lastGeneration = remember(tabId) { mutableLongStateOf(effectiveProgress.generation) }
    val latestRealProgress by rememberUpdatedState(effectiveProgress.progress)
    val latestStartedAtMs by rememberUpdatedState(effectiveProgress.startedAtMs)
    val latestBriefFinish by rememberUpdatedState(effectiveProgress.isBriefFinish)
    val latestSuppressProgressBar by rememberUpdatedState(suppressProgressBar)

    LaunchedEffect(tabId, effectiveProgress.progress, animationsEnabled) {
        if (!animationsEnabled && effectiveProgress.phase == LoadProgressPhase.LOADING) {
            val target = (effectiveProgress.progress / 100f).coerceIn(0.08f, 0.99f)
            displayProgress.floatValue = maxOf(displayProgress.floatValue, target)
        }
    }

    LaunchedEffect(
        tabId,
        effectiveProgress.phase,
        effectiveProgress.generation,
        animationsEnabled,
    ) {
        when (effectiveProgress.phase) {
            LoadProgressPhase.IDLE -> {
                lastGeneration.longValue = effectiveProgress.generation
                barAlpha.floatValue = 0f
                displayProgress.floatValue = 0f
            }
            LoadProgressPhase.LOADING -> {
                val isNewNav = effectiveProgress.generation != lastGeneration.longValue
                lastGeneration.longValue = effectiveProgress.generation
                if (isNewNav) {
                    displayProgress.floatValue = 0.08f
                }
                barAlpha.floatValue = 1f
                if (!animationsEnabled) {
                    displayProgress.floatValue = maxOf(
                        displayProgress.floatValue,
                        (latestRealProgress / 100f).coerceIn(0.08f, 0.99f),
                    )
                } else {
                    var lastFrameNanos = 0L
                    while (true) {
                        withFrameNanos { frameNanos ->
                            val dtSec = if (lastFrameNanos == 0L) {
                                0.016f
                            } else {
                                ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                            }
                            lastFrameNanos = frameNanos
                            val elapsed = if (latestStartedAtMs > 0L) {
                                (android.os.SystemClock.elapsedRealtime() - latestStartedAtMs).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                            val target = PillProgressRingGeometry.loadingTargetProgress(
                                realProgress = latestRealProgress,
                                elapsedMs = elapsed,
                            )
                            displayProgress.floatValue = PillProgressRingGeometry.stepSmoothProgress(
                                current = displayProgress.floatValue,
                                target = target,
                                dtSec = dtSec,
                            )
                        }
                    }
                }
            }
            LoadProgressPhase.FINISHING -> {
                lastGeneration.longValue = effectiveProgress.generation
                if (!animationsEnabled) {
                    barAlpha.floatValue = 0f
                    displayProgress.floatValue = 0f
                } else if (latestBriefFinish) {
                    barAlpha.floatValue = 1f
                    animate(
                        initialValue = displayProgress.floatValue,
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 70, easing = FastOutSlowInEasing),
                    ) { v, _ -> displayProgress.floatValue = v }
                    animate(
                        initialValue = barAlpha.floatValue,
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 80),
                    ) { v, _ -> barAlpha.floatValue = v }
                    displayProgress.floatValue = 0f
                } else {
                    barAlpha.floatValue = 1f
                    animate(
                        initialValue = displayProgress.floatValue,
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                    ) { v, _ -> displayProgress.floatValue = v }
                    delay(200L)
                    animate(
                        initialValue = barAlpha.floatValue,
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 180),
                    ) { v, _ -> barAlpha.floatValue = v }
                    displayProgress.floatValue = 0f
                }
            }
            LoadProgressPhase.CANCELLING -> {
                lastGeneration.longValue = effectiveProgress.generation
                if (animationsEnabled && barAlpha.floatValue > 0.01f) {
                    animate(
                        initialValue = barAlpha.floatValue,
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 200),
                    ) { v, _ -> barAlpha.floatValue = v }
                } else {
                    barAlpha.floatValue = 0f
                }
                displayProgress.floatValue = 0f
            }
        }
    }
    val milestonePercent = when {
        effectiveProgress.phase == LoadProgressPhase.FINISHING -> 100
        effectiveProgress.phase != LoadProgressPhase.LOADING -> 0
        effectiveProgress.progress >= 75 -> 75
        effectiveProgress.progress >= 50 -> 50
        effectiveProgress.progress >= 25 -> 25
        else -> 0
    }

    val outlinePath = remember { android.graphics.Path() }
    val chunkPath = remember { android.graphics.Path() }
    val pathMeasure = remember { android.graphics.PathMeasure() }
    val posBuf = remember { FloatArray(2) }
    val headMatrix = remember { Matrix() }

    val indicatorMode = PillProgressRingGeometry.resolveIndicatorMode(isTopToolbar, morphFraction)
    val isFinishingPhase = effectiveProgress.phase == LoadProgressPhase.FINISHING
    val progressRingModifier = if (
        isRingActive &&
        indicatorMode == PillProgressRingGeometry.PillProgressIndicatorMode.FLOATING_RING
    ) {
        Modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val inset = 0.85.dp.toPx()
            val r = (h / 2f - inset).coerceAtLeast(1f)
            val left = inset
            val top = inset
            val right = (w - inset).coerceAtLeast(left + 2f * r)
            val bottom = (h - inset).coerceAtLeast(top + 2f * r)

            // Build closed capsule path starting at exact top-center, clockwise.
            outlinePath.reset()
            outlinePath.moveTo(w / 2f, top)
            outlinePath.lineTo(right - r, top)
            outlinePath.arcTo(right - 2f * r, top, right, bottom, -90f, 180f, false)
            outlinePath.lineTo(left + r, bottom)
            outlinePath.arcTo(left, top, left + 2f * r, bottom, 90f, 180f, false)
            outlinePath.close()

            pathMeasure.setPath(outlinePath, true)
            val totalLen = pathMeasure.length

            val auraBlurPx = 6.5.dp.toPx()
            val auraMinPx = 1.8.dp.toPx()
            val auraMaxPx = 4.4.dp.toPx()
            val coreMinPx = 0.85.dp.toPx()
            val coreMaxPx = 1.85.dp.toPx()
            val headGlowRadiusPx = 13.dp.toPx()
            val headBeadRadiusPx = 1.35.dp.toPx()

            val auraPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                maskFilter = BlurMaskFilter(auraBlurPx, BlurMaskFilter.Blur.NORMAL)
            }
            val corePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.BUTT
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
            val headGlowShader = RadialGradient(
                0f,
                0f,
                headGlowRadiusPx,
                intArrayOf(
                    cometPalette.headGlow.copy(alpha = 0.78f).toArgb(),
                    cometPalette.aura.copy(alpha = 0.36f).toArgb(),
                    cometPalette.aura.copy(alpha = 0.10f).toArgb(),
                    cometPalette.aura.copy(alpha = 0f).toArgb(),
                ),
                floatArrayOf(0f, 0.32f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
            val headGlowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.FILL
                shader = headGlowShader
            }
            val headDotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.FILL
                color = cometPalette.headCore.toArgb()
            }
            val auraChunks = 16
            val coreChunks = 28

            onDrawBehind {
                val alpha = if (latestSuppressProgressBar) 0f else barAlpha.floatValue.coerceIn(0f, 1f)
                val p = displayProgress.floatValue.coerceIn(0f, 1f)
                if (alpha <= 0.001f || totalLen <= 1f) return@onDrawBehind

                val frac = PillProgressRingGeometry.segmentFraction(p, isFinishingPhase)
                val arcLen = (totalLen * frac).coerceIn(0f, totalLen)
                if (arcLen <= 0.5f) return@onDrawBehind

                val close = PillProgressRingGeometry.closingBlend(p, isFinishingPhase)
                val canvas = drawContext.canvas.nativeCanvas
                if (isRtl) {
                    canvas.save()
                    canvas.scale(-1f, 1f, w / 2f, h / 2f)
                }

                // Pass 1: Soft outer Gaussian aura, strongest toward the head.
                for (i in 0 until auraChunks) {
                    val u0 = i.toFloat() / auraChunks
                    val u1 = (i + 1).toFloat() / auraChunks
                    val uMid = (u0 + u1) * 0.5f
                    val a = PillProgressRingGeometry.cometAuraAlpha(uMid, p, isFinishingPhase, isDarkTheme) * alpha
                    if (a <= 0.003f) continue
                    val segStart = u0 * arcLen
                    val segEnd = (u1 * arcLen + 0.5f).coerceAtMost(arcLen)
                    chunkPath.reset()
                    if (pathMeasure.getSegment(segStart, segEnd, chunkPath, true)) {
                        val c = if (uMid < 0.55f) {
                            lerp(cometPalette.tail, cometPalette.mid, uMid / 0.55f)
                        } else {
                            lerp(cometPalette.mid, cometPalette.aura, (uMid - 0.55f) / 0.45f)
                        }
                        auraPaint.color = c.toArgb()
                        auraPaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
                        auraPaint.strokeWidth = auraMinPx + (auraMaxPx - auraMinPx) * (uMid + close * (1f - uMid))
                        canvas.drawPath(chunkPath, auraPaint)
                    }
                }

                // Pass 2: Thin vivid core with smooth transparent tail fade and zero seam at 100%.
                for (i in 0 until coreChunks) {
                    val u0 = i.toFloat() / coreChunks
                    val u1 = (i + 1).toFloat() / coreChunks
                    val uMid = (u0 + u1) * 0.5f
                    val a = PillProgressRingGeometry.cometCoreAlpha(uMid, p, isFinishingPhase) * alpha
                    if (a <= 0.003f) continue
                    val segStart = u0 * arcLen
                    val segEnd = (u1 * arcLen + 0.6f).coerceAtMost(arcLen)
                    chunkPath.reset()
                    if (pathMeasure.getSegment(segStart, segEnd, chunkPath, true)) {
                        val c = if (uMid < 0.55f) {
                            lerp(cometPalette.tail, cometPalette.mid, uMid / 0.55f)
                        } else {
                            lerp(cometPalette.mid, cometPalette.headCore, (uMid - 0.55f) / 0.45f)
                        }
                        corePaint.color = c.toArgb()
                        corePaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
                        val widthFactor = uMid + close * (0.9f - uMid)
                        corePaint.strokeWidth = coreMinPx + (coreMaxPx - coreMinPx) * widthFactor
                        canvas.drawPath(chunkPath, corePaint)
                    }
                }

                // Pass 3: Bright rounded comet head + radial aura bloom at the progress tip.
                val headFade = (1f - close) * alpha
                if (headFade > 0.01f && pathMeasure.getPosTan(arcLen, posBuf, null)) {
                    val tipX = posBuf[0]
                    val tipY = posBuf[1]
                    headMatrix.setTranslate(tipX, tipY)
                    headGlowShader.setLocalMatrix(headMatrix)
                    headGlowPaint.alpha = ((if (isDarkTheme) 0.92f else 0.72f) * headFade * 255f).toInt().coerceIn(0, 255)
                    canvas.drawCircle(tipX, tipY, headGlowRadiusPx, headGlowPaint)

                    headDotPaint.alpha = (headFade * 255f).toInt().coerceIn(0, 255)
                    canvas.drawCircle(tipX, tipY, headBeadRadiusPx, headDotPaint)
                }

                if (isRtl) {
                    canvas.restore()
                }
            }
        }
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // Docked glass: one full-width surface behind the same controls,
        // crossfading in as the per-control circle glass dissolves.
        if (morphFraction > 0.001f && !isTopToolbar) {
            val topCorner = DockedBarGeometry.topCornerDp(morphFraction).dp
            val bottomCorner = DockedBarGeometry.bottomCornerDp(morphFraction).dp
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = RoundedCornerShape(
                    topStart = topCorner,
                    topEnd = topCorner,
                    bottomStart = bottomCorner,
                    bottomEnd = bottomCorner,
                ),
                hasHazeSource = hasHazeSource,
                backdropSnapshot = backdropSnapshot,
                backdropState = backdropState,
                isCroppedBackdrop = isCroppedBackdrop,
                blurRadius = 40.dp,
                elevated = true,
                shadowYOffset = DockedBarGeometry.shadowYOffsetDp(morphFraction).dp,
                // Stronger tint floor from the neutral role surface so the
                // dock separates from translucent page footers; elements
                // above keep their own glass one elevation step up.
                tintOverride = MaterialTheme.colorScheme.surfaceContainerHigh,
                tintAlphaOverride = DockedBarGeometry.DOCK_TINT_ALPHA,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(DockedBarGeometry.glassHeightDp(morphFraction, navBottomDp.value).dp)
                    .graphicsLayer { alpha = DockedBarGeometry.barGlassAlpha(morphFraction) },
            ) {}
        }
        if (isRingActive &&
            indicatorMode == PillProgressRingGeometry.PillProgressIndicatorMode.DOCKED_EDGE
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(24.dp)
                    .offset(y = (-12).dp)
                    .drawWithCache {
                        val y = size.height / 2f
                        val auraBlurPx = 6.5.dp.toPx()
                        val auraMinPx = 1.8.dp.toPx()
                        val auraMaxPx = 4.4.dp.toPx()
                        val coreMinPx = 0.85.dp.toPx()
                        val coreMaxPx = 1.85.dp.toPx()
                        val headGlowRadiusPx = 13.dp.toPx()
                        val headBeadRadiusPx = 1.35.dp.toPx()
                        val auraPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE
                            strokeCap = android.graphics.Paint.Cap.ROUND
                            maskFilter = BlurMaskFilter(auraBlurPx, BlurMaskFilter.Blur.NORMAL)
                        }
                        val corePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE
                            strokeCap = android.graphics.Paint.Cap.BUTT
                        }
                        val headGlowShader = RadialGradient(
                            0f,
                            0f,
                            headGlowRadiusPx,
                            intArrayOf(
                                cometPalette.headGlow.copy(alpha = 0.78f).toArgb(),
                                cometPalette.aura.copy(alpha = 0.36f).toArgb(),
                                cometPalette.aura.copy(alpha = 0.10f).toArgb(),
                                cometPalette.aura.copy(alpha = 0f).toArgb(),
                            ),
                            floatArrayOf(0f, 0.32f, 0.68f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                        val headGlowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.FILL
                            shader = headGlowShader
                        }
                        val headDotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.FILL
                            color = cometPalette.headCore.toArgb()
                        }
                        val auraChunks = 16
                        val coreChunks = 28

                        onDrawBehind {
                            val dockAlpha = if (latestSuppressProgressBar) 0f else barAlpha.floatValue.coerceIn(0f, 1f)
                            val p = displayProgress.floatValue.coerceIn(0f, 1f)
                            if (dockAlpha <= 0.001f) return@onDrawBehind
                            val edge = PillProgressRingGeometry.computeDockedEdge(
                                width = size.width,
                                progress = p,
                                isFinishing = isFinishingPhase,
                                isRtl = isRtl,
                            )
                            val span = edge.fillEnd - edge.fillStart
                            if (span <= 0.5f) return@onDrawBehind

                            val close = PillProgressRingGeometry.closingBlend(p, isFinishingPhase)
                            val canvas = drawContext.canvas.nativeCanvas
                            val tailX = if (isRtl) edge.fillEnd else edge.fillStart
                            val tipX = if (isRtl) edge.fillStart else edge.fillEnd
                            val dir = if (isRtl) -1f else 1f

                            for (i in 0 until auraChunks) {
                                val u0 = i.toFloat() / auraChunks
                                val u1 = (i + 1).toFloat() / auraChunks
                                val uMid = (u0 + u1) * 0.5f
                                val a = PillProgressRingGeometry.cometAuraAlpha(uMid, p, isFinishingPhase, isDarkTheme) * dockAlpha
                                if (a <= 0.003f) continue
                                val c = if (uMid < 0.55f) {
                                    lerp(cometPalette.tail, cometPalette.mid, uMid / 0.55f)
                                } else {
                                    lerp(cometPalette.mid, cometPalette.aura, (uMid - 0.55f) / 0.45f)
                                }
                                auraPaint.color = c.toArgb()
                                auraPaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
                                auraPaint.strokeWidth = auraMinPx + (auraMaxPx - auraMinPx) * (uMid + close * (1f - uMid))
                                val x0 = tailX + dir * (u0 * span)
                                val x1 = tailX + dir * (u1 * span)
                                canvas.drawLine(x0, y, x1, y, auraPaint)
                            }

                            for (i in 0 until coreChunks) {
                                val u0 = i.toFloat() / coreChunks
                                val u1 = (i + 1).toFloat() / coreChunks
                                val uMid = (u0 + u1) * 0.5f
                                val a = PillProgressRingGeometry.cometCoreAlpha(uMid, p, isFinishingPhase) * dockAlpha
                                if (a <= 0.003f) continue
                                val c = if (uMid < 0.55f) {
                                    lerp(cometPalette.tail, cometPalette.mid, uMid / 0.55f)
                                } else {
                                    lerp(cometPalette.mid, cometPalette.headCore, (uMid - 0.55f) / 0.45f)
                                }
                                corePaint.color = c.toArgb()
                                corePaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
                                val widthFactor = uMid + close * (0.9f - uMid)
                                corePaint.strokeWidth = coreMinPx + (coreMaxPx - coreMinPx) * widthFactor
                                val x0 = tailX + dir * (u0 * span)
                                val x1 = tailX + dir * (u1 * span)
                                canvas.drawLine(x0, y, x1, y, corePaint)
                            }

                            val headFade = (1f - close) * dockAlpha
                            if (headFade > 0.01f) {
                                headMatrix.setTranslate(tipX, y)
                                headGlowShader.setLocalMatrix(headMatrix)
                                headGlowPaint.alpha = ((if (isDarkTheme) 0.92f else 0.72f) * headFade * 255f).toInt().coerceIn(0, 255)
                                canvas.drawCircle(tipX, y, headGlowRadiusPx, headGlowPaint)

                                headDotPaint.alpha = (headFade * 255f).toInt().coerceIn(0, 255)
                                canvas.drawCircle(tipX, y, headBeadRadiusPx, headDotPaint)
                            }
                        }
                    },
            )
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!isTopToolbar) {
                Spacer(Modifier.layout { measurable, constraints ->
                    val h = (DockedBarGeometry.topPaddingDp(morphFraction) * density).toInt().coerceAtLeast(0)
                    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(p.width, h) { p.place(0, 0) }
                })
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = DockedBarGeometry.sideMarginDp(morphFraction).dp,
                        top = if (isTopToolbar) 10.dp else 0.dp,
                        end = DockedBarGeometry.sideMarginDp(morphFraction).dp,
                        bottom = if (isTopToolbar) 10.dp else 0.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
        // 1. Far Left: New Tab (+)
        Box(modifier = Modifier.size(48.dp)) {
            if (circleGlassAlpha > 0.001f) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    hasHazeSource = hasHazeSource,
                    backdropSnapshot = backdropSnapshot,
                    backdropState = backdropState,
                    isCroppedBackdrop = isCroppedBackdrop,
                    blurRadius = 38.dp,
                    elevated = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = circleGlassAlpha },
                ) {}
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .etchedCombinedClickable(
                        shape = CircleShape,
                        onClick = onNewTab,
                        onClickLabel = "New Tab",
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_ADD,
                    contentDescription = "New Tab",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // 2. Center: High-frost URL / Search Pill with nested initial badge + perimeter comet
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val horizontalThresholdPx = with(density) { 42.dp.toPx() }
        val verticalThresholdPx = with(density) { 30.dp.toPx() }
        val maxDragVisualX = with(density) { 18.dp.toPx() }
        val maxDragVisualY = with(density) { 12.dp.toPx() }
        val pillOffsetX = remember { Animatable(0f) }
        val pillOffsetY = remember { Animatable(0f) }
        val currentOnSwipeTab by rememberUpdatedState(onSwipeTab)
        val currentOnDragActiveChanged by rememberUpdatedState(onDragActiveChanged)
        val currentOnOpenTabSwitcher by rememberUpdatedState(onOpenTabSwitcher)
        val currentOnOpenMenu by rememberUpdatedState(onOpenMenu)
        var dragX by remember { mutableFloatStateOf(0f) }
        var dragY by remember { mutableFloatStateOf(0f) }

        val context = LocalContext.current
        var showPillContextMenu by remember { mutableStateOf(false) }
        var clipboardText by remember { mutableStateOf<String?>(null) }
        val effectiveUrl = translatedOriginalUrl?.takeIf { it.isNotBlank() } ?: url
        val isStartPage = !isRestoring && effectiveUrl == "about:blank"
        val compactDisplay = remember(effectiveUrl, extensions) { UrlParser.formatCompactDisplay(effectiveUrl, extensions) }
        val host = if (isRestoring || isStartPage) "" else compactDisplay.primaryText
        val extIcon = compactDisplay.extensionId?.let { extensionIcons[it] }
        val badgeLetter = remember(effectiveUrl, searchEngineName, host) {
            val source = if (isStartPage) searchEngineName else host
            source.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "E"
        }
        val surfaceKind = remember(effectiveUrl) { FaviconUrlPolicy.classifySurface(effectiveUrl) }
        val currentOriginKey = remember(effectiveUrl, isStartPage, searchEngine.id) {
            when {
                isStartPage -> FaviconUrlPolicy.searchEngineIconUrl(searchEngine)?.let { FaviconUrlPolicy.originKey(it) }
                surfaceKind == FaviconSurfaceKind.WEB -> FaviconUrlPolicy.originKey(effectiveUrl)
                else -> null
            }
        }
        var lastOriginKey by remember { mutableStateOf<String?>(null) }
        var lastReadyState by remember { mutableStateOf<FaviconLoadState.Ready?>(null) }
        val liveFaviconState = when {
            isStartPage && !isPrivate -> {
                val engineUrl = FaviconUrlPolicy.searchEngineIconUrl(searchEngine)
                if (engineUrl != null) faviconStateFor(engineUrl, false) else FaviconLoadState.None
            }
            surfaceKind == FaviconSurfaceKind.WEB -> faviconStateFor(effectiveUrl, isPrivate)
            else -> FaviconLoadState.None
        }
        val cachedReady = lastReadyState
        val effectiveFaviconState = if (liveFaviconState is FaviconLoadState.Ready) {
            lastOriginKey = currentOriginKey
            lastReadyState = liveFaviconState
            liveFaviconState
        } else if (currentOriginKey != null && currentOriginKey == lastOriginKey && cachedReady != null) {
            cachedReady
        } else {
            if (currentOriginKey != lastOriginKey) {
                lastOriginKey = currentOriginKey
                lastReadyState = null
            }
            liveFaviconState
        }
        val chipBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)

        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                            currentOnDragActiveChanged(true)
                        },
                        onDrag = { _, amount ->
                            dragX += amount.x
                            dragY += amount.y
                            scope.launch {
                                if (abs(dragX) >= abs(dragY)) {
                                    pillOffsetX.snapTo((dragX * 0.22f).coerceIn(-maxDragVisualX, maxDragVisualX))
                                    pillOffsetY.snapTo(0f)
                                } else {
                                    pillOffsetY.snapTo((dragY * 0.22f).coerceIn(-maxDragVisualY, maxDragVisualY))
                                    pillOffsetX.snapTo(0f)
                                }
                            }
                        },
                        onDragEnd = {
                            val dx = dragX
                            val dy = dragY
                            dragX = 0f
                            dragY = 0f
                            currentOnDragActiveChanged(false)
                            scope.launch {
                                pillOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            scope.launch {
                                pillOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            when {
                                abs(dx) > horizontalThresholdPx && abs(dx) >= abs(dy) -> {
                                    currentOnSwipeTab(if (dx < 0) 1 else -1)
                                }
                                dy < -verticalThresholdPx && abs(dy) > abs(dx) -> currentOnOpenTabSwitcher()
                                dy > verticalThresholdPx && abs(dy) > abs(dx) -> currentOnOpenMenu()
                            }
                        },
                        onDragCancel = {
                            dragX = 0f
                            dragY = 0f
                            currentOnDragActiveChanged(false)
                            scope.launch {
                                pillOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                            scope.launch {
                                pillOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                        },
                    )
                },
        ) {
        if (circleGlassAlpha > 0.001f) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = CircleShape,
                hasHazeSource = hasHazeSource,
                backdropSnapshot = backdropSnapshot,
                backdropState = backdropState,
                isCroppedBackdrop = isCroppedBackdrop,
                blurRadius = 40.dp,
                elevated = true,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = circleGlassAlpha
                        translationX = pillOffsetX.value
                        translationY = pillOffsetY.value
                    },
            ) {}
        }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .etchedCombinedClickable(
                        shape = CircleShape,
                        onClick = onOpenOmnibox,
                        onLongClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                ?.takeIf { it.isNotBlank() }
                            clipboardText = clip
                            if (clip != null || !isStartPage) {
                                showPillContextMenu = true
                            }
                        },
                        onClickLabel = "Search or enter URL",
                        onLongClickLabel = "Address bar actions",
                    )
                    .padding(start = 6.dp, end = 14.dp)
                    .graphicsLayer {
                        translationX = pillOffsetX.value
                        translationY = pillOffsetY.value
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(targetState = showLoaderIndicator, label = "pillLoaderMorph") { loading ->
                        if (loading) {
                            LoadingIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (isRestoring) {
                            SolarIcon(
                                icon = SolarIcons.SEARCH,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (isStartPage && isPrivate) {
                            SolarIcon(
                                icon = SolarIcons.PRIVATE,
                                contentDescription = "Private tab",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (isStartPage) {
                            FaviconImage(
                                state = effectiveFaviconState,
                                size = 22.dp,
                                chipBackgroundColor = chipBg,
                                animationsEnabled = animationsEnabled,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.SEARCH,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else if (!isRestoring && compactDisplay.isExtensionPage) {
                            if (extIcon != null && !extIcon.isRecycled) {
                                Image(
                                    bitmap = extIcon.asImageBitmap(),
                                    contentDescription = compactDisplay.primaryText,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(22.dp).clip(CircleShape),
                                )
                            } else {
                                SolarIcon(
                                    icon = SolarIcons.EXTENSIONS,
                                    contentDescription = "Extension page",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else if (surfaceKind == FaviconSurfaceKind.DOCUMENT) {
                            SolarIcon(
                                icon = SolarIcons.COPY,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (surfaceKind == FaviconSurfaceKind.IP_OR_LOCALHOST) {
                            SolarIcon(
                                icon = SolarIcons.GLOBE,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (surfaceKind == FaviconSurfaceKind.INTERNAL) {
                            SolarIcon(
                                icon = SolarIcons.INFO,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            FaviconImage(
                                state = effectiveFaviconState,
                                size = 22.dp,
                                chipBackgroundColor = chipBg,
                                animationsEnabled = animationsEnabled,
                            ) {
                                if (isPrivate) {
                                    SolarIcon(
                                        icon = SolarIcons.PRIVATE,
                                        contentDescription = "Private tab",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Text(
                                        text = badgeLetter,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                        ),
                                        color = if (isSecure) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                if (!isStartPage && !isSecure && !compactDisplay.isExtensionPage && !url.startsWith("about:", ignoreCase = true)) {
                    SolarIcon(
                        icon = SolarIcons.BROKEN_SHIELD,
                        contentDescription = "Not secure",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (compactDisplay.isExtensionPage) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = compactDisplay.primaryText,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = compactDisplay.secondaryIndicator ?: "Extension page",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (!isStartPage && isTranslated) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Translated",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = if (isStartPage) "Search $searchEngineName" else host,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (isStartPage) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (isRingActive &&
                indicatorMode == PillProgressRingGeometry.PillProgressIndicatorMode.FLOATING_RING
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            translationX = pillOffsetX.value
                            translationY = pillOffsetY.value
                        }
                        .then(progressRingModifier),
                )
            }
            if (isRingActive && milestonePercent > 0) {
                Box(
                    modifier = Modifier
                        .size(0.dp)
                        .semantics {
                            liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                            stateDescription = if (milestonePercent >= 100) {
                                "Page loaded"
                            } else {
                                "Loading $milestonePercent%"
                            }
                        },
                )
            }
            if (showPillContextMenu) {
                val menuItems = buildList {
                    clipboardText?.let { clip ->
                        add(
                            EtchedMenuOption(
                                id = "paste_and_go",
                                label = "Paste and go",
                                icon = SolarIcons.LINEAR_FORWARD,
                                onClick = {
                                    showPillContextMenu = false
                                    val classified = UrlParser.classify(
                                        clip,
                                        com.etched.browser.engineapi.SearchEngine.BUILT_IN.first(),
                                        com.etched.browser.engineapi.InputSource.PASTE_AND_GO,
                                    )
                                    if (classified !is com.etched.browser.engineapi.UrlClassification.Blocked) {
                                        onPasteAndGo(clip)
                                    }
                                },
                            ),
                        )
                    }
                    if (!isStartPage) {
                        add(
                            EtchedMenuOption(
                                id = "copy_link",
                                label = "Copy link",
                                icon = SolarIcons.COPY,
                                onClick = {
                                    showPillContextMenu = false
                                    onCopyLink()
                                },
                            ),
                        )
                    }
                }
                if (menuItems.isNotEmpty()) {
                    EtchedAnchoredMenu(
                        expanded = true,
                        items = menuItems,
                        alignment = Alignment.BottomCenter,
                        onDismiss = { showPillContextMenu = false },
                    )
                }
            }
        // Thin download progress hugging the pill bottom (transform only; no relayout,
        // no haze/tint disturbance). Null when no transfer is active.
        if (downloadProgress != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .graphicsLayer {
                        scaleX = downloadProgress.coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
            )
        }
        }

        // 3. Right-of-center: Tab Count Pill ([1]) with optional non-Default profile tint & corner badge
        Box(
            modifier = Modifier.size(48.dp)
                .onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    onTabButtonBoundsChanged(AnchoredRectPx(b.left, b.top, b.right, b.bottom))
                },
        ) {
            if (circleGlassAlpha > 0.001f) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    hasHazeSource = hasHazeSource,
                    backdropSnapshot = backdropSnapshot,
                    backdropState = backdropState,
                    isCroppedBackdrop = isCroppedBackdrop,
                    blurRadius = 38.dp,
                    elevated = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = circleGlassAlpha },
                ) {}
            }
            val tabCountLabel = tabCount.coerceAtLeast(1)
            val badgeProfile = if (showProfileIndicator && !isPrivate && activeProfile != null && !activeProfile.isDefault) {
                activeProfile
            } else {
                null
            }
            val profilePalette = com.etched.browser.coreui.screens.profileAccentColors()
            val surfaceIsDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val counterTint = if (badgeProfile != null) {
                val (rawBg, rawFg) = profilePalette[badgeProfile.colorIndex.mod(profilePalette.size)]
                val bgLum = rawBg.luminance()
                val highContrast = if (surfaceIsDark) {
                    if (bgLum >= 0.28f) rawBg else rawFg
                } else {
                    if (bgLum <= 0.55f) rawBg else rawFg
                }
                highContrast
            } else {
                MaterialTheme.colorScheme.primary
            }
            val counterDescription = if (badgeProfile != null) {
                "Tabs, $tabCountLabel, profile ${badgeProfile.name}"
            } else {
                "$tabCountLabel open tabs"
            }
            val longClickAction = onLongPressProfiles ?: onLongPressTabs
            val longClickLabel = if (onLongPressProfiles != null) "Switch profile" else "Reopen closed tab"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (tabButtonFocusRequester != null) Modifier.focusRequester(tabButtonFocusRequester) else Modifier)
                    .semantics(mergeDescendants = true) {
                        contentDescription = counterDescription
                    }
                    .etchedCombinedClickable(
                        shape = CircleShape,
                        onClick = onOpenTabSwitcher,
                        onLongClick = longClickAction,
                        onClickLabel = "Open Tabs",
                        onLongClickLabel = longClickLabel,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_TABS,
                    contentDescription = null,
                    tint = counterTint,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = tabCountLabel.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    ),
                    color = if (badgeProfile != null) counterTint else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (badgeProfile != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .zIndex(1f),
                ) {
                    com.etched.browser.coreui.screens.ProfileAvatar(
                        profile = badgeProfile,
                        size = 17.dp,
                    )
                }
            }
        }

        // 4. Far Right: Vertical Menu Pill (⋮)
        Box(modifier = Modifier.size(48.dp)) {
            if (circleGlassAlpha > 0.001f) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = CircleShape,
                    hasHazeSource = hasHazeSource,
                    backdropSnapshot = backdropSnapshot,
                    backdropState = backdropState,
                    isCroppedBackdrop = isCroppedBackdrop,
                    blurRadius = 38.dp,
                    elevated = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = circleGlassAlpha },
                ) {}
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .etchedClickable(
                        shape = CircleShape,
                        onClickLabel = "Command sheet",
                        onClick = onOpenMenu,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = SolarIcons.OUTLINE_MENU_VERTICAL,
                    contentDescription = "Command sheet",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
            } // Row
            if (isTopToolbar) {
                Spacer(Modifier.height(navBottomDp))
            } else {
                // Inside the docked glass (extends behind the system bar),
                // then the floating external spacer below it.
                Spacer(Modifier.layout { measurable, constraints ->
                    val h = (DockedBarGeometry.bottomPaddingDp(morphFraction) * density).toInt().coerceAtLeast(0)
                    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(p.width, h) { p.place(0, 0) }
                })
                Spacer(Modifier.layout { measurable, constraints ->
                    val h = (navBottomDp.toPx() * morphFraction).toInt().coerceAtLeast(0)
                    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(p.width, h) { p.place(0, 0) }
                })
                Spacer(Modifier.layout { measurable, constraints ->
                    val h = (DockedBarGeometry.externalBottomSpacerDp(morphFraction, navBottomDp.value) * density)
                        .toInt()
                        .coerceAtLeast(0)
                    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(p.width, h) { p.place(0, 0) }
                })
            }
        } // Column
    } // Box
}

sealed interface PillTabSwipeAction {
    data class SelectTab(val tabId: String) : PillTabSwipeAction
    data object OpenNewTab : PillTabSwipeAction
    data object None : PillTabSwipeAction
}

/**
 * Resolves a horizontal swipe on the pill bar without wrapping around:
 * - Swipe right (`delta < 0`): previous tab, or [PillTabSwipeAction.None] at the first tab.
 * - Swipe left (`delta > 0`): next tab, or [PillTabSwipeAction.OpenNewTab] past the last tab.
 */
fun resolvePillTabSwipe(
    tabIds: List<String>,
    selectedTabId: String?,
    delta: Int,
): PillTabSwipeAction {
    if (delta == 0) return PillTabSwipeAction.None
    val currentIndex = tabIds.indexOfFirst { it == selectedTabId }.let { idx ->
        if (idx >= 0) idx else if (tabIds.isNotEmpty()) 0 else -1
    }
    return when {
        delta < 0 -> {
            if (currentIndex > 0) {
                PillTabSwipeAction.SelectTab(tabIds[currentIndex - 1])
            } else {
                PillTabSwipeAction.None
            }
        }
        else -> {
            if (currentIndex >= 0 && currentIndex + 1 < tabIds.size) {
                PillTabSwipeAction.SelectTab(tabIds[currentIndex + 1])
            } else {
                PillTabSwipeAction.OpenNewTab
            }
        }
    }
}
