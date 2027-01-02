// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

const val DEFAULT_PROFILE_ID = "default"

object SessionContextPolicy {
    /**
     * Maps a profile context ID to GeckoView's `GeckoSessionSettings.Builder.contextId`.
     * Private tabs and the Default profile return `null` so they use Gecko's native default
     * storage context (matching stock Firefox and pre-profile cookies). Secondary profiles
     * return their non-empty context ID for isolated cookies/storage.
     */
    fun geckoSessionContextId(profileContextId: String?, isPrivate: Boolean): String? {
        if (isPrivate) return null
        val clean = profileContextId?.trim().orEmpty()
        if (clean.isEmpty() || clean == DEFAULT_PROFILE_ID) return null
        return clean
    }
}

data class ProfileInfo(
    val id: String,
    val name: String,
    val contextId: String,
    val colorIndex: Int = 0,
    val icon: String = "user",
    val emoji: String = "",
    val isDefault: Boolean = false,
    val createdAtMs: Long = 0L,
    val locked: Boolean = false,
)

data class TabRecord(
    val id: String,
    var url: String,
    var title: String,
    var lastActiveEpochMs: Long,
    var pinned: Boolean = false,
    var keepOpenFromArchive: Boolean = false,
    val isPrivate: Boolean = false,
    /** Per-tab desktop-site flag (persisted for non-private tabs only). */
    var desktopMode: Boolean = false,
    /** Owning profile ID (default = "default"; private tabs are never persisted). */
    val profileId: String = DEFAULT_PROFILE_ID,
    /** Owning Space ID inside [profileId] (null = default space). */
    var spaceId: String? = null,
    /** Optional folder ID inside [spaceId]. */
    var folderId: String? = null,
) {
    init {
        require(profileId.isNotBlank()) { "TabRecord.profileId must not be blank" }
    }
}

data class ClosedTabRecord(
    val record: TabRecord,
    val sessionState: String?,
    val closedAtEpochMs: Long,
)

data class ArchivedTabRecord(
    val id: String,
    val url: String,
    val title: String,
    val archivedAtEpochMs: Long,
    val profileId: String = DEFAULT_PROFILE_ID,
) {
    init {
        require(profileId.isNotBlank()) { "ArchivedTabRecord.profileId must not be blank" }
    }
}

enum class LoadProgressPhase {
    IDLE,
    LOADING,
    FINISHING,
    CANCELLING,
}

data class TabLoadProgress(
    val phase: LoadProgressPhase = LoadProgressPhase.IDLE,
    val progress: Int = 0,
    val generation: Long = 0L,
    val visible: Boolean = false,
    val startedAtMs: Long = 0L,
    val isBriefFinish: Boolean = false,
)

enum class PageLoadEventKind {
    SESSION_RESTORE_START,
    PAGE_START,
    PROGRESS_CHANGE,
    LOCATION_CHANGE,
    PAGE_STOP,
    LOAD_ERROR,
    DOWNLOAD_HANDOFF,
    CRASH_OR_KILL,
    STOP_REQUESTED,
}

data class PageLoadEvent(
    val kind: PageLoadEventKind,
    val url: String = "",
    val progress: Int = 0,
    val success: Boolean = true,
    val isSameDocument: Boolean = false,
    val isRedirect: Boolean = false,
)

data class TabRuntimeState(
    val tabId: String,
    val url: String = "about:blank",
    val title: String = "New Tab",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val loadProgress: TabLoadProgress = TabLoadProgress(),
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = true,
    val desktopMode: Boolean = false,
    val nightShade: Boolean = false,
    val zoomPercent: Int = 100,
    val isPrivate: Boolean = false,
    val isMediaPlaying: Boolean = false,
    val findCurrent: Int = 0,
    val findTotal: Int = 0,
    /** True when the last finder step wrapped around the document end. */
    val findWrapped: Boolean = false,
    val errorMessage: String? = null,
    /** True while DOM/media fullscreen is active (the only truly edge-to-edge state). */
    val isFullscreen: Boolean = false,
    /** True once the page has painted its first contentful frame (or is a blank/error surface). */
    val hasFirstContentfulPaint: Boolean = false,
)

