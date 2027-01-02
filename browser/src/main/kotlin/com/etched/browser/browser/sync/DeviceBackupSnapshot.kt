// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.EssentialRecord
import com.etched.browser.engineapi.ProfileInfo
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.TabFolderRecord
import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppOrientation
import com.etched.browser.engineapi.WebAppRecord
import org.json.JSONArray
import org.json.JSONObject

/**
 * Complete encrypted per-device backup snapshot stored alongside sync manifests as
 * `devices/<deviceId>/backup.esync`. Allows "Restore this phone" to bring back profiles,
 * open tabs (exact order, pinned, active, desktop mode, per profile), recently closed tabs,
 * all appearance & behaviour settings, site permissions, translation exclusions, web app
 * metadata, AMO extension list, and sync toggles without breaking older vaults or peers.
 *
 * Cookies, logins, passwords, private tabs, and page form data are never included.
 */
data class BackupTabEntry(
    val url: String,
    val title: String,
    val profileId: String,
    val order: Int,
    val pinned: Boolean = false,
    val desktopMode: Boolean = false,
    val isActive: Boolean = false,
    val lastActiveMs: Long = 0L,
    val spaceId: String? = null,
    val folderId: String? = null,
)

data class BackupClosedTabEntry(
    val id: String,
    val url: String,
    val title: String,
    val profileId: String,
    val closedAtMs: Long,
)

data class BackupSitePermission(
    val contextId: String,
    val origin: String,
    val type: String,
    val allowed: Boolean,
)

data class BackupWebAppEntry(
    val id: String,
    val profileId: String,
    val name: String,
    val shortName: String,
    val startUrl: String,
    val scope: String,
    val origin: String,
    val display: String,
    val orientation: String,
    val themeColor: Int? = null,
    val backgroundColor: Int? = null,
    val createdAtMs: Long = 0L,
    val lastLaunchedAtMs: Long = 0L,
    val isSiteShortcut: Boolean = false,
    val allowedDomains: List<String> = emptyList(),
    val allowSubdomains: Boolean = true,
) {
    fun toRecord(): WebAppRecord = WebAppRecord(
        id = id,
        profileId = profileId,
        name = name,
        shortName = shortName,
        startUrl = startUrl,
        scope = scope,
        origin = origin,
        display = WebAppDisplayMode.fromRaw(display),
        orientation = WebAppOrientation.fromRaw(orientation),
        themeColorArgb = themeColor,
        backgroundColorArgb = backgroundColor,
        iconPath = "",
        createdAtMs = createdAtMs,
        lastLaunchedAtMs = lastLaunchedAtMs,
        isSiteShortcut = isSiteShortcut,
        allowedDomains = allowedDomains,
        allowSubdomains = allowSubdomains,
    )

    companion object {
        fun fromRecord(r: WebAppRecord): BackupWebAppEntry = BackupWebAppEntry(
            id = r.id,
            profileId = r.profileId,
            name = r.name,
            shortName = r.shortName,
            startUrl = r.startUrl,
            scope = r.scope,
            origin = r.origin,
            display = r.display.raw,
            orientation = r.orientation.raw,
            themeColor = r.themeColorArgb,
            backgroundColor = r.backgroundColorArgb,
            createdAtMs = r.createdAtMs,
            lastLaunchedAtMs = r.lastLaunchedAtMs,
            isSiteShortcut = r.isSiteShortcut,
            allowedDomains = r.allowedDomains,
            allowSubdomains = r.allowSubdomains,
        )
    }
}

