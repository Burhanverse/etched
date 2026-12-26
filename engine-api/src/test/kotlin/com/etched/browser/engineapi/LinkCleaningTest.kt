// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkCleaningTest {

    @Test
    fun goldenContractCases() {
        val cases = listOf(
            Triple("no tracking, nothing to do", "https://example.com/a?b=1", null),
            Triple("no query, nothing to do", "https://example.com/a", null),
            Triple("fbclid is removed", "https://example.com/a?fbclid=abc", "https://example.com/a"),
            Triple("other parameters stay in order", "https://example.com/a?x=1&gclid=zz&y=2", "https://example.com/a?x=1&y=2"),
            Triple("utm_ prefix", "https://example.com/?utm_source=a&utm_medium=b&id=7", "https://example.com/?id=7"),
            Triple("percent-encoded values stay as written", "https://example.com/s?q=a%20b%26c&utm_source=x", "https://example.com/s?q=a%20b%26c"),
            Triple("fragment is kept", "https://example.com/a?mc_eid=1#top", "https://example.com/a#top"),
            Triple("name match ignores case", "https://example.com/a?FBCLID=1&Id=2", "https://example.com/a?Id=2"),
            Triple("a parameter that only contains a name stays", "https://example.com/a?notfbclid=1", null),
            Triple("a signed address keeps its query", "https://bucket.s3.amazonaws.com/f.pdf?utm_source=mail&X-Amz-Signature=abc", null),
            Triple("a link with a token keeps its query", "https://example.com/verify?token=abc&utm_campaign=x", null),
            Triple("facebook redirect is unwrapped", "https://l.facebook.com/l.php?u=https%3A%2F%2Fexample.com%2Fp%3Fa%3D1%26fbclid%3Dxyz&h=AT0", "https://example.com/p?a=1"),
            Triple("instagram redirect is unwrapped", "https://l.instagram.com/?u=https%3A%2F%2Fexample.com%2F&e=1", "https://example.com/"),
            Triple("google redirect is unwrapped", "https://www.google.com/url?q=https://example.com/x&sa=U&ved=1", "https://example.com/x"),
            Triple("google redirect with url=", "https://www.google.de/url?sa=t&url=https%3A%2F%2Fexample.com%2Fx", "https://example.com/x"),
            Triple("google redirect on a second-level country domain", "https://www.google.com.au/url?q=https://example.com/x&sa=U", "https://example.com/x"),
            Triple("google redirect on co.uk", "https://www.google.co.uk/url?q=https://example.com/x", "https://example.com/x"),
            Triple("a host that only starts with google. stays", "https://google.example/url?q=https://example.com/x", null),
            Triple("google url? that is not a link stays", "https://www.google.com/url?q=hello+world", null),
            Triple("google url? with a path on google stays", "https://www.google.com/url?q=/search%3Fq%3Dx", null),
            Triple("a redirect to another scheme stays", "https://l.facebook.com/l.php?u=javascript%3Aalert(1)", null),
            Triple("a redirect without a target stays", "https://l.facebook.com/l.php?h=AT0", null),
            Triple("other facebook pages stay", "https://www.facebook.com/groups/1?ref=share", null),
            Triple("google amp viewer", "https://www.google.com/amp/s/example.com/story/1?x=2", "https://example.com/story/1?x=2"),
            Triple("amp cache", "https://example-com.cdn.ampproject.org/c/s/example.com/story/1?amp_js_v=0.1", "https://example.com/story/1"),
            Triple("amp cache, viewer path", "https://cdn.ampproject.org/v/s/example.com/a", "https://example.com/a"),
            Triple("amp cache keeps the fragment", "https://cdn.ampproject.org/c/s/example.com/a#part", "https://example.com/a#part"),
            Triple("amp cache without s stays", "https://example-com.cdn.ampproject.org/c/example.com/a", null),
            Triple("amp target must be a host", "https://www.google.com/amp/s/localhost-only/x", null),
            Triple("amp target is cleaned too", "https://www.google.com/amp/s/example.com/a?fbclid=1", "https://example.com/a"),
            Triple("a redirect to an amp viewer is unwrapped twice", "https://www.google.com/url?q=https%3A%2F%2Fwww.google.com%2Famp%2Fs%2Fexample.com%2Fa", "https://example.com/a"),
            Triple("other schemes are never touched", "mailto:me@example.com?utm_source=a", null),
            Triple("an address without a host stays", "https:///a?fbclid=1", null),
            Triple("a redirect to a host not written as browsers send it stays", "https://l.facebook.com/l.php?u=https%3A%2F%2Fb%C3%BCcher.example%2F", null),
            Triple("an IPv6 host is cleaned", "https://[2001:db8::1]:8443/a?fbclid=1", "https://[2001:db8::1]:8443/a"),
            Triple("port and userinfo do not fool the host", "https://l.facebook.com:443/l.php?u=https%3A%2F%2Fexample.com%2F", "https://example.com/"),
        )

        for ((name, url, expected) in cases) {
            assertEquals("Golden case failed: $name", expected, LinkCleaning.clean(url))
        }
    }

    @Test
    fun cleanerReturnWindowAndForget() {
        var now = 1_000L
        val cleaner = LinkCleaner { now }
        val dirty = "https://example.com/post?fbclid=123"
        val clean = "https://example.com/post"

        assertEquals(clean, cleaner.cleaned(dirty) { true })
        // Cleaned load itself is not cleaned again
        assertNull(cleaner.cleaned(clean) { true })
        // Site bouncing back to the original tracked URL within 10s is allowed through
        now += 2_000L
        assertNull(cleaner.cleaned(dirty) { true })

        // After window expires, cleaning applies again
        now += 15_000L
        assertEquals(clean, cleaner.cleaned(dirty) { true })
        cleaner.forget()
        assertEquals(clean, cleaner.cleaned(dirty) { true })
    }

    @Test
    fun cleanerRespectsAllowlist() {
        val cleaner = LinkCleaner { 5_000L }
        assertNull(cleaner.cleaned("https://example.com/a?utm_source=x") { host -> host != "example.com" })
    }
}
