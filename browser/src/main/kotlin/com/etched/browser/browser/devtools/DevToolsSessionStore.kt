// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.browser.devtools

import com.etched.browser.engineapi.DevToolsConsoleEvent
import com.etched.browser.engineapi.DevToolsConsoleLevel
import com.etched.browser.engineapi.DevToolsNetworkEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

data class DevToolsConsoleEntry(
    val id: Long,
    val level: DevToolsConsoleLevel,
    val message: String,
    val source: String,
    val line: Int,
    val timestampMs: Long,
)

data class DevToolsNetworkEntry(
    val id: Long,
    val method: String,
    val url: String,
    val type: String,
    val status: Int,
    val statusText: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val fromCache: Boolean,
    val error: String,
    val requestHeaders: List<Pair<String, String>>,
    val responseHeaders: List<Pair<String, String>>,
    val timestampMs: Long,
) {
    val failed: Boolean get() = error.isNotEmpty()
}

data class DevToolsTabState(
    val tabId: String,
    val profileId: String,
    val isPrivate: Boolean,
    val console: List<DevToolsConsoleEntry> = emptyList(),
    val network: List<DevToolsNetworkEntry> = emptyList(),
    val preserveLog: Boolean = false,
    val lastUpdatedMs: Long = 0L,
)

object DevToolsSanitizer {
    const val MAX_MESSAGE_CHARS = 4_000
    const val MAX_SOURCE_CHARS = 512
    const val MAX_URL_CHARS = 2_048
    const val MAX_HEADERS = 64
    const val MAX_HEADER_NAME_CHARS = 128
    const val MAX_HEADER_VALUE_CHARS = 1_024

    fun sanitizeText(raw: String, maxChars: Int = MAX_MESSAGE_CHARS): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(minOf(raw.length, maxChars))
        for (i in raw.indices) {
            if (sb.length >= maxChars) break
            val c = raw[i]
            if (c == '\n' || c == '\t' || (c >= ' ' && c != '\u007F')) {
                sb.append(c)
            }
        }
        return sb.toString()
    }

    fun sanitizeHeaders(headers: List<Pair<String, String>>): List<Pair<String, String>> =
        headers.take(MAX_HEADERS).map { (k, v) ->
            sanitizeText(k, MAX_HEADER_NAME_CHARS) to sanitizeText(v, MAX_HEADER_VALUE_CHARS)
        }
}

/**
 * Memory-only, size-capped, profile- and private-isolated store for Developer Tools.
 * Never persists to disk, never logs captured data, and clears on tab close or profile lock.
 */
class DevToolsSessionStore {
    private val nextId = AtomicLong(1L)
    private val lock = Any()

    @Volatile
    var enabled: Boolean = false
        private set

    private val _tabs = MutableStateFlow<Map<String, DevToolsTabState>>(emptyMap())
    val tabs: StateFlow<Map<String, DevToolsTabState>> = _tabs.asStateFlow()

    fun setEnabled(value: Boolean) {
        synchronized(lock) {
            enabled = value
            if (!value) {
                _tabs.value = emptyMap()
            }
        }
    }

    fun setPreserveLog(tabId: String, preserve: Boolean, profileId: String, isPrivate: Boolean) {
        synchronized(lock) {
            if (!enabled || tabId.isBlank()) return
            _tabs.update { map ->
                val cur = map[tabId] ?: DevToolsTabState(
                    tabId = tabId,
                    profileId = profileId,
                    isPrivate = isPrivate,
                )
                enforceTabCap(map + (tabId to cur.copy(preserveLog = preserve, lastUpdatedMs = System.currentTimeMillis())))
            }
        }
    }

    fun recordConsole(
        event: DevToolsConsoleEvent,
        profileId: String,
        isPrivate: Boolean,
        isProfileLocked: Boolean,
    ) {
        if (!enabled || isProfileLocked || event.tabId.isBlank()) return
        val safeLevel = when (event.level) {
            DevToolsConsoleLevel.LOG,
            DevToolsConsoleLevel.INFO,
            DevToolsConsoleLevel.WARN,
            DevToolsConsoleLevel.ERROR,
            DevToolsConsoleLevel.DEBUG,
            -> event.level
            DevToolsConsoleLevel.INPUT,
            DevToolsConsoleLevel.RESULT,
            -> DevToolsConsoleLevel.LOG
        }
        val entry = DevToolsConsoleEntry(
            id = nextId.getAndIncrement(),
            level = safeLevel,
            message = DevToolsSanitizer.sanitizeText(event.message),
            source = DevToolsSanitizer.sanitizeText(event.source, DevToolsSanitizer.MAX_SOURCE_CHARS),
            line = event.line.coerceAtLeast(0),
            timestampMs = event.timestampMs,
        )
        synchronized(lock) {
            if (!enabled) return
            _tabs.update { map ->
                val cur = existingOrNew(map, event.tabId, profileId, isPrivate)
                val nextList = (cur.console + entry).takeLast(MAX_CONSOLE_ENTRIES)
                enforceTabCap(map + (event.tabId to cur.copy(console = nextList, lastUpdatedMs = entry.timestampMs)))
            }
        }
    }

