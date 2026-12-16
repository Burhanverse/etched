// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.EtchedMarkdownParser
import com.etched.browser.coreui.components.MarkdownBlock
import com.etched.browser.coreui.components.MarkdownInlineToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MarkdownParserTest {

    @Test
    fun `groups markdown by h2 sections and preserves bullets and numbers`() {
        val md = """
            # Top Title

            ## 0.3.0 (2026-12-15)
            - Redesigned **Cover Flow** and **Grid** tabs.
            - High-resolution `1080px` thumbnails.

            ## 0.2.0 (2026-12-14)
            1. First item
            2. Second item
            Wrapped paragraph line one
            line two.
        """.trimIndent()

        val sections = EtchedMarkdownParser.parseSections(md)
        assertEquals(2, sections.size)
        assertEquals("0.3.0 (2026-12-15)", sections[0].title)
        assertEquals(2, sections[0].blocks.size)
        assertTrue(sections[0].blocks[0] is MarkdownBlock.Bullet)

        assertEquals("0.2.0 (2026-12-14)", sections[1].title)
        assertEquals(3, sections[1].blocks.size)
        assertEquals(MarkdownBlock.Numbered(1, "First item"), sections[1].blocks[0])
        assertEquals(MarkdownBlock.Numbered(2, "Second item"), sections[1].blocks[1])
        assertEquals(MarkdownBlock.Paragraph("Wrapped paragraph line one line two."), sections[1].blocks[2])
    }

    @Test
    fun `tokenizes bold italic code and links inline`() {
        val tokens = EtchedMarkdownParser.tokenizeInline(
            "Use **Etched** (`GPL-3.0-only`) from [GitHub](https://github.com/Burhanverse/etched) *now*.",
        )
        assertTrue(tokens.any { it == MarkdownInlineToken.Bold("Etched") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Code("GPL-3.0-only") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Link("GitHub", "https://github.com/Burhanverse/etched") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Italic("now") })
    }

    @Test
    fun `strips h2 backticks and preserves code spans nested inside bold`() {
        val sections = EtchedMarkdownParser.parseSections("## Solar (`Bold`)")
        assertEquals(1, sections.size)
        assertEquals("Solar (Bold)", sections[0].title)

        val nested = EtchedMarkdownParser.tokenizeInline("**Guard (`UI-OUTLINE`)**")
        assertEquals(1, nested.size)
        val bold = nested[0] as MarkdownInlineToken.Bold
        val inner = EtchedMarkdownParser.tokenizeInline(bold.text)
        assertEquals(
            listOf(
                MarkdownInlineToken.Plain("Guard ("),
                MarkdownInlineToken.Code("UI-OUTLINE"),
                MarkdownInlineToken.Plain(")"),
            ),
            inner,
        )
    }

    @Test
    fun `bundled changelog follows release schema version and wording rules`() {
        val root = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val appGradle = File(root, "app/build.gradle.kts").readText(Charsets.UTF_8)
        val versionCode = Regex("""versionCode\s*=\s*(\d+)""").find(appGradle)?.groupValues?.get(1)
            ?: error("Missing versionCode in app/build.gradle.kts")
        val versionName = Regex("""versionName\s*=\s*"([^"]+)"""").find(appGradle)?.groupValues?.get(1)
            ?: error("Missing versionName in app/build.gradle.kts")

        val changelogFile = File(root, "core-ui/src/main/assets/CHANGELOG.txt")
        assertTrue("Missing CHANGELOG.txt", changelogFile.isFile)
        val text = changelogFile.readText(Charsets.UTF_8)
        assertTrue(
            "CHANGELOG.txt must link to full commit history",
            text.contains("https://github.com/Burhanverse/etched/commits"),
        )

        data class Group(val name: String, val bullets: List<String>)
        data class Release(val title: String, val groups: MutableList<Group>)

        val releases = mutableListOf<Release>()
        var currentRelease: Release? = null
        var currentGroup: MutableList<String>? = null
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith("# ") || line.startsWith("[Full commit history]") -> {}
                line.startsWith("## ") -> {
                    currentRelease = Release(line.removePrefix("## ").trim(), mutableListOf())
                    releases += currentRelease
                    currentGroup = null
                }
                line.startsWith("### ") -> {
                    val rel = checkNotNull(currentRelease) { "Group '$line' outside release section" }
                    val gname = line.removePrefix("### ").trim()
                    assertTrue(
                        "Invalid changelog group '$gname'",
                        gname in setOf("New", "Improved", "Fixed"),
                    )
                    val list = mutableListOf<String>()
                    rel.groups += Group(gname, list)
                    currentGroup = list
                }
                line.startsWith("- ") -> {
                    val grp = checkNotNull(currentGroup) { "Bullet '$line' outside New/Improved/Fixed group" }
                    grp += line.removePrefix("- ").trim()
                }
            }
        }

        assertTrue("CHANGELOG.txt must contain at least one release", releases.isNotEmpty())
        val topTitle = releases.first().title
        if (topTitle == "Unreleased") {
            assertTrue(
                "Release after Unreleased must match versionName $versionName",
                releases.size >= 2 && releases[1].title.startsWith("$versionName ("),
            )
        } else {
            assertTrue(
                "Newest changelog entry '$topTitle' must match versionName $versionName",
                topTitle.startsWith("$versionName ("),
            )
        }

        val dated = releases.filter { it.title != "Unreleased" }
        assertTrue("Keep only the latest 3-4 releases (found ${dated.size})", dated.size <= 4)

        val dateRegex = Regex("""^\d+\.\d+\.\d+ \(\d{4}-\d{2}-\d{2}\)$""")
        val extRegex = Regex("""\.(kt|java|xml|txt|md|sh|py|json|gradle|kts|yml|yaml|png|jpg|webp|js|db|apk|aab)\b""", RegexOption.IGNORE_CASE)
        val identRegex = Regex("""\b[a-z]+[A-Z][A-Za-z0-9]*\b|\b[A-Z][a-z]+[A-Z][A-Za-z0-9]*\b|\b[a-z0-9]+_[a-z0-9_]+\b""")
        val forbiddenWordRegex = Regex("""#\d+|\bPR\b|\bTODO\b|\bFIXME\b|\b(thread|cache|bitmap|refactor|refactored|refactoring|crash-log|stacktrace|logcat|adb|qa|docs|script|scripts|agent|agents|harness|roadmap|audit|matrix|test|tests|testing)\b""", RegexOption.IGNORE_CASE)

        for (rel in releases) {
            if (rel.title != "Unreleased") {
                assertTrue("Release '${rel.title}' must have YYYY-MM-DD date", dateRegex.matches(rel.title))
            }
            assertTrue("Release '${rel.title}' must have groups", rel.groups.isNotEmpty())
            val minBullets = if (rel.title == "Unreleased") 1 else 3
            val seen = mutableSetOf<String>()
            for (grp in rel.groups) {
                assertTrue(
                    "Group '${grp.name}' in '${rel.title}' has ${grp.bullets.size} bullets (expected $minBullets..7)",
                    grp.bullets.size in minBullets..7,
                )
                for (bullet in grp.bullets) {
                    val norm = bullet.lowercase().trimEnd('.').replace(Regex("""\s+"""), " ")
                    assertTrue("Duplicate changelog bullet: '$bullet'", seen.add(norm))
                    val words = bullet.split(Regex("""\s+""")).filter { it.isNotBlank() }
                    assertTrue("Bullet word count ${words.size} outside 3..12: '$bullet'", words.size in 3..12)
                    assertTrue("Bullet must start with sentence case: '$bullet'", bullet.first().isUpperCase())
                    assertFalse("Bullet must not contain emojis: '$bullet'", bullet.any { it.code >= 0x2600 })
                    assertFalse("Forbidden file extension in bullet: '$bullet'", extRegex.containsMatchIn(bullet))
                    assertFalse("Forbidden code identifier in bullet: '$bullet'", identRegex.containsMatchIn(bullet))
                    assertFalse("Forbidden internal/technical term in bullet: '$bullet'", forbiddenWordRegex.containsMatchIn(bullet))
                }
            }
        }

        val fastlaneFile = File(root, "fastlane/metadata/android/en-US/changelogs/$versionCode.txt")
        assertTrue("Missing fastlane changelog for versionCode $versionCode", fastlaneFile.isFile)
        val fastlaneText = fastlaneFile.readText(Charsets.UTF_8).trim()
        assertTrue("Fastlane changelog must not be blank", fastlaneText.isNotEmpty())
        assertTrue("Fastlane changelog exceeds 500 chars (${fastlaneText.length})", fastlaneText.length <= 500)
    }
}
