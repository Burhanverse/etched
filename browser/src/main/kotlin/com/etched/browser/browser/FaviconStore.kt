// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.FaviconCandidateSelector
import com.etched.browser.engineapi.FaviconContrastAnalyzer
import com.etched.browser.engineapi.FaviconFetchResult
import com.etched.browser.engineapi.FaviconUrlPolicy
import com.etched.browser.engineapi.SearchEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface FaviconLoadState {
    data object Loading : FaviconLoadState
    data class Ready(
        val bitmap: Bitmap,
        val rawWidth: Int,
        val rawHeight: Int,
        val pixelStats: FaviconContrastAnalyzer.PixelStats,
    ) : FaviconLoadState
    data object None : FaviconLoadState
}

/**
 * Single shared privacy-safe favicon store for the entire app (pill, overview, bookmarks,
 * history, shortcuts, search engines, and cached-only omnibox suggestions).
 *
 * Privacy:
 * - Fetches only from the site's own HTTPS origin (or same-site redirects, max 2 hops).
 * - Never sends cookies, Authorization, or Referer when backed by [GeckoEngine.fetchFavicon].
 * - Private tabs use in-memory caches only, never write to disk, and wipe on [clearPrivate].
 * - Disk cache uses SHA-256 hashed filenames (zero raw hostnames on disk).
 */
