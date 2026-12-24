// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (GPL-3.0-or-later): https://github.com/shreyagarwal72/petal

package com.etched.browser.browser

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import com.etched.browser.engineapi.WebAppRecord
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Helper for creating adaptive web-app icons and pinning/updating/disabling home-screen shortcuts
 * using platform `ShortcutManager` (zero new dependencies). Launch intents carry ONLY
 * `EXTRA_WEB_APP_ID` routed through `MainActivity` so `WebAppActivity` stays unexported.
 */
object WebAppShortcuts {
    const val EXTRA_WEB_APP_ID = "web_app_id"
    const val ACTION_LAUNCH_WEB_APP = "LAUNCH_WEB_APP"
    private const val DEFAULT_ADAPTIVE_SIZE_PX = 192
    private const val MAX_ADAPTIVE_SIZE_PX = 512
    // Android adaptive icon spec: 108dp canvas with 66dp inner safe zone.
    private const val SAFE_ZONE_FRACTION = 66f / 108f

    /** Returns the device launcher's real adaptive canvas size in pixels (clamped 192..512). */
    fun launcherCanvasSizePx(context: Context): Int {
        val am = context.getSystemService(ActivityManager::class.java)
        val large = am?.launcherLargeIconSize ?: 0
        val adaptive108 = (108f * context.resources.displayMetrics.density).roundToInt()
        return maxOf(large, adaptive108).coerceIn(DEFAULT_ADAPTIVE_SIZE_PX, MAX_ADAPTIVE_SIZE_PX)
    }

