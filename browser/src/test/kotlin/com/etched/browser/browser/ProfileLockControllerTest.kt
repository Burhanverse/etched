// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileLockControllerTest {

    @Test
    fun unlockedProfilesStayUnlockedWhileLockedProfilesRequireAuthIncludingDefault() {
        val ctrl = ProfileLockController()
        ctrl.syncLockedProfiles(setOf(DEFAULT_PROFILE_ID, "work"))

        assertTrue(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))
        assertTrue(ctrl.state.value.isLocked("work"))
        assertFalse(ctrl.state.value.isLocked("guest"))
    }

    @Test
    fun leavingProfileOrBackgroundingImmediatelyRelocksAndRejectsStaleUnlock() {
        val ctrl = ProfileLockController()
        var cancelCount = 0
        var lockCount = 0
        ctrl.onCancelUnlockPrompt = { cancelCount++ }
        ctrl.onLock = { lockCount++ }
        ctrl.syncLockedProfiles(setOf(DEFAULT_PROFILE_ID, "work"))

        val g1 = ctrl.beginAuth()!!
        assertTrue(ctrl.finishUnlock("work", g1, succeeded = true))
        assertFalse(ctrl.state.value.isLocked("work"))

        // Switching to another profile immediately relocks "work"
        ctrl.onProfileChanged(DEFAULT_PROFILE_ID)
        assertTrue(cancelCount >= 1)
        assertEquals(1, lockCount)
        assertTrue(ctrl.state.value.isLocked("work"))

        // In-flight auth invalidated when app leaves foreground
        val g2 = ctrl.beginAuth()!!
        assertNull(ctrl.beginAuth())
        ctrl.lockAll(left = false)
        assertEquals(g2, ctrl.state.value.lockGeneration)

        ctrl.lockAll(left = true)
        assertEquals(g2 + 1, ctrl.state.value.lockGeneration)
        assertFalse(ctrl.finishUnlock("work", g2, succeeded = true))
        assertTrue(ctrl.state.value.isLocked("work"))
    }

    @Test
    fun turningLockOnOrOffAndAuthActionsRequireSuccessAndKeepLockWhenUnavailable() {
        val ctrl = ProfileLockController()
        var lockCount = 0
        ctrl.onLock = { lockCount++ }

        val g1 = ctrl.beginAuth()!!
        assertFalse(ctrl.finishSetProfileLocked(DEFAULT_PROFILE_ID, targetLocked = true, g1, succeeded = false))
        assertFalse(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))

        val g2 = ctrl.beginAuth()!!
        assertTrue(ctrl.finishSetProfileLocked(DEFAULT_PROFILE_ID, targetLocked = true, g2, succeeded = true))
        assertTrue(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))
        assertEquals(1, lockCount)

        // Device screen lock removed -> stays locked with clear message
        ctrl.reportDeviceLockUnavailable()
        assertTrue(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))
        assertEquals(ProfileLockController.NO_DEVICE_LOCK_MESSAGE, ctrl.state.value.authUnavailableMessage)

        // Failed auth cannot disable lock
        val g3 = ctrl.beginAuth()!!
        assertFalse(ctrl.finishSetProfileLocked(DEFAULT_PROFILE_ID, targetLocked = false, g3, succeeded = false))
        assertTrue(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))

        // Successful auth disables lock
        val g4 = ctrl.beginAuth()!!
        assertTrue(ctrl.finishSetProfileLocked(DEFAULT_PROFILE_ID, targetLocked = false, g4, succeeded = true))
        assertFalse(ctrl.state.value.isLocked(DEFAULT_PROFILE_ID))

        // Delete locked profile auth gate
        val g5 = ctrl.beginAuth()!!
        assertFalse(ctrl.finishAuthAction(g5, succeeded = false))
        val g6 = ctrl.beginAuth()!!
        assertTrue(ctrl.finishAuthAction(g6, succeeded = true))
    }
}
