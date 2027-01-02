// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.engineapi

enum class DevToolsConsoleLevel(val key: String) {
    LOG("log"),
    INFO("info"),
    WARN("warn"),
    ERROR("error"),
    DEBUG("debug"),
    INPUT("input"),
    RESULT("result");

    companion object {
        fun fromPageKey(key: String?): DevToolsConsoleLevel = when (key) {
            "info" -> INFO
            "warn" -> WARN
            "error" -> ERROR
            "debug" -> DEBUG
            else -> LOG
        }
    }
}

data class DevToolsConsoleEvent(
    val tabId: String,
    val level: DevToolsConsoleLevel,
    val message: String,
    val source: String,
    val line: Int,
    val timestampMs: Long,
)

data class DevToolsNetworkEvent(
    val tabId: String,
    val method: String,
    val url: String,
    val type: String,
    val status: Int,
    val statusText: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val fromCache: Boolean,
    val error: String,
    val requestHeaders: List<Pair<String, String>>,
    val responseHeaders: List<Pair<String, String>>,
    val isMainFrameNavigation: Boolean,
    val timestampMs: Long,
)

data class DevToolsDomNodeSummary(
    val path: List<Int>,
    val tag: String,
    val id: String,
    val className: String,
    val childCount: Int,
    val textPreview: String,
)

data class DevToolsDomNodeDetail(
    val summary: DevToolsDomNodeSummary,
    val attributes: List<Pair<String, String>>,
    val ownText: String,
    val outerHtml: String,
    val styles: List<Pair<String, String>>,
    val width: Int,
    val height: Int,
)

data class DevToolsCookieEntry(
    val name: String,
    val value: String,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
)

data class DevToolsStorageSnapshot(
    val cookies: List<DevToolsCookieEntry>,
    val local: List<Pair<String, String>>,
    val session: List<Pair<String, String>>,
)

interface DevToolsController {
    fun setEnabled(enabled: Boolean)

    fun setEventSink(
        onConsole: (DevToolsConsoleEvent) -> Unit,
        onNetwork: (DevToolsNetworkEvent) -> Unit,
        onElementPicked: (tabId: String, path: List<Int>) -> Unit,
    )

    fun attachToTab(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
    )

    fun evalJs(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        expression: String,
        onResult: (ok: Boolean, output: String) -> Unit,
    )

    fun queryDom(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        op: String,
        path: List<Int>,
        name: String? = null,
        value: String? = null,
        onResult: (json: String?) -> Unit,
    )

    fun queryStorage(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        op: String,
        area: String,
        key: String? = null,
        value: String? = null,
        onResult: (DevToolsStorageSnapshot?) -> Unit,
    )

    fun querySource(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        onResult: (String?) -> Unit,
    )
}

object NoOpDevToolsController : DevToolsController {
    override fun setEnabled(enabled: Boolean) {}

    override fun setEventSink(
        onConsole: (DevToolsConsoleEvent) -> Unit,
        onNetwork: (DevToolsNetworkEvent) -> Unit,
        onElementPicked: (tabId: String, path: List<Int>) -> Unit,
    ) {}

    override fun attachToTab(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
    ) {}

    override fun evalJs(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        expression: String,
        onResult: (ok: Boolean, output: String) -> Unit,
    ) = onResult(false, "Developer tools unavailable")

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
    ) = onResult(null)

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
    ) = onResult(null)

    override fun querySource(
        tabId: String,
        url: String,
        isPrivate: Boolean,
        isDefaultProfile: Boolean,
        onResult: (String?) -> Unit,
    ) = onResult(null)
}
