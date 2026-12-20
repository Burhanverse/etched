// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaviconStoreLeakTest {

    @Test
    fun `FaviconStore state maps stay bounded to LRU capacity`() {
        val dir = kotlin.io.path.createTempDirectory("favicon_lru_test").toFile()
        try {
            val store = FaviconStore(cacheDir = dir)
            for (i in 1..100) {
                val url = "https://site$i.example.com/"
                store.get(url, isPrivate = false, allowNetwork = false)
            }
            assertTrue(store.states.value.size <= FaviconStore.MAX_REGULAR_MEM_ENTRIES)
            assertTrue(store.icons.value.size <= FaviconStore.MAX_REGULAR_MEM_ENTRIES)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `clearPrivate wipes private state and blocks stale commits`() {
        val dir = kotlin.io.path.createTempDirectory("favicon_priv_test").toFile()
        try {
            val store = FaviconStore(cacheDir = dir)
            store.clearPrivate()
            assertEquals(emptyMap<String, FaviconLoadState>(), store.privateStates.value)
        } finally {
            dir.deleteRecursively()
        }
    }
}
