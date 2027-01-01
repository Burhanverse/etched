// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.FilterRuleConfig
import com.etched.browser.engineapi.UrlParser

data class CompiledFilters(
    val blockedDomains: Set<String>,
    val blockedPatterns: List<String>,
    val allowlistedHosts: Set<String>,
    val globalAllowlistedHosts: Set<String> = allowlistedHosts,
    val profileAllowlistedHosts: Map<String, Set<String>> = emptyMap(),
)

/**
 * Pure-Kotlin Adblock / EasyList / EasyPrivacy / Hosts / Domain rule compiler and matcher.
 * Supports `||domain^` host anchors, `@@||allow^` exceptions, hosts-file lines (`0.0.0.0`,
 * `127.0.0.1`, `::`, `::1`), `address=/domain/` dnsmasq lines, `*.wildcard` domains, plain
 * domain-per-line lists, and substring/path patterns, while ignoring comments and cosmetic rules.
 */
object FilterEngine {

    const val MAX_BLOCKED_DOMAINS = 200_000
    const val MAX_BLOCKED_PATTERNS = 2_000

    private val LOCALHOST_NAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "local",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback",
        "ip6-localnet",
        "ip6-mcastprefix",
        "ip6-allnodes",
        "ip6-allrouters",
        "ip6-allhosts",
        "0.0.0.0",
    )

    private val HOSTS_PREFIXES = setOf("0.0.0.0", "127.0.0.1", "::", "::1")

    fun parseRules(
        lines: Sequence<String>,
        outDomains: MutableSet<String>,
        outPatterns: MutableList<String>,
        outAllowlist: MutableSet<String>,
    ) {
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.startsWith("#")) continue
            if (line.contains("##") || line.contains("#@#") || line.contains("#?#")) continue

            if (line.startsWith("@@||")) {
                val host = extractAnchoredHost(line.removePrefix("@@||"))
                if (isValidDomain(host)) outAllowlist.add(host)
                continue
            }
            if (line.startsWith("||")) {
                val host = extractAnchoredHost(line.removePrefix("||"))
                if (isValidDomain(host)) {
                    val remainder = line.removePrefix("||").removePrefix(host)
                    if (remainder.isEmpty() || remainder == "^" || remainder.startsWith("^$")) {
                        if (outDomains.size < MAX_BLOCKED_DOMAINS) outDomains.add(host)
                    } else if (outPatterns.size < MAX_BLOCKED_PATTERNS) {
                        outPatterns.add(host + remainder.substringBefore("$").replace("^", ""))
                    }
                }
                continue
            }

            val withoutComment = line.substringBefore("#").trim()
            if (withoutComment.isEmpty()) continue

            // Hosts file format: `0.0.0.0 ad.example.com tracking.example.com`
            val tokens = withoutComment.split(Regex("\\s+"))
            if (tokens.size >= 2 && tokens[0] in HOSTS_PREFIXES) {
                for (i in 1 until tokens.size) {
                    val domain = tokens[i].lowercase().removePrefix("www.")
                    if (domain !in LOCALHOST_NAMES && isValidDomain(domain)) {
                        if (outDomains.size < MAX_BLOCKED_DOMAINS) outDomains.add(domain)
                    }
                }
                continue
            }

            // dnsmasq format: `address=/ad.example.com/0.0.0.0` or `server=/ad.example.com/`
            if (withoutComment.startsWith("address=/") || withoutComment.startsWith("server=/")) {
                val afterSlash = withoutComment.substringAfter('/')
                val domain = afterSlash.substringBefore('/').trim().lowercase().removePrefix("www.")
                if (isValidDomain(domain) && outDomains.size < MAX_BLOCKED_DOMAINS) {
                    outDomains.add(domain)
                }
                continue
            }

            // Wildcard domain list: `*.ad.example.com`
            if (withoutComment.startsWith("*.")) {
                val domain = withoutComment.removePrefix("*.").lowercase().removePrefix("www.")
                if (isValidDomain(domain) && outDomains.size < MAX_BLOCKED_DOMAINS) {
                    outDomains.add(domain)
                }
                continue
            }

            // Plain domain-per-line list: `ad.example.com`
            if (tokens.size == 1 && !withoutComment.contains('/') && !withoutComment.contains('*') && !withoutComment.contains('$')) {
                val domain = withoutComment.lowercase().removePrefix("www.")
                if (domain !in LOCALHOST_NAMES && isValidDomain(domain)) {
                    if (outDomains.size < MAX_BLOCKED_DOMAINS) outDomains.add(domain)
                    continue
                }
            }

            if (outPatterns.size < MAX_BLOCKED_PATTERNS) {
                val cleaned = line.substringBefore("$").replace("^", "").lowercase()
                if (cleaned.length >= 3) {
                    outPatterns.add(cleaned)
                }
            }
        }
    }

    fun countRules(text: String): Int {
        val domains = LinkedHashSet<String>()
        val patterns = ArrayList<String>()
        val allowlist = LinkedHashSet<String>()
        parseRules(text.lineSequence(), domains, patterns, allowlist)
        return domains.size + patterns.size + allowlist.size
    }

    fun compile(
        easyListLines: List<String>,
        easyPrivacyLines: List<String>,
        config: FilterRuleConfig,
        remoteListLines: List<List<String>> = emptyList(),
    ): CompiledFilters {
        val domains = LinkedHashSet<String>()
        val patterns = ArrayList<String>()
        val allowlist = LinkedHashSet<String>()

        if (config.masterEnabled) {
            if (config.easyListEnabled) {
                parseRules(easyListLines.asSequence(), domains, patterns, allowlist)
            }
            if (config.easyPrivacyEnabled) {
                parseRules(easyPrivacyLines.asSequence(), domains, patterns, allowlist)
            }
            for (remote in remoteListLines) {
                parseRules(remote.asSequence(), domains, patterns, allowlist)
            }
            if (config.customRulesEnabled && config.customRules.isNotEmpty()) {
                parseRules(config.customRules.asSequence(), domains, patterns, allowlist)
            }
        }
        val globalAllowlist = LinkedHashSet<String>(allowlist)
        val profileAllowlists = config.allAllowlistedSitesByProfile()
        for (site in config.allowlistedSites) {
            val clean = site.trim().lowercase().removePrefix("www.")
            if (clean.isNotEmpty()) allowlist.add(clean)
        }
        return CompiledFilters(
            blockedDomains = domains,
            blockedPatterns = patterns.distinct(),
            allowlistedHosts = allowlist,
            globalAllowlistedHosts = globalAllowlist,
            profileAllowlistedHosts = profileAllowlists,
        )
    }

    fun isAllowlistedForProfile(
        host: String,
        compiled: CompiledFilters,
        profileId: String = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
        isPrivate: Boolean = false,
        privateAllowlistedHosts: Set<String> = emptySet(),
    ): Boolean {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        if (isHostOrSubdomainIn(clean, compiled.globalAllowlistedHosts)) return true
        return if (isPrivate) {
            isHostOrSubdomainIn(clean, privateAllowlistedHosts)
        } else {
            val pid = profileId.trim().ifBlank { com.etched.browser.engineapi.DEFAULT_PROFILE_ID }
            val scoped = compiled.profileAllowlistedHosts[pid].orEmpty()
            scoped.isNotEmpty() && isHostOrSubdomainIn(clean, scoped)
        }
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

    private fun isValidDomain(raw: String): Boolean {
        if (raw.length !in 4..253 || !raw.contains('.') || raw.contains("..")) return false
        if (raw.first() == '.' || raw.last() == '.' || raw.first() == '-' || raw.last() == '-') return false
        var allDigitsAndDots = true
        for (ch in raw) {
            val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '.' || ch == '-'
            if (!ok) return false
            if (ch !in '0'..'9' && ch != '.') allDigitsAndDots = false
        }
        return !allDigitsAndDots
    }

    private fun isHostOrSubdomainIn(host: String, set: Set<String>): Boolean {
        if (host in set) return true
        val bare = stripPort(host)
        return bare.isNotEmpty() && findMatchingDomain(bare, set) != null
    }

    internal fun stripPort(host: String): String {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.startsWith("[")) {
            val close = clean.indexOf(']')
            return if (close > 0) clean.substring(0, close + 1) else clean
        }
        val colon = clean.lastIndexOf(':')
        if (colon <= 0) return clean
        val portPart = clean.substring(colon + 1)
        return if (portPart.isNotEmpty() && portPart.all { it in '0'..'9' }) {
            clean.substring(0, colon)
        } else {
            clean
        }
    }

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
