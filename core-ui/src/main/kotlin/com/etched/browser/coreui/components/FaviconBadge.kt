// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.engineapi.FaviconContrastAnalyzer

/**
 * Renders a site or search-engine favicon inside an existing tonal container with:
 * - Smooth high-quality upscaling at a smaller inner size for low-res (<32px) icons
 * - Automatic neutral contrast base plate for low-contrast transparent/monochrome icons
 * - Short crossfade from [fallback] (0ms when reduce-motion is active) and zero layout shift.
 */
@Composable
fun FaviconImage(
    state: FaviconLoadState,
    size: Dp = 22.dp,
    cornerRadius: Dp = 6.dp,
    chipBackgroundColor: Color = MaterialTheme.colorScheme.primaryContainer,
    animationsEnabled: Boolean = true,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    val ready = state as? FaviconLoadState.Ready
    val isReady = ready != null && !ready.bitmap.isRecycled

    Crossfade(
        targetState = isReady,
        animationSpec = tween(durationMillis = if (animationsEnabled) 150 else 0),
        label = "faviconCrossfade",
        modifier = modifier,
    ) { showIcon ->
        if (showIcon && ready != null && !ready.bitmap.isRecycled) {
            val isLowRes = ready.rawWidth < 32 && ready.rawHeight < 32
            val innerSize = if (isLowRes) (size * 0.72f).coerceAtLeast(12.dp) else size
            val plate = FaviconContrastAnalyzer.chooseContrastPlate(
                stats = ready.pixelStats,
                chipBgLuminance = chipBackgroundColor.luminance(),
            )
            val scheme = MaterialTheme.colorScheme
            val darkTheme = isSystemInDarkTheme()
            val plateColor = when (plate) {
                FaviconContrastAnalyzer.ContrastPlate.LIGHT ->
                    if (darkTheme) scheme.onSurface.copy(alpha = 0.90f) else scheme.surfaceContainerLowest
                FaviconContrastAnalyzer.ContrastPlate.DARK ->
                    if (darkTheme) scheme.surfaceContainerLowest else scheme.inverseSurface
                FaviconContrastAnalyzer.ContrastPlate.NONE -> Color.Transparent
            }
            val outerSize = if (plate != FaviconContrastAnalyzer.ContrastPlate.NONE) size + 4.dp else size

            Box(
                modifier = Modifier
                    .size(outerSize)
                    .then(
                        if (plate != FaviconContrastAnalyzer.ContrastPlate.NONE) {
                            Modifier
                                .clip(RoundedCornerShape(cornerRadius + 2.dp))
                                .background(plateColor)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = ready.bitmap.asImageBitmap(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .size(innerSize)
                        .clip(RoundedCornerShape(if (isLowRes) 3.dp else cornerRadius)),
                )
            }
        } else {
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center,
            ) {
                fallback()
            }
        }
    }
}
