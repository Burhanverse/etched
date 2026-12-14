// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.etched.browser.coreui.theme.EtchedThemeTokens
import kotlin.math.roundToInt

/**
 * Pure-Compose video viewport host for Picture-in-Picture and HTML5 fullscreen presentation,
 * removing chrome insets and reporting window bounds for smooth PiP sourceRectHint transitions.
 */
@Composable
fun PipVideoViewportHost(
    isVideoOnlyPresentation: Boolean,
    isFullscreen: Boolean,
    onExitFullscreen: () -> Unit,
    onVideoBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val immersive = isVideoOnlyPresentation || isFullscreen
    BackHandler(enabled = isFullscreen && !isVideoOnlyPresentation, onBack = onExitFullscreen)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (immersive) Color.Black else EtchedThemeTokens.colors.canvas)
            .then(if (immersive) Modifier else Modifier.statusBarsPadding())
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInWindow()
                val rect = Rect(
                    bounds.left.roundToInt(),
                    bounds.top.roundToInt(),
                    bounds.right.roundToInt(),
                    bounds.bottom.roundToInt(),
                )
                if (!rect.isEmpty) {
                    onVideoBoundsChanged(rect)
                }
            },
    ) {
        content()
    }
}