data class ExtensionActionState(
    val title: String? = null,
    val badgeText: String? = null,
    val badgeBackgroundColor: Int? = null,
    val badgeTextColor: Int? = null,
    val enabled: Boolean = true,
    val isPageAction: Boolean = false,
)

data class ExtensionTabUpdate(
    val active: Boolean? = null,
    val pinned: Boolean? = null,
    val url: String? = null,
)

data class ExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val enabled: Boolean = true,
    val allowedInPrivate: Boolean = false,
    val pinned: Boolean = false,
    val optionsPageUrl: String? = null,
    val badgeText: String? = null,
    val hasAction: Boolean = false,
    val isBuiltIn: Boolean = false,
    val installError: String? = null,
    val baseUrl: String? = null,
    val openOptionsPageInTab: Boolean = true,
    val permissions: List<String> = emptyList(),
    val origins: List<String> = emptyList(),
    val optionalPermissions: List<String> = emptyList(),
    val grantedOptionalPermissions: List<String> = emptyList(),
    val amoListingUrl: String? = null,
    val actionTitle: String? = null,
    val badgeBackgroundColor: Int? = null,
    val badgeTextColor: Int? = null,
    val actionEnabled: Boolean = true,
    val hasPageAction: Boolean = false,
    val isLocal: Boolean = false,
    val isUnsigned: Boolean = false,
    val disabledBySignature: Boolean = false,
)

data class ExtensionInstallPrompt(
    val extensionId: String,
    val name: String,
    val version: String,
    val permissions: List<String>,
    val origins: List<String>,
    val kind: ExtensionPromptKind = ExtensionPromptKind.INSTALL,
    val creatorName: String? = null,
    val dataCollectionPermissions: List<String> = emptyList(),
    val onResult: (allow: Boolean, allowInPrivate: Boolean) -> Unit,
)

enum class TrackingProtectionLevel {
    OFF,
    STANDARD,
    STRICT,
}

enum class ClearDataOption {
    COOKIES,
    CACHE,
    SITE_DATA,
    HISTORY,
    SITE_SETTINGS,
}

enum class SitePermissionType(val label: String) {
    CAMERA("Camera"),
    MICROPHONE("Microphone"),
    LOCATION("Location"),
    NOTIFICATIONS("Notifications"),
}

data class SitePermissionRecord(
    val origin: String,
    val type: SitePermissionType,
    val allowed: Boolean,
)

data class SitePermissionPrompt(
    val origin: String,
    val types: List<SitePermissionType>,
    val onResult: (allow: Boolean) -> Unit,
)

data class SiteCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val hostOnly: Boolean = true,
    val expiresEpochSec: Long = 0L,
    val storeId: String = "",
)

object SiteCookiePolicy {
    fun removalUrl(pageUrl: String, cookie: SiteCookie): String? {
        val cleanDomain = cookie.domain.trim().removePrefix(".")
        if (cleanDomain.isEmpty() || cleanDomain.any { it.isWhitespace() || it == '/' || it == '@' }) {
            return null
        }
        val scheme = if (cookie.secure || pageUrl.startsWith("https://", ignoreCase = true)) "https" else "http"
        val cleanPath = cookie.path.trim().ifEmpty { "/" }.let { if (it.startsWith("/")) it else "/$it" }
        return "$scheme://$cleanDomain$cleanPath"
    }

    fun isInspectableHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}

data class BookmarkRecord(
    val url: String,
    val title: String,
    val createdAtEpochMs: Long,
    /** Folder name; empty = unsorted. Flat (one level), matching the import/export format. */
    val folder: String = "",
)

data class HistoryRecord(
    val url: String,
    val title: String,
    val visitedAtEpochMs: Long,
    /** Times this URL was visited — drives frecency ranking in the omnibox. */
    val visitCount: Int = 1,
)

