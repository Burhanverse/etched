// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.NewTabBehavior
import com.etched.browser.browser.ThemeMode
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import com.etched.browser.engineapi.TrackingProtectionLevel
import java.security.MessageDigest

object SyncConstants {
    const val SCHEMA_VERSION = 1
    /** Deletion markers stay retained for 3 years so long-offline devices cannot resurrect deleted items. */
    const val TOMBSTONE_RETENTION_MS = 3L * 365 * 24 * 60 * 60 * 1000
    const val DEVICE_RETENTION_MS = 3L * 365 * 24 * 60 * 60 * 1000
    const val INBOX_RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    const val MASS_DELETE_MIN_ITEMS = 10
    const val MASS_DELETE_RATIO = 0.5
    const val MAX_OPEN_TABS = 500
    const val MAX_URL_LEN = 4_096
    const val MAX_TITLE_LEN = 256
    const val MAX_FOLDER_NAME_LEN = 128
    const val MAX_DEVICE_NAME_LEN = 48
    const val MAX_EXTENSIONS = 200
    const val MAX_EXT_ID_LEN = 128
    const val MAX_EXT_NAME_LEN = 96
}

object SyncIds {
    fun isAllowedSyncUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > SyncConstants.MAX_URL_LEN) return false
        if (trimmed.any { it < ' ' || it == '\u007F' }) return false
        val lower = trimmed.lowercase()
        val afterScheme = when {
            lower.startsWith("http://") -> trimmed.substring(7)
            lower.startsWith("https://") -> trimmed.substring(8)
            else -> return false
        }
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringAfterLast('@')
        return host.isNotBlank() && !host.any { it.isWhitespace() }
    }

    fun canonicalizeSyncUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val schemeSep = trimmed.indexOf("://")
        if (schemeSep <= 0) return trimmed
        val scheme = trimmed.substring(0, schemeSep).lowercase()
        val rest = trimmed.substring(schemeSep + 3)
        val pathStart = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (pathStart >= 0) rest.substring(0, pathStart) else rest
        val suffix = if (pathStart >= 0) rest.substring(pathStart) else "/"
        val normAuth = normalizeAuthority(scheme, authority)
        val normSuffix = if (suffix.startsWith("?") || suffix.startsWith("#")) "/$suffix" else suffix
        return "$scheme://$normAuth$normSuffix"
    }

    private fun normalizeAuthority(scheme: String, authority: String): String {
        val atIdx = authority.lastIndexOf('@')
        val userInfo = if (atIdx >= 0) authority.substring(0, atIdx + 1) else ""
        val hostPort = if (atIdx >= 0) authority.substring(atIdx + 1) else authority
        val (host, port) = if (hostPort.startsWith("[")) {
            val close = hostPort.indexOf(']')
            if (close > 0) {
                hostPort.substring(0, close + 1).lowercase() to hostPort.substring(close + 1)
            } else {
                hostPort.lowercase() to ""
            }
        } else {
            val colon = hostPort.lastIndexOf(':')
            if (colon > 0 && hostPort.indexOf(':') == colon) {
                hostPort.substring(0, colon).lowercase() to hostPort.substring(colon)
            } else {
                hostPort.lowercase() to ""
            }
        }
        val strippedPort = when {
            scheme == "http" && port == ":80" -> ""
            scheme == "https" && port == ":443" -> ""
            else -> port
        }
        return "$userInfo$host$strippedPort"
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xff
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
        }
        return sb.toString()
    }

    fun bookmarkSyncId(vaultId: String, rawUrl: String): String {
        val canonical = canonicalizeSyncUrl(rawUrl)
        return "bm_" + sha256Hex("$vaultId\u0000$canonical".toByteArray(Charsets.UTF_8)).take(32)
    }

    fun folderSyncIdFromPath(vaultId: String, fullPath: String): String {
        val clean = fullPath.trim().lowercase()
        return "fld_" + sha256Hex("$vaultId\u0000$clean".toByteArray(Charsets.UTF_8)).take(32)
    }

    fun folderSyncIdFromName(vaultId: String, name: String): String =
        folderSyncIdFromPath(vaultId, "root/${name.trim().lowercase()}")

    fun shortcutSyncId(vaultId: String, rawUrl: String): String {
        val canonical = canonicalizeSyncUrl(rawUrl)
        return "sc_" + sha256Hex("$vaultId\u0000$canonical".toByteArray(Charsets.UTF_8)).take(32)
    }

    fun historySyncId(vaultId: String, rawUrl: String): String {
        val canonical = canonicalizeSyncUrl(rawUrl)
        return "hist_" + sha256Hex("$vaultId\u0000$canonical".toByteArray(Charsets.UTF_8)).take(32)
    }

    private const val HEX = "0123456789abcdef"
}

