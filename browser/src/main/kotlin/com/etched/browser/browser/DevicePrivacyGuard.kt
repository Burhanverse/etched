// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

package com.etched.browser.browser

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import com.etched.browser.engineapi.ClearDataOption
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

object DevicePrivacyPolicy {
    val APP_LOCK_TIMEOUT_OPTIONS: List<Int> = listOf(0, 60, 300, 900)
    val CLIPBOARD_CLEAR_OPTIONS: List<Int> = listOf(0, 30, 60, 300)

    fun shouldRelockAfterBackground(
        appLockEnabled: Boolean,
        alreadyLocked: Boolean,
        backgroundAtMs: Long,
        nowMs: Long,
        timeoutSeconds: Int,
    ): Boolean {
        if (!appLockEnabled || alreadyLocked) return false
        if (timeoutSeconds <= 0) return true
        val elapsed = nowMs - backgroundAtMs
        return elapsed >= timeoutSeconds * 1000L
    }

    fun shouldClearOnLaunch(
        clearOnExitEnabled: Boolean,
        exitClearPending: Boolean,
    ): Boolean = clearOnExitEnabled && exitClearPending

    fun shouldScheduleClipboardClear(
        delaySeconds: Int,
        startedActivityCount: Int,
        nowMs: Long,
        ignoreUntilMs: Long,
    ): Boolean = delaySeconds > 0 && startedActivityCount > 0 && nowMs >= ignoreUntilMs

    fun shouldClearClipboard(savedStamp: Long, currentStamp: Long?): Boolean =
        savedStamp > 0L && currentStamp != null && currentStamp == savedStamp

    fun shouldApplySecureWindow(
        screenshotBlockingEnabled: Boolean,
        profileOrAppLocked: Boolean,
        activeTabIsPrivate: Boolean,
    ): Boolean = screenshotBlockingEnabled || profileOrAppLocked || activeTabIsPrivate

    fun formatDurationLabel(seconds: Int): String = when (seconds) {
        0 -> "Immediate"
        30 -> "30 sec"
        60 -> "1 min"
        300 -> "5 min"
        900 -> "15 min"
        else -> "${seconds}s"
    }

    fun formatClipboardLabel(seconds: Int): String = when (seconds) {
        0 -> "Off"
        else -> formatDurationLabel(seconds)
    }
}

/**
 * Process-scoped guard coordinating app-wide lock timeout, screenshot blocking,
 * clipboard auto-clear, and process-death-safe clear-on-exit across all activities.
 */
