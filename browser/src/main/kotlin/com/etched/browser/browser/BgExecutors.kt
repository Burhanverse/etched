// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object BgExecutors {
    val io: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "etched-io").apply { isDaemon = true }
    }
}
