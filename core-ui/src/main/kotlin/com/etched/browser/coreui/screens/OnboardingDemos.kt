// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.browser.NewTabBehavior
import com.etched.browser.coreui.components.SearchEngineLogo
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.OnboardingDemoPalette
import com.etched.browser.coreui.theme.etchedSoftShadow
import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.SearchEngine
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow

internal const val MOCK_W = 400f
internal const val MOCK_H = 620f
private const val SCREEN_CORNER = 44f
private const val DRAWER_TRAVEL = MOCK_W * DrawerMotion.WidthShare

private object DemoMetrics {
    val IconSmall = EtchedUiTokens.InlineIndicatorSize
    val IconCompact = EtchedUiTokens.SmallControlIconSize
    val IconMedium = EtchedUiTokens.MediumControlIconSize
    val PillHeight = 54.dp
    val TileSize = 52.dp
    val RowHeight = 52.dp
    val CardHeight = 56.dp
    val LogoContainer = 68.dp
    val LogoInner = EtchedUiTokens.AppIconTileSize
    val PanelChip = 38.dp
    val BadgeSize = 26.dp
    val MicroIcon = 14.dp
    val AdThumb = 42.dp
    val SheetCorner = 32.dp
    val CardCorner = 20.dp
    val ScreenShape = RoundedCornerShape(SCREEN_CORNER.dp)
}

internal fun springByResponse(response: Float, damping: Float): AnimationSpec<Float> =
    spring(dampingRatio = damping, stiffness = (2.0 * PI / response).pow(2).toFloat())

private val SpringStep = springByResponse(0.5f, 0.88f)
private val EaseOut = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)
private val EaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * Shared fixed-size demo container rendered at identical bounds and position on every onboarding
 * page; scaled strictly by the available viewport frame, never by page content.
 */
@Composable
internal fun OnboardingDemoFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        FitScaled(MOCK_W.dp, MOCK_H.dp) {
            Box(
                Modifier
                    .requiredSize(MOCK_W.dp, MOCK_H.dp)
                    .etchedSoftShadow(shape = DemoMetrics.ScreenShape, elevation = 16.dp, yOffset = 4.dp)
                    .clip(DemoMetrics.ScreenShape)
                    .background(MaterialTheme.colorScheme.background),
                content = content,
            )
        }
    }
}

@Composable
internal fun FitScaled(
    contentWidth: Dp,
    contentHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        val cw = with(density) { contentWidth.toPx() }.coerceAtLeast(1f)
        val ch = with(density) { contentHeight.toPx() }.coerceAtLeast(1f)
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else cw
        val maxH = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else ch
        val scale = min(maxW / cw, maxH / ch).coerceIn(0.1f, 1.35f)
        val placeable = measurables.first().measure(
            Constraints.fixed(cw.toInt(), ch.toInt()),
        )
        val outW = (cw * scale).toInt().coerceIn(0, constraints.maxWidth)
        val outH = (ch * scale).toInt().coerceIn(0, constraints.maxHeight)
        layout(outW, outH) {
            placeable.placeWithLayer(
                x = ((outW - placeable.width) / 2f).toInt(),
                y = ((outH - placeable.height) / 2f).toInt(),
            ) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            }
        }
    }
}

