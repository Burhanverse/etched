// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.ShortcutRules
import com.etched.browser.engineapi.UrlParser

/** One most-frequently-visited site tile rendered above the omnibox before typing. */
data class FrequentSiteItem(
    val hostKey: String,
    val url: String,
    val title: String,
    val visitCount: Int,
    val lastVisitedAtMs: Long,
) {
    val displayTitle: String
        get() = title.trim().ifEmpty { hostKey.ifEmpty { url } }

    val initial: String
        get() {
            val source = title.trim().removePrefix("www.").ifEmpty { hostKey }
            return source.firstOrNull { it.isLetterOrDigit() }?.uppercase()
                ?: source.firstOrNull()?.uppercase()
                ?: "?"
        }
}

/**
 * Pure ranking and privacy rules for the omnibox frequent-sites suggestion grid.
 * Ranks active-profile history by visit count weighted with recency, one tile per site,
 * and excludes hidden hosts without deleting browsing history.
 */
object FrequentSitesRules {
    const val MAX_TILES = 10

    fun hostKeyOf(url: String): String =
        UrlParser.displayHost(url).lowercase().removePrefix("www.")

    fun shouldShowInOmnibox(
        isPrivateTab: Boolean,
        isProfileLocked: Boolean,
        addressTrimmed: String,
        initialAddressTrimmed: String,
        itemCount: Int,
    ): Boolean {
        if (isPrivateTab || isProfileLocked || itemCount <= 0) return false
        return addressTrimmed.isEmpty() || addressTrimmed == initialAddressTrimmed
    }

    fun rankFrequentSites(
        history: List<HistoryRecord>,
        hiddenHosts: Set<String> = emptySet(),
        isPrivateTab: Boolean = false,
        isProfileLocked: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = MAX_TILES,
    ): List<FrequentSiteItem> {
        if (isPrivateTab || isProfileLocked || limit <= 0 || history.isEmpty()) return emptyList()
        val hiddenNormalized = hiddenHosts
            .map { it.trim().lowercase().removePrefix("www.") }
            .filter { it.isNotEmpty() }
            .toSet()

        class Acc(
            val hostKey: String,
            var totalVisits: Int,
            var latestMs: Long,
            var bestUrl: String,
            var bestTitle: String,
            var bestUrlVisits: Int,
            var bestUrlMs: Long,
        )

        val byHost = LinkedHashMap<String, Acc>()
        for (entry in history) {
            val normalized = ShortcutRules.normalizeUrl(entry.url) ?: continue
            val hostKey = hostKeyOf(normalized)
            if (hostKey.isEmpty() || hostKey in hiddenNormalized) continue
            val visits = entry.visitCount.coerceAtLeast(1)
            val ts = entry.visitedAtEpochMs.coerceAtLeast(0L)
            val title = entry.title.trim().ifBlank { hostKey }
            val existing = byHost[hostKey]
            if (existing == null) {
                byHost[hostKey] = Acc(
                    hostKey = hostKey,
                    totalVisits = visits,
                    latestMs = ts,
                    bestUrl = normalized,
                    bestTitle = title,
                    bestUrlVisits = visits,
                    bestUrlMs = ts,
                )
            } else {
                existing.totalVisits += visits
                if (ts > existing.latestMs) existing.latestMs = ts
                val betterEntry = visits > existing.bestUrlVisits ||
                    (visits == existing.bestUrlVisits && ts > existing.bestUrlMs) ||
                    (visits == existing.bestUrlVisits && ts == existing.bestUrlMs && normalized.length < existing.bestUrl.length)
                if (betterEntry) {
                    existing.bestUrl = normalized
                    existing.bestTitle = title
                    existing.bestUrlVisits = visits
                    existing.bestUrlMs = ts
                }
            }
        }

        return byHost.values
            .sortedWith { a, b ->
                val scoreA = frecencyScore(a.totalVisits, a.latestMs, nowMs)
                val scoreB = frecencyScore(b.totalVisits, b.latestMs, nowMs)
                val cmpScore = scoreB.compareTo(scoreA)
                if (cmpScore != 0) cmpScore
                else {
                    val cmpTime = b.latestMs.compareTo(a.latestMs)
                    if (cmpTime != 0) cmpTime else a.hostKey.compareTo(b.hostKey)
                }
            }
            .take(limit)
            .map {
                FrequentSiteItem(
                    hostKey = it.hostKey,
                    url = it.bestUrl,
                    title = it.bestTitle,
                    visitCount = it.totalVisits,
                    lastVisitedAtMs = it.latestMs,
                )
            }
    }

    private fun frecencyScore(totalVisits: Int, latestMs: Long, nowMs: Long): Double {
        val ageDays = ((nowMs - latestMs).coerceAtLeast(0L)).toDouble() / 86_400_000.0
        return totalVisits.toDouble() / (1.0 + ageDays / 14.0)
    }
}
