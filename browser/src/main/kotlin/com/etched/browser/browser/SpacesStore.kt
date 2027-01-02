// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.EssentialRecord
import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.TabFolderRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SpacesUiState(
    val profileId: String = DEFAULT_PROFILE_ID,
    val spaces: List<SpaceRecord> = emptyList(),
    val activeSpaceId: String = "",
    val folders: List<TabFolderRecord> = emptyList(),
    val essentials: List<EssentialRecord> = emptyList(),
)

/**
 * Atomic JSON store for Spaces, Folders, and Essentials, strictly scoped by `profileId`.
 * Private tabs never touch this store.
 */
class SpacesStore(
    filesDir: File,
    private val writeExecutor: java.util.concurrent.Executor = defaultWriteExecutor(),
    loadSynchronously: Boolean = true,
) {
    private val file = File(filesDir, "spaces.json")
    private val backupFile = File(filesDir, "spaces.json.bak")
    private val lock = Any()
    private val diskLock = Any()
    @Volatile
    private var writeSeq = 0L
    @Volatile
    private var writtenSeq = 0L
    @Volatile
    private var latestPayload: String? = null
    @Volatile
    private var loadedFromDisk = false
    @Volatile
    private var diskLoadFailed = false

    @Volatile
    var onSpacesChanged: (() -> Unit)? = null

    private var allSpaces = ArrayList<SpaceRecord>()
    private var allFolders = ArrayList<TabFolderRecord>()
    private var allEssentials = ArrayList<EssentialRecord>()
    private var activeSpaceByProfile = HashMap<String, String>()

    private val _state = MutableStateFlow(SpacesUiState())
    val state: StateFlow<SpacesUiState> = _state.asStateFlow()

    init {
        if (loadSynchronously) {
            synchronized(lock) {
                ensureLoadedLocked()
            }
        }
    }

    fun spacesForProfile(profileId: String): List<SpaceRecord> = synchronized(lock) {
        ensureLoadedLocked()
        allSpaces.filter { it.profileId == profileId }.sortedBy { it.sortOrder }
    }

    fun foldersForSpace(profileId: String, spaceId: String): List<TabFolderRecord> = synchronized(lock) {
        ensureLoadedLocked()
        allFolders.filter { it.profileId == profileId && it.spaceId == spaceId }.sortedBy { it.sortOrder }
    }

    fun essentialsForProfile(profileId: String): List<EssentialRecord> = synchronized(lock) {
        ensureLoadedLocked()
        dedupeEssentials(allEssentials.filter { it.profileId == profileId }.sortedBy { it.sortOrder })
    }

    fun loadForProfile(profileId: String) {
        synchronized(lock) {
            ensureLoadedLocked()
            ensureDefaultSpaceLocked(profileId)
            publishLocked(profileId)
        }
    }

    fun selectSpace(profileId: String, spaceId: String) {
        synchronized(lock) {
            ensureLoadedLocked()
            if (allSpaces.none { it.profileId == profileId && it.id == spaceId }) return
            activeSpaceByProfile[profileId] = spaceId
            writeToDiskLocked(userMutation = true)
            publishLocked(profileId)
        }
    }

    fun createSpace(
        profileId: String,
        name: String,
        icon: String = "globe",
        colorHex: String? = null,
        zenUuid: String? = null,
        selectAfterCreate: Boolean = true,
    ): SpaceRecord {
        val cleanName = name.trim().ifBlank { "Space" }.take(40)
        val created = synchronized(lock) {
            ensureLoadedLocked()
            ensureDefaultSpaceLocked(profileId)
            val nextOrder = (allSpaces.filter { it.profileId == profileId }.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val space = SpaceRecord(
                id = "sp_" + UUID.randomUUID().toString().replace("-", "").take(12),
                profileId = profileId,
                name = cleanName,
                icon = icon,
                colorHex = colorHex,
                sortOrder = nextOrder,
                isDefault = false,
                zenUuid = zenUuid,
            )
            allSpaces.add(space)
            if (selectAfterCreate) {
                activeSpaceByProfile[profileId] = space.id
            }
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId || selectAfterCreate) {
                publishLocked(profileId)
            }
            space
        }
        onSpacesChanged?.invoke()
        return created
    }

    fun renameSpace(profileId: String, spaceId: String, name: String) {
        val cleanName = name.trim().ifBlank { return }.take(40)
        val changed = synchronized(lock) {
            ensureLoadedLocked()
            val idx = allSpaces.indexOfFirst { it.profileId == profileId && it.id == spaceId }
            if (idx < 0) return@synchronized false
            allSpaces[idx] = allSpaces[idx].copy(name = cleanName)
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (changed) onSpacesChanged?.invoke()
    }

    fun deleteSpace(profileId: String, spaceId: String): Boolean {
        val removed = synchronized(lock) {
            ensureLoadedLocked()
            val target = allSpaces.firstOrNull { it.profileId == profileId && it.id == spaceId }
                ?: return@synchronized false
            if (target.isDefault) return@synchronized false
            allSpaces.removeAll { it.profileId == profileId && it.id == spaceId }
            allFolders.removeAll { it.profileId == profileId && it.spaceId == spaceId }
            val fallback = ensureDefaultSpaceLocked(profileId)
            if (activeSpaceByProfile[profileId] == spaceId) {
                activeSpaceByProfile[profileId] = fallback.id
            }
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (removed) onSpacesChanged?.invoke()
        return removed
    }

    fun createFolder(
        profileId: String,
        spaceId: String,
        name: String,
        parentFolderId: String? = null,
        zenFolderId: String? = null,
    ): TabFolderRecord {
        val cleanName = name.trim().ifBlank { "Folder" }.take(40)
        val created = synchronized(lock) {
            ensureLoadedLocked()
            val resolvedSpaceId = spaceId.ifBlank { ensureDefaultSpaceLocked(profileId).id }
            val nextOrder = (allFolders.filter { it.profileId == profileId && it.spaceId == resolvedSpaceId }
                .maxOfOrNull { it.sortOrder } ?: -1) + 1
            val folder = TabFolderRecord(
                id = "fld_" + UUID.randomUUID().toString().replace("-", "").take(12),
                profileId = profileId,
                spaceId = resolvedSpaceId,
                parentFolderId = parentFolderId,
                name = cleanName,
                sortOrder = nextOrder,
                zenFolderId = zenFolderId,
            )
            allFolders.add(folder)
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            folder
        }
        onSpacesChanged?.invoke()
        return created
    }

    fun toggleFolderExpanded(profileId: String, folderId: String) {
        synchronized(lock) {
            ensureLoadedLocked()
            val idx = allFolders.indexOfFirst { it.profileId == profileId && it.id == folderId }
            if (idx < 0) return
            allFolders[idx] = allFolders[idx].copy(isExpanded = !allFolders[idx].isExpanded)
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
        }
    }

    fun deleteFolder(profileId: String, folderId: String) {
        val deleted = synchronized(lock) {
            ensureLoadedLocked()
            val target = allFolders.firstOrNull { it.profileId == profileId && it.id == folderId }
                ?: return@synchronized false
            for (i in allFolders.indices) {
                val f = allFolders[i]
                if (f.profileId == profileId && f.parentFolderId == folderId) {
                    allFolders[i] = f.copy(parentFolderId = target.parentFolderId)
                }
            }
            allFolders.removeAll { it.profileId == profileId && it.id == folderId }
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (deleted) onSpacesChanged?.invoke()
    }

    fun addEssential(
        profileId: String,
        url: String,
        title: String,
        zenTabId: String? = null,
    ): EssentialRecord? {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val cleanTitle = title.trim().ifBlank { cleanUrl }.take(64)
        var added = false
        val rec = synchronized(lock) {
            ensureLoadedLocked()
            val targetKey = SearchEssentialsRules.matchKey(cleanUrl)
            val existing = allEssentials.firstOrNull {
                it.profileId == profileId && (
                    SearchEssentialsRules.matchKey(it.url) == targetKey ||
                        (!zenTabId.isNullOrBlank() && it.zenTabId == zenTabId)
                    )
            }
            if (existing != null) return@synchronized existing
            val nextOrder = (allEssentials.filter { it.profileId == profileId }.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val created = EssentialRecord(
                id = "ess_" + UUID.randomUUID().toString().replace("-", "").take(12),
                profileId = profileId,
                url = cleanUrl,
                title = cleanTitle,
                sortOrder = nextOrder,
                zenTabId = zenTabId,
            )
            allEssentials.add(created)
            added = true
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            created
        }
        if (added) onSpacesChanged?.invoke()
        return rec
    }

    fun removeEssential(profileId: String, essentialId: String) {
        val removed = synchronized(lock) {
            ensureLoadedLocked()
            val ok = allEssentials.removeAll { it.profileId == profileId && it.id == essentialId }
            if (!ok) return@synchronized false
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (removed) onSpacesChanged?.invoke()
    }

    fun renameEssential(profileId: String, essentialId: String, title: String) {
        val clean = title.trim().take(64)
        val changed = synchronized(lock) {
            ensureLoadedLocked()
            val idx = allEssentials.indexOfFirst { it.profileId == profileId && it.id == essentialId }
            if (idx < 0) return@synchronized false
            val cur = allEssentials[idx]
            allEssentials[idx] = cur.copy(title = clean.ifBlank { SearchEssentialsRules.hostOf(cur.url).ifEmpty { cur.url } })
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (changed) onSpacesChanged?.invoke()
    }

    fun moveEssential(profileId: String, essentialId: String, offset: Int) {
        if (offset == 0) return
        val moved = synchronized(lock) {
            ensureLoadedLocked()
            val scoped = allEssentials.filter { it.profileId == profileId }.sortedBy { it.sortOrder }.toMutableList()
            val index = scoped.indexOfFirst { it.id == essentialId }
            val target = index + offset
            if (index < 0 || target !in scoped.indices) return@synchronized false
            scoped.add(target, scoped.removeAt(index))
            val reindexed = scoped.mapIndexed { order, rec -> rec.copy(sortOrder = order) }
            allEssentials.removeAll { it.profileId == profileId }
            allEssentials.addAll(reindexed)
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(profileId)
            }
            true
        }
        if (moved) onSpacesChanged?.invoke()
    }

    fun deleteForProfile(profileId: String) {
        synchronized(lock) {
            ensureLoadedLocked()
            allSpaces.removeAll { it.profileId == profileId }
            allFolders.removeAll { it.profileId == profileId }
            allEssentials.removeAll { it.profileId == profileId }
            activeSpaceByProfile.remove(profileId)
            writeToDiskLocked(userMutation = true)
            if (_state.value.profileId == profileId) {
                publishLocked(DEFAULT_PROFILE_ID)
            }
        }
        onSpacesChanged?.invoke()
    }

    data class SpacesBackupData(
        val spaces: List<SpaceRecord>,
        val folders: List<TabFolderRecord>,
        val essentials: List<EssentialRecord>,
        val activeSpaceByProfile: Map<String, String>,
    )

    fun exportAllForBackup(): SpacesBackupData = synchronized(lock) {
        ensureLoadedLocked()
        SpacesBackupData(
            spaces = allSpaces.toList(),
            folders = allFolders.toList(),
            essentials = allEssentials.toList(),
            activeSpaceByProfile = activeSpaceByProfile.toMap(),
        )
    }

    /** Non-destructively merges spaces, folders, and essentials from a device backup snapshot. */
    fun mergeRestoredSpaces(
        spaces: List<SpaceRecord>,
        folders: List<TabFolderRecord>,
        essentials: List<EssentialRecord>,
        activeByProfile: Map<String, String>,
        knownProfileIds: Set<String>,
    ): Int {
        var added = 0
        synchronized(lock) {
            ensureLoadedLocked()
            for (sp in spaces) {
                if (sp.profileId !in knownProfileIds) continue
                if (allSpaces.none { it.profileId == sp.profileId && it.id == sp.id }) {
                    allSpaces.add(sp)
                    added++
                }
            }
            for (f in folders) {
                if (f.profileId !in knownProfileIds) continue
                if (allFolders.none { it.profileId == f.profileId && it.id == f.id }) {
                    allFolders.add(f)
                    added++
                }
            }
            for (e in essentials) {
                if (e.profileId !in knownProfileIds) continue
                val key = SearchEssentialsRules.matchKey(e.url)
                if (allEssentials.none {
                        it.profileId == e.profileId && (
                            it.id == e.id ||
                                SearchEssentialsRules.matchKey(it.url) == key ||
                                (!e.zenTabId.isNullOrBlank() && it.zenTabId == e.zenTabId)
                            )
                    }
                ) {
                    allEssentials.add(e)
                    added++
                }
            }
            for ((pid, sid) in activeByProfile) {
                if (pid in knownProfileIds && allSpaces.any { it.profileId == pid && it.id == sid }) {
                    activeSpaceByProfile[pid] = sid
                }
            }
            if (added > 0 || activeByProfile.isNotEmpty()) {
                writeToDiskLocked(userMutation = true)
                publishLocked(_state.value.profileId)
            }
        }
        return added
    }

    /** Atomically replaces all spaces, folders, and essentials from a validated backup snapshot. */
    fun replaceRestoredSpaces(
        spaces: List<SpaceRecord>,
        folders: List<TabFolderRecord>,
        essentials: List<EssentialRecord>,
        activeByProfile: Map<String, String>,
        knownProfileIds: Set<String>,
    ): Int {
        var count = 0
        synchronized(lock) {
            ensureLoadedLocked()
            allSpaces.clear()
            allFolders.clear()
            allEssentials.clear()
            activeSpaceByProfile.clear()

            for (sp in spaces) {
                if (sp.profileId !in knownProfileIds) continue
                allSpaces.add(sp)
                count++
            }
            for (f in folders) {
                if (f.profileId !in knownProfileIds) continue
                allFolders.add(f)
                count++
            }
            for (e in essentials) {
                if (e.profileId !in knownProfileIds) continue
                allEssentials.add(e)
                count++
            }
            for (pid in knownProfileIds) {
                ensureDefaultSpaceLocked(pid)
            }
            for ((pid, sid) in activeByProfile) {
                if (pid in knownProfileIds && allSpaces.any { it.profileId == pid && it.id == sid }) {
                    activeSpaceByProfile[pid] = sid
                }
            }
            writeToDiskLocked(userMutation = true)
            publishLocked(_state.value.profileId)
        }
        return count
    }

    /** Ensures any queued async write is flushed to disk (call from onStop before process kill). */
    fun flush(timeoutMs: Long = 1_500L) {
        val targetSeq: Long
        val payload: String
        synchronized(lock) {
            targetSeq = writeSeq
            payload = latestPayload ?: return
            if (writtenSeq >= targetSeq) return
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (writtenSeq < targetSeq && System.currentTimeMillis() < deadline) {
            synchronized(diskLock) {
                if (writtenSeq < targetSeq && latestPayload != null) {
                    runCatching {
                        AtomicFiles.writeUtf8WithBackup(file, latestPayload!!)
                        writtenSeq = writeSeq
                    }
                    return
                }
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (loadedFromDisk) return
        loadedFromDisk = true
        readFromDiskLocked()
    }

    private fun ensureDefaultSpaceLocked(profileId: String): SpaceRecord {
        val existing = allSpaces.firstOrNull { it.profileId == profileId && it.isDefault }
            ?: allSpaces.firstOrNull { it.profileId == profileId }
        if (existing != null) {
            if (activeSpaceByProfile[profileId].isNullOrBlank()) {
                activeSpaceByProfile[profileId] = existing.id
            }
            return existing
        }
        val def = SpaceRecord(
            id = "sp_default_$profileId",
            profileId = profileId,
            name = "Main",
            icon = "globe",
            sortOrder = 0,
            isDefault = true,
        )
        allSpaces.add(def)
        activeSpaceByProfile[profileId] = def.id
        // Never overwrite an unreadable spaces.json with just the synthetic default space.
        if (!diskLoadFailed) {
            writeToDiskLocked(userMutation = false)
        }
        return def
    }

    private fun publishLocked(profileId: String) {
        val spaces = allSpaces.filter { it.profileId == profileId }.sortedBy { it.sortOrder }
        val activeId = activeSpaceByProfile[profileId]
            ?.takeIf { id -> spaces.any { it.id == id } }
            ?: spaces.firstOrNull()?.id.orEmpty()
        val folders = allFolders.filter { it.profileId == profileId && it.spaceId == activeId }
            .sortedBy { it.sortOrder }
        val essentials = dedupeEssentials(
            allEssentials.filter { it.profileId == profileId }.sortedBy { it.sortOrder },
        )
        _state.value = SpacesUiState(
            profileId = profileId,
            spaces = spaces,
            activeSpaceId = activeId,
            folders = folders,
            essentials = essentials,
        )
    }

    private fun readFromDiskLocked() {
        if (!file.isFile && !backupFile.isFile) {
            diskLoadFailed = false
            return
        }
        if (file.isFile && parseSpacesFileLocked(file)) {
            diskLoadFailed = false
            return
        }
        if (backupFile.isFile && parseSpacesFileLocked(backupFile)) {
            diskLoadFailed = false
            return
        }
        if (file.isFile) {
            diskLoadFailed = true
            android.util.Log.w(TAG, "spaces.json unreadable; preserving existing file without overwriting")
        }
    }

    private fun parseProfileId(o: JSONObject): String? {
        if (!o.has("profileId")) return DEFAULT_PROFILE_ID
        if (o.isNull("profileId")) return null
        val raw = o.optString("profileId").trim()
        return if (raw.isEmpty() || raw == "null") null else raw
    }

    private fun parseSpacesFileLocked(source: File): Boolean = runCatching {
        val root = JSONObject(source.readText(Charsets.UTF_8))
        val parsedSpaces = ArrayList<SpaceRecord>()
        val parsedFolders = ArrayList<TabFolderRecord>()
        val parsedEssentials = ArrayList<EssentialRecord>()
        val parsedActive = HashMap<String, String>()

        val spArr = root.optJSONArray("spaces") ?: JSONArray()
        for (i in 0 until spArr.length()) {
            val o = spArr.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val pid = parseProfileId(o) ?: continue
            parsedSpaces.add(
                SpaceRecord(
                    id = id,
                    profileId = pid,
                    name = o.optString("name", "Space"),
                    icon = o.optString("icon", "globe"),
                    colorHex = o.optString("colorHex").takeIf { it.isNotBlank() && it != "null" },
                    sortOrder = o.optInt("sortOrder", i),
                    isDefault = o.optBoolean("isDefault", false),
                    zenUuid = o.optString("zenUuid").takeIf { it.isNotBlank() && it != "null" },
                ),
            )
        }
        val fldArr = root.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until fldArr.length()) {
            val o = fldArr.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val pid = parseProfileId(o) ?: continue
            val sid = o.optString("spaceId").takeIf { it.isNotBlank() } ?: continue
            parsedFolders.add(
                TabFolderRecord(
                    id = id,
                    profileId = pid,
                    spaceId = sid,
                    parentFolderId = o.optString("parentFolderId").takeIf { it.isNotBlank() && it != "null" },
                    name = o.optString("name", "Folder"),
                    icon = o.optString("icon").takeIf { it.isNotBlank() && it != "null" },
                    isExpanded = o.optBoolean("isExpanded", true),
                    sortOrder = o.optInt("sortOrder", i),
                    zenFolderId = o.optString("zenFolderId").takeIf { it.isNotBlank() && it != "null" },
                ),
            )
        }
        val essArr = root.optJSONArray("essentials") ?: JSONArray()
        for (i in 0 until essArr.length()) {
            val o = essArr.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val pid = parseProfileId(o) ?: continue
            val url = o.optString("url").takeIf { it.isNotBlank() } ?: continue
            parsedEssentials.add(
                EssentialRecord(
                    id = id,
                    profileId = pid,
                    url = url,
                    title = o.optString("title", url),
                    icon = o.optString("icon").takeIf { it.isNotBlank() && it != "null" },
                    sortOrder = o.optInt("sortOrder", i),
                    zenTabId = o.optString("zenTabId").takeIf { it.isNotBlank() && it != "null" },
                ),
            )
        }
        val activeObj = root.optJSONObject("activeSpaceByProfile")
        if (activeObj != null) {
            val keys = activeObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = activeObj.optString(k)
                if (v.isNotBlank()) parsedActive[k] = v
            }
        }
        allSpaces = parsedSpaces
        allFolders = parsedFolders
        allEssentials = parsedEssentials
        activeSpaceByProfile = parsedActive
        true
    }.getOrDefault(false)

    private fun writeToDiskLocked(userMutation: Boolean) {
        if (diskLoadFailed) {
            if (!userMutation) return
            // Preserve the unreadable file before overwriting with a user-initiated edit.
            runCatching {
                val corrupt = File(file.parentFile, "${file.name}.corrupt")
                if (file.isFile && !corrupt.exists()) {
                    file.copyTo(corrupt, overwrite = false)
                }
            }
            diskLoadFailed = false
        }
        runCatching {
            val root = JSONObject().apply {
                put(
                    "spaces",
                    JSONArray().apply {
                        allSpaces.forEach { s ->
                            put(
                                JSONObject().apply {
                                    put("id", s.id)
                                    put("profileId", s.profileId)
                                    put("name", s.name)
                                    put("icon", s.icon)
                                    if (s.colorHex != null) put("colorHex", s.colorHex)
                                    put("sortOrder", s.sortOrder)
                                    put("isDefault", s.isDefault)
                                    if (s.zenUuid != null) put("zenUuid", s.zenUuid)
                                },
                            )
                        }
                    },
                )
                put(
                    "folders",
                    JSONArray().apply {
                        allFolders.forEach { f ->
                            put(
                                JSONObject().apply {
                                    put("id", f.id)
                                    put("profileId", f.profileId)
                                    put("spaceId", f.spaceId)
                                    if (f.parentFolderId != null) put("parentFolderId", f.parentFolderId)
                                    put("name", f.name)
                                    if (f.icon != null) put("icon", f.icon)
                                    put("isExpanded", f.isExpanded)
                                    put("sortOrder", f.sortOrder)
                                    if (f.zenFolderId != null) put("zenFolderId", f.zenFolderId)
                                },
                            )
                        }
                    },
                )
                put(
                    "essentials",
                    JSONArray().apply {
                        allEssentials.forEach { e ->
                            put(
                                JSONObject().apply {
                                    put("id", e.id)
                                    put("profileId", e.profileId)
                                    put("url", e.url)
                                    put("title", e.title)
                                    if (e.icon != null) put("icon", e.icon)
                                    put("sortOrder", e.sortOrder)
                                    if (e.zenTabId != null) put("zenTabId", e.zenTabId)
                                },
                            )
                        }
                    },
                )
                put("activeSpaceByProfile", JSONObject(activeSpaceByProfile as Map<*, *>))
            }
            val payload = root.toString()
            latestPayload = payload
            val seq = ++writeSeq
            writeExecutor.execute {
                synchronized(diskLock) {
                    if (seq == writeSeq) {
                        runCatching {
                            AtomicFiles.writeUtf8WithBackup(file, payload)
                            writtenSeq = seq
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "SpacesStore"

        /**
         * Deduplicates essentials by normalized URL and non-blank Zen tab ID without
         * deleting any stored records on disk.
         */
        fun dedupeEssentials(items: List<EssentialRecord>): List<EssentialRecord> {
            if (items.size <= 1) return items
            val seenUrls = HashSet<String>(items.size)
            val seenZenIds = HashSet<String>(items.size)
            return items.filter { item ->
                val urlKey = SearchEssentialsRules.matchKey(item.url)
                val zenId = item.zenTabId?.takeIf { it.isNotBlank() }
                val newUrl = seenUrls.add(urlKey)
                val newZen = zenId == null || seenZenIds.add(zenId)
                newUrl && newZen
            }
        }

        private fun defaultWriteExecutor(): java.util.concurrent.Executor = java.util.concurrent.Executor { task ->
            val onMain = runCatching {
                android.os.Looper.getMainLooper()?.thread === Thread.currentThread()
            }.getOrDefault(false)
            if (onMain) {
                BgExecutors.io.execute(task)
            } else {
                task.run()
            }
        }
    }
}