@Composable
private fun DemoTextLines(widths: List<Dp>, lineHeight: Dp) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.20f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        widths.forEach { w ->
            Box(
                Modifier
                    .width(w)
                    .height(lineHeight)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun DemoEtchedHomepage(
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
                    .padding(top = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(
                    Modifier
                        .size(DemoMetrics.LogoContainer)
                        .clip(RoundedCornerShape(22.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    brandLogo(Modifier.size(DemoMetrics.LogoInner))
                }
                Text(
                    text = "Etched",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(
                        "Docs" to SolarIcons.COPY,
                        "Saved" to SolarIcons.BOOKMARK,
                        "History" to SolarIcons.HISTORY,
                        "Files" to SolarIcons.DOWNLOAD,
                    ).forEach { (label, icon) ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(DemoMetrics.TileSize)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(tokens.dockFill),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = icon,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(DemoMetrics.IconMedium),
                                )
                            }
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                        .background(tokens.dockFill.copy(alpha = 0.72f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Recently closed",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    DemoTextLines(listOf(220.dp, 160.dp), 9.dp)
                }
            }
        }
        DemoEtchedBottomPill(
            domain = "",
            pageCount = 1,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun DemoEtchedBottomPill(
    domain: String,
    leadingEngine: SearchEngine? = null,
    pageCount: Int = 2,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Row(
        modifier = modifier
            .padding(bottom = 24.dp, start = 18.dp, end = 18.dp)
            .fillMaxWidth()
            .height(DemoMetrics.PillHeight)
            .etchedSoftShadow(shape = CircleShape, elevation = 10.dp, yOffset = 2.dp)
            .clip(CircleShape)
            .background(tokens.dockFill.copy(alpha = 0.94f))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leadingEngine != null) {
            SearchEngineLogo(engine = leadingEngine, size = DemoMetrics.IconCompact)
        } else {
            SolarIcon(
                icon = SolarIcons.SEARCH,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(DemoMetrics.IconCompact),
            )
        }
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
                .size(DemoMetrics.BadgeSize)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$pageCount",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onPrimaryContainer,
            )
        }
        SolarIcon(
            icon = SolarIcons.LAYOUT_GRID,
            contentDescription = null,
            tint = scheme.onSurface,
            modifier = Modifier.size(DemoMetrics.IconMedium),
        )
    }
}

/** 1. Welcome: real homepage and floating bottom bar. */
@Composable
internal fun OnboardingWelcomeDemo(
    brandLogo: @Composable (Modifier) -> Unit,
) {
    OnboardingDemoFrame {
        DemoEtchedHomepage(brandLogo = brandLogo, blankMode = false)
    }
}

/** 2. Search: typing in the bottom omnibox with results from the chosen engine. */
@Composable
internal fun OnboardingSearchDemo(
    engine: SearchEngine,
    animationsEnabled: Boolean,
    active: Boolean,
) {
    val query = "privacy guide"
    var typedLen by remember(engine.id, animationsEnabled, active) {
        mutableIntStateOf(if (!animationsEnabled) query.length else 0)
    }
    LaunchedEffect(engine.id, animationsEnabled, active) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            typedLen = query.length
            return@LaunchedEffect
        }
        while (true) {
            typedLen = 0
            delay(500)
            for (i in 1..query.length) {
                typedLen = i
                delay(75)
            }
            delay(2200)
        }
    }
    val shownQuery = query.take(typedLen)
    val showResults = typedLen >= 3
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val engineDomain = remember(engine.searchUrlTemplate) {
        engine.searchUrlTemplate.substringAfter("://").substringBefore("/").removePrefix("www.")
    }

    OnboardingDemoFrame {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                .padding(horizontal = 18.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            AnimatedVisibility(
                visible = showResults,
                enter = fadeIn(tween(if (animationsEnabled) 240 else 0)),
                exit = fadeOut(tween(if (animationsEnabled) 180 else 0)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        SearchEngineLogo(engine = engine, size = DemoMetrics.IconCompact)
                        Text(
                            text = "Results from ${engine.name}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    listOf(
                        "Browser Privacy Basics" to "$engineDomain · Top result",
                        "Block Trackers & Cookies" to "etchedbrowser.app · Guide",
                        "Encrypted DNS Explained" to "docs.example.org · Reference",
                    ).forEach { (title, sub) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                                .background(tokens.dockFill.copy(alpha = 0.88f))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = sub,
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(DemoMetrics.PillHeight)
                    .etchedSoftShadow(shape = CircleShape, elevation = 10.dp, yOffset = 2.dp)
                    .clip(CircleShape)
                    .background(tokens.dockFill)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(DemoMetrics.PanelChip)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SearchEngineLogo(engine = engine, size = DemoMetrics.IconMedium)
                }
                Text(
                    text = shownQuery.ifEmpty { "Search ${engine.name}" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (shownQuery.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SolarIcon(
                    icon = SolarIcons.SEARCH,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(DemoMetrics.IconCompact),
                )
            }
            Spacer(Modifier.height(10.dp))
            val dark = tokens.isDark
            val kbBg = if (dark) OnboardingDemoPalette.KbDarkGround else OnboardingDemoPalette.KbLightGround
            val keyColor = if (dark) OnboardingDemoPalette.KbDarkKey else scheme.surfaceContainerLowest
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(kbBg)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(10, 9, 7).forEachIndexed { r, count ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = if (r == 1) 12.dp else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(count) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(DemoMetrics.BadgeSize)
                                    .background(keyColor, RoundedCornerShape(6.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 3. Privacy: ads collapsing and cookie banner responding to the selected mode. */
@Composable
internal fun OnboardingPrivacyDemo(
    blocking: Boolean,
    cookieMode: CookieBannerMode,
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val showBanner = cookieMode != CookieBannerMode.OFF
    var step by remember(blocking, cookieMode, animationsEnabled, active) {
        mutableIntStateOf(if (!animationsEnabled) 3 else 0)
    }
    LaunchedEffect(blocking, cookieMode, animationsEnabled, active) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            step = 3
            return@LaunchedEffect
        }
        while (true) {
            step = 0
            delay(1000)
            if (blocking) {
                step = 1
                delay(550)
                step = 2
                delay(550)
            } else {
                step = 2
                delay(650)
            }
            if (showBanner) {
                step = 3
            }
            delay(2100)
        }
    }
    val ad1Visible = !(blocking && step >= 1)
    val ad2Visible = !(blocking && step >= 2)
    val bannerVisible = showBanner && step < 3
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val blockedCount = (if (!ad1Visible) 1 else 0) + (if (!ad2Visible) 1 else 0)

    OnboardingDemoFrame {
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp)
                    .padding(top = 42.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "dailynews.example",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (blocking) scheme.primaryContainer else scheme.surfaceContainerHighest)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        SolarIcon(
                            icon = if (blocking) SolarIcons.SHIELD else SolarIcons.BROKEN_SHIELD,
                            contentDescription = null,
                            tint = if (blocking) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(DemoMetrics.MicroIcon),
                        )
                        Text(
                            text = if (blocking) "$blockedCount blocked" else "Shield off",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (blocking) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "How clean browsing feels",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                DemoTextLines(listOf(310.dp, 280.dp), 9.dp)

                AnimatedVisibility(
                    visible = ad1Visible,
                    exit = shrinkVertically(tween(if (animationsEnabled) 320 else 0)) + fadeOut(tween(if (animationsEnabled) 220 else 0)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.errorContainer.copy(alpha = 0.72f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(DemoMetrics.AdThumb)
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.error.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("AD", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = scheme.onErrorContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Sponsored banner", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.onErrorContainer)
                            Text("Tracker script embedded", fontSize = 11.sp, color = scheme.onErrorContainer.copy(alpha = 0.8f))
                        }
                    }
                }

                DemoTextLines(listOf(320.dp, 290.dp, 240.dp), 9.dp)

                AnimatedVisibility(
                    visible = ad2Visible,
                    exit = shrinkVertically(tween(if (animationsEnabled) 320 else 0)) + fadeOut(tween(if (animationsEnabled) 220 else 0)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.tertiaryContainer.copy(alpha = 0.72f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(DemoMetrics.AdThumb)
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.tertiary.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("AD", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = scheme.onTertiaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Pop-up promo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.onTertiaryContainer)
                            Text("Third-party ad frame", fontSize = 11.sp, color = scheme.onTertiaryContainer.copy(alpha = 0.8f))
                        }
                    }
                }

                DemoTextLines(listOf(300.dp, 220.dp), 9.dp)
            }

            AnimatedVisibility(
                visible = bannerVisible,
                enter = fadeIn(tween(if (animationsEnabled) 220 else 0)),
                exit = shrinkVertically(tween(if (animationsEnabled) 320 else 0), shrinkTowards = Alignment.Bottom) +
                    fadeOut(tween(if (animationsEnabled) 200 else 0)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 86.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .etchedSoftShadow(shape = RoundedCornerShape(DemoMetrics.CardCorner), elevation = 10.dp, yOffset = 2.dp)
                        .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                        .background(scheme.surfaceContainerHighest)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Cookie preferences", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val rejectActive = cookieMode == CookieBannerMode.DECLINE
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (rejectActive) scheme.primary else scheme.surfaceContainerHigh)
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "Reject all",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (rejectActive) scheme.onPrimary else scheme.onSurface,
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (!rejectActive) scheme.primary else scheme.surfaceContainerHigh)
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "Accept all",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (!rejectActive) scheme.onPrimary else scheme.onSurface,
                            )
                        }
                    }
                }
            }

            DemoEtchedBottomPill(
                domain = "dailynews.example",
                pageCount = 2,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            // Quiet reference to keep tokens used cleanly in light/dark themes.
            if (tokens.isDark) Spacer(Modifier.size(0.dp))
        }
    }
}

/** 4. Sync & restore: Spaces and tabs arriving smoothly in Etched. */
@Composable
internal fun OnboardingSyncDemo(
    active: Boolean,
    animationsEnabled: Boolean,
) {
    var revealed by remember(animationsEnabled, active) {
        mutableIntStateOf(if (!animationsEnabled) 4 else 0)
    }
    LaunchedEffect(animationsEnabled, active) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            revealed = 4
            return@LaunchedEffect
        }
        while (true) {
            revealed = 0
            delay(400)
            for (i in 1..4) {
                revealed = i
                delay(480)
            }
            delay(2000)
        }
    }
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val rows = listOf(
        Triple("Work Space", "6 tabs · synced", SolarIcons.TABS),
        Triple("Reading list", "4 bookmarks", SolarIcons.BOOKMARK),
        Triple("Project docs", "Pinned essential", SolarIcons.GLOBE),
        Triple("Recent tabs", "2 devices ready", SolarIcons.HISTORY),
    )

    OnboardingDemoFrame {
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(top = 48.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(DemoMetrics.PanelChip)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.RELOAD,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(DemoMetrics.IconCompact),
                        )
                    }
                    Column {
                        Text("Spaces & tabs", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                        Text("Synced or restored cleanly", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                rows.forEachIndexed { idx, (title, sub, icon) ->
                    val visible = idx < revealed
                    val progress by animateFloatAsState(
                        targetValue = if (visible) 1f else 0f,
                        animationSpec = if (animationsEnabled) SpringStep else tween(0),
                        label = "syncRow_$idx",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(DemoMetrics.CardHeight)
                            .graphicsLayer {
                                alpha = progress
                                translationY = (1f - progress) * 28.dp.toPx()
                            }
                            .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                            .background(tokens.dockFill)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(DemoMetrics.PanelChip)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = icon,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(DemoMetrics.IconCompact),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                            Text(sub, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        }
                        SolarIcon(
                            icon = SolarIcons.CHECK,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(DemoMetrics.IconSmall),
                        )
                    }
                }
            }
            DemoEtchedBottomPill(
                domain = "",
                pageCount = revealed.coerceAtLeast(1),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** 5. Default browser: tapping a link opens it straight in Etched. */
@Composable
internal fun OnboardingDefaultBrowserDemo(
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val sheet = remember { Animatable(if (!animationsEnabled) 1f else 0f) }
    val tap = remember { Animatable(0f) }
    LaunchedEffect(active, animationsEnabled) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            sheet.snapTo(1f)
            tap.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            sheet.snapTo(0f)
            tap.snapTo(0f)
            delay(850)
            tap.animateTo(1f, tween(220, easing = EaseOut))
            delay(180)
            tap.animateTo(0f, tween(220, easing = EaseOut))
            sheet.animateTo(1f, tween(520, easing = EaseInOut))
            delay(2000)
            sheet.animateTo(0f, tween(380, easing = EaseInOut))
            delay(500)
        }
    }
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors

    OnboardingDemoFrame {
        Box(Modifier.fillMaxSize().background(scheme.surfaceContainerLow)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 48.dp)
                    .graphicsLayer {
                        val s = 1f - 0.05f * sheet.value
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.35f * sheet.value
                    },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Messages", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                        .background(scheme.surfaceContainerHighest)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Check out this article when you have a minute:", fontSize = 15.sp, color = scheme.onSurface)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val s = 1f - 0.04f * tap.value
                                scaleX = s
                                scaleY = s
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.primaryContainer.copy(alpha = 0.6f + 0.3f * tap.value))
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "docs.example.org/notes",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - sheet.value) * size.height
                    }
                    .clip(RoundedCornerShape(topStart = DemoMetrics.SheetCorner, topEnd = DemoMetrics.SheetCorner))
                    .background(scheme.background),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp)
                        .padding(top = 42.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.30f)),
                    )
                    Text("Opened in Etched", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
                    Text("Project release notes", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                    DemoTextLines(listOf(310.dp, 280.dp, 295.dp, 220.dp, 305.dp, 250.dp), 10.dp)
                }
                DemoEtchedBottomPill(
                    domain = "docs.example.org",
                    pageCount = 1,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            if (tokens.isDark) Spacer(Modifier.size(0.dp))
        }
    }
}

