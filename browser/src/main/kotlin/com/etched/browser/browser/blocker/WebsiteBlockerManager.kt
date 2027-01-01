// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

package com.etched.browser.browser.blocker

import com.etched.browser.browser.AtomicFiles
import com.etched.browser.browser.BgExecutors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages per-profile website blocking rules, HTTPS category list updates (only for enabled
 * categories), and Rust-backed compiled domain database handles.
 */
class WebsiteBlockerManager(
    filesDir: File,
    private val userAgentProvider: () -> String?,
    private val onConfigMirrored: (String) -> Unit = {},
    private val loadNative: Boolean = true,
) {
    private val dir = File(filesDir, "website-blocker")
    private val configFile = File(dir, "config.json")
    private val nativeReady: Boolean = loadNative && WebsiteBlockerNative.isAvailable

    private val handles = ConcurrentHashMap<String, Long>()
    private val _state = MutableStateFlow(
        WebsiteBlockerUiState(
            config = readInitialConfig(),
            nativeReady = nativeReady,
        ),
    )
    val state: StateFlow<WebsiteBlockerUiState> = _state.asStateFlow()

    init {
        if (nativeReady) {
            BgExecutors.io.execute {
                loadEnabledCategoryHandles(_state.value.config)
            }
        }
    }

    private fun readInitialConfig(): WebsiteBlockerConfig {
        if (!configFile.isFile) return WebsiteBlockerConfig()
        return runCatching { WebsiteBlockerConfig.decodeJson(configFile.readText(Charsets.UTF_8)) }
            .getOrDefault(WebsiteBlockerConfig())
    }

    private fun persist(config: WebsiteBlockerConfig) {
        dir.mkdirs()
        val encoded = config.encodeJson()
        BgExecutors.io.execute {
            runCatching { AtomicFiles.writeUtf8(configFile, encoded) }
        }
        onConfigMirrored(encoded)
    }

    private fun categoryTextFile(cat: WebsiteBlockerCategoryId): File = File(dir, "${cat.id}.txt")
    private fun categoryDbFile(cat: WebsiteBlockerCategoryId): File = File(dir, "${cat.id}.wb")

    private fun loadEnabledCategoryHandles(config: WebsiteBlockerConfig) {
        if (!nativeReady) return
        val needed = config.allEnabledCategories()
        handles.keys.toList().forEach { id ->
            if (needed.none { it.id == id }) {
                handles.remove(id)?.let { h ->
                    if (h != 0L) WebsiteBlockerNative.nativeUnloadDatabase(h)
                }
            }
        }
        needed.forEach { cat ->
            if (!handles.containsKey(cat.id)) {
                val dbFile = categoryDbFile(cat)
                if (dbFile.isFile) {
                    val h = WebsiteBlockerNative.nativeLoadDatabase(dbFile.absolutePath)
                    if (h != 0L) handles[cat.id] = h
                }
            }
        }
    }

    fun isBlocked(url: String, profileId: String): Boolean {
        val cfg = _state.value.config.forProfile(profileId)
        if (!cfg.enabled) return false
        val host = WebsiteBlockerPolicy.extractHost(url) ?: return false
        if (cfg.customBlockedSites.isNotEmpty() && WebsiteBlockerPolicy.matchesCustomSite(host, cfg.customBlockedSites)) {
            return true
        }
        if (!nativeReady || cfg.enabledCategories.isEmpty()) return false
        for (catId in cfg.enabledCategories) {
            val h = handles[catId] ?: continue
            if (h != 0L && WebsiteBlockerNative.nativeIsBlocked(h, host)) {
                return true
            }
        }
        return false
    }

    fun setProfileEnabled(profileId: String, enabled: Boolean) {
        val next = _state.value.config.updateProfile(profileId) { it.copy(enabled = enabled) }
        _state.value = _state.value.copy(config = next)
        persist(next)
        BgExecutors.io.execute {
            loadEnabledCategoryHandles(next)
            if (enabled) refreshEnabledCategories(profileId)
        }
    }

    fun setCategoryEnabled(profileId: String, category: WebsiteBlockerCategoryId, enabled: Boolean) {
        val next = _state.value.config.updateProfile(profileId) { p ->
            val cats = if (enabled) p.enabledCategories + category.id else p.enabledCategories - category.id
            p.copy(enabledCategories = cats)
        }
        _state.value = _state.value.copy(config = next)
        persist(next)
        BgExecutors.io.execute {
            loadEnabledCategoryHandles(next)
            if (enabled && next.forProfile(profileId).enabled) {
                refreshCategory(category)
            }
        }
    }

    fun addCustomSite(profileId: String, rawSite: String): Boolean {
        val normalized = WebsiteBlockerPolicy.normalizeDomainInput(rawSite) ?: return false
        val next = _state.value.config.updateProfile(profileId) { p ->
            if (normalized in p.customBlockedSites) p else p.copy(customBlockedSites = (p.customBlockedSites + normalized).sorted())
        }
        _state.value = _state.value.copy(config = next)
        persist(next)
        return true
    }

    fun removeCustomSite(profileId: String, site: String) {
        val next = _state.value.config.updateProfile(profileId) { p ->
            p.copy(customBlockedSites = p.customBlockedSites.filterNot { it.equals(site, ignoreCase = true) })
        }
        _state.value = _state.value.copy(config = next)
        persist(next)
    }

    fun refreshEnabledCategories(profileId: String? = null) {
        val targets = if (profileId == null) {
            _state.value.config.allEnabledCategories()
        } else {
            val p = _state.value.config.forProfile(profileId)
            if (!p.enabled) emptySet() else p.enabledCategories.mapNotNull { WebsiteBlockerCategoryId.byId(it) }.toSet()
        }
        if (targets.isEmpty()) return
        BgExecutors.io.execute {
            targets.forEach { refreshCategory(it) }
        }
    }

    private fun refreshCategory(cat: WebsiteBlockerCategoryId) {
        if (!nativeReady) return
        val current = _state.value
        if (cat.id in current.updatingCategoryIds) return
        _state.value = current.copy(updatingCategoryIds = current.updatingCategoryIds + cat.id)
        try {
            val prevMeta = _state.value.config.categoryMeta[cat.id]
            val txtTarget = categoryTextFile(cat)
            val dbTarget = categoryDbFile(cat)
            val stagedTxt = File(dir, "${cat.id}.txt.stage")
            val result = WebsiteBlockerDownloader.download(
                url = cat.downloadUrl,
                destination = stagedTxt,
                etag = if (dbTarget.isFile) prevMeta?.etag else null,
                lastModified = if (dbTarget.isFile) prevMeta?.lastModified else null,
                userAgentProvider = userAgentProvider,
            )
            when (result) {
                BlockerDownloadResult.NotModified -> {
                    val updatedMeta = (prevMeta ?: WebsiteBlockerCategoryMeta(cat)).copy(lastError = null)
                    updateMeta(cat, updatedMeta)
                }
                is BlockerDownloadResult.Failure -> {
                    // Keep existing compiled DB and previous metadata intact on failure.
                    val updatedMeta = (prevMeta ?: WebsiteBlockerCategoryMeta(cat)).copy(lastError = result.message)
                    updateMeta(cat, updatedMeta)
                }
                is BlockerDownloadResult.Success -> {
                    val compiled = compileTextFileToDb(stagedTxt, dbTarget)
                    if (compiled != null) {
                        runCatching { AtomicFiles.moveReplacing(stagedTxt, txtTarget) }
                        val newHandle = WebsiteBlockerNative.nativeLoadDatabase(dbTarget.absolutePath)
                        if (newHandle != 0L) {
                            val old = handles.put(cat.id, newHandle)
                            if (old != null && old != 0L) WebsiteBlockerNative.nativeUnloadDatabase(old)
                        }
                        updateMeta(
                            cat,
                            WebsiteBlockerCategoryMeta(
                                id = cat,
                                isDownloaded = true,
                                downloadedAtMs = System.currentTimeMillis(),
                                domainCount = compiled.first,
                                fileSizeBytes = compiled.second,
                                etag = result.etag,
                                lastModified = result.lastModified,
                                lastError = null,
                            ),
                        )
                    } else {
                        stagedTxt.delete()
                        val updatedMeta = (prevMeta ?: WebsiteBlockerCategoryMeta(cat)).copy(
                            lastError = "Failed to compile list",
                        )
                        updateMeta(cat, updatedMeta)
                    }
                }
            }
        } finally {
            _state.value = _state.value.copy(updatingCategoryIds = _state.value.updatingCategoryIds - cat.id)
        }
    }

    private fun compileTextFileToDb(src: File, dst: File): Pair<Long, Long>? {
        val builder = WebsiteBlockerNative.nativeCreateBuilder()
        if (builder == 0L) return null
        return try {
            src.bufferedReader(Charsets.UTF_8).use { reader ->
                val chunk = StringBuilder(64 * 1024)
                while (true) {
                    val line = reader.readLine() ?: break
                    chunk.append(line).append('\n')
                    if (chunk.length >= 64 * 1024) {
                        WebsiteBlockerNative.nativeAddText(builder, chunk.toString())
                        chunk.setLength(0)
                    }
                }
                if (chunk.isNotEmpty()) {
                    WebsiteBlockerNative.nativeAddText(builder, chunk.toString())
                }
            }
            val res = JSONObject(WebsiteBlockerNative.nativeFinalizeBuilder(builder, dst.absolutePath))
            if (res.optBoolean("success", false)) {
                res.optLong("domainCount", 0L) to res.optLong("sizeBytes", 0L)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            WebsiteBlockerNative.nativeDestroyBuilder(builder)
        }
    }

    private fun updateMeta(cat: WebsiteBlockerCategoryId, meta: WebsiteBlockerCategoryMeta) {
        val next = _state.value.config.copy(categoryMeta = _state.value.config.categoryMeta + (cat.id to meta))
        _state.value = _state.value.copy(config = next)
        persist(next)
    }

    fun restoreFromBackupJsonIfEmpty(raw: String) {
        if (raw.isBlank()) return
        val cur = _state.value.config
        if (cur.profiles.isNotEmpty()) return
        val restored = WebsiteBlockerConfig.decodeJson(raw)
        if (restored.profiles.isNotEmpty()) {
            _state.value = _state.value.copy(config = restored)
            persist(restored)
            BgExecutors.io.execute { loadEnabledCategoryHandles(restored) }
        }
    }

    fun close() {
        handles.keys.toList().forEach { id ->
            handles.remove(id)?.let { h ->
                if (h != 0L) WebsiteBlockerNative.nativeUnloadDatabase(h)
            }
        }
    }
}
