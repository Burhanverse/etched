// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Single sanitizer for external `intent://` and custom-scheme URIs.
 * Strips URI permission grants, extras, component/selector overrides, dangerous schemes,
 * and self-targeting packages/components.
 */
object ExternalIntentSanitizer {

    private const val STRIPPED_GRANT_FLAGS: Int =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

    private val FORBIDDEN_EXTERNAL_SCHEMES = setOf(
        "file",
        "content",
        "javascript",
        "vbscript",
        "data",
        "blob",
        "about",
        "moz-extension",
        "chrome",
        "resource",
        "jar",
        "view-source",
        "intent",
    )

    internal fun isAllowedExternalTargetScheme(scheme: String?): Boolean {
        val clean = scheme?.trim()?.lowercase().orEmpty()
        return clean.isNotEmpty() && clean !in FORBIDDEN_EXTERNAL_SCHEMES
    }

    internal fun isAllowedParsedExternalIntent(
        action: String?,
        targetPackage: String?,
        componentPackage: String?,
        dataScheme: String?,
        ownPackageName: String,
    ): Boolean {
        if (action != null && action != Intent.ACTION_VIEW) return false
        if (targetPackage == ownPackageName) return false
        if (componentPackage == ownPackageName) return false
        return isAllowedExternalTargetScheme(dataScheme)
    }

    fun parse(rawUri: String, ownPackageName: String, addNewTask: Boolean): Intent? = try {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("intent:", ignoreCase = true)) {
            Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME).apply {
                if (!isAllowedParsedExternalIntent(
                        action = action,
                        targetPackage = `package`,
                        componentPackage = component?.packageName,
                        dataScheme = data?.scheme,
                        ownPackageName = ownPackageName,
                    )
                ) {
                    return null
                }
                action = Intent.ACTION_VIEW
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = null
                selector = null
                clipData = null
                replaceExtras(null as Bundle?)
                var nextFlags = flags and STRIPPED_GRANT_FLAGS.inv()
                if (addNewTask) nextFlags = nextFlags or Intent.FLAG_ACTIVITY_NEW_TASK
                flags = nextFlags
            }
        } else {
            val uri = Uri.parse(trimmed)
            if (!isAllowedExternalTargetScheme(uri.scheme)) return null
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (addNewTask) flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        }
    } catch (_: Throwable) {
        null
    }
}
