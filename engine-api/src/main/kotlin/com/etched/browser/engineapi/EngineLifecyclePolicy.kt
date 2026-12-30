// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Pure lifecycle rules preventing black screens during Activity recreation and split-view resume.
 */
object EngineLifecyclePolicy {
    fun shouldReuseExistingView(existingSameContext: Boolean): Boolean = existingSameContext

    fun shouldApplyActivityStop(
        callerToken: Long,
        activeToken: Long,
        isChangingConfigurations: Boolean,
    ): Boolean = !isChangingConfigurations && callerToken == activeToken

    fun shouldRebindSessionOnResume(
        viewHasSameSession: Boolean,
        sessionWasReopened: Boolean,
        hasPaintedFirstFrame: Boolean,
        surfaceValid: Boolean,
    ): Boolean = !viewHasSameSession || sessionWasReopened || !hasPaintedFirstFrame || !surfaceValid
}
