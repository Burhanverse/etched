// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireSpacesContractTests {
    private fun fail(message: String): Nothing = throw AssertionError(message)

    private fun decodeInput(name: String): ZenSpaces.DecodedRecord? {
        val input = ContractFixtureLoader.json(name).getJSONObject("input")
        return ZenSpaces.decode(input.optString("id"), input)
    }

    private fun expectOf(name: String): JSONObject = ContractFixtureLoader.json(name).getJSONObject("expect")

    private fun expectStrings(json: JSONObject, key: String): List<String> =
        json.getJSONArray(key).let { arr -> (0 until arr.length()).map { arr.getString(it) } }

    private fun expectNullableString(json: JSONObject, key: String): String? =
        if (json.isNull(key)) null else json.getString(key)

    private fun expectNullableBool(json: JSONObject, key: String): Boolean? =
        if (json.isNull(key)) null else json.getBoolean(key)

    @Test
    fun wireSpaceFixturesDecode() {
        val basicExpect = expectOf("wire-space-basic")
        val basic = (decodeInput("wire-space-basic") as? ZenSpaces.DecodedRecord.Space)?.record
            ?: fail("wire-space-basic must decode as space")
        assertEquals(basicExpect.getString("uuid"), basic.uuid)
        assertEquals(basicExpect.getString("name"), basic.name)
        assertEquals(expectStrings(basicExpect, "gradientColors"), basic.theme?.gradientColors)
        assertEquals(basicExpect.getInt("dotCount"), basic.theme?.dots?.size)
        assertEquals(expectNullableString(basicExpect, "containerGuid"), basic.containerGuid)

        val dotsExpect = expectOf("wire-space-object-dots")
        val dots = (decodeInput("wire-space-object-dots") as? ZenSpaces.DecodedRecord.Space)?.record
            ?: fail("wire-space-object-dots must decode as space")
        val dot = dots.theme?.dots?.single() ?: fail("expected one dot")
        val dotExpect = dotsExpect.getJSONArray("dots").getJSONObject(0)
        assertEquals(dotExpect.getString("hex"), dot.color.hexString)
        assertEquals(dotExpect.getBoolean("isPrimary"), dot.isPrimary)
        assertEquals(dotExpect.getDouble("lightness"), dot.lightness)
        assertEquals(dotExpect.getDouble("positionX"), dot.positionX)
        assertEquals(dotExpect.getDouble("positionY"), dot.positionY)
        assertEquals(dotExpect.getString("type"), dot.type)

        val rgbExpect = expectOf("wire-space-rgb-dots")
        val rgb = (decodeInput("wire-space-rgb-dots") as? ZenSpaces.DecodedRecord.Space)?.record
            ?: fail("wire-space-rgb-dots must decode as space")
        assertEquals(expectStrings(rgbExpect, "gradientColors"), rgb.theme?.gradientColors)
    }

    @Test
    fun wireTabFixturesDecode() {
        val pinnedDefaultExpect = expectOf("wire-tab-pinned-default")
        val pinnedDefault = (decodeInput("wire-tab-pinned-default") as? ZenSpaces.DecodedRecord.Tab)?.record
            ?: fail("wire-tab-pinned-default must decode as tab")
        assertEquals(expectNullableBool(pinnedDefaultExpect, "pinned"), pinnedDefault.pinned)
        assertEquals(pinnedDefaultExpect.getBoolean("isNormalTab"), pinnedDefault.isNormalTab)
        assertEquals(expectNullableString(pinnedDefaultExpect, "folderId"), pinnedDefault.folderId)

        val normalExpect = expectOf("wire-tab-normal-pinned-false")
        val normal = (decodeInput("wire-tab-normal-pinned-false") as? ZenSpaces.DecodedRecord.Tab)?.record
            ?: fail("wire-tab-normal-pinned-false must decode as tab")
        assertEquals(normalExpect.getBoolean("pinned"), normal.pinned)
        assertEquals(normalExpect.getBoolean("isNormalTab"), normal.isNormalTab)

        val stringFalseExpect = expectOf("wire-tab-pinned-string-false")
        val stringFalse = (decodeInput("wire-tab-pinned-string-false") as? ZenSpaces.DecodedRecord.Tab)?.record
            ?: fail("wire-tab-pinned-string-false must decode as tab")
        assertEquals(stringFalseExpect.getBoolean("pinned"), stringFalse.pinned)
        assertEquals(stringFalseExpect.getBoolean("isNormalTab"), stringFalse.isNormalTab)
    }

    @Test
    fun wireFolderAndLiveFixturesDecode() {
        val basicExpect = expectOf("wire-folder-basic")
        val basic = (decodeInput("wire-folder-basic") as? ZenSpaces.DecodedRecord.Folder)?.record
            ?: fail("wire-folder-basic must decode as folder")
        assertEquals(basicExpect.getString("folderId"), basic.folderId)
        assertEquals(expectStrings(basicExpect, "children"), basic.children)
        assertEquals(expectNullableString(basicExpect, "parentFolderId"), basic.parentFolderId)
        assertNull(basic.live)

        val liveExpect = expectOf("wire-folder-live-object")
        val live = (decodeInput("wire-folder-live-object") as? ZenSpaces.DecodedRecord.Folder)?.record
            ?: fail("wire-folder-live-object must decode as folder")
        assertEquals(expectNullableString(liveExpect, "icon"), live.icon)
        assertEquals(expectStrings(liveExpect, "children"), live.children)
        assertEquals(expectNullableString(liveExpect, "liveType"), live.live?.type)
        assertEquals(expectNullableString(liveExpect, "liveSourceURL"), live.live?.sourceURL)

        val githubExpect = expectOf("wire-folder-live-github")
        val github = (decodeInput("wire-folder-live-github") as? ZenSpaces.DecodedRecord.Folder)?.record
            ?: fail("wire-folder-live-github must decode as folder")
        assertEquals(expectNullableString(githubExpect, "liveType"), github.live?.type)
        assertEquals(expectNullableString(githubExpect, "liveSourceURL"), github.live?.sourceURL)

        val cases = ContractFixtureLoader.cases("wire-folder-live-shapes")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val id = c.getString("id")
            val input = c.getJSONObject("input")
            val expect = c.getJSONObject("expect")
            val folder = (ZenSpaces.decode(input.optString("id"), input) as? ZenSpaces.DecodedRecord.Folder)?.record
                ?: fail("$id must decode as folder")
            assertEquals("$id isLiveFolder", expect.getBoolean("isLiveFolder"), folder.live != null)
            assertEquals("$id liveType", expectNullableString(expect, "liveType"), folder.live?.type)
            assertEquals("$id liveSourceURL", expectNullableString(expect, "liveSourceURL"), folder.live?.sourceURL)
        }

        val hostile = ContractFixtureLoader.json("wire-folder-missing-folderid")
        val hostileInput = hostile.getJSONObject("input")
        val hostileExpect = hostile.getJSONObject("expect")
        assertNull(ZenSpaces.decode(hostileInput.optString("id"), hostileInput))
        val data = hostileInput.getJSONObject("data")
        val requests = hostileInput.getJSONArray("targetRequests")
        val namedTarget = (0 until requests.length()).mapNotNull { requests.opt(it) as? String }.single()
        assertEquals(hostileExpect.getBoolean("matchesNilTarget"), SpacesSyncService.isTargetFolder(null, data))
        assertEquals(hostileExpect.getBoolean("matchesFolder1"), SpacesSyncService.isTargetFolder(namedTarget, data))
    }

    @Test
    fun wireSplitLayoutIgnoredAndHostileDecode() {
        val splitExpect = expectOf("wire-split-basic")
        val split = (decodeInput("wire-split-basic") as? ZenSpaces.DecodedRecord.Split)?.record
            ?: fail("wire-split-basic must decode as split")
        assertEquals(expectNullableBool(splitExpect, "pinned"), split.pinned)
        assertEquals(splitExpect.getBoolean("isNormalSplit"), split.isNormalSplit)
        assertEquals(expectStrings(splitExpect, "tabs"), split.tabs)

        val normalSplitExpect = expectOf("wire-split-normal-pinned-false")
        val normalSplit = (decodeInput("wire-split-normal-pinned-false") as? ZenSpaces.DecodedRecord.Split)?.record
            ?: fail("wire-split-normal-pinned-false must decode as split")
        assertEquals(normalSplitExpect.getBoolean("pinned"), normalSplit.pinned)
        assertEquals(normalSplitExpect.getBoolean("isNormalSplit"), normalSplit.isNormalSplit)

        val layoutExpect = expectOf("wire-layout-basic")
        val layout = (decodeInput("wire-layout-basic") as? ZenSpaces.DecodedRecord.Layout)?.record
            ?: fail("wire-layout-basic must decode as layout")
        assertEquals(expectStrings(layoutExpect, "spaces"), layout.spaces)
        val essentialsExpect = layoutExpect.getJSONObject("essentials")
        val expectedEssentials = linkedMapOf<String, List<String>>()
        for (bucket in essentialsExpect.keys()) expectedEssentials[bucket] = expectStrings(essentialsExpect, bucket)
        assertEquals(expectedEssentials, layout.essentials)

        val ignored = ContractFixtureLoader.cases("wire-ignored-records")
        for (i in 0 until ignored.length()) {
            val c = ignored.getJSONObject(i)
            assertTrue(c.getJSONObject("expect").getBoolean("dropped"))
            assertNull(ZenSpaces.decode(c.getJSONObject("input").optString("id"), c.getJSONObject("input")))
        }

        assertNull(decodeInput("wire-space-numeric-uuid"))
        val deletedString = (decodeInput("wire-deleted-string") as? ZenSpaces.DecodedRecord.Tab)?.record
            ?: fail("wire-deleted-string must still decode as tab")
        assertEquals("tab-a", deletedString.tabId)
        assertNull(ZenSpaces.decode("t", JSONObject("""{"id":"t","kind":"tab","deleted":true,"data":{}}""")))
    }

    @Test
    fun wirePrefsWriteGateAndEssentialsMergeFixturesMatch() {
        val prefCases = ContractFixtureLoader.cases("wire-prefs-normal-tabs")
        for (i in 0 until prefCases.length()) {
            val c = prefCases.getJSONObject(i)
            val expect = c.getJSONObject("expect")
            assertEquals(
                c.getString("id"),
                if (expect.isNull("prefBool")) null else expect.getBoolean("prefBool"),
                SpacesSyncService.parsePrefBool(c.getJSONObject("input").opt("value")),
            )
        }

        val capCases = ContractFixtureLoader.cases("wire-prefs-normal-tabs-capability")
        for (i in 0 until capCases.length()) {
            val c = capCases.getJSONObject(i)
            val input = c.getJSONObject("input")
            val values = if (input.getBoolean("prefsRecordPresent")) input.optJSONObject("values") else null
            assertEquals(
                c.getString("id"),
                c.getJSONObject("expect").getString("normalTabsCapability"),
                SpacesSyncService.deriveNormalTabsCapability(values).name.lowercase(),
            )
        }

        val sepCases = ContractFixtureLoader.cases("wire-prefs-separate-essentials")
        for (i in 0 until sepCases.length()) {
            val c = sepCases.getJSONObject(i)
            val expect = c.getJSONObject("expect")
            assertEquals(
                c.getString("id"),
                if (expect.isNull("separateEssentials")) null else expect.getBoolean("separateEssentials"),
                SpacesSyncService.separateEssentialsPref(c.getJSONObject("input").optJSONObject("values")),
            )
        }

        val gateCases = ContractFixtureLoader.cases("wire-meta-global-write-gate")
        for (i in 0 until gateCases.length()) {
            val c = gateCases.getJSONObject(i)
            val input = c.getJSONObject("input")
            val payload = if (input.isNull("payload")) null else input.getString("payload")
            assertEquals(
                c.getString("id"),
                c.getJSONObject("expect").getBoolean("writesAllowed"),
                SpacesSyncService.metaGlobalAllowsWrites(payload),
            )
        }

        val dupCases = ContractFixtureLoader.cases("wire-layout-essentials-dup-url")
        for (i in 0 until dupCases.length()) {
            val c = dupCases.getJSONObject(i)
            val buckets = c.getJSONObject("input").getJSONObject("buckets")
            val essentials = buckets.keys().asSequence().associateWith { key ->
                val arr = buckets.getJSONArray(key)
                (0 until arr.length()).map { j ->
                    val t = arr.getJSONObject(j)
                    ZenSpaces.ZenTab(t.getString("id"), t.getString("url"), t.getString("title"))
                }
            }
            val space = ZenSpaces.ZenSpace("s", "s", null, null, null, emptyList())
            val snap = ZenSpaces.ZenSnapshot(listOf(space), essentials, 0L, separateEssentialsPref = false)
            assertEquals(
                c.getString("id"),
                expectStrings(c.getJSONObject("expect"), "ids"),
                snap.essentialsFor(space).map { it.id },
            )
        }

        assertFalse(SpacesSyncService.isTargetFolder("42", JSONObject().put("folderId", 42)))
        assertFalse(SpacesSyncService.isTargetFolder("true", JSONObject().put("folderId", true)))
    }
}
