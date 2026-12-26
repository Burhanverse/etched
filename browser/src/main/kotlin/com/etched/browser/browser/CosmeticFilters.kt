// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.CosmeticHostPayload
import org.json.JSONArray
import org.json.JSONObject

data class HostCosmeticRules(
    val cssChunks: List<String> = emptyList(),
    val proceduralJson: String = "",
) {
    val isEmpty: Boolean get() = cssChunks.isEmpty() && proceduralJson.isEmpty()

    fun toPayload(): CosmeticHostPayload = CosmeticHostPayload(
        css = cssChunks.joinToString("\n"),
        proceduralJson = proceduralJson,
    )

    companion object {
        val EMPTY = HostCosmeticRules()
    }
}

/**
 * Domain-indexed cosmetic filter engine (EasyList `##`, `#@#`, `#?#`, `#@?#`).
 * Parses filter lists once, indexes rules by domain, and skips `##+js(...)` scriptlets.
 * Stateless per-host lookup ensures private tab hostnames are never cached.
 */
class CosmeticFilters(
    val generic: List<String> = emptyList(),
    val genericExcluded: Map<String, Set<String>> = emptyMap(),
    val byDomain: Map<String, List<String>> = emptyMap(),
    val exceptions: Map<String, Set<String>> = emptyMap(),
    val proceduralByDomain: Map<String, List<ProceduralRule>> = emptyMap(),
    val proceduralExceptions: Map<String, Set<ProceduralRule>> = emptyMap(),
) {
    data class ProceduralRule(
        val selector: String,
        val hasText: String? = null,
        val upward: String? = null,
        val style: String? = null,
    )

    private val genericSet = generic.toHashSet()

    fun rulesForHost(host: String, maxProcedural: Int = MAX_PROCEDURAL_PER_HOST): HostCosmeticRules {
        val normalized = normalize(host)
        if (normalized.isEmpty()) return HostCosmeticRules.EMPTY

        val excluded = excludedGeneric(normalized)
        val effectiveGeneric = if (excluded.isEmpty()) generic else generic.filterNot { it in excluded }
        val domainSelectors = selectors(normalized)
        val allSelectors = if (effectiveGeneric.isEmpty()) {
            domainSelectors
        } else if (domainSelectors.isEmpty()) {
            effectiveGeneric
        } else {
            ArrayList<String>(effectiveGeneric.size + domainSelectors.size).apply {
                addAll(effectiveGeneric)
                addAll(domainSelectors)
            }
        }
        val css = cssChunks(allSelectors)
        val procJson = proceduralPayloadJson(normalized, maxProcedural)
        return if (css.isEmpty() && procJson.isEmpty()) {
            HostCosmeticRules.EMPTY
        } else {
            HostCosmeticRules(cssChunks = css, proceduralJson = procJson)
        }
    }

    fun selectors(host: String): List<String> {
        val normalized = normalize(host)
        if (normalized.isEmpty()) return emptyList()
        val hostSuffixes = hostSuffixes(normalized)
        val excepted = exceptionsFor(hostSuffixes)
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        for (domain in hostSuffixes) {
            val selectors = byDomain[domain] ?: continue
            for (selector in selectors) {
                if (selector in excepted) continue
                if (seen.add(selector)) result.add(selector)
            }
        }
        if (genericExcluded.isNotEmpty()) {
            for (selector in genericExcluded.keys.sorted()) {
                if (selector in excepted) continue
                val excluded = genericExcluded[selector] ?: continue
                if (hostSuffixes.any { it in excluded }) continue
                if (seen.add(selector)) result.add(selector)
            }
        }
        return result
    }

    fun excludedGeneric(host: String): Set<String> {
        val normalized = normalize(host)
        if (normalized.isEmpty()) return emptySet()
        val hostSuffixes = hostSuffixes(normalized)
        return exceptionsFor(hostSuffixes).filterTo(HashSet()) { it in genericSet }
    }

    fun proceduralRules(host: String, maxRules: Int = MAX_PROCEDURAL_PER_HOST): List<ProceduralRule> {
        if (proceduralByDomain.isEmpty() || maxRules <= 0) return emptyList()
        val normalized = normalize(host)
        if (normalized.isEmpty()) return emptyList()
        val hostSuffixes = hostSuffixes(normalized)
        val excepted = HashSet<ProceduralRule>()
        for (domain in hostSuffixes) excepted.addAll(proceduralExceptions[domain].orEmpty())
        val seen = HashSet<ProceduralRule>()
        val result = ArrayList<ProceduralRule>()
        for (domain in hostSuffixes) {
            val rules = proceduralByDomain[domain] ?: continue
            for (rule in rules) {
                if (rule !in excepted && seen.add(rule)) {
                    result.add(rule)
                    if (result.size >= maxRules) return result
                }
            }
        }
        return result
    }

    private fun proceduralPayloadJson(host: String, maxRules: Int): String {
        val proc = proceduralRules(host, maxRules)
        if (proc.isEmpty()) return ""
        val pArr = JSONArray()
        for (rule in proc) {
            val obj = JSONObject().put("s", rule.selector)
            rule.hasText?.let { obj.put("t", it) }
            rule.upward?.let { obj.put("u", it) }
            rule.style?.let { obj.put("st", it) }
            pArr.put(obj)
        }
        return pArr.toString()
    }

    private fun exceptionsFor(hostSuffixes: List<String>): Set<String> {
        val result = HashSet<String>()
        for (domain in hostSuffixes) {
            result.addAll(exceptions[domain].orEmpty())
        }
        return result
    }

    companion object {
        const val MAX_PROCEDURAL_PER_HOST = 40
        val EMPTY = CosmeticFilters()

        private val unsupportedTokens = listOf(
            ":has-text", ":-abp-", ":xpath", ":upward", ":remove", ":style",
            ":matches-css", ":matches-path", ":min-text-length", ":watch-attr",
            ":others", ":if",
        )

        fun hostSuffixes(host: String): List<String> {
            val clean = normalize(host)
            if (clean.isEmpty()) return emptyList()
            val out = ArrayList<String>(4)
            var cur = clean
            while (cur.isNotEmpty()) {
                out.add(cur)
                val dot = cur.indexOf('.')
                if (dot < 0) break
                cur = cur.substring(dot + 1)
            }
            return out
        }

        fun parseLines(lineSources: List<List<String>>): CosmeticFilters {
            val generic = LinkedHashSet<String>()
            val genericSeen = HashSet<String>()
            val genericExcluded = HashMap<String, Set<String>>()
            val byDomain = LinkedHashMap<String, LinkedHashSet<String>>()
            val exceptions = HashMap<String, MutableSet<String>>()
            val globalExceptions = HashSet<String>()
            val proceduralByDomain = HashMap<String, LinkedHashSet<ProceduralRule>>()
            val proceduralExceptions = HashMap<String, MutableSet<ProceduralRule>>()

            for (lines in lineSources) {
                for (raw in lines) {
                    val line = trimRule(raw)
                    if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) continue
                    val hash = line.indexOf('#')
                    if (hash < 0) continue
                    val rest = line.substring(hash)
                    val exception: Boolean
                    val extendedMarker: Boolean
                    val selectorStart: Int
                    when {
                        rest.startsWith("##") -> {
                            exception = false
                            extendedMarker = false
                            selectorStart = hash + 2
                        }
                        rest.startsWith("#@#") -> {
                            exception = true
                            extendedMarker = false
                            selectorStart = hash + 3
                        }
                        rest.startsWith("#?#") -> {
                            exception = false
                            extendedMarker = true
                            selectorStart = hash + 3
                        }
                        rest.startsWith("#@?#") -> {
                            exception = true
                            extendedMarker = true
                            selectorStart = hash + 4
                        }
                        else -> continue
                    }
                    val selector = trimRule(line.substring(selectorStart))
                    val parsedDomains = domains(line.substring(0, hash)) ?: continue

                    // Scriptlets (##+js(...)) are intentionally skipped in Phase 3B.
                    if (!extendedMarker && selector.startsWith("+js(") && selector.endsWith(")")) {
                        continue
                    }

                    if (parsedDomains.included.isNotEmpty()) {
                        val procedural = parseProcedural(selector)
                        if (procedural != null) {
                            if (exception) {
                                if (parsedDomains.excluded.isNotEmpty()) continue
                                for (domain in parsedDomains.included) {
                                    proceduralExceptions.getOrPut(domain) { HashSet() }.add(procedural)
                                }
                            } else {
                                for (domain in parsedDomains.included) {
                                    proceduralByDomain.getOrPut(domain) { LinkedHashSet() }.add(procedural)
                                }
                                for (excluded in parsedDomains.excluded) {
                                    proceduralExceptions.getOrPut(excluded) { HashSet() }.add(procedural)
                                }
                            }
                            continue
                        }
                    }

                    if (extendedMarker) continue
                    if (!isSupported(selector)) continue

                    if (parsedDomains.included.isEmpty() && parsedDomains.excluded.isEmpty()) {
                        if (exception) {
                            globalExceptions.add(selector)
                        } else if (genericSeen.add(selector)) {
                            generic.add(selector)
                            genericExcluded.remove(selector)
                        }
                        continue
                    }

                    if (exception) {
                        if (parsedDomains.excluded.isNotEmpty()) continue
                        for (domain in parsedDomains.included) exceptions.getOrPut(domain) { HashSet() }.add(selector)
                        continue
                    }

                    if (parsedDomains.included.isEmpty()) {
                        if (selector in genericSeen) continue
                        val excluded = parsedDomains.excluded.toSet()
                        val existing = genericExcluded[selector]
                        if (existing != null) {
                            val overlap = existing intersect excluded
                            if (overlap.isEmpty()) {
                                genericExcluded.remove(selector)
                                if (genericSeen.add(selector)) generic.add(selector)
                            } else {
                                genericExcluded[selector] = overlap
                            }
                        } else {
                            genericExcluded[selector] = excluded
                        }
                        continue
                    }

                    for (domain in parsedDomains.included) {
                        byDomain.getOrPut(domain) { LinkedHashSet() }.add(selector)
                    }
                    for (excluded in parsedDomains.excluded) {
                        exceptions.getOrPut(excluded) { HashSet() }.add(selector)
                    }
                }
            }

            val keptByDomain = HashMap<String, List<String>>()
            for ((domain, selectors) in byDomain) {
                val own = exceptions[domain].orEmpty()
                val kept = selectors.filter { it !in globalExceptions && it !in own }
                if (kept.isNotEmpty()) keptByDomain[domain] = kept
            }
            val keptGenericExcluded = genericExcluded.filterKeys { it !in globalExceptions }
            val keptProcedural = HashMap<String, List<ProceduralRule>>()
            for ((domain, rules) in proceduralByDomain) {
                val own = proceduralExceptions[domain].orEmpty()
                val kept = rules.filter { it !in own }
                if (kept.isNotEmpty()) keptProcedural[domain] = kept
            }

            return CosmeticFilters(
                generic = generic.filter { it !in globalExceptions },
                genericExcluded = keptGenericExcluded,
                byDomain = keptByDomain,
                exceptions = exceptions.mapValues { it.value.toSet() },
                proceduralByDomain = keptProcedural,
                proceduralExceptions = proceduralExceptions.mapValues { it.value.toSet() },
            )
        }

        fun parse(texts: List<String>): CosmeticFilters =
            parseLines(texts.map { it.lineSequence().toList() })

        fun cssChunks(selectors: List<String>): List<String> {
            if (selectors.isEmpty()) return emptyList()
            val rules = ArrayList<String>()
            var start = 0
            while (start < selectors.size) {
                val end = minOf(start + 500, selectors.size)
                rules.add(selectors.subList(start, end).joinToString(",\n") + "{display:none!important}")
                start = end
            }
            return rules
        }

        private val disallowedProceduralTokens = listOf(
            ":-abp-", ":xpath", ":remove", ":matches-css", ":matches-path",
            ":min-text-length", ":watch-attr", ":others", ":if",
        )

        private fun parseProcedural(selector: String): ProceduralRule? {
            if (selector.startsWith("+") || selector.startsWith("^")) return null
            val plain = withoutQuotedValues(selector)
            if (":has-text(" !in plain && ":upward(" !in plain && ":style(" !in plain) return null
            if (disallowedProceduralTokens.any { it in plain }) return null
            var baseEnd = selector.length
            var hasText: String? = null
            var upward: String? = null
            var style: String? = null
            var cursor = 0
            while (cursor < selector.length) {
                val op = when {
                    selector.startsWith(":has-text(", cursor) -> ":has-text("
                    selector.startsWith(":upward(", cursor) -> ":upward("
                    selector.startsWith(":style(", cursor) -> ":style("
                    else -> {
                        cursor++
                        continue
                    }
                }
                if (baseEnd == selector.length) baseEnd = cursor
                val argStart = cursor + op.length
                val close = matchingParen(selector, argStart) ?: return null
                val arg = trimRule(selector.substring(argStart, close))
                if (arg.isEmpty()) return null
                when (op) {
                    ":has-text(" -> hasText = arg
                    ":upward(" -> upward = arg
                    ":style(" -> style = arg
                }
                cursor = close + 1
            }
            val base = trimRule(selector.substring(0, baseEnd))
            if (base.isEmpty() || !isSupported(base)) return null
            return ProceduralRule(base, hasText, upward, style)
        }

        private fun matchingParen(text: String, start: Int): Int? {
            var depth = 1
            var i = start
            while (i < text.length) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> if (--depth == 0) return i
                }
                i++
            }
            return null
        }

        private data class ParsedDomains(val included: List<String>, val excluded: List<String>)

        private fun domains(prefix: String): ParsedDomains? {
            if (prefix.isEmpty()) return ParsedDomains(emptyList(), emptyList())
            val included = ArrayList<String>()
            val excluded = ArrayList<String>()
            for (rawDomain in prefix.split(',')) {
                val trimmed = trimRule(rawDomain).lowercase()
                val negated = trimmed.startsWith("~")
                val domain = if (negated) trimmed.substring(1) else trimmed
                if (domain.isEmpty() || !domain.all(::isDomainCharacter)) return null
                if (negated) excluded.add(domain) else included.add(domain)
            }
            return ParsedDomains(included, excluded)
        }

        private fun trimRule(text: String): String = text.trim(::isPadding)

        private fun isPadding(character: Char): Boolean =
            character == ' ' || character == '\t' || character == '\n' || character == '\u000C' || character == '\r'

        private fun isDomainCharacter(character: Char): Boolean =
            character in 'a'..'z' || character in '0'..'9' || character == '.' || character == '-' || character == '_'

        private fun withoutQuotedValues(selector: String): String = buildString {
            var quote: Char? = null
            for (character in selector) {
                val open = quote
                if (open != null) {
                    if (character == open) quote = null
                    continue
                }
                if (character == '"' || character == '\'') {
                    quote = character
                    continue
                }
                append(character)
            }
        }

        private fun isSeparator(character: Char): Boolean =
            character == '>' || character == '+' || character == '~' || character == ','

        private fun isSupported(selector: String): Boolean {
            if (selector.isEmpty()) return false
            if (selector.startsWith("+") || selector.startsWith("^")) return false
            val plain = withoutQuotedValues(selector)
            if (unsupportedTokens.any { plain.contains(it) }) return false
            val trimmed = trimRule(plain)
            if (trimmed.isEmpty() || isSeparator(trimmed.first()) || isSeparator(trimmed.last())) return false
            var previous: Char? = null
            for (character in plain) {
                if (isPadding(character)) continue
                if (isSeparator(character) && previous?.let(::isSeparator) == true) return false
                previous = character
            }

            var brackets = 0
            var parentheses = 0
            var quote: Char? = null
            for (character in selector) {
                val open = quote
                if (open != null) {
                    if (character == open) quote = null
                    continue
                }
                when (character) {
                    '"', '\'' -> quote = character
                    '[' -> brackets++
                    ']' -> {
                        if (--brackets < 0) return false
                    }
                    '(' -> parentheses++
                    ')' -> {
                        if (--parentheses < 0) return false
                    }
                    '{', '}', '\\' -> return false
                }
            }
            return quote == null && brackets == 0 && parentheses == 0
        }

        private fun normalize(host: String): String = host.lowercase().trimEnd('.')
    }
}
