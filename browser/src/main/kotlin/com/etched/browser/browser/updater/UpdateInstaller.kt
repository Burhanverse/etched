// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File

object UpdateInstaller {
    @Volatile
    private var activeCallback: ((success: Boolean, message: String?) -> Unit)? = null

    fun canRequestPackageInstalls(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    fun installApk(
        context: Context,
        apkFile: File,
        onResult: (success: Boolean, message: String?) -> Unit,
    ) {
        if (!apkFile.isFile) {
            onResult(false, "Update APK missing.")
            return
        }
        activeCallback = onResult
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        var session: PackageInstaller.Session? = null
        try {
            val sessionId = installer.createSession(params)
            session = installer.openSession(sessionId)
            session.openWrite("etched-update.apk", 0L, apkFile.length()).use { out ->
                apkFile.inputStream().use { input ->
                    input.copyTo(out)
                }
                session.fsync(out)
            }
            val intent = Intent(context, UpdateInstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val sender = PendingIntent.getBroadcast(context, sessionId, intent, flags).intentSender
            session.commit(sender)
        } catch (t: Throwable) {
            runCatching { session?.abandon() }
            activeCallback = null
            onResult(false, t.message ?: "Could not start package installer.")
        } finally {
            runCatching { session?.close() }
        }
    }

    fun clearCallback() {
        activeCallback = null
    }

    internal fun notifyInstallResult(success: Boolean, message: String?) {
        val cb = activeCallback
        activeCallback = null
        cb?.invoke(success, message)
    }
}