data class DeviceBackupSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val vaultId: String,
    val deviceId: String,
    val backedUpAtMs: Long,
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val profiles: List<ProfileInfo> = emptyList(),
    val openTabs: List<BackupTabEntry> = emptyList(),
    val closedTabs: List<BackupClosedTabEntry> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val sitePermissions: List<BackupSitePermission> = emptyList(),
    val translationLanguageSettings: Map<String, String> = emptyMap(),
    val translationNeverSites: List<String> = emptyList(),
    val webApps: List<BackupWebAppEntry> = emptyList(),
    val extensions: List<SyncExtensionEntry> = emptyList(),
    val syncToggles: SyncToggles = SyncToggles(),
    val spaces: List<SpaceRecord> = emptyList(),
    val spaceFolders: List<TabFolderRecord> = emptyList(),
    val essentials: List<EssentialRecord> = emptyList(),
    val activeSpaceByProfile: Map<String, String> = emptyMap(),
) {
    fun hasMeaningfulData(): Boolean =
        profiles.count { !it.isDefault } > 0 ||
            openTabs.any { it.url != "about:blank" && it.url != "about:empty" } ||
            openTabs.size > 1 ||
            closedTabs.isNotEmpty() ||
            sitePermissions.isNotEmpty() ||
            translationLanguageSettings.isNotEmpty() ||
            translationNeverSites.isNotEmpty() ||
            webApps.isNotEmpty() ||
            spaces.any { !it.isDefault } ||
            spaceFolders.isNotEmpty() ||
            essentials.isNotEmpty()

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val BACKUP_FILE_NAME = "backup.esync"
        const val BACKUP_COLLECTION = "device_backup"
        const val BACKUP_SEQ = 0L
        const val MAX_PROFILES = 32
        const val MAX_TABS = 500
        const val MAX_CLOSED_TABS = 100
        const val MAX_PERMISSIONS = 1000
        const val MAX_TRANSLATION_LANGS = 200
        const val MAX_NEVER_SITES = 500
        const val MAX_WEB_APPS = 100
        const val MAX_SETTINGS_KEYS = 200
        const val MAX_SETTING_VALUE_LEN = 8192

        /** Returns true if [remote] carries state that must not be clobbered by a fresh empty [local]. */
        fun wouldClobberBackup(remote: DeviceBackupSnapshot?, local: DeviceBackupSnapshot): Boolean {
            if (remote == null || !remote.hasMeaningfulData()) return false
            return !local.hasMeaningfulData()
        }
    }
}

data class RestoreSummary(
    val usedFullSnapshot: Boolean,
    val restoredItems: List<String>,
    val skippedItems: List<String>,
    val excludedNotice: String = DEFAULT_EXCLUDED_NOTICE,
) {
    companion object {
        const val DEFAULT_EXCLUDED_NOTICE =
            "Cookies, logins, passwords, private tabs, and page form data do not come back."
    }
}

object DeviceBackupCodec {