    /**
     * Renders an adaptive bitmap at [canvasSizePx]:
     * - Maskable icons fill the entire canvas edge-to-edge (center-crop, preserving aspect ratio).
     * - Non-maskable icons >= [WebAppIconFetcher.MIN_USABLE_ICON_PX] are centered inside the 66dp
     *   safe zone (preserving aspect ratio, never upscaled) on a suitable background color.
     * - Missing or tiny (< 96 px) icons render a crisp letter tile instead of upscaling blurry pixels.
     */
    fun createAdaptiveIcon(
        raw: Bitmap?,
        label: String,
        backgroundColorArgb: Int?,
        isMaskable: Boolean,
        canvasSizePx: Int = DEFAULT_ADAPTIVE_SIZE_PX,
    ): Bitmap {
        val size = canvasSizePx.coerceIn(DEFAULT_ADAPTIVE_SIZE_PX, MAX_ADAPTIVE_SIZE_PX)
        val usableRaw = raw?.takeIf {
            !it.isRecycled && maxOf(it.width, it.height) >= WebAppIconFetcher.MIN_USABLE_ICON_PX
        }
        val bg = when {
            backgroundColorArgb != null -> ensureOpaque(backgroundColorArgb)
            usableRaw != null -> pickSuitableBackground(usableRaw, isMaskable)
            else -> letterTileColor(label)
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)
        if (usableRaw != null) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (isMaskable) {
                val srcRect = centerCropRect(usableRaw.width, usableRaw.height, size, size)
                canvas.drawBitmap(usableRaw, srcRect, RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
            } else {
                val safeBox = size * SAFE_ZONE_FRACTION
                // Preserve aspect ratio and never upscale beyond the source icon's native dimensions.
                val scale = min(
                    1f,
                    min(safeBox / usableRaw.width.toFloat(), safeBox / usableRaw.height.toFloat()),
                )
                val dw = usableRaw.width * scale
                val dh = usableRaw.height * scale
                val left = (size - dw) / 2f
                val top = (size - dh) / 2f
                canvas.drawBitmap(usableRaw, null, RectF(left, top, left + dw, top + dh), paint)
            }
        } else {
            val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            val lum = luminance(bg)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (lum > 0.55) Color.rgb(24, 28, 36) else Color.WHITE
                textSize = size * 0.40f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val cy = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, size / 2f, cy, textPaint)
        }
        return out
    }

    /** Center-crop source rect matching target aspect ratio without stretching. */
    private fun centerCropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val dstRatio = dstW.toFloat() / dstH.toFloat()
        return if (srcRatio > dstRatio) {
            val cropW = (srcH * dstRatio).roundToInt().coerceAtMost(srcW)
            val x = (srcW - cropW) / 2
            Rect(x, 0, x + cropW, srcH)
        } else {
            val cropH = (srcW / dstRatio).roundToInt().coerceAtMost(srcH)
            val y = (srcH - cropH) / 2
            Rect(0, y, srcW, y + cropH)
        }
    }

    /**
     * Picks a clean background for a non-maskable icon by sampling corners first (seamless
     * full-bleed when opaque), falling back to a contrasting light/dark surface for transparent logos.
     */
    private fun pickSuitableBackground(bmp: Bitmap, isMaskable: Boolean): Int {
        if (isMaskable) return Color.WHITE
        val w = bmp.width
        val h = bmp.height
        val samplePts = listOf(
            0 to 0,
            (w - 1) to 0,
            0 to (h - 1),
            (w - 1) to (h - 1),
        )
        var opaqueCount = 0
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for ((x, y) in samplePts) {
            val px = bmp.getPixel(x, y)
            if (Color.alpha(px) >= 230) {
                opaqueCount++
                rSum += Color.red(px)
                gSum += Color.green(px)
                bSum += Color.blue(px)
            }
        }
        if (opaqueCount == samplePts.size) {
            return Color.rgb(rSum / opaqueCount, gSum / opaqueCount, bSum / opaqueCount)
        }
        // Transparent corners: sample visible interior pixels to pick a contrasting backdrop.
        var fgLumSum = 0.0
        var fgCount = 0
        val stepX = maxOf(1, w / 8)
        val stepY = maxOf(1, h / 8)
        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) >= 128) {
                    fgLumSum += luminance(px)
                    fgCount++
                }
            }
        }
        val avgFgLum = if (fgCount > 0) fgLumSum / fgCount else 0.5
        return if (avgFgLum > 0.65) Color.rgb(30, 36, 48) else Color.WHITE
    }

    private fun letterTileColor(label: String): Int {
        val palette = intArrayOf(
            Color.rgb(42, 74, 128),
            Color.rgb(38, 102, 92),
            Color.rgb(112, 62, 126),
            Color.rgb(138, 72, 54),
            Color.rgb(48, 86, 108),
            Color.rgb(86, 82, 134),
        )
        val idx = (label.trim().lowercase().hashCode() and 0x7FFFFFFF) % palette.size
        return palette[idx]
    }

    private fun ensureOpaque(color: Int): Int = Color.rgb(Color.red(color), Color.green(color), Color.blue(color))

    private fun luminance(color: Int): Double =
        (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0

    private fun buildWebAppShortcutInfo(
        context: Context,
        app: WebAppRecord,
        iconBitmap: Bitmap,
        trampolineActivityClass: Class<out Activity>,
    ): ShortcutInfo {
        val launchIntent = Intent(context, trampolineActivityClass).apply {
            action = "${context.packageName}.$ACTION_LAUNCH_WEB_APP"
            putExtra(EXTRA_WEB_APP_ID, app.id)
            data = Uri.parse("etched-webapp://launch/${app.id}")
        }
        return ShortcutInfo.Builder(context, app.id)
            .setShortLabel(app.shortName.ifBlank { app.name }.take(24))
            .setLongLabel(app.name.take(64))
            .setIcon(Icon.createWithAdaptiveBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()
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
        val info = buildWebAppShortcutInfo(context, app, iconBitmap, trampolineActivityClass)
        return runCatching { sm.requestPinShortcut(info, null) }.getOrDefault(false)
    }

    /** Updates an already-pinned web-app shortcut icon/label in place. */
    fun updateWebAppShortcut(
        context: Context,
        app: WebAppRecord,
        iconBitmap: Bitmap,
        trampolineActivityClass: Class<out Activity>,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        val info = buildWebAppShortcutInfo(context, app, iconBitmap, trampolineActivityClass)
        return runCatching { sm.updateShortcuts(listOf(info)) }.getOrDefault(false)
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

    enum class ShortcutOutcome {
        UPDATED,
        PIN_REQUESTED,
        FAILED,
    }

    /** Returns true when a shortcut with [id] is already pinned on the launcher (API 26+). */
    fun isShortcutPinned(context: Context, id: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        return runCatching { sm.pinnedShortcuts.any { it.id == id } }.getOrDefault(false)
    }

    /**
     * Updates an existing pinned shortcut in place when already pinned (no duplicate prompt),
     * otherwise requests pinning it via [ShortcutManager.requestPinShortcut].
     */
    fun pinOrUpdateWebAppShortcut(
        context: Context,
        app: WebAppRecord,
        iconBitmap: Bitmap,
        trampolineActivityClass: Class<out Activity>,
    ): ShortcutOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return ShortcutOutcome.FAILED
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return ShortcutOutcome.FAILED
        val info = buildWebAppShortcutInfo(context, app, iconBitmap, trampolineActivityClass)
        if (runCatching { sm.pinnedShortcuts.any { it.id == app.id } }.getOrDefault(false)) {
            return if (runCatching { sm.updateShortcuts(listOf(info)) }.getOrDefault(false)) {
                ShortcutOutcome.UPDATED
            } else {
                ShortcutOutcome.FAILED
            }
        }
        if (!sm.isRequestPinShortcutSupported) return ShortcutOutcome.FAILED
        return if (runCatching { sm.requestPinShortcut(info, null) }.getOrDefault(false)) {
            ShortcutOutcome.PIN_REQUESTED
        } else {
            ShortcutOutcome.FAILED
        }
    }

    /**
     * Pins or updates a regular "Add to Home screen" browser-tab shortcut using its deterministic
     * id and `ACTION_VIEW` intent so re-adding the same URL updates in place instead of duplicating.
     */
    fun pinOrUpdateBrowserShortcut(
        context: Context,
        title: String,
        url: String,
        iconBitmap: Bitmap,
        mainActivityClass: Class<out Activity>,
    ): ShortcutOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return ShortcutOutcome.FAILED
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return ShortcutOutcome.FAILED
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https") return ShortcutOutcome.FAILED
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
        if (runCatching { sm.pinnedShortcuts.any { it.id == id } }.getOrDefault(false)) {
            return if (runCatching { sm.updateShortcuts(listOf(info)) }.getOrDefault(false)) {
                ShortcutOutcome.UPDATED
            } else {
                ShortcutOutcome.FAILED
            }
        }
        if (!sm.isRequestPinShortcutSupported) return ShortcutOutcome.FAILED
        return if (runCatching { sm.requestPinShortcut(info, null) }.getOrDefault(false)) {
            ShortcutOutcome.PIN_REQUESTED
        } else {
            ShortcutOutcome.FAILED
        }
    }

    /** Disables pinned shortcuts for uninstalled apps or deleted profiles. */
    fun disableWebAppShortcuts(context: Context, appIds: List<String>) {
        if (appIds.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        runCatching { sm.disableShortcuts(appIds, "App removed") }
    }
}
