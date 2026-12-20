// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThumbnailAndTabEvictionTest {

    @Test
    fun `ThumbnailStore keeps portrait aspect ratio and uses 24MB byte budget`() {
        val spec = ThumbnailStore.computePortraitDimensions(1080, 2400)
        assertEquals(1080, spec.targetWidth)
        assertEquals(2400, spec.targetHeight)
        assertEquals(24 * 1024, ThumbnailStore.MAX_CACHE_KB)
    }

    @Test
    fun `TabStore deleteState removes persisted state file`() {
        val dir = kotlin.io.path.createTempDirectory("tabstore_evict").toFile()
        try {
            val store = TabStore(dir)
            store.writeState("tab-1", "{\"url\":\"https://example.com\"}")
            val stateFile = File(dir, "tabs/tab-1.state")
            assertTrue(stateFile.isFile)
            store.deleteState("tab-1")
            assertTrue(!stateFile.exists())
            assertNull(store.readState("tab-1"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