data class SyncBookmarkFolder(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val orderKey: String = FractionalOrderKey.initial(0),
    val updatedAt: HlcTimestamp,
    val deleted: Boolean = false,
)

data class SyncBookmark(
    val id: String,
    val url: String,
    val title: String,
    val folderId: String? = null,
    val orderKey: String = FractionalOrderKey.initial(0),
    val createdAtMs: Long = 0L,
    val updatedAt: HlcTimestamp,
    val deleted: Boolean = false,
)

data class SyncShortcut(
    val id: String,
    val url: String,
    val title: String,
    val colorArgb: Int? = null,
    val orderKey: String = FractionalOrderKey.initial(0),
    val createdAtMs: Long = 0L,
    val updatedAt: HlcTimestamp,
    val deleted: Boolean = false,
)

data class SyncHistoryEntry(
    val url: String,
    val title: String,
    val visitedAtMs: Long,
    val visitCount: Int = 1,
    val updatedAt: HlcTimestamp,
    val deleted: Boolean = false,
    val syncId: String = "",
) {
    fun stableKey(): String = syncId.ifBlank { SyncIds.canonicalizeSyncUrl(url) }
}

data class SyncHistoryClear(
    val id: String,
    val clearedBeforeMs: Long,
    val clearedAt: HlcTimestamp,
)

data class SyncSettingChange(
    val key: String,
    val value: String,
    val group: String? = null,
    val updatedAt: HlcTimestamp,
)

data class SyncOpenTab(
    val url: String,
    val title: String,
    val lastActiveMs: Long,
)

data class SyncSentTab(
    val id: String,
    val targetDeviceId: String,
    val fromDeviceId: String,
    val fromDeviceName: String,
    val url: String,
    val title: String,
    val sentAtMs: Long,
    val expiresAtMs: Long,
)

data class SyncDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val lastSeenMs: Long,
    val schemaVersion: Int = SyncConstants.SCHEMA_VERSION,
)

data class SyncToggles(
    val bookmarks: Boolean = true,
    val shortcuts: Boolean = true,
    val settings: Boolean = true,
    val history: Boolean = false,
    val openTabs: Boolean = false,
    val autoSync: Boolean = true,
)

data class SyncExtensionEntry(
    val id: String,
    val name: String,
    val amoListingUrl: String,
)

data class RestoreDeviceCandidate(
    val deviceId: String,
    val deviceName: String,
    val lastSeenMs: Long,
    val maxSeq: Long,
    val deviceIdHash: String? = null,
    val installId: String? = null,
    val syncToggles: SyncToggles? = null,
    val lastTabs: List<SyncOpenTab> = emptyList(),
    val extensions: List<SyncExtensionEntry> = emptyList(),
    val isCurrentPhoneMatch: Boolean = false,
    val hasFullBackup: Boolean = false,
    val backedUpAtMs: Long = 0L,
    val profileCount: Int = 0,
)

data class RestoreDevicePrompt(
    val vaultId: String,
    val folderName: String,
    val matchedCandidate: RestoreDeviceCandidate? = null,
    val candidates: List<RestoreDeviceCandidate> = emptyList(),
    val bookmarkCount: Int = 0,
    val historyCount: Int = 0,
    val tabCount: Int = 0,
    val lastSyncMs: Long = 0L,
    val hasFullBackup: Boolean = false,
    val backedUpAtMs: Long = 0L,
    val isRestoring: Boolean = false,
    val error: String? = null,
)

/**
 * Strict AMO-only policy for syncing and restoring user-installed extensions.
 * Rejects non-HTTPS URLs, foreign hosts, embedded credentials, and invalid slugs.
 */
object SyncAmoPolicy {
    private val SLUG_REGEX = Regex("^[a-zA-Z0-9._-]+$")

