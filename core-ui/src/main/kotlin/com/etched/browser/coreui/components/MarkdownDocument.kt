// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class Bullet(val text: String, val indentLevel: Int = 0) : MarkdownBlock()
    data class Numbered(val number: Int, val text: String) : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
}

data class MarkdownSection(
    val title: String?,
    val blocks: List<MarkdownBlock>,
)

sealed class MarkdownInlineToken {
    data class Plain(val text: String) : MarkdownInlineToken()
    data class Bold(val text: String) : MarkdownInlineToken()
    data class Italic(val text: String) : MarkdownInlineToken()
    data class Code(val text: String) : MarkdownInlineToken()
    data class Link(val label: String, val url: String) : MarkdownInlineToken()
}

object EtchedMarkdownParser {

    fun parseSections(markdown: String): List<MarkdownSection> {
        val blocks = parseBlocks(markdown)
        val sections = mutableListOf<MarkdownSection>()
        var currentTitle: String? = null
        var currentBlocks = mutableListOf<MarkdownBlock>()

        for (block in blocks) {
            if (block is MarkdownBlock.Heading && block.level == 1) {
                // Skip top-level H1 when already shown in the EtchedPage header.
                continue
            }
            if (block is MarkdownBlock.Heading && block.level == 2) {
                if (currentTitle != null || currentBlocks.isNotEmpty()) {
                    sections += MarkdownSection(currentTitle, currentBlocks)
                }
                currentTitle = block.text.replace("`", "")
                currentBlocks = mutableListOf()
            } else {
                currentBlocks += block
            }
        }
        if (currentTitle != null || currentBlocks.isNotEmpty()) {
            sections += MarkdownSection(currentTitle, currentBlocks)
        }
        return sections
    }

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        val result = mutableListOf<MarkdownBlock>()
        val para = StringBuilder()

        fun flushParagraph() {
            val text = para.toString().trim()
            if (text.isNotEmpty()) {
                result += MarkdownBlock.Paragraph(text)
            }
            para.setLength(0)
        }

        val numberedRegex = Regex("""^(\d+)\.\s+(.*)$""")
        val bulletRegex = Regex("""^(\s*)[-*]\s+(.*)$""")

        for (rawLine in markdown.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") {
                flushParagraph()
                continue
            }
            if (trimmed.startsWith("### ")) {
                flushParagraph()
                result += MarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim())
                continue
            }
            if (trimmed.startsWith("## ")) {
                flushParagraph()
                result += MarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim())
                continue
            }
            if (trimmed.startsWith("# ")) {
                flushParagraph()
                result += MarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim())
                continue
            }
            val bulletMatch = bulletRegex.matchEntire(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                val indent = (bulletMatch.groupValues[1].length / 2).coerceIn(0, 2)
                result += MarkdownBlock.Bullet(bulletMatch.groupValues[2].trim(), indent)
                continue
            }
            val numMatch = numberedRegex.matchEntire(trimmed)
            if (numMatch != null) {
                flushParagraph()
                val num = numMatch.groupValues[1].toIntOrNull() ?: 1
                result += MarkdownBlock.Numbered(num, numMatch.groupValues[2].trim())
                continue
            }
            if (para.isNotEmpty()) para.append(' ')
            para.append(trimmed)
        }
        flushParagraph()
        return result
    }

    fun tokenizeInline(text: String): List<MarkdownInlineToken> {
        val tokens = mutableListOf<MarkdownInlineToken>()
        var i = 0
        val plain = StringBuilder()

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens += MarkdownInlineToken.Plain(plain.toString())
                plain.setLength(0)
            }
        }

        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        tokens += MarkdownInlineToken.Bold(text.substring(i + 2, end))
                        i = end + 2
                        continue
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        flushPlain()
                        tokens += MarkdownInlineToken.Code(text.substring(i + 1, end))
                        i = end + 1
                        continue
                    }
                }
                text[i] == '[' -> {
                    val closeBracket = text.indexOf(']', i + 1)
                    if (closeBracket > i + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                        val closeParen = text.indexOf(')', closeBracket + 2)
                        if (closeParen > closeBracket + 2) {
                            val label = text.substring(i + 1, closeBracket)
                            val url = text.substring(closeBracket + 2, closeParen).trim()
                            flushPlain()
                            tokens += MarkdownInlineToken.Link(label, url)
                            i = closeParen + 1
                            continue
                        }
                    }
                }
                text[i] == '*' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1) {
                        flushPlain()
                        tokens += MarkdownInlineToken.Italic(text.substring(i + 1, end))
                        i = end + 1
                        continue
                    }
                }
            }
            plain.append(text[i])
            i++
        }
        flushPlain()
        return tokens
    }
}

