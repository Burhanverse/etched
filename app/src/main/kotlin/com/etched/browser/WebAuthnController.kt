// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
//
// Adapted from Koan (https://github.com/Nerzouille/Koan), PR #16
// Copyright (c) 2026 Nerzouille — MIT License

package com.etched.browser

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.etched.browser.enginegecko.GeckoEngine
import com.etched.browser.enginegecko.GeckoIntentSenderLauncher
import java.util.UUID

/**
 * Coordinates one in-flight IntentSender passkey/credential request at a time,
 * ignoring stale or overlapping completions.
 */
internal class PasskeyResultTracker(
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private var request: Request? = null
    val activeId: String? get() = request?.id

    fun begin(callback: (Intent?) -> Unit): String? {
        if (request != null) return null
        val id = idGenerator()
        request = Request(id, callback)
        return id
    }

    fun complete(id: String, data: Intent?): Boolean {
        val current = request?.takeIf { it.id == id } ?: return false
        request = null
        current.callback(data)
        return true
    }

    fun clear() {
        val current = request ?: return
        request = null
        current.callback(null)
    }

    private data class Request(val id: String, val callback: (Intent?) -> Unit)
}

/** Retains one callback across Activity recreation without retaining the Activity itself. */
internal class PendingPasskeyResult : ViewModel() {
    private val tracker = PasskeyResultTracker()
    val id: String? get() = tracker.activeId

    fun begin(callback: (Intent?) -> Unit): String? = tracker.begin(callback)

    fun complete(id: String, data: Intent?): Boolean = tracker.complete(id, data)

    override fun onCleared() {
        tracker.clear()
    }
}

/**
 * Returns system IntentSender results to GeckoView's runtime ActivityDelegate.
 * Survives Activity recreation via [PendingPasskeyResult] + [androidx.savedstate.SavedStateRegistry]
 * and safely discards orphaned request IDs after process death.
 */
internal class WebAuthnController(
    activity: ComponentActivity,
    private val engine: GeckoEngine,
    private val exitFullscreen: () -> Unit,
) : GeckoIntentSenderLauncher, DefaultLifecycleObserver {

    private val registry = activity.activityResultRegistry
    private val savedState = activity.savedStateRegistry
    private val pending = ViewModelProvider(activity)[PendingPasskeyResult::class.java]
    private val main = Handler(Looper.getMainLooper())
    private val launchers = mutableMapOf<String, ActivityResultLauncher<IntentSenderRequest>>()
    private var started = false

    init {
        // Only routing IDs go into saved state. An abandoned request's result is discarded
        // after process death. A recreated Activity can still return a live ViewModel callback.
        val restoredIds = savedState.consumeRestoredStateForKey(STATE_KEY)
            ?.getStringArrayList(REQUEST_IDS).orEmpty()
        (restoredIds + listOfNotNull(pending.id)).distinct().forEach(::register)
        savedState.registerSavedStateProvider(STATE_KEY) {
            Bundle().apply { putStringArrayList(REQUEST_IDS, ArrayList(launchers.keys)) }
        }
        activity.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        started = true
        engine.registerActivityLauncher(this)
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        engine.unregisterActivityLauncher(this)
        // Opening the credential provider stops the Activity; pending launchers remain registered.
    }

    override fun onDestroy(owner: LifecycleOwner) {
        started = false
        engine.unregisterActivityLauncher(this)
        launchers.values.forEach { it.unregister() }
        launchers.clear()
        savedState.unregisterSavedStateProvider(STATE_KEY)
    }

    override fun startIntentSenderForResult(intentSender: IntentSender, onResult: (Intent?) -> Unit) {
        val id = if (started) pending.begin(onResult) else null
        if (id == null) {
            onResult(null)
            return
        }
        try {
            exitFullscreen()
            register(id).launch(IntentSenderRequest.Builder(intentSender).build())
        } catch (_: SecurityException) {
            launchers.remove(id)?.unregister()
            pending.complete(id, null)
        } catch (_: ActivityNotFoundException) {
            launchers.remove(id)?.unregister()
            pending.complete(id, null)
        } catch (_: IntentSender.SendIntentException) {
            launchers.remove(id)?.unregister()
            pending.complete(id, null)
        }
    }

    private fun register(id: String): ActivityResultLauncher<IntentSenderRequest> {
        launchers[id]?.let { return it }
        val launcher = registry.register(
            "$STATE_KEY.$id",
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            // Unregister after the callback returns so AndroidX releases the request code cleanly.
            main.post { launchers.remove(id)?.unregister() }
            pending.complete(id, result.data.takeIf { result.resultCode == Activity.RESULT_OK })
        }
        launchers[id] = launcher
        return launcher
    }

    private companion object {
        const val STATE_KEY = "etched.webauthn"
        const val REQUEST_IDS = "requestIds"
    }
}
