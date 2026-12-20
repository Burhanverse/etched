// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.debug

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Debug-only object retention watcher (WeakReference + ReferenceQueue + GC check).
 * Must live solely under app/src/debug and never be packaged in release builds.
 */
object DebugObjectWatcher {
    private val queue = ReferenceQueue<Any>()
    private val nextId = AtomicLong(0L)
    private val watched = ConcurrentHashMap<Long, KeyedWeakRef>()

    private class KeyedWeakRef(
        referent: Any,
        queue: ReferenceQueue<Any>,
        val id: Long,
        val label: String,
    ) : WeakReference<Any>(referent, queue)

    fun watch(target: Any, label: String) {
        drainQueue()
        val id = nextId.incrementAndGet()
        watched[id] = KeyedWeakRef(target, queue, id, label)
    }

    fun retainedCount(): Int {
        drainQueue()
        return watched.size
    }

    fun retainedLabels(): List<String> {
        drainQueue()
        return watched.values.map { it.label }.sorted()
    }

    fun forceGcAndCheck(timeoutMs: Long = 1_500L): List<String> {
        drainQueue()
        if (watched.isEmpty()) return emptyList()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (watched.isNotEmpty() && System.currentTimeMillis() < deadline) {
            Runtime.getRuntime().gc()
            System.runFinalization()
            drainQueue()
            if (watched.isEmpty()) break
            try {
                Thread.sleep(50L)
            } catch (_: InterruptedException) {
                break
            }
        }
        return retainedLabels()
    }

    fun clear() {
        watched.clear()
        drainQueue()
    }

    private fun drainQueue() {
        while (true) {
            val ref = queue.poll() as? KeyedWeakRef ?: break
            watched.remove(ref.id)
        }
    }
}
