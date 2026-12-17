// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class HostColorEntry(
    val host: String,
    val statusBarColor: Int?,
    val accentSeed: Int?,
    val updatedAtMs: Long,
)

interface HostThemeStorage {
    fun loadRaw(): String?
    fun saveRaw(serialized: String)
    fun clear()
}

private class SharedPrefsHostThemeStorage(
    private val prefs: SharedPreferences,
) : HostThemeStorage {
    override fun loadRaw(): String? = prefs.getString(KEY_JSON, null)

    override fun saveRaw(serialized: String) {
        prefs.edit().putString(KEY_JSON, serialized).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_JSON = "lru_entries_v1"
    }
}

class InMemoryHostThemeStorage : HostThemeStorage {
    private var raw: String? = null
    override fun loadRaw(): String? = raw
    override fun saveRaw(serialized: String) { raw = serialized }
    override fun clear() { raw = null }
}

/**
 * Bounded per-host LRU color memory with expiry for non-private tabs.
 * Gives instant color continuity on repeat visits while self-updating once fresh
 * DOM/rendered samples arrive. Private tabs never read or write this cache.
 */
class HostThemeColorCache(
    private val storage: HostThemeStorage,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        context: Context,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        clockMs: () -> Long = { System.currentTimeMillis() },
    ) : this(
        storage = SharedPrefsHostThemeStorage(
            context.applicationContext.getSharedPreferences("etched_host_theme_cache", Context.MODE_PRIVATE),
        ),
        maxEntries = maxEntries,
        maxAgeMs = maxAgeMs,
        clockMs = clockMs,
    )

    private val entries = object : LinkedHashMap<String, HostColorEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HostColorEntry>?): Boolean =
            size > maxEntries
    }

    private var loaded = false

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val raw = storage.loadRaw() ?: return
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return
        val now = clockMs()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val host = obj.optString("h").trim().lowercase()
            if (host.isEmpty()) continue
            val ts = obj.optLong("t", 0L)
            if (now - ts > maxAgeMs) continue
            val status = if (obj.has("s") && !obj.isNull("s")) obj.optInt("s") else null
            val accent = if (obj.has("a") && !obj.isNull("a")) obj.optInt("a") else null
            entries[host] = HostColorEntry(host, status, accent, ts)
        }
    }

    @Synchronized
    fun get(host: String): HostColorEntry? {
        val clean = normalizeHost(host) ?: return null
        ensureLoaded()
        val found = entries[clean] ?: return null
        if (clockMs() - found.updatedAtMs > maxAgeMs) {
            entries.remove(clean)
            persistLocked()
            return null
        }
        return found
    }

    @Synchronized
    fun put(host: String, statusBarColor: Int?, accentSeed: Int?) {
        val clean = normalizeHost(host) ?: return
        if (statusBarColor == null && accentSeed == null) return
        ensureLoaded()
        val prev = entries[clean]
        val merged = HostColorEntry(
            host = clean,
            statusBarColor = statusBarColor ?: prev?.statusBarColor,
            accentSeed = accentSeed ?: prev?.accentSeed,
            updatedAtMs = clockMs(),
        )
        entries[clean] = merged
        persistLocked()
    }

    @Synchronized
    fun clear() {
        loaded = true
        entries.clear()
        storage.clear()
    }

    @Synchronized
    fun size(): Int {
        ensureLoaded()
        return entries.size
    }

    private fun persistLocked() {
        val arr = JSONArray()
        for (entry in entries.values) {
            val obj = JSONObject()
                .put("h", entry.host)
                .put("t", entry.updatedAtMs)
            if (entry.statusBarColor != null) obj.put("s", entry.statusBarColor)
            if (entry.accentSeed != null) obj.put("a", entry.accentSeed)
            arr.put(obj)
        }
        storage.saveRaw(arr.toString())
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 64
        const val DEFAULT_MAX_AGE_MS = 7L * 24L * 3600L * 1000L

        fun normalizeHost(host: String): String? {
            val clean = host.trim().lowercase().removePrefix("www.")
            if (clean.isEmpty() || clean == "new tab") return null
            return clean
        }
    }
}
