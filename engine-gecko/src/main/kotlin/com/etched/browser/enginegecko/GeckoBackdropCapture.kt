// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.graphics.Bitmap
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.ViewGroup
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import com.etched.browser.engineapi.BackdropCapture
import com.etched.browser.engineapi.BackdropRegion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoView
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Live region capture from the GeckoView SurfaceView for glass backdrops.
 * Primary path: PixelCopy of just the requested rect into a small bitmap
 * (async, no full-frame readback). Fallback: GeckoView.capturePixels cropped
 * and scaled. Secure/DRM surfaces yield null (tint-only glass upstream).
 * This is the only production caller of PixelCopy/capturePixels for backdrop
 * purposes; everything else consumes [BackdropCapture] via BackdropSource.
 */
class GeckoBackdropCapture(
    private val viewProvider: () -> GeckoView?,
) : BackdropCapture {

    private val mainHandler = Handler(Looper.getMainLooper())

    override suspend fun captureRegion(region: BackdropRegion, maxDimensionPx: Int): ByteArray? {
        val bmp = captureRegionBitmap(region, maxDimensionPx) ?: return null
        return encode(bmp)
    }

    /**
     * Direct-bitmap capture for the shared backdrop pipeline: transfers bitmap
     * ownership to the caller with no PNG encode/decode round-trip (the old
     * path cost a full compress + decode + byte-array copy per capture, which
     * delayed the published frame during scroll/video). Null means secure/DRM
     * or unavailable (tint-only glass upstream). Caller must recycle.
     */
    suspend fun captureRegionBitmap(region: BackdropRegion, maxDimensionPx: Int): Bitmap? {
        val view = withContext(Dispatchers.Main.immediate) { viewProvider() } ?: return null
        if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return null
        val location = IntArray(2)
        withContext(Dispatchers.Main.immediate) { view.getLocationOnScreen(location) }
        val local = Rect(
            region.left - location[0],
            region.top - location[1],
            region.right - location[0],
            region.bottom - location[1],
        )
        val clipped = Rect(local).apply {
            intersect(Rect(0, 0, view.width, view.height))
        }
        if (clipped.width() <= 0 || clipped.height() <= 0) return null
        val destSize = scaledSize(clipped.width(), clipped.height(), maxDimensionPx)
        val viaPixelCopy = try {
            pixelCopy(view, clipped, destSize.first, destSize.second)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (viaPixelCopy != null) {
            if (isAllBlack(viaPixelCopy)) {
                viaPixelCopy.recycle()
                return null
            }
            return viaPixelCopy
        }
        return capturePixelsFallback(view, clipped, maxDimensionPx)
    }

    suspend fun sampleTopStripArgb(topOffsetPx: Int = 0): Int? {
        val view = withContext(Dispatchers.Main.immediate) { viewProvider() } ?: return null
        if (!view.isAttachedToWindow || view.width < 32 || view.height < 32) return null
        val yStart = topOffsetPx.coerceIn(0, (view.height - 16).coerceAtLeast(0))
        val stripHeight = (view.height * 0.035f).toInt().coerceIn(8, 28)
        val yEnd = (yStart + stripHeight).coerceAtMost(view.height)
        if (yEnd <= yStart) return null
        val rect = Rect(0, yStart, view.width, yEnd)
        val bmp = try {
            pixelCopy(view, rect, 48, 12)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: try {
            captureStripFallback(view, rect)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: return null
        return try {
            val w = bmp.width
            val h = bmp.height
            if (w < 8 || h < 4) return null
            val fx = floatArrayOf(0.08f, 0.25f, 0.42f, 0.50f, 0.58f, 0.75f, 0.92f)
            val fy = floatArrayOf(0.20f, 0.50f, 0.80f)
            val samples = ArrayList<Int>(fx.size * fy.size)
            for (rfy in fy) {
                val py = (h * rfy).toInt().coerceIn(0, h - 1)
                for (rfx in fx) {
                    val px = (w * rfx).toInt().coerceIn(0, w - 1)
                    samples += bmp.getPixel(px, py)
                }
            }
            com.etched.browser.engineapi.StatusBarColorRules.medianSample(samples)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private suspend fun captureStripFallback(view: GeckoView, rect: Rect): Bitmap? {
        val full = suspendCancellableCoroutine<Bitmap?> { cont ->
            runCatching {
                view.capturePixels().accept(
                    { bmp ->
                        if (cont.isActive) cont.resume(bmp)
                        else if (bmp != null && !bmp.isRecycled) bmp.recycle()
                    },
                    { if (cont.isActive) cont.resume(null) },
                )
            }.onFailure { if (cont.isActive) cont.resume(null) }
        } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val bounds = clampCropBounds(
                    fullW = full.width,
                    fullH = full.height,
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                ) ?: return@withContext null
                val crop = Bitmap.createBitmap(full, bounds[0], bounds[1], bounds[2], bounds[3])
                Bitmap.createScaledBitmap(crop, 48, 12, true).also {
                    if (it !== crop) crop.recycle()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            } finally {
                if (!full.isRecycled) full.recycle()
            }
        }
    }

    private fun findSurfaceView(root: android.view.View): SurfaceView? {
        if (root is SurfaceView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findSurfaceView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private suspend fun pixelCopy(
        view: GeckoView,
        rect: Rect,
        destW: Int,
        destH: Int,
    ): Bitmap? {
        val surfaceView = findSurfaceView(view) ?: return null
        val surface = runCatching { surfaceView.holder.surface }
            .getOrNull()?.takeIf { it.isValid } ?: return null
        val dest = Bitmap.createBitmap(destW, destH, Bitmap.Config.ARGB_8888)
        val result = suspendCancellableCoroutine<Bitmap?> { cont ->
            val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
            cont.invokeOnCancellation {
                cancelled.set(true)
            }
            runCatching {
                PixelCopy.request(
                    surface,
                    rect,
                    dest,
                    { copyResult ->
                        if (cancelled.get()) {
                            if (!dest.isRecycled) dest.recycle()
                            return@request
                        }
                        if (copyResult == PixelCopy.SUCCESS) {
                            if (cont.isActive) cont.resume(dest)
                            else if (!dest.isRecycled) dest.recycle()
                        } else {
                            if (!dest.isRecycled) dest.recycle()
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                    mainHandler,
                )
            }.onFailure {
                if (!dest.isRecycled) dest.recycle()
                if (cont.isActive) cont.resume(null)
            }
        }
        return result
    }

    private suspend fun capturePixelsFallback(
        view: GeckoView,
        rect: Rect,
        maxDimensionPx: Int,
    ): Bitmap? {
        val full = suspendCancellableCoroutine<Bitmap?> { cont ->
            runCatching {
                view.capturePixels().accept(
                    { bmp ->
                        if (cont.isActive) cont.resume(bmp)
                        else if (bmp != null && !bmp.isRecycled) bmp.recycle()
                    },
                    { if (cont.isActive) cont.resume(null) },
                )
            }.onFailure { if (cont.isActive) cont.resume(null) }
            cont.invokeOnCancellation {
                // Nothing to release here; the accepted bitmap (if any) is
                // recycled by the caller's finally path below via resume drop.
            }
        } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val bounds = clampCropBounds(
                    fullW = full.width,
                    fullH = full.height,
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                ) ?: return@withContext null
                val crop = Bitmap.createBitmap(full, bounds[0], bounds[1], bounds[2], bounds[3])
                val (dw, dh) = scaledSize(crop.width, crop.height, maxDimensionPx)
                val scaled = if (dw != crop.width || dh != crop.height) {
                    Bitmap.createScaledBitmap(crop, dw, dh, true).also {
                        if (it !== crop) crop.recycle()
                    }
                } else {
                    crop
                }
                if (isAllBlack(scaled)) {
                    scaled.recycle()
                    null
                } else if (scaled === crop) {
                    // Subset bitmap shares the full frame's buffer, which the
                    // finally below recycles; hand the caller an owned copy.
                    val owned = scaled.copy(Bitmap.Config.ARGB_8888, false)
                    crop.recycle()
                    owned
                } else {
                    scaled
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            } finally {
                if (!full.isRecycled) full.recycle()
            }
        }
    }

    private fun scaledSize(w: Int, h: Int, maxDimensionPx: Int): Pair<Int, Int> {
        val scale = minOf(1f, maxDimensionPx.toFloat() / max(w, h).coerceAtLeast(1))
        return max(1, (w * scale).toInt()) to max(1, (h * scale).toInt())
    }

    private fun isAllBlack(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return true
        val xs = listOf(0, w / 2, w - 1)
        val ys = listOf(0, h / 2, h - 1)
        for (x in xs) {
            for (y in ys) {
                val px = bmp.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if (r > 4 || g > 4 || b > 4) return false
            }
        }
        return true
    }

    private suspend fun encode(bmp: Bitmap): ByteArray? = withContext(Dispatchers.IO) {
        encodeOnIo(bmp)
    }

    private fun encodeOnIo(bmp: Bitmap): ByteArray? {
        return try {
            val out = ByteArrayOutputStream()
            val ok = bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            if (ok) out.toByteArray() else null
        } catch (t: Throwable) {
            null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    internal companion object {
        fun clampCropBounds(
            fullW: Int,
            fullH: Int,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
        ): IntArray? {
            if (fullW <= 0 || fullH <= 0 || right <= left || bottom <= top) return null
            val x = left.coerceIn(0, fullW - 1)
            val y = top.coerceIn(0, fullH - 1)
            val w = (right - left).coerceIn(1, fullW - x)
            val h = (bottom - top).coerceIn(1, fullH - y)
            return intArrayOf(x, y, w, h)
        }
    }
}
