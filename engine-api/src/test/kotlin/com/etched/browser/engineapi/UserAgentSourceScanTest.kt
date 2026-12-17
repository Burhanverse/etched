// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source scan guardrail: production sources/resources must never present a
 * spoofed browser identity. Banned UA tokens may only appear inside
 * [UserAgentPolicy] itself (which defines the ban list) and in test
 * fixtures; UA override pref literals may only appear in the policy and
 * identity-rules files that pin/clear them. Everything goes through
 * UserAgentPolicy — see the stock-Firefox identity rule in the repo rules.
 */
class UserAgentSourceScanTest {

    private val bannedUserAgentTokens = listOf(
        "FxQuantum",
        "MRA58N",
        "AppleWebKit",
        "CriOS",
        "Chrome/",
        "Safari/537",
        "Edg/",
        "OPR/",
        "Nexus 5",
    )

    private val uaOverridePrefLiterals = listOf(
        "general.useragent.override",
        "general.platform.override",
        "general.appversion.override",
        "general.oscpu.override",
    )

    private fun productionFiles(root: File): List<File> {
        val files = mutableListOf<File>()
        for (module in listOf("engine-api", "engine-gecko", "browser", "core-ui", "app")) {
            val srcMain = File(root, "$module/src/main")
            if (!srcMain.exists()) continue
            srcMain.walkTopDown()
                .filter { it.isFile && it.extension in setOf("kt", "java", "js", "json", "xml") }
                .forEach { files += it }
        }
        return files
    }

    @Test
    fun productionSourcesContainNoSpoofedUserAgentTokens() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val offenders = mutableListOf<String>()
        for (file in productionFiles(repoRoot)) {
            if (file.name == "UserAgentPolicy.kt") continue
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
            for (token in bannedUserAgentTokens) {
                if (text.contains(token)) {
                    offenders += "${file.path} contains banned UA token: $token"
                }
            }
        }
        assertTrue(
            "Spoofed UA tokens in production sources:\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun uaOverridePrefLiteralsStayInThePolicyFiles() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val offenders = mutableListOf<String>()
        for (file in productionFiles(repoRoot)) {
            if (file.name == "UserAgentPolicy.kt" || file.name == "EngineIdentityRules.kt") continue
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
            for (pref in uaOverridePrefLiterals) {
                if (text.contains(pref)) {
                    offenders += "${file.path} sets UA override pref directly: $pref"
                }
            }
        }
        assertTrue(
            "UA override prefs outside UserAgentPolicy/EngineIdentityRules:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
