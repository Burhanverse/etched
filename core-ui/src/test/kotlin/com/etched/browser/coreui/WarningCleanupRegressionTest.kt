// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.SyncedTextFieldPolicy
import com.etched.browser.coreui.screens.OmniboxFieldSyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningCleanupRegressionTest {

    @Test
    fun `synced text field ignores stale parent echo while user types ahead`() {
        assertFalse(
            SyncedTextFieldPolicy.shouldApplyExternalValue(
                incomingValue = "hello!",
                lastEmittedValue = "hello!",
                currentStateText = "hello!?",
            ),
        )
    }

    @Test
    fun `synced text field applies genuine external updates and skips no-op matches`() {
        assertTrue(
            SyncedTextFieldPolicy.shouldApplyExternalValue(
                incomingValue = "",
                lastEmittedValue = "hello!?",
                currentStateText = "hello!?",
            ),
        )
        assertTrue(
            SyncedTextFieldPolicy.shouldApplyExternalValue(
                incomingValue = "Work",
                lastEmittedValue = "Draft",
                currentStateText = "Drafted",
            ),
        )
        assertFalse(
            SyncedTextFieldPolicy.shouldApplyExternalValue(
                incomingValue = "same",
                lastEmittedValue = "old",
                currentStateText = "same",
            ),
        )
    }

    @Test
    fun `omnibox transform applies inline autocomplete only when state matches emission and is not composing`() {
        assertTrue(
            OmniboxFieldSyncPolicy.shouldApplyStateTransform(
                targetText = "google.com",
                targetSelectionStart = 1,
                targetSelectionEnd = 10,
                lastEmittedText = "g",
                lastEmittedSelectionStart = 1,
                lastEmittedSelectionEnd = 1,
                currentText = "g",
                currentSelectionStart = 1,
                currentSelectionEnd = 1,
                isComposing = false,
            ),
        )
        assertFalse(
            OmniboxFieldSyncPolicy.shouldApplyStateTransform(
                targetText = "google.com",
                targetSelectionStart = 1,
                targetSelectionEnd = 10,
                lastEmittedText = "g",
                lastEmittedSelectionStart = 1,
                lastEmittedSelectionEnd = 1,
                currentText = "go",
                currentSelectionStart = 2,
                currentSelectionEnd = 2,
                isComposing = false,
            ),
        )
        assertFalse(
            OmniboxFieldSyncPolicy.shouldApplyStateTransform(
                targetText = "google.com",
                targetSelectionStart = 1,
                targetSelectionEnd = 10,
                lastEmittedText = "g",
                lastEmittedSelectionStart = 1,
                lastEmittedSelectionEnd = 1,
                currentText = "g",
                currentSelectionStart = 0,
                currentSelectionEnd = 0,
                isComposing = false,
            ),
        )
        assertFalse(
            OmniboxFieldSyncPolicy.shouldApplyStateTransform(
                targetText = "google.com",
                targetSelectionStart = 1,
                targetSelectionEnd = 10,
                lastEmittedText = "g",
                lastEmittedSelectionStart = 1,
                lastEmittedSelectionEnd = 1,
                currentText = "g",
                currentSelectionStart = 1,
                currentSelectionEnd = 1,
                isComposing = true,
            ),
        )
    }

    @Test
    fun `pull refresh announcements reset between repeated cycles`() {
        assertEquals("", pullRefreshAnnouncement(PullRefreshPhase.IDLE))
        assertEquals("", pullRefreshAnnouncement(PullRefreshPhase.TRACKING))
        assertEquals("", pullRefreshAnnouncement(PullRefreshPhase.PULLING))
        assertEquals("", pullRefreshAnnouncement(PullRefreshPhase.ARMED))
        assertEquals("Refreshing", pullRefreshAnnouncement(PullRefreshPhase.REFRESHING))
        assertEquals("Refreshed", pullRefreshAnnouncement(PullRefreshPhase.FINISHING))
        assertEquals("", pullRefreshAnnouncement(PullRefreshPhase.IDLE))
        assertEquals("Refreshing", pullRefreshAnnouncement(PullRefreshPhase.REFRESHING))
    }
}