class FaviconStore(
    cacheDir: File,
    private val canFetch: () -> Boolean = { true },
    private val fetcher: ((url: String, originUrl: String, isPrivate: Boolean) -> FaviconFetchResult?)? = null,
    private val userAgentProvider: () -> String? = { null },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioExecutor: Executor = BgExecutors.io,
) {
    private val dir = File(cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    private val legacyDir = File(cacheDir, "favicons")

    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private fun recycleDelayedReady(oldValue: FaviconLoadState.Ready, newValue: FaviconLoadState.Ready?) {
        if (oldValue.bitmap === newValue?.bitmap || oldValue.bitmap.isRecycled) return
        runCatching {
            mainHandler.postDelayed({ if (!oldValue.bitmap.isRecycled) oldValue.bitmap.recycle() }, 250L)
        }.onFailure { if (!oldValue.bitmap.isRecycled) oldValue.bitmap.recycle() }
    }

    private val regularLru = object : LruCache<String, FaviconLoadState.Ready>(MAX_REGULAR_MEM_ENTRIES) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: FaviconLoadState.Ready,
            newValue: FaviconLoadState.Ready?,
        ) {
            recycleDelayedReady(oldValue, newValue)
            super.entryRemoved(evicted, key, oldValue, newValue)
        }
    }
    private val privateLru = object : LruCache<String, FaviconLoadState.Ready>(MAX_PRIVATE_MEM_ENTRIES) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: FaviconLoadState.Ready,
            newValue: FaviconLoadState.Ready?,
        ) {
            recycleDelayedReady(oldValue, newValue)
            super.entryRemoved(evicted, key, oldValue, newValue)
        }
    }

    private val regularNegativeCache = ConcurrentHashMap<String, Long>()
    private val privateNegativeCache = ConcurrentHashMap<String, Long>()

    private val regularInFlight = ConcurrentHashMap.newKeySet<String>()
    private val privateInFlight = ConcurrentHashMap.newKeySet<String>()

    private val regularTopCandidateHash = ConcurrentHashMap<String, String>()
    private val privateTopCandidateHash = ConcurrentHashMap<String, String>()

    private val _states = MutableStateFlow<Map<String, FaviconLoadState>>(emptyMap())
    val states: StateFlow<Map<String, FaviconLoadState>> = _states.asStateFlow()

    private val _privateStates = MutableStateFlow<Map<String, FaviconLoadState>>(emptyMap())
    val privateStates: StateFlow<Map<String, FaviconLoadState>> = _privateStates.asStateFlow()

    /** Legacy compatibility alias for callers observing regular icons. */
    val icons: StateFlow<Map<String, Bitmap>>
        get() = _legacyIcons.asStateFlow()
    private val _legacyIcons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())

    @Volatile
    private var legacyCleaned = false
    private val privateGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun scopedKey(originKey: String, profileId: String, isPrivate: Boolean): String =
        if (isPrivate || profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID || profileId.isBlank()) {
            originKey
        } else {
            "${profileId.trim()}|$originKey"
        }

    private fun diskDirFor(profileId: String): File =
        if (profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID || profileId.isBlank()) {
            dir
        } else {
            File(dir, "p_${sha256(profileId.trim()).take(16)}")
        }

    fun get(
        url: String,
        targetSizePx: Int = 72,
        isPrivate: Boolean = false,
        allowNetwork: Boolean = true,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    ): FaviconLoadState {
        val originKey = FaviconUrlPolicy.originKey(url) ?: return FaviconLoadState.None
        val memKey = scopedKey(originKey, profileId, isPrivate)
        val lru = if (isPrivate) privateLru else regularLru
        synchronized(lru) { lru.get(memKey) }?.let { return it }

        val stateMap = if (isPrivate) _privateStates.value else _states.value
        val existing = stateMap[memKey]
        if (existing is FaviconLoadState.Ready) return existing

        if (!allowNetwork) {
            // Cache-only mode (e.g. suggestions): check disk cache if regular, never hit network.
            if (!isPrivate && existing == null) {
                scheduleDiskOnlyLoad(originKey, memKey, profileId)
            }
            return existing ?: FaviconLoadState.None
        }

        if (isNegativelyCached(memKey, profileId, isPrivate)) return FaviconLoadState.None
        if (!canFetch()) return existing ?: FaviconLoadState.None

        val originHttps = FaviconUrlPolicy.fetchOriginHttps(url) ?: return FaviconLoadState.None
        val fallbackUrl = "$originHttps/favicon.ico"
        val privGen = if (isPrivate) privateGeneration.get() else 0L
        val inFlight = if (isPrivate) privateInFlight else regularInFlight
        if (inFlight.add(memKey)) {
            publishState(memKey, FaviconLoadState.Loading, isPrivate)
            ioExecutor.execute {
                try {
                    if (isPrivate && privateGeneration.get() != privGen) return@execute
                    if (!isPrivate) {
                        readFromDisk(originKey, profileId)?.let { diskReady ->
                            putMemory(memKey, diskReady, isPrivate = false)
                            return@execute
                        }
                    }
                    val loaded = fetchFirstValid(
                        candidates = listOf(fallbackUrl),
                        originUrl = originHttps,
                        isPrivate = isPrivate,
                    )
                    if (isPrivate && privateGeneration.get() != privGen) return@execute
                    if (loaded != null) {
                        putMemory(memKey, loaded, isPrivate)
                        if (!isPrivate) {
                            writeToDisk(originKey, profileId, loaded, sha256(fallbackUrl))
                        }
                    } else {
                        markNegative(memKey, profileId, isPrivate)
                        publishState(memKey, FaviconLoadState.None, isPrivate)
                    }
                } catch (_: Throwable) {
                    if (!isPrivate || privateGeneration.get() == privGen) {
                        publishState(memKey, FaviconLoadState.None, isPrivate)
                    }
                } finally {
                    inFlight.remove(memKey)
                }
            }
        }
        return stateMap[memKey] ?: FaviconLoadState.Loading
    }

    /** Strictly cache-only lookup for omnibox suggestions (never triggers a network fetch). */
    fun cachedOnly(
        url: String,
        isPrivate: Boolean = false,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    ): FaviconLoadState =
        get(url = url, isPrivate = isPrivate, allowNetwork = false, profileId = profileId)

    fun iconFor(
        url: String,
        isPrivate: Boolean = false,
        allowNetwork: Boolean = true,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    ): Bitmap? = (get(url = url, isPrivate = isPrivate, allowNetwork = allowNetwork, profileId = profileId) as? FaviconLoadState.Ready)?.bitmap

    fun onCandidatesDiscovered(
        pageUrl: String,
        candidates: List<FaviconCandidate>,
        isPrivate: Boolean,
        targetSizePx: Int = 72,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    ) {
        val originKey = FaviconUrlPolicy.originKey(pageUrl) ?: return
        val memKey = scopedKey(originKey, profileId, isPrivate)
        val originHttps = FaviconUrlPolicy.fetchOriginHttps(pageUrl) ?: return
        val ranked = FaviconCandidateSelector.selectOrdered(candidates, pageUrl, targetSizePx)
        if (ranked.isEmpty() || !canFetch()) return

        val topHash = sha256(ranked.first())
        val topHashes = if (isPrivate) privateTopCandidateHash else regularTopCandidateHash
        val prevTopHash = topHashes[memKey]

        val lru = if (isPrivate) privateLru else regularLru
        val mem = synchronized(lru) { lru.get(memKey) }
        if (mem != null && prevTopHash == topHash && mem.rawWidth >= 32) {
            return
        }
        if (mem != null && prevTopHash == null && mem.rawWidth >= 64) {
            return
        }

        val privGen = if (isPrivate) privateGeneration.get() else 0L
        val inFlight = if (isPrivate) privateInFlight else regularInFlight
        if (!inFlight.add(memKey)) return
        if (topHashes.size >= MAX_AUX_ENTRIES && !topHashes.containsKey(memKey)) {
            topHashes.clear()
        }
        topHashes[memKey] = topHash

        if (mem == null) {
            publishState(memKey, FaviconLoadState.Loading, isPrivate)
        }
        ioExecutor.execute {
            try {
                if (isPrivate && privateGeneration.get() != privGen) return@execute
                if (!isPrivate && mem == null) {
                    val disk = readFromDisk(originKey, profileId)
                    if (disk != null && disk.rawWidth >= 32) {
                        putMemory(memKey, disk, isPrivate = false)
                        return@execute
                    }
                }
                val loaded = fetchFirstValid(
                    candidates = ranked,
                    originUrl = originHttps,
                    isPrivate = isPrivate,
                )
                if (isPrivate && privateGeneration.get() != privGen) return@execute
                if (loaded != null) {
                    clearNegative(memKey, profileId, isPrivate)
                    putMemory(memKey, loaded, isPrivate)
                    if (!isPrivate) {
                        writeToDisk(originKey, profileId, loaded, topHash)
                    }
                } else if (mem == null) {
                    markNegative(memKey, profileId, isPrivate)
                    publishState(memKey, FaviconLoadState.None, isPrivate)
                }
            } catch (_: Throwable) {
                if (mem == null && (!isPrivate || privateGeneration.get() == privGen)) {
                    publishState(memKey, FaviconLoadState.None, isPrivate)
                }
            } finally {
                inFlight.remove(memKey)
            }
        }
    }

    fun prefetchSearchEngine(engine: SearchEngine, targetSizePx: Int = 72) {
        val originUrl = FaviconUrlPolicy.searchEngineIconUrl(engine) ?: return
        get(originUrl, targetSizePx = targetSizePx, isPrivate = false, allowNetwork = true)
    }

    fun trimMemory(aggressive: Boolean) {
        synchronized(regularLru) {
            if (aggressive) regularLru.evictAll() else regularLru.trimToSize(regularLru.maxSize() / 2)
        }
        synchronized(privateLru) {
            if (aggressive) privateLru.evictAll() else privateLru.trimToSize(privateLru.maxSize() / 2)
        }
        val regSnap = synchronized(regularLru) { regularLru.snapshot() } ?: emptyMap()
        _states.value = regSnap
        _legacyIcons.value = regSnap.mapValues { (_, ready) -> ready.bitmap }
        val privSnap = synchronized(privateLru) { privateLru.snapshot() } ?: emptyMap()
        _privateStates.value = privSnap
    }

    fun clearPrivate() {
        privateGeneration.incrementAndGet()
        synchronized(privateLru) { privateLru.evictAll() }
        privateNegativeCache.clear()
        privateInFlight.clear()
        privateTopCandidateHash.clear()
        _privateStates.value = emptyMap()
    }

    fun clearProfile(profileId: String) {
        val clean = profileId.trim()
        if (clean.isEmpty() || clean == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return
        val prefix = "$clean|"
        synchronized(regularLru) {
            regularLru.snapshot()?.keys.orEmpty().filter { it.startsWith(prefix) }.forEach { regularLru.remove(it) }
        }
        regularNegativeCache.keys.filter { it.startsWith(prefix) }.forEach { regularNegativeCache.remove(it) }
        regularInFlight.removeIf { it.startsWith(prefix) }
        regularTopCandidateHash.keys.filter { it.startsWith(prefix) }.forEach { regularTopCandidateHash.remove(it) }
        val snap = synchronized(regularLru) { regularLru.snapshot() } ?: emptyMap()
        _states.value = snap
        _legacyIcons.value = snap.mapValues { (_, ready) -> ready.bitmap }
        val profileDir = diskDirFor(clean)
        ioExecutor.execute {
            runCatching {
                if (profileDir != dir && profileDir.exists()) profileDir.deleteRecursively()
            }
        }
    }

    fun clearAll() {
        synchronized(regularLru) { regularLru.evictAll() }
        synchronized(privateLru) { privateLru.evictAll() }
        regularNegativeCache.clear()
        privateNegativeCache.clear()
        regularInFlight.clear()
        privateInFlight.clear()
        regularTopCandidateHash.clear()
        privateTopCandidateHash.clear()
        _states.value = emptyMap()
        _privateStates.value = emptyMap()
        _legacyIcons.value = emptyMap()
        ioExecutor.execute {
            runCatching { dir.listFiles()?.forEach { it.deleteRecursively() } }
            runCatching {
                if (legacyDir.exists()) legacyDir.deleteRecursively()
            }
        }
    }

    private fun scheduleDiskOnlyLoad(originKey: String, memKey: String, profileId: String) {
        if (!regularInFlight.add(memKey)) return
        ioExecutor.execute {
            try {
                val disk = readFromDisk(originKey, profileId)
                if (disk != null) {
                    putMemory(memKey, disk, isPrivate = false)
                }
            } finally {
                regularInFlight.remove(memKey)
            }
        }
    }

    private fun fetchFirstValid(
        candidates: List<String>,
        originUrl: String,
        isPrivate: Boolean,
    ): FaviconLoadState.Ready? {
        for (candidateUrl in candidates) {
            val fetched = fetchSingle(candidateUrl, originUrl, isPrivate) ?: continue
            if (!FaviconCandidateSelector.isAllowedContentType(fetched.contentType, fetched.finalUrl)) continue
            val decoded = decodeFaviconBytes(fetched.bytes) ?: continue
            return decoded
        }
        return null
    }

    private fun fetchSingle(
        url: String,
        originUrl: String,
        isPrivate: Boolean,
    ): FaviconFetchResult? {
        if (!FaviconUrlPolicy.isSameSiteRedirect(originUrl, url)) return null
        if (fetcher != null) {
            return fetcher.invoke(url, originUrl, isPrivate)
        }
        val userAgent = userAgentProvider()
            ?.takeIf { com.etched.browser.engineapi.UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
            ?: return null
        var currentUrl = url
        var redirects = 0
        while (true) {
            if (!FaviconUrlPolicy.isSameSiteRedirect(originUrl, currentUrl)) return null
            val conn = com.etched.browser.engineapi.PublicNetworkPolicy.openPinnedConnection(
                rawUrl = currentUrl,
                requireHttps = false,
                connectTimeoutMs = 5_000,
                readTimeoutMs = 5_000,
            )?.apply {
                useCaches = !isPrivate
                setRequestProperty("Accept", "image/png,image/webp,image/jpeg,image/x-icon,image/vnd.microsoft.icon,image/*;q=0.5")
                setRequestProperty("User-Agent", userAgent)
            } ?: return null
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    if (redirects >= 2) return null
                    val loc = conn.getHeaderField("Location")?.trim() ?: return null
                    currentUrl = FaviconUrlPolicy.resolveCandidateUrl(loc, currentUrl) ?: return null
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentType = conn.contentType
                if (!FaviconCandidateSelector.isAllowedContentType(contentType, currentUrl)) return null
                val bytes = conn.inputStream.use { stream ->
                    val buf = ByteArray(8 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > FaviconCandidateSelector.MAX_ICON_BYTES) return null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                return FaviconFetchResult(bytes = bytes, contentType = contentType, finalUrl = currentUrl)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun putMemory(originKey: String, ready: FaviconLoadState.Ready, isPrivate: Boolean) {
        val lru = if (isPrivate) privateLru else regularLru
        synchronized(lru) { lru.put(originKey, ready) }
        syncStatesFromLru(isPrivate, extraKey = originKey, extraState = ready)
    }

    private fun publishState(originKey: String, state: FaviconLoadState, isPrivate: Boolean) {
        syncStatesFromLru(isPrivate, extraKey = originKey, extraState = state)
    }

    private fun syncStatesFromLru(isPrivate: Boolean, extraKey: String, extraState: FaviconLoadState) {
        val lru = if (isPrivate) privateLru else regularLru
        val snap = synchronized(lru) { lru.snapshot() } ?: emptyMap()
        val next = LinkedHashMap<String, FaviconLoadState>(snap.size + 1)
        next.putAll(snap)
        if (extraState is FaviconLoadState.Loading || extraState is FaviconLoadState.Ready) {
            next[extraKey] = extraState
        } else {
            next.remove(extraKey)
        }
        if (isPrivate) {
            _privateStates.value = next
        } else {
            _states.value = next
            val legacy = LinkedHashMap<String, Bitmap>(snap.size + 1)
            snap.forEach { (k, v) -> legacy[k] = v.bitmap }
            if (extraState is FaviconLoadState.Ready) legacy[extraKey] = extraState.bitmap
            _legacyIcons.value = legacy
        }
    }

    private fun isNegativelyCached(memKey: String, profileId: String, isPrivate: Boolean): Boolean {
        val now = clock()
        val map = if (isPrivate) privateNegativeCache else regularNegativeCache
        val ts = map[memKey]
        if (ts != null) {
            if (now - ts < NEGATIVE_TTL_MS) return true
            map.remove(memKey)
        }
        if (!isPrivate) {
            val negFile = File(diskDirFor(profileId), "${sha256(memKey)}.neg")
            if (negFile.isFile) {
                if (now - negFile.lastModified() < NEGATIVE_TTL_MS) {
                    map[memKey] = negFile.lastModified()
                    return true
                }
                runCatching { negFile.delete() }
            }
        }
        return false
    }

    private fun markNegative(memKey: String, profileId: String, isPrivate: Boolean) {
        val now = clock()
        if (isPrivate) {
            if (privateNegativeCache.size >= MAX_AUX_ENTRIES && !privateNegativeCache.containsKey(memKey)) {
                privateNegativeCache.clear()
            }
            privateNegativeCache[memKey] = now
            return
        }
        if (regularNegativeCache.size >= MAX_AUX_ENTRIES && !regularNegativeCache.containsKey(memKey)) {
            regularNegativeCache.clear()
        }
        regularNegativeCache[memKey] = now
        runCatching {
            val targetDir = diskDirFor(profileId).apply { mkdirs() }
            val negFile = File(targetDir, "${sha256(memKey)}.neg")
            FileOutputStream(negFile).use { }
            negFile.setLastModified(now)
        }
    }

    private fun clearNegative(memKey: String, profileId: String, isPrivate: Boolean) {
        if (isPrivate) {
            privateNegativeCache.remove(memKey)
        } else {
            regularNegativeCache.remove(memKey)
            runCatching { File(diskDirFor(profileId), "${sha256(memKey)}.neg").delete() }
        }
    }

    private fun readFromDisk(originKey: String, profileId: String): FaviconLoadState.Ready? {
        cleanupLegacyOnce()
        val targetDir = diskDirFor(profileId)
        val hash = sha256(originKey)
        val pngFile = File(targetDir, "$hash.png")
        if (!pngFile.isFile || pngFile.length() <= 0L) return null
        if (clock() - pngFile.lastModified() > DISK_MAX_AGE_MS) {
            runCatching {
                pngFile.delete()
                File(targetDir, "$hash.meta").delete()
            }
            return null
        }
        val bmp = BitmapFactory.decodeFile(pngFile.absolutePath) ?: return null
        if (bmp.width < 8 || bmp.height < 8) {
            if (!bmp.isRecycled) bmp.recycle()
            return null
        }
        val metaFile = File(targetDir, "$hash.meta")
        var rawW = bmp.width
        var rawH = bmp.height
        if (metaFile.isFile) {
            runCatching {
                val lines = metaFile.readLines()
                rawW = lines.getOrNull(0)?.toIntOrNull() ?: bmp.width
                rawH = lines.getOrNull(1)?.toIntOrNull() ?: bmp.height
            }
        }
        val stats = analyzeBitmap(bmp)
        return FaviconLoadState.Ready(bmp, rawW, rawH, stats)
    }

    private fun writeToDisk(
        originKey: String,
        profileId: String,
        ready: FaviconLoadState.Ready,
        sourceUrlHash: String,
    ) {
        cleanupLegacyOnce()
        val targetDir = diskDirFor(profileId).apply { mkdirs() }
        val hash = sha256(originKey)
        val pngFile = File(targetDir, "$hash.png")
        val metaFile = File(targetDir, "$hash.meta")
        runCatching {
            AtomicFiles.writeBytes(pngFile) { out ->
                ready.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            AtomicFiles.writeUtf8(metaFile, "${ready.rawWidth}\n${ready.rawHeight}\n$sourceUrlHash")
            pruneDiskCache(targetDir)
        }
    }

    private fun cleanupLegacyOnce() {
        if (legacyCleaned) return
        legacyCleaned = true
        runCatching {
            if (legacyDir.exists()) legacyDir.deleteRecursively()
        }
    }

    private fun pruneDiskCache(targetDir: File) {
        val files = targetDir.listFiles()?.filter { it.isFile }.orEmpty()
        val now = clock()
        var totalBytes = 0L
        val valid = mutableListOf<File>()
        for (f in files) {
            if (now - f.lastModified() > DISK_MAX_AGE_MS) {
                f.delete()
            } else {
                totalBytes += f.length()
                valid += f
            }
        }
        if (valid.size <= DISK_MAX_FILES && totalBytes <= DISK_MAX_BYTES) return
        val sorted = valid.sortedBy { it.lastModified() }
        var count = sorted.size
        for (f in sorted) {
            if (count <= DISK_MAX_FILES && totalBytes <= DISK_MAX_BYTES) break
            val len = f.length()
            if (f.delete()) {
                totalBytes -= len
                count--
            }
        }
    }

    companion object {
        const val CACHE_DIR_NAME = "favicons_v2"
        const val MAX_REGULAR_MEM_ENTRIES = 64
        const val MAX_AUX_ENTRIES = 256
        const val MAX_PRIVATE_MEM_ENTRIES = 32
        const val MAX_DECODE_DIM = 128
        const val NEGATIVE_TTL_MS = 24L * 60 * 60 * 1000
        const val DISK_MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
        const val DISK_MAX_BYTES = 16L * 1024 * 1024
        const val DISK_MAX_FILES = 200

        internal fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        internal fun decodeFaviconBytes(
            bytes: ByteArray,
            maxDim: Int = MAX_DECODE_DIM,
        ): FaviconLoadState.Ready? {
            if (bytes.isEmpty() || bytes.size > FaviconCandidateSelector.MAX_ICON_BYTES) return null
            val payload = extractBestIcoFrame(bytes) ?: bytes

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(payload, 0, payload.size, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW < 8 || rawH < 8) return null
            if (rawW > FaviconCandidateSelector.MAX_ICON_DIMENSION ||
                rawH > FaviconCandidateSelector.MAX_ICON_DIMENSION
            ) {
                return null
            }

            var sampleSize = 1
            while (max(rawW / sampleSize, rawH / sampleSize) > maxDim * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(payload, 0, payload.size, decodeOpts) ?: return null
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val stats = analyzeBitmap(scaled)
            return FaviconLoadState.Ready(
                bitmap = scaled,
                rawWidth = rawW,
                rawHeight = rawH,
                pixelStats = stats,
            )
        }

        private fun analyzeBitmap(bmp: Bitmap): FaviconContrastAnalyzer.PixelStats {
            val w = bmp.width
            val h = bmp.height
            if (w <= 0 || h <= 0) {
                return FaviconContrastAnalyzer.PixelStats(0f, 0.5f, 0f, false)
            }
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            return FaviconContrastAnalyzer.analyzePixels(pixels)
        }

        /**
         * Inspects ICO containers (`00 00 01 00`) and extracts the largest valid embedded PNG frame
         * (preferred), falling back to raw bytes when no PNG frame is present.
         */
        internal fun extractBestIcoFrame(bytes: ByteArray): ByteArray? {
            if (bytes.size < 6) return null
            if (bytes[0].toInt() != 0 || bytes[1].toInt() != 0 ||
                bytes[2].toInt() != 1 || bytes[3].toInt() != 0
            ) {
                return null
            }
            val count = ((bytes[5].toInt() and 0xFF) shl 8) or (bytes[4].toInt() and 0xFF)
            if (count <= 0 || bytes.size < 6 + count * 16) return null

            var bestPngSlice: ByteArray? = null
            var bestDim = -1
            for (i in 0 until count) {
                val entryOff = 6 + i * 16
                val wRaw = bytes[entryOff].toInt() and 0xFF
                val hRaw = bytes[entryOff + 1].toInt() and 0xFF
                val w = if (wRaw == 0) 256 else wRaw
                val h = if (hRaw == 0) 256 else hRaw
                val size = readLeInt(bytes, entryOff + 8)
                val offset = readLeInt(bytes, entryOff + 12)
                if (size <= 8 || offset < 6 || offset.toLong() + size > bytes.size) continue
                val isPng = bytes[offset] == 0x89.toByte() &&
                    bytes[offset + 1] == 0x50.toByte() &&
                    bytes[offset + 2] == 0x4E.toByte() &&
                    bytes[offset + 3] == 0x47.toByte()
                if (isPng && max(w, h) > bestDim) {
                    bestDim = max(w, h)
                    bestPngSlice = bytes.copyOfRange(offset, offset + size)
                }
            }
            return bestPngSlice
        }

        private fun readLeInt(b: ByteArray, off: Int): Int =
            (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)
    }
}
