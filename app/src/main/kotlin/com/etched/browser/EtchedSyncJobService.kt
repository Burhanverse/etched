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
import com.etched.browser.browser.sync.EtchedSyncManager
import com.etched.browser.browser.sync.SyncTriggerPolicy

class EtchedSyncJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val manager = activeManager ?: return false
        manager.syncFromJob { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        @Volatile
        var activeManager: EtchedSyncManager? = null

        fun updateSchedule(context: Context, enabled: Boolean, requiresNetwork: Boolean = false) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
            if (!enabled) {
                runCatching { scheduler.cancel(SyncTriggerPolicy.JOB_ID) }
                return
            }
            val builder = JobInfo.Builder(
                SyncTriggerPolicy.JOB_ID,
                ComponentName(app, EtchedSyncJobService::class.java),
            )
                .setPeriodic(SyncTriggerPolicy.PERIODIC_INTERVAL_MS)
                .setRequiresBatteryNotLow(true)
            if (requiresNetwork) {
                builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            }
            runCatching { scheduler.schedule(builder.build()) }
        }
    }
}
