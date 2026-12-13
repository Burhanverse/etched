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
        val guardedDirs = listOf("engine-api", "browser", "core-ui", "app", "harness")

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
}
