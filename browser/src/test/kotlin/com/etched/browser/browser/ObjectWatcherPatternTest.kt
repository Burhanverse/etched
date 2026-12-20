// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

class ObjectWatcherPatternTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun `debug object watcher lives only in app debug source set`() {
        val root = repoRoot()
        assertTrue(File(root, "app/src/debug/kotlin/com/etched/browser/debug/DebugObjectWatcher.kt").isFile)
        assertFalse(File(root, "app/src/main/kotlin/com/etched/browser/debug/DebugObjectWatcher.kt").exists())
        assertFalse(File(root, "app/src/release/kotlin/com/etched/browser/debug/DebugObjectWatcher.kt").exists())
    }

    @Test
    fun `weak reference queue clears collected objects and flags retained ones`() {
        val queue = ReferenceQueue<Any>()
        var collectible: Any? = ByteArray(1024)
        val retained = ByteArray(1024)
        val collectibleRef = WeakReference(collectible!!, queue)
        val retainedRef = WeakReference(retained, queue)

        collectible = null
        val deadline = System.currentTimeMillis() + 1_500L
        while (collectibleRef.get() != null && System.currentTimeMillis() < deadline) {
            System.gc()
            Thread.sleep(25L)
        }

        assertTrue("Expected collectible object to be GC'd", collectibleRef.get() == null)
        assertTrue("Expected strongly held object to stay retained", retainedRef.get() === retained)
    }
}
