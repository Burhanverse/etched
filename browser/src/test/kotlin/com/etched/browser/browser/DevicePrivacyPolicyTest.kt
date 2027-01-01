// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePrivacyPolicyTest {

    @Test
    fun appLockRespectsImmediateAndDelayedTimeouts() {
        assertFalse(DevicePrivacyPolicy.shouldRelockAfterBackground(false, false, 0L, 1_000_000L, 0))
        assertFalse(DevicePrivacyPolicy.shouldRelockAfterBackground(true, true, 0L, 1_000_000L, 0))
        assertTrue(DevicePrivacyPolicy.shouldRelockAfterBackground(true, false, 10_000L, 10_001L, 0))
        assertFalse(DevicePrivacyPolicy.shouldRelockAfterBackground(true, false, 10_000L, 69_999L, 60))
        assertTrue(DevicePrivacyPolicy.shouldRelockAfterBackground(true, false, 10_000L, 70_000L, 60))
    }

    @Test
    fun exitClearRunsOnlyWhenBothEnabledAndPending() {
        assertFalse(DevicePrivacyPolicy.shouldClearOnLaunch(false, true))
        assertFalse(DevicePrivacyPolicy.shouldClearOnLaunch(true, false))
        assertTrue(DevicePrivacyPolicy.shouldClearOnLaunch(true, true))
    }

    @Test
    fun clipboardClearChecksForegroundDelayIgnoreWindowAndTimestamp() {
        assertFalse(DevicePrivacyPolicy.shouldScheduleClipboardClear(0, 1, 10_000L, 0L))
        assertFalse(DevicePrivacyPolicy.shouldScheduleClipboardClear(30, 0, 10_000L, 0L))
        assertFalse(DevicePrivacyPolicy.shouldScheduleClipboardClear(30, 1, 1_500L, 2_000L))
        assertTrue(DevicePrivacyPolicy.shouldScheduleClipboardClear(30, 1, 2_000L, 2_000L))

        assertTrue(DevicePrivacyPolicy.shouldClearClipboard(1234L, 1234L))
        assertFalse(DevicePrivacyPolicy.shouldClearClipboard(1234L, 5678L))
        assertFalse(DevicePrivacyPolicy.shouldClearClipboard(1234L, null))
    }

    @Test
    fun secureWindowTriggersForScreenshotBlockingLockOrPrivateTab() {
        assertFalse(DevicePrivacyPolicy.shouldApplySecureWindow(false, false, false))
        assertTrue(DevicePrivacyPolicy.shouldApplySecureWindow(true, false, false))
        assertTrue(DevicePrivacyPolicy.shouldApplySecureWindow(false, true, false))
        assertTrue(DevicePrivacyPolicy.shouldApplySecureWindow(false, false, true))
    }

    @Test
    fun profileLockControllerSupportsAppWideLockWithoutBypassOnProfileSwitch() {
        val ctrl = ProfileLockController()
        ctrl.lockApp()
        assertTrue(ctrl.state.value.appLocked)
        assertTrue(ctrl.state.value.isLocked("default"))
        ctrl.onProfileChanged("work")
        assertTrue(ctrl.state.value.appLocked)
        assertTrue(ctrl.state.value.isLocked("work"))

        val gen = ctrl.beginAuth()!!
        assertTrue(ctrl.finishUnlock("work", gen, succeeded = true))
        assertFalse(ctrl.state.value.appLocked)
        assertFalse(ctrl.state.value.isLocked("work"))
    }
}
