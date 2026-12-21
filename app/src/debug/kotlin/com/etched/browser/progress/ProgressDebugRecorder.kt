// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.progress

import android.os.SystemClock
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.PageLoadEventKind
import java.util.ArrayDeque

/**
 * Debug-only ring buffer recording page-load state machine events without
 * capturing full URLs or personal browsing data.
 */
object ProgressDebugRecorder {

    private const val MAX_ENTRIES = 256

    data class Entry(
        val timestampMs: Long,
        val tabId: String,
        val kind: PageLoadEventKind,
        val urlClass: String,
        val progress: Int,
        val isSelectedTab: Boolean,
        val isSameDocument: Boolean,
        val resultingPhase: LoadProgressPhase,
        val resultingProgress: Int,
        val visible: Boolean,
    )

    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)

    @JvmStatic
    fun record(
        tabId: String,
        event: PageLoadEvent,
        isSelectedTab: Boolean,
        resultingPhase: LoadProgressPhase,
        resultingProgress: Int,
        visible: Boolean,
    ) {
        synchronized(entries) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(
                Entry(
                    timestampMs = SystemClock.elapsedRealtime(),
                    tabId = tabId,
                    kind = event.kind,
                    urlClass = classifyUrlForLog(event.url),
                    progress = event.progress,
                    isSelectedTab = isSelectedTab,
                    isSameDocument = event.isSameDocument,
                    resultingPhase = resultingPhase,
                    resultingProgress = resultingProgress,
                    visible = visible,
                ),
            )
        }
    }

    @JvmStatic
    fun snapshot(): List<Entry> = synchronized(entries) { entries.toList() }

    @JvmStatic
    fun clear() {
        synchronized(entries) { entries.clear() }
    }

    internal fun classifyUrlForLog(url: String): String {
        if (url.isBlank()) return "empty"
        val lower = url.trim().lowercase()
        return when {
            lower.startsWith("about:blank") -> "about:blank"
            lower.startsWith("about:") -> "about:other"
            lower.startsWith("moz-extension:") -> "moz-extension"
            lower.startsWith("https://") -> "https"
            lower.startsWith("http://") -> "http"
            lower.startsWith("data:") -> "data"
            lower.startsWith("javascript:") -> "javascript"
            else -> lower.substringBefore(':', "other")
        }
    }
}
