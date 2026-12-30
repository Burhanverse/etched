// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import java.io.IOException

/**
 * Converts protocol and I/O failures into concise, user-facing messages.
 * Never includes URLs, tokens, keys, passwords, or raw server bodies.
 */
object ZenSyncErrors {
    fun messageFor(error: Throwable): String = when (error) {
        is SyncError.NotSignedIn -> "Sign in with your Mozilla account first."
        is SyncError.TotpRequired -> "Mozilla requested two-step verification. Enter your verification code in the sign-in window."
        is SyncError.StorageUnavailable -> "Secure storage is unavailable on this device. Your Mozilla session was not saved."
        is SyncError.UnsupportedSyncVersion -> "Remote sync format is newer than this version supports. Writes are paused to protect your data."
        is SyncError.IncompleteRead -> "Sync could not read every remote record cleanly. No changes were written."
        is SyncError.TargetMissing -> "The target item no longer exists remotely. Refresh and try again."
        is SyncError.Conflict -> "Remote data changed during this edit. Refresh and try again."
        is SyncError.Unauthorized -> "Sync credentials expired. Please try syncing again."
        is SyncError.Auth -> when {
            error.isSessionInvalid -> "Your Mozilla session expired or was revoked. Please sign in again."
            else -> "Mozilla rejected this request. Check your account status and try again."
        }
        is SyncError.Crypto -> "Could not decrypt remote sync data with your account keys."
        is SyncError.Network -> when {
            error.message == "insecure sync endpoint" -> "Mozilla returned a non-HTTPS sync endpoint. Connection blocked."
            else -> "Could not reach Mozilla Sync right now. Check your connection and try again."
        }
        is BookmarksReadOnlyException -> ZEN_BOOKMARKS_READ_ONLY_MESSAGE
        is SendTabException -> error.message ?: "Send Tab failed."
        is IOException -> "You appear to be offline or the connection dropped. Will retry later."
        else -> "Sync failed. Please try again later."
    }

    fun isTransient(error: Throwable): Boolean = when (error) {
        is SyncError.Network -> error.message != "insecure sync endpoint"
        is SyncError.Unauthorized -> true
        is IOException -> true
        else -> false
    }
}
