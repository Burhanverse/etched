// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Motion choreography and layout geometry adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, 1a046ed6), GPL-3.0

package com.etched.browser.coreui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.browser.NewTabBehavior
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.OnboardingDemoPalette
import com.etched.browser.engineapi.CookieBannerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal const val MOCK_W = 400f
internal const val MOCK_H = 620f
private const val SCREEN_CORNER = 44f
private const val DRAWER_TRAVEL = MOCK_W * DrawerMotion.WidthShare
private const val DEMO_CARD_WIDTH = 316f
private const val SCREEN_SPAN = 520f
private const val SHEET_TOP = 52f
private const val SHEET_HEIGHT = MOCK_H - SHEET_TOP

private object DemoMetrics {
    val MockIconSmall = EtchedUiTokens.InlineIndicatorSize
    val MockIconCompact = EtchedUiTokens.SmallControlIconSize
    val MockIconMedium = EtchedUiTokens.MediumControlIconSize
    val MockIconLarge = EtchedUiTokens.LargeControlIconSize
    val MockIconPlayHero = 26.dp
    val MockPillHeight = 54.dp
    val MockTileSize = 52.dp
    val MockSearchTileHeight = 50.dp
    val MockPanelChipSize = 38.dp
    val MockPeekActionSize = 46.dp
    val MockLogoInnerSize = EtchedUiTokens.AppIconTileSize
    val MockKeyHeight = 36.dp
    val MockBottomKeyHeight = 38.dp
    val MockAvatarSmall = 38.dp
    val MockAvatarMedium = EtchedUiTokens.AppIconTileSize
    val MockAdThumb = EtchedUiTokens.AppIconTileSize
    val MockMicroIcon = 14.dp
    val MockOverviewButtonSize = EtchedUiTokens.LargeControlHeight
    val MockOverviewAddWidth = 92.dp
}

internal fun springByResponse(response: Float, damping: Float): AnimationSpec<Float> =
    spring(dampingRatio = damping, stiffness = (2.0 * PI / response).pow(2).toFloat())

private val SpringQuick = springByResponse(0.42f, 0.9f)
private val SpringStep = springByResponse(0.5f, 0.88f)
private val SpringShrink = springByResponse(0.6f, 0.88f)
private val SpringSlide = springByResponse(0.6f, 0.92f)
private val EaseOut = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)
private val EaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

private typealias DemoAnim = Animatable<Float, AnimationVector1D>

private fun CoroutineScope.animTo(a: DemoAnim, to: Float, spec: AnimationSpec<Float>) =
    launch { a.animateTo(to, spec) }

internal enum class OnboardingDemoFeature(val label: String, val hint: String, val icon: SolarIcons) {
    PANELS("Panels drawer", "Swipe home", SolarIcons.TABS),
    PEEK("Link peek", "Long press", SolarIcons.GLOBE),
    ESSENTIALS("Essentials", "Quick search", SolarIcons.SEARCH),
    GESTURES("Gestures", "Card stack", SolarIcons.LAYOUT_GRID),
}

// region Layout helpers

@Composable
internal fun PictureOverText(
    minPictureHeight: Dp,
    picture: @Composable () -> Unit,
    text: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = constraints.maxHeight
        Layout(
            content = {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 1f),
                    picture,
                )
                Column(content = text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) { (pictureBox, textBox), layoutConstraints ->
            val width = layoutConstraints.maxWidth
            val below = textBox.measure(Constraints(minWidth = width, maxWidth = width))
            val aboveHeight = (available - below.height).coerceAtLeast(minPictureHeight.roundToPx())
            val above = pictureBox.measure(Constraints.fixed(width, aboveHeight))
            layout(width, above.height + below.height) {
                above.place(0, 0)
                below.place(0, above.height)
            }
        }
    }
}

@Composable
internal fun FitScaled(
    width: Dp,
    height: Dp,
    maxScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val scale = minOf(maxScale, maxWidth / width, maxHeight / height).coerceAtLeast(0.25f)
        Box(
            Modifier
                .requiredSize(width, height)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) { content() }
    }
}

@Composable
internal fun MockPhoneScreen(content: @Composable BoxScope.() -> Unit) {
    FitScaled(MOCK_W.dp, MOCK_H.dp) {
        val shape = RoundedCornerShape(SCREEN_CORNER.dp)
        Box(
            Modifier
                .fillMaxSize()
                .shadow(
                    16.dp,
                    shape,
                    ambientColor = OnboardingDemoPalette.Scrim.copy(alpha = 0.25f),
                    spotColor = OnboardingDemoPalette.Scrim.copy(alpha = 0.30f),
                )
                .clip(shape)
                .background(MaterialTheme.colorScheme.background),
            content = content,
        )
    }
}

@Composable
internal fun DemoTextLines(
    widths: List<Dp>,
    height: Dp = 7.dp,
    color: Color = OnboardingDemoPalette.Scrim.copy(alpha = 0.09f),
) {
    Column(verticalArrangement = Arrangement.spacedBy(height)) {
        widths.forEach {
            Box(
                Modifier
                    .width(it)
                    .height(height)
                    .background(color, CircleShape),
            )
        }
    }
}

// endregion

// region Welcome ambient backdrop & drawn Etched mark

@Composable
internal fun OnboardingAmbientFog(
    flowing: Boolean,
    emphasized: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val drift = if (flowing) {
        rememberInfiniteTransition(label = "onboardingFog").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI * 4.0).toFloat(),
            animationSpec = infiniteRepeatable(tween(80_000, easing = LinearEasing), RepeatMode.Restart),
            label = "fogPhase",
        ).value
    } else {
        0f
    }
    val baseAlpha = if (emphasized) 0.44f else 0.22f
    Canvas(modifier.fillMaxSize().background(scheme.background)) {
        val r = size.maxDimension * 0.56f
        fun wave(speed: Float, phase: Float, amp: Float) = sin(drift * speed + phase) * amp
        drawFogBlob(scheme.primaryContainer.copy(alpha = baseAlpha), r, 0.22f + wave(0.25f, 0f, 0.14f), 0.16f + wave(0.3f, 1f, 0.06f))
        drawFogBlob(scheme.secondaryContainer.copy(alpha = baseAlpha * 0.85f), r * 0.9f, 0.82f + wave(0.28f, 2f, 0.12f), 0.38f + wave(0.35f, 3f, 0.08f))
        drawFogBlob(scheme.tertiaryContainer.copy(alpha = baseAlpha * 0.72f), r * 0.85f, 0.30f + wave(0.32f, 5f, 0.14f), 0.76f + wave(0.24f, 4f, 0.07f))
        drawFogBlob(scheme.primary.copy(alpha = baseAlpha * 0.34f), r * 0.75f, 0.72f + wave(0.22f, 6f, 0.12f), 0.88f)
    }
}

