// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

class UpdateNotifications(
    private val context: Context,
    private val iconResId: Int,
    private val launchIntentFactory: () -> Intent,
) {
    private val manager: NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannel() {
        val nm = manager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Updates", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "In-app browser update progress and ready notifications"
                    setShowBadge(false)
                },
            )
        }
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun showProgress(versionName: String, downloadedBytes: Long, totalBytes: Long) {
        if (!canPostNotifications()) return
        val nm = manager ?: return
        ensureChannel()
        val percent = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(iconResId)
            .setContentTitle("Downloading Etched $versionName")
            .setContentText("$percent%")
            .setProgress(100, percent, totalBytes <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    @Suppress("DEPRECATION")
    fun showReadyToInstall(versionName: String) {
        if (!canPostNotifications()) return
        val nm = manager ?: return
        ensureChannel()
        val openPending = openAppPendingIntent()
        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(iconResId)
            .setContentTitle("Etched $versionName ready to install")
            .setContentText("Tap to install the update")
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(Notification.Action.Builder(null, "Install", openPending).build())
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    fun cancel() {
        runCatching { manager?.cancel(NOTIFICATION_ID) }
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = launchIntentFactory().apply {
            action = actionOpenUpdate(context.packageName)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "etched_updates"
        const val NOTIFICATION_ID = 4201
        fun actionOpenUpdate(packageName: String): String = "$packageName.updater.OPEN_UPDATE"
    }
}
