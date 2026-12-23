// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileIdentityValidatorTest {
    @Test
    fun acceptsSingleStandardAndComplexEmojis() {
        assertTrue(ProfileIdentityValidator.isSingleEmoji("😀"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🚀"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("❤"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("❤️"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("☕"))
        // Skin tone modifiers
        assertTrue(ProfileIdentityValidator.isSingleEmoji("👍🏽"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("👋🏿"))
        // Regional indicator flags
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🇺🇸"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🇮🇳"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🇯🇵"))
        // ZWJ sequences
        assertTrue(ProfileIdentityValidator.isSingleEmoji("👩‍💻"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("👨‍👩‍👧‍👦"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🏳️‍🌈"))
        // Keycaps
        assertTrue(ProfileIdentityValidator.isSingleEmoji("1️⃣"))
        assertTrue(ProfileIdentityValidator.isSingleEmoji("#️⃣"))
        // Subdivision flag tag sequence (Scotland)
        assertTrue(ProfileIdentityValidator.isSingleEmoji("🏴\uDB40\uDC67\uDB40\uDC62\uDB40\uDC73\uDB40\uDC63\uDB40\uDC74\uDB40\uDC7F"))
    }

    @Test
    fun rejectsEmptyPlainTextAndMultipleEmojis() {
        assertFalse(ProfileIdentityValidator.isSingleEmoji(""))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("   "))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("a"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("W"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("1"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("!"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("😀😀"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("🚀🔥"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("🇺🇸🇮🇳"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("a🚀"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("🚀a"))
        assertFalse(ProfileIdentityValidator.isSingleEmoji("👍🏽👍🏿"))
    }

    @Test
    fun sanitizeAndPickLastSingleEmojiWork() {
        assertEquals("🚀", ProfileIdentityValidator.sanitizeEmoji(" 🚀 "))
        assertEquals("", ProfileIdentityValidator.sanitizeEmoji("Work"))
        assertEquals("", ProfileIdentityValidator.sanitizeEmoji("😀🔥"))
        assertEquals("🔥", ProfileIdentityValidator.pickSingleEmojiFromInput("😀🔥"))
        assertEquals("🇮🇳", ProfileIdentityValidator.pickSingleEmojiFromInput("Work 🇮🇳"))
        assertEquals("👍🏽", ProfileIdentityValidator.pickSingleEmojiFromInput("hello👍🏽"))
        assertEquals("", ProfileIdentityValidator.pickSingleEmojiFromInput("abc"))
    }
}
