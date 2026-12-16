// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadNotificationHelper

package com.etched.browser.browser.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus

/** Pause/Resume/Cancel actions posted by [AndroidDownloadNotifications]. */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = DownloadHub.manager ?: return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        when (intent.action) {
            ACTION_PAUSE -> manager.pause(id)
            ACTION_RESUME -> manager.resume(id)
            ACTION_CANCEL -> manager.cancel(id)
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.etched.browser.download.PAUSE"
        const val ACTION_RESUME = "com.etched.browser.download.RESUME"
        const val ACTION_CANCEL = "com.etched.browser.download.CANCEL"
        const val EXTRA_ID = "etched_download_id"
    }
}

/**
 * Framework-notification renderer (no AndroidX dependency in :browser).
 * Rate limiting/coalescing lives in [DownloadNotificationQueue] (manager side);
 * this sink only renders the latest snapshot handed to it.
 * Private items: VISIBILITY_SECRET + generic "Downloading file" text.
 */
class AndroidDownloadNotifications(context: Context) : DownloadNotificationSink {
    private val appContext = context.applicationContext
    private val notificationManager: NotificationManager? =
        appContext.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        val nm = notificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Download progress and completion"
                    setShowBadge(false)
                }
            )
        }
    }

    override fun onItem(item: DownloadItem) {
        val nm = notificationManager ?: return
        ensureChannels()
        val notification = build(item)
        runCatching { nm.notify(TAG, notificationId(item.id), notification) }
    }

    override fun remove(id: String) {
        runCatching { notificationManager?.cancel(TAG, notificationId(id)) }
    }

    /** Removes stale ongoing notifications left by a previous process (called on lazy init). */
    override fun clearStale() {
        val nm = notificationManager ?: return
        runCatching {
            nm.activeNotifications
                .filter { it.tag == TAG }
                .forEach { nm.cancel(it.tag, it.id) }
        }
    }

    private fun build(item: DownloadItem): Notification {
        val privateMasked = item.isPrivate
        val title = DownloadPrivacyPolicy.notificationTitle(item)
        val builder = Notification.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY)
            .setAutoCancel(item.status == DownloadStatus.COMPLETE)
            .setOngoing(item.status in DownloadStatus.RUNNING_OR_QUEUED)
        if (privateMasked) {
            builder.setVisibility(Notification.VISIBILITY_SECRET)
            builder.setContentText(title)
        } else {
            builder.setVisibility(Notification.VISIBILITY_PUBLIC)
            when (item.status) {
                DownloadStatus.COMPLETE -> builder.setContentText("Download complete")
                DownloadStatus.FAILED -> builder.setContentText(item.failure?.message ?: "Download failed")
                DownloadStatus.CANCELLED -> builder.setContentText("Download cancelled")
                DownloadStatus.PAUSED -> builder.setContentText(
                    when (item.waitReason) {
                        com.etched.browser.engineapi.DownloadWaitReason.OFFLINE -> "Waiting for network"
                        com.etched.browser.engineapi.DownloadWaitReason.UNMETERED_ONLY -> "Waiting for Wi-Fi"
                        else -> "Paused"
                    },
                )
                DownloadStatus.RETRYING -> builder.setContentText("Retrying…")
                else -> item.host.takeIf { it.isNotBlank() }?.let { builder.setContentText(it) }
            }
        }
        val percent = item.progressPercent
        if (item.status in DownloadStatus.TRANSFER_PHASE || item.status == DownloadStatus.FINALIZING) {
            val pct = if (item.status == DownloadStatus.FINALIZING) item.finalizingProgress else percent
            if (pct >= 0) builder.setProgress(100, pct, false) else builder.setProgress(0, 0, true)
        }
        builder.setContentIntent(contentIntent(item))
        if (item.status in DownloadStatus.NOT_FINISHED) {
            builder.addAction(actionIntent(item, DownloadActionReceiver.ACTION_PAUSE, "Pause", 1))
            builder.addAction(actionIntent(item, DownloadActionReceiver.ACTION_RESUME, "Resume", 2))
            builder.addAction(actionIntent(item, DownloadActionReceiver.ACTION_CANCEL, "Cancel", 3))
        }
        return builder.build()
    }

    private fun contentIntent(item: DownloadItem): PendingIntent {
        // Completion taps open the saved file; everything else opens the Downloads page in Etched.
        if (item.status == DownloadStatus.COMPLETE && !item.contentUri.isNullOrBlank()) {
            val uri = Uri.parse(item.contentUri)
            val mime = item.mimeType ?: "*/*"
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                appContext, notificationId(item.id), view,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val open = Intent(appContext, resolveMainActivityClass())
            .apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
            }
        return PendingIntent.getActivity(
            appContext, notificationId(item.id), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun resolveMainActivityClass(): Class<*> =
        runCatching { Class.forName("com.etched.browser.MainActivity") }
            .getOrDefault(android.app.Activity::class.java)

    private fun actionIntent(item: DownloadItem, action: String, label: String, code: Int): Notification.Action {
        val intent = Intent(action).apply {
            setClass(appContext, DownloadActionReceiver::class.java)
            putExtra(DownloadActionReceiver.EXTRA_ID, item.id)
        }
        val pending = PendingIntent.getBroadcast(
            appContext, notificationId(item.id) * 10 + code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(null, label, pending).build()
    }

    companion object {
        const val CHANNEL_ID = "etched_downloads"
        const val GROUP_KEY = "etched_downloads_group"
        const val TAG = "etched-download"
        const val EXTRA_OPEN_DOWNLOADS = "etched_open_downloads"

        fun notificationId(id: String): Int = (id.hashCode() and 0x7fffffff).let {
            if (it == 0) 1 else it
        }
    }
}
