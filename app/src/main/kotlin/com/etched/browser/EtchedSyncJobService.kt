// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.sync.EtchedSyncManager
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncTriggerPolicy
import com.etched.browser.syncmozilla.ZenSyncManager
import com.etched.browser.syncmozilla.ZenSyncRetryPolicy
import java.util.concurrent.ConcurrentHashMap

class EtchedSyncJobService : JobService() {

    private val activeCancelCallbacks = ConcurrentHashMap<Int, () -> Unit>()

    override fun onStartJob(params: JobParameters): Boolean {
        val jobId = params.jobId
        BgExecutors.io.execute {
            if (jobId == ZenSyncRetryPolicy.JOB_ID_ZEN_SYNC) {
                val zen = activeZenManager
                    ?: (applicationContext as? EtchedApp)?.container?.let { container ->
                        if (container.isZenSyncConfigured) container.zenSyncManager else null
                    }
                if (zen == null) {
                    jobFinished(params, false)
                    return@execute
                }
                activeCancelCallbacks[jobId] = { zen.cancelJobSync() }
                zen.syncFromJob {
                    activeCancelCallbacks.remove(jobId)
                    jobFinished(params, false)
                }
                return@execute
            }
            val manager = activeManager
                ?: (applicationContext as? EtchedApp)?.container?.syncManager
            if (manager == null) {
                jobFinished(params, false)
                return@execute
            }
            val kind = when (jobId) {
                SyncTriggerPolicy.JOB_ID_FOLDER -> SyncBackendKind.FOLDER
                SyncTriggerPolicy.JOB_ID_WEBDAV -> SyncBackendKind.WEBDAV
                else -> null
            }
            activeCancelCallbacks[jobId] = { manager.cancelJobSync() }
            manager.runScheduledBackupFromJob(kind) {
                activeCancelCallbacks.remove(jobId)
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeCancelCallbacks.remove(params.jobId)?.invoke()
        return true
    }

    companion object {
        @Volatile
        var activeManager: EtchedSyncManager? = null

        @Volatile
        var activeZenManager: ZenSyncManager? = null

        fun updateSchedule(context: Context, folderEnabled: Boolean, webDavEnabled: Boolean, intervalMs: Long = SyncTriggerPolicy.PERIODIC_INTERVAL_MS) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
            scheduleOne(app, scheduler, SyncTriggerPolicy.JOB_ID_FOLDER, folderEnabled, requiresNetwork = false, intervalMs = intervalMs)
            scheduleOne(app, scheduler, SyncTriggerPolicy.JOB_ID_WEBDAV, webDavEnabled, requiresNetwork = true, intervalMs = intervalMs)
        }

        fun updateZenSchedule(context: Context, enabled: Boolean) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
            scheduleOne(app, scheduler, ZenSyncRetryPolicy.JOB_ID_ZEN_SYNC, enabled, requiresNetwork = true)
        }

        private fun scheduleOne(
            app: Context,
            scheduler: JobScheduler,
            jobId: Int,
            enabled: Boolean,
            requiresNetwork: Boolean,
            intervalMs: Long = SyncTriggerPolicy.PERIODIC_INTERVAL_MS,
        ) {
            if (!enabled || intervalMs <= 0L) {
                runCatching { scheduler.cancel(jobId) }
                return
            }
            val builder = JobInfo.Builder(
                jobId,
                ComponentName(app, EtchedSyncJobService::class.java),
            )
                .setPeriodic(intervalMs)
                .setRequiresBatteryNotLow(true)
            if (requiresNetwork) {
                builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            }
            runCatching { scheduler.schedule(builder.build()) }
        }
    }
}
