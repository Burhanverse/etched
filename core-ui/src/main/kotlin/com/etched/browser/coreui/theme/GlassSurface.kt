// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/**
 * Haze frosted glass container with automatic solid-tint fallback when Classic mode,
 * battery saver, or reduce-transparency is active (RULE-05).
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float = 0.78f,
    shape: Shape = RoundedCornerShape(24.dp),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val allowBlur = remember(glassEnabled, hazeState) {
        glassEnabled && hazeState != null && !isReduceTransparencyOrPowerSave(context)
    }
    val rimColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val fallbackBg = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val tintBg = MaterialTheme.colorScheme.surface.copy(alpha = glassIntensity.coerceIn(0.66f, 0.86f))

    val styled = if (allowBlur && hazeState != null) {
        modifier
            .clip(shape)
            .hazeEffect(state = hazeState, style = HazeMaterials.thin(containerColor = tintBg))
            .border(1.dp, rimColor, shape)
    } else {
        modifier
            .clip(shape)
            .background(fallbackBg)
            .border(1.dp, rimColor, shape)
    }

    Box(modifier = styled, content = content)
}

/**
 * Renders the captured GeckoView snapshot bitmap as a Haze source behind frosted sheets/switcher
 * so SurfaceView stays on the fast browsing path.
 */
@Composable
fun SnapshotBlurBackdrop(
    snapshot: Bitmap?,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .hazeSource(hazeState)
            .background(bg),
    ) {
        if (snapshot != null && !snapshot.isRecycled) {
            Image(
                bitmap = snapshot.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun isReduceTransparencyOrPowerSave(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (pm?.isPowerSaveMode == true) return true
    val animScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return animScale == 0f
}
