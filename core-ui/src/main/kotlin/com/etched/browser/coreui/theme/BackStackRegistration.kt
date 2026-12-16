// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.BackStack

/** The single central back stack, provided by the shell around all surfaces. */
val LocalBackStack = staticCompositionLocalOf<BackStack?> { null }

/**
 * Registers a back handler with the central [BackStack] instead of using a
 * raw BackHandler. Enabled state and action are read live at dispatch time.
 * Every surface that can be dismissed by back must register through here.
 */
@Composable
fun RegisterBackHandler(priority: BackPriority, enabled: Boolean = true, action: () -> Unit) {
    val stack = LocalBackStack.current ?: return
    val currentEnabled by rememberUpdatedState(enabled)
    val currentAction by rememberUpdatedState(action)
    DisposableEffect(stack, priority) {
        val entry = stack.register(priority, { currentEnabled }) { currentAction() }
        onDispose { stack.unregister(entry) }
    }
}
