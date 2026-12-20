// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.debug

object DebugLeakBridge {
    fun watch(target: Any, label: String) {
        DebugObjectWatcher.watch(target, label)
    }

    fun retainedLabels(): List<String> = DebugObjectWatcher.retainedLabels()
}
