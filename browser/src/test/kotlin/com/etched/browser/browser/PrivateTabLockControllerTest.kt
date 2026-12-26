// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateTabLockControllerTest {

    @Test
    fun disabledStateNeverLocks() {
        val ctrl = PrivateTabLockController()
        assertFalse(ctrl.state.value.isLocked("priv-1", isPrivate = true))
        assertFalse(ctrl.state.value.isLocked("reg-1", isPrivate = false))
    }

    @Test
    fun enabledStateLocksPrivateTabsOnly() {
        val ctrl = PrivateTabLockController()
        ctrl.syncSettings(enabled = true, manualUnlock = false)
        assertTrue(ctrl.state.value.isLocked("priv-1", isPrivate = true))
        assertFalse(ctrl.state.value.isLocked("reg-1", isPrivate = false))
    }

    @Test
    fun didOpenPrivateTabUnlocksNewAndChildFromUnlockedOpenerOnly() {
        val ctrl = PrivateTabLockController()
        ctrl.syncSettings(enabled = true, manualUnlock = false)

        ctrl.didOpenPrivateTab("priv-1", openerTabId = null)
        assertFalse(ctrl.state.value.isLocked("priv-1", isPrivate = true))

        // Child opened from unlocked opener is unlocked
        ctrl.didOpenPrivateTab("priv-2", openerTabId = "priv-1")
        assertFalse(ctrl.state.value.isLocked("priv-2", isPrivate = true))

        // Child opened from locked opener remains locked
        ctrl.didOpenPrivateTab("priv-3", openerTabId = "priv-locked")
        assertTrue(ctrl.state.value.isLocked("priv-3", isPrivate = true))
    }

    @Test
    fun frontTabChangedLocksPreviousUnlockedPrivateTab() {
        val ctrl = PrivateTabLockController()
        var cancelCount = 0
        var lockCount = 0
        ctrl.onCancelUnlockPrompt = { cancelCount++ }
        ctrl.onLock = { lockCount++ }
        ctrl.syncSettings(enabled = true, manualUnlock = false)

        ctrl.didOpenPrivateTab("priv-1")
        assertFalse(ctrl.state.value.isLocked("priv-1", isPrivate = true))

        // Switching to another private tab locks priv-1
        ctrl.frontTabChanged("priv-2", isPrivate = true)
        assertTrue(cancelCount >= 1)
        assertEquals(1, lockCount)
        assertTrue(ctrl.state.value.isLocked("priv-1", isPrivate = true))
        assertTrue(ctrl.state.value.isLocked("priv-2", isPrivate = true))

        // Unlock priv-2, then switch to regular tab -> locks priv-2
        val gen = ctrl.beginAuth()
        assertNotNull(gen)
        assertTrue(ctrl.finishUnlock("priv-2", gen!!, succeeded = true))
        assertFalse(ctrl.state.value.isLocked("priv-2", isPrivate = true))

        ctrl.frontTabChanged("reg-1", isPrivate = false)
        assertTrue(ctrl.state.value.isLocked("priv-2", isPrivate = true))
    }

    @Test
    fun lockWhileAuthenticatingRespectsLeftFlagAndInvalidatesStaleUnlock() {
        val ctrl = PrivateTabLockController()
        ctrl.syncSettings(enabled = true, manualUnlock = false)
        val gen = ctrl.beginAuth()!!
        assertNull(ctrl.beginAuth())

        // Non-left lock does not interrupt active auth
        ctrl.lock(left = false)
        assertEquals(gen, ctrl.state.value.lockGeneration)

        // Leaving app (left = true) increments lockGeneration
        ctrl.lock(left = true)
        assertEquals(gen + 1, ctrl.state.value.lockGeneration)

        // Late auth result from before leaving must not unlock
        assertFalse(ctrl.finishUnlock("priv-1", gen, succeeded = true))
        assertTrue(ctrl.state.value.isLocked("priv-1", isPrivate = true))
    }

    @Test
    fun finishToggleEnabledUpdatesStateAndLocksOnEnable() {
        val ctrl = PrivateTabLockController()
        var lockCount = 0
        ctrl.onLock = { lockCount++ }

        assertNotNull(ctrl.beginAuth())
        assertFalse(ctrl.finishToggleEnabled(targetEnabled = true, succeeded = false))
        assertFalse(ctrl.state.value.enabled)

        assertNotNull(ctrl.beginAuth())
        assertTrue(ctrl.finishToggleEnabled(targetEnabled = true, succeeded = true))
        assertTrue(ctrl.state.value.enabled)
        assertEquals(1, lockCount)

        assertNotNull(ctrl.beginAuth())
        assertTrue(ctrl.finishToggleEnabled(targetEnabled = false, succeeded = true))
        assertFalse(ctrl.state.value.enabled)
    }
}
