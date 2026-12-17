// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import com.etched.browser.engineapi.TabThemeSeedRules
import com.etched.browser.engineapi.TabThemeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Per-tab accent seeds for "Match active tab colors".
 * Non-private seeds persist (tab ids are stable across launches, so the first
 * frame after cold start can already use the right color); private-tab seeds
 * are memory-only and dropped with the tab. Higher-priority sources win.
 * Lazily loaded: nothing touches disk until [seeds] is first collected.
 */
class TabThemeSeedStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("etched_tab_theme", Context.MODE_PRIVATE)

    private data class Entry(val argb: Int, val source: TabThemeSource)

    private val memory = ConcurrentHashMap<String, Entry>()

    private val _seeds = MutableStateFlow<Map<String, Int>>(emptyMap())
    val seeds: StateFlow<Map<String, Int>> = _seeds.asStateFlow()

    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val restored = LinkedHashMap<String, Int>()
        for ((key, value) in prefs.all) {
            if (key.endsWith(".src")) continue
            val tabId = key
            val argb = (value as? Int) ?: continue
            val source = runCatching {
                TabThemeSource.valueOf(prefs.getString("$tabId.src", TabThemeSource.FAVICON.name) ?: "FAVICON")
            }.getOrDefault(TabThemeSource.FAVICON)
            memory[tabId] = Entry(argb, source)
            restored[tabId] = argb
        }
        _seeds.value = restored
    }

    fun seedFor(tabId: String): Int? {
        ensureLoaded()
        return memory[tabId]?.argb
    }

    fun record(tabId: String, argb: Int, source: TabThemeSource, isPrivate: Boolean) {
        ensureLoaded()
        if (!TabThemeSeedRules.isUsableSeed(argb)) return
        val existing = memory[tabId]
        if (!TabThemeSeedRules.shouldReplace(existing?.source, source)) return
        memory[tabId] = Entry(argb, source)
        _seeds.value = _seeds.value + (tabId to argb)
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
        _seeds.value = _seeds.value - tabId
        prefs.edit().remove(tabId).remove("$tabId.src").apply()
    }

    /** Clear-data hook: drops every persisted seed (memory reseeds on next nav). */
    fun clearPersisted() {
        ensureLoaded()
        memory.clear()
        _seeds.value = emptyMap()
        prefs.edit().clear().apply()
    }
}

/** Dominant saturated color of a favicon bitmap, for seed extraction. */
object FaviconDominantColor {

    fun extractSeedCandidates(source: Bitmap): List<com.etched.browser.engineapi.SeedCandidate> {
        val size = 16
        val scaled = if (source.width == size && source.height == size) {
            source
        } else {
            Bitmap.createScaledBitmap(source, size, size, true)
        }
        try {
            val buckets = HashMap<Int, IntArray>()
            var totalOpaque = 0
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val px = scaled.getPixel(x, y)
                    val a = (px ushr 24) and 0xFF
                    if (a < 128) continue
                    totalOpaque++
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    if (r > 242 && g > 242 && b > 242) continue
                    val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                    val acc = buckets.getOrPut(key) { IntArray(4) }
                    acc[0]++
                    acc[1] += r
                    acc[2] += g
                    acc[3] += b
                }
            }
            if (totalOpaque == 0) return emptyList()
            val result = ArrayList<com.etched.browser.engineapi.SeedCandidate>(buckets.size)
            for ((_, acc) in buckets) {
                val count = acc[0]
                val r = acc[1] / count
                val g = acc[2] / count
                val b = acc[3] / count
                val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                // Weight is the true area share: a saturated minority bucket
                // (tiny badge/logo detail) must not compete with the
                // favicon's dominant color.
                val share = (count.toDouble() / totalOpaque.toDouble()).coerceIn(0.0, 1.0)
                result += com.etched.browser.engineapi.SeedCandidate(
                    argb = argb,
                    source = com.etched.browser.engineapi.TabThemeSource.FAVICON,
                    weight = share,
                )
            }
            return result
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    fun dominantArgb(source: Bitmap): Int? =
        com.etched.browser.engineapi.ThemeSeedScorer.pickBestSeed(extractSeedCandidates(source))?.argb
}
