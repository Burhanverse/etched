// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.RemoteFilterList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Loads bundled EasyList / EasyPrivacy core filter rules from assets, caches downloaded
 * remote hosts/filter lists on disk, and persists Etched Shield configuration off-main-thread.
 */
class FilterRuleStore(
    private val context: Context,
    filesDir: File,
    private val userAgentProvider: () -> String? = { null },
) {
    private val file = File(filesDir, "filters.json")
    private val remoteDir = File(filesDir, "remote_filters")
    private val _config = MutableStateFlow(FilterRuleConfig())
    val config: StateFlow<FilterRuleConfig> = _config.asStateFlow()

    private val _syncingListIds = MutableStateFlow<Set<String>>(emptySet())
    val syncingListIds: StateFlow<Set<String>> = _syncingListIds.asStateFlow()

    private val _privateAllowlistedHosts = MutableStateFlow<Set<String>>(emptySet())
    val privateAllowlistedHosts: StateFlow<Set<String>> = _privateAllowlistedHosts.asStateFlow()

    @Volatile
    private var easyListLines: List<String> = emptyList()

    @Volatile
    private var easyPrivacyLines: List<String> = emptyList()

    @Volatile
    private var easyListCosmeticLines: List<String> = emptyList()

    @Volatile
    private var compiledFilters: CompiledFilters = CompiledFilters(emptySet(), emptyList(), emptySet())

    @Volatile
    private var compiledCosmetics: CosmeticFilters = CosmeticFilters.EMPTY

    fun loadAsync(onCompiled: (CompiledFilters) -> Unit) {
        BgExecutors.io.execute {
            easyListLines = readAssetLines("filters/easylist_core.txt")
            easyPrivacyLines = readAssetLines("filters/easyprivacy_core.txt")
            easyListCosmeticLines = readAssetLines("filters/easylist_cosmetic_core.txt")
            val loaded = readConfig()
            _config.value = loaded
            onCompiled(compileWithCachedRemotes(loaded))
        }
    }

    fun update(
        transform: (FilterRuleConfig) -> FilterRuleConfig,
        onCompiled: (CompiledFilters) -> Unit,
    ) {
        val next = transform(_config.value)
        _config.value = next
        BgExecutors.io.execute {
            writeConfig(next)
            onCompiled(compileWithCachedRemotes(next))
        }
    }

    fun addRemoteList(
        rawUrl: String,
        customName: String = "",
        onDone: (Result<RemoteFilterList>, CompiledFilters?) -> Unit,
    ) {
        val normalized = RemoteFilterFetcher.normalizeRemoteUrl(rawUrl)
        if (!RemoteFilterFetcher.isValidHttpsUrl(normalized)) {
            onDone(Result.failure(IllegalArgumentException("Enter a valid public HTTPS URL")), null)
            return
        }
        if (_config.value.remoteLists.any { it.url.equals(normalized, ignoreCase = true) }) {
            onDone(Result.failure(IllegalArgumentException("This filter list is already added")), null)
            return
        }

        val id = "rl_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val resolvedName = customName.trim().ifBlank { RemoteFilterFetcher.inferListName(normalized) }
        _syncingListIds.value = _syncingListIds.value + id

        BgExecutors.io.execute {
            try {
                val downloaded = RemoteFilterFetcher.fetch(normalized, userAgentProvider).getOrElse { err ->
                    onDone(Result.failure(err), null)
                    return@execute
                }
                val count = FilterEngine.countRules(downloaded)
                if (count == 0) {
                    onDone(Result.failure(IllegalArgumentException("No valid filter or host rules found")), null)
                    return@execute
                }
                writeRemoteCache(id, downloaded)
                val entry = RemoteFilterList(
                    id = id,
                    name = resolvedName,
                    url = normalized,
                    enabled = true,
                    ruleCount = count,
                    lastUpdatedMs = System.currentTimeMillis(),
                    lastError = null,
                )
                val next = _config.value.copy(remoteLists = _config.value.remoteLists + entry)
                _config.value = next
                writeConfig(next)
                val compiled = compileWithCachedRemotes(next)
                onDone(Result.success(entry), compiled)
            } finally {
                _syncingListIds.value = _syncingListIds.value - id
            }
        }
    }

    fun refreshRemoteList(
        id: String,
        onDone: (Result<RemoteFilterList>, CompiledFilters?) -> Unit,
    ) {
        val existing = _config.value.remoteLists.firstOrNull { it.id == id }
        if (existing == null) {
            onDone(Result.failure(IllegalArgumentException("List not found")), null)
            return
        }
        _syncingListIds.value = _syncingListIds.value + id
        BgExecutors.network.execute {
            try {
                val result = refreshSingleOnIo(existing)
                val compiled = if (result.isSuccess) compileWithCachedRemotes(_config.value) else null
                onDone(result, compiled)
            } finally {
                _syncingListIds.value = _syncingListIds.value - id
            }
        }
    }

    fun refreshAllRemoteLists(onCompiled: (CompiledFilters) -> Unit) {
        val currentLists = _config.value.remoteLists
        if (currentLists.isEmpty()) return
        BgExecutors.network.execute {
            var anySuccess = false
            for (item in currentLists) {
                _syncingListIds.value = _syncingListIds.value + item.id
                try {
                    val res = refreshSingleOnIo(item)
                    if (res.isSuccess) anySuccess = true
                } finally {
                    _syncingListIds.value = _syncingListIds.value - item.id
                }
            }
            if (anySuccess) {
                onCompiled(compileWithCachedRemotes(_config.value))
            }
        }
    }

    fun toggleRemoteList(
        id: String,
        enabled: Boolean,
        onCompiled: (CompiledFilters) -> Unit,
    ) {
        update(
            transform = { cfg ->
                cfg.copy(
                    remoteLists = cfg.remoteLists.map {
                        if (it.id == id) it.copy(enabled = enabled) else it
                    },
                )
            },
            onCompiled = onCompiled,
        )
    }

    fun removeRemoteList(
        id: String,
        onCompiled: (CompiledFilters) -> Unit,
    ) {
        val next = _config.value.copy(
            remoteLists = _config.value.remoteLists.filterNot { it.id == id },
        )
        _config.value = next
        BgExecutors.io.execute {
            runCatching { File(remoteDir, "$id.txt").delete() }
            writeConfig(next)
            onCompiled(compileWithCachedRemotes(next))
        }
    }

    fun togglePrivateAllowlist(site: String) {
        val clean = site.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return
        val cur = _privateAllowlistedHosts.value
        _privateAllowlistedHosts.value = if (clean in cur) cur - clean else cur + clean
    }

    fun clearPrivateAllowlist() {
        _privateAllowlistedHosts.value = emptySet()
    }

    fun testUrl(url: String, pageHost: String? = null): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
        return FilterEngine.match(normalized, pageHost, compiledFilters)
    }

    fun cosmeticPayloadForHost(
        host: String,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
        isPrivate: Boolean = false,
    ): com.etched.browser.engineapi.CosmeticHostPayload {
        if (!_config.value.masterEnabled || !_config.value.cosmeticFiltersEnabled) {
            return com.etched.browser.engineapi.CosmeticHostPayload()
        }
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isEmpty()) return com.etched.browser.engineapi.CosmeticHostPayload()
        if (FilterEngine.isAllowlistedForProfile(
                host = cleanHost,
                compiled = compiledFilters,
                profileId = profileId,
                isPrivate = isPrivate,
                privateAllowlistedHosts = _privateAllowlistedHosts.value,
            )
        ) {
            return com.etched.browser.engineapi.CosmeticHostPayload()
        }
        val bare = FilterEngine.stripPort(cleanHost)
        return compiledCosmetics.rulesForHost(bare).toPayload()
    }

    private fun refreshSingleOnIo(existing: RemoteFilterList): Result<RemoteFilterList> {
        val fetchResult = RemoteFilterFetcher.fetch(existing.url, userAgentProvider)
        return fetchResult.fold(
            onSuccess = { body ->
                val count = FilterEngine.countRules(body)
                if (count == 0) {
                    val errMsg = "No valid rules found"
                    updateListEntry(existing.id) { it.copy(lastError = errMsg) }
                    Result.failure(IllegalArgumentException(errMsg))
                } else {
                    writeRemoteCache(existing.id, body)
                    val updated = existing.copy(
                        ruleCount = count,
                        lastUpdatedMs = System.currentTimeMillis(),
                        lastError = null,
                    )
                    updateListEntry(existing.id) { updated }
                    Result.success(updated)
                }
            },
            onFailure = { err ->
                val errMsg = err.message ?: "Refresh failed"
                updateListEntry(existing.id) { it.copy(lastError = errMsg) }
                Result.failure(err)
            },
        )
    }

    private fun updateListEntry(id: String, transform: (RemoteFilterList) -> RemoteFilterList) {
        val next = _config.value.copy(
            remoteLists = _config.value.remoteLists.map { if (it.id == id) transform(it) else it },
        )
        _config.value = next
        writeConfig(next)
    }

    private fun compileWithCachedRemotes(cfg: FilterRuleConfig): CompiledFilters {
        val remoteLines = if (!cfg.masterEnabled) {
            emptyList()
        } else {
            cfg.remoteLists
                .filter { it.enabled }
                .mapNotNull { list ->
                    val f = File(remoteDir, "${list.id}.txt")
                    if (!f.isFile) null
                    else runCatching { f.bufferedReader().useLines { it.toList() } }.getOrNull()
                }
        }
        val compiled = FilterEngine.compile(easyListLines, easyPrivacyLines, cfg, remoteLines)
        compiledFilters = compiled
        val cosmeticSources = if (!cfg.masterEnabled) {
            emptyList()
        } else {
            buildList {
                if (cfg.easyListEnabled && easyListCosmeticLines.isNotEmpty()) add(easyListCosmeticLines)
                addAll(remoteLines)
                if (cfg.customRulesEnabled && cfg.customRules.isNotEmpty()) add(cfg.customRules)
            }
        }
        compiledCosmetics = if (cosmeticSources.isEmpty()) {
            CosmeticFilters.EMPTY
        } else {
            CosmeticFilters.parseLines(cosmeticSources)
        }
        return compiled
    }

    private fun writeRemoteCache(id: String, body: String) {
        runCatching {
            if (!remoteDir.exists()) remoteDir.mkdirs()
            val target = File(remoteDir, "$id.txt")
            AtomicFiles.writeUtf8(target, body)
        }
    }

    private fun readAssetLines(path: String): List<String> = runCatching {
        context.assets.open(path).bufferedReader().useLines { it.toList() }
    }.getOrDefault(emptyList())

    private fun readConfig(): FilterRuleConfig {
        if (!file.isFile) return FilterRuleConfig()
        return runCatching { decodeConfigJson(file.readText(Charsets.UTF_8)) }.getOrDefault(FilterRuleConfig())
    }

    private fun writeConfig(cfg: FilterRuleConfig) {
        runCatching {
            AtomicFiles.writeUtf8(file, encodeConfigJson(cfg))
        }
    }

    companion object {
        internal fun decodeConfigJson(raw: String): FilterRuleConfig {
            if (raw.isBlank()) return FilterRuleConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val customArr = obj.optJSONArray("customRules") ?: JSONArray()
                val allowArr = obj.optJSONArray("allowlistedSites") ?: JSONArray()
                val allowByProfileObj = obj.optJSONObject("allowlistedSitesByProfile")
                val allowByProfile = LinkedHashMap<String, List<String>>()
                if (allowByProfileObj != null) {
                    val keys = allowByProfileObj.keys()
                    while (keys.hasNext()) {
                        val pid = keys.next().trim()
                        if (pid.isEmpty() || pid == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) continue
                        val arr = allowByProfileObj.optJSONArray(pid) ?: continue
                        val list = List(arr.length()) { arr.optString(it) }
                            .map { it.trim().lowercase().removePrefix("www.") }
                            .filter { it.isNotBlank() }
                            .distinct()
                        if (list.isNotEmpty()) allowByProfile[pid] = list
                    }
                }
                val remoteArr = obj.optJSONArray("remoteLists") ?: JSONArray()
                val remotes = buildList {
                    for (i in 0 until remoteArr.length()) {
                        val item = remoteArr.optJSONObject(i) ?: continue
                        val id = item.optString("id")
                        val url = item.optString("url")
                        if (id.isBlank() || url.isBlank()) continue
                        add(
                            RemoteFilterList(
                                id = id,
                                name = item.optString("name").ifBlank { RemoteFilterFetcher.inferListName(url) },
                                url = url,
                                enabled = item.optBoolean("enabled", true),
                                ruleCount = item.optInt("ruleCount", 0),
                                lastUpdatedMs = item.optLong("lastUpdatedMs", 0L),
                                lastError = item.optString("lastError").takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                }
                val cbSitesArr = obj.optJSONArray("cookieBannerSitesOff") ?: JSONArray()
                val cbSitesByProfileObj = obj.optJSONObject("cookieBannerSitesOffByProfile")
                val cbSitesByProfile = LinkedHashMap<String, List<String>>()
                if (cbSitesByProfileObj != null) {
                    val keys = cbSitesByProfileObj.keys()
                    while (keys.hasNext()) {
                        val pid = keys.next()
                        val arr = cbSitesByProfileObj.optJSONArray(pid) ?: continue
                        val sites = List(arr.length()) { arr.optString(it) }
                            .map { it.trim().lowercase().trimEnd('.').removePrefix("www.") }
                            .filter { it.isNotBlank() }
                            .distinct()
                        if (sites.isNotEmpty()) cbSitesByProfile[pid] = sites
                    }
                }
                val legacyAutoconsent = if (obj.has("autoconsentEnabled")) obj.optBoolean("autoconsentEnabled", true) else null
                val storedCookieMode = obj.optString("cookieBannerMode", "").takeIf { it.isNotBlank() }
                val resolvedCookieMode = com.etched.browser.engineapi.CookieBannerMode.fromStorage(storedCookieMode, legacyAutoconsent)
                val savedSnapshot = obj.optJSONObject("savedSnapshot")?.let { snap ->
                    val idsArr = snap.optJSONArray("enabledRemoteListIds") ?: JSONArray()
                    val mode = com.etched.browser.engineapi.CookieBannerMode.fromStorage(
                        snap.optString("cookieBannerMode", "").takeIf { it.isNotBlank() },
                        legacySwitch = null,
                    )
                    com.etched.browser.engineapi.ShieldSavedSnapshot(
                        easyListEnabled = snap.optBoolean("easyListEnabled", true),
                        easyPrivacyEnabled = snap.optBoolean("easyPrivacyEnabled", true),
                        cosmeticFiltersEnabled = snap.optBoolean("cosmeticFiltersEnabled", true),
                        cookieBannerMode = mode,
                        enabledRemoteListIds = List(idsArr.length()) { idsArr.optString(it) }.filter { it.isNotBlank() },
                        customRulesEnabled = snap.optBoolean("customRulesEnabled", true),
                        linkCleaningEnabled = snap.optBoolean("linkCleaningEnabled", true),
                        popupBlockingEnabled = snap.optBoolean("popupBlockingEnabled", true),
                    )
                }
                FilterRuleConfig(
                    masterEnabled = obj.optBoolean("masterEnabled", true),
                    easyListEnabled = obj.optBoolean("easyListEnabled", true),
                    easyPrivacyEnabled = obj.optBoolean("easyPrivacyEnabled", true),
                    autoconsentEnabled = resolvedCookieMode != com.etched.browser.engineapi.CookieBannerMode.OFF,
                    cookieBannerMode = resolvedCookieMode,
                    cookieBannerSitesOff = List(cbSitesArr.length()) { cbSitesArr.optString(it) }
                        .map { it.trim().lowercase().trimEnd('.').removePrefix("www.") }
                        .filter { it.isNotBlank() }
                        .distinct(),
                    cookieBannerSitesOffByProfile = cbSitesByProfile,
                    cosmeticFiltersEnabled = obj.optBoolean("cosmeticFiltersEnabled", true),
                    customRulesEnabled = obj.optBoolean("customRulesEnabled", true),
                    customRules = List(customArr.length()) { customArr.optString(it) }.filter { it.isNotBlank() },
                    allowlistedSites = List(allowArr.length()) { allowArr.optString(it) }.filter { it.isNotBlank() },
                    allowlistedSitesByProfile = allowByProfile,
                    remoteLists = remotes,
                    savedSnapshot = savedSnapshot,
                )
            }.getOrDefault(FilterRuleConfig())
        }

        internal fun encodeConfigJson(cfg: FilterRuleConfig): String {
            val remoteArr = JSONArray().apply {
                cfg.remoteLists.forEach { r ->
                    put(
                        JSONObject().apply {
                            put("id", r.id)
                            put("name", r.name)
                            put("url", r.url)
                            put("enabled", r.enabled)
                            put("ruleCount", r.ruleCount)
                            put("lastUpdatedMs", r.lastUpdatedMs)
                            if (r.lastError != null) put("lastError", r.lastError)
                        },
                    )
                }
            }
            val obj = JSONObject().apply {
                put("masterEnabled", cfg.masterEnabled)
                put("easyListEnabled", cfg.easyListEnabled)
                put("easyPrivacyEnabled", cfg.easyPrivacyEnabled)
                put("autoconsentEnabled", cfg.cookieBannerMode != com.etched.browser.engineapi.CookieBannerMode.OFF)
                put("cookieBannerMode", cfg.cookieBannerMode.storageValue)
                put("cookieBannerSitesOff", JSONArray(cfg.cookieBannerSitesOff))
                val cbByProfileJson = JSONObject()
                cfg.cookieBannerSitesOffByProfile.forEach { (pid, sites) ->
                    cbByProfileJson.put(pid, JSONArray(sites))
                }
                put("cookieBannerSitesOffByProfile", cbByProfileJson)
                put("cosmeticFiltersEnabled", cfg.cosmeticFiltersEnabled)
                put("customRulesEnabled", cfg.customRulesEnabled)
                put("customRules", JSONArray(cfg.customRules))
                put("allowlistedSites", JSONArray(cfg.allowlistedSites))
                val allowByProfileJson = JSONObject()
                cfg.allowlistedSitesByProfile.forEach { (pid, sites) ->
                    val cleanPid = pid.trim()
                    if (cleanPid.isNotEmpty() && cleanPid != com.etched.browser.engineapi.DEFAULT_PROFILE_ID && sites.isNotEmpty()) {
                        allowByProfileJson.put(cleanPid, JSONArray(sites))
                    }
                }
                put("allowlistedSitesByProfile", allowByProfileJson)
                put("remoteLists", remoteArr)
                cfg.savedSnapshot?.let { snap ->
                    put(
                        "savedSnapshot",
                        JSONObject().apply {
                            put("easyListEnabled", snap.easyListEnabled)
                            put("easyPrivacyEnabled", snap.easyPrivacyEnabled)
                            put("cosmeticFiltersEnabled", snap.cosmeticFiltersEnabled)
                            put("cookieBannerMode", snap.cookieBannerMode.storageValue)
                            put("enabledRemoteListIds", JSONArray(snap.enabledRemoteListIds))
                            put("customRulesEnabled", snap.customRulesEnabled)
                            put("linkCleaningEnabled", snap.linkCleaningEnabled)
                            put("popupBlockingEnabled", snap.popupBlockingEnabled)
                        },
                    )
                }
            }
            return obj.toString()
        }
    }
}