@Composable
fun EtchedMarkdownDocument(
    markdown: String,
    glassEnabled: Boolean,
    onOpenUrl: (String) -> Unit = {},
) {
    val sections = remember(markdown) { EtchedMarkdownParser.parseSections(markdown) }
    val scheme = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        sections.forEach { section ->
            EtchedSection(
                title = section.title,
                glassEnabled = glassEnabled,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    section.blocks.forEach { block ->
                        when (block) {
                            is MarkdownBlock.Heading -> {
                                Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            is MarkdownBlock.Bullet -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (block.indentLevel * 12).dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 7.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(scheme.primary),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = buildInlineAnnotatedString(block.text, scheme, onOpenUrl),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            is MarkdownBlock.Numbered -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        text = "${block.number}.",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = scheme.primary,
                                        modifier = Modifier.padding(top = 2.dp, end = 8.dp),
                                    )
                                    Text(
                                        text = buildInlineAnnotatedString(block.text, scheme, onOpenUrl),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            is MarkdownBlock.Paragraph -> {
                                Text(
                                    text = buildInlineAnnotatedString(block.text, scheme, onOpenUrl),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun buildInlineAnnotatedString(
    text: String,
    scheme: ColorScheme,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val tokens = EtchedMarkdownParser.tokenizeInline(text)
    for (token in tokens) {
        when (token) {
            is MarkdownInlineToken.Plain -> append(token.text)
            is MarkdownInlineToken.Bold -> {
                val innerTokens = EtchedMarkdownParser.tokenizeInline(token.text)
                if (innerTokens.size == 1 && innerTokens[0] is MarkdownInlineToken.Plain) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = scheme.onSurface))
                    append(token.text)
                    pop()
                } else {
                    for (inner in innerTokens) {
                        when (inner) {
                            is MarkdownInlineToken.Plain -> {
                                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = scheme.onSurface))
                                append(inner.text)
                                pop()
                            }
                            is MarkdownInlineToken.Code -> {
                                pushStyle(
                                    SpanStyle(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        background = scheme.surfaceContainerHighest.copy(alpha = 0.85f),
                                        color = scheme.primary,
                                    ),
                                )
                                append(" ${inner.text} ")
                                pop()
                            }
                            else -> append(
                                when (inner) {
                                    is MarkdownInlineToken.Bold -> inner.text
                                    is MarkdownInlineToken.Italic -> inner.text
                                    is MarkdownInlineToken.Link -> inner.label
                                    else -> ""
                                },
                            )
                        }
                    }
                }
            }
            is MarkdownInlineToken.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(token.text)
                pop()
            }
            is MarkdownInlineToken.Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = scheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        color = scheme.primary,
                    ),
                )
                append(" ${token.text} ")
                pop()
            }
            is MarkdownInlineToken.Link -> {
                val isWebUrl = token.url.startsWith("https://") || token.url.startsWith("http://")
                if (isWebUrl) {
                    val link = LinkAnnotation.Clickable(
                        tag = token.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = scheme.primary,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ) { onOpenUrl(token.url) }
                    pushLink(link)
                    append(token.label)
                    pop()
                } else {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Medium, color = scheme.primary))
                    append(token.label)
                    pop()
                }
            }
        }
    }
}
