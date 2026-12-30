// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class EtchedBoundaryTest {
    @Test
    fun nonEngineModulesNeverImportGeckoView() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val guardedDirs = listOf("engine-api", "browser", "sync-online", "sync-mozilla", "core-ui", "app")

        for (mod in guardedDirs) {
            val srcRoot = File(repoRoot, "$mod/src/main")
            if (!srcRoot.exists()) continue
            srcRoot.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val text = file.readText(Charsets.UTF_8)
                    assertFalse(
                        "RULE-02 violation: ${file.path} imports org.mozilla.*",
                        text.contains("import org.mozilla."),
                    )
                }
        }
    }

    @Test
    fun uiAndBrowserModulesNeverDependOnEngineGecko() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        for (mod in listOf("browser", "core-ui")) {
            val gradleFile = File(repoRoot, "$mod/build.gradle.kts")
            if (gradleFile.exists()) {
                val buildText = gradleFile.readText(Charsets.UTF_8)
                assertFalse(
                    "STR-UI-DEP violation: ${gradleFile.path} depends on :engine-gecko",
                    buildText.contains("project(\":engine-gecko\")"),
                )
            }
            val srcRoot = File(repoRoot, "$mod/src/main")
            if (!srcRoot.exists()) continue
            srcRoot.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val text = file.readText(Charsets.UTF_8)
                    assertFalse(
                        "STR-UI-DEP violation: ${file.path} imports engine-gecko",
                        text.contains("import com.etched.browser.enginegecko."),
                    )
                }
        }
    }
}