class DevicePrivacyGuard(
    private val settingsStore: BrowserSettingsStore,
    private val profileLockController: ProfileLockController,
    private val isRuntimeReady: () -> Boolean,
    private val clearEngineData: (options: Set<ClearDataOption>, onComplete: () -> Unit) -> Unit,
    private val clearHistoryAndClosedAllProfiles: () -> Unit,
    private val clearPersistedTabsOnColdStart: () -> Unit,
    private val clearCachesAfterExit: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var installedApp: Application? = null
    private var startedCount = 0
    private var aliveCount = 0
    private var launches = 0
    private var inBackground = true
    private var backgroundAtMs = 0L
    private var clearRunning = false
    private var coldStartTabsCleared = false
    private var clipboardTask: Runnable? = null
    private var clipboardStamp = 0L
    private var ignoreClipUntilMs = 0L
    private val screenGuardOverrides = WeakHashMap<Activity, Boolean>()

    fun install(app: Application) {
        if (installedApp != null) return
        installedApp = app
        if (settingsStore.state.value.appLockEnabled) {
            profileLockController.lockApp()
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.addPrimaryClipChangedListener { onClipChanged(app) }
        }
    }

    /**
     * Runs before TabManager restores tabs on cold start so "Clear tabs on exit"
     * takes effect even after the OS killed the process.
     */
    fun consumeColdStartExitClearIfNeeded() {
        if (coldStartTabsCleared) return
        coldStartTabsCleared = true
        val s = settingsStore.state.value
        if (!DevicePrivacyPolicy.shouldClearOnLaunch(s.clearOnExitEnabled, settingsStore.isExitClearPending())) {
            return
        }
        if (s.clearOnExitTabs) {
            runCatching { clearPersistedTabsOnColdStart() }
        }
        runExitClear()
    }

    fun onRuntimeReady() {
        runExitClear()
    }

    fun markExitClearPendingSync() {
        if (!settingsStore.state.value.clearOnExitEnabled) return
        settingsStore.setExitClearPending(true, commit = true)
    }

    fun setScreenGuardOverride(activity: Activity, block: Boolean) {
        if (block) screenGuardOverrides[activity] = true else screenGuardOverrides.remove(activity)
        applyScreenGuard(activity)
    }

    fun refreshScreenGuard(activity: Activity) {
        applyScreenGuard(activity)
    }

    private fun applyScreenGuard(activity: Activity) {
        val block = DevicePrivacyPolicy.shouldApplySecureWindow(
            screenshotBlockingEnabled = settingsStore.state.value.screenshotBlockingEnabled,
            profileOrAppLocked = profileLockController.state.value.appLocked,
            activeTabIsPrivate = screenGuardOverrides[activity] == true,
        )
        if (block) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!block)
        }
    }

    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            aliveCount++
            applyScreenGuard(activity)
        }

        override fun onActivityStarted(activity: Activity) {
            startedCount++
            if (startedCount == 1) onForeground(activity)
        }

        override fun onActivityResumed(activity: Activity) {
            applyScreenGuard(activity)
        }

        override fun onActivityPaused(activity: Activity) {}

        override fun onActivityStopped(activity: Activity) {
            startedCount--
            if (startedCount <= 0) {
                startedCount = 0
                if (!activity.isChangingConfigurations) onBackground()
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

        override fun onActivityDestroyed(activity: Activity) {
            aliveCount--
            screenGuardOverrides.remove(activity)
            if (aliveCount <= 0) {
                aliveCount = 0
                if (activity.isFinishing) onExit()
            }
        }
    }

    private fun onForeground(activity: Activity) {
        if (!inBackground) return
        inBackground = false
        launches++
        val s = settingsStore.state.value
        if (launches == 1) {
            if (s.appLockEnabled) {
                profileLockController.lockApp()
            }
            consumeColdStartExitClearIfNeeded()
        } else {
            if (!clearRunning) {
                settingsStore.setExitClearPending(false, commit = false)
            }
            val shouldRelock = DevicePrivacyPolicy.shouldRelockAfterBackground(
                appLockEnabled = s.appLockEnabled,
                alreadyLocked = profileLockController.state.value.appLocked,
                backgroundAtMs = backgroundAtMs,
                nowMs = SystemClock.elapsedRealtime(),
                timeoutSeconds = s.appLockTimeoutSeconds,
            )
            if (shouldRelock) {
                profileLockController.lockApp()
            }
        }
        applyScreenGuard(activity)
    }

    private fun onBackground() {
        inBackground = true
        backgroundAtMs = SystemClock.elapsedRealtime()
        if (settingsStore.state.value.clearOnExitEnabled) {
            // Commit synchronously so a process kill from Recents still triggers clearing next launch.
            settingsStore.setExitClearPending(true, commit = true)
        }
    }

    private fun onExit() {
        if (!settingsStore.state.value.clearOnExitEnabled) return
        settingsStore.setExitClearPending(true, commit = true)
        runExitClear()
    }

    private fun runExitClear() {
        if (clearRunning) return
        val s = settingsStore.state.value
        if (!DevicePrivacyPolicy.shouldClearOnLaunch(s.clearOnExitEnabled, settingsStore.isExitClearPending())) {
            return
        }
        val engineOpts = LinkedHashSet<ClearDataOption>()
        if (s.clearOnExitCookies) {
            engineOpts.add(ClearDataOption.COOKIES)
            engineOpts.add(ClearDataOption.SITE_DATA)
        }
        if (s.clearOnExitCache) {
            engineOpts.add(ClearDataOption.CACHE)
        }
        if (engineOpts.isNotEmpty() && !isRuntimeReady()) {
            // Keep exit_clear_pending true until GeckoRuntime finishes starting.
            return
        }
        clearRunning = true
        val pendingTasks = AtomicInteger(1 + if (engineOpts.isNotEmpty()) 1 else 0)
        val finished: () -> Unit = {
            if (pendingTasks.decrementAndGet() == 0) {
                main.post {
                    settingsStore.setExitClearPending(false, commit = false)
                    clearRunning = false
                }
            }
        }
        BgExecutors.io.execute {
            runCatching {
                if (s.clearOnExitHistory) {
                    clearHistoryAndClosedAllProfiles()
                }
                if (s.clearOnExitCookies || s.clearOnExitCache) {
                    clearCachesAfterExit()
                }
            }
            finished()
        }
        if (engineOpts.isNotEmpty()) {
            clearEngineData(engineOpts, finished)
        }
    }

    private fun onClipChanged(app: Application) {
        clipboardTask?.let { main.removeCallbacks(it) }
        clipboardTask = null
        val delaySeconds = settingsStore.state.value.clipboardAutoClearSeconds
        val nowMs = SystemClock.elapsedRealtime()
        if (!DevicePrivacyPolicy.shouldScheduleClipboardClear(delaySeconds, startedCount, nowMs, ignoreClipUntilMs)) {
            return
        }
        val stamp = runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClipDescription?.timestamp
        }.getOrNull() ?: return
        clipboardStamp = stamp
        val task = Runnable { clearClipboardIfUnchanged(app) }
        clipboardTask = task
        main.postDelayed(task, delaySeconds * 1000L)
    }

    private fun clearClipboardIfUnchanged(app: Application) {
        clipboardTask = null
        runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val currentStamp = cm.primaryClipDescription?.timestamp
            if (DevicePrivacyPolicy.shouldClearClipboard(clipboardStamp, currentStamp)) {
                ignoreClipUntilMs = SystemClock.elapsedRealtime() + 2_000L
                cm.clearPrimaryClip()
            }
        }
    }
}
