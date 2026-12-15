// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import com.etched.browser.engineapi.FilterRuleConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Loads bundled EasyList / EasyPrivacy core filter rules from assets and persists
 * Etched Shield configuration (toggles, custom rules, allowlisted sites) off-main-thread.
 */
class FilterRuleStore(
    private val context: Context,
    filesDir: File,
) {
    private val file = File(filesDir, "filters.json")
    private val _config = MutableStateFlow(FilterRuleConfig())
    val config: StateFlow<FilterRuleConfig> = _config.asStateFlow()

    @Volatile
    private var easyListLines: List<String> = emptyList()

    @Volatile
    private var easyPrivacyLines: List<String> = emptyList()

    @Volatile
    private var compiledFilters: CompiledFilters = CompiledFilters(emptySet(), emptyList(), emptySet())

    fun loadAsync(onCompiled: (CompiledFilters) -> Unit) {
        BgExecutors.io.execute {
            easyListLines = readAssetLines("filters/easylist_core.txt")
            easyPrivacyLines = readAssetLines("filters/easyprivacy_core.txt")
            val loaded = readConfig()
            _config.value = loaded
            val compiled = FilterEngine.compile(easyListLines, easyPrivacyLines, loaded)
            compiledFilters = compiled
            onCompiled(compiled)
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
            val compiled = FilterEngine.compile(easyListLines, easyPrivacyLines, next)
            compiledFilters = compiled
            onCompiled(compiled)
        }
    }

    fun testUrl(url: String, pageHost: String? = null): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
        return FilterEngine.match(normalized, pageHost, compiledFilters)
    }

    private fun readAssetLines(path: String): List<String> = runCatching {
        context.assets.open(path).bufferedReader().useLines { it.toList() }
    }.getOrDefault(emptyList())

    private fun readConfig(): FilterRuleConfig {
        if (!file.isFile) return FilterRuleConfig()
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val customArr = obj.optJSONArray("customRules") ?: JSONArray()
            val allowArr = obj.optJSONArray("allowlistedSites") ?: JSONArray()
            FilterRuleConfig(
                easyListEnabled = obj.optBoolean("easyListEnabled", true),
                easyPrivacyEnabled = obj.optBoolean("easyPrivacyEnabled", true),
                customRules = List(customArr.length()) { customArr.optString(it) }.filter { it.isNotBlank() },
                allowlistedSites = List(allowArr.length()) { allowArr.optString(it) }.filter { it.isNotBlank() },
            )
        }.getOrDefault(FilterRuleConfig())
    }

    private fun writeConfig(cfg: FilterRuleConfig) {
        runCatching {
            val obj = JSONObject().apply {
                put("easyListEnabled", cfg.easyListEnabled)
                put("easyPrivacyEnabled", cfg.easyPrivacyEnabled)
                put("customRules", JSONArray(cfg.customRules))
                put("allowlistedSites", JSONArray(cfg.allowlistedSites))
            }
            val tmp = File(file.parentFile, "filters.json.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }
}
