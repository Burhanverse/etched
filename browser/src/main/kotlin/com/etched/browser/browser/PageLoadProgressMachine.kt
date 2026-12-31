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
 * Appears immediately on top-level navigation start, ignores false starts
 * (background XHR, subframes, about:blank, same-document SPA/hash),
 * delays visibility briefly on session restore so instant cached restores do not
 * flash while real restores show progress, continues across main-frame redirects,
 * enforces monotonic progress per generation, holds briefly on completion, and
 * fades out gracefully on cancel/error/stall.
 */
class PageLoadProgressMachine(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val scheduleShow: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
    private val scheduleFinish: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
    private val scheduleCancel: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
    private val scheduleWatchdog: (tabId: String, generation: Long, delayMs: Long) -> Unit = { _, _, _ -> },
) {

    private data class TabSlot(
        var phase: LoadProgressPhase = LoadProgressPhase.IDLE,
        var progress: Int = 0,
        var generation: Long = 0L,
        var visible: Boolean = false,
        var startedAtMs: Long = 0L,
        var hadRealProgress: Boolean = false,
        var isBriefFinish: Boolean = false,
        var pendingRestore: Boolean = false,
        var awaitingRestoreShow: Boolean = false,
    ) {
        fun toSnapshot(): TabLoadProgress = TabLoadProgress(
            phase = phase,
            progress = progress,
            generation = generation,
            visible = visible,
            startedAtMs = startedAtMs,
            isBriefFinish = isBriefFinish,
        )
    }

    private val slots = HashMap<String, TabSlot>()

    fun current(tabId: String): TabLoadProgress =
        slots[tabId]?.toSnapshot() ?: TabLoadProgress()

    fun onEvent(tabId: String, event: PageLoadEvent): TabLoadProgress {
        val slot = slots.getOrPut(tabId) { TabSlot() }
        when (event.kind) {
            PageLoadEventKind.SESSION_RESTORE_START -> {
                slot.pendingRestore = true
                if (slot.phase != LoadProgressPhase.IDLE) {
                    slot.generation++
                    resetSlotToIdle(slot)
                }
            }

            PageLoadEventKind.PAGE_START -> {
                if (shouldIgnoreStartUrl(event.url)) {
                    return slot.toSnapshot()
                }
                if (event.isRedirect && slot.phase == LoadProgressPhase.LOADING) {
                    scheduleWatchdog(tabId, slot.generation, STALL_WATCHDOG_MS)
                    return slot.toSnapshot()
                }
                slot.generation++
                slot.phase = LoadProgressPhase.LOADING
                slot.progress = INITIAL_PROGRESS
                slot.startedAtMs = nowMs()
                slot.hadRealProgress = false
                slot.isBriefFinish = false
                if (slot.pendingRestore) {
                    slot.pendingRestore = false
                    slot.awaitingRestoreShow = true
                    slot.visible = false
                    scheduleShow(tabId, slot.generation, RESTORE_SHOW_DELAY_MS)
                } else {
                    slot.awaitingRestoreShow = false
                    slot.visible = true
                }
                scheduleWatchdog(tabId, slot.generation, STALL_WATCHDOG_MS)
            }

            PageLoadEventKind.LOCATION_CHANGE -> Unit

            PageLoadEventKind.PROGRESS_CHANGE -> {
                if (slot.phase != LoadProgressPhase.LOADING) {
                    return slot.toSnapshot()
                }
                val clamped = event.progress.coerceIn(0, 99)
                if (clamped > INITIAL_PROGRESS) {
                    slot.hadRealProgress = true
                }
                slot.progress = maxOf(slot.progress, clamped)
                if (slot.awaitingRestoreShow &&
                    (nowMs() - slot.startedAtMs) >= RESTORE_SHOW_DELAY_MS
                ) {
                    slot.awaitingRestoreShow = false
                    slot.visible = true
                }
                scheduleWatchdog(tabId, slot.generation, STALL_WATCHDOG_MS)
            }

            PageLoadEventKind.PAGE_STOP -> {
                slot.pendingRestore = false
                if (slot.phase == LoadProgressPhase.LOADING) {
                    if (slot.awaitingRestoreShow) {
                        resetSlotToIdle(slot)
                    } else if (event.success) {
                        val elapsed = (nowMs() - slot.startedAtMs).coerceAtLeast(0L)
                        val brief = elapsed < BFCACHE_BRIEF_THRESHOLD_MS && !slot.hadRealProgress
                        slot.phase = LoadProgressPhase.FINISHING
                        slot.progress = 100
                        slot.visible = true
                        slot.isBriefFinish = brief
                        scheduleFinish(
                            tabId,
                            slot.generation,
                            if (brief) BRIEF_FINISH_TOTAL_MS else FINISHING_TOTAL_MS,
                        )
                    } else {
                        enterCancelling(tabId, slot)
                    }
                }
            }

            PageLoadEventKind.LOAD_ERROR,
            PageLoadEventKind.DOWNLOAD_HANDOFF,
            PageLoadEventKind.CRASH_OR_KILL,
            PageLoadEventKind.STOP_REQUESTED -> {
                slot.pendingRestore = false
                when (slot.phase) {
                    LoadProgressPhase.LOADING -> {
                        if (slot.awaitingRestoreShow) {
                            resetSlotToIdle(slot)
                        } else {
                            enterCancelling(tabId, slot)
                        }
                    }
                    LoadProgressPhase.FINISHING -> resetSlotToIdle(slot)
                    LoadProgressPhase.IDLE,
                    LoadProgressPhase.CANCELLING -> Unit
                }
            }
        }
        return slot.toSnapshot()
    }

    fun onShowTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation ||
            slot.phase != LoadProgressPhase.LOADING ||
            !slot.awaitingRestoreShow
        ) {
            return null
        }
        slot.awaitingRestoreShow = false
        slot.visible = true
        return slot.toSnapshot()
    }

    fun onFinishTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation || slot.phase != LoadProgressPhase.FINISHING) return null
        resetSlotToIdle(slot)
        return slot.toSnapshot()
    }

    fun onCancelTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation || slot.phase != LoadProgressPhase.CANCELLING) return null
        resetSlotToIdle(slot)
        return slot.toSnapshot()
    }

    fun onWatchdogTimeout(tabId: String, generation: Long): TabLoadProgress? {
        val slot = slots[tabId] ?: return null
        if (slot.generation != generation || slot.phase != LoadProgressPhase.LOADING) return null
        enterCancelling(tabId, slot)
        return slot.toSnapshot()
    }

    fun onTabClosed(tabId: String) {
        slots.remove(tabId)
    }

    private fun enterCancelling(tabId: String, slot: TabSlot) {
        slot.phase = LoadProgressPhase.CANCELLING
        slot.visible = true
        slot.isBriefFinish = false
        slot.awaitingRestoreShow = false
        scheduleCancel(tabId, slot.generation, CANCEL_FADE_MS)
    }

    private fun resetSlotToIdle(slot: TabSlot) {
        slot.phase = LoadProgressPhase.IDLE
        slot.progress = 0
        slot.visible = false
        slot.startedAtMs = 0L
        slot.hadRealProgress = false
        slot.isBriefFinish = false
        slot.awaitingRestoreShow = false
    }

    companion object {
        const val INITIAL_PROGRESS = 8
        const val CREEP_CAP_PROGRESS = 90
        const val RESTORE_SHOW_DELAY_MS = 200L
        const val BFCACHE_BRIEF_THRESHOLD_MS = 120L
        const val FINISH_RUN_MS = 140L
        const val FINISH_HOLD_MS = 200L
        const val FINISH_FADE_MS = 180L
        const val FINISHING_TOTAL_MS = 560L
        const val BRIEF_FINISH_TOTAL_MS = 180L
        const val CANCEL_FADE_MS = 220L
        const val STALL_WATCHDOG_MS = 20_000L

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
