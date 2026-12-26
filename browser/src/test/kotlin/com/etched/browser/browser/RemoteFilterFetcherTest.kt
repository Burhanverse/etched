// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteFilterFetcherTest {

    @Test
    fun normalizesGithubGitlabAndCodebergBlobUrls() {
        assertEquals(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            RemoteFilterFetcher.normalizeRemoteUrl("https://github.com/StevenBlack/hosts/blob/master/hosts"),
        )
        assertEquals(
            "https://gitlab.com/group/sub/repo/-/raw/main/hosts.txt",
            RemoteFilterFetcher.normalizeRemoteUrl("https://gitlab.com/group/sub/repo/-/blob/main/hosts.txt"),
        )
        assertEquals(
            "https://codeberg.org/owner/repo/raw/branch/main/blocklist.txt",
            RemoteFilterFetcher.normalizeRemoteUrl("https://codeberg.org/owner/repo/src/branch/main/blocklist.txt"),
        )
    }

    @Test
    fun validatesHttpsAndRejectsUnsafeUrls() {
        assertTrue(RemoteFilterFetcher.isValidHttpsUrl("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("http://example.com/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://localhost/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://127.0.0.1/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://192.168.1.10/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://172.16.0.1/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://100.64.0.1/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://[fe80::1]/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://[fc00::1]/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://router.local/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://intranet/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://user:pass@example.com/hosts.txt"))
        assertFalse(RemoteFilterFetcher.isValidHttpsUrl("https://example.com/has space.txt"))
    }

    @Test
    fun fetchFailsClosedWithoutAGenuineUserAgent() {
        // No provider, and a spoofed provider value, must both fail before
        // any request is sent (no platform/branded identity ever leaves).
        val noProvider = RemoteFilterFetcher.fetch("https://example.com/hosts.txt")
        assertTrue(noProvider.isFailure)
        assertEquals("User agent unavailable", noProvider.exceptionOrNull()?.message)

        val spoofed = RemoteFilterFetcher.fetch("https://example.com/hosts.txt") { "EtchedBrowser-Shield/1.0" }
        assertTrue(spoofed.isFailure)
        assertEquals("User agent unavailable", spoofed.exceptionOrNull()?.message)
    }

    @Test
    fun infersReadableListName() {
        assertEquals(
            "StevenBlack/hosts",
            RemoteFilterFetcher.inferListName("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"),
        )
        assertEquals(
            "domainswild2",
            RemoteFilterFetcher.inferListName("https://small.oisd.nl/domainswild2"),
        )
    }
}
