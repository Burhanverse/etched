// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import java.net.URI
import java.util.Locale

data class WriteGateDecision(
    val allowed: Boolean,
    val reason: String? = null,
)

/**
 * Enforces strict single-writer ownership between Etched WebDAV sync and Zen/Mozilla Sync,
 * and blocks Private tabs from every sync or Send Tab path.
 */
object SyncWriteOwnershipPolicy {
    fun canWriteZenSpaces(
        zenWritesEnabled: Boolean,
        etchedWebDavEnabled: Boolean = false,
        etchedSyncOpenTabs: Boolean = false,
        writesPausedAfterRestore: Boolean = false,
    ): WriteGateDecision = when {
        writesPausedAfterRestore -> WriteGateDecision(
            false,
            "Mozilla sync writes are paused after restoring a backup. Review your data and re-enable writes in Mozilla sync settings.",
        )
        !zenWritesEnabled -> WriteGateDecision(false, "Enable \"Allow writing changes\" in Mozilla sync first.")
        etchedWebDavEnabled && etchedSyncOpenTabs ->
            WriteGateDecision(false, "WebDAV sync is already syncing open tabs. Disable open-tab WebDAV sync before writing Zen spaces.")
        else -> WriteGateDecision(true)
    }

    fun canWriteZenBookmarks(
        zenWritesEnabled: Boolean,
        zenSyncBookmarks: Boolean,
        etchedWebDavEnabled: Boolean = false,
        etchedSyncBookmarks: Boolean = false,
        writesPausedAfterRestore: Boolean = false,
    ): WriteGateDecision = when {
        writesPausedAfterRestore -> WriteGateDecision(
            false,
            "Mozilla sync writes are paused after restoring a backup. Review your data and re-enable writes in Mozilla sync settings.",
        )
        !zenSyncBookmarks -> WriteGateDecision(false, "Enable bookmark sync in Mozilla sync first.")
        !zenWritesEnabled -> WriteGateDecision(false, "Enable \"Allow writing changes\" in Mozilla sync first.")
        etchedWebDavEnabled && etchedSyncBookmarks ->
            WriteGateDecision(false, "WebDAV sync is already writing bookmarks. Turn off WebDAV bookmark sync before writing Mozilla bookmarks.")
        else -> WriteGateDecision(true)
    }

    fun canSendTab(url: String?, isPrivate: Boolean): WriteGateDecision {
        if (isPrivate) return WriteGateDecision(false, "Private tabs are never sent or synced.")
        if (url.isNullOrBlank()) return WriteGateDecision(false, "Open a web page first.")
        val scheme = runCatching { URI(url.trim()).scheme?.lowercase(Locale.ROOT) }.getOrNull()
        if (scheme != "http" && scheme != "https") {
            return WriteGateDecision(false, "Only http and https pages can be sent.")
        }
        return WriteGateDecision(true)
    }
}

/** Exponential backoff and foreground debounce for Zen/Mozilla Sync triggers. */
object ZenSyncRetryPolicy {
    const val FOREGROUND_DEBOUNCE_MS = 2L * 60L * 1000L
    const val SEND_TAB_DEBOUNCE_MS = 30L * 1000L
    const val PERIODIC_INTERVAL_MS = 6L * 60L * 60L * 1000L
    const val JOB_ID_ZEN_SYNC = 4103

    private val backoffScheduleMs = longArrayOf(
        30_000L,
        60_000L,
        5L * 60_000L,
        15L * 60_000L,
    )

    fun backoffDelayMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        val idx = (consecutiveFailures - 1).coerceIn(0, backoffScheduleMs.lastIndex)
        return backoffScheduleMs[idx]
    }

    fun shouldRunAutoSync(
        signedIn: Boolean,
        autoSyncEnabled: Boolean,
        online: Boolean,
        nowMs: Long,
        lastSuccessMs: Long,
        nextRetryAfterMs: Long,
    ): Boolean {
        if (!signedIn || !autoSyncEnabled || !online) return false
        if (nowMs < nextRetryAfterMs) return false
        return nowMs - lastSuccessMs >= FOREGROUND_DEBOUNCE_MS
    }

    fun shouldPollSendTab(
        signedIn: Boolean,
        online: Boolean,
        nowMs: Long,
        lastPollMs: Long,
    ): Boolean = signedIn && online && (nowMs - lastPollMs >= SEND_TAB_DEBOUNCE_MS)
}
