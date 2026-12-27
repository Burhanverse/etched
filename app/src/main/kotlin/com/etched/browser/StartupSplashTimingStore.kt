// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Context
import android.content.SharedPreferences
import com.etched.browser.browser.BgExecutors
import com.etched.browser.engineapi.SplashDurationVariant
import com.etched.browser.engineapi.StartupStateResolver

/**
 * Tracks cold-start readiness times across launches and selects the adaptive
 * splash duration variant (900 / 1300 / 1800 ms) from the rolling median of the
 * last 5 cold starts.
 */
internal class StartupSplashTimingStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private var history: List<Long> =
        StartupStateResolver.parseColdStartHistory(prefs.getString(KEY_HISTORY, null))
    private var appliedVariant: SplashDurationVariant =
        SplashDurationVariant.fromId(prefs.getString(KEY_APPLIED_VARIANT, null))

    fun activeLaunchVariant(sdkInt: Int): SplashDurationVariant {
        if (sdkInt < 33) return SplashDurationVariant.MEDIUM
        return synchronized(lock) { appliedVariant }
    }

    fun nextLaunchVariant(sdkInt: Int): SplashDurationVariant =
        synchronized(lock) {
            StartupStateResolver.chooseNextSplashVariant(history, sdkInt)
        }

    fun currentMedianMs(): Long? =
        synchronized(lock) { StartupStateResolver.medianColdStartMs(history) }

    fun currentHistory(): List<Long> =
        synchronized(lock) { history.toList() }

    fun recordColdStartReady(
        readyElapsedMs: Long,
        sdkInt: Int,
    ): SplashDurationVariant {
        val updatedHistory: List<Long>
        val nextVariant: SplashDurationVariant
        synchronized(lock) {
            updatedHistory = StartupStateResolver.recordColdStartSample(history, readyElapsedMs)
            history = updatedHistory
            nextVariant = StartupStateResolver.chooseNextSplashVariant(updatedHistory, sdkInt)
            appliedVariant = nextVariant
        }
        val encodedHistory = StartupStateResolver.encodeColdStartHistory(updatedHistory)
        BgExecutors.io.execute {
            prefs.edit()
                .putString(KEY_HISTORY, encodedHistory)
                .putString(KEY_APPLIED_VARIANT, nextVariant.id)
                .commit()
        }
        return nextVariant
    }

    private companion object {
        const val PREFS_NAME = "etched_splash_timing"
        const val KEY_HISTORY = "cold_ready_ms"
        const val KEY_APPLIED_VARIANT = "applied_variant"
    }
}
