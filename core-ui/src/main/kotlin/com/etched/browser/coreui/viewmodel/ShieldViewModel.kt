// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import kotlinx.coroutines.flow.StateFlow

interface ShieldFilterPort {
    val config: StateFlow<FilterRuleConfig>
    val syncingListIds: StateFlow<Set<String>>
    val privateAllowlistedHosts: StateFlow<Set<String>>
    fun update(transform: (FilterRuleConfig) -> FilterRuleConfig)
    fun togglePrivateAllowlist(site: String)
    fun addRemoteList(url: String, name: String, onError: (String?) -> Unit)
    fun toggleRemoteList(id: String, enabled: Boolean)
    fun refreshRemoteList(id: String)
    fun refreshAllRemoteLists()
    fun removeRemoteList(id: String)
    fun testUrl(url: String): String?
}

/**
 * Owns Etched Shield filter rules, blocked-request stream, permission radar log, and per-site
 * permissions. Holds no Activity, View, Context, or GeckoView references.
 */
class ShieldViewModel(
    private val filterPort: ShieldFilterPort,
    private val permissionsController: SitePermissionsController,
    val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>>,
    val permissionRadarLog: StateFlow<List<PermissionRadarEvent>>,
) : ViewModel() {

    val filterConfig: StateFlow<FilterRuleConfig> = filterPort.config
    val syncingRemoteIds: StateFlow<Set<String>> = filterPort.syncingListIds
    val privateAllowlistedHosts: StateFlow<Set<String>> = filterPort.privateAllowlistedHosts
    val sitePermissions: StateFlow<List<SitePermissionRecord>> = permissionsController.permissions
    val pendingPermissionPrompt: StateFlow<SitePermissionPrompt?> = permissionsController.pendingPrompt

    fun setSitePermission(origin: String, type: SitePermissionType, allowed: Boolean) =
        permissionsController.setPermission(origin, type, allowed)

    fun updateFilterConfig(transform: (FilterRuleConfig) -> FilterRuleConfig) =
        filterPort.update(transform)

    fun togglePrivateAllowlist(site: String) =
        filterPort.togglePrivateAllowlist(site)

    fun addRemoteList(url: String, name: String, onError: (String?) -> Unit) =
        filterPort.addRemoteList(url, name, onError)

    fun toggleRemoteList(id: String, enabled: Boolean) =
        filterPort.toggleRemoteList(id, enabled)

    fun refreshRemoteList(id: String) =
        filterPort.refreshRemoteList(id)

    fun refreshAllRemoteLists() =
        filterPort.refreshAllRemoteLists()

    fun removeRemoteList(id: String) =
        filterPort.removeRemoteList(id)

    fun testUrl(url: String): String? =
        filterPort.testUrl(url)
}