    fun addInputEntry(tabId: String, expression: String, profileId: String, isPrivate: Boolean) {
        if (!enabled || tabId.isBlank()) return
        val entry = DevToolsConsoleEntry(
            id = nextId.getAndIncrement(),
            level = DevToolsConsoleLevel.INPUT,
            message = DevToolsSanitizer.sanitizeText(expression),
            source = "",
            line = 0,
            timestampMs = System.currentTimeMillis(),
        )
        synchronized(lock) {
            if (!enabled) return
            _tabs.update { map ->
                val cur = existingOrNew(map, tabId, profileId, isPrivate)
                val nextList = (cur.console + entry).takeLast(MAX_CONSOLE_ENTRIES)
                enforceTabCap(map + (tabId to cur.copy(console = nextList, lastUpdatedMs = entry.timestampMs)))
            }
        }
    }

    fun addEvalResult(tabId: String, ok: Boolean, output: String, profileId: String, isPrivate: Boolean) {
        if (!enabled || tabId.isBlank()) return
        val entry = DevToolsConsoleEntry(
            id = nextId.getAndIncrement(),
            level = if (ok) DevToolsConsoleLevel.RESULT else DevToolsConsoleLevel.ERROR,
            message = DevToolsSanitizer.sanitizeText(output),
            source = "",
            line = 0,
            timestampMs = System.currentTimeMillis(),
        )
        synchronized(lock) {
            if (!enabled) return
            _tabs.update { map ->
                val cur = existingOrNew(map, tabId, profileId, isPrivate)
                val nextList = (cur.console + entry).takeLast(MAX_CONSOLE_ENTRIES)
                enforceTabCap(map + (tabId to cur.copy(console = nextList, lastUpdatedMs = entry.timestampMs)))
            }
        }
    }

    fun recordNetwork(
        event: DevToolsNetworkEvent,
        profileId: String,
        isPrivate: Boolean,
        isProfileLocked: Boolean,
    ) {
        if (!enabled || isProfileLocked || event.tabId.isBlank()) return
        val entry = DevToolsNetworkEntry(
            id = nextId.getAndIncrement(),
            method = DevToolsSanitizer.sanitizeText(event.method, 16).ifEmpty { "GET" },
            url = DevToolsSanitizer.sanitizeText(event.url, DevToolsSanitizer.MAX_URL_CHARS),
            type = DevToolsSanitizer.sanitizeText(event.type, 32).ifEmpty { "other" },
            status = event.status.coerceIn(0, 999),
            statusText = DevToolsSanitizer.sanitizeText(event.statusText, 128),
            durationMs = event.durationMs.coerceAtLeast(0L),
            sizeBytes = event.sizeBytes,
            fromCache = event.fromCache,
            error = DevToolsSanitizer.sanitizeText(event.error, 256),
            requestHeaders = DevToolsSanitizer.sanitizeHeaders(event.requestHeaders),
            responseHeaders = DevToolsSanitizer.sanitizeHeaders(event.responseHeaders),
            timestampMs = event.timestampMs,
        )
        synchronized(lock) {
            if (!enabled) return
            _tabs.update { map ->
                val base = existingOrNew(map, event.tabId, profileId, isPrivate)
                val cur = if (event.isMainFrameNavigation && !base.preserveLog) {
                    base.copy(console = emptyList(), network = emptyList())
                } else {
                    base
                }
                val nextNet = (cur.network + entry).takeLast(MAX_NETWORK_ENTRIES)
                enforceTabCap(map + (event.tabId to cur.copy(network = nextNet, lastUpdatedMs = entry.timestampMs)))
            }
        }
    }

    fun clearConsole(tabId: String) {
        synchronized(lock) {
            _tabs.update { map ->
                val cur = map[tabId] ?: return@update map
                map + (tabId to cur.copy(console = emptyList()))
            }
        }
    }

    fun clearNetwork(tabId: String) {
        synchronized(lock) {
            _tabs.update { map ->
                val cur = map[tabId] ?: return@update map
                map + (tabId to cur.copy(network = emptyList()))
            }
        }
    }

    fun onNavigationStarted(tabId: String) {
        synchronized(lock) {
            _tabs.update { map ->
                val cur = map[tabId] ?: return@update map
                if (cur.preserveLog) map else map + (tabId to cur.copy(console = emptyList(), network = emptyList()))
            }
        }
    }

    fun onTabClosed(tabId: String) {
        synchronized(lock) {
            _tabs.update { it - tabId }
        }
    }

    fun clearForProfile(profileId: String) {
        synchronized(lock) {
            _tabs.update { map -> map.filterValues { it.profileId != profileId } }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            _tabs.value = emptyMap()
        }
    }

    private fun existingOrNew(
        map: Map<String, DevToolsTabState>,
        tabId: String,
        profileId: String,
        isPrivate: Boolean,
    ): DevToolsTabState {
        val existing = map[tabId]
        if (existing != null && existing.profileId == profileId && existing.isPrivate == isPrivate) {
            return existing
        }
        return DevToolsTabState(
            tabId = tabId,
            profileId = profileId,
            isPrivate = isPrivate,
        )
    }

    private fun enforceTabCap(map: Map<String, DevToolsTabState>): Map<String, DevToolsTabState> {
        if (map.size <= MAX_TRACKED_TABS) return map
        val sorted = map.entries.sortedByDescending { it.value.lastUpdatedMs }.take(MAX_TRACKED_TABS)
        return sorted.associate { it.key to it.value }
    }

    companion object {
        const val MAX_CONSOLE_ENTRIES = 500
        const val MAX_NETWORK_ENTRIES = 300
        const val MAX_TRACKED_TABS = 16
    }
}
