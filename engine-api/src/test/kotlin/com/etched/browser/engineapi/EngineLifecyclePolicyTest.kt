// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineLifecyclePolicyTest {

    @Test
    fun neverReusesViewAcrossDifferentActivityContexts() {
        assertTrue(EngineLifecyclePolicy.shouldReuseExistingView(existingSameContext = true))
        assertFalse(EngineLifecyclePolicy.shouldReuseExistingView(existingSameContext = false))
    }

    @Test
    fun ignoresStaleOrConfigChangeActivityStop() {
        assertFalse(
            EngineLifecyclePolicy.shouldApplyActivityStop(
                callerToken = 1L,
                activeToken = 2L,
                isChangingConfigurations = false,
            ),
        )
        assertFalse(
            EngineLifecyclePolicy.shouldApplyActivityStop(
                callerToken = 2L,
                activeToken = 2L,
                isChangingConfigurations = true,
            ),
        )
        assertTrue(
            EngineLifecyclePolicy.shouldApplyActivityStop(
                callerToken = 2L,
                activeToken = 2L,
                isChangingConfigurations = false,
            ),
        )
    }

    @Test
    fun rebindsSessionOnResumeWhenSurfaceInvalidOrReopenedOrUnpainted() {
        assertFalse(
            EngineLifecyclePolicy.shouldRebindSessionOnResume(
                viewHasSameSession = true,
                sessionWasReopened = false,
                hasPaintedFirstFrame = true,
                surfaceValid = true,
            ),
        )
        assertTrue(
            EngineLifecyclePolicy.shouldRebindSessionOnResume(
                viewHasSameSession = false,
                sessionWasReopened = false,
                hasPaintedFirstFrame = true,
                surfaceValid = true,
            ),
        )
        assertTrue(
            EngineLifecyclePolicy.shouldRebindSessionOnResume(
                viewHasSameSession = true,
                sessionWasReopened = true,
                hasPaintedFirstFrame = true,
                surfaceValid = true,
            ),
        )
        assertTrue(
            EngineLifecyclePolicy.shouldRebindSessionOnResume(
                viewHasSameSession = true,
                sessionWasReopened = false,
                hasPaintedFirstFrame = false,
                surfaceValid = true,
            ),
        )
        assertTrue(
            EngineLifecyclePolicy.shouldRebindSessionOnResume(
                viewHasSameSession = true,
                sessionWasReopened = false,
                hasPaintedFirstFrame = true,
                surfaceValid = false,
            ),
        )
    }
}
