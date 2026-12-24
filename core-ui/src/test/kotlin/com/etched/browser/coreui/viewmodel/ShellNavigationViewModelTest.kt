// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.LinkPeekRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShellNavigationViewModelTest {
    @Test
    fun updatesFindNonceExternalUriLinkPeekAndCastRoutes() {
        val vm = ShellNavigationViewModel()
        assertEquals(0, vm.state.value.openFindNonce)

        vm.requestOpenFind()
        vm.requestOpenFind()
        assertEquals(2, vm.state.value.openFindNonce)

        vm.setPendingExternalUri("tel:123")
        assertEquals("tel:123", vm.state.value.pendingExternalUri)
        vm.dismissPendingExternalUri()
        assertNull(vm.state.value.pendingExternalUri)

        val peek = LinkPeekRequest(url = "https://example.com", linkText = "Example", isExternalPreview = true)
        vm.showLinkPeek(peek)
        assertEquals(peek, vm.state.value.activeLinkPeek)
        vm.dismissLinkPeek()
        assertNull(vm.state.value.activeLinkPeek)

        val route = CastRouteInfo(id = "r1", name = "Living Room TV", description = "Cast", isSelected = false)
        vm.updateCastRoutes(listOf(route))
        assertEquals(listOf(route), vm.state.value.castRoutes)
    }
}
