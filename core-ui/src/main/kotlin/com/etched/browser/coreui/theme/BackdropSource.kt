// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import com.etched.browser.engineapi.BackdropRefreshPolicy
import com.etched.browser.engineapi.BackdropRegion
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Content identity for a backdrop frame. A frame is valid ONLY for its exact
 * key: same tab, same URL (navigation generation proxy), same theme epoch,
 * same region size. Consumers must treat a mismatched frame as missing
 * (tint-only) — never show another tab/page's blur.
 */
data class BackdropContentKey(val tabId: String?, val url: String?, val themeEpoch: Int)

data class BackdropKey(
    val content: BackdropContentKey,
    val widthPx: Int,
    val heightPx: Int,
) {
    fun matches(other: BackdropKey): Boolean =
        content == other.content && widthPx == other.widthPx && heightPx == other.heightPx
}

data class KeyedFrame(val bitmap: Bitmap, val key: BackdropKey)

/**
 * The single shared live-backdrop pipeline for every glass surface.
 * Surfaces never capture or blur on their own: they read [pillBitmap] /
 * [fullBitmap] and draw them under the glass tint (GlassSurface).
 *
 * Refresh policy: captures are coalesced per channel, throttled by
 * [BackdropRefreshPolicy] (33ms scrolling / 66ms video / 120ms battery
 * saver), forced on navigation/tab switch, and stopped entirely when idle
 * or backgrounded. Results are sequence- and key-guarded: a capture whose
 * key is no longer the channel's latest requested key is dropped, never
 * published; consumers additionally filter by the current content key.
 */
