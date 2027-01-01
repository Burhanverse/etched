// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.pow

object EtchedMotion {
    const val SCRIM_ALPHA = 0.36f
    const val SCRIM_FADE_MS = 180
    const val DISMISS_EASE_MS = 160
    const val BACKDROP_FADE_MS = 120
    const val PRESS_DOWN_MS = 80
    const val COLOR_CROSSFADE_MS = 120
    const val OVERLAY_TRANSITION_MS = 160

    /** Maps SwiftUI `.spring(response: r, dampingFraction: d)` stiffness to Compose. */
    fun springStiffness(responseSeconds: Double): Float =
        (2.0 * PI / responseSeconds).pow(2).toFloat()

    // Tara-matched spring catalog (instant interruptible response).
    const val DampingTilePress = 0.75f
    val StiffnessTilePress: Float = springStiffness(0.25)

    const val DampingSwitchSelect = 0.85f
    val StiffnessSwitchSelect: Float = springStiffness(0.30)

    const val DampingFolderBody = 0.80f
    val StiffnessFolderBody: Float = springStiffness(0.35)

    // Critically damped so icon/layout reveals never overshoot.
    const val DampingFolderIcon = 1.00f
    val StiffnessFolderIcon: Float = springStiffness(0.30)

    const val DampingSharePicker = 0.80f
    val StiffnessSharePicker: Float = springStiffness(0.28)

    const val DampingShareResult = 0.80f
    val StiffnessShareResult: Float = springStiffness(0.30)

    const val DampingSwitcherExtra = 0.80f
    val StiffnessSwitcherExtra: Float = springStiffness(0.25)

    const val TilePressScale = 0.95f
    const val TilePressAlpha = 0.85f

    val TilePressSpring: SpringSpec<Float> = spring(
        dampingRatio = DampingTilePress,
        stiffness = StiffnessTilePress,
    )

    val SheetOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = DampingSwitchSelect,
        stiffness = StiffnessSwitchSelect,
    )

    val PressReleaseSpring: SpringSpec<Float> = TilePressSpring

    fun <T> specOrSnap(
        animationsEnabled: Boolean,
        dampingRatio: Float,
        stiffness: Float,
    ): AnimationSpec<T> = if (animationsEnabled) {
        spring(dampingRatio = dampingRatio, stiffness = stiffness)
    } else {
        snap()
    }
}

@Composable
fun <T> etchedSpring(dampingRatio: Float, stiffness: Float): AnimationSpec<T> =
    EtchedMotion.specOrSnap(rememberAnimationsEnabled(), dampingRatio, stiffness)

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
