// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.PageLoadEventKind
import com.etched.browser.engineapi.TabLoadProgress

/**
 * Pure per-tab state machine for page-load progress.
 *
 * Eliminates false starts (background XHR, subframes, about:blank, session restore,
 * same-document SPA/hash changes), debounces instant/bfcache loads, enforces monotonic
 * progress per navigation generation, and cleans up stalled loads via a watchdog.
 */
class PageLoadProgressMachine(
    private val scheduleDebounce: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
    private val scheduleFinish: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
    private val scheduleWatchdog: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
) {

    private data class TabSlot(
        var phase: LoadProgressPhase = LoadProgressPhase.IDLE,
        var progress: Int = 0,
        var generation: Long = 0L,
        var visible: Boolean = false,
        var suppressNextRestoreStart: Boolean = false,
    ) {
        fun toSnapshot(): TabLoadProgress = TabLoadProgress(
            phase = phase,
            progress = progress,
            generation = generation,
            visible = visible,
        )
    }

    private val slots = HashMap<String, TabSlot>()

    fun current(tabId: String): TabLoadProgress =
        slots[tabId]?.toSnapshot() ?: TabLoadProgress()

    fun onEvent(tabId: String, event: PageLoadEvent): TabLoadProgress {
        val slot = slots.getOrPut(tabId) { TabSlot() }
        when (event.kind) {
            PageLoadEventKind.SESSION_RESTORE_START -> {
                slot.suppressNextRestoreStart = true
                if (slot.phase != LoadProgressPhase.IDLE) {
                    slot.generation++
                    slot.phase = LoadProgressPhase.IDLE
                    slot.progress = 0
                    slot.visible = false
                }
            }

            PageLoadEventKind.PAGE_START -> {
                if (slot.suppressNextRestoreStart) {
                    slot.suppressNextRestoreStart = false
                    return slot.toSnapshot()
                }
                if (shouldIgnoreStartUrl(event.url)) {
                    return slot.toSnapshot()
                }
                slot.generation++
                val gen = slot.generation
                slot.phase = LoadProgressPhase.PENDING
                slot.progress = INITIAL_HEAD_START
                slot.visible = false
                scheduleDebounce(tabId, gen, PENDING_DEBOUNCE_MS)
                scheduleWatchdog(tabId, gen, STALL_WATCHDOG_MS)
            }

            PageLoadEventKind.LOCATION_CHANGE -> {
                if (event.isSameDocument || slot.phase == LoadProgressPhase.IDLE) {
                    return slot.toSnapshot()
                }
            }

            PageLoadEventKind.PROGRESS_CHANGE -> {
                if (slot.phase != LoadProgressPhase.PENDING && slot.phase != LoadProgressPhase.LOADING) {
                    return slot.toSnapshot()
                }
                val clamped = event.progress.coerceIn(0, 99)
                slot.progress = maxOf(slot.progress, clamped)
                scheduleWatchdog(tabId, slot.generation, STALL_WATCHDOG_MS)
            }

            PageLoadEventKind.PAGE_STOP -> {
                slot.suppressNextRestoreStart = false
                when (slot.phase) {
                    LoadProgressPhase.PENDING -> {
                        slot.generation++
                        slot.phase = LoadProgressPhase.IDLE
                        slot.progress = 0
                        slot.visible = false
                    }
                    LoadProgressPhase.LOADING -> {
                        slot.generation++
                        if (event.success) {
                            slot.phase = LoadProgressPhase.FINISHING
                            slot.progress = 100
                            slot.visible = true
                            scheduleFinish(tabId, slot.generation, FINISHING_FADE_MS)
                        } else {
                            slot.phase = LoadProgressPhase.IDLE
                            slot.progress = 0
                            slot.visible = false
                        }
                    }
                    LoadProgressPhase.IDLE,
                    LoadProgressPhase.FINISHING -> Unit
                }
            }

            PageLoadEventKind.LOAD_ERROR,
            PageLoadEventKind.DOWNLOAD_HANDOFF,
            PageLoadEventKind.CRASH_OR_KILL,
            PageLoadEventKind.STOP_REQUESTED -> {
                slot.suppressNextRestoreStart = false
                if (slot.phase != LoadProgressPhase.IDLE) {
                    slot.generation++
                    slot.phase = LoadProgressPhase.IDLE
                    slot.progress = 0
                    slot.visible = false
                }
            }
        }
        return slot.toSnapshot()
    }

    fun onDebounceTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation || slot.phase != LoadProgressPhase.PENDING) return null
        slot.phase = LoadProgressPhase.LOADING
        slot.progress = maxOf(slot.progress, INITIAL_HEAD_START)
        slot.visible = true
        return slot.toSnapshot()
    }

    fun onFinishTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation || slot.phase != LoadProgressPhase.FINISHING) return null
        slot.phase = LoadProgressPhase.IDLE
        slot.progress = 0
        slot.visible = false
        return slot.toSnapshot()
    }

    fun onWatchdogTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation) return null
        if (slot.phase != LoadProgressPhase.PENDING && slot.phase != LoadProgressPhase.LOADING) return null
        slot.generation++
        slot.phase = LoadProgressPhase.IDLE
        slot.progress = 0
        slot.visible = false
        return slot.toSnapshot()
    }

    fun onTabClosed(tabId: String) {
        slots.remove(tabId)
    }

    companion object {
        const val INITIAL_HEAD_START = 8
        const val PENDING_DEBOUNCE_MS = 135L
        const val FINISHING_FADE_MS = 220L
        const val STALL_WATCHDOG_MS = 15_000L

        internal fun shouldIgnoreStartUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return true
            val lower = trimmed.lowercase()
            return lower == "about:blank" ||
                lower == "about:empty" ||
                lower.startsWith("data:") ||
                lower.startsWith("javascript:")
        }
    }
}
