// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.Application

class EtchedApp : Application() {
    @Volatile
    private var containerInstance: EtchedAppContainer? = null

    /** Process-scoped lazy container; untouched during `onCreate()` so cold start stays minimal. */
    val container: EtchedAppContainer
        get() = containerInstance ?: synchronized(this) {
            containerInstance ?: EtchedAppContainer(this).also { containerInstance = it }
        }

    override fun onCreate() {
        super.onCreate()
        // Intentionally empty for fast cold start (no DI, no DB, no engine).
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        containerInstance?.onTrimMemory(level)
    }
}
