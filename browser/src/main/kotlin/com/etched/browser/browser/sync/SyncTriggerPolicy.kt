// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

/**
 * Pure trigger timing & scheduling rules for Etched Sync.
 */
object SyncTriggerPolicy {
    const val PERIODIC_INTERVAL_MS = 6L * 60L * 60L * 1000L
    const val APP_START_MIN_GAP_MS = 2L * 60L * 1000L
    const val APP_BACKGROUND_MIN_GAP_MS = 10L * 60L * 1000L
    const val CHANGE_DEBOUNCE_MS = 15_000L
    const val JOB_ID = 7301
    const val JOB_ID_FOLDER = 7301
    const val JOB_ID_WEBDAV = 7302

    fun shouldSyncOnAppStart(
        configured: Boolean,
        autoSync: Boolean,
        needsPassphrase: Boolean,
        lastSyncMs: Long,
        nowMs: Long,
    ): Boolean = configured && autoSync && !needsPassphrase && (nowMs - lastSyncMs) >= APP_START_MIN_GAP_MS

    fun shouldSyncOnBackground(
        configured: Boolean,
        autoSync: Boolean,
        needsPassphrase: Boolean,
        clearOnExitEnabled: Boolean,
        lastSyncMs: Long,
        nowMs: Long,
    ): Boolean {
        if (clearOnExitEnabled) return false
        return configured && autoSync && !needsPassphrase && (nowMs - lastSyncMs) >= APP_BACKGROUND_MIN_GAP_MS
    }

    fun shouldSchedulePeriodic(configured: Boolean, autoSync: Boolean): Boolean = configured && autoSync
}
