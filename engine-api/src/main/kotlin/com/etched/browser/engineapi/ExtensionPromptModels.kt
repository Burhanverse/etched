// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

enum class ExtensionPromptKind {
    INSTALL,
    UPDATE,
    OPTIONAL,
}

sealed class ExtensionInstallEvent {
    data class Installed(val extensionId: String, val name: String) : ExtensionInstallEvent()
    data class Failed(val extensionName: String?, val message: String) : ExtensionInstallEvent()
}

object ExtensionPermissionLabels {
    private val KNOWN = mapOf(
        "<all_urls>" to "Access your data for all websites",
        "tabs" to "Access browser tabs",
        "activeTab" to "Access the current tab when you tap the extension",
        "webRequest" to "Monitor network requests",
        "webRequestBlocking" to "Block or modify network requests",
        "storage" to "Store data locally",
        "unlimitedStorage" to "Store unlimited local data",
        "cookies" to "Read and modify cookies",
        "history" to "Access browsing history",
        "bookmarks" to "Read and modify bookmarks",
        "downloads" to "Download files and read download history",
        "notifications" to "Display notifications",
        "clipboardRead" to "Get data from the clipboard",
        "clipboardWrite" to "Input data to the clipboard",
        "privacy" to "Read and modify privacy settings",
        "proxy" to "Control browser proxy settings",
        "nativeMessaging" to "Exchange messages with Etched",
        "contextMenus" to "Add items to context menus",
        "webNavigation" to "Monitor navigation events",
    )

    private val DATA_COLLECTION = mapOf(
        "technicalAndInteraction" to "Technical and interaction data",
        "locationInfo" to "Location information",
        "searchTerms" to "Search terms",
        "browsingActivity" to "Browsing activity",
        "websiteContent" to "Website content",
        "personallyIdentifyingInfo" to "Personally identifying information",
        "healthInfo" to "Health information",
        "financialAndPaymentInfo" to "Financial and payment information",
        "authenticationInfo" to "Authentication information",
        "personalCommunications" to "Personal communications",
    )

    fun describe(permission: String): String {
        KNOWN[permission]?.let { return it }
        if (permission.contains("://")) {
            return "Access your data on $permission"
        }
        return permission
    }

    fun describeDataCollection(permission: String): String =
        DATA_COLLECTION[permission] ?: permission
}

enum class ExtensionPromptPhase {
    IDLE,
    SHOWN,
    ACCEPTED,
    DENIED,
    DISMISSED,
    ERROR,
}

data class ExtensionPromptUiState(
    val phase: ExtensionPromptPhase = ExtensionPromptPhase.IDLE,
    val prompt: ExtensionInstallPrompt? = null,
    val allowInPrivate: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Pure state machine governing WebExtension install/update/optional permission prompts.
 */
class ExtensionPromptStateMachine {
    var state: ExtensionPromptUiState = ExtensionPromptUiState()
        private set

    fun show(prompt: ExtensionInstallPrompt): ExtensionPromptUiState {
        state = ExtensionPromptUiState(
            phase = ExtensionPromptPhase.SHOWN,
            prompt = prompt,
            allowInPrivate = false,
            errorMessage = null,
        )
        return state
    }

    fun accept(allowInPrivate: Boolean): ExtensionPromptUiState {
        val current = state.prompt ?: return state
        current.onResult(true, allowInPrivate)
        state = state.copy(
            phase = ExtensionPromptPhase.ACCEPTED,
            allowInPrivate = allowInPrivate,
        )
        return state
    }

    fun deny(): ExtensionPromptUiState {
        val current = state.prompt ?: return state
        current.onResult(false, false)
        state = state.copy(
            phase = ExtensionPromptPhase.DENIED,
            allowInPrivate = false,
        )
        return state
    }

    fun dismiss(): ExtensionPromptUiState {
        val current = state.prompt ?: return state
        current.onResult(false, false)
        state = state.copy(
            phase = ExtensionPromptPhase.DISMISSED,
            allowInPrivate = false,
        )
        return state
    }

    fun fail(message: String): ExtensionPromptUiState {
        state = state.copy(
            phase = ExtensionPromptPhase.ERROR,
            errorMessage = message,
        )
        return state
    }

    fun clear(): ExtensionPromptUiState {
        state = ExtensionPromptUiState()
        return state
    }
}
