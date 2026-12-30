// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import com.etched.browser.browser.AtomicFiles
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Atomic per-account local snapshot cache for Zen Spaces preview (`zen-spaces-cache.json`).
 * Generation-guarded so an in-flight read cannot overwrite a cleared sign-out state.
 */
class ZenSnapshotCache(private val filesDir: File) {
    private val file = File(filesDir, CACHE_FILE_NAME)
    private val lock = Any()
    private val generation = AtomicLong(0L)

    fun currentGeneration(): Long = generation.get()

    fun save(snapshot: ZenSpaces.ZenSnapshot, accountUid: String, capturedGeneration: Long) {
        synchronized(lock) {
            if (capturedGeneration != generation.get()) return
            val wrapper = JSONObject()
                .put("version", VERSION)
                .put("account", accountUid)
                .put("snapshot", ZenSpaces.encodeSnapshot(snapshot))
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.writeUtf8(file, wrapper.toString())
            }
        }
    }

    fun load(accountUid: String): ZenSpaces.ZenSnapshot? = synchronized(lock) {
        if (!file.isFile) return null
        runCatching {
            val wrapper = JSONObject(file.readText(Charsets.UTF_8))
            if (wrapper.optInt("version", -1) != VERSION) return null
            if (wrapper.optString("account") != accountUid) return null
            wrapper.optJSONObject("snapshot")?.let(ZenSpaces::decodeSnapshot)
        }.getOrNull()
    }

    fun clear() {
        synchronized(lock) {
            generation.incrementAndGet()
            runCatching { file.delete() }
        }
    }

    private companion object {
        const val CACHE_FILE_NAME = "zen-spaces-cache.json"
        const val VERSION = 1
    }
}
