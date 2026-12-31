// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.browser.FindBarController
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.etchedSoftShadow
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/**
 * Compact glass find bar docked directly above the keyboard (or the
 * navigation inset when the keyboard is closed). One row: borderless
 * tonal text field, live counter, Previous/Next/Close glass circles —
 * the same element style as the bottom pill. In docked mode the surface
 * is the square edge-to-edge dock; in floating mode it is a capsule
 * with the pill's margins. Row geometry is identical in both modes.
 */
@Composable
fun FindInPageBar(
    query: String,
    current: Int,
    total: Int,
    wrapped: Boolean,
    docked: Boolean,
    hazeState: HazeState?,
    hasHazeSource: Boolean,
    backdropSnapshot: Bitmap?,
    backdropState: GlassBlurState,
    isCroppedBackdrop: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onClose: () -> Unit,
    onHeightChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    val scheme = MaterialTheme.colorScheme
    val canNavigate = FindBarController.canNavigate(total)
    val noMatches = FindBarController.isNoMatches(query, total)
    // Bottom anchoring (single inset owner): position is a pure function
    // of the CURRENT root window insets, read live from the root view —
    // never from composition-cached values (which lag the IME animation
    // and left the bar mid-screen until the next recomposition). The
    // layout-time safeguard below re-derives it on every layout pass and
    // snaps any drift within a frame; requestApplyInsets on show/focus
    // guarantees the first frame already has final insets.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rootView = androidx.compose.ui.platform.LocalView.current
    val marginPx = with(density) { DockedBarGeometry.BOTTOM_MARGIN_DP.dp.roundToPx() }
    val glassPadPx = with(density) {
        com.etched.browser.browser.FindBarPlacement.GLASS_VERTICAL_PAD_DP.dp.roundToPx()
    }
    fun liveOffsetsPx(): Pair<Int, Int> {
        val insets = androidx.core.view.ViewCompat.getRootWindowInsets(rootView)
        val imePx = insets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val navPx = insets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        return com.etched.browser.browser.FindBarPlacement.bottomOffsetPx(
            imeBottomPx = imePx,
            navigationBottomPx = navPx,
            docked = docked,
            floatingMarginPx = marginPx,
            glassPadPx = glassPadPx,
        ) to com.etched.browser.browser.FindBarPlacement.insideGlassBottomPadPx(
            imeBottomPx = imePx,
            navigationBottomPx = navPx,
            docked = docked,
            floatingMarginPx = marginPx,
            glassPadPx = glassPadPx,
        )
    }
    var bottomPadPxState by remember { mutableIntStateOf(liveOffsetsPx().first) }
    var insidePadPxState by remember { mutableIntStateOf(liveOffsetsPx().second) }
    LaunchedEffect(Unit) {
        androidx.core.view.ViewCompat.requestApplyInsets(rootView)
    }
    // Cancel-safe enter: fixed-distance slide + fade from remembered
    // animatables (no size-captured offsets); rest state alpha 1 / ty 0.
    val animationsEnabled = rememberAnimationsEnabled()
    val enterSlidePx = remember {
        androidx.compose.animation.core.Animatable(
            if (animationsEnabled) with(density) { 48.dp.toPx() } else 0f,
        )
    }
    val enterFade = remember {
        androidx.compose.animation.core.Animatable(if (animationsEnabled) 0f else 1f)
    }
    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            launch { enterFade.animateTo(1f, androidx.compose.animation.core.tween(180)) }
            enterSlidePx.animateTo(0f, androidx.compose.animation.core.tween(180))
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = enterSlidePx.value
                alpha = enterFade.value
            }
            .onGloballyPositioned {
                val (expectedOffset, expectedInside) = liveOffsetsPx()
                if (expectedOffset != bottomPadPxState || expectedInside != insidePadPxState) {
                    if (com.etched.browser.coreui.BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "etched.findbar",
                            "snap offset=$expectedOffset inside=$expectedInside docked=$docked",
                        )
                    }
                    bottomPadPxState = expectedOffset
                    insidePadPxState = expectedInside
                }
            }
            .padding(bottom = with(density) { bottomPadPxState.toDp() }),
    ) {
        val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { onHeightChanged(it.height + bottomPadPxState) }
                .then(
                    if (docked) {
                        Modifier
                    } else {
                        Modifier
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                            .padding(horizontal = EtchedUiTokens.ScreenMargin)
                    },
                ),
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = if (docked) {
                    RoundedCornerShape(0.dp)
                } else {
                    RoundedCornerShape(EtchedUiTokens.SheetCornerRadius)
                },
                hasHazeSource = hasHazeSource,
                backdropSnapshot = backdropSnapshot,
                backdropState = backdropState,
                isCroppedBackdrop = isCroppedBackdrop,
                blurRadius = 40.dp,
                elevated = true,
                shadowYOffset = if (docked) (-3).dp else 3.dp,
                tintOverride = if (docked) scheme.surfaceContainerHigh else null,
                tintAlphaOverride = if (docked) DockedBarGeometry.DOCK_TINT_ALPHA else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val inset = EtchedUiTokens.CompactCapsuleInset
                EtchedControlRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = inset,
                            end = inset,
                            top = inset,
                            bottom = with(density) { insidePadPxState.toDp() },
                        ),
                    horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap),
                ) {
                    val tonalCircleBg = scheme.surfaceContainerHigh.copy(alpha = 0.55f)
                    // Borderless tonal text field (no outline anywhere).
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .etchedSoftShadow(shape = CircleShape, elevation = 4.dp, yOffset = 1.dp)
                            .background(tonalCircleBg, CircleShape),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val queryState = rememberSyncedTextFieldState(
                            value = query,
                            onValueChange = onQueryChange,
                        )
                        com.etched.browser.coreui.theme.NoExtractUiTextInput(
                            enabled = com.etched.browser.browser.EtchedAdaptiveLayout.shouldUseNoExtractUi(windowInfo),
                        ) {
                        BasicTextField(
                            state = queryState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = scheme.onSurface,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            cursorBrush = SolidColor(scheme.primary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Search,
                            ),
                            onKeyboardAction = {
                                val current = queryState.text.toString()
                                if (current != query) onQueryChange(current)
                                if (canNavigate || current.isNotEmpty()) onNext()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = EtchedUiTokens.ControlPaddingHorizontal,
                                    end = if (queryState.text.isNotEmpty()) EtchedUiTokens.ControlHeight else EtchedUiTokens.ControlPaddingHorizontal,
                                )
                                .focusRequester(focusRequester)
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) {
                                        androidx.core.view.ViewCompat.requestApplyInsets(rootView)
                                    }
                                }
                                .semantics { contentDescription = "Find on page" },
                            decorator = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (queryState.text.isEmpty()) {
                                        Text(
                                            text = "Find in page",
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        }
                        if (queryState.text.isNotEmpty()) {
                            EtchedRoundButton(
                                icon = SolarIcons.OUTLINE_CLOSE,
                                contentDescription = "Clear find query",
                                contentColor = scheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                onClick = {
                                    queryState.clearText()
                                    onQueryChange("")
                                },
                            )
                        }
                    }
                    Text(
                        text = FindBarController.counterText(current, total),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = if (noMatches) scheme.error else scheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .width(44.dp)
                            .semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = FindBarController.semanticsText(current, total, wrapped)
                            },
                    )
                    EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                        contentDescription = "Previous match",
                        enabled = canNavigate,
                        containerColor = tonalCircleBg,
                        contentColor = if (canNavigate) scheme.onSurface else scheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { rotationZ = 180f },
                        onClick = onPrev,
                    )
                    EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                        contentDescription = "Next match",
                        enabled = canNavigate,
                        containerColor = tonalCircleBg,
                        contentColor = if (canNavigate) scheme.onSurface else scheme.onSurfaceVariant,
                        onClick = onNext,
                    )
                    EtchedRoundButton(
                        icon = SolarIcons.OUTLINE_CLOSE,
                        contentDescription = "Close find bar",
                        containerColor = tonalCircleBg,
                        contentColor = scheme.onSurface,
                        onClick = onClose,
                    )
                }
            }
        }
    }
}
