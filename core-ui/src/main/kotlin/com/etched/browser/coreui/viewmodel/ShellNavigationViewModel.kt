// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.LinkPeekRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ShellNavigationUiState(
    val openFindNonce: Int = 0,
    val pendingExternalUri: String? = null,
    val activeLinkPeek: LinkPeekRequest? = null,
    val castRoutes: List<CastRouteInfo> = emptyList(),
)

/**
 * Owns shell-level transient navigation/overlay state (find nonce, external app prompt URI,
 * link peek request, and cast route list). Holds no Activity, View, Context, or GeckoView refs.
 */
class ShellNavigationViewModel : ViewModel() {

    private val _state = MutableStateFlow(ShellNavigationUiState())
    val state: StateFlow<ShellNavigationUiState> = _state.asStateFlow()

    fun requestOpenFind() {
        _state.update { it.copy(openFindNonce = it.openFindNonce + 1) }
    }

    fun setPendingExternalUri(uri: String?) {
        _state.update { it.copy(pendingExternalUri = uri) }
    }

    fun dismissPendingExternalUri() {
        _state.update { it.copy(pendingExternalUri = null) }
    }

    fun showLinkPeek(request: LinkPeekRequest) {
        _state.update { it.copy(activeLinkPeek = request) }
    }

    fun dismissLinkPeek() {
        _state.update { it.copy(activeLinkPeek = null) }
    }

    fun updateCastRoutes(routes: List<CastRouteInfo>) {
        _state.update { it.copy(castRoutes = routes) }
    }
}
