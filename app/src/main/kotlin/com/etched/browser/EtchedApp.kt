// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.Application

class EtchedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Intentionally empty for fast cold start (no DI, no DB, no engine).
    }
}
