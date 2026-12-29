// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent

/**
 * Guards incoming external [Intent] reads against malformed extras that can throw
 * `BadParcelableException` or `RuntimeException` when unparcelling third-party payloads.
 */
internal object SafeIntentAccess {

    internal inline fun <T> safeRead(block: () -> T): T? =
        runCatching(block).getOrNull()

    fun action(intent: Intent?): String? =
        if (intent == null) null else safeRead { intent.action }

    fun dataString(intent: Intent?): String? =
        if (intent == null) null else safeRead { intent.dataString }

    fun hasExtra(intent: Intent?, name: String): Boolean =
        if (intent == null) false else safeRead { intent.hasExtra(name) } == true

    fun getStringExtra(intent: Intent?, name: String): String? =
        if (intent == null) null else safeRead { intent.getStringExtra(name) }

    fun getBooleanExtra(intent: Intent?, name: String, defaultValue: Boolean): Boolean =
        if (intent == null) defaultValue else safeRead { intent.getBooleanExtra(name, defaultValue) } ?: defaultValue
}
