// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.COMMAND_SHEET_TILES
import com.etched.browser.coreui.screens.PageRegistry
import com.etched.browser.coreui.screens.SETTINGS_INDEX
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.engineapi.BuiltInExtensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeatureRegistryTest {

    @Test
    fun allNonMainSettingsDestinationsAreRegisteredWithUniqueIds() {
        val ids = SETTINGS_INDEX.map { it.id }
        assertEquals("SETTINGS_INDEX ids must be unique", ids.size, ids.distinct().size)
        SETTINGS_INDEX.forEach { item ->
            assertTrue("Setting id must not be blank", item.id.isNotBlank())
            assertTrue("Setting title must not be blank for ${item.id}", item.title.isNotBlank())
            assertTrue("Setting pageLabel must not be blank for ${item.id}", item.pageLabel.isNotBlank())
        }

        val indexedDestinations = SETTINGS_INDEX.map { it.destination }.toSet()
        SettingsDestination.entries
            .filter { it != SettingsDestination.MAIN }
            .forEach { dest ->
                assertTrue(
                    "SettingsDestination.$dest must be registered in SETTINGS_INDEX",
                    dest in indexedDestinations,
                )
            }
    }

    @Test
    fun allCommandSheetTilesHaveUniqueIdsLabelsAndContentDescriptions() {
        assertEquals(8, COMMAND_SHEET_TILES.size)
        val ids = COMMAND_SHEET_TILES.map { it.id }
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
}
