// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

enum class WebAppDisplayMode(val raw: String) {
    FULLSCREEN("fullscreen"),
    STANDALONE("standalone"),
    MINIMAL_UI("minimal-ui"),
    BROWSER("browser"),
    ;

    val isAppEligible: Boolean
        get() = this != BROWSER

    companion object {
        fun fromRaw(raw: String?): WebAppDisplayMode = when (raw?.trim()?.lowercase()) {
            "fullscreen" -> FULLSCREEN
            "standalone" -> STANDALONE
            "minimal-ui" -> MINIMAL_UI
            "browser" -> BROWSER
            else -> BROWSER
        }
    }
}

enum class WebAppOrientation(val raw: String) {
    ANY("any"),
    NATURAL("natural"),
    PORTRAIT("portrait"),
    LANDSCAPE("landscape"),
    ;

    companion object {
        fun fromRaw(raw: String?): WebAppOrientation = when (raw?.trim()?.lowercase()) {
            "portrait", "portrait-primary", "portrait-secondary" -> PORTRAIT
            "landscape", "landscape-primary", "landscape-secondary" -> LANDSCAPE
            "natural" -> NATURAL
            else -> ANY
        }
    }
}

data class WebAppIconCandidate(
    val url: String,
    val sizePx: Int,
    val type: String?,
    val isMaskable: Boolean,
)

data class ValidatedWebAppManifest(
    val name: String,
    val shortName: String,
    val startUrl: String,
    val scope: String,
    val origin: String,
    val display: WebAppDisplayMode,
    val orientation: WebAppOrientation,
    val themeColorArgb: Int?,
    val backgroundColorArgb: Int?,
    val icons: List<WebAppIconCandidate>,
) {
    val isInstallable: Boolean
        get() = display.isAppEligible && name.isNotBlank() && startUrl.isNotBlank() && origin.isNotBlank()
}

data class WebAppRecord(
    val id: String,
    val profileId: String = DEFAULT_PROFILE_ID,
    val name: String,
    val shortName: String,
    val startUrl: String,
    val scope: String,
    val origin: String,
    val display: WebAppDisplayMode = WebAppDisplayMode.STANDALONE,
    val orientation: WebAppOrientation = WebAppOrientation.ANY,
    val themeColorArgb: Int? = null,
    val backgroundColorArgb: Int? = null,
    val iconPath: String = "",
    val createdAtMs: Long = 0L,
    val lastLaunchedAtMs: Long = 0L,
    /** True when created as a user-defined Site Shortcut (uses minimal top strip + allowed-domain bounds). */
    val isSiteShortcut: Boolean = false,
    /** Canonical ACE ASCII allowed domains (navigation limit, not a sandbox). */
    val allowedDomains: List<String> = emptyList(),
    /** Whether subdomains of each entry in [allowedDomains] are allowed. */
    val allowSubdomains: Boolean = true,
)
