// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.blocker

/**
 * JNI bridge to the zero-dependency Rust matcher (`libetched_website_blocker.so`).
 */
object WebsiteBlockerNative {
    val isAvailable: Boolean = runCatching {
        System.loadLibrary("etched_website_blocker")
        true
    }.getOrDefault(false)

    external fun nativeCreateBuilder(): Long
    external fun nativeAddText(builderPtr: Long, text: String): String
    external fun nativeFinalizeBuilder(builderPtr: Long, outputPath: String): String
    external fun nativeDestroyBuilder(builderPtr: Long)

    external fun nativeLoadDatabase(path: String): Long
    external fun nativeIsBlocked(handle: Long, host: String): Boolean
    external fun nativeDomainCount(handle: Long): Long
    external fun nativeUnloadDatabase(handle: Long)
}
