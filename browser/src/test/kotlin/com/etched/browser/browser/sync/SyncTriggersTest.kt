// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTriggersTest {

    @Test
    fun startAndBackgroundTriggersRespectIntervalsAndClearOnExit() {
        val now = 1_000_000_000L
        // Off => never fires
        assertFalse(SyncTriggerPolicy.shouldSyncOnAppStart(false, true, false, 0L, now))
        assertFalse(SyncTriggerPolicy.shouldSchedulePeriodic(false, true))
        assertFalse(SyncTriggerPolicy.shouldSchedulePeriodic(true, false))
        assertTrue(SyncTriggerPolicy.shouldSchedulePeriodic(true, true))

        // App start >= 2 min
        assertFalse(SyncTriggerPolicy.shouldSyncOnAppStart(true, true, false, now - 60_000L, now))
        assertTrue(SyncTriggerPolicy.shouldSyncOnAppStart(true, true, false, now - 120_000L, now))
        assertFalse(SyncTriggerPolicy.shouldSyncOnAppStart(true, true, needsPassphrase = true, now - 120_000L, now))

        // Background >= 10 min, skipped when clear-on-exit is on
        assertFalse(SyncTriggerPolicy.shouldSyncOnBackground(true, true, false, clearOnExitEnabled = false, now - 5 * 60_000L, now))
        assertTrue(SyncTriggerPolicy.shouldSyncOnBackground(true, true, false, clearOnExitEnabled = false, now - 10 * 60_000L, now))
        assertFalse(SyncTriggerPolicy.shouldSyncOnBackground(true, true, false, clearOnExitEnabled = true, now - 30 * 60_000L, now))
    }

    @Test
    fun formatRestoreSummaryReportsCountsCleanly() {
        assertEquals(
            "Restored 3 bookmarks",
            EtchedSyncManager.formatRestoreSummary(isInitialJoin = true, bookmarks = 3, shortcuts = 0, history = 0),
        )
        assertEquals(
            "Restored 1 bookmark, 2 shortcuts, 4 history",
            EtchedSyncManager.formatRestoreSummary(isInitialJoin = true, bookmarks = 1, shortcuts = 2, history = 4),
        )
        assertEquals(
            "Restored 0 bookmarks",
            EtchedSyncManager.formatRestoreSummary(isInitialJoin = true, bookmarks = 0, shortcuts = 0, history = 0),
        )
        assertEquals(
            null,
            EtchedSyncManager.formatRestoreSummary(isInitialJoin = false, bookmarks = 0, shortcuts = 0, history = 0),
        )
    }
}
