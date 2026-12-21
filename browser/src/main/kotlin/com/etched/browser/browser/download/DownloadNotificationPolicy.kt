// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadNotificationHelper (queue policy)

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus

enum class NotificationKind { PROGRESS, STATE_CHANGE, COMPLETE, FAILED }

/**
 * Rate-limited coalescing queue: progress updates for the same id collapse to the
 * latest snapshot and emit at most once per [minIntervalMs]; state changes and
 * terminal events always go first and are never dropped.
 */
class DownloadNotificationQueue(private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS) {

    private data class Pending(val item: DownloadItem, val kind: NotificationKind)

    private val lock = Any()
    private val pendingProgress = LinkedHashMap<String, Pending>()
    private val lastEmitAtMs = HashMap<String, Long>()
    private val immediate = ArrayDeque<Pending>()

    fun offer(item: DownloadItem, nowMs: Long): List<DownloadItem> = synchronized(lock) {
        val kind = when (item.status) {
            DownloadStatus.COMPLETE -> NotificationKind.COMPLETE
            DownloadStatus.FAILED, DownloadStatus.CANCELLED -> NotificationKind.FAILED
            DownloadStatus.PAUSED, DownloadStatus.QUEUED -> NotificationKind.STATE_CHANGE
            else -> NotificationKind.PROGRESS
        }
        if (kind == NotificationKind.PROGRESS) {
            pendingProgress[item.id] = Pending(item, kind) // coalesce: latest wins
            if (nowMs - (lastEmitAtMs[item.id] ?: Long.MIN_VALUE / 2) >= minIntervalMs) {
                val due = pendingProgress.remove(item.id) ?: return emptyList()
                lastEmitAtMs[item.id] = nowMs
                return listOf(due.item)
            }
            return emptyList()
        }
        pendingProgress.remove(item.id)
        lastEmitAtMs[item.id] = nowMs
        val p = Pending(item, kind)
        immediate.addLast(p)
        drainLocked().map { it.item }
    }

    /** Flushes coalesced progress that has become due; state changes always drain first. */
    fun flushDue(nowMs: Long): List<DownloadItem> = synchronized(lock) {
        val out = ArrayList<DownloadItem>()
        while (immediate.isNotEmpty()) out += immediate.removeFirst().item
        val dueIds = pendingProgress.filter { (_, p) ->
            nowMs - (lastEmitAtMs[p.item.id] ?: Long.MIN_VALUE / 2) >= minIntervalMs
        }.keys.toList()
        for (id in dueIds) {
            val p = pendingProgress.remove(id) ?: continue
            lastEmitAtMs[id] = nowMs
            out += p.item
        }
        out
    }

    private fun drainLocked(): List<Pending> {
        val out = ArrayList<Pending>(immediate.size)
        while (immediate.isNotEmpty()) out += immediate.removeFirst()
        return out
    }

    fun hasPending(id: String): Boolean = synchronized(lock) { id in pendingProgress }

    fun clear(id: String) = synchronized(lock) {
        pendingProgress.remove(id)
        lastEmitAtMs.remove(id)
        immediate.removeAll { it.item.id == id }
        Unit
    }

    fun reset() = synchronized(lock) {
        pendingProgress.clear()
        lastEmitAtMs.clear()
        immediate.clear()
    }

    fun offerItems(item: DownloadItem, nowMs: Long): List<DownloadItem> = offer(item, nowMs)

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 1_000L
    }
}