/** 6. Start: live preview of Start page vs Blank tab. */
@Composable
internal fun OnboardingStartDemo(
    behavior: NewTabBehavior,
    brandLogo: @Composable (Modifier) -> Unit,
) {
    OnboardingDemoFrame {
        DemoEtchedHomepage(
            brandLogo = brandLogo,
            blankMode = behavior == NewTabBehavior.BLANK,
        )
    }
}

/** 7. More: swiping the real homepage left into the 4 panels drawer. */
@Composable
internal fun OnboardingPanelsDemo(
    brandLogo: @Composable (Modifier) -> Unit,
    active: Boolean,
    animationsEnabled: Boolean,
) {
    val drawer = remember { Animatable(if (!animationsEnabled) 1f else 0f) }
    var activePanel by remember(animationsEnabled, active) {
        mutableIntStateOf(if (!animationsEnabled) 1 else 0)
    }
    LaunchedEffect(active, animationsEnabled) {
        if (!active) return@LaunchedEffect
        if (!animationsEnabled) {
            drawer.snapTo(1f)
            activePanel = 1
            return@LaunchedEffect
        }
        while (true) {
            drawer.snapTo(0f)
            activePanel = 0
            delay(900)
            drawer.animateTo(1f, SpringStep)
            for (p in 0..3) {
                activePanel = p
                delay(720)
            }
            drawer.animateTo(0f, SpringStep)
            delay(700)
        }
    }

    val panels = listOf(
        Triple("Bookmarks", SolarIcons.BOOKMARK, listOf("Design notes", "Reading list", "Docs")),
        Triple("Spaces", SolarIcons.TABS, listOf("Main · 4 tabs", "Work · 6 tabs", "Essentials")),
        Triple("History", SolarIcons.HISTORY, listOf("Today", "Yesterday", "This week")),
        Triple("Downloads", SolarIcons.DOWNLOAD, listOf("report.pdf", "archive.zip", "notes.md")),
    )
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors

    OnboardingDemoFrame {
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            val (title, _, rows) = panels[activePanel.coerceIn(panels.indices)]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = (MOCK_W - DRAWER_TRAVEL + 18f).dp, end = 20.dp, top = 52.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                rows.forEach { label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(DemoMetrics.RowHeight)
                            .clip(RoundedCornerShape(DemoMetrics.CardCorner))
                            .background(tokens.dockFill)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(tokens.dockFill)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    panels.forEachIndexed { idx, (_, icon, _) ->
                        Box(
                            Modifier
                                .size(DemoMetrics.PanelChip)
                                .clip(CircleShape)
                                .background(if (idx == activePanel) scheme.primaryContainer else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = icon,
                                contentDescription = null,
                                tint = if (idx == activePanel) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier.size(DemoMetrics.IconCompact),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = -DRAWER_TRAVEL * density * drawer.value
                        val moving = drawer.value > 0.01f
                        shape = RoundedCornerShape(if (moving) 30.dp else 0.dp)
                        clip = moving
                    },
            ) {
                DemoEtchedHomepage(brandLogo = brandLogo, blankMode = false)
            }
        }
    }
}
