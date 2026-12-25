// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.browser.FindBarController
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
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
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { onHeightChanged(it.height + bottomPadPxState) }
                .then(
                    if (docked) Modifier else Modifier.padding(start = 12.dp, end = 12.dp),
                ),
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                glassIntensity = glassIntensity,
                shape = if (docked) {
                    RoundedCornerShape(0.dp)
                } else {
                    RoundedCornerShape(28.dp)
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 8.dp,
                            end = 8.dp,
                            top = 8.dp,
                            bottom = with(density) { insidePadPxState.toDp() },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Borderless tonal text field (no outline anywhere).
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .etchedSoftShadow(shape = CircleShape, elevation = 4.dp, yOffset = 1.dp)
                            .background(scheme.surfaceContainerHigh.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Search,
                            ),
                            keyboardActions = KeyboardActions(onSearch = { if (canNavigate) onNext() }),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 16.dp, end = if (query.isNotEmpty()) 48.dp else 16.dp)
                                .focusRequester(focusRequester)
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) {
                                        androidx.core.view.ViewCompat.requestApplyInsets(rootView)
                                    }
                                }
                                .semantics { contentDescription = "Find on page" },
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = "Find in page",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(48.dp)
                                    .etchedClickable(
                                        shape = CircleShape,
                                        onClickLabel = "Clear find query",
                                        onClick = { onQueryChange("") },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_CLOSE,
                                    contentDescription = "Clear find query",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = FindBarController.counterText(current, total),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (noMatches) scheme.error else scheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .width(52.dp)
                            .semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = FindBarController.semanticsText(current, total, wrapped)
                            },
                    )
                    FindCircleButton(
                        label = "Previous match",
                        enabled = canNavigate,
                        onClick = onPrev,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                            contentDescription = "Previous match",
                            tint = if (canNavigate) scheme.onSurface else scheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = 180f },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    FindCircleButton(
                        label = "Next match",
                        enabled = canNavigate,
                        onClick = onNext,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                            contentDescription = "Next match",
                            tint = if (canNavigate) scheme.onSurface else scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    FindCircleButton(
                        label = "Close find bar",
                        enabled = true,
                        onClick = onClose,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Close find bar",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FindCircleButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        // Tonal shadowed circle behind the icon (pill element style);
        // the dock/pill backdrop shows through the same glass kit.
        Box(
            modifier = Modifier
                .size(40.dp)
                .etchedSoftShadow(shape = CircleShape, elevation = 4.dp, yOffset = 1.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f), CircleShape),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .etchedClickable(shape = CircleShape, onClickLabel = label, enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
    }
}
