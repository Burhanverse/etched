// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AtomicFilesTest {

    @Test
    fun writeUtf8ReplacesTargetAtomicallyAndLeavesNoTempFile() {
        val dir = Files.createTempDirectory("etched-atomic").toFile()
        try {
            val target = File(dir, "state.json")
            AtomicFiles.writeUtf8(target, """{"v":1}""")
            assertEquals("""{"v":1}""", target.readText(Charsets.UTF_8))
            assertFalse(File(dir, "state.json.tmp").exists())

            AtomicFiles.writeUtf8(target, """{"v":2}""")
            assertEquals("""{"v":2}""", target.readText(Charsets.UTF_8))
            assertFalse(File(dir, "state.json.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
