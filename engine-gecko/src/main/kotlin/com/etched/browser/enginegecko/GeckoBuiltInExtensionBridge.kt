// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.os.Handler
import android.os.SystemClock
import com.etched.browser.engineapi.BlockedRequestCategory
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BottomBarReport
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.CosmeticHostPayload
import com.etched.browser.engineapi.CssColorNames
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.DevToolsConsoleEvent
import com.etched.browser.engineapi.DevToolsConsoleLevel
import com.etched.browser.engineapi.DevToolsController
import com.etched.browser.engineapi.DevToolsCookieEntry
import com.etched.browser.engineapi.DevToolsNetworkEvent
import com.etched.browser.engineapi.DevToolsStorageSnapshot
import com.etched.browser.engineapi.DomThemeReport
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.FaviconCandidateSource
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.VideoLayoutAck
import com.etched.browser.engineapi.VideoLayoutProtocolTracker
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebExtension
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

internal class GeckoBuiltInExtensionBridge(
    private val isDebug: Boolean,
    private val mainHandler: Handler,
    private val extensionsManager: GeckoExtensionsManager,
    private val liveSessions: CopyOnWriteArrayList<GeckoSessionWrapper>,
    private val activeSessionProvider: () -> GeckoSessionWrapper?,
    private val activeListenerProvider: () -> EngineSessionListener?,
    private val mediaStateFlow: MutableStateFlow<MediaPlaybackState?>,
    private val mediaStatesByTab: ConcurrentHashMap<String, MediaPlaybackState>,
    private val inlineVideoMetaByTab: ConcurrentHashMap<String, InlineVideoDimensions>,
    private val pipOwnerTabIdProvider: () -> String?,
    private val findPipOwnerWrapper: () -> GeckoSessionWrapper?,
    private val mediaSessionForCommand: (tabId: String?) -> MediaSession?,
    private val publishResolvedMediaState: () -> Unit,
    private val videoLayoutTracker: VideoLayoutProtocolTracker,
    private val currentOwnerNavigationGeneration: () -> Long,
    private val inPictureInPictureProvider: () -> Boolean,
    private val isTransitionWindowActive: () -> Boolean,
    private val miniPlayerActiveProvider: () -> Boolean,
    private val sendPipVideoIsolation: (Boolean) -> Unit,
    private val getPipRestoreTimeoutRunnable: () -> Runnable?,
    private val setPipRestoreTimeoutRunnable: (Runnable?) -> Unit,
    private val getPendingRestoreAckCallback: () -> ((Boolean) -> Unit)?,
    private val setPendingRestoreAckCallback: (((Boolean) -> Unit)?) -> Unit,
    private val isPipPlaybackExpectedForRetry: () -> Boolean,
    private val pipPlayRetryDelaysMs: LongArray,
    private val recordBlockedEvent: (tabId: String, event: BlockedRequestEvent) -> Unit,
) {
    @Volatile
    var shieldPort: WebExtension.Port? = null
        private set

    @Volatile
    var mediaPort: WebExtension.Port? = null
        private set

    @Volatile
    var themePort: WebExtension.Port? = null
        private set

    @Volatile
    var devToolsPort: WebExtension.Port? = null
        private set

    @Volatile
    private var bottomBarProbeEnabled: Boolean = true

    @Volatile
    private var wiredShieldExtension: WebExtension? = null

    @Volatile
    private var wiredMediaExtension: WebExtension? = null

    @Volatile
    private var wiredThemeExtension: WebExtension? = null

    @Volatile
    private var wiredDevToolsExtension: WebExtension? = null

    @Volatile
    var pendingFilterPayloads: List<JSONObject> = emptyList()

    @Volatile
    var currentTrackingProtectionLevel: TrackingProtectionLevel = TrackingProtectionLevel.STANDARD

    @Volatile
    var globalAllowlistedHosts: Set<String> = emptySet()

    @Volatile
    var profileAllowlistedHosts: Map<String, Set<String>> = emptyMap()

    @Volatile
    var privateAllowlistedHosts: Set<String> = emptySet()

    @Volatile
    var activeAllowlistContextId: String = DEFAULT_PROFILE_ID

    @Volatile
    var autoconsentEnabled: Boolean = true

    @Volatile
    var cookieBannerMode: com.etched.browser.engineapi.CookieBannerMode =
        com.etched.browser.engineapi.CookieBannerMode.DECLINE

    @Volatile
    var cookieBannerSitesOff: Set<String> = emptySet()

    @Volatile
    var privateCookieBannerSitesOff: Set<String> = emptySet()

    val cookieBannerClicks = com.etched.browser.engineapi.CookieBannerClicks { System.currentTimeMillis() }

    fun postCookieBannerConfigToShield() {
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "autoconsent_config")
                    put("enabled", cookieBannerMode != com.etched.browser.engineapi.CookieBannerMode.OFF)
                    put("mode", cookieBannerMode.storageValue)
                    put("sitesOff", JSONArray(cookieBannerSitesOff.toList()))
                    put("privateSitesOff", JSONArray(privateCookieBannerSitesOff.toList()))
                },
            )
        }
    }

    @Volatile
    var cosmeticFiltersEnabled: Boolean = true

    @Volatile
    var cosmeticHostResolver: (String) -> CosmeticHostPayload = { CosmeticHostPayload() }

    @Volatile
    var scopedCosmeticHostResolver: ((String, String, Boolean) -> CosmeticHostPayload)? = null

    private var pipPlayRetryGeneration: Long = 0L

    private val cookieReqSeq = java.util.concurrent.atomic.AtomicInteger(1)
    private val pendingCookieCallbacks = ConcurrentHashMap<Int, (JSONObject?) -> Unit>()

    @Volatile
    var devToolsEnabled: Boolean = false
        private set

    private val devToolsReqSeq = java.util.concurrent.atomic.AtomicInteger(1)
    private val pendingDevToolsCallbacks = ConcurrentHashMap<Int, (JSONObject?) -> Unit>()

    @Volatile
    private var devToolsConsoleSink: ((DevToolsConsoleEvent) -> Unit)? = null

    @Volatile
    private var devToolsNetworkSink: ((DevToolsNetworkEvent) -> Unit)? = null

    @Volatile
    private var devToolsPickSink: ((String, List<Int>) -> Unit)? = null

    private fun failAllPendingDevTools() {
        val entries = pendingDevToolsCallbacks.entries.toList()
        entries.forEach { (id, cb) ->
            if (pendingDevToolsCallbacks.remove(id) != null) {
                mainHandler.post { cb(null) }
            }
        }
    }

    private fun sendDevToolsCommand(payload: JSONObject, onReply: (JSONObject?) -> Unit) {
        val port = devToolsPort
        if (!devToolsEnabled || port == null) {
            onReply(null)
            return
        }
        val reqId = devToolsReqSeq.getAndIncrement()
        payload.put("requestId", reqId)
        pendingDevToolsCallbacks[reqId] = onReply
        mainHandler.postDelayed({
            val cb = pendingDevToolsCallbacks.remove(reqId) ?: return@postDelayed
            cb(null)
        }, 5_000L)
        try {
            port.postMessage(payload)
        } catch (_: Throwable) {
            pendingDevToolsCallbacks.remove(reqId)?.let { cb -> mainHandler.post { cb(null) } }
        }
    }

    val devToolsController: DevToolsController = object : DevToolsController {
        override fun setEnabled(enabled: Boolean) {
            devToolsEnabled = enabled
            extensionsManager.setEnabled(BuiltInExtensions.ETCHED_DEVTOOLS.id, enabled)
            if (!enabled) failAllPendingDevTools()
            val port = devToolsPort ?: return
            runCatching {
                port.postMessage(
                    JSONObject().apply {
                        put("type", "devtools_config")
                        put("enabled", enabled)
                    },
                )
            }
        }

        override fun setEventSink(
            onConsole: (DevToolsConsoleEvent) -> Unit,
            onNetwork: (DevToolsNetworkEvent) -> Unit,
            onElementPicked: (tabId: String, path: List<Int>) -> Unit,
        ) {
            devToolsConsoleSink = onConsole
            devToolsNetworkSink = onNetwork
            devToolsPickSink = onElementPicked
        }

        override fun attachToTab(
            tabId: String,
            url: String,
            isPrivate: Boolean,
            isDefaultProfile: Boolean,
        ) {
            if (!devToolsEnabled) return
            val port = devToolsPort ?: return
            runCatching {
                port.postMessage(
                    JSONObject().apply {
                        put("type", "devtools_attach")
                        put("url", url)
                        put("incognito", isPrivate)
                        put("isDefaultProfile", isDefaultProfile)
                    },
                )
            }
        }

        override fun evalJs(
            tabId: String,
            url: String,
            isPrivate: Boolean,
            isDefaultProfile: Boolean,
            expression: String,
            onResult: (ok: Boolean, output: String) -> Unit,
        ) {
            sendDevToolsCommand(
                JSONObject().apply {
                    put("type", "devtools_eval")
                    put("url", url)
                    put("incognito", isPrivate)
                    put("isDefaultProfile", isDefaultProfile)
                    put("expression", expression)
                },
            ) { reply ->
                if (reply == null) {
                    onResult(false, "Evaluation timed out")
                } else {
                    onResult(reply.optBoolean("ok", false), reply.optString("output"))
                }
            }
        }

        override fun queryDom(
            tabId: String,
            url: String,
            isPrivate: Boolean,
            isDefaultProfile: Boolean,
            op: String,
            path: List<Int>,
            name: String?,
            value: String?,
            onResult: (json: String?) -> Unit,
        ) {
            sendDevToolsCommand(
                JSONObject().apply {
                    put("type", "devtools_dom")
                    put("url", url)
                    put("incognito", isPrivate)
                    put("isDefaultProfile", isDefaultProfile)
                    put("op", op)
                    put("path", JSONArray(path))
                    if (name != null) put("name", name)
                    if (value != null) put("value", value)
                },
            ) { reply ->
                val json = reply?.takeIf { it.optBoolean("ok", false) }?.optString("json")?.takeIf { it.isNotEmpty() }
                onResult(json)
            }
        }

        override fun queryStorage(
            tabId: String,
            url: String,
            isPrivate: Boolean,
            isDefaultProfile: Boolean,
            op: String,
            area: String,
            key: String?,
            value: String?,
            onResult: (DevToolsStorageSnapshot?) -> Unit,
        ) {
            sendDevToolsCommand(
                JSONObject().apply {
                    put("type", "devtools_storage")
                    put("url", url)
                    put("incognito", isPrivate)
                    put("isDefaultProfile", isDefaultProfile)
                    put("op", op)
                    put("area", area)
                    if (key != null) put("key", key)
                    if (value != null) put("value", value)
                },
            ) { reply ->
                if (reply == null || !reply.optBoolean("ok", false)) {
                    onResult(null)
                    return@sendDevToolsCommand
                }
                val cookiesArr = reply.optJSONArray("cookies") ?: JSONArray()
                val cookies = ArrayList<DevToolsCookieEntry>(cookiesArr.length())
                for (i in 0 until cookiesArr.length()) {
                    val o = cookiesArr.optJSONObject(i) ?: continue
                    val n = o.optString("name")
                    if (n.isEmpty()) continue
                    cookies.add(
                        DevToolsCookieEntry(
                            name = n,
                            value = o.optString("value"),
                            domain = o.optString("domain"),
                            path = o.optString("path", "/").ifEmpty { "/" },
                            secure = o.optBoolean("secure", false),
                            httpOnly = o.optBoolean("httpOnly", false),
                        ),
                    )
                }
                fun parsePairs(arr: JSONArray?): List<Pair<String, String>> {
                    if (arr == null) return emptyList()
                    val out = ArrayList<Pair<String, String>>(arr.length())
                    for (i in 0 until arr.length()) {
                        val pair = arr.optJSONArray(i) ?: continue
                        out.add(pair.optString(0) to pair.optString(1))
                    }
                    return out
                }
                onResult(
                    DevToolsStorageSnapshot(
                        cookies = cookies,
                        local = parsePairs(reply.optJSONArray("local")),
                        session = parsePairs(reply.optJSONArray("session")),
                    ),
                )
            }
        }

        override fun querySource(
            tabId: String,
            url: String,
            isPrivate: Boolean,
            isDefaultProfile: Boolean,
            onResult: (String?) -> Unit,
        ) {
            sendDevToolsCommand(
                JSONObject().apply {
                    put("type", "devtools_source")
                    put("url", url)
                    put("incognito", isPrivate)
                    put("isDefaultProfile", isDefaultProfile)
                },
            ) { reply ->
                val src = reply?.takeIf { it.optBoolean("ok", false) }?.optString("source")
                onResult(src)
            }
        }
    }

    private fun failAllPendingCookies() {
        val entries = pendingCookieCallbacks.entries.toList()
        entries.forEach { (id, cb) ->
            if (pendingCookieCallbacks.remove(id) != null) {
                mainHandler.post { cb(null) }
            }
        }
    }

    private fun sendCookieCommand(payload: JSONObject, onReply: (JSONObject?) -> Unit) {
        val port = shieldPort
        if (port == null) {
            onReply(null)
            return
        }
        val reqId = cookieReqSeq.getAndIncrement()
        payload.put("requestId", reqId)
        pendingCookieCallbacks[reqId] = onReply
        mainHandler.postDelayed({
            val cb = pendingCookieCallbacks.remove(reqId) ?: return@postDelayed
            cb(null)
        }, 4_000L)
        try {
            port.postMessage(payload)
        } catch (_: Throwable) {
            pendingCookieCallbacks.remove(reqId)?.let { cb -> mainHandler.post { cb(null) } }
        }
    }

    fun listSiteCookies(
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        onResult: (List<com.etched.browser.engineapi.SiteCookie>?) -> Unit,
    ) {
        if (!com.etched.browser.engineapi.SiteCookiePolicy.isInspectableHttpUrl(url)) {
            onResult(emptyList())
            return
        }
        sendCookieCommand(
            JSONObject().apply {
                put("type", "cookies_list")
                put("url", url)
                put("isPrivate", isPrivate)
                put("isDefaultProfile", isDefaultProfile)
            },
        ) { reply ->
            if (reply == null || !reply.optBoolean("ok", false)) {
                onResult(null)
                return@sendCookieCommand
            }
            val arr = reply.optJSONArray("cookies") ?: JSONArray()
            val out = ArrayList<com.etched.browser.engineapi.SiteCookie>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                if (name.isEmpty()) continue
                out.add(
                    com.etched.browser.engineapi.SiteCookie(
                        name = name,
                        value = o.optString("value"),
                        domain = o.optString("domain"),
                        path = o.optString("path", "/").ifEmpty { "/" },
                        secure = o.optBoolean("secure", false),
                        httpOnly = o.optBoolean("httpOnly", false),
                        hostOnly = o.optBoolean("hostOnly", true),
                        expiresEpochSec = o.optLong("exp", 0L).coerceAtLeast(0L),
                        storeId = o.optString("storeId"),
                    ),
                )
            }
            onResult(out)
        }
    }

    fun deleteSiteCookie(
        url: String,
        cookie: com.etched.browser.engineapi.SiteCookie,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        val rmUrl = com.etched.browser.engineapi.SiteCookiePolicy.removalUrl(url, cookie)
        if (rmUrl == null) {
            onResult(false)
            return
        }
        sendCookieCommand(
            JSONObject().apply {
                put("type", "cookies_delete")
                put("url", url)
                put("removalUrl", rmUrl)
                put("name", cookie.name)
                put("storeId", cookie.storeId)
                put("isPrivate", isPrivate)
                put("isDefaultProfile", isDefaultProfile)
            },
        ) { reply ->
            onResult(reply != null && reply.optBoolean("ok", false))
        }
    }

    fun deleteAllSiteCookies(
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        onResult: (Int) -> Unit,
    ) {
        if (!com.etched.browser.engineapi.SiteCookiePolicy.isInspectableHttpUrl(url)) {
            onResult(0)
            return
        }
        sendCookieCommand(
            JSONObject().apply {
                put("type", "cookies_delete_all")
                put("url", url)
                put("isPrivate", isPrivate)
                put("isDefaultProfile", isDefaultProfile)
            },
        ) { reply ->
            onResult(reply?.optInt("deleted", 0) ?: 0)
        }
    }

    fun clearPorts() {
        failAllPendingCookies()
        failAllPendingDevTools()
        runCatching { shieldPort?.setDelegate(null) }
        runCatching { shieldPort?.disconnect() }
        shieldPort = null
        runCatching { mediaPort?.setDelegate(null) }
        runCatching { mediaPort?.disconnect() }
        mediaPort = null
        runCatching { themePort?.setDelegate(null) }
        runCatching { themePort?.disconnect() }
        themePort = null
        runCatching { devToolsPort?.setDelegate(null) }
        runCatching { devToolsPort?.disconnect() }
        devToolsPort = null
    }

    fun setBottomBarProbeEnabled(enabled: Boolean) {
        if (bottomBarProbeEnabled == enabled) return
        bottomBarProbeEnabled = enabled
        runCatching {
            themePort?.postMessage(
                JSONObject().apply {
                    put("type", "bottom_probe_config")
                    put("enabled", enabled)
                },
            )
        }
    }

    fun buildFilterPayloads(
        blockedDomains: Set<String>,
        blockedPatterns: List<String>,
        allowlistedHosts: Set<String>,
        profileAllowlist: Set<String> = emptySet(),
        privateAllowlist: Set<String> = emptySet(),
    ): List<JSONObject> {
        val list = ArrayList<JSONObject>()
        list.add(
            JSONObject().apply {
                put("type", "rules_begin")
                put("patterns", JSONArray(blockedPatterns))
                put("allowlist", JSONArray(allowlistedHosts.toList()))
                put("profileAllowlist", JSONArray(profileAllowlist.toList()))
                put("privateAllowlist", JSONArray(privateAllowlist.toList()))
            },
        )
        blockedDomains.asSequence().chunked(15_000).forEach { chunk ->
            list.add(
                JSONObject().apply {
                    put("type", "rules_chunk")
                    put("domains", chunk.joinToString("\n"))
                },
            )
        }
        return list
    }

    private fun hostMatchesSet(clean: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        if (clean in set) return true
        var cur = stripPort(clean)
        while (cur.isNotEmpty()) {
            if (cur in set) return true
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    fun isHostAllowlisted(
        host: String,
        contextId: String? = activeAllowlistContextId,
        isPrivate: Boolean = false,
    ): Boolean {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        if (hostMatchesSet(clean, globalAllowlistedHosts)) return true
        if (isPrivate) return hostMatchesSet(clean, privateAllowlistedHosts)
        val ctx = contextId?.trim()?.ifBlank { DEFAULT_PROFILE_ID }
            ?: DEFAULT_PROFILE_ID
        val scoped = profileAllowlistedHosts[ctx] ?: return false
        return hostMatchesSet(clean, scoped)
    }

    fun postProfileAllowlistToShield() {
        val activeList = profileAllowlistedHosts[activeAllowlistContextId].orEmpty()
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "profile_allowlist")
                    put("allowlist", JSONArray(activeList.toList()))
                },
            )
        }
    }

    fun postPrivateAllowlistToShield() {
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject().apply {
                    put("type", "private_allowlist")
                    put("allowlist", JSONArray(privateAllowlistedHosts.toList()))
                },
            )
        }
    }

    private fun findSessionForShieldEvent(pageUrl: String, incognito: Boolean): GeckoSessionWrapper? {
        val active = activeSessionProvider()
        if (active != null && active.isPrivateTab == incognito &&
            (pageUrl.isEmpty() || active.matchesThemeUrl(pageUrl))
        ) {
            return active
        }
        if (pageUrl.isEmpty()) return null
        return liveSessions.firstOrNull { wrapper ->
            wrapper.isPrivateTab == incognito && wrapper.matchesThemeUrl(pageUrl)
        }
    }

    private fun stripPort(host: String): String {
        if (host.startsWith("[")) {
            val close = host.indexOf(']')
            return if (close > 0) host.substring(0, close + 1) else host
        }
        val colon = host.lastIndexOf(':')
        if (colon <= 0) return host
        val port = host.substring(colon + 1)
        return if (port.isNotEmpty() && port.all { it in '0'..'9' }) {
            host.substring(0, colon)
        } else {
            host
        }
    }

    fun shouldEnableTrackingProtection(
        host: String,
        contextId: String? = activeAllowlistContextId,
        isPrivate: Boolean = false,
    ): Boolean =
        currentTrackingProtectionLevel != TrackingProtectionLevel.OFF &&
            (host.isBlank() || !isHostAllowlisted(host, contextId, isPrivate))

    fun reconcileSessionTrackingProtection() {
        liveSessions.forEach { wrapper ->
            wrapper.session.settings.useTrackingProtection =
                shouldEnableTrackingProtection(wrapper.currentHost, wrapper.contextId, wrapper.isPrivateTab)
        }
    }

    fun installBuiltInExtensionsLazy(rt: GeckoRuntime) {
        BuiltInExtensions.ALL.forEach { spec ->
            val call = runCatching {
                rt.webExtensionController.ensureBuiltIn(spec.assetUri, spec.id)
            }
            val result = call.getOrNull()
            if (result == null) {
                val err = call.exceptionOrNull()?.message ?: "Unable to schedule built-in extension"
                extensionsManager.onBuiltInError(spec.id, err)
                return@forEach
            }
            result.accept(
                { ext ->
                    if (ext == null) {
                        extensionsManager.onBuiltInError(spec.id, "Extension returned null")
                        return@accept
                    }
                    extensionsManager.onBuiltInInstalled(spec, ext)
                },
                { err ->
                    extensionsManager.onBuiltInError(spec.id, err?.message ?: "Install failed")
                },
            )
        }
    }

    fun attachMediaMessageDelegate(ext: WebExtension) {
        if (wiredMediaExtension === ext) return
        wiredMediaExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    mediaPort = port
                    videoLayoutTracker.rotateSessionNonce()
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            val type = obj.optString("type")
                            if (type == "pip_video_ack") {
                                val ack = VideoLayoutAck(
                                    requestId = obj.optLong("requestId", 0L),
                                    nonce = obj.optString("nonce", ""),
                                    navigationGeneration = obj.optLong("navigationGeneration", 0L),
                                    expected = obj.optBoolean("expected", false),
                                    prepared = obj.optBoolean("prepared", false),
                                    videoWidth = obj.optInt("videoWidth", 0),
                                    videoHeight = obj.optInt("videoHeight", 0),
                                )
                                val currentNavGen = currentOwnerNavigationGeneration()
                                if (!videoLayoutTracker.acceptAck(ack, currentNavGen)) {
                                    return
                                }
                                if (ack.expected && ack.videoWidth > 0 && ack.videoHeight > 0) {
                                    val targetId = pipOwnerTabIdProvider() ?: activeSessionProvider()?.tabId
                                    val cur = targetId?.let { mediaStatesByTab[it] } ?: mediaStateFlow.value
                                    if (cur != null && !cur.isPrivate) {
                                        mediaStatesByTab[cur.tabId] = cur.copy(
                                            hasVideo = true,
                                            videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                            videoWidth = ack.videoWidth,
                                            videoHeight = ack.videoHeight,
                                        )
                                        publishResolvedMediaState()
                                    }
                                }
                                if (!ack.expected) {
                                    getPipRestoreTimeoutRunnable()?.let(mainHandler::removeCallbacks)
                                    setPipRestoreTimeoutRunnable(null)
                                    val cb = getPendingRestoreAckCallback()
                                    setPendingRestoreAckCallback(null)
                                    cb?.invoke(true)
                                }
                            } else if (type == "pip_video_meta") {
                                val w = obj.optInt("videoWidth", 0)
                                val h = obj.optInt("videoHeight", 0)
                                if (w > 0 && h > 0) {
                                    val targetWrapper = activeSessionProvider()?.takeIf { !it.isPrivate }
                                        ?: findPipOwnerWrapper()?.takeIf { !it.isPrivate }
                                    if (targetWrapper != null) {
                                        inlineVideoMetaByTab[targetWrapper.tabId] = InlineVideoDimensions(
                                            width = w,
                                            height = h,
                                            navGeneration = targetWrapper.navigationGeneration,
                                        )
                                        val cur = mediaStatesByTab[targetWrapper.tabId]
                                        if (cur != null && !cur.isPrivate) {
                                            mediaStatesByTab[targetWrapper.tabId] = cur.copy(
                                                hasVideo = true,
                                                videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                                videoWidth = w,
                                                videoHeight = h,
                                            )
                                            publishResolvedMediaState()
                                        }
                                    } else {
                                        val cur = mediaStateFlow.value
                                        if (cur != null && !cur.isPrivate) {
                                            mediaStatesByTab[cur.tabId] = cur.copy(
                                                hasVideo = true,
                                                videoTrackCount = cur.videoTrackCount.coerceAtLeast(1),
                                                videoWidth = w,
                                                videoHeight = h,
                                            )
                                            publishResolvedMediaState()
                                        }
                                    }
                                }
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (mediaPort === p) {
                                mediaPort = null
                                getPipRestoreTimeoutRunnable()?.let(mainHandler::removeCallbacks)
                                setPipRestoreTimeoutRunnable(null)
                                val cb = getPendingRestoreAckCallback()
                                setPendingRestoreAckCallback(null)
                                cb?.invoke(false)
                            }
                        }
                    })
                    if (inPictureInPictureProvider() || isTransitionWindowActive() || miniPlayerActiveProvider()) {
                        sendPipVideoIsolation(true)
                    }
                }
            },
            "etched_media",
        )
    }

    fun resumePictureInPicturePlayback() {
        if (!isPipPlaybackExpectedForRetry()) return
        mediaSessionForCommand(pipOwnerTabIdProvider())?.play()
        val gen = ++pipPlayRetryGeneration
        val startedAt = SystemClock.elapsedRealtime()
        pipPlayRetryDelaysMs.forEach { delayMs ->
            mainHandler.postDelayed(
                {
                    if (
                        gen == pipPlayRetryGeneration &&
                        (inPictureInPictureProvider() || isTransitionWindowActive()) &&
                        isPipPlaybackExpectedForRetry() &&
                        (SystemClock.elapsedRealtime() - startedAt) <= 2_100L
                    ) {
                        findPipOwnerWrapper()?.let {
                            it.setKeepMediaActive(true)
                            it.session.setActive(true)
                        }
                        if (mediaStateFlow.value?.isPlaying != true) {
                            mediaSessionForCommand(pipOwnerTabIdProvider())?.play()
                        }
                    }
                },
                delayMs,
            )
        }
    }

    fun requestThemeProbe() {
        runCatching {
            themePort?.postMessage(JSONObject().put("type", "probe_now"))
        }
    }

    fun attachThemeMessageDelegate(ext: WebExtension) {
        if (wiredThemeExtension === ext) return
        wiredThemeExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    themePort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            if (obj.optString("type") == "bottom_bar_probe") {
                                if (!bottomBarProbeEnabled) return
                                val probeUrl = obj.optString("url")
                                val incognito = obj.optBoolean("incognito", false)
                                val tabActive = obj.optBoolean("tabActive", false)
                                val active = activeSessionProvider()
                                val target = liveSessions.firstOrNull { wrapper ->
                                    wrapper.isPrivateTab == incognito &&
                                        (wrapper.matchesThemeUrl(probeUrl) || (tabActive && wrapper === active))
                                } ?: active?.takeIf { it.isPrivateTab == incognito } ?: return
                                val report = BottomBarReport(
                                    url = probeUrl.ifBlank { target.currentThemeUrl() },
                                    conflict = obj.optBoolean("conflict", false),
                                    widthRatio = obj.optDouble("widthRatio", 0.0).toFloat(),
                                    heightCssPx = obj.optDouble("heightCssPx", 0.0).toFloat(),
                                    bottomGapCssPx = obj.optDouble(
                                        "bottomGapCssPx",
                                        Double.MAX_VALUE,
                                    ).toFloat(),
                                    viewportWidthCssPx = obj.optDouble("viewportWidthCssPx", 0.0).toFloat(),
                                    viewportHeightCssPx = obj.optDouble("viewportHeightCssPx", 0.0).toFloat(),
                                    positionKind = obj.optString("positionKind", ""),
                                    isFullscreen = obj.optBoolean("isFullscreen", false),
                                    reason = obj.optString("reason", "probe"),
                                    interactiveChildren = obj.optInt("interactiveChildren", 0),
                                    opacity = obj.optDouble("opacity", 1.0).toFloat(),
                                    role = obj.optString("role", ""),
                                    tagName = obj.optString("tagName", ""),
                                    candidateId = obj.optString("candidateId", ""),
                                    candidateKind = obj.optString("candidateKind", ""),
                                    isAnimating = obj.optBoolean("isAnimating", false),
                                    inIframe = obj.optBoolean("inIframe", false),
                                    debugLog = obj.optString("debugLog", ""),
                                )
                                activeListenerProvider()?.onBottomBarProbe(target.tabId, report)
                                return
                            }
                            if (obj.optString("type") == "favicon_candidates") {
                                val pageUrl = obj.optString("url")
                                val incognito = obj.optBoolean("incognito", false)
                                val tabActive = obj.optBoolean("tabActive", false)
                                val active = activeSessionProvider()
                                val target = liveSessions.firstOrNull { wrapper ->
                                    wrapper.isPrivateTab == incognito &&
                                        (wrapper.matchesThemeUrl(pageUrl) || (tabActive && wrapper === active))
                                } ?: active?.takeIf { it.isPrivateTab == incognito } ?: return
                                val arr = obj.optJSONArray("candidates") ?: return
                                val candidates = ArrayList<FaviconCandidate>(arr.length())
                                for (i in 0 until arr.length()) {
                                    val item = arr.optJSONObject(i) ?: continue
                                    val u = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                                    candidates += FaviconCandidate(
                                        url = u,
                                        rel = item.optString("rel", "icon"),
                                        sizes = item.optString("sizes").takeIf { it.isNotBlank() && it != "null" },
                                        type = item.optString("type").takeIf { it.isNotBlank() && it != "null" },
                                        source = FaviconCandidateSource.LINK_TAG,
                                    )
                                }
                                activeListenerProvider()?.onFaviconCandidates(
                                    target.tabId,
                                    pageUrl.ifBlank { target.currentUrl },
                                    target.isPrivateTab,
                                    candidates,
                                )
                                return
                            }
                            if (obj.optString("type") != "theme_probe") return
                            val probeUrl = obj.optString("url")
                            val incognito = obj.optBoolean("incognito", false)
                            val tabActive = obj.optBoolean("tabActive", false)
                            val active = activeSessionProvider()
                            val target = liveSessions.firstOrNull { wrapper ->
                                wrapper.isPrivateTab == incognito &&
                                    (wrapper.matchesThemeUrl(probeUrl) || (tabActive && wrapper === active))
                            } ?: active?.takeIf { it.isPrivateTab == incognito } ?: return
                            val report = DomThemeReport(
                                url = probeUrl.ifBlank { target.currentThemeUrl() },
                                metaThemeColor = CssColorNames.parse(
                                    obj.optString("metaColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                hasMetaThemeTag = obj.optBoolean("hasMeta", false),
                                headerBgColor = CssColorNames.parse(
                                    obj.optString("headerBgColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                rootBgColor = CssColorNames.parse(
                                    obj.optString("rootBgColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                chromaticHeaderColor = CssColorNames.parse(
                                    obj.optString("chromaticHeaderColor").takeIf { it.isNotBlank() && it != "null" },
                                ),
                                prefersDark = obj.optBoolean("prefersDark", false),
                                reason = obj.optString("reason", "probe"),
                            )
                            activeListenerProvider()?.onDomThemeExtracted(target.tabId, report)
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (themePort === p) themePort = null
                        }
                    })
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "bottom_probe_config")
                                put("enabled", bottomBarProbeEnabled)
                            },
                        )
                    }
                }
            },
            "etched_theme",
        )
    }

    fun attachShieldMessageDelegate(ext: WebExtension) {
        if (wiredShieldExtension === ext) return
        wiredShieldExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    shieldPort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            val msgType = obj.optString("type")
                            if (msgType == "cosmetic_query") {
                                val requestId = obj.optLong("requestId", 0L)
                                val tabId = obj.optInt("tabId", -1)
                                val frameId = obj.optInt("frameId", 0)
                                val incognito = obj.optBoolean("incognito", false)
                                val pageUrl = obj.optString("pageUrl").trim()
                                val host = obj.optString("host").trim()
                                val hostPort = obj.optString("hostPort").trim().ifEmpty { host }
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito)
                                val effectiveContext = matchedWrapper?.contextId
                                    ?.takeIf { it.isNotBlank() }
                                    ?: if (incognito) DEFAULT_PROFILE_ID else activeAllowlistContextId
                                val payload = if (!cosmeticFiltersEnabled || host.isEmpty() ||
                                    isHostAllowlisted(hostPort, effectiveContext, incognito) ||
                                    isHostAllowlisted(host, effectiveContext, incognito)
                                ) {
                                    CosmeticHostPayload()
                                } else {
                                    scopedCosmeticHostResolver?.invoke(host, effectiveContext, incognito)
                                        ?: cosmeticHostResolver(host)
                                }
                                runCatching {
                                    p.postMessage(
                                        JSONObject().apply {
                                            put("type", "cosmetic_rules")
                                            put("requestId", requestId)
                                            put("tabId", tabId)
                                            put("frameId", frameId)
                                            put("css", payload.css)
                                            put("procedural", payload.proceduralJson)
                                        },
                                    )
                                }
                                return
                            }
                            if (msgType == "cookies_result") {
                                val reqId = obj.optInt("requestId", -1)
                                pendingCookieCallbacks.remove(reqId)?.let { cb ->
                                    mainHandler.post { cb(obj) }
                                }
                                return
                            }
                            if (msgType == "autoconsent_acted") {
                                if (isDebug) {
                                    val method = obj.optString("method")
                                    val cmp = obj.optString("cmp")
                                    android.util.Log.d("EtchedAutoconsent", "acted method=$method cmp=$cmp")
                                }
                                return
                            }
                            if (msgType == "cookie_banner_click") {
                                cookieBannerClicks.reported(
                                    message = obj.optString("event"),
                                    sourceOrigin = obj.optString("url"),
                                )
                                return
                            }
                            if (msgType == "blocked") {
                                val url = obj.optString("url")
                                val host = obj.optString("host").ifBlank { UrlParser.displayHost(url) }
                                val pageUrl = obj.optString("pageUrl").trim()
                                val incognito = obj.optBoolean("incognito", false)
                                val rule = obj.optString("rule")
                                val cat = when (obj.optString("category")) {
                                    "AD" -> BlockedRequestCategory.AD
                                    "CUSTOM" -> BlockedRequestCategory.CUSTOM_RULE
                                    else -> BlockedRequestCategory.TRACKER
                                }
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito) ?: return
                                recordBlockedEvent(
                                    matchedWrapper.tabId,
                                    BlockedRequestEvent(url, host, cat, rule, System.currentTimeMillis()),
                                )
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (shieldPort === p) {
                                shieldPort = null
                                failAllPendingCookies()
                            }
                        }
                    })
                    pendingFilterPayloads.forEach { payload ->
                        runCatching { port.postMessage(payload) }
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "profile_allowlist")
                                put("allowlist", JSONArray(profileAllowlistedHosts[activeAllowlistContextId].orEmpty().toList()))
                            },
                        )
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "private_allowlist")
                                put("allowlist", JSONArray(privateAllowlistedHosts.toList()))
                            },
                        )
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "autoconsent_config")
                                put("enabled", cookieBannerMode != com.etched.browser.engineapi.CookieBannerMode.OFF)
                                put("mode", cookieBannerMode.storageValue)
                                put("sitesOff", JSONArray(cookieBannerSitesOff.toList()))
                                put("privateSitesOff", JSONArray(privateCookieBannerSitesOff.toList()))
                            },
                        )
                    }
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "cosmetic_config")
                                put("enabled", cosmeticFiltersEnabled)
                            },
                        )
                    }
                }
            },
            "etched_shield",
        )
    }

    fun attachDevToolsMessageDelegate(ext: WebExtension) {
        if (wiredDevToolsExtension === ext) return
        wiredDevToolsExtension = ext
        ext.setMessageDelegate(
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    devToolsPort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, p: WebExtension.Port) {
                            val obj = message as? JSONObject ?: return
                            val msgType = obj.optString("type")
                            if (msgType == "devtools_eval_result" ||
                                msgType == "devtools_dom_result" ||
                                msgType == "devtools_storage_result" ||
                                msgType == "devtools_source_result"
                            ) {
                                val reqId = obj.optInt("requestId", -1)
                                pendingDevToolsCallbacks.remove(reqId)?.let { cb ->
                                    mainHandler.post { cb(obj) }
                                }
                                return
                            }
                            if (!devToolsEnabled) return
                            if (msgType == "devtools_console") {
                                val pageUrl = obj.optString("pageUrl").trim()
                                val incognito = obj.optBoolean("incognito", false)
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito) ?: return
                                devToolsConsoleSink?.invoke(
                                    DevToolsConsoleEvent(
                                        tabId = matchedWrapper.tabId,
                                        level = DevToolsConsoleLevel.fromPageKey(obj.optString("level")),
                                        message = obj.optString("message"),
                                        source = obj.optString("source"),
                                        line = obj.optInt("line", 0),
                                        timestampMs = System.currentTimeMillis(),
                                    ),
                                )
                                return
                            }
                            if (msgType == "devtools_net") {
                                val url = obj.optString("u")
                                if (url.isEmpty()) return
                                val pageUrl = obj.optString("pageUrl").trim()
                                val incognito = obj.optBoolean("incognito", false)
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito) ?: return
                                fun pairs(arr: JSONArray?): List<Pair<String, String>> {
                                    if (arr == null) return emptyList()
                                    val out = ArrayList<Pair<String, String>>(arr.length())
                                    for (i in 0 until arr.length()) {
                                        val p2 = arr.optJSONArray(i) ?: continue
                                        out.add(p2.optString(0) to p2.optString(1))
                                    }
                                    return out
                                }
                                devToolsNetworkSink?.invoke(
                                    DevToolsNetworkEvent(
                                        tabId = matchedWrapper.tabId,
                                        method = obj.optString("mt", "GET"),
                                        url = url,
                                        type = obj.optString("t", "other"),
                                        status = obj.optInt("st", 0),
                                        statusText = obj.optString("stx"),
                                        durationMs = obj.optLong("ms", 0L),
                                        sizeBytes = obj.optLong("sz", -1L),
                                        fromCache = obj.optBoolean("cache", false),
                                        error = obj.optString("err"),
                                        requestHeaders = pairs(obj.optJSONArray("rq")),
                                        responseHeaders = pairs(obj.optJSONArray("rs")),
                                        isMainFrameNavigation = obj.optBoolean("nav", false),
                                        timestampMs = System.currentTimeMillis(),
                                    ),
                                )
                                return
                            }
                            if (msgType == "devtools_pick") {
                                val pageUrl = obj.optString("pageUrl").trim()
                                val incognito = obj.optBoolean("incognito", false)
                                val matchedWrapper = findSessionForShieldEvent(pageUrl, incognito) ?: return
                                val arr = obj.optJSONArray("path") ?: return
                                val path = List(arr.length()) { arr.optInt(it) }
                                devToolsPickSink?.invoke(matchedWrapper.tabId, path)
                                return
                            }
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (devToolsPort === p) {
                                devToolsPort = null
                                failAllPendingDevTools()
                            }
                        }
                    })
                    runCatching {
                        port.postMessage(
                            JSONObject().apply {
                                put("type", "devtools_config")
                                put("enabled", devToolsEnabled)
                            },
                        )
                    }
                }
            },
            "etched_devtools",
        )
    }
}
