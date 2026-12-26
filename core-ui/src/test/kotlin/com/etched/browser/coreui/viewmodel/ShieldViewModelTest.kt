// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldViewModelTest {
    private class FakeFilterPort : ShieldFilterPort {
        override val config = MutableStateFlow(FilterRuleConfig())
        override val syncingListIds = MutableStateFlow(emptySet<String>())
        override val privateAllowlistedHosts = MutableStateFlow(emptySet<String>())
        val calls = mutableListOf<String>()

        override fun update(transform: (FilterRuleConfig) -> FilterRuleConfig) {
            config.value = transform(config.value)
            calls += "update"
        }
        override fun togglePrivateAllowlist(site: String) {
            val cur = privateAllowlistedHosts.value
            privateAllowlistedHosts.value = if (site in cur) cur - site else cur + site
            calls += "privAllow:$site"
        }
        override fun addRemoteList(url: String, name: String, onError: (String?) -> Unit) {
            calls += "add:$url:$name"
            onError(null)
        }
        override fun toggleRemoteList(id: String, enabled: Boolean) { calls += "toggle:$id=$enabled" }
        override fun refreshRemoteList(id: String) { calls += "refresh:$id" }
        override fun refreshAllRemoteLists() { calls += "refreshAll" }
        override fun removeRemoteList(id: String) { calls += "remove:$id" }
        override fun testUrl(url: String): String? = if (url.contains("ads")) "blocked" else null
    }

    private class FakePermissions : SitePermissionsController {
        override val permissions: StateFlow<List<SitePermissionRecord>> = MutableStateFlow(emptyList())
        override val pendingPrompt: StateFlow<SitePermissionPrompt?> = MutableStateFlow(null)
        val calls = mutableListOf<String>()

        override fun refresh() { calls += "permRefresh" }
        override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {
            calls += "perm:$origin:$type=$allowed"
        }
    }

    @Test
    fun delegatesFilterAndPermissionActionsCleanly() {
        val filter = FakeFilterPort()
        val perms = FakePermissions()
        val blocked = MutableStateFlow(emptyMap<String, List<BlockedRequestEvent>>())
        val radar = MutableStateFlow(emptyList<PermissionRadarEvent>())
        val vm = ShieldViewModel(filter, perms, blocked, radar)

        vm.setSitePermission("https://example.com", SitePermissionType.LOCATION, true)
        vm.updateFilterConfig { it.copy(easyListEnabled = false) }
        vm.addRemoteList("https://lists.example/a.txt", "List A") { }
        vm.toggleRemoteList("r1", false)
        vm.refreshRemoteList("r1")
        vm.refreshAllRemoteLists()
        vm.removeRemoteList("r1")

        assertEquals(false, vm.filterConfig.value.easyListEnabled)
        assertEquals("blocked", vm.testUrl("https://ads.example/pixel.js"))
        assertEquals(null, vm.testUrl("https://example.com/"))
        assertTrue("perm:https://example.com:LOCATION=true" in perms.calls)
        assertTrue("update" in filter.calls)
        assertTrue("add:https://lists.example/a.txt:List A" in filter.calls)
        assertTrue("toggle:r1=false" in filter.calls)
        assertTrue("refresh:r1" in filter.calls)
        assertTrue("refreshAll" in filter.calls)
        assertTrue("remove:r1" in filter.calls)
    }
}
