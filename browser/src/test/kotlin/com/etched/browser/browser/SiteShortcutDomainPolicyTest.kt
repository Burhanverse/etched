// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteShortcutDomainPolicyTest {

    @Test
    fun publicSuffixDefaultsWorkForSingleAndMultiPartTlds() {
        assertEquals("example.com", SiteShortcutDomainPolicy.defaultDomainFor("https://app.sub.example.com/path"))
        assertEquals("bbc.co.uk", SiteShortcutDomainPolicy.defaultDomainFor("https://news.bbc.co.uk/sport"))
        assertEquals("alice.github.io", SiteShortcutDomainPolicy.defaultDomainFor("https://alice.github.io/notes/"))
        assertEquals("192.168.1.10", SiteShortcutDomainPolicy.defaultDomainFor("http://192.168.1.10:8080/ui"))
    }

    @Test
    fun blocksLookAlikeIdnHomographsAndUserInfoSpoofing() {
        val allowed = listOf("example.com")
        assertTrue(SiteShortcutDomainPolicy.isUrlAllowed("https://example.com/home", allowed, allowSubdomains = true))
        assertTrue(SiteShortcutDomainPolicy.isUrlAllowed("https://sub.example.com/x", allowed, allowSubdomains = true))
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("https://sub.example.com/x", allowed, allowSubdomains = false))

        // Look-alike suffix and prefix traps must NEVER match.
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("https://evilexample.com/", allowed, allowSubdomains = true))
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("https://example.com.evil.net/", allowed, allowSubdomains = true))
        // Userinfo spoofing.
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("https://example.com@evil.net/", allowed, allowSubdomains = true))
        // Hostile schemes.
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("javascript:alert(1)", allowed, allowSubdomains = true))
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("file:///etc/passwd", allowed, allowSubdomains = true))

        // IDN homograph (Cyrillic а/е in apple.com) must NOT match ASCII apple.com.
        assertFalse(
            SiteShortcutDomainPolicy.isUrlAllowed(
                "https://\u0430pple.com/",
                listOf("apple.com"),
                allowSubdomains = true,
            ),
        )
        // Valid punycode matches itself canonically.
        assertEquals("xn--bcher-kva.example", SiteShortcutDomainPolicy.canonicalHost("https://b\u00fccher.example/"))
        assertTrue(
            SiteShortcutDomainPolicy.isUrlAllowed(
                "https://xn--bcher-kva.example/read",
                listOf("b\u00fccher.example"),
                allowSubdomains = false,
            ),
        )
        assertNull(SiteShortcutDomainPolicy.canonicalHost("not a host / bad"))
    }

    @Test
    fun ipAddressesMatchExactlyNeverBySubdomainWildcard() {
        assertTrue(SiteShortcutDomainPolicy.isUrlAllowed("http://192.168.1.50:8080/a", listOf("192.168.1.50"), allowSubdomains = true))
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("http://192.168.1.51/", listOf("192.168.1.50"), allowSubdomains = true))
        assertTrue(SiteShortcutDomainPolicy.isUrlAllowed("http://[::1]:3000/", listOf("::1"), allowSubdomains = true))
        assertFalse(SiteShortcutDomainPolicy.isUrlAllowed("http://[::2]/", listOf("::1"), allowSubdomains = true))
    }

    @Test
    fun detectsThirdPartySignInRedirects() {
        assertTrue(SiteShortcutDomainPolicy.isLikelySignInRedirect("https://accounts.google.com/o/oauth2/auth"))
        assertTrue(SiteShortcutDomainPolicy.isLikelySignInRedirect("https://login.microsoftonline.com/common/oauth2"))
        assertTrue(SiteShortcutDomainPolicy.isLikelySignInRedirect("https://sso.partner.example/login?next=/"))
        assertFalse(SiteShortcutDomainPolicy.isLikelySignInRedirect("https://ads.tracker.example/click"))
    }

    @Test
    fun parsesAndDeduplicatesUserAllowedDomainsInput() {
        val parsed = SiteShortcutDomainPolicy.parseAllowedDomainsInput("Example.COM, https://auth.example.org/login\nexample.com; bad/host")
        assertEquals(listOf("example.com", "auth.example.org"), parsed)
    }
}
