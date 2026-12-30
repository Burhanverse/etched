// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object ContractFixtureLoader {
    private val fixtureSubdirs = listOf("auth", "bookmarks", "crypto", "wire")

    val allFixtureNames: List<String> by lazy {
        val root = contractRoot().resolve("fixtures")
        fixtureSubdirs.flatMap { sub ->
            val dir = root.resolve(sub)
            if (!dir.isDirectory) emptyList()
            else dir.listFiles { f -> f.isFile && f.extension == "json" }
                .orEmpty()
                .map { it.nameWithoutExtension }
        }.sorted()
    }

    val allRecordingNames: List<String> by lazy {
        val dir = contractRoot().resolve("http")
        if (!dir.isDirectory) emptyList()
        else dir.listFiles { f -> f.isFile && f.extension == "json" }
            .orEmpty()
            .map { it.nameWithoutExtension }
            .sorted()
    }

    fun json(name: String): JSONObject {
        val root = contractRoot().resolve("fixtures")
        val file = fixtureSubdirs.map { root.resolve(it).resolve("$name.json") }.firstOrNull { it.isFile }
            ?: error("Golden fixture not found: $name")
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        check(obj.getInt("contract") == 1) { "$name: expected contract == 1" }
        check(obj.getString("id") == name) { "$name: id mismatch (${obj.optString("id")})" }
        return obj
    }

    fun cases(name: String): JSONArray = json(name).getJSONArray("cases")

    fun httpJson(name: String): JSONObject {
        val file = contractRoot().resolve("http").resolve("$name.json")
        check(file.isFile) { "HTTP recording not found: $name" }
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        check(obj.getInt("contract") == 1) { "$name: expected contract == 1" }
        check(obj.getString("id") == name) { "$name: id mismatch (${obj.optString("id")})" }
        return obj
    }

    fun httpRequest(name: String): JSONObject = httpJson(name).getJSONObject("input").getJSONObject("request")
    fun httpResponse(name: String): JSONObject = httpJson(name).getJSONObject("expect").getJSONObject("response")

    private fun contractRoot(): File {
        val candidates = listOf(
            File("src/test/resources/contract"),
            File("sync-mozilla/src/test/resources/contract"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate contract fixtures directory from ${File(".").absolutePath}")
    }
}
