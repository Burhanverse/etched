// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainActivityLifecyclePolicyTest {

    @Test
    fun `initial launch intent is handled only on fresh creation, not process death restore`() {
        assertTrue(shouldHandleInitialLaunchIntent(hasSavedInstanceState = false))
        assertFalse(shouldHandleInitialLaunchIntent(hasSavedInstanceState = true))
    }
}