data class DownloadRecord(
    val id: String,
    val fileName: String,
    val url: String,
    val bytesTotal: Long,
    val completed: Boolean,
)

data class LinkPeekRequest(
    val url: String,
    val title: String? = null,
    val linkText: String? = null,
    /** Image src for long-pressed images (ContextElement.srcUri); null for plain links. */
    val imageUri: String? = null,
    /** Gecko ContextElement.type (TYPE_IMAGE = 2 in GV 162); 0 = unknown/link. */
    val elementType: Int = 0,
    /** True when opened from another app's http/https VIEW intent as a temporary private preview. */
    val isExternalPreview: Boolean = false,
)

enum class CookieBlockingPolicy(val label: String) {
    ALLOW_ALL("Allow all cookies"),
    BLOCK_THIRD_PARTY_TRACKERS("Block 3rd-party trackers"),
    BLOCK_ALL_THIRD_PARTY("Block all 3rd-party"),
    ISOLATE_CROSS_SITE("Isolate cross-site (ETP)"),
    BLOCK_ALL("Block all cookies"),
}

enum class BlockedRequestCategory(val label: String) {
    AD("Ads"),
    TRACKER("Trackers"),
    COOKIE("Cookies"),
    FINGERPRINTER("Fingerprinting"),
    CUSTOM_RULE("Custom"),
}

data class BlockedRequestEvent(
    val url: String,
    val host: String,
    val category: BlockedRequestCategory,
    val rule: String,
    val timestampMs: Long,
)

data class PermissionRadarEvent(
    val origin: String,
    val type: SitePermissionType,
    val granted: Boolean,
    val timestampMs: Long,
)

data class RemoteFilterList(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val ruleCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null,
)

enum class CookieBannerMode(val storageValue: String, val label: String) {
    /** Answer "Reject all" (default). */
    DECLINE("decline", "Reject all"),

    /** Answer "Accept all". */
    ACCEPT("accept", "Accept all"),

    /** Leave cookie banners untouched. */
    OFF("off", "Off"),
    ;

    companion object {
        fun fromStorage(stored: String?, legacySwitch: Boolean?): CookieBannerMode =
            entries.firstOrNull { it.storageValue == stored }
                ?: if (legacySwitch == false) OFF else DECLINE
    }
}

enum class ShieldStatus(val label: String) {
    ON("On"),
    PARTIAL("Partial"),
    OFF("Off"),
}

data class ShieldSavedSnapshot(
    val easyListEnabled: Boolean = true,
    val easyPrivacyEnabled: Boolean = true,
    val cosmeticFiltersEnabled: Boolean = true,
    val cookieBannerMode: CookieBannerMode = CookieBannerMode.DECLINE,
    val enabledRemoteListIds: List<String> = emptyList(),
    val customRulesEnabled: Boolean = true,
    val linkCleaningEnabled: Boolean = true,
    val popupBlockingEnabled: Boolean = true,
) {
    fun hasAnyEnabled(): Boolean =
        easyListEnabled ||
            easyPrivacyEnabled ||
            cosmeticFiltersEnabled ||
            cookieBannerMode != CookieBannerMode.OFF ||
            enabledRemoteListIds.isNotEmpty() ||
            customRulesEnabled ||
            linkCleaningEnabled ||
            popupBlockingEnabled
}