    fun isAllowedAmoListingUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 512) return false
        if (!trimmed.startsWith("https://addons.mozilla.org/")) return false
        val rest = trimmed.removePrefix("https://addons.mozilla.org/")
        if (rest.contains('?') || rest.contains('#') || rest.contains('@') || rest.contains('\\')) return false
        val parts = rest.split('/').filter { it.isNotEmpty() }
        val addonIdx = parts.indexOf("addon")
        return addonIdx >= 0 && addonIdx + 1 < parts.size && SLUG_REGEX.matches(parts[addonIdx + 1])
    }

    fun extractSlug(amoListingUrl: String): String? {
        if (!isAllowedAmoListingUrl(amoListingUrl)) return null
        val rest = amoListingUrl.trim().removePrefix("https://addons.mozilla.org/")
        val parts = rest.split('/').filter { it.isNotEmpty() }
        val addonIdx = parts.indexOf("addon")
        return if (addonIdx >= 0 && addonIdx + 1 < parts.size) parts[addonIdx + 1] else null
    }

    fun deriveAmoInstallUrl(amoListingUrl: String): String? {
        val slug = extractSlug(amoListingUrl) ?: return null
        return "https://addons.mozilla.org/firefox/downloads/latest/$slug/latest.xpi"
    }
}

data class SyncLocalSnapshot(
    val folders: List<SyncBookmarkFolder> = emptyList(),
    val bookmarks: List<SyncBookmark> = emptyList(),
    val shortcuts: List<SyncShortcut> = emptyList(),
    val history: List<SyncHistoryEntry> = emptyList(),
    val historyClears: List<SyncHistoryClear> = emptyList(),
    val settings: Map<String, SyncSettingChange> = emptyMap(),
    val openTabs: List<SyncOpenTab> = emptyList(),
    val outbox: List<SyncSentTab> = emptyList(),
)

data class SyncMergeState(
    val hasEverSynced: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncedBookmarkIds: Set<String> = emptySet(),
    val lastSyncedFolderIds: Set<String> = emptySet(),
    val lastSyncedShortcutIds: Set<String> = emptySet(),
    val lastSyncedHistoryUrls: Set<String> = emptySet(),
)

/**
 * Strict allowlist for synced settings. Device-specific visual/hardware preferences
 * (glass intensity, toolbar position, edge-to-edge, download location, updater,
 * text zoom, Material You) are excluded. Dependent settings are grouped atomically.
 */
object SyncSettingsPolicy {
    const val GROUP_SEARCH_ENGINE = "search_engine"
    const val GROUP_DOH = "doh"

    private val SEARCH_GROUP_KEYS = setOf(
        "searchEngineId",
        "privateSearchEngineId",
        "customSearchName",
        "customSearchUrlTemplate",
        "customSuggestUrlTemplate",
    )

    private val DOH_GROUP_KEYS = setOf(
        "dohMode",
        "dohProvider",
        "dohCustomUrl",
    )

    val ALLOWED_KEYS: Set<String> = setOf(
        "themeMode",
        "forceDarkWeb",
        "accentIndex",
        "matchActiveTabColors",
        "statusBarFollowsPage",
        "searchSuggestionsEnabled",
        "remoteSuggestionsEnabled",
        "historySuggestionsEnabled",
        "bookmarkSuggestionsEnabled",
        "openTabSuggestionsEnabled",
        "inlineAutocompleteEnabled",
        "privateTabRemoteSuggestionsEnabled",
        "trackingProtection",
        "cookieBlockingPolicy",
        "httpsOnly",
        "gpcEnabled",
        "fingerprintingProtectionEnabled",
        "webrtcProtectionEnabled",
        "fissionEnabled",
        "strictCertificatesEnabled",
        "appLockEnabled",
        "appLockTimeoutSeconds",
        "screenshotBlockingEnabled",
        "incognitoKeyboardEnabled",
        "clipboardAutoClearSeconds",
        "clearOnExitEnabled",
        "clearOnExitHistory",
        "clearOnExitCookies",
        "clearOnExitCache",
        "clearOnExitTabs",
        "linkCleaningEnabled",
        "popupBlockingEnabled",
        "homepageShortcutsEnabled",
        "homepageRecentClosedEnabled",
        "homepageShortcutsRows",
        "homepageFillMostVisited",
        "homepageShortcutsFirst",
        "homepageRecentClosedCount",
        "homepageWeatherEnabled",
        "homepageWeatherUseLocation",
        "homepageWeatherCity",
        "homepageWeatherLat",
        "homepageWeatherLon",
        "homepageWeatherUnits",
        "homepageWeatherStyle",
        "homepageWeatherShowCondition",
        "homepageWeatherShowTemp",
        "homepageWeatherShowHighLow",
        "homepageWeatherShowFeelsLike",
        "homepageWeatherShowRain",
        "newTabBehavior",
        "restoreTabsOnLaunch",
        "archiveAfterHours",
        "closedTabHistoryLimit",
        "undoCloseWindowSeconds",
        "desktopByDefault",
        "appLinksMode",
        "translationOfferEnabled",
        "translationDefaultProvider",
        "translationTargetLanguage",
        "commandSheetLayoutJson",
        "panelsDrawerOrder",
        "panelsDrawerHidden",
        "amoledBlack",
    ) + SEARCH_GROUP_KEYS + DOH_GROUP_KEYS

