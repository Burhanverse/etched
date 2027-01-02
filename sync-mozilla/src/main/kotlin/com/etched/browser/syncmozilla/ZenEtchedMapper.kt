// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import com.etched.browser.browser.SpacesStore
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import java.util.UUID

data class ZenImportTabPlan(
    val url: String,
    val title: String,
    val pinned: Boolean,
    val spaceId: String,
    val folderId: String?,
)

data class ZenMergeSummary(
    val spacesAdded: Int,
    val foldersAdded: Int,
    val essentialsAdded: Int,
    val tabsToOpen: List<ZenImportTabPlan>,
    val skippedSplits: Int,
    val liveFoldersPreserved: Int,
)

/**
 * Non-destructive mapper from [ZenSpaces.ZenSnapshot] into Etched's `DEFAULT_PROFILE_ID`.
 * Never deletes local spaces, folders, essentials, or tabs, and never touches Private tabs.
 */
object ZenEtchedMapper {
    fun mergeNonDestructive(
        snapshot: ZenSpaces.ZenSnapshot,
        spacesStore: SpacesStore,
        existingTabs: List<TabRecord>,
        profileId: String = DEFAULT_PROFILE_ID,
    ): ZenMergeSummary {
        val existingNonPrivateUrls = existingTabs
            .filter { !it.isPrivate && it.profileId == profileId }
            .mapTo(mutableSetOf()) { it.url }

        var spacesAdded = 0
        var foldersAdded = 0
        var essentialsAdded = 0
        var skippedSplits = 0
        var liveFoldersPreserved = 0
        val tabsToOpen = mutableListOf<ZenImportTabPlan>()
        val seenEssentialKeys = mutableSetOf<String>()

        // Merge spaces by zenUuid; existing local spaces and active space/profile are never changed.
        for (zSpace in snapshot.spaces) {
            val currentSpaces = spacesStore.spacesForProfile(profileId)
            val matchedSpace = currentSpaces.firstOrNull { it.zenUuid == zSpace.id }
                ?: spacesStore.createSpace(
                    profileId = profileId,
                    name = zSpace.name.ifBlank { "Space" },
                    icon = zSpace.icon ?: "globe",
                    colorHex = zSpace.theme?.primaryHex,
                    zenUuid = zSpace.id,
                    selectAfterCreate = false,
                ).also { spacesAdded++ }

            // Essentials resolved per SPEC §7.4; deduped across multiple spaces.
            for (ess in snapshot.essentialsFor(zSpace)) {
                if (ZenSpaces.isLocalUrl(ess.url)) continue
                val key = com.etched.browser.browser.SearchEssentialsRules.matchKey(ess.url)
                if (!seenEssentialKeys.add(key)) continue
                val beforeCount = spacesStore.essentialsForProfile(profileId).size
                spacesStore.addEssential(
                    profileId = profileId,
                    url = ess.url,
                    title = ess.displayTitle,
                    zenTabId = ess.id,
                )
                if (spacesStore.essentialsForProfile(profileId).size > beforeCount) essentialsAdded++
            }

            fun mergeFolder(folder: ZenSpaces.ZenFolder, parentEtchedFolderId: String?) {
                if (folder.live != null) liveFoldersPreserved++
                val existingFolders = spacesStore.foldersForSpace(profileId, matchedSpace.id)
                val etchedFolder = existingFolders.firstOrNull { it.zenFolderId == folder.id }
                    ?: spacesStore.createFolder(
                        profileId = profileId,
                        spaceId = matchedSpace.id,
                        name = folder.name.ifBlank { "Folder" },
                        parentFolderId = parentEtchedFolderId,
                        zenFolderId = folder.id,
                    ).also { foldersAdded++ }
                for (tab in folder.tabs) {
                    if (ZenSpaces.isLocalUrl(tab.url)) continue
                    if (existingNonPrivateUrls.add(tab.url)) {
                        tabsToOpen.add(
                            ZenImportTabPlan(
                                url = tab.url,
                                title = tab.displayTitle,
                                pinned = true,
                                spaceId = matchedSpace.id,
                                folderId = etchedFolder.id,
                            ),
                        )
                    }
                }
                folder.subfolders.orEmpty().forEach { sub -> mergeFolder(sub, etchedFolder.id) }
            }

            fun walkItems(items: List<ZenSpaces.ZenItem>, pinned: Boolean) {
                for (item in items) {
                    when (item) {
                        is ZenSpaces.ZenItem.Tab -> {
                            val t = item.tab
                            if (ZenSpaces.isLocalUrl(t.url)) continue
                            if (existingNonPrivateUrls.add(t.url)) {
                                tabsToOpen.add(
                                    ZenImportTabPlan(
                                        url = t.url,
                                        title = t.displayTitle,
                                        pinned = pinned,
                                        spaceId = matchedSpace.id,
                                        folderId = null,
                                    ),
                                )
                            }
                        }
                        is ZenSpaces.ZenItem.Folder -> mergeFolder(item.folder, null)
                        is ZenSpaces.ZenItem.Split -> skippedSplits++
                    }
                }
            }

            walkItems(zSpace.pinned, pinned = true)
            walkItems(zSpace.tabs, pinned = false)
        }

        return ZenMergeSummary(
            spacesAdded = spacesAdded,
            foldersAdded = foldersAdded,
            essentialsAdded = essentialsAdded,
            tabsToOpen = tabsToOpen,
            skippedSplits = skippedSplits,
            liveFoldersPreserved = liveFoldersPreserved,
        )
    }

    fun toLazyTabRecord(plan: ZenImportTabPlan, profileId: String = DEFAULT_PROFILE_ID): TabRecord =
        TabRecord(
            id = "zen_" + UUID.randomUUID().toString().replace("-", "").take(12),
            url = plan.url,
            title = plan.title,
            lastActiveEpochMs = System.currentTimeMillis(),
            pinned = plan.pinned,
            isPrivate = false,
            profileId = profileId,
            spaceId = plan.spaceId,
            folderId = plan.folderId,
        )
}