data class FilterRuleConfig(
    val masterEnabled: Boolean = true,
    val easyListEnabled: Boolean = true,
    val easyPrivacyEnabled: Boolean = true,
    val autoconsentEnabled: Boolean = true,
    val cookieBannerMode: CookieBannerMode = if (autoconsentEnabled) CookieBannerMode.DECLINE else CookieBannerMode.OFF,
    val cookieBannerSitesOff: List<String> = emptyList(),
    val cookieBannerSitesOffByProfile: Map<String, List<String>> = emptyMap(),
    val cosmeticFiltersEnabled: Boolean = true,
    val customRulesEnabled: Boolean = true,
    val customRules: List<String> = emptyList(),
    val allowlistedSites: List<String> = emptyList(),
    val allowlistedSitesByProfile: Map<String, List<String>> = emptyMap(),
    val remoteLists: List<RemoteFilterList> = emptyList(),
    val savedSnapshot: ShieldSavedSnapshot? = null,
) {
    fun shieldStatus(linkCleaningEnabled: Boolean, popupBlockingEnabled: Boolean): ShieldStatus {
        val coreFlags = listOf(
            easyListEnabled,
            easyPrivacyEnabled,
            cosmeticFiltersEnabled,
            cookieBannerMode != CookieBannerMode.OFF && autoconsentEnabled,
            linkCleaningEnabled,
            popupBlockingEnabled,
        )
        val anyExtra = remoteLists.any { it.enabled } || (customRulesEnabled && customRules.isNotEmpty())
        if (!masterEnabled || (coreFlags.none { it } && !anyExtra)) return ShieldStatus.OFF
        return if (coreFlags.all { it }) ShieldStatus.ON else ShieldStatus.PARTIAL
    }

    /**
     * Toggles the Shield master switch without touching the separate Website Blocker state.
     * Turning off snapshots active Shield toggles; turning on restores that snapshot (or defaults
     * if no snapshot exists or the saved snapshot had every toggle off).
     */
    fun toggleMaster(
        enabled: Boolean,
        currentLinkCleaning: Boolean,
        currentPopupBlocking: Boolean,
    ): Pair<FilterRuleConfig, Pair<Boolean, Boolean>> {
        if (!enabled) {
            val snap = ShieldSavedSnapshot(
                easyListEnabled = easyListEnabled,
                easyPrivacyEnabled = easyPrivacyEnabled,
                cosmeticFiltersEnabled = cosmeticFiltersEnabled,
                cookieBannerMode = if (autoconsentEnabled) cookieBannerMode else CookieBannerMode.OFF,
                enabledRemoteListIds = remoteLists.filter { it.enabled }.map { it.id },
                customRulesEnabled = customRulesEnabled,
                linkCleaningEnabled = currentLinkCleaning,
                popupBlockingEnabled = currentPopupBlocking,
            )
            val nextCfg = copy(
                masterEnabled = false,
                easyListEnabled = false,
                easyPrivacyEnabled = false,
                cosmeticFiltersEnabled = false,
                autoconsentEnabled = false,
                cookieBannerMode = CookieBannerMode.OFF,
                customRulesEnabled = false,
                remoteLists = remoteLists.map { it.copy(enabled = false) },
                savedSnapshot = snap,
            )
            return nextCfg to (false to false)
        }
        val restore = savedSnapshot?.takeIf { it.hasAnyEnabled() } ?: ShieldSavedSnapshot()
        val restoreIds = restore.enabledRemoteListIds.toSet()
        val restoreCookieMode = restore.cookieBannerMode
        val nextCfg = copy(
            masterEnabled = true,
            easyListEnabled = restore.easyListEnabled,
            easyPrivacyEnabled = restore.easyPrivacyEnabled,
            cosmeticFiltersEnabled = restore.cosmeticFiltersEnabled,
            autoconsentEnabled = restoreCookieMode != CookieBannerMode.OFF,
            cookieBannerMode = restoreCookieMode,
            customRulesEnabled = restore.customRulesEnabled,
            remoteLists = if (restoreIds.isEmpty()) remoteLists else remoteLists.map {
                it.copy(enabled = it.id in restoreIds)
            },
            savedSnapshot = null,
        )
        return nextCfg to (restore.linkCleaningEnabled to restore.popupBlockingEnabled)
    }

    /** Wakes the master flag when an individual Shield feature is explicitly enabled while off. */
    fun withFeatureActive(): FilterRuleConfig =
        if (masterEnabled) this else copy(masterEnabled = true, savedSnapshot = null)
    /** Returns paused sites for [profileId]; [DEFAULT_PROFILE_ID] maps to legacy [allowlistedSites]. */
    fun allowlistedSitesFor(profileId: String): List<String> {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        return if (pid == DEFAULT_PROFILE_ID) allowlistedSites else allowlistedSitesByProfile[pid].orEmpty()
    }

    fun toggleAllowlistedSite(profileId: String, site: String): FilterRuleConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        val clean = site.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return this
        val current = allowlistedSitesFor(pid)
        val next = if (clean in current) current - clean else current + clean
        return withAllowlistedSites(pid, next)
    }

    fun removeAllowlistedSite(profileId: String, site: String): FilterRuleConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        val clean = site.trim().lowercase().removePrefix("www.")
        val current = allowlistedSitesFor(pid)
        return withAllowlistedSites(pid, current.filterNot { it.equals(clean, ignoreCase = true) })
    }

    fun cookieBannerSitesOffFor(profileId: String): List<String> {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        return if (pid == DEFAULT_PROFILE_ID) cookieBannerSitesOff else cookieBannerSitesOffByProfile[pid].orEmpty()
    }

    fun isCookieBannerEnabledFor(profileId: String, host: String?): Boolean {
        if (cookieBannerMode == CookieBannerMode.OFF || !autoconsentEnabled) return false
        if (host.isNullOrBlank()) return true
        val key = host.trim().lowercase().trimEnd('.').removePrefix("www.")
        return key !in cookieBannerSitesOffFor(profileId)
    }

    fun toggleCookieBannerSiteOff(profileId: String, host: String): FilterRuleConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        val key = host.trim().lowercase().trimEnd('.').removePrefix("www.")
        if (key.isEmpty()) return this
        val current = cookieBannerSitesOffFor(pid)
        val next = if (key in current) current - key else (current + key).distinct().sorted()
        return if (pid == DEFAULT_PROFILE_ID) {
            copy(cookieBannerSitesOff = next)
        } else {
            copy(cookieBannerSitesOffByProfile = cookieBannerSitesOffByProfile + (pid to next))
        }
    }

    fun withCookieBannerMode(mode: CookieBannerMode): FilterRuleConfig =
        copy(cookieBannerMode = mode, autoconsentEnabled = mode != CookieBannerMode.OFF)

    fun withAllowlistedSites(profileId: String, sites: List<String>): FilterRuleConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        val cleaned = sites.map { it.trim().lowercase().removePrefix("www.") }.filter { it.isNotEmpty() }.distinct()
        return if (pid == DEFAULT_PROFILE_ID) {
            copy(allowlistedSites = cleaned)
        } else {
            val nextMap = allowlistedSitesByProfile.toMutableMap()
            if (cleaned.isEmpty()) nextMap.remove(pid) else nextMap[pid] = cleaned
            copy(allowlistedSitesByProfile = nextMap)
        }
    }

    fun withoutProfileAllowlist(profileId: String): FilterRuleConfig {
        val pid = profileId.trim()
        if (pid.isEmpty() || pid == DEFAULT_PROFILE_ID || pid !in allowlistedSitesByProfile) return this
        return copy(allowlistedSitesByProfile = allowlistedSitesByProfile - pid)
    }

    fun allAllowlistedSitesByProfile(): Map<String, Set<String>> {
        val out = LinkedHashMap<String, Set<String>>()
        if (allowlistedSites.isNotEmpty()) {
            out[DEFAULT_PROFILE_ID] = allowlistedSites
                .map { it.trim().lowercase().removePrefix("www.") }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        for ((pid, sites) in allowlistedSitesByProfile) {
            val cleanPid = pid.trim()
            if (cleanPid.isEmpty() || cleanPid == DEFAULT_PROFILE_ID) continue
            val cleanSites = sites
                .map { it.trim().lowercase().removePrefix("www.") }
                .filter { it.isNotEmpty() }
                .toSet()
            if (cleanSites.isNotEmpty()) out[cleanPid] = cleanSites
        }
        return out
    }
}