    fun isAllowedKey(key: String): Boolean = key in ALLOWED_KEYS

    fun groupFor(key: String): String? = when (key) {
        in SEARCH_GROUP_KEYS -> GROUP_SEARCH_ENGINE
        in DOH_GROUP_KEYS -> GROUP_DOH
        else -> null
    }

    fun keysInGroup(group: String): Set<String> = when (group) {
        GROUP_SEARCH_ENGINE -> SEARCH_GROUP_KEYS
        GROUP_DOH -> DOH_GROUP_KEYS
        else -> emptySet()
    }

    fun validateValue(key: String, value: String): Boolean {
        if (!isAllowedKey(key) || value.length > 1024) return false
        return when (key) {
            "themeMode" -> ThemeMode.entries.any { it.name == value }
            "newTabBehavior" -> NewTabBehavior.entries.any { it.name == value }
            "trackingProtection" -> TrackingProtectionLevel.entries.any { it.name == value }
            "cookieBlockingPolicy" -> CookieBlockingPolicy.entries.any { it.name == value }
            "appLinksMode" -> com.etched.browser.engineapi.AppLinksMode.entries.any { it.name == value }
            "dohMode" -> DohMode.entries.any { it.name == value }
            "dohProvider" -> DohProvider.entries.any { it.name == value }
            "dohCustomUrl" -> value.isEmpty() || (SyncIds.isAllowedSyncUrl(value) && value.lowercase().startsWith("https://"))
            "searchEngineId" -> value.length in 1..32 && value.all { it.isLetterOrDigit() || it == '_' || it == '-' }
            "privateSearchEngineId" -> value.isEmpty() || (value.length in 1..32 && value.all { it.isLetterOrDigit() || it == '_' || it == '-' })
            "customSearchName" -> value.length <= 64
            "customSearchUrlTemplate", "customSuggestUrlTemplate" ->
                value.isEmpty() || (SyncIds.isAllowedSyncUrl(value) && value.contains("{searchTerms}"))
            "accentIndex" -> value.toIntOrNull()?.let { it in 0..32 } == true
            "homepageShortcutsRows" -> value.toIntOrNull()?.let { it in 1..3 } == true
            "homepageRecentClosedCount" -> value.toIntOrNull()?.let { it in 1..8 } == true
            "homepageWeatherCity" -> value.length <= 120
            "homepageWeatherLat" -> value.isEmpty() || value.toDoubleOrNull()?.let { it in -90.0..90.0 } == true
            "homepageWeatherLon" -> value.isEmpty() || value.toDoubleOrNull()?.let { it in -180.0..180.0 } == true
            "homepageWeatherUnits" -> com.etched.browser.browser.weather.WeatherUnits.entries.any { it.name == value }
            "homepageWeatherStyle" -> com.etched.browser.browser.weather.WeatherWidgetStyle.entries.any { it.name == value }
            "archiveAfterHours" -> value.toIntOrNull()?.let { it in 1..720 } == true
            "closedTabHistoryLimit" -> value.toIntOrNull()?.let { it in 5..100 } == true
            "undoCloseWindowSeconds" -> value.toIntOrNull()?.let { it in 0..30 } == true
            "translationDefaultProvider" -> value == "on_device" || value == "yandex"
            "translationTargetLanguage" -> value.length <= 16 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
            "commandSheetLayoutJson" -> value.length <= 4096
            "appLockTimeoutSeconds" -> value.toIntOrNull()?.let { it in com.etched.browser.browser.DevicePrivacyPolicy.APP_LOCK_TIMEOUT_OPTIONS } == true
            "clipboardAutoClearSeconds" -> value.toIntOrNull()?.let { it in com.etched.browser.browser.DevicePrivacyPolicy.CLIPBOARD_CLEAR_OPTIONS } == true
            "panelsDrawerOrder" -> com.etched.browser.browser.PanelsDrawerConfig.isValidOrderValue(value)
            "panelsDrawerHidden" -> com.etched.browser.browser.PanelsDrawerConfig.isValidHiddenValue(value)
            else -> value == "true" || value == "false"
        }
    }

