// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

data class AppLinkNavRequest(
    val tabId: String,
    val url: String,
    val currentPageUrl: String?,
    val isPrivate: Boolean,
    val hasUserGesture: Boolean,
    val isDirectNavigation: Boolean,
    val isTypedNavigation: Boolean = false,
    val isRedirect: Boolean,
    val userInitiatedChain: Boolean = false,
    val isExternalScheme: Boolean,
    val isPageArrival: Boolean = false,
)

sealed interface AppLinkNavOutcome {
    data object LoadInBrowser : AppLinkNavOutcome
    data object HandledExternally : AppLinkNavOutcome
    data class LoadFallback(val url: String) : AppLinkNavOutcome
}
