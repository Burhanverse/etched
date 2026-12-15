// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.Activity
import android.util.Log
import android.view.View
import android.view.ViewGroup

/**
 * Debug-only hierarchy watcher for pure-Compose ComponentActivity windows.
 * Logs loudly and throws if a non-kit platform overlay view is attached under the activity decor view.
 */
object DebugOverlayWatcher {
    private const val TAG = "EtchedOverlayWatcher"
    private val forbiddenTokens = listOf(
        "Alert" + "Dialog",
        "Popup" + "DecorView",
        "DropDown" + "ListView",
    )

    fun install(activity: Activity) {
        if (!BuildConfig.DEBUG) return
        val decor = activity.window?.decorView as? ViewGroup ?: return
        decor.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                if (child == null) return
                val name = child.javaClass.name
                if (forbiddenTokens.any { name.contains(it) }) {
                    val msg = "Non-kit platform overlay view attached: $name. Use EtchedOverlayKit instead."
                    Log.e(TAG, msg)
                    throw AssertionError(msg)
                }
            }

            override fun onChildViewRemoved(parent: View?, child: View?) = Unit
        })
    }
}
