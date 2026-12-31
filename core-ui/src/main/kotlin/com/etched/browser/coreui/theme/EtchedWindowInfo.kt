// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.EtchedAdaptiveLayout
import com.etched.browser.browser.EtchedWindowMetrics
import com.etched.browser.browser.FoldableState
import kotlin.math.roundToInt

/**
 * Single shared window-class source for the current window (fold, unfold, rotate,
 * split-screen, multi-window). Never read window dimensions from `LocalConfiguration`
 * directly inside UI composables.
 */
val LocalEtchedWindowInfo = compositionLocalOf {
    EtchedWindowMetrics.fromDp(widthDp = 360, heightDp = 800)
}

/** Active foldable posture and separating hinge bounds for the current window. */
val LocalEtchedFoldableState = compositionLocalOf {
    FoldableState()
}

/** Shared dp constants derived from [EtchedAdaptiveLayout]. */
object EtchedAdaptiveDimens {
    val MaxContentWidth: Dp = EtchedAdaptiveLayout.MAX_CONTENT_WIDTH_DP.dp
    val AdaptiveGridCellMin: Dp = EtchedAdaptiveLayout.ADAPTIVE_GRID_CELL_MIN_DP.dp
    val TabletCommandPopupMaxWidth: Dp = EtchedAdaptiveLayout.TABLET_COMMAND_POPUP_MAX_WIDTH_DP.dp
    val SettingsListPaneWidth: Dp = EtchedAdaptiveLayout.SETTINGS_LIST_PANE_WIDTH_DP.dp
    val TabStripHeight: Dp = EtchedAdaptiveLayout.TAB_STRIP_HEIGHT_DP.dp
}

/**
 * Prevents Android's fullscreen extract IME editor from covering the viewport
 * on short-height windows (such as phone landscape).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NoExtractUiTextInput(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val wrapped = PlatformTextInputMethodRequest { outAttributes ->
                val connection = request.createInputConnection(outAttributes)
                outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                connection
            }
            nextHandler.startInputMethod(wrapped)
        },
        content = content,
    )
}

/**
 * Computes [EtchedWindowMetrics] from the live Compose window container size
 * (`LocalWindowInfo.current.containerSize`) and density so multi-window, fold,
 * and rotation updates apply immediately without relying on device metrics.
 */
@Composable
fun ProvideEtchedWindowInfo(
    overrideMetrics: EtchedWindowMetrics? = null,
    content: @Composable () -> Unit,
) {
    val metrics = if (overrideMetrics != null) {
        overrideMetrics
    } else {
        val containerSize = LocalWindowInfo.current.containerSize
        val density = LocalDensity.current.density.coerceAtLeast(1f)
        val widthDp = (containerSize.width / density).roundToInt()
        val heightDp = (containerSize.height / density).roundToInt()
        remember(widthDp, heightDp) {
            if (widthDp > 0 && heightDp > 0) {
                EtchedWindowMetrics.fromDp(widthDp, heightDp)
            } else {
                EtchedWindowMetrics.fromDp(widthDp = 360, heightDp = 800)
            }
        }
    }
    CompositionLocalProvider(LocalEtchedWindowInfo provides metrics) {
        content()
    }
}
