// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeckoTranslationGuardTest {

    @Test
    fun `onExpectedTranslate does not invoke translate directly`() {
        val candidates = listOf(
            File("src/main/kotlin/com/etched/browser/enginegecko/GeckoTranslationController.kt"),
            File("engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoTranslationController.kt"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("GeckoTranslationController.kt not found")
        val text = file.readText(Charsets.UTF_8)
        val start = text.indexOf("override fun onExpectedTranslate")
        assertTrue("onExpectedTranslate override missing", start >= 0)
        val openBrace = text.indexOf('{', start)
        assertTrue("onExpectedTranslate body missing", openBrace >= 0)
        var depth = 0
        var end = openBrace
        for (i in openBrace until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i
                        break
                    }
                }
            }
        }
        val body = text.substring(openBrace + 1, end)
        assertFalse(
            "onExpectedTranslate fires on any supported detected language and must not call translate()",
            body.contains("translate("),
        )
    }
}