class BackdropSource(
    private val capture: suspend (BackdropRegion, Int) -> ByteArray?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val batterySaver: () -> Boolean = { false },
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val _pillBitmap = MutableStateFlow<KeyedFrame?>(null)
    val pillBitmap: StateFlow<KeyedFrame?> = _pillBitmap.asStateFlow()

    private val _fullBitmap = MutableStateFlow<KeyedFrame?>(null)
    val fullBitmap: StateFlow<KeyedFrame?> = _fullBitmap.asStateFlow()

    private val lastKeys = ConcurrentHashMap<String, BackdropKey>()

    /** Bottom-half average of the latest full frame (overlay tint support). */
    var onFullAverage: ((Int?) -> Unit)? = null
    var onPillResult: ((Boolean) -> Unit)? = null
    var onFullResult: ((Boolean) -> Unit)? = null

    private val scrolling = AtomicBoolean(false)
    private val videoPlaying = AtomicBoolean(false)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val lastStartMs = ConcurrentHashMap<String, Long>()
    private val seqPill = AtomicLong(0)
    private val seqFull = AtomicLong(0)
    private var scrollIdleJob: Job? = null
    private var videoTickJob: Job? = null

    fun onScrollEvent() {
        scrolling.set(true)
        scrollIdleJob?.cancel()
        scrollIdleJob = scope.launch {
            delay(BackdropRefreshPolicy.SCROLL_IDLE_MS)
            scrolling.set(false)
        }
    }

    fun setVideoPlaying(active: Boolean) {
        if (videoPlaying.getAndSet(active) == active) return
        if (active) {
            videoTickJob?.cancel()
            videoTickJob = scope.launch {
                while (videoPlaying.get()) {
                    delay(BackdropRefreshPolicy.VIDEO_INTERVAL_MS)
                    checkChannels()
                }
            }
        } else {
            videoTickJob?.cancel()
            videoTickJob = null
        }
    }

    /** Releases all bitmaps and stops work (app backgrounded / low memory). */
    fun clear() {
        scrolling.set(false)
        videoPlaying.set(false)
        scrollIdleJob?.cancel()
        videoTickJob?.cancel()
        inFlight.clear()
        pending.clear()
        recycleDelayed(_pillBitmap.value?.bitmap)
        recycleDelayed(_fullBitmap.value?.bitmap)
        _pillBitmap.value = null
        _fullBitmap.value = null
        lastKeys.clear()
        onFullAverage?.invoke(null)
    }

    fun requestPill(region: BackdropRegion, key: BackdropKey, force: Boolean = false) {
        requestChannel(CHANNEL_PILL, region, key, PILL_MAX_DIMENSION_PX, force)
    }

    fun requestFull(region: BackdropRegion, key: BackdropKey, force: Boolean = false) {
        requestChannel(CHANNEL_FULL, region, key, FULL_MAX_DIMENSION_PX, force)
    }

    private fun checkChannels() {
        // Periodic tick used while video plays: refresh whichever channel last
        // had a region requested (normally the pill while browsing).
        if (lastRegions.containsKey(CHANNEL_PILL)) requestPillThrottled()
        if (lastRegions.containsKey(CHANNEL_FULL)) requestFullThrottled()
    }

    private val lastRegions = ConcurrentHashMap<String, BackdropRegion>()

    private fun requestPillThrottled() {
        val region = lastRegions[CHANNEL_PILL] ?: return
        val key = lastKeys[CHANNEL_PILL] ?: return
        requestChannel(CHANNEL_PILL, region, key, PILL_MAX_DIMENSION_PX, force = false)
    }

    private fun requestFullThrottled() {
        val region = lastRegions[CHANNEL_FULL] ?: return
        val key = lastKeys[CHANNEL_FULL] ?: return
        requestChannel(CHANNEL_FULL, region, key, FULL_MAX_DIMENSION_PX, force = false)
    }

    private fun requestChannel(
        channel: String,
        region: BackdropRegion,
        key: BackdropKey,
        maxDim: Int,
        force: Boolean,
    ) {
        lastRegions[channel] = region
        lastKeys[channel] = key
        val now = clock()
        val last = lastStartMs[channel] ?: 0L
        if (!BackdropRefreshPolicy.shouldCapture(
                nowMs = now,
                lastCaptureStartMs = last,
                force = force,
                scrolling = scrolling.get(),
                videoPlaying = videoPlaying.get(),
                batterySaver = batterySaver(),
            )
        ) {
            pending.add(channel)
            return
        }
        if (!inFlight.add(channel)) {
            pending.add(channel)
            return
        }
        val seq = if (channel == CHANNEL_PILL) seqPill.incrementAndGet() else seqFull.incrementAndGet()
        lastStartMs[channel] = now
        scope.launch {
            try {
                val bytes = capture(region, maxDim)
                val bmp = bytes?.let { decode(it) }
                val currentSeq = if (channel == CHANNEL_PILL) seqPill.get() else seqFull.get()
                // Key guard: a capture that finished after the content moved
                // on (tab switch/navigation) must never be published.
                val keyCurrent = lastKeys[channel]?.matches(key) == true
                if (bmp != null && keyCurrent && BackdropRefreshPolicy.isCurrent(seq, currentSeq)) {
                    publish(channel, bmp, key)
                    if (channel == CHANNEL_PILL) onPillResult?.invoke(true)
                    else {
                        onFullResult?.invoke(true)
                        onFullAverage?.invoke(bottomHalfAverage(bmp))
                    }
                } else {
                    bmp?.let { recycleDelayed(it) }
                    if (channel == CHANNEL_PILL) onPillResult?.invoke(false)
                    else onFullResult?.invoke(false)
                }
            } finally {
                inFlight.remove(channel)
                if (pending.remove(channel)) {
                    val latestKey = lastKeys[channel]
                    val latestRegion = lastRegions[channel]
                    if (latestKey != null && latestRegion != null) {
                        requestChannel(channel, latestRegion, latestKey, maxDim, force = false)
                    }
                }
            }
        }
    }

    private fun publish(channel: String, bmp: Bitmap, key: BackdropKey) {
        val flow = if (channel == CHANNEL_PILL) _pillBitmap else _fullBitmap
        val old = flow.value
        flow.value = KeyedFrame(bmp, key)
        recycleDelayed(old?.bitmap)
    }

    private fun decode(bytes: ByteArray): Bitmap? =
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()

    private fun recycleDelayed(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled) return
        mainHandler.postDelayed({ if (!bmp.isRecycled) bmp.recycle() }, RECYCLE_DELAY_MS)
    }

    fun destroy() {
        clear()
        scope.cancel()
        runCatching { mainHandler.removeCallbacksAndMessages(null) }
        lastRegions.clear()
        onPillResult = null
        onFullResult = null
        onFullAverage = null
    }

    private fun bottomHalfAverage(bmp: Bitmap): Int? {
        val startY = bmp.height / 2
        if (bmp.height - startY <= 0 || bmp.width <= 0) return null
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = (bmp.width / 8).coerceAtLeast(1)
        val stepY = ((bmp.height - startY) / 8).coerceAtLeast(1)
        var y = startY
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return null
        return (0xFF shl 24) or
            ((rSum / count).toInt().coerceIn(0, 255) shl 16) or
            ((gSum / count).toInt().coerceIn(0, 255) shl 8) or
            (bSum / count).toInt().coerceIn(0, 255)
    }

    companion object {
        const val CHANNEL_PILL = "pill"
        const val CHANNEL_FULL = "full"
        const val PILL_MAX_DIMENSION_PX = 320
        const val FULL_MAX_DIMENSION_PX = 420
        const val RECYCLE_DELAY_MS = 250L
    }
}
