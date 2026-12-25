// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.shouldWarnCookiePolicy
import com.etched.browser.engineapi.CookieBlockingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookiePolicyWarningTest {

    @Test
    fun `warns only when switching from another policy to block all cookies`() {
        for (current in CookieBlockingPolicy.entries) {
            if (current == CookieBlockingPolicy.BLOCK_ALL) {
                assertFalse(shouldWarnCookiePolicy(current, CookieBlockingPolicy.BLOCK_ALL))
            } else {
                assertTrue(shouldWarnCookiePolicy(current, CookieBlockingPolicy.BLOCK_ALL))
            }
            for (target in CookieBlockingPolicy.entries) {
                if (target != CookieBlockingPolicy.BLOCK_ALL) {
                    assertFalse(shouldWarnCookiePolicy(current, target))
                }
            }
        }
    }
}
