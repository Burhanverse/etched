// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Intent
import android.content.IntentSender

/**
 * Bridges GeckoView's runtime ActivityDelegate without exposing GeckoView types outside `:engine-gecko`.
 */
fun interface GeckoIntentSenderLauncher {
    fun startIntentSenderForResult(intentSender: IntentSender, onResult: (Intent?) -> Unit)
}