data class CosmeticHostPayload(
    val css: String = "",
    val proceduralJson: String = "",
)

data class MediaPlaybackState(
    val tabId: String = "",
    val profileId: String = "regular",
    val sessionToken: Long = 0L,
    val viewToken: Long = 0L,
    val navigationGeneration: Long = 0L,
    val isPrivate: Boolean = false,
    val origin: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val hasVideo: Boolean = false,
    val videoTrackCount: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val positionMs: Long = -1L,
    val durationMs: Long = -1L,
    val playbackRate: Float = 1f,
    val canSeek: Boolean = false,
)

data class CastRouteInfo(
    val id: String,
    val name: String,
    val description: String,
    val isSelected: Boolean,
)

enum class DohMode(val label: String) {
    OFF("Off"),
    AUTOMATIC("Auto"),
    STRICT("Strict"),
}

enum class DohProvider(val label: String, val url: String) {
    CLOUDFLARE("Cloudflare", "https://mozilla.cloudflare-dns.com/dns-query"),
    GOOGLE("Google", "https://dns.google/dns-query"),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query"),
    NEXTDNS("NextDNS", "https://dns.nextdns.io/dns-query"),
    MULLVAD("Mullvad", "https://dns.mullvad.net/dns-query"),
    ADGUARD("AdGuard", "https://dns.adguard-dns.com/dns-query"),
    CUSTOM("Custom", "");

