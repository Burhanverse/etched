// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

package com.etched.browser.coreui.components

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Marks Compose text inputs inside [content] with [EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING]
 * when [enabled] is true so keyboards avoid learning typed URLs, queries, or form text.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun IncognitoKeyboardScope(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val active by rememberUpdatedState(enabled)
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                        val connection = request.createInputConnection(outAttributes)
                        if (active) {
                            outAttributes.imeOptions =
                                outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        }
                        return connection
                    }
                },
            )
        },
        content = content,
    )
}
