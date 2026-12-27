// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoExtensionsPrivateGateTest {

    @Test
    fun `action is blocked in private tab when extension is disallowed in private`() {
        assertFalse(GeckoExtensionsManager.isActionAllowedInTab(isPrivateTab = true, allowedInPrivate = false))
        assertTrue(GeckoExtensionsManager.isActionAllowedInTab(isPrivateTab = true, allowedInPrivate = true))
        assertTrue(GeckoExtensionsManager.isActionAllowedInTab(isPrivateTab = false, allowedInPrivate = false))
        assertTrue(GeckoExtensionsManager.isActionAllowedInTab(isPrivateTab = false, allowedInPrivate = true))
    }
}
