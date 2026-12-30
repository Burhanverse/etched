/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */
// Adapted from Midori Android (138a1fe68321), MPL-2.0

package com.etched.browser.browser

import android.content.ComponentCallbacks2

/**
 * Legacy [ComponentCallbacks2] trim levels deprecated in API 34.
 * Kept as integer constants so pre-API 34 memory pressure signals preserve exact behavior.
 */
object MemoryTrimLevels {
    const val LEGACY_RUNNING_LOW: Int = 10
    const val LEGACY_RUNNING_CRITICAL: Int = 15
    const val LEGACY_MODERATE: Int = 60
    const val LEGACY_COMPLETE: Int = 80
}

internal data class MemoryProfile(
    val name: String,
    val foreground: Int,
    val background: Int,
) {
    val foregroundUnderPressure: Int get() = background.coerceAtLeast(1)

    companion object {
        fun forDevice(lowRam: Boolean, ramMiB: Long, memoryClass: Int): MemoryProfile = when {
            lowRam || ramMiB <= 2048L || memoryClass <= 128 -> MemoryProfile("compact", foreground = 3, background = 0)
            ramMiB <= 4096L || memoryClass <= 256 -> MemoryProfile("balanced", foreground = 4, background = 0)
            else -> MemoryProfile("large", foreground = 5, background = 0)
        }
    }
}

internal class MemoryBudgetPolicy(
    val profile: MemoryProfile,
    private val nowMs: () -> Long,
) {
    var visible: Boolean = true
        private set

    @Volatile
    private var activitiesStopped: Boolean = false
    private var constrainedUntilMs: Long = 0L

    val limit: Int
        get() = when {
            activitiesStopped -> profile.background
            visible && nowMs() >= constrainedUntilMs -> profile.foreground
            else -> profile.foregroundUnderPressure
        }

    fun setVisible(isVisible: Boolean) {
        activitiesStopped = !isVisible
        visible = isVisible
    }

    fun onTrimMemory(level: Int) {
        if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            visible = false
        }
        if (level in MemoryTrimLevels.LEGACY_RUNNING_LOW until ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= MemoryTrimLevels.LEGACY_MODERATE
        ) {
            constrainedUntilMs = nowMs() + PRESSURE_COOLDOWN_MS
        }
    }

    companion object {
        const val PRESSURE_COOLDOWN_MS = 30_000L

        fun shouldClearBrowserMemory(level: Int): Boolean =
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level in MemoryTrimLevels.LEGACY_RUNNING_LOW until ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN

        /**
         * Returns oldest-active unprotected tab IDs to suspend so live count stays within [maxLive].
         */
        fun selectTabsToSuspend(
            liveTabIds: Collection<String>,
            lastActiveByTabId: Map<String, Long>,
            protectedIds: Set<String>,
            maxLive: Int,
        ): List<String> {
            val target = maxLive.coerceAtLeast(0)
            val excess = liveTabIds.size - target
            if (excess <= 0) return emptyList()
            return liveTabIds.asSequence()
                .filter { it !in protectedIds }
                .sortedBy { lastActiveByTabId[it] ?: 0L }
                .take(excess)
                .toList()
        }

        fun protectedForSuspension(
            selectedTabId: String?,
            splitSecondaryTabId: String?,
            privateTabIds: Set<String>,
            loadingTabIds: Set<String>,
            mediaPlayingTabIds: Set<String>,
            inlineDrainTabIds: Set<String>,
            pendingCloseTabIds: Set<String>,
            extraProtectedIds: Set<String> = emptySet(),
            engineProtectedTabIds: Set<String> = emptySet(),
            popupPairTabIds: Set<String> = emptySet(),
            formDataTabIds: Set<String> = emptySet(),
        ): Set<String> = buildSet {
            if (selectedTabId != null) add(selectedTabId)
            if (splitSecondaryTabId != null) add(splitSecondaryTabId)
            addAll(privateTabIds)
            addAll(loadingTabIds)
            addAll(mediaPlayingTabIds)
            addAll(inlineDrainTabIds)
            addAll(pendingCloseTabIds)
            addAll(extraProtectedIds)
            addAll(engineProtectedTabIds)
            addAll(popupPairTabIds)
            addAll(formDataTabIds)
        }
    }
}