    fun encode(snapshot: DeviceBackupSnapshot): ByteArray {
        val root = JSONObject().apply {
            put("schemaVersion", DeviceBackupSnapshot.CURRENT_SCHEMA_VERSION)
            put("vaultId", snapshot.vaultId)
            put("deviceId", snapshot.deviceId)
            put("backedUpAtMs", snapshot.backedUpAtMs)
            put("activeProfileId", snapshot.activeProfileId.take(64).ifBlank { DEFAULT_PROFILE_ID })

            put(
                "profiles",
                JSONArray().apply {
                    snapshot.profiles.take(DeviceBackupSnapshot.MAX_PROFILES).forEach { p ->
                        put(
                            JSONObject().apply {
                                put("id", p.id.take(64))
                                put("name", p.name.take(64))
                                put("contextId", p.contextId.take(96))
                                put("colorIndex", p.colorIndex)
                                put("icon", p.icon.take(32))
                                put("emoji", p.emoji.take(16))
                                put("isDefault", p.isDefault)
                                put("createdAtMs", p.createdAtMs)
                                put("locked", p.locked)
                            },
                        )
                    }
                },
            )

            put(
                "openTabs",
                JSONArray().apply {
                    snapshot.openTabs
                        .filter { SyncIds.isAllowedSyncUrl(it.url) || it.url == "about:blank" }
                        .take(DeviceBackupSnapshot.MAX_TABS)
                        .forEach { t ->
                            put(
                                JSONObject().apply {
                                    put("url", t.url.take(4096))
                                    put("title", t.title.take(512))
                                    put("profileId", t.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                    put("order", t.order)
                                    put("pinned", t.pinned)
                                    put("desktopMode", t.desktopMode)
                                    put("isActive", t.isActive)
                                    put("lastActiveMs", t.lastActiveMs)
                                    if (!t.spaceId.isNullOrBlank()) put("spaceId", t.spaceId.take(64))
                                    if (!t.folderId.isNullOrBlank()) put("folderId", t.folderId.take(64))
                                },
                            )
                        }
                },
            )

            put(
                "closedTabs",
                JSONArray().apply {
                    snapshot.closedTabs
                        .filter { SyncIds.isAllowedSyncUrl(it.url) }
                        .take(DeviceBackupSnapshot.MAX_CLOSED_TABS)
                        .forEach { c ->
                            put(
                                JSONObject().apply {
                                    put("id", c.id.take(64))
                                    put("url", c.url.take(4096))
                                    put("title", c.title.take(512))
                                    put("profileId", c.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                    put("closedAtMs", c.closedAtMs)
                                },
                            )
                        }
                },
            )

            put(
                "settings",
                JSONObject().apply {
                    snapshot.settings.entries
                        .take(DeviceBackupSnapshot.MAX_SETTINGS_KEYS)
                        .forEach { (k, v) ->
                            if (k.length in 1..64 && v.length <= DeviceBackupSnapshot.MAX_SETTING_VALUE_LEN) {
                                put(k, v)
                            }
                        }
                },
            )

            put(
                "sitePermissions",
                JSONArray().apply {
                    snapshot.sitePermissions
                        .take(DeviceBackupSnapshot.MAX_PERMISSIONS)
                        .forEach { sp ->
                            put(
                                JSONObject().apply {
                                    put("contextId", sp.contextId.take(96))
                                    put("origin", sp.origin.take(512))
                                    put("type", sp.type.take(48))
                                    put("allowed", sp.allowed)
                                },
                            )
                        }
                },
            )

            put(
                "translationLanguageSettings",
                JSONObject().apply {
                    snapshot.translationLanguageSettings.entries
                        .take(DeviceBackupSnapshot.MAX_TRANSLATION_LANGS)
                        .forEach { (code, setting) ->
                            if (code.length in 1..16 && setting.length in 1..32) put(code, setting)
                        }
                },
            )

            put(
                "translationNeverSites",
                JSONArray().apply {
                    snapshot.translationNeverSites
                        .take(DeviceBackupSnapshot.MAX_NEVER_SITES)
                        .forEach { host -> if (host.isNotBlank() && host.length <= 253) put(host) }
                },
            )

            put(
                "webApps",
                JSONArray().apply {
                    snapshot.webApps
                        .filter { SyncIds.isAllowedSyncUrl(it.startUrl) }
                        .take(DeviceBackupSnapshot.MAX_WEB_APPS)
                        .forEach { wa ->
                            put(
                                JSONObject().apply {
                                    put("id", wa.id.take(64))
                                    put("profileId", wa.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                    put("name", wa.name.take(128))
                                    put("shortName", wa.shortName.take(64))
                                    put("startUrl", wa.startUrl.take(2048))
                                    put("scope", wa.scope.take(2048))
                                    put("origin", wa.origin.take(512))
                                    put("display", wa.display.take(32))
                                    put("orientation", wa.orientation.take(32))
                                    if (wa.themeColor != null) put("themeColor", wa.themeColor)
                                    if (wa.backgroundColor != null) put("backgroundColor", wa.backgroundColor)
                                    put("createdAtMs", wa.createdAtMs)
                                    put("lastLaunchedAtMs", wa.lastLaunchedAtMs)
                                    put("isSiteShortcut", wa.isSiteShortcut)
                                    put("allowedDomains", JSONArray(wa.allowedDomains.take(64)))
                                    put("allowSubdomains", wa.allowSubdomains)
                                },
                            )
                        }
                },
            )

            put(
                "extensions",
                JSONArray().apply {
                    snapshot.extensions
                        .filter { SyncAmoPolicy.isAllowedAmoListingUrl(it.amoListingUrl) }
                        .take(SyncConstants.MAX_EXTENSIONS)
                        .forEach { ext ->
                            put(
                                JSONObject().apply {
                                    put("id", ext.id.take(128))
                                    put("name", ext.name.take(128))
                                    put("amoListingUrl", ext.amoListingUrl.take(512))
                                },
                            )
                        }
                },
            )

            put(
                "syncToggles",
                JSONObject().apply {
                    put("bookmarks", snapshot.syncToggles.bookmarks)
                    put("shortcuts", snapshot.syncToggles.shortcuts)
                    put("settings", snapshot.syncToggles.settings)
                    put("history", snapshot.syncToggles.history)
                    put("openTabs", snapshot.syncToggles.openTabs)
                    put("autoSync", snapshot.syncToggles.autoSync)
                },
            )

            put(
                "spaces",
                JSONArray().apply {
                    snapshot.spaces.take(DeviceBackupSnapshot.MAX_PROFILES * 16).forEach { sp ->
                        put(
                            JSONObject().apply {
                                put("id", sp.id.take(64))
                                put("profileId", sp.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                put("name", sp.name.take(64))
                                put("icon", sp.icon.take(32))
                                sp.colorHex?.let { put("colorHex", it.take(16)) }
                                put("sortOrder", sp.sortOrder)
                                put("isDefault", sp.isDefault)
                                sp.zenUuid?.let { put("zenUuid", it.take(96)) }
                            },
                        )
                    }
                },
            )

            put(
                "spaceFolders",
                JSONArray().apply {
                    snapshot.spaceFolders.take(DeviceBackupSnapshot.MAX_TABS).forEach { f ->
                        put(
                            JSONObject().apply {
                                put("id", f.id.take(64))
                                put("profileId", f.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                put("spaceId", f.spaceId.take(64))
                                f.parentFolderId?.let { put("parentFolderId", it.take(64)) }
                                put("name", f.name.take(64))
                                f.icon?.let { put("icon", it.take(32)) }
                                put("isExpanded", f.isExpanded)
                                put("sortOrder", f.sortOrder)
                                f.zenFolderId?.let { put("zenFolderId", it.take(96)) }
                            },
                        )
                    }
                },
            )

            put(
                "essentials",
                JSONArray().apply {
                    snapshot.essentials
                        .filter { SyncIds.isAllowedSyncUrl(it.url) }
                        .take(DeviceBackupSnapshot.MAX_WEB_APPS)
                        .forEach { e ->
                            put(
                                JSONObject().apply {
                                    put("id", e.id.take(64))
                                    put("profileId", e.profileId.take(64).ifBlank { DEFAULT_PROFILE_ID })
                                    put("url", e.url.take(2048))
                                    put("title", e.title.take(128))
                                    e.icon?.let { put("icon", it.take(64)) }
                                    put("sortOrder", e.sortOrder)
                                    e.zenTabId?.let { put("zenTabId", it.take(96)) }
                                },
                            )
                        }
                },
            )

            put(
                "activeSpaceByProfile",
                JSONObject().apply {
                    snapshot.activeSpaceByProfile.entries
                        .take(DeviceBackupSnapshot.MAX_PROFILES)
                        .forEach { (pid, sid) ->
                            if (pid.isNotBlank() && sid.isNotBlank()) put(pid.take(64), sid.take(64))
                        }
                },
            )
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): DeviceBackupSnapshot? {
        if (bytes.isEmpty() || bytes.size > 4 * 1024 * 1024) return null
        val o = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val version = o.optInt("schemaVersion", -1)
        if (version != DeviceBackupSnapshot.CURRENT_SCHEMA_VERSION) return null
        val vaultId = o.optString("vaultId", "").take(96).ifBlank { return null }
        val deviceId = o.optString("deviceId", "").take(96).ifBlank { return null }
        val backedUpAtMs = o.optLong("backedUpAtMs", 0L).coerceAtLeast(0L)
        val activeProfileId = if (!o.has("activeProfileId")) {
            DEFAULT_PROFILE_ID
        } else {
            o.optString("activeProfileId", "").take(64).trim()
        }

        val profiles = ArrayList<ProfileInfo>()
        o.optJSONArray("profiles")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_PROFILES)) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optString("id", "").take(64).ifBlank { continue }
                val name = p.optString("name", "").take(64).ifBlank { continue }
                val ctx = p.optString("contextId", id).take(96).ifBlank { id }
                profiles.add(
                    ProfileInfo(
                        id = id,
                        name = name,
                        contextId = ctx,
                        colorIndex = p.optInt("colorIndex", 0),
                        icon = p.optString("icon", "user").take(32).ifBlank { "user" },
                        emoji = p.optString("emoji", "").take(16),
                        isDefault = p.optBoolean("isDefault", id == DEFAULT_PROFILE_ID),
                        createdAtMs = p.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                        locked = p.optBoolean("locked", false),
                    ),
                )
            }
        }

        val openTabs = ArrayList<BackupTabEntry>()
        o.optJSONArray("openTabs")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_TABS)) {
                val t = arr.optJSONObject(i) ?: continue
                val url = t.optString("url", "").take(4096)
                if (url.isBlank() || (!SyncIds.isAllowedSyncUrl(url) && url != "about:blank")) continue
                openTabs.add(
                    BackupTabEntry(
                        url = url,
                        title = t.optString("title", "").take(512),
                        profileId = if (!t.has("profileId")) DEFAULT_PROFILE_ID else t.optString("profileId", "").take(64).trim(),
                        order = t.optInt("order", i),
                        pinned = t.optBoolean("pinned", false),
                        desktopMode = t.optBoolean("desktopMode", false),
                        isActive = t.optBoolean("isActive", false),
                        lastActiveMs = t.optLong("lastActiveMs", 0L).coerceAtLeast(0L),
                        spaceId = t.optString("spaceId", "").take(64).ifBlank { null },
                        folderId = t.optString("folderId", "").take(64).ifBlank { null },
                    ),
                )
            }
        }