    fun resolveUri(customUrl: String): String =
        if (this == CUSTOM) customUrl.trim() else url

    companion object {
        fun isValidCustomUrl(raw: String): Boolean {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("https://") || trimmed.any { it.isWhitespace() }) return false
            return runCatching {
                val uri = java.net.URI(trimmed)
                uri.scheme == "https" && !uri.host.isNullOrBlank()
            }.getOrDefault(false)
        }
    }
}

data class SearchEngine(
    val id: String,
    val name: String,
    val searchUrlTemplate: String,
    /** Custom-engine suggestions URL template with {searchTerms}; empty = local-only. */
    val customSuggestUrlTemplate: String = "",
) {
    fun buildSearchUrl(query: String, encodedQuery: String): String =
        searchUrlTemplate.replace("{q}", encodedQuery)

    companion object {
        val BUILT_IN: List<SearchEngine> = listOf(
            SearchEngine("ddg", "DuckDuckGo", "https://duckduckgo.com/?q={q}"),
            SearchEngine("google", "Google", "https://www.google.com/search?q={q}"),
            SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q={q}"),
            SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query={q}"),
            SearchEngine("kagi", "Kagi", "https://kagi.com/search?q={q}"),
            SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q={q}"),
        )

        fun byId(id: String): SearchEngine =
            BUILT_IN.firstOrNull { it.id == id } ?: BUILT_IN.first()

        fun resolve(
            id: String,
            customName: String,
            customUrlTemplate: String,
            customSuggestUrlTemplate: String = "",
        ): SearchEngine {
            if (id == "custom" && customUrlTemplate.contains("{q}")) {
                return SearchEngine(
                    "custom",
                    customName.ifBlank { "Custom" },
                    customUrlTemplate,
                    customSuggestUrlTemplate,
                )
            }
            return byId(id)
        }

        /**
         * Resolves the effective search engine for a tab, honoring [privateId] only in private
         * tabs. Empty/blank [privateId] means "Same as normal tabs"; unknown or invalid custom
         * ids fall back safely to the default built-in engine.
         */
        fun resolveForTab(
            isPrivate: Boolean,
            normalId: String,
            privateId: String,
            customName: String,
            customUrlTemplate: String,
            customSuggestUrlTemplate: String = "",
        ): SearchEngine {
            val effectiveId = if (isPrivate && privateId.isNotBlank()) privateId else normalId
            return resolve(effectiveId, customName, customUrlTemplate, customSuggestUrlTemplate)
        }
    }
}

enum class AppLinksMode(val label: String) {
    ASK("Ask"),
    ALWAYS("Always"),
    NEVER("Never"),
}

enum class AppLinkSiteChoice {
    ALWAYS_OPEN,
    STAY_IN_BROWSER,
}
