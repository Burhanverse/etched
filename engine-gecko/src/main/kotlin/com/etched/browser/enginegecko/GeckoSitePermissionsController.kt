// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.Context
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.SitePermissionPolicy
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal class GeckoSitePermissionsController(
    private val permPrefs: android.content.SharedPreferences,
    private val recordPermissionRadar: (origin: String, types: List<SitePermissionType>, granted: Boolean) -> Unit,
) : SitePermissionsController {
    constructor(
        appContext: Context,
        recordPermissionRadar: (origin: String, types: List<SitePermissionType>, granted: Boolean) -> Unit,
    ) : this(
        permPrefs = appContext.getSharedPreferences("etched_site_perms", Context.MODE_PRIVATE),
        recordPermissionRadar = recordPermissionRadar,
    )

    private data class PendingEntry(
        val tabId: String,
        val prompt: SitePermissionPrompt,
        val settle: (Boolean) -> Unit,
    )

    private val privateSessionPermissions = ConcurrentHashMap<String, Boolean>()
    private val pendingLock = Any()
    private val pendingByTab = LinkedHashMap<String, ArrayDeque<PendingEntry>>()
    private var selectedTabId: String? = null

    @Volatile
    var activeContextId: String = DEFAULT_PROFILE_ID
        private set

    private val _pendingPermPrompt = MutableStateFlow<SitePermissionPrompt?>(null)
    private val _sitePermissions = MutableStateFlow<List<SitePermissionRecord>>(readSavedPermissions())

    override val pendingPrompt: StateFlow<SitePermissionPrompt?> = _pendingPermPrompt.asStateFlow()
    override val permissions: StateFlow<List<SitePermissionRecord>> = _sitePermissions.asStateFlow()

    fun setSelectedTab(tabId: String?) {
        synchronized(pendingLock) {
            selectedTabId = tabId
            publishPendingLocked()
        }
    }

    fun cancelForTab(tabId: String) {
        val cancelled: List<PendingEntry> = synchronized(pendingLock) {
            val q = pendingByTab.remove(tabId)
            val list = q?.toList().orEmpty()
            publishPendingLocked()
            list
        }
        cancelled.forEach { it.settle(false) }
    }

    fun cancelAll() {
        val cancelled: List<PendingEntry> = synchronized(pendingLock) {
            val list = pendingByTab.values.flatMap { it.toList() }
            pendingByTab.clear()
            publishPendingLocked()
            list
        }
        cancelled.forEach { it.settle(false) }
    }

    fun tabIdsWithPendingPrompts(): Set<String> = synchronized(pendingLock) {
        pendingByTab.keys.toSet()
    }

    private fun publishPendingLocked() {
        val head = selectedTabId?.let { pendingByTab[it]?.firstOrNull() }
            ?: if (selectedTabId == null) pendingByTab.values.firstOrNull { it.isNotEmpty() }?.firstOrNull() else null
        _pendingPermPrompt.value = head?.prompt
    }

    private fun removePending(entry: PendingEntry) {
        synchronized(pendingLock) {
            val q = pendingByTab[entry.tabId]
            if (q != null) {
                q.remove(entry)
                if (q.isEmpty()) pendingByTab.remove(entry.tabId)
            }
            publishPendingLocked()
        }
    }

    override fun refresh() {
        _sitePermissions.value = readSavedPermissions(activeContextId)
    }

    override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {
        permPrefs.edit().putBoolean(permKey(origin, type, activeContextId), allowed).apply()
        _sitePermissions.value = readSavedPermissions(activeContextId)
    }

    override fun setActiveContext(contextId: String?) {
        activeContextId = contextId?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_ID
        _sitePermissions.value = readSavedPermissions(activeContextId)
    }

    override fun clearContext(contextId: String) {
        val clean = contextId.trim()
        if (clean.isEmpty() || clean == DEFAULT_PROFILE_ID) return
        val prefix = "$clean|"
        val edit = permPrefs.edit()
        permPrefs.all.keys.filter { it.startsWith(prefix) }.forEach { edit.remove(it) }
        edit.apply()
        if (activeContextId == clean) {
            activeContextId = DEFAULT_PROFILE_ID
        }
        _sitePermissions.value = readSavedPermissions(activeContextId)
    }

    override fun exportAllPermissions(): Map<String, List<SitePermissionRecord>> {
        val grouped = LinkedHashMap<String, MutableList<SitePermissionRecord>>()
        for ((key, value) in permPrefs.all) {
            if (value !is Boolean) continue
            val parts = key.split('|')
            val (ctx, origin, typeName) = when (parts.size) {
                3 -> Triple(parts[0], parts[1], parts[2])
                2 -> Triple(DEFAULT_PROFILE_ID, parts[0], parts[1])
                else -> continue
            }
            val type = runCatching { SitePermissionType.valueOf(typeName) }.getOrNull() ?: continue
            grouped.getOrPut(ctx) { ArrayList() }.add(
                SitePermissionRecord(origin = origin, type = type, allowed = value),
            )
        }
        return grouped
    }

    override fun importPermissions(entries: Map<String, List<SitePermissionRecord>>): Int {
        if (entries.isEmpty()) return 0
        val edit = permPrefs.edit()
        var count = 0
        for ((ctx, records) in entries) {
            val cleanCtx = ctx.trim().ifBlank { DEFAULT_PROFILE_ID }
            for (rec in records) {
                if (rec.origin.isBlank()) continue
                edit.putBoolean(permKey(rec.origin, rec.type, cleanCtx), rec.allowed)
                count++
            }
        }
        edit.apply()
        _sitePermissions.value = readSavedPermissions(activeContextId)
        return count
    }

    override fun replacePermissions(entries: Map<String, List<SitePermissionRecord>>): Int {
        val edit = permPrefs.edit().clear()
        var count = 0
        for ((ctx, records) in entries) {
            val cleanCtx = ctx.trim().ifBlank { DEFAULT_PROFILE_ID }
            for (rec in records) {
                if (rec.origin.isBlank()) continue
                edit.putBoolean(permKey(rec.origin, rec.type, cleanCtx), rec.allowed)
                count++
            }
        }
        edit.apply()
        _sitePermissions.value = readSavedPermissions(activeContextId)
        return count
    }

    fun clearPrivateSessionPermissions() {
        privateSessionPermissions.clear()
    }

    fun handlePermissionRequest(
        origin: String,
        types: List<SitePermissionType>,
        isPrivate: Boolean,
        resolvedContextId: String?,
        tabId: String = DEFAULT_TAB_KEY,
        onDecision: (Boolean) -> Unit,
    ) {
        val settled = AtomicBoolean(false)
        val settleOnce: (Boolean) -> Unit = { allow ->
            if (settled.compareAndSet(false, true)) {
                onDecision(allow)
            }
        }
        val originKey = SitePermissionPolicy.originKey(origin)
        if (originKey == null ||
            !SitePermissionPolicy.isSecureOriginForSensitivePermission(originKey)
        ) {
            settleOnce(false)
        } else {
            val displayOrigin = UrlParser.displayHost(originKey).ifBlank { originKey }
            val cached = types.mapNotNull { t ->
                val v = if (isPrivate) {
                    privateSessionPermissions["$originKey|${t.name}"]
                } else {
                    lookupSavedPermission(originKey, t, resolvedContextId)
                }
                v?.let { t to it }
            }
            if (cached.size == types.size) {
                val granted = cached.all { it.second }
                if (!isPrivate) recordPermissionRadar(displayOrigin, types, granted)
                settleOnce(granted)
            } else {
                lateinit var entry: PendingEntry
                val prompt = SitePermissionPrompt(displayOrigin, types) { allow ->
                    if (!settled.get()) {
                        removePending(entry)
                        if (isPrivate) {
                            types.forEach { t -> privateSessionPermissions["$originKey|${t.name}"] = allow }
                        } else {
                            types.forEach { t ->
                                permPrefs.edit().putBoolean(permKey(originKey, t, resolvedContextId), allow).apply()
                            }
                            if (resolvedContextId == activeContextId) {
                                _sitePermissions.value = readSavedPermissions(activeContextId)
                            }
                            recordPermissionRadar(displayOrigin, types, allow)
                        }
                        settleOnce(allow)
                    }
                }
                entry = PendingEntry(tabId = tabId, prompt = prompt, settle = settleOnce)
                synchronized(pendingLock) {
                    pendingByTab.getOrPut(tabId) { ArrayDeque() }.addLast(entry)
                    publishPendingLocked()
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_TAB_KEY = "__default__"
    }

    private fun permKey(origin: String, type: SitePermissionType, contextId: String? = activeContextId): String {
        val host = UrlParser.displayHost(origin).ifBlank { origin }
        val ctx = contextId?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_ID
        return if (ctx == DEFAULT_PROFILE_ID) {
            "${host}|${type.name}"
        } else {
            "${ctx}|${host}|${type.name}"
        }
    }

    private fun readSavedPermissions(contextId: String = activeContextId): List<SitePermissionRecord> {
        val isDefault = contextId == DEFAULT_PROFILE_ID
        val prefix = "$contextId|"
        return permPrefs.all.mapNotNull { (key, value) ->
            if (value !is Boolean) return@mapNotNull null
            val parts = key.split('|')
            val (origin, typeStr) = when {
                isDefault && parts.size == 2 -> parts[0] to parts[1]
                !isDefault && parts.size == 3 && key.startsWith(prefix) -> parts[1] to parts[2]
                else -> return@mapNotNull null
            }
            val type = runCatching { SitePermissionType.valueOf(typeStr) }.getOrNull() ?: return@mapNotNull null
            SitePermissionRecord(origin, type, value)
        }.sortedBy { it.origin }
    }

    private fun lookupSavedPermission(
        origin: String,
        type: SitePermissionType,
        contextId: String? = activeContextId,
    ): Boolean? {
        val key = permKey(origin, type, contextId)
        return if (permPrefs.contains(key)) permPrefs.getBoolean(key, false) else null
    }
}
