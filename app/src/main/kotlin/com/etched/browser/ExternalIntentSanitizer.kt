// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import android.net.Uri

/**
 * Single sanitizer for external `intent://` and custom-scheme URIs.
 * Strips URI permission grants, component/selector overrides, and self-targeting packages.
 */
object ExternalIntentSanitizer {

    private const val STRIPPED_GRANT_FLAGS: Int =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

    fun parse(rawUri: String, ownPackageName: String, addNewTask: Boolean): Intent? = try {
        if (rawUri.startsWith("intent:", ignoreCase = true)) {
            Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME).apply {
                if (action != null && action != Intent.ACTION_VIEW) {
                    return null
                }
                if (`package` == ownPackageName) {
                    return null
                }
                action = Intent.ACTION_VIEW
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = null
                selector = null
                clipData = null
                var nextFlags = flags and STRIPPED_GRANT_FLAGS.inv()
                if (addNewTask) nextFlags = nextFlags or Intent.FLAG_ACTIVITY_NEW_TASK
                flags = nextFlags
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(rawUri)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (addNewTask) flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        }
    } catch (_: Throwable) {
        null
    }
}
