// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.util.concurrent.atomic.AtomicBoolean

data class WebChoiceItem(
    val id: String,
    val label: String,
    val selected: Boolean = false,
    val disabled: Boolean = false,
    val isSeparator: Boolean = false,
)

enum class WebChoiceMode {
    MENU,
    SINGLE,
    MULTIPLE,
}

sealed class WebPromptKind {
    data class Alert(val message: String) : WebPromptKind()
    data class Confirm(val message: String) : WebPromptKind()
    data class Text(val message: String, val defaultValue: String = "") : WebPromptKind()
    data class Choice(
        val message: String,
        val mode: WebChoiceMode,
        val items: List<WebChoiceItem>,
    ) : WebPromptKind()
    data class Auth(
        val message: String,
        val usernameDefault: String = "",
        val passwordOnly: Boolean = false,
    ) : WebPromptKind()
    data object BeforeUnload : WebPromptKind()
    data object RepostConfirm : WebPromptKind()
    data class Popup(val targetUri: String) : WebPromptKind()
}

sealed class WebPromptOutcome {
    data object Dismissed : WebPromptOutcome()
    data object Confirmed : WebPromptOutcome()
    data class Button(val positive: Boolean) : WebPromptOutcome()
    data class TextValue(val value: String) : WebPromptOutcome()
    data class Choices(val selectedIds: List<String>) : WebPromptOutcome()
    data class AuthCredentials(val username: String?, val password: String) : WebPromptOutcome()
    data class Allow(val allowed: Boolean) : WebPromptOutcome()
}

/**
 * Single-use prompt request whose responder is guaranteed to run at most once.
 */
class WebPromptRequest(
    val id: String,
    val tabId: String,
    val title: String,
    val kind: WebPromptKind,
    private val responder: (WebPromptOutcome) -> Unit,
) {
    private val completed = AtomicBoolean(false)

    val isCompleted: Boolean
        get() = completed.get()

    fun complete(outcome: WebPromptOutcome): Boolean {
        if (!completed.compareAndSet(false, true)) return false
        responder(outcome)
        return true
    }
}