private fun DrawScope.drawFogBlob(color: Color, radius: Float, xFrac: Float, yFrac: Float) {
    val center = Offset(size.width * xFrac, size.height * yFrac)
    drawCircle(
        brush = Brush.radialGradient(
            0f to color,
            0.55f to color.copy(alpha = color.alpha * 0.55f),
            1f to color.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

@Composable
internal fun WelcomeEtchedMark(
    animationsEnabled: Boolean,
    active: Boolean,
    onReady: () -> Unit,
    brandLogo: @Composable (Modifier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val drawProgress = remember { Animatable(if (animationsEnabled && active) 0f else 1f) }
    var settled by remember { mutableStateOf(!animationsEnabled || !active) }
    var replays by remember { mutableIntStateOf(0) }

    LaunchedEffect(replays, animationsEnabled, active) {
        if (!active) return@LaunchedEffect
        if (replays == 0 && !animationsEnabled) {
            drawProgress.snapTo(1f)
            settled = true
            onReady()
            return@LaunchedEffect
        }
        val initial = replays == 0
        drawProgress.snapTo(0f)
        delay(300)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 1600,
                easing = { t -> if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).pow(2) / 2f },
            ),
        )
        if (initial) {
            settled = true
            onReady()
        }
    }

    val logoAlpha by animateFloatAsState(
        targetValue = if (drawProgress.value > 0.65f) 1f else 0f,
        animationSpec = tween(if (animationsEnabled) 450 else 0),
        label = "welcomeLogoFade",
    )

    Box(
        modifier = Modifier
            .size(210.dp)
            .clearAndSetSemantics {}
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (settled && animationsEnabled) replays++
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val p = drawProgress.value
            if (p <= 0f) return@Canvas
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rOuter = size.minDimension * 0.43f
            val rInner = size.minDimension * 0.34f
            val stroke = Stroke(width = size.minDimension * 0.048f, cap = StrokeCap.Round)
            val thin = Stroke(width = size.minDimension * 0.022f, cap = StrokeCap.Round)

            val outer = trimmedArc(Offset(cx, cy), rOuter, startAngle = -90f, sweepAngle = 360f, p)
            val inner = trimmedArc(Offset(cx, cy), rInner, startAngle = 90f, sweepAngle = -360f, p)
            val primaryGrad = Brush.linearGradient(
                listOf(scheme.primary, scheme.tertiary, scheme.primary.copy(alpha = 0.72f)),
            )
            translate(top = 3.dp.toPx()) {
                drawPath(outer, OnboardingDemoPalette.Scrim.copy(alpha = 0.08f), style = stroke)
            }
            drawPath(outer, primaryGrad, style = stroke)
            drawPath(inner, scheme.onSurface.copy(alpha = 0.28f), style = thin)
        }
        Box(
            modifier = Modifier
                .size(116.dp)
                .graphicsLayer {
                    alpha = logoAlpha
                    val s = 0.86f + 0.14f * logoAlpha
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(scheme.primaryContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            brandLogo(Modifier.size(72.dp))
        }
    }
}

private fun trimmedArc(
    center: Offset,
    radius: Float,
    startAngle: Float,
    sweepAngle: Float,
    progress: Float,
): Path {
    val full = Path().apply {
        arcTo(
            rect = Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius),
            startAngleDegrees = startAngle,
            sweepAngleDegrees = sweepAngle * 0.9999f,
            forceMoveTo = true,
        )
    }
    val pm = PathMeasure().apply { setPath(full, false) }
    return Path().also { pm.getSegment(0f, pm.length * progress, it, true) }
}

// endregion

// region Original Compose-drawn sample scenes

@Composable
private fun RidgeLandscapeArt(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(
            Brush.verticalGradient(
                listOf(OnboardingDemoPalette.NightTop, OnboardingDemoPalette.NightMid, OnboardingDemoPalette.NightLow),
            ),
        )
        listOf(0.10f to 0.16f, 0.28f to 0.10f, 0.48f to 0.22f, 0.66f to 0.12f, 0.84f to 0.20f, 0.36f to 0.34f).forEach { (x, y) ->
            drawCircle(OnboardingDemoPalette.PaperLight.copy(alpha = 0.72f), radius = max(1.2f, w * 0.0045f), center = Offset(x * w, y * h))
        }
        fun ribbon(color: Color, bw: Float, bh: Float, dx: Float, dy: Float, angle: Float, alpha: Float) {
            val c = Offset(w / 2f + dx, h / 2f + dy)
            rotate(angle, c) {
                drawOval(
                    Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = c, radius = bw / 2f),
                    topLeft = Offset(c.x - bw / 2f, c.y - bh / 2f),
                    size = Size(bw, bh),
                )
            }
        }
        ribbon(OnboardingDemoPalette.SkyGlowMint, w * 0.95f, h * 0.38f, -w * 0.08f, -h * 0.04f, -15f, 0.78f)
        ribbon(OnboardingDemoPalette.SkyGlowBlue, w * 0.70f, h * 0.28f, w * 0.22f, -h * 0.18f, -24f, 0.64f)
        val backRidge = Path().apply {
            moveTo(0f, h * 0.76f)
            lineTo(w * 0.22f, h * 0.60f)
            lineTo(w * 0.46f, h * 0.70f)
            lineTo(w * 0.74f, h * 0.56f)
            lineTo(w, h * 0.68f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(backRidge, OnboardingDemoPalette.RidgeBack)
        val frontRidge = Path().apply {
            moveTo(0f, h * 0.84f)
            lineTo(w * 0.30f, h * 0.68f)
            lineTo(w * 0.58f, h * 0.80f)
            lineTo(w * 0.86f, h * 0.66f)
            lineTo(w, h * 0.78f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(frontRidge, OnboardingDemoPalette.RidgeFront)
    }
}

@Composable
private fun RoasteryCupArt(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(listOf(OnboardingDemoPalette.CafeTop, OnboardingDemoPalette.CafeLow)))
        drawCircle(OnboardingDemoPalette.CafeAccent.copy(alpha = 0.22f), radius = h * 0.65f, center = Offset(w * 0.2f, h * 0.2f))
        drawRoundRect(
            color = OnboardingDemoPalette.CafeCup,
            topLeft = Offset(w * 0.32f, h * 0.34f),
            size = Size(w * 0.36f, h * 0.46f),
            cornerRadius = CornerRadius(h * 0.12f, h * 0.12f),
        )
        drawOval(
            color = OnboardingDemoPalette.CafeCream,
            topLeft = Offset(w * 0.34f, h * 0.31f),
            size = Size(w * 0.32f, h * 0.10f),
        )
        drawOval(
            color = OnboardingDemoPalette.CafeCrema,
            topLeft = Offset(w * 0.37f, h * 0.325f),
            size = Size(w * 0.26f, h * 0.068f),
        )
        drawRoundRect(
            color = OnboardingDemoPalette.CafeCup,
            topLeft = Offset(w * 0.24f, h * 0.79f),
            size = Size(w * 0.52f, h * 0.055f),
            cornerRadius = CornerRadius(h * 0.04f, h * 0.04f),
        )
    }
}

@Composable
private fun FieldGuideArticlePage(linkHighlighted: Boolean = false) {
    val highlight by animateFloatAsState(if (linkHighlighted) 1f else 0f, tween(250), label = "articleLink")
    Column(Modifier.fillMaxSize().background(OnboardingDemoPalette.PaperLight)) {
        RidgeLandscapeArt(Modifier.fillMaxWidth().height(180.dp))
        Column(
            Modifier.padding(horizontal = 24.dp).padding(top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Text("FIELD NOTES", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = OnboardingDemoPalette.SoftOnPaper)
            Text(
                "Morning over the ridge",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                lineHeight = 35.sp,
                color = OnboardingDemoPalette.InkOnPaper,
            )
            DemoTextLines(listOf(340.dp, 316.dp, 328.dp), 10.dp)
            Text(
                "North Valley Overlook",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 19.sp,
                textDecoration = TextDecoration.Underline,
                color = OnboardingDemoPalette.LinkBlue,
                modifier = Modifier
                    .offset(x = (-4).dp)
                    .background(OnboardingDemoPalette.LinkTint.copy(alpha = 0.16f * highlight), RoundedCornerShape(6.dp))
                    .padding(horizontal = 4.dp),
            )
            DemoTextLines(listOf(328.dp, 294.dp, 338.dp, 210.dp, 312.dp), 10.dp)
        }
    }
}

@Composable
private fun SampleMediaPage() {
    Column(Modifier.fillMaxSize().background(OnboardingDemoPalette.PaperLight), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.padding(horizontal = 20.dp).padding(top = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(28.dp).background(OnboardingDemoPalette.StreamRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                SolarIcon(SolarIcons.PLAY, contentDescription = null, tint = OnboardingDemoPalette.PaperLight, modifier = Modifier.size(DemoMetrics.MockIconSmall))
            }
            Text("Streamline", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = OnboardingDemoPalette.InkOnPaper, modifier = Modifier.weight(1f))
            SolarIcon(SolarIcons.SEARCH, contentDescription = null, tint = OnboardingDemoPalette.InkOnPaper, modifier = Modifier.size(DemoMetrics.MockIconMedium))
        }
        Box(Modifier.fillMaxWidth().height(216.dp), contentAlignment = Alignment.Center) {
            RidgeLandscapeArt(Modifier.fillMaxSize())
            Box(Modifier.size(58.dp, 40.dp).background(OnboardingDemoPalette.Scrim.copy(alpha = 0.36f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                SolarIcon(SolarIcons.PLAY, contentDescription = null, tint = OnboardingDemoPalette.PaperLight, modifier = Modifier.size(DemoMetrics.MockIconPlayHero))
            }
        }
        Text("Night sky timelapse in 4K", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = OnboardingDemoPalette.InkOnPaper, modifier = Modifier.padding(horizontal = 20.dp))
        Box(Modifier.padding(horizontal = 20.dp)) { DemoTextLines(listOf(220.dp), 10.dp) }
        Box(Modifier.fillMaxWidth().height(180.dp).background(Brush.linearGradient(listOf(OnboardingDemoPalette.StreamBlueA, OnboardingDemoPalette.StreamBlueB))))
    }
}

@Composable
private fun EtchedHomepageMock(
    brandLogo: @Composable (Modifier) -> Unit,
    blankMode: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Box(Modifier.fillMaxSize().background(scheme.background)) {
        if (blankMode) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Blank tab",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp)
                    .padding(top = 78.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    brandLogo(Modifier.size(DemoMetrics.MockLogoInnerSize))
                }
                Text("Good evening", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            "Docs" to OnboardingDemoPalette.DotBlue,
                            "Notes" to OnboardingDemoPalette.DotGreen,
                            "Maps" to OnboardingDemoPalette.DotCoral,
                            "Music" to OnboardingDemoPalette.DotViolet,
                        ).forEach { (label, dot) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(DemoMetrics.MockTileSize).clip(RoundedCornerShape(16.dp)).background(tokens.dockFill), contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(20.dp).clip(CircleShape).background(dot))
                                }
                                Text(label, fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(tokens.dockFill)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Recently closed", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
                    Text("fieldnotes.example", fontSize = 14.sp, color = scheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun EtchedPillChromeMock(
    domain: String,
    overview: Float,
    modifier: Modifier = Modifier,
    pageCount: Int = 3,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Box(modifier.requiredSize(MOCK_W.dp, MOCK_H.dp)) {
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp, start = 18.dp, end = 18.dp)
                .fillMaxWidth()
                .height(DemoMetrics.MockPillHeight)
                .graphicsLayer {
                    alpha = (1f - overview * 1.4f).coerceIn(0f, 1f)
                    translationY = overview * 26.dp.toPx()
                }
                .shadow(10.dp, CircleShape, ambientColor = OnboardingDemoPalette.Scrim.copy(alpha = 0.22f))
                .clip(CircleShape)
                .background(tokens.dockFill.copy(alpha = 0.94f))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SolarIcon(SolarIcons.SEARCH, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(DemoMetrics.MockIconCompact))
            Text(
                text = domain.ifEmpty { "Search or enter URL" },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (domain.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(scheme.primaryContainer.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("$pageCount", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = scheme.onPrimaryContainer)
            }
            SolarIcon(SolarIcons.LAYOUT_GRID, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(DemoMetrics.MockIconMedium))
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth()
                .graphicsLayer { alpha = overview },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(DemoMetrics.MockOverviewButtonSize).background(tokens.dockFill, CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(SolarIcons.LAYOUT_GRID, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(DemoMetrics.MockIconMedium))
            }
            Box(Modifier.size(DemoMetrics.MockOverviewAddWidth, DemoMetrics.MockOverviewButtonSize).background(scheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(SolarIcons.ADD, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(DemoMetrics.MockIconLarge))
            }
            Box(Modifier.size(DemoMetrics.MockOverviewButtonSize).background(tokens.dockFill, CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(SolarIcons.SETTINGS, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(DemoMetrics.MockIconMedium))
            }
        }
    }
}

// endregion

// region Privacy Ad & Cookie Banner Demo

@Composable
internal fun OnboardingAdBlockDemo(
    blocking: Boolean,
    cookieMode: CookieBannerMode,
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val animateBanners = cookieMode != CookieBannerMode.OFF
    var step by remember { mutableIntStateOf(0) }

    LaunchedEffect(blocking, cookieMode, active, animationsEnabled) {
        step = 0
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            step = 4
            return@LaunchedEffect
        }
        if (!blocking && !animateBanners) return@LaunchedEffect
        while (true) {
            delay(1200)
            for (next in 1..4) {
                step = next
                delay(550)
            }
            delay(2200)
            step = 0
        }
    }

    val shown = if (blocking) step else 0
    val bannerGone = animateBanners && step >= 1
    val designHeight = 340.dp
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val scale = minOf(1f, maxHeight / designHeight).coerceAtLeast(0.4f)
        val width = minOf(maxWidth - 20.dp, DEMO_CARD_WIDTH.dp) / scale
        val inner = (width - 36.dp).coerceAtLeast(120.dp)
        fun lines(vararg shares: Float) = shares.map { inner * it }
        val shape = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .requiredSize(width, designHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(8.dp, shape, ambientColor = OnboardingDemoPalette.Scrim.copy(alpha = 0.22f))
                .clip(shape)
                .background(tokens.dockFill),
        ) {
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 18.dp)) {
                FoldedAdSlot(shown >= 2, 54.dp, animationsEnabled) { PromoSaleBanner() }
                Text("Morning over the ridge", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = scheme.onSurface)
                Spacer(Modifier.height(10.dp))
                DemoTextLines(lines(0.96f, 0.88f, 0.93f), color = scheme.onSurface.copy(alpha = 0.11f))
                Spacer(Modifier.height(10.dp))
                FoldedAdSlot(shown >= 3, 62.dp, animationsEnabled) { SponsoredItemBanner() }
                DemoTextLines(lines(0.94f, 0.85f), color = scheme.onSurface.copy(alpha = 0.11f))
                Spacer(Modifier.height(10.dp))
                FoldedAdSlot(shown >= 4, 62.dp, animationsEnabled) { PromoVideoBanner() }
                DemoTextLines(lines(0.91f, 0.96f, 0.70f, 0.92f), color = scheme.onSurface.copy(alpha = 0.11f))
                Spacer(Modifier.height(10.dp))
                Text("Best trail window", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = scheme.onSurface)
                Spacer(Modifier.height(10.dp))
                DemoTextLines(lines(0.92f, 0.86f, 0.74f), color = scheme.onSurface.copy(alpha = 0.11f))
            }
            val drop by animateFloatAsState(
                targetValue = if (bannerGone) 1f else 0f,
                animationSpec = if (animationsEnabled) spring(dampingRatio = 0.85f, stiffness = 220f) else tween(0),
                label = "cookieDrop",
            )
            CookieBannerMock(
                cookieMode = cookieMode,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = drop * 124.dp.toPx()
                        alpha = 1f - drop
                    },
            )
        }
    }
}

@Composable
private fun FoldedAdSlot(
    gone: Boolean,
    height: Dp,
    animationsEnabled: Boolean,
    content: @Composable () -> Unit,
) {
    val springDp = if (animationsEnabled) spring<Dp>(dampingRatio = 0.82f, stiffness = 220f) else tween(0)
    val h by animateDpAsState(if (gone) 0.dp else height, springDp, label = "adFoldHeight")
    val gap by animateDpAsState(if (gone) 0.dp else 10.dp, springDp, label = "adFoldGap")
    val a by animateFloatAsState(if (gone) 0f else 1f, tween(if (animationsEnabled) 250 else 0), label = "adFoldAlpha")
    Box(
        Modifier
            .fillMaxWidth()
            .height(h.coerceAtLeast(0.dp))
            .graphicsLayer {
                alpha = a
                scaleX = 0.94f + 0.06f * a
                clip = true
            },
    ) {
        Box(Modifier.fillMaxWidth().height(height)) { content() }
    }
    Spacer(Modifier.height(gap.coerceAtLeast(0.dp)))
}

@Composable
private fun AdBadge(modifier: Modifier) {
    Text(
        "Ad",
        color = OnboardingDemoPalette.PaperLight,
        fontSize = 8.sp,
        fontWeight = FontWeight.Black,
        modifier = modifier
            .padding(5.dp)
            .background(OnboardingDemoPalette.Scrim.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp),
    )
}

@Composable
private fun PromoSaleBanner() {
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(listOf(OnboardingDemoPalette.SaleStart, OnboardingDemoPalette.SaleEnd))),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SEASON SALE", color = OnboardingDemoPalette.PaperLight.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
                Text("20% off everything", color = OnboardingDemoPalette.PaperLight, fontSize = 15.sp, fontWeight = FontWeight.Black)
            }
            Text(
                "Shop",
                color = OnboardingDemoPalette.SaleText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.background(OnboardingDemoPalette.PaperLight, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        AdBadge(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun SponsoredItemBanner() {
    Row(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(OnboardingDemoPalette.PaperLight)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(DemoMetrics.MockAdThumb).background(OnboardingDemoPalette.AdSand, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            SolarIcon(SolarIcons.MUSIC_NOTE, contentDescription = null, tint = OnboardingDemoPalette.InkOnPaper, modifier = Modifier.size(DemoMetrics.MockIconMedium))
        }
        Column(Modifier.weight(1f)) {
            Text("Sponsored", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = OnboardingDemoPalette.SoftOnPaper)
            Text("Studio headphones", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OnboardingDemoPalette.InkOnPaper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("\$129 · Free shipping", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = OnboardingDemoPalette.AdGreen)
        }
        Text(
            "View",
            color = OnboardingDemoPalette.PaperLight,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.background(OnboardingDemoPalette.AdBlue, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun PromoVideoBanner() {
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(OnboardingDemoPalette.VideoStart, OnboardingDemoPalette.VideoEnd))),
    ) {
        SolarIcon(SolarIcons.PLAY, contentDescription = null, tint = OnboardingDemoPalette.PaperLight, modifier = Modifier.align(Alignment.Center).size(DemoMetrics.MockIconLarge))
        Text("Try Premium free", color = OnboardingDemoPalette.PaperLight, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        AdBadge(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun CookieBannerMock(
    cookieMode: CookieBannerMode,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val acceptHighlighted = cookieMode == CookieBannerMode.ACCEPT
    Column(
        modifier
            .fillMaxWidth()
            .shadow(10.dp)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = 14.dp)
            .padding(top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SolarIcon(SolarIcons.SHIELD, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(DemoMetrics.MockMicroIcon))
            Text("Cookie preferences", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        }
        Text(
            "This site and partners use cookies for analytics and ads.",
            fontSize = 10.sp,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .height(26.dp)
                    .background(if (!acceptHighlighted && cookieMode == CookieBannerMode.DECLINE) scheme.primary else scheme.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Reject all",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (!acceptHighlighted && cookieMode == CookieBannerMode.DECLINE) scheme.onPrimary else scheme.onSurface,
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(26.dp)
                    .background(if (acceptHighlighted) scheme.primary else scheme.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Accept all",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (acceptHighlighted) scheme.onPrimary else scheme.onSurface,
                )
            }
        }
    }
}

// endregion

// region Default browser demo

private enum class SampleLinkApp(val domain: String, val fingertip: Offset) {
    MESSAGES("ridgeguide.example", Offset(176f, 268f)),
    MAIL("copperroast.example", Offset(126f, 347f)),
    NOTES("trailfix.example", Offset(172f, 303f)),
}

@Composable
internal fun OnboardingDefaultBrowserDemo(
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = EtchedThemeTokens.colors.isDark
    val samples = SampleLinkApp.entries
    var current by remember { mutableIntStateOf(0) }
    val swipe = remember { Animatable(0f) }
    val open = remember { Animatable(if (!animationsEnabled) 1f else 0f) }
    val bars = remember { Animatable(if (!animationsEnabled) 1f else 0f) }
    val press = remember { Animatable(0f) }
    val finger = remember { Animatable(0f) }

    LaunchedEffect(active, animationsEnabled) {
        suspend fun reset(index: Int, opened: Boolean) {
            current = index
            swipe.snapTo(0f)
            open.snapTo(if (opened) 1f else 0f)
            bars.snapTo(if (opened) 1f else 0f)
            press.snapTo(0f)
            finger.snapTo(0f)
        }
        reset(0, opened = !animationsEnabled)
        if (!active || !animationsEnabled) return@LaunchedEffect
        while (true) {
            delay(530)
            launch { finger.animateTo(1f, tween(300, easing = EaseInOut)) }
            delay(310)
            launch { press.animateTo(1f, tween(140, easing = LinearEasing)) }
            delay(140)
            launch { press.animateTo(0f, tween(140, easing = LinearEasing)) }
            delay(200)
            launch { finger.animateTo(0f, tween(250, easing = EaseInOut)) }
            delay(350)
            launch { open.animateTo(1f, tween(650, easing = EaseOut)) }
            delay(300)
            launch { bars.animateTo(1f, tween(550, easing = EaseOut)) }
            delay(1600)
            launch { swipe.animateTo(1f, tween(600, easing = EaseInOut)) }
            delay(650)
            reset((current + 1) % samples.size, opened = false)
        }
    }

    val appShape = RoundedCornerShape(SCREEN_CORNER.dp)
    val sheetShape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
    Box(Modifier.clearAndSetSemantics {}) {
        FitScaled(MOCK_W.dp, MOCK_H.dp) {
            listOf(current, (current + 1) % samples.size).forEachIndexed { order, index ->
                key(index) {
                    val sample = samples[index]
                    val inFront = order == 0
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val position = order - swipe.value
                                translationX = (position * SCREEN_SPAN).dp.toPx()
                                alpha = ((1f - abs(position)) * 10f).coerceIn(0f, 1f)
                                shape = appShape
                                clip = true
                                shadowElevation = 16.dp.toPx()
                            }
                            .background(scheme.surfaceContainerLowest),
                    ) {
                        val opened = { if (inFront) open.value else 0f }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val s = 1f - 0.08f * opened()
                                    scaleX = s
                                    scaleY = s
                                    shape = appShape
                                    clip = true
                                },
                        ) {
                            SampleExternalApp(sample, isDark) { if (inFront) press.value else 0f }
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(SHEET_HEIGHT.dp)
                                .graphicsLayer {
                                    translationY = ((SHEET_HEIGHT + 40f) * (1f - opened())).dp.toPx()
                                    shape = sheetShape
                                    clip = true
                                    shadowElevation = 16.dp.toPx()
                                },
                        ) {
                            SampleLinkDestinationPage(sample)
                            EtchedPillChromeMock(
                                domain = sample.domain,
                                overview = 0f,
                                modifier = Modifier
                                    .offset(y = (-SHEET_TOP / 2f).dp)
                                    .graphicsLayer {
                                        translationY = (150f * (1f - if (inFront) bars.value else 0f)).dp.toPx()
                                    },
                                pageCount = 1,
                            )
                        }
                        if (inFront) {
                            Box(Modifier.graphicsLayer { alpha = finger.value }) {
                                DemoFingertip(
                                    x = sample.fingertip.x,
                                    y = sample.fingertip.y,
                                    alpha = 1f,
                                    scale = 1.25f - 0.25f * finger.value - 0.2f * press.value,
                                    color = if (isDark) OnboardingDemoPalette.PaperLight else OnboardingDemoPalette.Scrim,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SampleExternalApp(sample: SampleLinkApp, isDark: Boolean, press: () -> Float) {
    val bg = if (isDark) OnboardingDemoPalette.AppDarkBg else OnboardingDemoPalette.PaperLight
    val ink = if (isDark) OnboardingDemoPalette.AppDarkInk else OnboardingDemoPalette.InkOnPaper
    val soft = if (isDark) OnboardingDemoPalette.AppDarkSoft else OnboardingDemoPalette.SoftOnPaper
    val fill = if (isDark) OnboardingDemoPalette.AppDarkFill else OnboardingDemoPalette.AppLightFill
    val linkColor = if (isDark) OnboardingDemoPalette.AppDarkLink else OnboardingDemoPalette.LinkBlue
    Box(Modifier.fillMaxSize().background(bg)) {
        when (sample) {
            SampleLinkApp.MESSAGES -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(DemoMetrics.MockAvatarSmall).background(OnboardingDemoPalette.AvatarPurple, CircleShape), contentAlignment = Alignment.Center) {
                        Text("M", color = OnboardingDemoPalette.PaperLight, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    Text("Maya", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    Modifier
                        .offset(18.dp, 98.dp)
                        .background(fill, RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text("Save this trail guide!", color = ink, fontSize = 17.sp)
                }
                Column(
                    Modifier
                        .offset(18.dp, 154.dp)
                        .width(272.dp)
                        .clip(RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp))
                        .background(fill.copy(alpha = (1f - 0.14f * press()).coerceIn(0f, 1f))),
                ) {
                    RidgeLandscapeArt(Modifier.fillMaxWidth().height(138.dp))
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Morning over the ridge", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(sample.domain, color = soft, fontSize = 13.sp)
                    }
                }
            }
            SampleLinkApp.MAIL -> {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text("Your weekend reservation", color = ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(DemoMetrics.MockAvatarMedium).background(OnboardingDemoPalette.AvatarCopper, CircleShape), contentAlignment = Alignment.Center) {
                            Text("C", color = OnboardingDemoPalette.PaperLight, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        }
                        Column {
                            Text("Copper Roast", color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("to me · 9:41", color = soft, fontSize = 14.sp)
                        }
                    }
                    Text("Hi there,\nsee you Saturday morning. Here is the seasonal menu ahead of your visit:", color = ink, fontSize = 16.sp, lineHeight = 25.sp)
                    Text(
                        "copperroast.example/menu",
                        color = linkColor,
                        fontSize = 19.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .background(linkColor.copy(alpha = 0.16f * press()), RoundedCornerShape(6.dp))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    DemoTextLines(listOf(320.dp, 280.dp, 190.dp), 10.dp, ink.copy(alpha = 0.08f))
                }
            }
            SampleLinkApp.NOTES -> {
                val noteBg = if (isDark) OnboardingDemoPalette.NoteDark else OnboardingDemoPalette.NoteLight
                Column(Modifier.fillMaxSize().background(noteBg).padding(horizontal = 26.dp, vertical = 30.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Weekend checklist", color = ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("✓ Pack rain shell", color = ink.copy(alpha = 0.65f), fontSize = 18.sp, textDecoration = TextDecoration.LineThrough)
                    Text("✓ Charge headlamp", color = ink.copy(alpha = 0.65f), fontSize = 18.sp, textDecoration = TextDecoration.LineThrough)
                    Text("○ Check route conditions", color = ink, fontSize = 18.sp)
                    Text(
                        "trailfix.example/north-loop",
                        color = linkColor,
                        fontSize = 19.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .background(linkColor.copy(alpha = 0.18f * press()), RoundedCornerShape(6.dp))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    DemoTextLines(listOf(300.dp, 220.dp), 10.dp, ink.copy(alpha = 0.10f))
                }
            }
        }
    }
}

@Composable
private fun SampleLinkDestinationPage(sample: SampleLinkApp) {
    when (sample) {
        SampleLinkApp.MESSAGES -> FieldGuideArticlePage()
        SampleLinkApp.MAIL -> {
            Column(Modifier.fillMaxSize().background(OnboardingDemoPalette.CafePageBg), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Copper Roast", color = OnboardingDemoPalette.CafeInk, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, fontSize = 34.sp, modifier = Modifier.padding(top = 24.dp))
                RoasteryCupArt(Modifier.padding(horizontal = 18.dp, vertical = 18.dp).fillMaxWidth().height(196.dp).clip(RoundedCornerShape(22.dp)))
                Column(Modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Flat white" to "3.20", "Cardamom bun" to "2.90", "Filter pour" to "3.60").forEach { (item, price) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(item, color = OnboardingDemoPalette.CafeInk, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                            Canvas(Modifier.weight(1f).height(20.dp)) {
                                drawLine(
                                    OnboardingDemoPalette.CafeAccent.copy(alpha = 0.45f),
                                    Offset(0f, 14.dp.toPx()),
                                    Offset(size.width, 14.dp.toPx()),
                                    2.dp.toPx(),
                                    StrokeCap.Round,
                                    PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx())),
                                )
                            }
                            Text(price, color = OnboardingDemoPalette.CafeInk, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                        }
                    }
                }
            }
        }
        SampleLinkApp.NOTES -> {
            Column(Modifier.fillMaxSize().background(OnboardingDemoPalette.TrailBg), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.fillMaxWidth().height(210.dp).background(Brush.linearGradient(listOf(OnboardingDemoPalette.TrailTop, OnboardingDemoPalette.TrailLow))).padding(24.dp)) {
                    Text("North Loop Trail\nConditions", color = OnboardingDemoPalette.PaperLight, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp, modifier = Modifier.align(Alignment.BottomStart))
                }
                Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Clear ridge · Dry lower switchbacks", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = OnboardingDemoPalette.TrailInk)
                    DemoTextLines(listOf(320.dp, 290.dp, 310.dp, 200.dp), 10.dp)
                }
            }
        }
    }
}

// endregion

// region Start page preview

@Composable
internal fun OnboardingStartPhonePreview(
    behavior: NewTabBehavior,
    brandLogo: @Composable (Modifier) -> Unit,
    animationsEnabled: Boolean,
) {
    val blankProgress by animateFloatAsState(
        targetValue = if (behavior == NewTabBehavior.BLANK) 1f else 0f,
        animationSpec = if (animationsEnabled) SpringStep else tween(0),
        label = "startBehaviorTransition",
    )
    MockPhoneScreen {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - blankProgress }) {
            EtchedHomepageMock(brandLogo = brandLogo, blankMode = false)
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = blankProgress }) {
            EtchedHomepageMock(brandLogo = brandLogo, blankMode = true)
        }
        EtchedPillChromeMock(domain = "", overview = 0f, pageCount = 2)
    }
}

// endregion

// region More interactive phone demo

@Composable
internal fun OnboardingMorePhoneDemo(
    feature: OnboardingDemoFeature,
    brandLogo: @Composable (Modifier) -> Unit,
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val swipe = remember { Animatable(0f) }
    val deck = remember { Animatable(0f) }
    val drawer = remember { Animatable(0f) }
    val search = remember { Animatable(0f) }
    var activePanel by remember { mutableIntStateOf(0) }
    var essentialsCount by remember { mutableIntStateOf(3) }
    var peekStep by remember { mutableIntStateOf(0) }
    val fingerX = remember { Animatable(200f) }
    val fingerY = remember { Animatable(520f) }
    val fingerA = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }

    LaunchedEffect(feature, active, animationsEnabled) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            fingerA.snapTo(0f)
            swipe.snapTo(0f)
            deck.snapTo(if (feature == OnboardingDemoFeature.GESTURES) 1f else 0f)
            drawer.snapTo(if (feature == OnboardingDemoFeature.PANELS) 1f else 0f)
            search.snapTo(if (feature == OnboardingDemoFeature.ESSENTIALS) 1f else 0f)
            essentialsCount = 6
            peekStep = if (feature == OnboardingDemoFeature.PEEK) 2 else 0
            return@LaunchedEffect
        }

        suspend fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float, spec: AnimationSpec<Float>, change: () -> Unit) {
            fingerX.snapTo(fromX)
            fingerY.snapTo(fromY)
            animTo(fingerA, 1f, tween(180))
            delay(200)
            change()
            animTo(fingerX, toX, spec)
            animTo(fingerY, toY, spec)
            delay(380)
            animTo(fingerA, 0f, tween(180))
        }

        suspend fun tap(x: Float, y: Float) {
            fingerX.snapTo(x)
            fingerY.snapTo(y)
            animTo(fingerA, 1f, tween(180))
            delay(280)
            animTo(press, 0.82f, tween(120))
            delay(130)
            animTo(press, 1f, tween(130))
            delay(140)
            animTo(fingerA, 0f, tween(180))
        }

        animTo(fingerA, 0f, tween(120))
        if (peekStep > 0) {
            peekStep = 0
            delay(220)
        }
        if (search.value > 0f) {
            animTo(search, 0f, SpringQuick)
            essentialsCount = 3
            delay(220)
        }
        if (drawer.value > 0f || deck.value > 0f || swipe.value != 0f) {
            animTo(drawer, 0f, SpringQuick)
            animTo(deck, 0f, SpringQuick)
            animTo(swipe, 0f, SpringQuick)
            delay(340)
        }

        when (feature) {
            OnboardingDemoFeature.PANELS -> {
                activePanel = 1
                while (true) {
                    delay(450)
                    drag(290f, 320f, 55f, 320f, SpringSlide) { animTo(drawer, 1f, SpringSlide) }
                    delay(1200)
                    for (nextPanel in listOf(0, 2, 3, 1)) {
                        activePanel = nextPanel
                        delay(950)
                    }
                    drag(60f, 320f, 310f, 320f, SpringSlide) { animTo(drawer, 0f, SpringSlide) }
                    delay(800)
                }
            }
            OnboardingDemoFeature.PEEK -> {
                var lead = 250L
                while (true) {
                    delay(lead)
                    lead = 750L
                    peekStep = 1
                    delay(650)
                    peekStep = 2
                    delay(950)
                    peekStep = 3
                    delay(280)
                    peekStep = 4
                    delay(1600)
                    peekStep = 0
                    delay(420)
                }
            }
            OnboardingDemoFeature.ESSENTIALS -> {
                delay(220)
                animTo(search, 1f, SpringStep)
                while (true) {
                    delay(950)
                    for (n in 4..6) {
                        essentialsCount = n
                        delay(550)
                    }
                    delay(1900)
                    for (n in 5 downTo 3) {
                        essentialsCount = n
                        delay(420)
                    }
                }
            }
            OnboardingDemoFeature.GESTURES -> {
                while (true) {
                    delay(800)
                    drag(300f, 540f, 80f, 540f, SpringSlide) { animTo(swipe, 1f, SpringSlide) }
                    delay(850)
                    drag(200f, 520f, 200f, 390f, SpringShrink) { animTo(deck, 1f, SpringShrink) }
                    delay(1100)
                    tap(200f, 290f)
                    animTo(deck, 0f, SpringShrink)
                    delay(900)
                    drag(90f, 540f, 310f, 540f, SpringSlide) { animTo(swipe, 0f, SpringSlide) }
                }
            }
        }
    }

    val isDark = EtchedThemeTokens.colors.isDark
    val corner = (SCREEN_CORNER * min(1f, drawer.value * 8f)).coerceAtLeast(0f)
    val chromeAway by animateFloatAsState(if (peekStep >= 2) 1f else 0f, tween(if (animationsEnabled) 240 else 0), label = "peekChrome")

    MockPhoneScreen {
        EtchedPanelsDrawerMock(activePanel = activePanel)
        Box(
            Modifier
                .requiredSize(MOCK_W.dp, MOCK_H.dp)
                .graphicsLayer {
                    translationX = (-DRAWER_TRAVEL * drawer.value).dp.toPx()
                    shape = RoundedCornerShape(corner.dp)
                    clip = drawer.value > 0.001f
                    shadowElevation = (16f * drawer.value).coerceAtLeast(0f).dp.toPx()
                },
        ) {
            if (feature == OnboardingDemoFeature.PANELS) {
                EtchedHomepageMock(brandLogo = brandLogo)
            } else {
                DemoBrowserDeckScene(
                    swipe = swipe.value,
                    deck = deck.value,
                    linkHighlighted = peekStep == 1,
                )
            }
            EtchedPillChromeMock(
                domain = when {
                    feature == OnboardingDemoFeature.PANELS -> ""
                    swipe.value > 0.5f -> "streamline.example"
                    else -> "ridgeguide.example"
                },
                overview = deck.value,
                modifier = Modifier.graphicsLayer {
                    alpha = 1f - chromeAway
                    translationY = chromeAway * 36.dp.toPx()
                },
                pageCount = 3,
            )
            DemoPeekOverlay(peekStep = peekStep, animationsEnabled = animationsEnabled)
            if (search.value > 0.001f) {
                Box(Modifier.fillMaxSize().background(OnboardingDemoPalette.Scrim.copy(alpha = 0.14f * search.value)))
                DemoBottomSearchSheet(
                    essentialsCount = essentialsCount,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { translationY = (1f - search.value) * MOCK_H.dp.toPx() },
                )
            }
            if (drawer.value > 0.001f) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = DrawerMotion.MaxDim * drawer.value)))
            }
        }
        DemoFingertip(
            x = fingerX.value,
            y = fingerY.value,
            alpha = fingerA.value,
            scale = press.value,
            color = if (isDark) OnboardingDemoPalette.PaperLight else OnboardingDemoPalette.Scrim,
        )
    }
}

@Composable
private fun DemoBrowserDeckScene(
    swipe: Float,
    deck: Float,
    linkHighlighted: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Box(Modifier.fillMaxSize().background(scheme.surfaceContainerLowest)) {
        for (idx in 0..2) {
            val pageX = (idx - swipe) * (MOCK_W + 14f)
            val cardOffsetY = (idx - 1) * 42f * deck
            val scale = 1f - 0.24f * deck - abs(idx - 1) * 0.05f * deck
            Box(
                Modifier
                    .requiredSize(MOCK_W.dp, MOCK_H.dp)
                    .graphicsLayer {
                        translationX = (pageX * (1f - deck)).dp.toPx()
                        translationY = cardOffsetY.dp.toPx()
                        scaleX = scale
                        scaleY = scale
                        alpha = if (deck > 0.01f) 1f else if (abs(idx - swipe) < 1.3f) 1f else 0f
                        shape = RoundedCornerShape((36f * deck).dp)
                        clip = true
                        shadowElevation = (16f * deck).dp.toPx()
                    },
            ) {
                when (idx) {
                    0 -> FieldGuideArticlePage(linkHighlighted = linkHighlighted)
                    1 -> SampleMediaPage()
                    else -> Box(Modifier.fillMaxSize().background(tokens.dockFill).padding(28.dp)) {
                        Column(Modifier.padding(top = 48.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Design System", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                            DemoTextLines(listOf(300.dp, 260.dp, 280.dp, 210.dp), 10.dp, scheme.onSurface.copy(alpha = 0.14f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EtchedPanelsDrawerMock(activePanel: Int) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val panels = listOf(
        Triple("Bookmarks", SolarIcons.BOOKMARK, listOf("Morning over the ridge", "Copper Roast menu", "North Loop trail")),
        Triple("Spaces", SolarIcons.TABS, listOf("Personal · 4 tabs", "Research · 2 tabs", "Essentials pinned")),
        Triple("History", SolarIcons.HISTORY, listOf("ridgeguide.example", "streamline.example", "copperroast.example")),
        Triple("Downloads", SolarIcons.DOWNLOAD, listOf("trail-map.pdf · 2.4 MB", "field-notes.md · 18 KB")),
    )
    val (title, _, rows) = panels[activePanel.coerceIn(0, panels.lastIndex)]
    Box(
        Modifier
            .requiredSize(MOCK_W.dp, MOCK_H.dp)
            .background(scheme.surfaceContainerLowest)
            .padding(start = (MOCK_W - DRAWER_TRAVEL + 18f).dp, end = 18.dp, top = 56.dp, bottom = 30.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            rows.forEach { label ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(tokens.dockFill)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(scheme.primaryContainer.copy(alpha = 0.7f)))
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(tokens.dockFill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                panels.forEachIndexed { idx, (_, icon, _) ->
                    Box(
                        Modifier
                            .size(DemoMetrics.MockPanelChipSize)
                            .clip(CircleShape)
                            .background(if (idx == activePanel) scheme.primaryContainer else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = icon,
                            contentDescription = null,
                            tint = if (idx == activePanel) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(DemoMetrics.MockIconCompact),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoPeekOverlay(peekStep: Int, animationsEnabled: Boolean) {
    val open by animateFloatAsState(
        targetValue = if (peekStep >= 2) 1f else 0f,
        animationSpec = if (animationsEnabled) springByResponse(0.42f, 0.84f) else tween(0),
        label = "peekScale",
    )
    val scroll by animateFloatAsState(
        targetValue = if (peekStep == 4) 1f else 0f,
        animationSpec = tween(if (animationsEnabled) 900 else 0),
        label = "peekScroll",
    )
    if (open <= 0.01f) return
    val tokens = EtchedThemeTokens.colors
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.requiredSize(MOCK_W.dp, MOCK_H.dp)) {
        Box(Modifier.fillMaxSize().background(OnboardingDemoPalette.Scrim.copy(alpha = 0.28f * open)))
        Column(
            Modifier
                .align(Alignment.Center)
                .offset(y = (-18).dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.3f, 0.66f)
                    val s = 0.1f + 0.9f * open
                    scaleX = s
                    scaleY = s
                    alpha = open.coerceIn(0f, 1f)
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(340.dp, 430.dp)
                    .shadow(20.dp, RoundedCornerShape(30.dp))
                    .clip(RoundedCornerShape(30.dp))
                    .background(OnboardingDemoPalette.PaperLight),
            ) {
                Column(Modifier.offset(y = (-160f * scroll).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RidgeLandscapeArt(Modifier.size(340.dp, 160.dp))
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("North Valley Overlook", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = OnboardingDemoPalette.InkOnPaper)
                        Text("45 min hike from the ridge trail", fontSize = 14.sp, color = OnboardingDemoPalette.SoftOnPaper)
                        DemoTextLines(listOf(280.dp, 260.dp, 290.dp, 190.dp, 270.dp, 250.dp), 9.dp)
                    }
                }
            }
            Row(Modifier.width(340.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                listOf(SolarIcons.MENU_VERTICAL, SolarIcons.SHARE, SolarIcons.OUTLINE_CLOSE).forEach { icon ->
                    Box(Modifier.size(DemoMetrics.MockPeekActionSize).background(tokens.dockFill, CircleShape), contentAlignment = Alignment.Center) {
                        SolarIcon(icon, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(DemoMetrics.MockIconMedium))
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoBottomSearchSheet(essentialsCount: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val colors = listOf(
        OnboardingDemoPalette.DotBlue,
        OnboardingDemoPalette.DotGreen,
        OnboardingDemoPalette.DotCoral,
        OnboardingDemoPalette.DotViolet,
        OnboardingDemoPalette.DotAmber,
        OnboardingDemoPalette.StreamRed,
    )
    Column(
        modifier
            .requiredWidth(MOCK_W.dp)
            .shadow(14.dp, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(scheme.surfaceContainerLow, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .padding(top = 18.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                colors.take(3).forEach { c ->
                    Box(Modifier.weight(1f).height(DemoMetrics.MockSearchTileHeight).background(tokens.dockFill, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(c))
                    }
                }
            }
            AnimatedVisibility(
                visible = essentialsCount > 3,
                enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 300f)),
                exit = shrinkVertically(tween(260, 100)),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colors.drop(3).forEachIndexed { idx, c ->
                        Box(Modifier.weight(1f).height(DemoMetrics.MockSearchTileHeight)) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = idx < essentialsCount - 3,
                                enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 300f), initialScale = 0.5f) + fadeIn(),
                                exit = scaleOut(tween(220), targetScale = 0.6f) + fadeOut(tween(180)),
                            ) {
                                Box(Modifier.fillMaxSize().background(tokens.dockFill, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(c))
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(DemoMetrics.MockSearchTileHeight)
                    .background(tokens.dockFill, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SolarIcon(SolarIcons.SEARCH, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(DemoMetrics.MockIconCompact))
                Text("Search or enter URL", fontSize = 16.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                SolarIcon(SolarIcons.OUTLINE_CLOSE, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(DemoMetrics.MockIconCompact))
            }
        }
        Spacer(Modifier.height(12.dp))
        val dark = tokens.isDark
        val kbGround = if (dark) OnboardingDemoPalette.KbDarkGround else OnboardingDemoPalette.KbLightGround
        val keyFill = if (dark) OnboardingDemoPalette.KbDarkKey else OnboardingDemoPalette.PaperLight
        Column(
            Modifier.fillMaxWidth().background(kbGround).padding(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(10, 9, 7).forEachIndexed { rowIdx, count ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = if (rowIdx == 1) 14.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    repeat(count) {
                        Box(Modifier.weight(1f).height(DemoMetrics.MockKeyHeight).background(keyFill, RoundedCornerShape(7.dp)))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1.5f).height(DemoMetrics.MockBottomKeyHeight).background(keyFill.copy(alpha = 0.7f), RoundedCornerShape(7.dp)))
                Box(Modifier.weight(5f).height(DemoMetrics.MockBottomKeyHeight).background(keyFill, RoundedCornerShape(7.dp)))
                Box(Modifier.weight(1.5f).height(DemoMetrics.MockBottomKeyHeight).background(scheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                    SolarIcon(SolarIcons.SEARCH, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(DemoMetrics.MockIconCompact))
                }
            }
        }
    }
}

@Composable
internal fun DemoFingertip(
    x: Float,
    y: Float,
    alpha: Float,
    scale: Float = 1f,
    color: Color = OnboardingDemoPalette.Scrim,
) {
    if (alpha <= 0.01f) return
    Box(
        Modifier
            .offset(x = (x - 39f).dp, y = (y - 39f).dp)
            .size(78.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            }
            .background(color.copy(alpha = 0.08f), CircleShape)
            .padding(12.dp)
            .background(color.copy(alpha = 0.22f), CircleShape),
    )
}

// endregion
