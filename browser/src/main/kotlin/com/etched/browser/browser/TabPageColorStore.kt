// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import com.etched.browser.engineapi.PageColorSource
import com.etched.browser.engineapi.StatusBarColorRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-tab exact page colors for the status-bar backdrop.
 * Unlike palette seeds these colors are used verbatim (near-white/black are
 * legitimate page colors). Non-private colors persist; private stay in memory.
 * Lazily loaded on first collection.
 */
class TabPageColorStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("etched_tab_pagecolor", Context.MODE_PRIVATE)

    private data class Entry(val argb: Int, val source: PageColorSource)

    private val memory = ConcurrentHashMap<String, Entry>()

    private val _colors = MutableStateFlow<Map<String, Int>>(emptyMap())
    val colors: StateFlow<Map<String, Int>> = _colors.asStateFlow()

    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val restored = LinkedHashMap<String, Int>()
        for ((key, value) in prefs.all) {
            if (key.endsWith(".src")) continue
            val argb = (value as? Int) ?: continue
            val source = runCatching {
                PageColorSource.valueOf(prefs.getString("$key.src", PageColorSource.SNAPSHOT.name) ?: "SNAPSHOT")
            }.getOrDefault(PageColorSource.SNAPSHOT)
            memory[key] = Entry(argb, source)
            restored[key] = argb
        }
        _colors.value = restored
    }

    fun colorFor(tabId: String): Int? {
        ensureLoaded()
        return memory[tabId]?.argb
    }

    fun record(tabId: String, argb: Int, source: PageColorSource, isPrivate: Boolean) {
        ensureLoaded()
        if (!StatusBarColorRules.isUsablePageColor(argb)) return
        val existing = memory[tabId]
        if (!StatusBarColorRules.shouldReplace(existing?.source, source)) return
        memory[tabId] = Entry(argb, source)
        _colors.value = _colors.value + (tabId to argb)
        if (!isPrivate) {
            prefs.edit()
                .putInt(tabId, argb)
                .putString("$tabId.src", source.name)
                .apply()
        }
    }

    fun clear(tabId: String) {
        ensureLoaded()
        memory.remove(tabId)
        _colors.value = _colors.value - tabId
        prefs.edit().remove(tabId).remove("$tabId.src").apply()
    }

    fun clearPersisted() {
        ensureLoaded()
        memory.clear()
        _colors.value = emptyMap()
        prefs.edit().clear().apply()
    }
}

/**
 * Samples the rendered page top from an existing snapshot bitmap (tab
 * thumbnail or overlay capture — never a fresh capture). Points sit in the
 * first rows below the status-bar area; acceptance (low variance) is decided
 * by [StatusBarColorRules.medianSample].
 */
object StatusBarSampler {

    fun sampleTop(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return null
        val fractionsX = listOf(0.08f, 0.3f, 0.5f, 0.7f, 0.92f)
        // Tight to the top edge: header text/links sit lower than the first
        // 1-3% of rows on most pages, which must sample as uniform background.
        val fractionsY = listOf(0.012f, 0.02f, 0.03f)
        val samples = ArrayList<Int>(fractionsX.size * fractionsY.size)
        for (fy in fractionsY) {
            val y = (h * fy).toInt().coerceIn(0, h - 1)
            for (fx in fractionsX) {
                val x = (w * fx).toInt().coerceIn(0, w - 1)
                samples += bitmap.getPixel(x, y)
            }
        }
        return StatusBarColorRules.medianSample(samples)
    }
}
