// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

object WindowPrivacyPolicy {
    const val FLAG_WINDOW_IS_OBSCURED = 0x1
    const val FLAG_WINDOW_IS_PARTIALLY_OBSCURED = 0x2
    const val API_Q = 29

    fun isObscuredTouchFlags(flags: Int, sdkInt: Int): Boolean {
        val mask = if (sdkInt >= API_Q) {
            FLAG_WINDOW_IS_OBSCURED or FLAG_WINDOW_IS_PARTIALLY_OBSCURED
        } else {
            FLAG_WINDOW_IS_OBSCURED
        }
        return (flags and mask) != 0
    }

    fun shouldRejectTouch(securityPromptActive: Boolean, flags: Int, sdkInt: Int): Boolean =
        securityPromptActive && isObscuredTouchFlags(flags, sdkInt)
}
