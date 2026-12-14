// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

object EtchedMotion {
    const val SCRIM_ALPHA = 0.36f
    const val SCRIM_FADE_MS = 180
    const val DISMISS_EASE_MS = 160
    const val BACKDROP_FADE_MS = 120
    const val PRESS_DOWN_MS = 80
    const val COLOR_CROSSFADE_MS = 120
    const val OVERLAY_TRANSITION_MS = 160

    val SheetOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 380f,
    )

    val PressReleaseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 380f,
    )
}

fun isReduceMotionEnabled(context: Context): Boolean {
    val animScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return animScale == 0f
}

fun isReduceTransparencyOrPowerSave(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (pm?.isPowerSaveMode == true) return true
    return isReduceMotionEnabled(context)
}

@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { !isReduceMotionEnabled(context) }
}
