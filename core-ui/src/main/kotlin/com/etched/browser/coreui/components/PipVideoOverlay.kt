// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.etchedSoftShadow
import kotlin.math.roundToInt

/**
 * Pure-Compose video viewport host for Android Picture-in-Picture and the single-renderer
 * in-app floating PiP / mini-player, reporting window bounds for smooth transitions and
 * mounting a flicker-free restoration cover until compositor/readback gates settle.
 */
@Composable
fun PipVideoViewportHost(
    isVideoOnlyPresentation: Boolean,
    isMiniPlayerMode: Boolean = false,
    isRestorationCoverVisible: Boolean = false,
    onVideoBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    miniPlayerOverlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val hostModifier = if (isMiniPlayerMode) {
        modifier
            .etchedSoftShadow(shape = RoundedCornerShape(20.dp), elevation = 10.dp, yOffset = 2.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    } else {
        modifier
            .fillMaxSize()
            .background(if (isVideoOnlyPresentation) Color.Black else EtchedThemeTokens.colors.canvas)
        // Safe-area top/left/right margins are owned by the shell's SafeAreaRules plan
        // (applied via padding on this host's modifier); do NOT also statusBarsPadding here
        // or the inset is applied twice. Fullscreen/videoOnly stays truly edge-to-edge.
    }

    Box(
        modifier = hostModifier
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
        if (isMiniPlayerMode && !isVideoOnlyPresentation) {
            miniPlayerOverlay()
        }
        if (isRestorationCoverVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )
        }
    }
}
