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
) {
    private val file = File(filesDir, "spaces.json")
    private val lock = Any()
    private val diskLock = Any()
    @Volatile
    private var writeSeq = 0L

    private var allSpaces = ArrayList<SpaceRecord>()
    private var allFolders = ArrayList<TabFolderRecord>()
    private var allEssentials = ArrayList<EssentialRecord>()
    private var activeSpaceByProfile = HashMap<String, String>()

    private val _state = MutableStateFlow(SpacesUiState())
    val state: StateFlow<SpacesUiState> = _state.asStateFlow()

    init {
        readFromDisk()
    }

    fun loadForProfile(profileId: String) {
        synchronized(lock) {
            ensureDefaultSpaceLocked(profileId)
            publishLocked(profileId)
        }
    }

    fun selectSpace(profileId: String, spaceId: String) {
        synchronized(lock) {
            if (allSpaces.none { it.profileId == profileId && it.id == spaceId }) return
            activeSpaceByProfile[profileId] = spaceId
            writeToDiskLocked()
            publishLocked(profileId)
        }
    }

    fun createSpace(
        profileId: String,
        name: String,
        icon: String = "globe",
        colorHex: String? = null,
        zenUuid: String? = null,
    ): SpaceRecord {
        val cleanName = name.trim().ifBlank { "Space" }.take(40)
        synchronized(lock) {
            ensureDefaultSpaceLocked(profileId)
            val nextOrder = (allSpaces.filter { it.profileId == profileId }.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val created = SpaceRecord(
                id = "sp_" + UUID.randomUUID().toString().replace("-", "").take(12),
                profileId = profileId,
                name = cleanName,
                icon = icon,
                colorHex = colorHex,
                sortOrder = nextOrder,
                isDefault = false,
                zenUuid = zenUuid,
            )
            allSpaces.add(created)
            activeSpaceByProfile[profileId] = created.id
            writeToDiskLocked()
            publishLocked(profileId)
            return created
        }
    }

    fun renameSpace(profileId: String, spaceId: String, name: String) {
        val cleanName = name.trim().ifBlank { return }.take(40)
        synchronized(lock) {
            val idx = allSpaces.indexOfFirst { it.profileId == profileId && it.id == spaceId }
            if (idx < 0) return
            allSpaces[idx] = allSpaces[idx].copy(name = cleanName)
            writeToDiskLocked()
            publishLocked(profileId)
        }
    }

    fun deleteSpace(profileId: String, spaceId: String): Boolean {
        synchronized(lock) {
            val target = allSpaces.firstOrNull { it.profileId == profileId && it.id == spaceId } ?: return false
            if (target.isDefault) return false
            allSpaces.removeAll { it.profileId == profileId && it.id == spaceId }
            allFolders.removeAll { it.profileId == profileId && it.spaceId == spaceId }
            val fallback = ensureDefaultSpaceLocked(profileId)
            if (activeSpaceByProfile[profileId] == spaceId) {
                activeSpaceByProfile[profileId] = fallback.id
            }
            writeToDiskLocked()
            publishLocked(profileId)
            return true
        }
    }

    fun createFolder(
        profileId: String,
        spaceId: String,
        name: String,
        parentFolderId: String? = null,
        zenFolderId: String? = null,
    ): TabFolderRecord {
        val cleanName = name.trim().ifBlank { "Folder" }.take(40)
        synchronized(lock) {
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
            writeToDiskLocked()
            publishLocked(profileId)
            return folder
        }
    }

    fun toggleFolderExpanded(profileId: String, folderId: String) {
        synchronized(lock) {
            val idx = allFolders.indexOfFirst { it.profileId == profileId && it.id == folderId }
            if (idx < 0) return
            allFolders[idx] = allFolders[idx].copy(isExpanded = !allFolders[idx].isExpanded)
            writeToDiskLocked()
            publishLocked(profileId)
        }
    }

    fun deleteFolder(profileId: String, folderId: String) {
        synchronized(lock) {
            val target = allFolders.firstOrNull { it.profileId == profileId && it.id == folderId } ?: return
            for (i in allFolders.indices) {
                val f = allFolders[i]
                if (f.profileId == profileId && f.parentFolderId == folderId) {
                    allFolders[i] = f.copy(parentFolderId = target.parentFolderId)
                }
            }
            allFolders.removeAll { it.profileId == profileId && it.id == folderId }
            writeToDiskLocked()
            publishLocked(profileId)
        }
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
        synchronized(lock) {
            val existing = allEssentials.firstOrNull { it.profileId == profileId && it.url == cleanUrl }
            if (existing != null) return existing
            val nextOrder = (allEssentials.filter { it.profileId == profileId }.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val rec = EssentialRecord(
                id = "ess_" + UUID.randomUUID().toString().replace("-", "").take(12),
                profileId = profileId,
                url = cleanUrl,
                title = cleanTitle,
                sortOrder = nextOrder,
                zenTabId = zenTabId,
            )
            allEssentials.add(rec)
            writeToDiskLocked()
            publishLocked(profileId)
            return rec
        }
    }

    fun removeEssential(profileId: String, essentialId: String) {
        synchronized(lock) {
            val removed = allEssentials.removeAll { it.profileId == profileId && it.id == essentialId }
            if (!removed) return
            writeToDiskLocked()
            publishLocked(profileId)
        }
    }

    fun deleteForProfile(profileId: String) {
        synchronized(lock) {
            allSpaces.removeAll { it.profileId == profileId }
            allFolders.removeAll { it.profileId == profileId }
            allEssentials.removeAll { it.profileId == profileId }
            activeSpaceByProfile.remove(profileId)
            writeToDiskLocked()
            if (_state.value.profileId == profileId) {
                publishLocked(DEFAULT_PROFILE_ID)
            }
        }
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
        writeToDiskLocked()
        return def
    }

    private fun publishLocked(profileId: String) {
        val spaces = allSpaces.filter { it.profileId == profileId }.sortedBy { it.sortOrder }
        val activeId = activeSpaceByProfile[profileId]
            ?.takeIf { id -> spaces.any { it.id == id } }
            ?: spaces.firstOrNull()?.id.orEmpty()
        val folders = allFolders.filter { it.profileId == profileId && it.spaceId == activeId }
            .sortedBy { it.sortOrder }
        val essentials = allEssentials.filter { it.profileId == profileId }.sortedBy { it.sortOrder }
        _state.value = SpacesUiState(
            profileId = profileId,
            spaces = spaces,
            activeSpaceId = activeId,
            folders = folders,
            essentials = essentials,
        )
    }

    private fun readFromDisk() {
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val spArr = root.optJSONArray("spaces") ?: JSONArray()
            for (i in 0 until spArr.length()) {
                val o = spArr.optJSONObject(i) ?: continue
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                val pid = o.optString("profileId").ifBlank { DEFAULT_PROFILE_ID }
                allSpaces.add(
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
                val pid = o.optString("profileId").ifBlank { DEFAULT_PROFILE_ID }
                val sid = o.optString("spaceId").takeIf { it.isNotBlank() } ?: continue
                allFolders.add(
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
                val pid = o.optString("profileId").ifBlank { DEFAULT_PROFILE_ID }
                val url = o.optString("url").takeIf { it.isNotBlank() } ?: continue
                allEssentials.add(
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
                    if (v.isNotBlank()) activeSpaceByProfile[k] = v
                }
            }
        }
    }

    private fun writeToDiskLocked() {
        runCatching {
            file.parentFile?.mkdirs()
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
            val seq = ++writeSeq
            writeExecutor.execute {
                synchronized(diskLock) {
                    if (seq == writeSeq) {
                        runCatching {
                            file.parentFile?.mkdirs()
                            AtomicFiles.writeUtf8(file, payload)
                        }
                    }
                }
            }
        }
    }

    private companion object {
        fun defaultWriteExecutor(): java.util.concurrent.Executor = java.util.concurrent.Executor { task ->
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