    fun readSettingValue(settings: BrowserSettings, key: String): String? = when (key) {
        "themeMode" -> if (settings.themeMode == ThemeMode.BLACK) ThemeMode.DARK.name else settings.themeMode.name
        "amoledBlack" -> (settings.themeMode == ThemeMode.BLACK).toString()
        "forceDarkWeb" -> settings.forceDarkWeb.toString()
        "accentIndex" -> settings.accentIndex.toString()
        "matchActiveTabColors" -> settings.matchActiveTabColors.toString()
        "statusBarFollowsPage" -> settings.statusBarFollowsPage.toString()
        "searchEngineId" -> settings.searchEngineId
        "privateSearchEngineId" -> settings.privateSearchEngineId
        "customSearchName" -> settings.customSearchName
        "customSearchUrlTemplate" -> settings.customSearchUrlTemplate
        "customSuggestUrlTemplate" -> settings.customSuggestUrlTemplate
        "searchSuggestionsEnabled" -> settings.searchSuggestionsEnabled.toString()
        "remoteSuggestionsEnabled" -> settings.remoteSuggestionsEnabled.toString()
        "historySuggestionsEnabled" -> settings.historySuggestionsEnabled.toString()
        "bookmarkSuggestionsEnabled" -> settings.bookmarkSuggestionsEnabled.toString()
        "openTabSuggestionsEnabled" -> settings.openTabSuggestionsEnabled.toString()
        "inlineAutocompleteEnabled" -> settings.inlineAutocompleteEnabled.toString()
        "privateTabRemoteSuggestionsEnabled" -> settings.privateTabRemoteSuggestionsEnabled.toString()
        "trackingProtection" -> settings.trackingProtection.name
        "cookieBlockingPolicy" -> settings.cookieBlockingPolicy.name
        "dohMode" -> settings.dohMode.name
        "dohProvider" -> settings.dohProvider.name
        "dohCustomUrl" -> settings.dohCustomUrl
        "httpsOnly" -> settings.httpsOnly.toString()
        "gpcEnabled" -> settings.gpcEnabled.toString()
        "fingerprintingProtectionEnabled" -> settings.fingerprintingProtectionEnabled.toString()
        "webrtcProtectionEnabled" -> settings.webrtcProtectionEnabled.toString()
        "fissionEnabled" -> settings.fissionEnabled.toString()
        "strictCertificatesEnabled" -> settings.strictCertificatesEnabled.toString()
        "appLockEnabled" -> settings.appLockEnabled.toString()
        "appLockTimeoutSeconds" -> settings.appLockTimeoutSeconds.toString()
        "screenshotBlockingEnabled" -> settings.screenshotBlockingEnabled.toString()
        "incognitoKeyboardEnabled" -> settings.incognitoKeyboardEnabled.toString()
        "clipboardAutoClearSeconds" -> settings.clipboardAutoClearSeconds.toString()
        "clearOnExitEnabled" -> settings.clearOnExitEnabled.toString()
        "clearOnExitHistory" -> settings.clearOnExitHistory.toString()
        "clearOnExitCookies" -> settings.clearOnExitCookies.toString()
        "clearOnExitCache" -> settings.clearOnExitCache.toString()
        "clearOnExitTabs" -> settings.clearOnExitTabs.toString()
        "linkCleaningEnabled" -> settings.linkCleaningEnabled.toString()
        "popupBlockingEnabled" -> settings.popupBlockingEnabled.toString()
        "homepageShortcutsEnabled" -> settings.homepageShortcutsEnabled.toString()
        "homepageRecentClosedEnabled" -> settings.homepageRecentClosedEnabled.toString()
        "homepageShortcutsRows" -> settings.homepageShortcutsRows.toString()
        "homepageFillMostVisited" -> settings.homepageFillMostVisited.toString()
        "homepageShortcutsFirst" -> settings.homepageShortcutsFirst.toString()
        "homepageRecentClosedCount" -> settings.homepageRecentClosedCount.toString()
        "homepageWeatherEnabled" -> settings.homepageWeatherEnabled.toString()
        "homepageWeatherUseLocation" -> settings.homepageWeatherUseLocation.toString()
        "homepageWeatherCity" -> settings.homepageWeatherCity
        "homepageWeatherLat" -> settings.homepageWeatherLat?.toString().orEmpty()
        "homepageWeatherLon" -> settings.homepageWeatherLon?.toString().orEmpty()
        "homepageWeatherUnits" -> settings.homepageWeatherUnits.name
        "homepageWeatherStyle" -> settings.homepageWeatherStyle.name
        "homepageWeatherShowCondition" -> settings.homepageWeatherShowCondition.toString()
        "homepageWeatherShowTemp" -> settings.homepageWeatherShowTemp.toString()
        "homepageWeatherShowHighLow" -> settings.homepageWeatherShowHighLow.toString()
        "homepageWeatherShowFeelsLike" -> settings.homepageWeatherShowFeelsLike.toString()
        "homepageWeatherShowRain" -> settings.homepageWeatherShowRain.toString()
        "newTabBehavior" -> settings.newTabBehavior.name
        "restoreTabsOnLaunch" -> settings.restoreTabsOnLaunch.toString()
        "archiveAfterHours" -> settings.archiveAfterHours.toString()
        "closedTabHistoryLimit" -> settings.closedTabHistoryLimit.toString()
        "undoCloseWindowSeconds" -> settings.undoCloseWindowSeconds.toString()
        "desktopByDefault" -> settings.desktopByDefault.toString()
        "translationOfferEnabled" -> settings.translationOfferEnabled.toString()
        "translationDefaultProvider" -> settings.translationDefaultProvider
        "translationTargetLanguage" -> settings.translationTargetLanguage
        "commandSheetLayoutJson" -> settings.commandSheetLayoutJson
        "panelsDrawerOrder" -> settings.panelsDrawerOrder
        "panelsDrawerHidden" -> settings.panelsDrawerHidden
        else -> null
    }

