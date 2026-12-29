/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */
// Adapted from Midori Android (138a1fe68321), MPL-2.0

package com.etched.browser.engineapi

/**
 * Tracks rapid successive JS dialogs on a page to prevent alert/confirm/prompt floods
 * from locking out user interaction.
 */
class PromptAbuserDetector(
    private val maxSuccessiveCount: Int = MAX_SUCCESSIVE_DIALOG_COUNT,
    private val successiveWindowMs: Long = MAX_SUCCESSIVE_DIALOG_WINDOW_MS,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    internal var jsAlertCount: Int = 0
        private set
    private var lastDialogShownAtMs: Long = 0L

    fun reset() {
        jsAlertCount = 0
        lastDialogShownAtMs = 0L
    }

    /**
     * Records a JS dialog attempt and returns true if this dialog exceeds the flood threshold
     * and should be suppressed.
     */
    fun shouldSuppressNext(): Boolean {
        val now = nowMs()
        if (jsAlertCount == 0 || (now - lastDialogShownAtMs) >= successiveWindowMs) {
            jsAlertCount = 1
            lastDialogShownAtMs = now
            return false
        }
        jsAlertCount += 1
        lastDialogShownAtMs = now
        return jsAlertCount > maxSuccessiveCount
    }

    companion object {
        const val MAX_SUCCESSIVE_DIALOG_COUNT: Int = 5
        const val MAX_SUCCESSIVE_DIALOG_WINDOW_MS: Long = 1_500L
    }
}
