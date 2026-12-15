// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionSyncPolicyTest {

    @Test
    fun `does not sync when current state already matches desired state`() {
        val guard = ExtensionPrivateSyncGuard()
        assertFalse(guard.shouldSyncPrivateBrowsing("etched-shield@etched.browser", desiredAllowed = true, currentAllowed = true))
        assertFalse(guard.shouldSyncPrivateBrowsing("etched-shield@etched.browser", desiredAllowed = false, currentAllowed = false))
    }

    @Test
    fun `syncs at most once per session until explicit user toggle`() {
        val guard = ExtensionPrivateSyncGuard()
        val id = "etched-media@etched.browser"
        assertTrue(guard.shouldSyncPrivateBrowsing(id, desiredAllowed = true, currentAllowed = false))
        // Re-entry from onReady/list before GeckoView flips metadata must not loop.
        assertFalse(guard.shouldSyncPrivateBrowsing(id, desiredAllowed = true, currentAllowed = false))

        guard.resetForUserToggle(id)
        assertTrue(guard.shouldSyncPrivateBrowsing(id, desiredAllowed = false, currentAllowed = true))
        assertFalse(guard.shouldSyncPrivateBrowsing(id, desiredAllowed = false, currentAllowed = true))
    }
}
