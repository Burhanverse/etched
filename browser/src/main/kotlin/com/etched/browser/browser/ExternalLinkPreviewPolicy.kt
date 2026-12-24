// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.UrlClassification

/**
 * Pure routing policy for optional External Link Preview.
 * Only plain `http`/`https` `ACTION_VIEW` intents from other apps enter the temporary private
 * preview when the local setting is enabled; web app/site shortcut launches, internal links,
 * and hostile schemes never do.
 */
object ExternalLinkPreviewPolicy {
    fun shouldOpenInPreview(
        settingEnabled: Boolean,
        intentAction: String?,
        classified: UrlClassification,
        isInternalPackageAction: Boolean = false,
    ): Boolean {
        if (!settingEnabled || isInternalPackageAction) return false
        if (intentAction != "android.intent.action.VIEW") return false
        if (classified !is UrlClassification.Url) return false
        val lower = classified.url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}
