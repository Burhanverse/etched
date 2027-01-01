// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    BLACK,
}

enum class TabLayoutMode(val label: String, val shortLabel: String) {
    COVER_FLOW("Cover Flow", "Cover"),
    GRID("Grid", "Grid"),
    LIST("List", "List"),
    STACK("Stack", "Stack");

    /** Next style in the overview switcher cycle (Cover → Grid → List → Stack). */
    fun next(): TabLayoutMode = entries[(ordinal + 1) % entries.size]
}

enum class ToolbarPosition {
    BOTTOM,
    TOP,
}

enum class ImmersiveScrollingMode(val label: String) {
    OFF("Off"),
    PILL_ONLY("Pill only"),
    PILL_AND_BARS("Pill + bars"),
}

enum class NewTabBehavior {
    START_PAGE,
    BLANK,
}

enum class ClearTimeRange(val label: String, val windowMs: Long?) {
    LAST_HOUR("Last hour", 3_600_000L),
    LAST_24H("Last 24 hours", 86_400_000L),
    LAST_7D("Last 7 days", 7 * 86_400_000L),
    ALL_TIME("All time", null),
}

data class BrowserSettings(
    val accentIndex: Int = 0,
    val useMaterialYou: Boolean = true,
    /** Theme the app from the active tab's accent color (on by default). */
    val matchActiveTabColors: Boolean = true,
    /** Status-bar backdrop follows the active page's top color (on = seamless). */
    val statusBarFollowsPage: Boolean = true,
    val glassEnabled: Boolean = true,
    /** Off (default): back at the last tab/homepage backgrounds the task. On: second back press exits. */
    val exitOnBackAtHomepage: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val tabLayout: TabLayoutMode = TabLayoutMode.COVER_FLOW,
    /** True once the user explicitly picks a tab layout (migration guard). */
    val tabLayoutExplicit: Boolean = false,
    val trackingProtection: TrackingProtectionLevel = TrackingProtectionLevel.STANDARD,
    val cookieBlockingPolicy: CookieBlockingPolicy = CookieBlockingPolicy.ISOLATE_CROSS_SITE,
    val dohMode: DohMode = DohMode.OFF,
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val dohCustomUrl: String = "",
    val httpsOnly: Boolean = false,
    val gpcEnabled: Boolean = false,
    val fingerprintingProtectionEnabled: Boolean = false,
    val webrtcProtectionEnabled: Boolean = false,
    val fissionEnabled: Boolean = false,
    val strictCertificatesEnabled: Boolean = false,
    /** Device privacy guard settings (opt-in defaults matching stock Firefox). */
    val appLockEnabled: Boolean = false,
    val appLockTimeoutSeconds: Int = 60,
    val screenshotBlockingEnabled: Boolean = false,
    val incognitoKeyboardEnabled: Boolean = false,
    val clipboardAutoClearSeconds: Int = 0,
    val clearOnExitEnabled: Boolean = false,
    val clearOnExitHistory: Boolean = true,
    val clearOnExitCookies: Boolean = true,
    val clearOnExitCache: Boolean = true,
    val clearOnExitTabs: Boolean = false,
    /** Local-only mirror of per-profile website blocker config (carried in backups). */
    val websiteBlockerJson: String = "",
    val linkCleaningEnabled: Boolean = true,
    val popupBlockingEnabled: Boolean = true,
    val downloadLocation: String = "Downloads",
    val downloadAskEachTime: Boolean = false,
    /** Native engine: start downloads immediately without a confirm sheet. */
    val downloadAutoStart: Boolean = true,
    /** Native engine: only download on unmetered networks by default. */
    val downloadUnmeteredOnly: Boolean = false,
    /** Native engine: global speed limit in bytes/sec (0 = unlimited). */
    val downloadGlobalSpeedLimitBytesPerSec: Long = 0L,
    /** Native engine: automatic retry attempts for transient failures. */
    val downloadMaxRetries: Int = 5,
    /** Native engine: segmented download parts (0 = auto). */
    val downloadManualParts: Int = 0,
    /** Max simultaneous transfers; the rest wait QUEUED (Chrome-like). */
    val maxConcurrentDownloads: Int = 3,
    val searchEngineId: String = "ddg",
    /** Empty string means "Same as normal tabs". */
    val privateSearchEngineId: String = "",
    val searchSuggestionsEnabled: Boolean = true,
    /** Live remote suggestions from the default engine (regular tabs). */
    val remoteSuggestionsEnabled: Boolean = true,
    val historySuggestionsEnabled: Boolean = true,
    val bookmarkSuggestionsEnabled: Boolean = true,
    val openTabSuggestionsEnabled: Boolean = true,
    val inlineAutocompleteEnabled: Boolean = true,
    /** Off by default: remote requests from private tabs. */
    val privateTabRemoteSuggestionsEnabled: Boolean = false,
    val customSearchName: String = "",
    val customSearchUrlTemplate: String = "",
    /** Custom-engine suggestions URL template with {searchTerms}; empty = local-only. */
    val customSuggestUrlTemplate: String = "",
    val archiveAfterHours: Int = 24,
    /** Homepage sections (both default on; defaults reproduce the legacy layout). */
    val homepageShortcutsEnabled: Boolean = true,
    val homepageRecentClosedEnabled: Boolean = true,
    val homepageShortcutsRows: Int = 2,
    val homepageFillMostVisited: Boolean = false,
    val homepageShortcutsFirst: Boolean = true,
    val homepageRecentClosedCount: Int = 3,
    /** Homepage weather pill (top-left, strictly off by default; zero requests when off or private). */
    val homepageWeatherEnabled: Boolean = false,
    val homepageWeatherUseLocation: Boolean = false,
    val homepageWeatherCity: String = "",
    val homepageWeatherLat: Double? = null,
    val homepageWeatherLon: Double? = null,
    val homepageWeatherUnits: com.etched.browser.browser.weather.WeatherUnits =
        com.etched.browser.browser.weather.WeatherUnits.CELSIUS,
    val homepageWeatherStyle: com.etched.browser.browser.weather.WeatherWidgetStyle =
        com.etched.browser.browser.weather.WeatherWidgetStyle.COMPACT,
    val homepageWeatherShowCondition: Boolean = true,
    val homepageWeatherShowTemp: Boolean = true,
    val homepageWeatherShowHighLow: Boolean = false,
    val homepageWeatherShowFeelsLike: Boolean = false,
    val homepageWeatherShowRain: Boolean = false,
    val toolbarPosition: ToolbarPosition = ToolbarPosition.BOTTOM,
    /** Safe-area mode (default): web content starts below the status bar/cutout. */
    val edgeToEdgeWebsites: Boolean = false,
    /** Per-host edge-to-edge overrides (normalized host -> allow edge-to-edge). Reset on clear site data. */
    val edgeToEdgeSiteOverrides: Map<String, Boolean> = emptyMap(),
    /** False (default): pill region is always reserved. True: page may extend under it only while pill hidden. */
    val pageExtendsUnderPill: Boolean = false,
    /** Bottom bar presentation: Auto docks only when the page owns a bottom bar. */
    val bottomBarStyle: BottomBarStyle = BottomBarStyle.AUTO,
    val immersiveScrolling: ImmersiveScrollingMode = ImmersiveScrollingMode.PILL_ONLY,
    val pullToRefreshEnabled: Boolean = true,
    val restoreTabsOnLaunch: Boolean = true,
    val closedTabHistoryLimit: Int = 25,
    val newTabBehavior: NewTabBehavior = NewTabBehavior.START_PAGE,
    val undoCloseWindowSeconds: Int = 6,
    val desktopByDefault: Boolean = false,
    /** True when the user explicitly toggled [desktopByDefault]; otherwise 720dp+ defaults on. */
    val desktopByDefaultUserSet: Boolean = false,
    /** Show the glass tab strip at the top of expanded-width windows (840dp+). */
    val tabletTabStripEnabled: Boolean = true,
    val forceDarkWeb: Boolean = false,
    val textZoomPercent: Int = 100,
    val backgroundAudioEnabled: Boolean = false,
    val showDebugOverlay: Boolean = false,
    val onboardingCompleted: Boolean = false,
    /** Start page: URLs pinned to the front of Shortcuts (in pin order). */
    val pinnedShortcuts: List<String> = emptyList(),
    /** Start page: hosts the user removed from Shortcuts. */
    val hiddenShortcutHosts: Set<String> = emptySet(),
    val translationOfferEnabled: Boolean = true,
    val translationDefaultProvider: String = "on_device",
    val translationTargetLanguage: String = "",
    val translationWifiOnlyModels: Boolean = true,
    val translationYandexConsent: Boolean = false,
    val updaterAutoCheckEnabled: Boolean = true,
    val updaterChannel: com.etched.browser.browser.updater.UpdateChannel =
        com.etched.browser.browser.updater.UpdateChannel.STABLE,
    val updaterAllowMetered: Boolean = false,
    val updaterNotifyOnLaunch: Boolean = true,
    /** Local-only multi-profile settings (never synced across devices). */
    val singleProfileMode: Boolean = true,
    val activeProfileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
    /** Local-only setting (never synced): open external http/https VIEW intents in temporary private preview. */
    val externalLinkPreviewEnabled: Boolean = false,
    val appLinksMode: com.etched.browser.engineapi.AppLinksMode =
        com.etched.browser.engineapi.AppLinksMode.ASK,
    /** Persisted paged CommandSheet layout JSON (synced & backed up; empty = default 2-page layout). */
    val commandSheetLayoutJson: String = "",
    /** Local-only mirror of locked profile IDs for zero-flash cold start (also stored on profiles table). */
    val lockedProfileIds: Set<String> = emptySet(),
    /** One-time notice shown to users who previously had the removed private-tab lock enabled. */
    val legacyPrivateLockRemovedNoticePending: Boolean = false,
    /** Local-only opt-in reverse image search (off by default). */
    val reverseImageSearchEnabled: Boolean = false,
    val reverseImageSearchConsentGiven: Boolean = false,
    val reverseImageSearchEngine: String = "google_lens",
    /** Panels drawer page ordering, hidden page IDs, and last opened page. */
    val panelsDrawerOrder: String = PanelsDrawerConfig.DEFAULT_ORDER,
    val panelsDrawerHidden: String = "",
    val panelsDrawerLastPage: String = PanelsDrawerPage.SPACES.id,
    /** Search essentials grid above the omnibox before typing. */
    val searchEssentialsEnabled: Boolean = true,
    /** Empty = auto (Zen when signed in, else Custom); or "custom" / "zen". */
    val searchEssentialsSource: String = "",
) {
    /** Per-site edge-to-edge override for a normalized host, or null to follow the global setting. */
    fun edgeToEdgeOverrideFor(normalizedHost: String): Boolean? =
        edgeToEdgeSiteOverrides.entries.firstOrNull { it.key.equals(normalizedHost, ignoreCase = true) }?.value

    /** Resolves desktop-by-default respecting explicit user preference over smallest-width default. */
    fun effectiveDesktopByDefault(smallestScreenWidthDp: Int): Boolean =
        EtchedAdaptiveLayout.effectiveDesktopByDefault(
            userSet = desktopByDefaultUserSet,
            storedValue = desktopByDefault,
            smallestScreenWidthDp = smallestScreenWidthDp,
        )

    fun resolveSearchEngine(isPrivate: Boolean): com.etched.browser.engineapi.SearchEngine =
        com.etched.browser.engineapi.SearchEngine.resolveForTab(
            isPrivate = isPrivate,
            normalId = searchEngineId,
            privateId = privateSearchEngineId,
            customName = customSearchName,
            customUrlTemplate = customSearchUrlTemplate,
            customSuggestUrlTemplate = customSuggestUrlTemplate,
        )
}

