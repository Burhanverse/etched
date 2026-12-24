// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.engineapi.WebAppRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppsViewModelTest {

    private class FakeRepository(var apps: List<WebAppRecord> = emptyList()) : WebAppsRepositoryPort {
        var refreshCalls = 0
        override fun listAllWebApps(): List<WebAppRecord> {
            refreshCalls++
            return apps
        }
    }

    private fun app(id: String, profileId: String = "default", startUrl: String = "https://example.org") =
        WebAppRecord(
            id = id,
            name = "Example",
            shortName = "Ex",
            startUrl = startUrl,
            scope = "https://example.org/",
            origin = "https://example.org",
            profileId = profileId,
        )

    @Test
    fun initialStateIsEmpty() {
        val vm = WebAppsViewModel(FakeRepository())
        assertTrue(vm.state.value.installedApps.isEmpty())
    }

    @Test
    fun updatesAndQueriesReflectCurrentList() {
        val vm = WebAppsViewModel(FakeRepository())
        val a = app("a")
        val b = app("b", profileId = "work", startUrl = "https://other.org")
        vm.onWebAppsUpdated(listOf(a, b))
        assertEquals(listOf(a, b), vm.state.value.installedApps)
        assertEquals(a, vm.appById("a"))
        assertEquals(b, vm.findInProfile("work", "https://other.org"))
        assertNull(vm.findInProfile("default", "https://other.org"))
    }

    @Test
    fun reloadAndRefreshReadRepository() {
        val a = app("a")
        val repo = FakeRepository(listOf(a))
        val vm = WebAppsViewModel(repo)
        vm.onWebAppsReloaded()
        assertEquals(listOf(a), vm.state.value.installedApps)
        vm.refresh()
        val deadline = System.currentTimeMillis() + 3000L
        while (repo.refreshCalls < 2 && System.currentTimeMillis() < deadline) Thread.sleep(10L)
        assertEquals(2, repo.refreshCalls)
        assertEquals(listOf(a), vm.state.value.installedApps)
    }
}
