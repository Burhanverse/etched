// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.UrlParser

data class CompiledFilters(
    val blockedDomains: Set<String>,
    val blockedPatterns: List<String>,
    val allowlistedHosts: Set<String>,
)

/**
 * Pure-Kotlin Adblock / EasyList / EasyPrivacy rule compiler and matcher.
 * Supports `||domain^` host anchors, `@@||allow^` exceptions, plain substring/path
 * patterns, and ignores `!` comments and `##` cosmetic selectors.
 */
object FilterEngine {

    fun parseRules(
        lines: Sequence<String>,
        outDomains: MutableSet<String>,
        outPatterns: MutableList<String>,
        outAllowlist: MutableSet<String>,
    ) {
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) continue
            if (line.contains("##") || line.contains("#@#")) continue

            if (line.startsWith("@@||")) {
                val host = extractAnchoredHost(line.removePrefix("@@||"))
                if (host.isNotEmpty()) outAllowlist.add(host)
                continue
            }
            if (line.startsWith("||")) {
                val host = extractAnchoredHost(line.removePrefix("||"))
                if (host.isNotEmpty()) {
                    val remainder = line.removePrefix("||").removePrefix(host)
                    if (remainder.isEmpty() || remainder == "^" || remainder.startsWith("^$")) {
                        outDomains.add(host)
                    } else {
                        outPatterns.add(host + remainder.substringBefore("$").replace("^", ""))
                    }
                }
                continue
            }
            val cleaned = line.substringBefore("$").replace("^", "").lowercase()
            if (cleaned.length >= 3) {
                outPatterns.add(cleaned)
            }
        }
    }

    fun compile(
        easyListLines: List<String>,
        easyPrivacyLines: List<String>,
        config: FilterRuleConfig,
    ): CompiledFilters {
        val domains = LinkedHashSet<String>()
        val patterns = ArrayList<String>()
        val allowlist = LinkedHashSet<String>()

        if (config.easyListEnabled) {
            parseRules(easyListLines.asSequence(), domains, patterns, allowlist)
        }
        if (config.easyPrivacyEnabled) {
            parseRules(easyPrivacyLines.asSequence(), domains, patterns, allowlist)
        }
        if (config.customRules.isNotEmpty()) {
            parseRules(config.customRules.asSequence(), domains, patterns, allowlist)
        }
        for (site in config.allowlistedSites) {
            val clean = site.trim().lowercase().removePrefix("www.")
            if (clean.isNotEmpty()) allowlist.add(clean)
        }
        return CompiledFilters(
            blockedDomains = domains,
            blockedPatterns = patterns.distinct(),
            allowlistedHosts = allowlist,
        )
    }

    fun match(url: String, pageHost: String?, compiled: CompiledFilters): String? {
        val cleanPageHost = pageHost?.trim()?.lowercase()?.removePrefix("www.") ?: ""
        if (cleanPageHost.isNotEmpty() && isHostOrSubdomainIn(cleanPageHost, compiled.allowlistedHosts)) {
            return null
        }
        val reqHost = UrlParser.displayHost(url).lowercase().removePrefix("www.")
        if (reqHost.isNotEmpty()) {
            if (isHostOrSubdomainIn(reqHost, compiled.allowlistedHosts)) return null
            val matchedDomain = findMatchingDomain(reqHost, compiled.blockedDomains)
            if (matchedDomain != null) return "||$matchedDomain^"
        }
        val lowerUrl = url.lowercase()
        for (pattern in compiled.blockedPatterns) {
            if (lowerUrl.contains(pattern)) return pattern
        }
        return null
    }

    private fun extractAnchoredHost(rest: String): String {
        val end = rest.indexOfAny(charArrayOf('^', '/', '$', '*'))
        val host = if (end >= 0) rest.substring(0, end) else rest
        return host.trim().lowercase().removePrefix("www.")
    }

    private fun isHostOrSubdomainIn(host: String, set: Set<String>): Boolean =
        findMatchingDomain(host, set) != null

    private fun findMatchingDomain(host: String, set: Set<String>): String? {
        var cur = host
        while (cur.isNotEmpty()) {
            if (cur in set) return cur
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return null
    }
}