/** Normalizes a host for per-site settings keys (lowercase, no `www.` prefix). */
fun normalizeSiteHost(host: String): String =
    host.trim().lowercase().removePrefix("www.")

class BrowserSettingsStore internal constructor(
    private val prefs: SharedPreferences,
    private val installMarkerFile: java.io.File? = null,
    private val isUpgradeInstallProvider: () -> Boolean = { false },
) {
    internal constructor(
        prefs: SharedPreferences,
        installMarkerFile: java.io.File?,
        isUpgradeInstall: Boolean,
    ) : this(prefs, installMarkerFile, { isUpgradeInstall })

    constructor(context: Context, prefsName: String = "etched_settings") : this(
        prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
        installMarkerFile = runCatching {
            val base = context.applicationContext.noBackupFilesDir
            if (prefsName == "etched_settings") java.io.File(base, "etched_install_marker")
            else java.io.File(base, "etched_install_marker_$prefsName")
        }.getOrNull(),
        isUpgradeInstallProvider = {
            runCatching {
                val info = context.applicationContext.packageManager.getPackageInfo(
                    context.applicationContext.packageName,
                    0,
                )
                (info.lastUpdateTime - info.firstInstallTime) > 10_000L
            }.getOrDefault(false)
        },
    )

    private val _state = MutableStateFlow(readInitial())
    val state: StateFlow<BrowserSettings> = _state.asStateFlow()

    @Volatile var onUserAllowlistedSettingsChanged: ((Set<String>) -> Unit)? = null
    @Volatile var onAnySettingsChanged: (() -> Unit)? = null

    init {
        migrateDefaultsV04Once()
        migrateUserAgentPolicyOnce()
        migrateTabLayoutDefaultOnce()
        migrateTranslationProviderOnce()
        reconcileInstallMarker()
    }

    /**
     * Guards against stale backups restoring `onboarding_done=true` onto a clean install.
     * - Existing installs being upgraded (`lastUpdateTime > firstInstallTime`) create the marker
     *   silently and keep `onboarding_done=true` so upgrades never re-show onboarding.
     * - Clean installs with missing marker and restored `onboarding_done=true` show onboarding
     *   again without erasing bookmarks, history, or other restored data.
     */
    internal fun reconcileInstallMarker() {
        val marker = installMarkerFile ?: return
        val doneInPrefs = prefs.getBoolean("onboarding_done", false)
        if (!doneInPrefs) return
        if (marker.exists()) return
        if (isUpgradeInstallProvider()) {
            BgExecutors.io.execute {
                runCatching {
                    marker.parentFile?.mkdirs()
                    marker.writeText("1")
                }
            }
        } else {
            prefs.edit().putBoolean("onboarding_done", false).apply()
            _state.value = _state.value.copy(onboardingCompleted = false)
        }
    }

    private fun migrateTranslationProviderOnce() {
        if (prefs.getBoolean(KEY_TRANSLATION_PROVIDER_MIGRATED_V1, false)) return
        val edit = prefs.edit()
        val savedProvider = prefs.getString("translation_default_provider", "on_device")
        if (savedProvider != "on_device" && savedProvider != "yandex") {
            edit.putString("translation_default_provider", "on_device")
            if (_state.value.translationDefaultProvider != "on_device") {
                _state.value = _state.value.copy(translationDefaultProvider = "on_device")
            }
        }
        prefs.all.keys
            .filter { it.startsWith("translation_") && it.endsWith("_consent") && it != "translation_yandex_consent" }
            .forEach { edit.remove(it) }
        edit.putBoolean(KEY_TRANSLATION_PROVIDER_MIGRATED_V1, true).apply()
    }

    /**
     * One-time migration to the Cover default: users who never explicitly
     * chose a style (no explicit flag; stored value is the old STACK
     * default, which older builds rewrote on every settings update) move
     * to Cover Flow. Explicit choosers keep their style. Note: a user who
     * explicitly chose Stack before this flag existed is indistinguishable
     * from a never-changed user and also migrates — accepted tradeoff,
     * they can switch back in one tap.
     */
    private fun migrateTabLayoutDefaultOnce() {
        if (prefs.getBoolean(KEY_TAB_LAYOUT_COVER_MIGRATED, false)) return
        val current = _state.value
        if (!current.tabLayoutExplicit && current.tabLayout == TabLayoutMode.STACK) {
            update { it.copy(tabLayout = TabLayoutMode.COVER_FLOW) }
        }
        prefs.edit().putBoolean(KEY_TAB_LAYOUT_COVER_MIGRATED, true).apply()
    }

    /**
     * One-time migration for the stock-identity policy: drops any legacy
     * custom-UA keys an older build may have persisted so an update can
     * never resurrect a stored override. The Gecko profile's own UA prefs
     * are cleared at engine start (see UserAgentPolicy.USER_PREFS_TO_CLEAR);
     * this covers Etched's settings only. Runs once, keyed by marker.
     */
    private fun migrateUserAgentPolicyOnce() {
        if (prefs.getBoolean(KEY_UA_POLICY_MIGRATED_V1, false)) return
        prefs.edit()
            .remove("custom_user_agent")
            .remove("user_agent_override")
            .remove("ua_override")
            .remove("custom_ua")
            .putBoolean(KEY_UA_POLICY_MIGRATED_V1, true)
            .apply()
    }

    /**
     * One-time migration for installs upgrading to 0.4.0: older versions persisted
     * explicit defaults on every update(), so auto-written defaults cannot be
     * distinguished from user toggles. Migrate once via defaults_migrated_v4.
     */
    private fun migrateDefaultsV04Once() {
        if (prefs.getBoolean(KEY_DEFAULTS_MIGRATED_V4, false)) return
        val hasLegacyPrefs = prefs.contains("bg_audio") || prefs.contains("match_tab_colors") || prefs.contains("statusbar_follows_page")
        if (hasLegacyPrefs) {
            update {
                it.copy(
                    backgroundAudioEnabled = false,
                    matchActiveTabColors = true,
                    statusBarFollowsPage = true,
                )
            }
        }
        prefs.edit().putBoolean(KEY_DEFAULTS_MIGRATED_V4, true).apply()
    }

    private companion object {
        const val KEY_DEFAULTS_MIGRATED_V4 = "defaults_migrated_v4"
        const val KEY_UA_POLICY_MIGRATED_V1 = "ua_policy_migrated_v1"
        const val KEY_TAB_LAYOUT_COVER_MIGRATED = "tab_layout_cover_migrated_v1"
        const val KEY_TRANSLATION_PROVIDER_MIGRATED_V1 = "translation_provider_migrated_v1"
    }

    private fun readInitial(): BrowserSettings = BrowserSettings(
        accentIndex = prefs.getInt("accent_index", 0),
        useMaterialYou = prefs.getBoolean("material_you", true),
        matchActiveTabColors = prefs.getBoolean("match_tab_colors", true),
        statusBarFollowsPage = prefs.getBoolean("statusbar_follows_page", true),
        glassEnabled = prefs.getBoolean("glass_enabled", true),
        exitOnBackAtHomepage = prefs.getBoolean("exit_on_back_at_homepage", false),
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM),
        tabLayout = runCatching {
            TabLayoutMode.valueOf(prefs.getString("tab_layout", TabLayoutMode.COVER_FLOW.name) ?: TabLayoutMode.COVER_FLOW.name)
        }.getOrDefault(TabLayoutMode.COVER_FLOW),
        tabLayoutExplicit = prefs.getBoolean("tab_layout_explicit", false),
        trackingProtection = runCatching {
            TrackingProtectionLevel.valueOf(
                prefs.getString("tracking_protection", TrackingProtectionLevel.STANDARD.name)
                    ?: TrackingProtectionLevel.STANDARD.name,
            )
        }.getOrDefault(TrackingProtectionLevel.STANDARD),
        cookieBlockingPolicy = runCatching {
            CookieBlockingPolicy.valueOf(
                prefs.getString("cookie_policy", CookieBlockingPolicy.ISOLATE_CROSS_SITE.name)
                    ?: CookieBlockingPolicy.ISOLATE_CROSS_SITE.name,
            )
        }.getOrDefault(CookieBlockingPolicy.ISOLATE_CROSS_SITE),
        dohMode = runCatching {
            DohMode.valueOf(prefs.getString("doh_mode", DohMode.OFF.name) ?: DohMode.OFF.name)
        }.getOrDefault(DohMode.OFF),
        dohProvider = runCatching {
            DohProvider.valueOf(prefs.getString("doh_provider", DohProvider.CLOUDFLARE.name) ?: DohProvider.CLOUDFLARE.name)
        }.getOrDefault(DohProvider.CLOUDFLARE),
        dohCustomUrl = prefs.getString("doh_custom_url", "") ?: "",
        httpsOnly = prefs.getBoolean("https_only", false),
        gpcEnabled = prefs.getBoolean("gpc_enabled", false),
        fingerprintingProtectionEnabled = prefs.getBoolean("fingerprinting_protection_enabled", false),
        webrtcProtectionEnabled = prefs.getBoolean("webrtc_protection_enabled", false),
        fissionEnabled = prefs.getBoolean("fission_enabled", false),
        strictCertificatesEnabled = prefs.getBoolean("strict_certificates_enabled", false),
        appLockEnabled = prefs.getBoolean("app_lock_enabled", false),
        appLockTimeoutSeconds = prefs.getInt("app_lock_timeout_seconds", 60)
            .takeIf { it in DevicePrivacyPolicy.APP_LOCK_TIMEOUT_OPTIONS } ?: 60,
        screenshotBlockingEnabled = prefs.getBoolean("screenshot_blocking_enabled", false),
        incognitoKeyboardEnabled = prefs.getBoolean("incognito_keyboard_enabled", false),
        clipboardAutoClearSeconds = prefs.getInt("clipboard_auto_clear_seconds", 0)
            .takeIf { it in DevicePrivacyPolicy.CLIPBOARD_CLEAR_OPTIONS } ?: 0,
        clearOnExitEnabled = prefs.getBoolean("clear_on_exit_enabled", false),
        clearOnExitHistory = prefs.getBoolean("clear_on_exit_history", true),
        clearOnExitCookies = prefs.getBoolean("clear_on_exit_cookies", true),
        clearOnExitCache = prefs.getBoolean("clear_on_exit_cache", true),
        clearOnExitTabs = prefs.getBoolean("clear_on_exit_tabs", false),
        websiteBlockerJson = prefs.getString("website_blocker_json", "") ?: "",
        linkCleaningEnabled = prefs.getBoolean("link_cleaning_enabled", true),
        popupBlockingEnabled = prefs.getBoolean("popup_blocking_enabled", true),
        downloadLocation = prefs.getString("download_location", "Downloads") ?: "Downloads",
        downloadAskEachTime = prefs.getBoolean("download_ask", false),
        downloadAutoStart = prefs.getBoolean("download_auto_start", true),
        downloadUnmeteredOnly = prefs.getBoolean("download_unmetered_only", false),
        downloadGlobalSpeedLimitBytesPerSec = prefs.getLong("download_speed_limit", 0L),
        downloadMaxRetries = prefs.getInt("download_max_retries", 5),
        downloadManualParts = prefs.getInt("download_manual_parts", 0),
        maxConcurrentDownloads = prefs.getInt("max_concurrent_downloads", 3),
        searchEngineId = prefs.getString("search_engine", "ddg") ?: "ddg",
        privateSearchEngineId = prefs.getString("private_search_engine", "") ?: "",
        searchSuggestionsEnabled = prefs.getBoolean("search_suggestions", true),
        remoteSuggestionsEnabled = prefs.getBoolean("remote_suggestions", true),
        historySuggestionsEnabled = prefs.getBoolean("history_suggestions", true),
        bookmarkSuggestionsEnabled = prefs.getBoolean("bookmark_suggestions", true),
        openTabSuggestionsEnabled = prefs.getBoolean("open_tab_suggestions", true),
        inlineAutocompleteEnabled = prefs.getBoolean("inline_autocomplete", true),
        privateTabRemoteSuggestionsEnabled = prefs.getBoolean("private_remote_suggestions", false),
        customSearchName = prefs.getString("custom_search_name", "") ?: "",
        customSearchUrlTemplate = prefs.getString("custom_search_tpl", "") ?: "",
        customSuggestUrlTemplate = prefs.getString("custom_suggest_tpl", "") ?: "",
        archiveAfterHours = prefs.getInt("archive_hours", 24),
        homepageShortcutsEnabled = prefs.getBoolean("homepage_shortcuts", true),
        homepageRecentClosedEnabled = prefs.getBoolean("homepage_recent_closed", true),
        homepageShortcutsRows = prefs.getInt("homepage_shortcuts_rows", 2).coerceIn(1, 3),
        homepageFillMostVisited = prefs.getBoolean("homepage_fill_visited", false),
        homepageShortcutsFirst = prefs.getBoolean("homepage_shortcuts_first", true),
        homepageRecentClosedCount = prefs.getInt("homepage_recent_count", 3).coerceIn(1, 8),
        homepageWeatherEnabled = prefs.getBoolean("homepage_weather_enabled", false),
        homepageWeatherUseLocation = prefs.getBoolean("homepage_weather_use_location", false),
        homepageWeatherCity = prefs.getString("homepage_weather_city", "") ?: "",
        homepageWeatherLat = prefs.getString("homepage_weather_lat", null)?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 },
        homepageWeatherLon = prefs.getString("homepage_weather_lon", null)?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 },
        homepageWeatherUnits = runCatching {
            com.etched.browser.browser.weather.WeatherUnits.valueOf(
                prefs.getString("homepage_weather_units", com.etched.browser.browser.weather.WeatherUnits.CELSIUS.name)
                    ?: com.etched.browser.browser.weather.WeatherUnits.CELSIUS.name,
            )
        }.getOrDefault(com.etched.browser.browser.weather.WeatherUnits.CELSIUS),
        homepageWeatherStyle = runCatching {
            com.etched.browser.browser.weather.WeatherWidgetStyle.valueOf(
                prefs.getString("homepage_weather_style", com.etched.browser.browser.weather.WeatherWidgetStyle.COMPACT.name)
                    ?: com.etched.browser.browser.weather.WeatherWidgetStyle.COMPACT.name,
            )
        }.getOrDefault(com.etched.browser.browser.weather.WeatherWidgetStyle.COMPACT),
        homepageWeatherShowCondition = prefs.getBoolean("homepage_weather_show_condition", true),
        homepageWeatherShowTemp = prefs.getBoolean("homepage_weather_show_temp", true),
        homepageWeatherShowHighLow = prefs.getBoolean("homepage_weather_show_high_low", false),
        homepageWeatherShowFeelsLike = prefs.getBoolean("homepage_weather_show_feels_like", false),
        homepageWeatherShowRain = prefs.getBoolean("homepage_weather_show_rain", false),
        toolbarPosition = runCatching {
            ToolbarPosition.valueOf(prefs.getString("toolbar_pos", ToolbarPosition.BOTTOM.name) ?: ToolbarPosition.BOTTOM.name)
        }.getOrDefault(ToolbarPosition.BOTTOM),
        edgeToEdgeWebsites = prefs.getBoolean("edge_to_edge_sites", false),
        edgeToEdgeSiteOverrides = prefs.getString("edge_to_edge_overrides", "").orEmpty()
            .lineSequence().mapNotNull { line ->
                val sep = line.lastIndexOf('=')
                if (sep <= 0) null else line.substring(0, sep) to (line.substring(sep + 1) == "true")
            }.toMap(),
        pageExtendsUnderPill = prefs.getBoolean("page_under_pill", false),
        bottomBarStyle = runCatching {
            BottomBarStyle.valueOf(
                prefs.getString("bottom_bar_style", BottomBarStyle.AUTO.name) ?: BottomBarStyle.AUTO.name,
            )
        }.getOrDefault(BottomBarStyle.AUTO),
        immersiveScrolling = runCatching {
            ImmersiveScrollingMode.valueOf(
                prefs.getString("immersive_scrolling", ImmersiveScrollingMode.PILL_ONLY.name)
                    ?: ImmersiveScrollingMode.PILL_ONLY.name,
            )
        }.getOrDefault(ImmersiveScrollingMode.PILL_ONLY),
        pullToRefreshEnabled = prefs.getBoolean("pull_to_refresh", true),
        restoreTabsOnLaunch = prefs.getBoolean("restore_launch", true),
        closedTabHistoryLimit = prefs.getInt("closed_limit", 25),
        newTabBehavior = runCatching {
            NewTabBehavior.valueOf(prefs.getString("new_tab_behavior", NewTabBehavior.START_PAGE.name) ?: NewTabBehavior.START_PAGE.name)
        }.getOrDefault(NewTabBehavior.START_PAGE),
        undoCloseWindowSeconds = prefs.getInt("undo_seconds", 6),
        desktopByDefault = prefs.getBoolean("desktop_default", false),
        desktopByDefaultUserSet = prefs.contains("desktop_default"),
        tabletTabStripEnabled = prefs.getBoolean("tablet_tab_strip_enabled", true),
        forceDarkWeb = prefs.getBoolean("force_dark_web", false),
        textZoomPercent = prefs.getInt("text_zoom", 100),
        backgroundAudioEnabled = prefs.getBoolean("bg_audio", false),
        showDebugOverlay = prefs.getBoolean("debug_overlay", false),
        onboardingCompleted = prefs.getBoolean("onboarding_done", false),
        // Newline-joined string keeps pin order (string sets are unordered).
        pinnedShortcuts = prefs.getString("pinned_shortcuts", "").orEmpty().split('\n').filter { it.isNotBlank() },
        hiddenShortcutHosts = prefs.getStringSet("hidden_shortcut_hosts", emptySet()).orEmpty().toSet(),
        translationOfferEnabled = prefs.getBoolean("translation_offer_enabled", true),
        translationDefaultProvider = prefs.getString("translation_default_provider", "on_device") ?: "on_device",
        translationTargetLanguage = prefs.getString("translation_target_language", "") ?: "",
        translationWifiOnlyModels = prefs.getBoolean("translation_wifi_only_models", true),
        translationYandexConsent = prefs.getBoolean("translation_yandex_consent", false),
        updaterAutoCheckEnabled = prefs.getBoolean("updater_auto_check", true),
        updaterChannel = runCatching {
            com.etched.browser.browser.updater.UpdateChannel.valueOf(
                prefs.getString(
                    "updater_channel",
                    com.etched.browser.browser.updater.UpdateChannel.STABLE.name,
                ) ?: com.etched.browser.browser.updater.UpdateChannel.STABLE.name,
            )
        }.getOrDefault(com.etched.browser.browser.updater.UpdateChannel.STABLE),
        updaterAllowMetered = prefs.getBoolean("updater_allow_metered", false),
        updaterNotifyOnLaunch = prefs.getBoolean("updater_notify_on_launch", true),
        singleProfileMode = prefs.getBoolean("single_profile_mode", true),
        activeProfileId = prefs.getString("active_profile_id", com.etched.browser.engineapi.DEFAULT_PROFILE_ID)
            ?.takeIf { it.isNotBlank() } ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
        externalLinkPreviewEnabled = prefs.getBoolean("external_link_preview_enabled", false),
        appLinksMode = runCatching {
            com.etched.browser.engineapi.AppLinksMode.valueOf(
                prefs.getString("app_links_mode", com.etched.browser.engineapi.AppLinksMode.ASK.name)
                    ?: com.etched.browser.engineapi.AppLinksMode.ASK.name,
            )
        }.getOrDefault(com.etched.browser.engineapi.AppLinksMode.ASK),
        lockedProfileIds = prefs.getStringSet("locked_profile_ids", emptySet())
            ?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            ?.toSet()
            ?: emptySet(),
        legacyPrivateLockRemovedNoticePending = prefs.getBoolean("legacy_private_lock_removed_notice", false) ||
            prefs.getBoolean("private_tab_lock_enabled", false),
        reverseImageSearchEnabled = prefs.getBoolean("reverse_image_search_enabled", false),
        reverseImageSearchConsentGiven = prefs.getBoolean("reverse_image_search_consent", false),
        reverseImageSearchEngine = prefs.getString("reverse_image_search_engine", "google_lens") ?: "google_lens",
        commandSheetLayoutJson = prefs.getString("command_sheet_layout_json", "") ?: "",
        panelsDrawerOrder = prefs.getString("panels_drawer_order", PanelsDrawerConfig.DEFAULT_ORDER)
            ?: PanelsDrawerConfig.DEFAULT_ORDER,
        panelsDrawerHidden = prefs.getString("panels_drawer_hidden", "") ?: "",
        panelsDrawerLastPage = prefs.getString("panels_drawer_last_page", PanelsDrawerPage.SPACES.id)
            ?: PanelsDrawerPage.SPACES.id,
        searchEssentialsEnabled = prefs.getBoolean("search_essentials_enabled", true),
        searchEssentialsSource = prefs.getString("search_essentials_source", "") ?: "",
    )

    /**
     * One-time migration: installs that persisted the old default-on
     * unmetered-only value get the new default OFF (it was never an explicit
     * user choice). Runs once; afterwards the user's own toggle stands.
     */
    fun migrateUnmeteredDefaultOnce() {
        if (prefs.getBoolean("unmetered_migrated_v2", false)) return
        update { it.copy(downloadUnmeteredOnly = false) }
        prefs.edit().putBoolean("unmetered_migrated_v2", true).apply()
    }

    /**
     * One-time migration: installs that persisted the old default-on GPC
     * value align to stock Firefox's default (OFF in regular tabs) once.
     */
    fun migrateGpcDefaultOnce() {
        if (prefs.getBoolean("gpc_default_migrated_v1", false)) return
        update { it.copy(gpcEnabled = false) }
        prefs.edit().putBoolean("gpc_default_migrated_v1", true).apply()
    }

    fun applySyncedSettings(next: BrowserSettings) {
        persistSettings(next)
    }

    /**
     * Exports all appearance and behaviour settings for encrypted per-device backup.
     * Excludes local install/path/debug/consent flags (`onboardingCompleted`, `activeProfileId`,
     * `downloadLocation`, `showDebugOverlay`, `pinnedShortcuts`, `translationYandexConsent`).
     */
    fun exportAllSettingsForBackup(): Map<String, String> {
        val s = _state.value
        val out = LinkedHashMap<String, String>()
        out["accentIndex"] = s.accentIndex.toString()
        out["useMaterialYou"] = s.useMaterialYou.toString()
        out["matchActiveTabColors"] = s.matchActiveTabColors.toString()
        out["statusBarFollowsPage"] = s.statusBarFollowsPage.toString()
        out["glassEnabled"] = s.glassEnabled.toString()
        out["exitOnBackAtHomepage"] = s.exitOnBackAtHomepage.toString()
        out["themeMode"] = if (s.themeMode == ThemeMode.BLACK) ThemeMode.DARK.name else s.themeMode.name
        out["amoledBlack"] = (s.themeMode == ThemeMode.BLACK).toString()
        out["tabLayout"] = s.tabLayout.name
        out["tabLayoutExplicit"] = s.tabLayoutExplicit.toString()
        out["trackingProtection"] = s.trackingProtection.name
        out["cookieBlockingPolicy"] = s.cookieBlockingPolicy.name
        out["dohMode"] = s.dohMode.name
        out["dohProvider"] = s.dohProvider.name
        out["dohCustomUrl"] = s.dohCustomUrl
        out["httpsOnly"] = s.httpsOnly.toString()
        out["gpcEnabled"] = s.gpcEnabled.toString()
        out["fingerprintingProtectionEnabled"] = s.fingerprintingProtectionEnabled.toString()
        out["webrtcProtectionEnabled"] = s.webrtcProtectionEnabled.toString()
        out["fissionEnabled"] = s.fissionEnabled.toString()
        out["strictCertificatesEnabled"] = s.strictCertificatesEnabled.toString()
        out["appLockEnabled"] = s.appLockEnabled.toString()
        out["appLockTimeoutSeconds"] = s.appLockTimeoutSeconds.toString()
        out["screenshotBlockingEnabled"] = s.screenshotBlockingEnabled.toString()
        out["incognitoKeyboardEnabled"] = s.incognitoKeyboardEnabled.toString()
        out["clipboardAutoClearSeconds"] = s.clipboardAutoClearSeconds.toString()
        out["clearOnExitEnabled"] = s.clearOnExitEnabled.toString()
        out["clearOnExitHistory"] = s.clearOnExitHistory.toString()
        out["clearOnExitCookies"] = s.clearOnExitCookies.toString()
        out["clearOnExitCache"] = s.clearOnExitCache.toString()
        out["clearOnExitTabs"] = s.clearOnExitTabs.toString()
        out["websiteBlockerJson"] = s.websiteBlockerJson
        out["linkCleaningEnabled"] = s.linkCleaningEnabled.toString()
        out["popupBlockingEnabled"] = s.popupBlockingEnabled.toString()
        out["downloadAskEachTime"] = s.downloadAskEachTime.toString()
        out["downloadAutoStart"] = s.downloadAutoStart.toString()
        out["downloadUnmeteredOnly"] = s.downloadUnmeteredOnly.toString()
        out["downloadGlobalSpeedLimitBytesPerSec"] = s.downloadGlobalSpeedLimitBytesPerSec.toString()
        out["downloadMaxRetries"] = s.downloadMaxRetries.toString()
        out["downloadManualParts"] = s.downloadManualParts.toString()
        out["maxConcurrentDownloads"] = s.maxConcurrentDownloads.toString()
        out["searchEngineId"] = s.searchEngineId
        out["privateSearchEngineId"] = s.privateSearchEngineId
        out["searchSuggestionsEnabled"] = s.searchSuggestionsEnabled.toString()
        out["remoteSuggestionsEnabled"] = s.remoteSuggestionsEnabled.toString()
        out["historySuggestionsEnabled"] = s.historySuggestionsEnabled.toString()
        out["bookmarkSuggestionsEnabled"] = s.bookmarkSuggestionsEnabled.toString()
        out["openTabSuggestionsEnabled"] = s.openTabSuggestionsEnabled.toString()
        out["inlineAutocompleteEnabled"] = s.inlineAutocompleteEnabled.toString()
        out["privateTabRemoteSuggestionsEnabled"] = s.privateTabRemoteSuggestionsEnabled.toString()
        out["customSearchName"] = s.customSearchName
        out["customSearchUrlTemplate"] = s.customSearchUrlTemplate
        out["customSuggestUrlTemplate"] = s.customSuggestUrlTemplate
        out["archiveAfterHours"] = s.archiveAfterHours.toString()
        out["homepageShortcutsEnabled"] = s.homepageShortcutsEnabled.toString()
        out["homepageRecentClosedEnabled"] = s.homepageRecentClosedEnabled.toString()
        out["homepageShortcutsRows"] = s.homepageShortcutsRows.toString()
        out["homepageFillMostVisited"] = s.homepageFillMostVisited.toString()
        out["homepageShortcutsFirst"] = s.homepageShortcutsFirst.toString()
        out["homepageRecentClosedCount"] = s.homepageRecentClosedCount.toString()
        out["homepageWeatherEnabled"] = s.homepageWeatherEnabled.toString()
        out["homepageWeatherUseLocation"] = s.homepageWeatherUseLocation.toString()
        out["homepageWeatherCity"] = s.homepageWeatherCity
        out["homepageWeatherLat"] = s.homepageWeatherLat?.toString().orEmpty()
        out["homepageWeatherLon"] = s.homepageWeatherLon?.toString().orEmpty()
        out["homepageWeatherUnits"] = s.homepageWeatherUnits.name
        out["homepageWeatherStyle"] = s.homepageWeatherStyle.name
        out["homepageWeatherShowCondition"] = s.homepageWeatherShowCondition.toString()
        out["homepageWeatherShowTemp"] = s.homepageWeatherShowTemp.toString()
        out["homepageWeatherShowHighLow"] = s.homepageWeatherShowHighLow.toString()
        out["homepageWeatherShowFeelsLike"] = s.homepageWeatherShowFeelsLike.toString()
        out["homepageWeatherShowRain"] = s.homepageWeatherShowRain.toString()
        out["hiddenShortcutHosts"] = s.hiddenShortcutHosts.sorted().joinToString("\n")
        out["toolbarPosition"] = s.toolbarPosition.name
        out["edgeToEdgeWebsites"] = s.edgeToEdgeWebsites.toString()
        out["edgeToEdgeSiteOverrides"] = s.edgeToEdgeSiteOverrides.entries
            .sortedBy { it.key }
            .joinToString("\n") { "${it.key}=${it.value}" }
        out["pageExtendsUnderPill"] = s.pageExtendsUnderPill.toString()
        out["bottomBarStyle"] = s.bottomBarStyle.name
        out["immersiveScrolling"] = s.immersiveScrolling.name
        out["pullToRefreshEnabled"] = s.pullToRefreshEnabled.toString()
        out["restoreTabsOnLaunch"] = s.restoreTabsOnLaunch.toString()
        out["closedTabHistoryLimit"] = s.closedTabHistoryLimit.toString()
        out["newTabBehavior"] = s.newTabBehavior.name
        out["undoCloseWindowSeconds"] = s.undoCloseWindowSeconds.toString()
        out["desktopByDefault"] = s.desktopByDefault.toString()
        out["appLinksMode"] = s.appLinksMode.name
        out["forceDarkWeb"] = s.forceDarkWeb.toString()
        out["textZoomPercent"] = s.textZoomPercent.toString()
        out["backgroundAudioEnabled"] = s.backgroundAudioEnabled.toString()
        out["translationOfferEnabled"] = s.translationOfferEnabled.toString()
        out["translationDefaultProvider"] = s.translationDefaultProvider
        out["translationTargetLanguage"] = s.translationTargetLanguage
        out["translationWifiOnlyModels"] = s.translationWifiOnlyModels.toString()
        out["updaterAutoCheckEnabled"] = s.updaterAutoCheckEnabled.toString()
        out["updaterChannel"] = s.updaterChannel.name
        out["updaterAllowMetered"] = s.updaterAllowMetered.toString()
        out["updaterNotifyOnLaunch"] = s.updaterNotifyOnLaunch.toString()
        out["singleProfileMode"] = s.singleProfileMode.toString()
        out["commandSheetLayoutJson"] = s.commandSheetLayoutJson
        out["panelsDrawerOrder"] = s.panelsDrawerOrder
        out["panelsDrawerHidden"] = s.panelsDrawerHidden
        out["searchEssentialsEnabled"] = s.searchEssentialsEnabled.toString()
        out["searchEssentialsSource"] = s.searchEssentialsSource
        return out
    }

    /**
     * Restores validated appearance & behaviour settings from a device backup snapshot in one
     * commit, preserving local install/path/debug/consent flags. Returns count of restored keys.
     */
    fun applyRestoredSnapshotSettings(values: Map<String, String>, replaceMode: Boolean = false): Int {
        if (values.isEmpty() && !replaceMode) return 0
        val current = _state.value
        var s = if (replaceMode) {
            BrowserSettings(
                onboardingCompleted = current.onboardingCompleted,
                activeProfileId = current.activeProfileId,
                downloadLocation = current.downloadLocation,
                showDebugOverlay = current.showDebugOverlay,
                pinnedShortcuts = current.pinnedShortcuts,
                translationYandexConsent = current.translationYandexConsent,
                lockedProfileIds = current.lockedProfileIds,
                legacyPrivateLockRemovedNoticePending = current.legacyPrivateLockRemovedNoticePending,
            )
        } else {
            current
        }
        var applied = 0
        fun boolVal(k: String): Boolean? = when (values[k]) {
            "true" -> true
            "false" -> false
            else -> null
        }
        fun intVal(k: String, range: IntRange): Int? = values[k]?.toIntOrNull()?.takeIf { it in range }

        intVal("accentIndex", 0..32)?.let { s = s.copy(accentIndex = it); applied++ }
        boolVal("useMaterialYou")?.let { s = s.copy(useMaterialYou = it); applied++ }
        boolVal("matchActiveTabColors")?.let { s = s.copy(matchActiveTabColors = it); applied++ }
        boolVal("statusBarFollowsPage")?.let { s = s.copy(statusBarFollowsPage = it); applied++ }
        boolVal("glassEnabled")?.let { s = s.copy(glassEnabled = it); applied++ }
        // Ignore legacy "glassIntensity" keys in older backups without failing restore.
        boolVal("exitOnBackAtHomepage")?.let { s = s.copy(exitOnBackAtHomepage = it); applied++ }
        val amoledFlag = boolVal("amoledBlack")
        values["themeMode"]?.let { v ->
            val parsed = ThemeMode.entries.firstOrNull { it.name == v }
            if (parsed != null) {
                val effective = if (parsed == ThemeMode.DARK && amoledFlag == true) ThemeMode.BLACK else parsed
                s = s.copy(themeMode = effective)
                applied++
            }
        } ?: run {
            if (amoledFlag == true && s.themeMode == ThemeMode.DARK) {
                s = s.copy(themeMode = ThemeMode.BLACK)
                applied++
            }
        }
        values["tabLayout"]?.let { v -> TabLayoutMode.entries.firstOrNull { it.name == v } }?.let { s = s.copy(tabLayout = it); applied++ }
        boolVal("tabLayoutExplicit")?.let { s = s.copy(tabLayoutExplicit = it); applied++ }
        values["trackingProtection"]?.let { v -> TrackingProtectionLevel.entries.firstOrNull { it.name == v } }?.let { s = s.copy(trackingProtection = it); applied++ }
        values["cookieBlockingPolicy"]?.let { v -> CookieBlockingPolicy.entries.firstOrNull { it.name == v } }?.let { s = s.copy(cookieBlockingPolicy = it); applied++ }
        values["appLinksMode"]?.let { v -> com.etched.browser.engineapi.AppLinksMode.entries.firstOrNull { it.name == v } }?.let { s = s.copy(appLinksMode = it); applied++ }
        values["dohMode"]?.let { v -> DohMode.entries.firstOrNull { it.name == v } }?.let { s = s.copy(dohMode = it); applied++ }
        values["dohProvider"]?.let { v -> DohProvider.entries.firstOrNull { it.name == v } }?.let { s = s.copy(dohProvider = it); applied++ }
        values["dohCustomUrl"]?.takeIf {
            it.isEmpty() || (com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it) && it.lowercase().startsWith("https://"))
        }?.let { s = s.copy(dohCustomUrl = it); applied++ }
        boolVal("httpsOnly")?.let { s = s.copy(httpsOnly = it); applied++ }
        boolVal("gpcEnabled")?.let { s = s.copy(gpcEnabled = it); applied++ }
        boolVal("fingerprintingProtectionEnabled")?.let { s = s.copy(fingerprintingProtectionEnabled = it); applied++ }
        boolVal("webrtcProtectionEnabled")?.let { s = s.copy(webrtcProtectionEnabled = it); applied++ }
        boolVal("fissionEnabled")?.let { s = s.copy(fissionEnabled = it); applied++ }
        boolVal("strictCertificatesEnabled")?.let { s = s.copy(strictCertificatesEnabled = it); applied++ }
        boolVal("appLockEnabled")?.let { s = s.copy(appLockEnabled = it); applied++ }
        values["appLockTimeoutSeconds"]?.toIntOrNull()?.takeIf { it in DevicePrivacyPolicy.APP_LOCK_TIMEOUT_OPTIONS }?.let {
            s = s.copy(appLockTimeoutSeconds = it); applied++
        }
        boolVal("screenshotBlockingEnabled")?.let { s = s.copy(screenshotBlockingEnabled = it); applied++ }
        boolVal("incognitoKeyboardEnabled")?.let { s = s.copy(incognitoKeyboardEnabled = it); applied++ }
        values["clipboardAutoClearSeconds"]?.toIntOrNull()?.takeIf { it in DevicePrivacyPolicy.CLIPBOARD_CLEAR_OPTIONS }?.let {
            s = s.copy(clipboardAutoClearSeconds = it); applied++
        }
        boolVal("clearOnExitEnabled")?.let { s = s.copy(clearOnExitEnabled = it); applied++ }
        boolVal("clearOnExitHistory")?.let { s = s.copy(clearOnExitHistory = it); applied++ }
        boolVal("clearOnExitCookies")?.let { s = s.copy(clearOnExitCookies = it); applied++ }
        boolVal("clearOnExitCache")?.let { s = s.copy(clearOnExitCache = it); applied++ }
        boolVal("clearOnExitTabs")?.let { s = s.copy(clearOnExitTabs = it); applied++ }
        values["websiteBlockerJson"]?.takeIf { it.length <= 32_768 }?.let {
            s = s.copy(websiteBlockerJson = it); applied++
        }
        boolVal("linkCleaningEnabled")?.let { s = s.copy(linkCleaningEnabled = it); applied++ }
        boolVal("popupBlockingEnabled")?.let { s = s.copy(popupBlockingEnabled = it); applied++ }
        boolVal("downloadAskEachTime")?.let { s = s.copy(downloadAskEachTime = it); applied++ }
        boolVal("downloadAutoStart")?.let { s = s.copy(downloadAutoStart = it); applied++ }
        boolVal("downloadUnmeteredOnly")?.let { s = s.copy(downloadUnmeteredOnly = it); applied++ }
        values["downloadGlobalSpeedLimitBytesPerSec"]?.toLongOrNull()?.takeIf { it >= 0L }?.let {
            s = s.copy(downloadGlobalSpeedLimitBytesPerSec = it); applied++
        }
        intVal("downloadMaxRetries", 0..20)?.let { s = s.copy(downloadMaxRetries = it); applied++ }
        intVal("downloadManualParts", 0..16)?.let { s = s.copy(downloadManualParts = it); applied++ }
        intVal("maxConcurrentDownloads", 1..10)?.let { s = s.copy(maxConcurrentDownloads = it); applied++ }
        values["searchEngineId"]?.takeIf { it.length in 1..32 && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }?.let {
            s = s.copy(searchEngineId = it); applied++
        }
        values["privateSearchEngineId"]?.takeIf {
            it.isEmpty() || (it.length in 1..32 && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' })
        }?.let {
            s = s.copy(privateSearchEngineId = it); applied++
        }
        boolVal("searchSuggestionsEnabled")?.let { s = s.copy(searchSuggestionsEnabled = it); applied++ }
        boolVal("remoteSuggestionsEnabled")?.let { s = s.copy(remoteSuggestionsEnabled = it); applied++ }
        boolVal("historySuggestionsEnabled")?.let { s = s.copy(historySuggestionsEnabled = it); applied++ }
        boolVal("bookmarkSuggestionsEnabled")?.let { s = s.copy(bookmarkSuggestionsEnabled = it); applied++ }
        boolVal("openTabSuggestionsEnabled")?.let { s = s.copy(openTabSuggestionsEnabled = it); applied++ }
        boolVal("inlineAutocompleteEnabled")?.let { s = s.copy(inlineAutocompleteEnabled = it); applied++ }
        boolVal("privateTabRemoteSuggestionsEnabled")?.let { s = s.copy(privateTabRemoteSuggestionsEnabled = it); applied++ }
        values["customSearchName"]?.takeIf { it.length <= 64 }?.let { s = s.copy(customSearchName = it); applied++ }
        values["customSearchUrlTemplate"]?.takeIf {
            it.isEmpty() || (com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it) && it.contains("{searchTerms}"))
        }?.let { s = s.copy(customSearchUrlTemplate = it); applied++ }
        values["customSuggestUrlTemplate"]?.takeIf {
            it.isEmpty() || (com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it) && it.contains("{searchTerms}"))
        }?.let { s = s.copy(customSuggestUrlTemplate = it); applied++ }
        intVal("archiveAfterHours", 1..720)?.let { s = s.copy(archiveAfterHours = it); applied++ }
        boolVal("homepageShortcutsEnabled")?.let { s = s.copy(homepageShortcutsEnabled = it); applied++ }
        boolVal("homepageRecentClosedEnabled")?.let { s = s.copy(homepageRecentClosedEnabled = it); applied++ }
        intVal("homepageShortcutsRows", 1..3)?.let { s = s.copy(homepageShortcutsRows = it); applied++ }
        boolVal("homepageFillMostVisited")?.let { s = s.copy(homepageFillMostVisited = it); applied++ }
        boolVal("homepageShortcutsFirst")?.let { s = s.copy(homepageShortcutsFirst = it); applied++ }
        intVal("homepageRecentClosedCount", 1..8)?.let { s = s.copy(homepageRecentClosedCount = it); applied++ }
        boolVal("homepageWeatherEnabled")?.let { s = s.copy(homepageWeatherEnabled = it); applied++ }
        boolVal("homepageWeatherUseLocation")?.let { s = s.copy(homepageWeatherUseLocation = it); applied++ }
        values["homepageWeatherCity"]?.takeIf { it.length <= 120 }?.let { s = s.copy(homepageWeatherCity = it); applied++ }
        values["homepageWeatherLat"]?.let { raw ->
            val v = if (raw.isEmpty()) null else raw.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
            if (raw.isEmpty() || v != null) {
                s = s.copy(homepageWeatherLat = v?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it) })
                applied++
            }
        }
        values["homepageWeatherLon"]?.let { raw ->
            val v = if (raw.isEmpty()) null else raw.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
            if (raw.isEmpty() || v != null) {
                s = s.copy(homepageWeatherLon = v?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it) })
                applied++
            }
        }
        values["homepageWeatherUnits"]?.let { v ->
            com.etched.browser.browser.weather.WeatherUnits.entries.firstOrNull { it.name == v }
        }?.let { s = s.copy(homepageWeatherUnits = it); applied++ }
        values["homepageWeatherStyle"]?.let { v ->
            com.etched.browser.browser.weather.WeatherWidgetStyle.entries.firstOrNull { it.name == v }
        }?.let { s = s.copy(homepageWeatherStyle = it); applied++ }
        boolVal("homepageWeatherShowCondition")?.let { s = s.copy(homepageWeatherShowCondition = it); applied++ }
        boolVal("homepageWeatherShowTemp")?.let { s = s.copy(homepageWeatherShowTemp = it); applied++ }
        boolVal("homepageWeatherShowHighLow")?.let { s = s.copy(homepageWeatherShowHighLow = it); applied++ }
        boolVal("homepageWeatherShowFeelsLike")?.let { s = s.copy(homepageWeatherShowFeelsLike = it); applied++ }
        boolVal("homepageWeatherShowRain")?.let { s = s.copy(homepageWeatherShowRain = it); applied++ }
        values["hiddenShortcutHosts"]?.let { raw ->
            val set = raw.lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.take(200).toSet()
            s = s.copy(hiddenShortcutHosts = set); applied++
        }
        values["toolbarPosition"]?.let { v -> ToolbarPosition.entries.firstOrNull { it.name == v } }?.let { s = s.copy(toolbarPosition = it); applied++ }
        boolVal("edgeToEdgeWebsites")?.let { s = s.copy(edgeToEdgeWebsites = it); applied++ }
        values["edgeToEdgeSiteOverrides"]?.let { raw ->
            val map = LinkedHashMap<String, Boolean>()
            raw.lineSequence().take(500).forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    val host = normalizeSiteHost(line.substring(0, idx))
                    val flag = line.substring(idx + 1).trim().toBooleanStrictOrNull()
                    if (host.isNotEmpty() && flag != null) map[host] = flag
                }
            }
            s = s.copy(edgeToEdgeSiteOverrides = map); applied++
        }
        boolVal("pageExtendsUnderPill")?.let { s = s.copy(pageExtendsUnderPill = it); applied++ }
        values["bottomBarStyle"]?.let { v -> BottomBarStyle.entries.firstOrNull { it.name == v } }?.let { s = s.copy(bottomBarStyle = it); applied++ }
        values["immersiveScrolling"]?.let { v -> ImmersiveScrollingMode.entries.firstOrNull { it.name == v } }?.let { s = s.copy(immersiveScrolling = it); applied++ }
        boolVal("pullToRefreshEnabled")?.let { s = s.copy(pullToRefreshEnabled = it); applied++ }
        boolVal("restoreTabsOnLaunch")?.let { s = s.copy(restoreTabsOnLaunch = it); applied++ }
        intVal("closedTabHistoryLimit", 5..100)?.let { s = s.copy(closedTabHistoryLimit = it); applied++ }
        values["newTabBehavior"]?.let { v -> NewTabBehavior.entries.firstOrNull { it.name == v } }?.let { s = s.copy(newTabBehavior = it); applied++ }
        intVal("undoCloseWindowSeconds", 0..30)?.let { s = s.copy(undoCloseWindowSeconds = it); applied++ }
        boolVal("desktopByDefault")?.let { s = s.copy(desktopByDefault = it); applied++ }
        boolVal("forceDarkWeb")?.let { s = s.copy(forceDarkWeb = it); applied++ }
        intVal("textZoomPercent", 50..200)?.let { s = s.copy(textZoomPercent = it); applied++ }
        boolVal("backgroundAudioEnabled")?.let { s = s.copy(backgroundAudioEnabled = it); applied++ }
        boolVal("translationOfferEnabled")?.let { s = s.copy(translationOfferEnabled = it); applied++ }
        values["translationDefaultProvider"]?.takeIf { it == "on_device" || it == "yandex" }?.let {
            s = s.copy(translationDefaultProvider = it); applied++
        }
        values["translationTargetLanguage"]?.takeIf { it.length <= 16 && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }?.let {
            s = s.copy(translationTargetLanguage = it); applied++
        }
        boolVal("translationWifiOnlyModels")?.let { s = s.copy(translationWifiOnlyModels = it); applied++ }
        boolVal("updaterAutoCheckEnabled")?.let { s = s.copy(updaterAutoCheckEnabled = it); applied++ }
        values["updaterChannel"]?.let { v ->
            com.etched.browser.browser.updater.UpdateChannel.entries.firstOrNull { it.name == v }
        }?.let { s = s.copy(updaterChannel = it); applied++ }
        boolVal("updaterAllowMetered")?.let { s = s.copy(updaterAllowMetered = it); applied++ }
        boolVal("updaterNotifyOnLaunch")?.let { s = s.copy(updaterNotifyOnLaunch = it); applied++ }
        boolVal("singleProfileMode")?.let { s = s.copy(singleProfileMode = it); applied++ }
        values["commandSheetLayoutJson"]?.takeIf { it.length <= 4096 }?.let {
            val normalized = CommandSheetLayout.decode(it).encode()
            s = s.copy(commandSheetLayoutJson = normalized); applied++
        }
        values["panelsDrawerOrder"]?.takeIf { PanelsDrawerConfig.isValidOrderValue(it) }?.let {
            val cfg = PanelsDrawerConfig.decode(it, s.panelsDrawerHidden, s.panelsDrawerLastPage)
            s = s.copy(panelsDrawerOrder = cfg.encodeOrder(), panelsDrawerLastPage = cfg.lastPage.id); applied++
        }
        values["panelsDrawerHidden"]?.takeIf { PanelsDrawerConfig.isValidHiddenValue(it) }?.let {
            val cfg = PanelsDrawerConfig.decode(s.panelsDrawerOrder, it, s.panelsDrawerLastPage)
            s = s.copy(panelsDrawerHidden = cfg.encodeHidden(), panelsDrawerLastPage = cfg.lastPage.id); applied++
        }
        boolVal("searchEssentialsEnabled")?.let { s = s.copy(searchEssentialsEnabled = it); applied++ }
        values["searchEssentialsSource"]?.takeIf { it == "" || it == "custom" || it == "zen" }?.let {
            s = s.copy(searchEssentialsSource = it); applied++
        }

        persistSettings(s)
        return applied
    }

    fun update(transform: (BrowserSettings) -> BrowserSettings) {
        val prev = _state.value
        val next = transform(prev)
        persistSettings(next)
        if (prev != next) {
            onAnySettingsChanged?.invoke()
            val callback = onUserAllowlistedSettingsChanged
            if (callback != null) {
                val changed = com.etched.browser.browser.sync.SyncSettingsPolicy.ALLOWED_KEYS.filterTo(LinkedHashSet()) { k ->
                    com.etched.browser.browser.sync.SyncSettingsPolicy.readSettingValue(prev, k) !=
                        com.etched.browser.browser.sync.SyncSettingsPolicy.readSettingValue(next, k)
                }
                if (changed.isNotEmpty()) callback(changed)
            }
        }
    }

    fun isExitClearPending(): Boolean = prefs.getBoolean("exit_clear_pending", false)

    fun setExitClearPending(pending: Boolean, commit: Boolean = false) {
        val editor = prefs.edit().putBoolean("exit_clear_pending", pending)
        if (commit) editor.commit() else editor.apply()
    }

    private fun persistSettings(next: BrowserSettings) {
        _state.value = next
        prefs.edit()
            .putInt("accent_index", next.accentIndex)
            .putBoolean("material_you", next.useMaterialYou)
            .putBoolean("match_tab_colors", next.matchActiveTabColors)
            .putBoolean("statusbar_follows_page", next.statusBarFollowsPage)
            .putBoolean("glass_enabled", next.glassEnabled)
            .putBoolean("exit_on_back_at_homepage", next.exitOnBackAtHomepage)
            .putString("theme_mode", next.themeMode.name)
            .putString("tab_layout", next.tabLayout.name)
            .putBoolean("tab_layout_explicit", next.tabLayoutExplicit)
            .putString("tracking_protection", next.trackingProtection.name)
            .putString("cookie_policy", next.cookieBlockingPolicy.name)
            .putString("doh_mode", next.dohMode.name)
            .putString("doh_provider", next.dohProvider.name)
            .putString("doh_custom_url", next.dohCustomUrl)
            .putBoolean("https_only", next.httpsOnly)
            .putBoolean("gpc_enabled", next.gpcEnabled)
            .putBoolean("fingerprinting_protection_enabled", next.fingerprintingProtectionEnabled)
            .putBoolean("webrtc_protection_enabled", next.webrtcProtectionEnabled)
            .putBoolean("fission_enabled", next.fissionEnabled)
            .putBoolean("strict_certificates_enabled", next.strictCertificatesEnabled)
            .putBoolean("app_lock_enabled", next.appLockEnabled)
            .putInt("app_lock_timeout_seconds", next.appLockTimeoutSeconds)
            .putBoolean("screenshot_blocking_enabled", next.screenshotBlockingEnabled)
            .putBoolean("incognito_keyboard_enabled", next.incognitoKeyboardEnabled)
            .putInt("clipboard_auto_clear_seconds", next.clipboardAutoClearSeconds)
            .putBoolean("clear_on_exit_enabled", next.clearOnExitEnabled)
            .putBoolean("clear_on_exit_history", next.clearOnExitHistory)
            .putBoolean("clear_on_exit_cookies", next.clearOnExitCookies)
            .putBoolean("clear_on_exit_cache", next.clearOnExitCache)
            .putBoolean("clear_on_exit_tabs", next.clearOnExitTabs)
            .putString("website_blocker_json", next.websiteBlockerJson)
            .putBoolean("link_cleaning_enabled", next.linkCleaningEnabled)
            .putBoolean("popup_blocking_enabled", next.popupBlockingEnabled)
            .putString("download_location", next.downloadLocation)
            .putBoolean("download_ask", next.downloadAskEachTime)
            .putBoolean("download_auto_start", next.downloadAutoStart)
            .putBoolean("download_unmetered_only", next.downloadUnmeteredOnly)
            .putLong("download_speed_limit", next.downloadGlobalSpeedLimitBytesPerSec)
            .putInt("download_max_retries", next.downloadMaxRetries)
            .putInt("download_manual_parts", next.downloadManualParts)
            .putInt("max_concurrent_downloads", next.maxConcurrentDownloads)
            .putString("search_engine", next.searchEngineId)
            .putString("private_search_engine", next.privateSearchEngineId)
            .putBoolean("search_suggestions", next.searchSuggestionsEnabled)
            .putBoolean("remote_suggestions", next.remoteSuggestionsEnabled)
            .putBoolean("history_suggestions", next.historySuggestionsEnabled)
            .putBoolean("bookmark_suggestions", next.bookmarkSuggestionsEnabled)
            .putBoolean("open_tab_suggestions", next.openTabSuggestionsEnabled)
            .putBoolean("inline_autocomplete", next.inlineAutocompleteEnabled)
            .putBoolean("private_remote_suggestions", next.privateTabRemoteSuggestionsEnabled)
            .putString("custom_search_name", next.customSearchName)
            .putString("custom_search_tpl", next.customSearchUrlTemplate)
            .putString("custom_suggest_tpl", next.customSuggestUrlTemplate)
            .putInt("archive_hours", next.archiveAfterHours)
            .putBoolean("homepage_shortcuts", next.homepageShortcutsEnabled)
            .putBoolean("homepage_recent_closed", next.homepageRecentClosedEnabled)
            .putInt("homepage_shortcuts_rows", next.homepageShortcutsRows.coerceIn(1, 3))
            .putBoolean("homepage_fill_visited", next.homepageFillMostVisited)
            .putBoolean("homepage_shortcuts_first", next.homepageShortcutsFirst)
            .putInt("homepage_recent_count", next.homepageRecentClosedCount.coerceIn(1, 8))
            .putBoolean("homepage_weather_enabled", next.homepageWeatherEnabled)
            .putBoolean("homepage_weather_use_location", next.homepageWeatherUseLocation)
            .putString("homepage_weather_city", next.homepageWeatherCity.take(120))
            .putString(
                "homepage_weather_lat",
                next.homepageWeatherLat?.takeIf { it in -90.0..90.0 }
                    ?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it).toString() },
            )
            .putString(
                "homepage_weather_lon",
                next.homepageWeatherLon?.takeIf { it in -180.0..180.0 }
                    ?.let { com.etched.browser.browser.weather.HomepageWeatherProtocol.roundApprox(it).toString() },
            )
            .putString("homepage_weather_units", next.homepageWeatherUnits.name)
            .putString("homepage_weather_style", next.homepageWeatherStyle.name)
            .putBoolean("homepage_weather_show_condition", next.homepageWeatherShowCondition)
            .putBoolean("homepage_weather_show_temp", next.homepageWeatherShowTemp)
            .putBoolean("homepage_weather_show_high_low", next.homepageWeatherShowHighLow)
            .putBoolean("homepage_weather_show_feels_like", next.homepageWeatherShowFeelsLike)
            .putBoolean("homepage_weather_show_rain", next.homepageWeatherShowRain)
            .putString("toolbar_pos", next.toolbarPosition.name)
            .putBoolean("edge_to_edge_sites", next.edgeToEdgeWebsites)
            .putString(
                "edge_to_edge_overrides",
                next.edgeToEdgeSiteOverrides.entries.joinToString("\n") { "${it.key}=${it.value}" },
            )
            .putBoolean("page_under_pill", next.pageExtendsUnderPill)
            .putString("bottom_bar_style", next.bottomBarStyle.name)
            .putString("immersive_scrolling", next.immersiveScrolling.name)
            .putBoolean("pull_to_refresh", next.pullToRefreshEnabled)
            .putBoolean("restore_launch", next.restoreTabsOnLaunch)
            .putInt("closed_limit", next.closedTabHistoryLimit)
            .putString("new_tab_behavior", next.newTabBehavior.name)
            .putInt("undo_seconds", next.undoCloseWindowSeconds)
            .putBoolean("tablet_tab_strip_enabled", next.tabletTabStripEnabled)
            .apply {
                if (next.desktopByDefaultUserSet) {
                    putBoolean("desktop_default", next.desktopByDefault)
                }
            }
            .putBoolean("force_dark_web", next.forceDarkWeb)
            .putInt("text_zoom", next.textZoomPercent)
            .putBoolean("bg_audio", next.backgroundAudioEnabled)
            .putBoolean(KEY_DEFAULTS_MIGRATED_V4, true)
            .putBoolean("debug_overlay", next.showDebugOverlay)
            .putBoolean("onboarding_done", next.onboardingCompleted)
            .putString("pinned_shortcuts", next.pinnedShortcuts.joinToString("\n"))
            .putStringSet("hidden_shortcut_hosts", next.hiddenShortcutHosts)
            .putBoolean("translation_offer_enabled", next.translationOfferEnabled)
            .putString("translation_default_provider", next.translationDefaultProvider)
            .putString("translation_target_language", next.translationTargetLanguage)
            .putBoolean("translation_wifi_only_models", next.translationWifiOnlyModels)
            .putBoolean("translation_yandex_consent", next.translationYandexConsent)
            .putBoolean("updater_auto_check", next.updaterAutoCheckEnabled)
            .putString("updater_channel", next.updaterChannel.name)
            .putBoolean("updater_allow_metered", next.updaterAllowMetered)
            .putBoolean("updater_notify_on_launch", next.updaterNotifyOnLaunch)
            .putBoolean("single_profile_mode", next.singleProfileMode)
            .putString("active_profile_id", next.activeProfileId)
            .putBoolean("external_link_preview_enabled", next.externalLinkPreviewEnabled)
            .putString("app_links_mode", next.appLinksMode.name)
            .putString("command_sheet_layout_json", next.commandSheetLayoutJson)
            .putString("panels_drawer_order", next.panelsDrawerOrder)
            .putString("panels_drawer_hidden", next.panelsDrawerHidden)
            .putString("panels_drawer_last_page", next.panelsDrawerLastPage)
            .putBoolean("search_essentials_enabled", next.searchEssentialsEnabled)
            .putString("search_essentials_source", next.searchEssentialsSource)
            .putStringSet("locked_profile_ids", next.lockedProfileIds.toSet())
            .putBoolean("legacy_private_lock_removed_notice", next.legacyPrivateLockRemovedNoticePending)
            .remove("private_tab_lock_enabled")
            .remove("private_tab_lock_manual")
            .putBoolean("reverse_image_search_enabled", next.reverseImageSearchEnabled)
            .putBoolean("reverse_image_search_consent", next.reverseImageSearchConsentGiven)
            .putString("reverse_image_search_engine", next.reverseImageSearchEngine)
            .apply()
        if (next.onboardingCompleted) {
            installMarkerFile?.let { marker ->
                if (!marker.exists()) {
                    runCatching {
                        marker.parentFile?.mkdirs()
                        marker.writeText("1")
                    }
                }
            }
        }
    }
}
