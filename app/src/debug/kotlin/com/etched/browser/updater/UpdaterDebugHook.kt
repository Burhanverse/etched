// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.updater

import android.content.Context

object UpdaterDebugHook {
    fun mockBaseUrl(context: Context): String? {
        val prefs = context.getSharedPreferences("etched_updater_debug", Context.MODE_PRIVATE)
        return prefs.getString("mock_base_url", null)?.trim()?.takeIf { it.isNotEmpty() }
    }
}
