// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadForegroundService / DownloadTransferJobService

package com.etched.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.etched.browser.browser.download.DownloadHub
import com.etched.browser.browser.download.DownloadServiceController

/**
 * dataSync foreground service while transfers run. API 35 onTimeout pauses affected
 * transfers, flushes checkpoints (manager already checkpoints ~1/sec) and stopSelf.
 */
class DownloadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.isSuccess
        val shouldStop = synchronized(lock) {
            instance = this
            inForeground = started
            startRequested = false
            val active = runCatching { DownloadHub.manager?.activeCount() }.getOrNull() ?: 0
            !started || stopRequested || active == 0
        }
        if (shouldStop) {
            stopForegroundAndSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        // API 35 system timeout for dataSync FGS: pause, checkpoint, stop.
        DownloadHub.manager?.pauseAllForTimeout()
        stopForegroundAndSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    override fun onDestroy() {
        synchronized(lock) {
            if (instance === this) {
                instance = null
                inForeground = false
                startRequested = false
                stopRequested = false
            }
        }
        super.onDestroy()
    }

    private fun refreshNotification() {
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun stopForegroundAndSelf() {
        synchronized(lock) {
            inForeground = false
            startRequested = false
            stopRequested = false
            if (instance === this) instance = null
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Download progress"
                    setShowBadge(false)
                }
            )
        }
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val active = runCatching { DownloadHub.manager?.activeCount() }.getOrNull() ?: 0
        val summaryText = when (active) {
            1 -> "1 download in progress"
            else -> if (active > 1) "$active downloads in progress" else "Downloads in progress"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading")
            .setContentText(summaryText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setGroup("etched_downloads_group")
            .setGroupSummary(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "etched_downloads_service"
        const val NOTIFICATION_ID = 9100
        const val EXTRA_OPEN_DOWNLOADS = "etched_open_downloads"

        private val lock = Any()
        private val mainHandler = Handler(Looper.getMainLooper())
        private var startRequested = false
        private var inForeground = false
        private var stopRequested = false
        private var instance: DownloadForegroundService? = null

        fun start(context: Context) {
            val running: DownloadForegroundService?
            synchronized(lock) {
                stopRequested = false
                if (inForeground) {
                    running = instance
                } else {
                    if (startRequested) return
                    startRequested = true
                    running = null
                }
            }
            if (running != null) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    running.refreshNotification()
                } else {
                    mainHandler.post { running.refreshNotification() }
                }
                return
            }
            val started = runCatching {
                context.startForegroundService(Intent(context, DownloadForegroundService::class.java))
            }.isSuccess
            if (!started) {
                synchronized(lock) { startRequested = false }
            }
        }

        fun stop(context: Context) {
            val running: DownloadForegroundService?
            synchronized(lock) {
                if (!startRequested && !inForeground) return
                stopRequested = true
                running = if (inForeground) instance else null
            }
            // If startForegroundService is still in-flight before onStartCommand, defer stop until
            // onStartCommand calls startForeground() so Android never throws ForegroundServiceDidNotStartInTimeException.
            if (running != null) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    running.stopForegroundAndSelf()
                } else {
                    mainHandler.post { running.stopForegroundAndSelf() }
                }
            }
        }
    }
}

/** User-initiated data-transfer job (API 34+): preferred long-running path for segmented downloads. */
class DownloadTransferJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val manager = DownloadHub.manager
        manager?.ensureInitialized()
        manager?.resumeWaiting()
        // Transfers continue on the manager's own scope; nothing blocks the binder here.
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

/** Starts/stops the foreground service and schedules the user-initiated job for long segmented transfers. */
class DownloadServiceControllerImpl(context: Context) : DownloadServiceController {
    private val appContext = context.applicationContext

    override fun update(activeCount: Int, hasSegmented: Boolean) {
        if (activeCount > 0) {
            DownloadForegroundService.start(appContext)
            if (hasSegmented && Build.VERSION.SDK_INT >= 34) scheduleJob()
        } else {
            DownloadForegroundService.stop(appContext)
            cancelJob()
        }
    }

    private fun scheduleJob() {
        val scheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
        val info = JobInfo.Builder(JOB_ID, ComponentName(appContext, DownloadTransferJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(false)
            .build()
        runCatching { scheduler.schedule(info) }
    }

    private fun cancelJob() {
        val scheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
        runCatching { scheduler.cancel(JOB_ID) }
    }

    companion object {
        const val JOB_ID = 9101
    }
}