    /**
     * Emits only settings (and whole dependent groups) explicitly modified by the user.
     */
    fun extractChangedSettings(
        settings: BrowserSettings,
        userChangedClocks: Map<String, HlcTimestamp>,
    ): Map<String, SyncSettingChange> {
        val out = LinkedHashMap<String, SyncSettingChange>()
        val activeGroups = LinkedHashMap<String, HlcTimestamp>()
        for ((key, ts) in userChangedClocks) {
            if (!isAllowedKey(key)) continue
            val grp = groupFor(key)
            if (grp != null) {
                val prev = activeGroups[grp]
                if (prev == null || ts > prev) activeGroups[grp] = ts
            } else {
                val value = readSettingValue(settings, key) ?: continue
                if (validateValue(key, value)) {
                    out[key] = SyncSettingChange(key = key, value = value, group = null, updatedAt = ts)
                }
            }
        }
        for ((grp, ts) in activeGroups) {
            for (k in keysInGroup(grp)) {
                val value = readSettingValue(settings, k) ?: continue
                if (validateValue(k, value)) {
                    out[k] = SyncSettingChange(key = k, value = value, group = grp, updatedAt = ts)
                }
            }
        }
        return out
    }

    fun applyMergedSettings(
        current: BrowserSettings,
        merged: Map<String, SyncSettingChange>,
    ): BrowserSettings {
        var next = current
        val amoledBlack = merged["amoledBlack"]?.value?.toBooleanStrictOrNull()
        for ((key, change) in merged) {
            if (!validateValue(key, change.value)) continue
            next = applyOne(next, key, change.value)
        }
        if (amoledBlack == true && next.themeMode == ThemeMode.DARK) {
            next = next.copy(themeMode = ThemeMode.BLACK)
        } else if (amoledBlack == false && next.themeMode == ThemeMode.BLACK) {
            next = next.copy(themeMode = ThemeMode.DARK)
        }
        return next
    }

