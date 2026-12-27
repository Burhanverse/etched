// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import android.net.Uri

/**
 * Single sanitizer for external `intent://` and custom-scheme URIs.
 * Preserves ordinary `intent://` extras (needed for payment and app handoffs) while stripping
 * URI permission grants, component/selector/clipData overrides, dangerous schemes,
 * non-VIEW actions, and self-targeting packages/components.
 */
object ExternalIntentSanitizer {

    internal interface MutableParsedIntent {
        var action: String?
        val targetPackage: String?
        val componentPackage: String?
        val dataScheme: String?
        var flags: Int
        fun addBrowsableCategory()
        fun clearComponent()
        fun clearSelector()
        fun clearClipData()
    }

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

    internal fun sanitizeFlags(flags: Int, addNewTask: Boolean): Int {
        var nextFlags = flags and STRIPPED_GRANT_FLAGS.inv()
        if (addNewTask) nextFlags = nextFlags or Intent.FLAG_ACTIVITY_NEW_TASK
        return nextFlags
    }

    internal fun sanitizeParsedIntent(
        target: MutableParsedIntent,
        ownPackageName: String,
        addNewTask: Boolean,
    ): Boolean {
        if (!isAllowedParsedExternalIntent(
                action = target.action,
                targetPackage = target.targetPackage,
                componentPackage = target.componentPackage,
                dataScheme = target.dataScheme,
                ownPackageName = ownPackageName,
            )
        ) {
            return false
        }
        target.action = Intent.ACTION_VIEW
        target.addBrowsableCategory()
        target.clearComponent()
        target.clearSelector()
        target.clearClipData()
        target.flags = sanitizeFlags(target.flags, addNewTask)
        return true
    }

    fun parse(rawUri: String, ownPackageName: String, addNewTask: Boolean): Intent? = try {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("intent:", ignoreCase = true)) {
            Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME).apply {
                val parsed = this
                val wrapper = object : MutableParsedIntent {
                    override var action: String?
                        get() = parsed.action
                        set(value) {
                            parsed.action = value
                        }
                    override val targetPackage: String?
                        get() = parsed.`package`
                    override val componentPackage: String?
                        get() = parsed.component?.packageName
                    override val dataScheme: String?
                        get() = parsed.data?.scheme
                    override var flags: Int
                        get() = parsed.flags
                        set(value) {
                            parsed.flags = value
                        }

                    override fun addBrowsableCategory() {
                        parsed.addCategory(Intent.CATEGORY_BROWSABLE)
                    }

                    override fun clearComponent() {
                        parsed.component = null
                    }

                    override fun clearSelector() {
                        parsed.selector = null
                    }

                    override fun clearClipData() {
                        parsed.clipData = null
                    }
                }
                if (!sanitizeParsedIntent(wrapper, ownPackageName, addNewTask)) {
                    return null
                }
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