        val closedTabs = ArrayList<BackupClosedTabEntry>()
        o.optJSONArray("closedTabs")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_CLOSED_TABS)) {
                val c = arr.optJSONObject(i) ?: continue
                val url = c.optString("url", "").take(4096)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val id = c.optString("id", "").take(64).ifBlank { continue }
                closedTabs.add(
                    BackupClosedTabEntry(
                        id = id,
                        url = url,
                        title = c.optString("title", "").take(512),
                        profileId = if (!c.has("profileId")) DEFAULT_PROFILE_ID else c.optString("profileId", "").take(64).trim(),
                        closedAtMs = c.optLong("closedAtMs", 0L).coerceAtLeast(0L),
                    ),
                )
            }
        }

        val settings = LinkedHashMap<String, String>()
        o.optJSONObject("settings")?.let { so ->
            val keys = so.keys()
            var count = 0
            while (keys.hasNext() && count < DeviceBackupSnapshot.MAX_SETTINGS_KEYS) {
                val k = keys.next()
                val v = so.optString(k, "")
                if (k.length in 1..64 && v.length <= DeviceBackupSnapshot.MAX_SETTING_VALUE_LEN && !so.isNull(k)) {
                    settings[k] = v
                    count++
                }
            }
        }

        val perms = ArrayList<BackupSitePermission>()
        o.optJSONArray("sitePermissions")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_PERMISSIONS)) {
                val sp = arr.optJSONObject(i) ?: continue
                val ctx = sp.optString("contextId", "").take(96).ifBlank { continue }
                val origin = sp.optString("origin", "").take(512).ifBlank { continue }
                val type = sp.optString("type", "").take(48).ifBlank { continue }
                if (SitePermissionType.entries.none { it.name == type }) continue
                perms.add(
                    BackupSitePermission(
                        contextId = ctx,
                        origin = origin,
                        type = type,
                        allowed = sp.optBoolean("allowed", false),
                    ),
                )
            }
        }

        val transLangs = LinkedHashMap<String, String>()
        o.optJSONObject("translationLanguageSettings")?.let { to ->
            val keys = to.keys()
            var count = 0
            while (keys.hasNext() && count < DeviceBackupSnapshot.MAX_TRANSLATION_LANGS) {
                val k = keys.next()
                val v = to.optString(k, "")
                if (k.length in 1..16 && v in setOf("OFFER", "ALWAYS", "NEVER")) {
                    transLangs[k] = v
                    count++
                }
            }
        }

        val neverSites = ArrayList<String>()
        o.optJSONArray("translationNeverSites")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_NEVER_SITES)) {
                val host = arr.optString(i, "").trim().take(253)
                if (host.isNotEmpty() && !host.contains('/') && !host.contains(' ')) {
                    neverSites.add(host)
                }
            }
        }

        val webApps = ArrayList<BackupWebAppEntry>()
        o.optJSONArray("webApps")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_WEB_APPS)) {
                val wa = arr.optJSONObject(i) ?: continue
                val startUrl = wa.optString("startUrl", "").take(2048)
                if (!SyncIds.isAllowedSyncUrl(startUrl)) continue
                val id = wa.optString("id", "").take(64).ifBlank { continue }
                val name = wa.optString("name", "").take(128).ifBlank { continue }
                val scope = wa.optString("scope", startUrl).take(2048)
                val origin = wa.optString("origin", "").take(512).ifBlank { continue }
                webApps.add(
                    BackupWebAppEntry(
                        id = id,
                        profileId = wa.optString("profileId", DEFAULT_PROFILE_ID).take(64).ifBlank { DEFAULT_PROFILE_ID },
                        name = name,
                        shortName = wa.optString("shortName", name).take(64),
                        startUrl = startUrl,
                        scope = scope,
                        origin = origin,
                        display = wa.optString("display", "standalone").take(32),
                        orientation = wa.optString("orientation", "any").take(32),
                        themeColor = if (wa.has("themeColor") && !wa.isNull("themeColor")) wa.optInt("themeColor") else null,
                        backgroundColor = if (wa.has("backgroundColor") && !wa.isNull("backgroundColor")) wa.optInt("backgroundColor") else null,
                        createdAtMs = wa.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                        lastLaunchedAtMs = wa.optLong("lastLaunchedAtMs", 0L).coerceAtLeast(0L),
                        isSiteShortcut = wa.optBoolean("isSiteShortcut", false),
                        allowedDomains = wa.optJSONArray("allowedDomains")?.let { da ->
                            (0 until minOf(da.length(), 64)).mapNotNull { j -> da.optString(j, "").trim().ifBlank { null } }
                        }.orEmpty(),
                        allowSubdomains = wa.optBoolean("allowSubdomains", true),
                    ),
                )
            }
        }

        val extensions = ArrayList<SyncExtensionEntry>()
        o.optJSONArray("extensions")?.let { arr ->
            for (i in 0 until minOf(arr.length(), SyncConstants.MAX_EXTENSIONS)) {
                val ext = arr.optJSONObject(i) ?: continue
                val id = ext.optString("id", "").take(128).ifBlank { continue }
                val name = ext.optString("name", id).take(128).ifBlank { id }
                val amo = ext.optString("amoListingUrl", "").take(512)
                if (!SyncAmoPolicy.isAllowedAmoListingUrl(amo)) continue
                extensions.add(SyncExtensionEntry(id = id, name = name, amoListingUrl = amo))
            }
        }

        val togglesObj = o.optJSONObject("syncToggles")
        val syncToggles = if (togglesObj != null) {
            SyncToggles(
                bookmarks = togglesObj.optBoolean("bookmarks", true),
                shortcuts = togglesObj.optBoolean("shortcuts", true),
                settings = togglesObj.optBoolean("settings", true),
                history = togglesObj.optBoolean("history", false),
                openTabs = togglesObj.optBoolean("openTabs", false),
                autoSync = togglesObj.optBoolean("autoSync", true),
            )
        } else {
            SyncToggles()
        }

        val spaces = ArrayList<SpaceRecord>()
        o.optJSONArray("spaces")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_PROFILES * 16)) {
                val sp = arr.optJSONObject(i) ?: continue
                val id = sp.optString("id", "").take(64).ifBlank { continue }
                val name = sp.optString("name", "").take(64).ifBlank { continue }
                spaces.add(
                    SpaceRecord(
                        id = id,
                        profileId = sp.optString("profileId", DEFAULT_PROFILE_ID).take(64).ifBlank { DEFAULT_PROFILE_ID },
                        name = name,
                        icon = sp.optString("icon", "globe").take(32).ifBlank { "globe" },
                        colorHex = sp.optString("colorHex", "").take(16).ifBlank { null },
                        sortOrder = sp.optInt("sortOrder", i),
                        isDefault = sp.optBoolean("isDefault", false),
                        zenUuid = sp.optString("zenUuid", "").take(96).ifBlank { null },
                    ),
                )
            }
        }

        val spaceFolders = ArrayList<TabFolderRecord>()
        o.optJSONArray("spaceFolders")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_TABS)) {
                val f = arr.optJSONObject(i) ?: continue
                val id = f.optString("id", "").take(64).ifBlank { continue }
                val sid = f.optString("spaceId", "").take(64).ifBlank { continue }
                val name = f.optString("name", "").take(64).ifBlank { continue }
                spaceFolders.add(
                    TabFolderRecord(
                        id = id,
                        profileId = f.optString("profileId", DEFAULT_PROFILE_ID).take(64).ifBlank { DEFAULT_PROFILE_ID },
                        spaceId = sid,
                        parentFolderId = f.optString("parentFolderId", "").take(64).ifBlank { null },
                        name = name,
                        icon = f.optString("icon", "").take(32).ifBlank { null },
                        isExpanded = f.optBoolean("isExpanded", true),
                        sortOrder = f.optInt("sortOrder", i),
                        zenFolderId = f.optString("zenFolderId", "").take(96).ifBlank { null },
                    ),
                )
            }
        }

        val essentials = ArrayList<EssentialRecord>()
        o.optJSONArray("essentials")?.let { arr ->
            for (i in 0 until minOf(arr.length(), DeviceBackupSnapshot.MAX_WEB_APPS)) {
                val e = arr.optJSONObject(i) ?: continue
                val id = e.optString("id", "").take(64).ifBlank { continue }
                val url = e.optString("url", "").take(2048)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                essentials.add(
                    EssentialRecord(
                        id = id,
                        profileId = e.optString("profileId", DEFAULT_PROFILE_ID).take(64).ifBlank { DEFAULT_PROFILE_ID },
                        url = url,
                        title = e.optString("title", url).take(128).ifBlank { url },
                        icon = e.optString("icon", "").take(64).ifBlank { null },
                        sortOrder = e.optInt("sortOrder", i),
                        zenTabId = e.optString("zenTabId", "").take(96).ifBlank { null },
                    ),
                )
            }
        }

        val activeSpaceByProfile = LinkedHashMap<String, String>()
        o.optJSONObject("activeSpaceByProfile")?.let { ao ->
            val keys = ao.keys()
            var count = 0
            while (keys.hasNext() && count < DeviceBackupSnapshot.MAX_PROFILES) {
                val pid = keys.next()
                val sid = ao.optString(pid, "").take(64)
                if (pid.isNotBlank() && sid.isNotBlank() && !ao.isNull(pid)) {
                    activeSpaceByProfile[pid.take(64)] = sid
                    count++
                }
            }
        }

        return DeviceBackupSnapshot(
            schemaVersion = version,
            vaultId = vaultId,
            deviceId = deviceId,
            backedUpAtMs = backedUpAtMs,
            activeProfileId = activeProfileId,
            profiles = profiles,
            openTabs = openTabs.sortedBy { it.order },
            closedTabs = closedTabs,
            settings = settings,
            sitePermissions = perms,
            translationLanguageSettings = transLangs,
            translationNeverSites = neverSites,
            webApps = webApps,
            extensions = extensions,
            syncToggles = syncToggles,
            spaces = spaces,
            spaceFolders = spaceFolders,
            essentials = essentials,
            activeSpaceByProfile = activeSpaceByProfile,
        )
    }

    fun toSitePermissionRecords(perms: List<BackupSitePermission>): Map<String, List<SitePermissionRecord>> {
        val grouped = LinkedHashMap<String, MutableList<SitePermissionRecord>>()
        for (p in perms) {
            val type = runCatching { SitePermissionType.valueOf(p.type) }.getOrNull() ?: continue
            grouped.getOrPut(p.contextId) { ArrayList() }.add(
                SitePermissionRecord(origin = p.origin, type = type, allowed = p.allowed),
            )
        }
        return grouped
    }
}