    private fun applyOne(s: BrowserSettings, key: String, v: String): BrowserSettings = when (key) {
        "themeMode" -> s.copy(themeMode = ThemeMode.entries.firstOrNull { it.name == v } ?: ThemeMode.DARK)
        "amoledBlack" -> s
        "forceDarkWeb" -> s.copy(forceDarkWeb = v.toBoolean())
        "accentIndex" -> s.copy(accentIndex = v.toInt())
        "matchActiveTabColors" -> s.copy(matchActiveTabColors = v.toBoolean())
        "statusBarFollowsPage" -> s.copy(statusBarFollowsPage = v.toBoolean())
        "searchEngineId" -> s.copy(searchEngineId = v)
        "privateSearchEngineId" -> s.copy(privateSearchEngineId = v)
        "customSearchName" -> s.copy(customSearchName = v)
        "customSearchUrlTemplate" -> s.copy(customSearchUrlTemplate = v)
        "customSuggestUrlTemplate" -> s.copy(customSuggestUrlTemplate = v)
        "searchSuggestionsEnabled" -> s.copy(searchSuggestionsEnabled = v.toBoolean())
        "remoteSuggestionsEnabled" -> s.copy(remoteSuggestionsEnabled = v.toBoolean())
        "historySuggestionsEnabled" -> s.copy(historySuggestionsEnabled = v.toBoolean())
        "bookmarkSuggestionsEnabled" -> s.copy(bookmarkSuggestionsEnabled = v.toBoolean())
        "openTabSuggestionsEnabled" -> s.copy(openTabSuggestionsEnabled = v.toBoolean())
        "inlineAutocompleteEnabled" -> s.copy(inlineAutocompleteEnabled = v.toBoolean())
        "privateTabRemoteSuggestionsEnabled" -> s.copy(privateTabRemoteSuggestionsEnabled = v.toBoolean())
        "trackingProtection" -> s.copy(trackingProtection = TrackingProtectionLevel.valueOf(v))
        "cookieBlockingPolicy" -> s.copy(cookieBlockingPolicy = CookieBlockingPolicy.valueOf(v))
        "dohMode" -> s.copy(dohMode = DohMode.valueOf(v))
        "dohProvider" -> s.copy(dohProvider = DohProvider.valueOf(v))
        "dohCustomUrl" -> s.copy(dohCustomUrl = v)
        "httpsOnly" -> s.copy(httpsOnly = v.toBoolean())
        "gpcEnabled" -> s.copy(gpcEnabled = v.toBoolean())
        "fingerprintingProtectionEnabled" -> s.copy(fingerprintingProtectionEnabled = v.toBoolean())
        "webrtcProtectionEnabled" -> s.copy(webrtcProtectionEnabled = v.toBoolean())
        "fissionEnabled" -> s.copy(fissionEnabled = v.toBoolean())
        "strictCertificatesEnabled" -> s.copy(strictCertificatesEnabled = v.toBoolean())
        "appLockEnabled" -> s.copy(appLockEnabled = v.toBoolean())
        "appLockTimeoutSeconds" -> s.copy(appLockTimeoutSeconds = v.toInt())
        "screenshotBlockingEnabled" -> s.copy(screenshotBlockingEnabled = v.toBoolean())
        "incognitoKeyboardEnabled" -> s.copy(incognitoKeyboardEnabled = v.toBoolean())
        "clipboardAutoClearSeconds" -> s.copy(clipboardAutoClearSeconds = v.toInt())
        "clearOnExitEnabled" -> s.copy(clearOnExitEnabled = v.toBoolean())
        "clearOnExitHistory" -> s.copy(clearOnExitHistory = v.toBoolean())
        "clearOnExitCookies" -> s.copy(clearOnExitCookies = v.toBoolean())
        "clearOnExitCache" -> s.copy(clearOnExitCache = v.toBoolean())
        "clearOnExitTabs" -> s.copy(clearOnExitTabs = v.toBoolean())
        "linkCleaningEnabled" -> s.copy(linkCleaningEnabled = v.toBoolean())
        "popupBlockingEnabled" -> s.copy(popupBlockingEnabled = v.toBoolean())
        "homepageShortcutsEnabled" -> s.copy(homepageShortcutsEnabled = v.toBoolean())
        "homepageRecentClosedEnabled" -> s.copy(homepageRecentClosedEnabled = v.toBoolean())
        "homepageShortcutsRows" -> s.copy(homepageShortcutsRows = v.toInt())
        "homepageFillMostVisited" -> s.copy(homepageFillMostVisited = v.toBoolean())
        "homepageShortcutsFirst" -> s.copy(homepageShortcutsFirst = v.toBoolean())
        "homepageRecentClosedCount" -> s.copy(homepageRecentClosedCount = v.toInt())
        "homepageWeatherEnabled" -> s.copy(homepageWeatherEnabled = v.toBoolean())
        "homepageWeatherUseLocation" -> s.copy(homepageWeatherUseLocation = v.toBoolean())
        "homepageWeatherCity" -> s.copy(homepageWeatherCity = v.take(120))
        "homepageWeatherLat" -> s.copy(
            homepageWeatherLat = v.takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                ?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it) },
        )
        "homepageWeatherLon" -> s.copy(
            homepageWeatherLon = v.takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                ?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it) },
        )
        "homepageWeatherUnits" -> s.copy(
            homepageWeatherUnits = com.etched.browser.browser.weather.WeatherUnits.valueOf(v),
        )
        "homepageWeatherStyle" -> s.copy(
            homepageWeatherStyle = com.etched.browser.browser.weather.WeatherWidgetStyle.valueOf(v),
        )
        "homepageWeatherShowCondition" -> s.copy(homepageWeatherShowCondition = v.toBoolean())
        "homepageWeatherShowTemp" -> s.copy(homepageWeatherShowTemp = v.toBoolean())
        "homepageWeatherShowHighLow" -> s.copy(homepageWeatherShowHighLow = v.toBoolean())
        "homepageWeatherShowFeelsLike" -> s.copy(homepageWeatherShowFeelsLike = v.toBoolean())
        "homepageWeatherShowRain" -> s.copy(homepageWeatherShowRain = v.toBoolean())
        "newTabBehavior" -> s.copy(newTabBehavior = NewTabBehavior.valueOf(v))
        "restoreTabsOnLaunch" -> s.copy(restoreTabsOnLaunch = v.toBoolean())
        "archiveAfterHours" -> s.copy(archiveAfterHours = v.toInt())
        "closedTabHistoryLimit" -> s.copy(closedTabHistoryLimit = v.toInt())
        "undoCloseWindowSeconds" -> s.copy(undoCloseWindowSeconds = v.toInt())
        "desktopByDefault" -> s.copy(desktopByDefault = v.toBoolean())
        "appLinksMode" -> s.copy(appLinksMode = com.etched.browser.engineapi.AppLinksMode.valueOf(v))
        "translationOfferEnabled" -> s.copy(translationOfferEnabled = v.toBoolean())
        "translationDefaultProvider" -> s.copy(translationDefaultProvider = v)
        "translationTargetLanguage" -> s.copy(translationTargetLanguage = v)
        "commandSheetLayoutJson" -> s.copy(commandSheetLayoutJson = com.etched.browser.browser.CommandSheetLayout.decode(v).encode())
        "panelsDrawerOrder" -> {
            val cfg = com.etched.browser.browser.PanelsDrawerConfig.decode(v, s.panelsDrawerHidden, s.panelsDrawerLastPage)
            s.copy(panelsDrawerOrder = cfg.encodeOrder(), panelsDrawerLastPage = cfg.lastPage.id)
        }
        "panelsDrawerHidden" -> {
            val cfg = com.etched.browser.browser.PanelsDrawerConfig.decode(s.panelsDrawerOrder, v, s.panelsDrawerLastPage)
            s.copy(panelsDrawerHidden = cfg.encodeHidden(), panelsDrawerLastPage = cfg.lastPage.id)
        }
        else -> s
    }
}
