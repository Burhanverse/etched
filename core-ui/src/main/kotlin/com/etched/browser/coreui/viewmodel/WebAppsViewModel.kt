// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.etched.browser.engineapi.WebAppRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface WebAppsRepositoryPort {
    fun listAllWebApps(): List<WebAppRecord>
}

data class WebAppsUiState(
    val installedApps: List<WebAppRecord> = emptyList(),
)

/**
 * Owns the installed web apps list. Icon bitmaps and pending shortcut previews stay in the
 * process-scoped repository/Activity layer until their platform dependencies are separated.
 */
class WebAppsViewModel(
    private val repository: WebAppsRepositoryPort,
) : ViewModel() {

    private val _state = MutableStateFlow(WebAppsUiState())
    val state: StateFlow<WebAppsUiState> = _state.asStateFlow()

    fun onWebAppsUpdated(apps: List<WebAppRecord>) {
        _state.value = WebAppsUiState(installedApps = apps)
    }

    fun onWebAppsReloaded() {
        _state.value = WebAppsUiState(installedApps = repository.listAllWebApps())
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = repository.listAllWebApps()
            _state.value = WebAppsUiState(installedApps = apps)
        }
    }

    fun appById(appId: String): WebAppRecord? =
        _state.value.installedApps.firstOrNull { it.id == appId }

    fun findInProfile(profileId: String, startUrl: String): WebAppRecord? =
        _state.value.installedApps.firstOrNull {
            it.profileId == profileId && it.startUrl == startUrl
        }
}
