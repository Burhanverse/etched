// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (GPL-3.0-or-later): https://github.com/shreyagarwal72/petal

package com.etched.browser.browser

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import com.etched.browser.engineapi.WebAppRecord

/**
 * Helper for creating adaptive web-app icons and pinning/disabling home-screen shortcuts using
 * platform `ShortcutManager` (zero new dependencies). Launch intents carry ONLY `EXTRA_WEB_APP_ID`
 * routed through `MainActivity` so `WebAppActivity` stays unexported.
 */
object WebAppShortcuts {
    const val EXTRA_WEB_APP_ID = "web_app_id"
    const val ACTION_LAUNCH_WEB_APP = "LAUNCH_WEB_APP"
    private const val ADAPTIVE_SIZE_PX = 192

    /** Renders a 192×192 adaptive-safe bitmap (full-bleed if maskable, padded otherwise). */
    fun createAdaptiveIcon(
        raw: Bitmap?,
        label: String,
        backgroundColorArgb: Int?,
        isMaskable: Boolean,
    ): Bitmap {
        val bg = backgroundColorArgb ?: Color.rgb(32, 42, 64)
        val out = Bitmap.createBitmap(ADAPTIVE_SIZE_PX, ADAPTIVE_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)
        if (raw != null && !raw.isRecycled) {
            val pad = if (isMaskable) 0f else ADAPTIVE_SIZE_PX * 0.20f
            val dst = RectF(pad, pad, ADAPTIVE_SIZE_PX - pad, ADAPTIVE_SIZE_PX - pad)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(raw, null, dst, paint)
        } else {
            val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            val lum = (0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)) / 255.0
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (lum > 0.55) Color.rgb(24, 28, 36) else Color.WHITE
                textSize = ADAPTIVE_SIZE_PX * 0.40f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val cy = ADAPTIVE_SIZE_PX / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, ADAPTIVE_SIZE_PX / 2f, cy, textPaint)
        }
        return out
    }

    /** Pins a standalone web-app shortcut that routes through [trampolineActivityClass] by stored [app.id]. */
    fun pinWebAppShortcut(
        context: Context,
        app: WebAppRecord,
        iconBitmap: Bitmap,
        trampolineActivityClass: Class<out Activity>,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val launchIntent = Intent(context, trampolineActivityClass).apply {
            action = "${context.packageName}.$ACTION_LAUNCH_WEB_APP"
            putExtra(EXTRA_WEB_APP_ID, app.id)
            data = Uri.parse("etched-webapp://launch/${app.id}")
        }
        val info = ShortcutInfo.Builder(context, app.id)
            .setShortLabel(app.shortName.ifBlank { app.name }.take(24))
            .setLongLabel(app.name.take(64))
            .setIcon(Icon.createWithAdaptiveBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()
        return runCatching { sm.requestPinShortcut(info, null) }.getOrDefault(false)
    }

    /** Pins a regular "Add to Home screen" shortcut that opens [url] in the browser. */
    fun pinBrowserShortcut(
        context: Context,
        title: String,
        url: String,
        iconBitmap: Bitmap,
        mainActivityClass: Class<out Activity>,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https") return false
        val id = "sc_" + WebAppManifestValidator.appIdFor("browser", url)
        val launchIntent = Intent(context, mainActivityClass).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
        }
        val info = ShortcutInfo.Builder(context, id)
            .setShortLabel(title.trim().ifBlank { "Shortcut" }.take(24))
            .setLongLabel(title.trim().ifBlank { url }.take(64))
            .setIcon(Icon.createWithAdaptiveBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()
        return runCatching { sm.requestPinShortcut(info, null) }.getOrDefault(false)
    }

    /** Disables pinned shortcuts for uninstalled apps or deleted profiles. */
    fun disableWebAppShortcuts(context: Context, appIds: List<String>) {
        if (appIds.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        runCatching { sm.disableShortcuts(appIds, "App removed") }
    }
}
