// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.COMMAND_SHEET_TILES
import com.etched.browser.coreui.screens.PageRegistry
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.engineapi.BuiltInExtensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeatureRegistryTest {

    @Test
    fun allNonMainSettingsDestinationsHaveUniqueNames() {
        val names = SettingsDestination.entries.map { it.name }
        assertEquals("SettingsDestination names must be unique", names.size, names.distinct().size)
        assertTrue(SettingsDestination.PRIVACY in SettingsDestination.entries)
        assertTrue(SettingsDestination.SITE_SETTINGS in SettingsDestination.entries)
        assertTrue(SettingsDestination.DATA_STORAGE in SettingsDestination.entries)
        assertTrue(SettingsDestination.HOMEPAGE in SettingsDestination.entries)
        assertTrue(SettingsDestination.TABS in SettingsDestination.entries)
    }

    @Test
    fun allCommandSheetTilesHaveUniqueIdsLabelsAndContentDescriptions() {
        assertEquals(8, COMMAND_SHEET_TILES.size)
        val ids = COMMAND_SHEET_TILES.map { it.id }
        assertEquals(
            listOf("find", "reopen", "bookmarks", "history", "downloads", "desktop", "translate", "settings"),
            ids,
        )
        assertEquals("COMMAND_SHEET_TILES ids must be unique", ids.size, ids.distinct().size)
        COMMAND_SHEET_TILES.forEach { tile ->
            assertTrue("Tile id must not be blank", tile.id.isNotBlank())
            assertTrue("Tile label must not be blank for ${tile.id}", tile.label.isNotBlank())
            assertTrue("Tile contentDescription must not be blank for ${tile.id}", tile.contentDescription.isNotBlank())
        }
    }

    @Test
    fun builtInExtensionsRegistryIdsAreUnique() {
        val ids = BuiltInExtensions.ALL.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun allRegisteredPagesHaveUniqueIdsAndMigratedPagesUseEtchedPage() {
        val ids = PageRegistry.ALL.map { it.id }
        assertEquals("PageRegistry ids must be unique", ids.size, ids.distinct().size)
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val screensDir = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens")

        PageRegistry.ALL.forEach { page ->
            assertTrue("Page id must not be blank", page.id.isNotBlank())
            assertTrue("Page title must not be blank for ${page.id}", page.title.isNotBlank())
            val file = File(screensDir, page.sourceFile)
            assertTrue("Missing sourceFile ${page.sourceFile} for ${page.id}", file.isFile)
            assertTrue("Page ${page.id} must be migrated to EtchedPage", page.migratedToEtchedPage)
            val text = file.readText(Charsets.UTF_8)
            assertTrue(
                "Migrated page ${page.id} in ${page.sourceFile} must use EtchedPage",
                text.contains("EtchedPage("),
            )
        }
    }

    @Test
    fun licensesCoverAllDeclaredDependenciesAndAdaptedSources() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val licensesMdFile = File(repoRoot, "LICENSES.md")
        val licensesTxtFile = File(repoRoot, "core-ui/src/main/assets/LICENSES.txt")
        assertTrue("Missing LICENSES.md", licensesMdFile.isFile)
        assertTrue("Missing core-ui/src/main/assets/LICENSES.txt", licensesTxtFile.isFile)

        val mdText = licensesMdFile.readText(Charsets.UTF_8)
        val txtText = licensesTxtFile.readText(Charsets.UTF_8)

        fun verifySections(label: String, content: String) {
            var secName: String? = null
            val body = StringBuilder()
            fun flush() {
                val name = secName ?: return
                val secText = body.toString()
                assertTrue(
                    "$label section '$name' missing license",
                    Regex("License", RegexOption.IGNORE_CASE).containsMatchIn(secText),
                )
                assertTrue(
                    "$label section '$name' missing URL",
                    Regex("""https?://|\(LICENSE\)""").containsMatchIn(secText),
                )
            }
            for (line in content.lines()) {
                if (line.startsWith("## ")) {
                    flush()
                    secName = line.removePrefix("## ").trim()
                    body.clear()
                } else if (secName != null) {
                    body.appendLine(line)
                }
            }
            flush()
        }

        verifySections("LICENSES.md", mdText)
        verifySections("LICENSES.txt", txtText)

        val modules = listOf("app", "browser", "core-ui", "engine-api", "engine-gecko")
        val coordRegex = Regex("""(?:implementation|api)\(\s*(?:platform\()?"([^":]+:[^":]+)(?::[^"]+)?"\s*\)?""")
        val declaredDeps = mutableSetOf<String>()
        for (mod in modules) {
            val buildFile = File(repoRoot, "$mod/build.gradle.kts")
            if (!buildFile.isFile) continue
            for (line in buildFile.readLines(Charsets.UTF_8)) {
                if (line.trimStart().startsWith("testImplementation")) continue
                coordRegex.findAll(line).forEach { match ->
                    declaredDeps += match.groupValues[1]
                }
            }
        }
        assertTrue("Expected declared dependencies across modules", declaredDeps.isNotEmpty())
        fun licenseLabelFor(dep: String): String = when {
            dep.startsWith("org.mozilla.geckoview:") -> "GeckoView"
            dep.startsWith("dev.chrisbanes.haze:") -> "Haze"
            dep.startsWith("androidx.lifecycle:") -> "AndroidX Lifecycle"
            dep.startsWith("androidx.") -> "AndroidX"
            dep.startsWith("org.jetbrains.kotlin") -> "Kotlin"
            dep.startsWith("io.ktor:") -> "Ktor"
            dep == "com.github.bitfireAT:dav4jvm" -> "dav4jvm"
            else -> dep
        }
        for (dep in declaredDeps) {
            val group = dep.substringBefore(':')
            val needle = licenseLabelFor(dep)
            assertTrue(
                "LICENSES.md missing dependency '$dep' (label '$needle')",
                mdText.contains(needle) || mdText.contains(dep) || mdText.contains(group),
            )
            assertTrue(
                "LICENSES.txt missing dependency '$dep' (label '$needle')",
                txtText.contains(needle) || txtText.contains(dep) || txtText.contains(group),
            )
        }

        val adaptedRegex = Regex("""Adapted from\s+([A-Za-z0-9_.-]+)""")
        val adaptedProjects = mutableSetOf<String>()
        for (mod in modules) {
            val srcMain = File(repoRoot, "$mod/src/main")
            if (!srcMain.exists()) continue
            srcMain.walkTopDown()
                .filter { it.isFile && it.extension in setOf("kt", "java", "js") }
                .forEach { file ->
                    adaptedRegex.findAll(file.readText(Charsets.UTF_8)).forEach { match ->
                        adaptedProjects += match.groupValues[1]
                    }
                }
        }
        for (proj in adaptedProjects) {
            assertTrue("LICENSES.md missing adapted project '$proj'", mdText.contains(proj))
            assertTrue("LICENSES.txt missing adapted project '$proj'", txtText.contains(proj))
        }
    }
}
