// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import com.etched.browser.browser.wouldCreateFolderCycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FractionalOrderKeyTest {

    @Test
    fun `between preserves strict order around zero-suffixed keys`() {
        val cases = listOf(
            "V" to "V0000",
            "0" to "000",
            "U" to "V0000",
            "V0000" to "V0001",
            null to "01",
            null to "001",
            null to "1",
            null to "V0000",
            "V0000" to null,
            "z" to null,
            "zz" to null,
        )
        for ((a, b) in cases) {
            val mid = FractionalOrderKey.between(a, b)
            assertTrue("Expected non-empty mid for ($a, $b)", mid.isNotEmpty())
            if (a != null) {
                assertTrue("Expected $a < $mid for ($a, $b)", a < mid)
            }
            if (b != null) {
                assertTrue("Expected $mid < $b for ($a, $b)", mid < b)
            }
        }
    }

    @Test
    fun `randomized insertions maintain monotonic order`() {
        val rng = Random(42)
        val keys = mutableListOf(FractionalOrderKey.initial(0), FractionalOrderKey.initial(1))
        repeat(300) {
            val mode = rng.nextInt(3)
            when (mode) {
                0 -> {
                    val k = FractionalOrderKey.between(null, keys.first())
                    assertTrue("Expected $k < ${keys.first()}", k < keys.first())
                    keys.add(0, k)
                }
                1 -> {
                    val k = FractionalOrderKey.between(keys.last(), null)
                    assertTrue("Expected ${keys.last()} < $k", keys.last() < k)
                    keys.add(k)
                }
                else -> {
                    val idx = rng.nextInt(keys.size - 1)
                    val a = keys[idx]
                    val b = keys[idx + 1]
                    val k = FractionalOrderKey.between(a, b)
                    assertTrue("Expected $a < $k < $b", a < k && k < b)
                    keys.add(idx + 1, k)
                }
            }
        }
    }

    @Test
    fun `wouldCreateFolderCycle rejects self and descendant parents`() {
        val parents = mapOf(
            "root" to null,
            "child" to "root",
            "grandchild" to "child",
            "other" to null,
        )
        assertTrue(wouldCreateFolderCycle("root", "root") { parents[it] })
        assertTrue(wouldCreateFolderCycle("root", "child") { parents[it] })
        assertTrue(wouldCreateFolderCycle("root", "grandchild") { parents[it] })
        assertFalse(wouldCreateFolderCycle("child", "other") { parents[it] })
        assertFalse(wouldCreateFolderCycle("child", null) { parents[it] })
    }
}
