// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaIdentityRulesTest {

    private val regularOwner = MediaOwnerKey(
        tabId = "tab-1",
        profileId = MediaOwnerKey.PROFILE_REGULAR,
        sessionToken = 10L,
        viewToken = 1L,
        navigationGeneration = 3L,
        isPrivate = false,
    )

    private val privateOwner = MediaOwnerKey(
        tabId = "tab-p",
        profileId = MediaOwnerKey.PROFILE_PRIVATE,
        sessionToken = 11L,
        viewToken = 1L,
        navigationGeneration = 1L,
        isPrivate = true,
    )

    @Test
    fun staleCallbacksFromOlderGenerationOrSessionAreRejected() {
        assertFalse(
            MediaIdentityRules.isStaleCallback(
                expectedOwner = regularOwner,
                callbackTabId = "tab-1",
                callbackProfileId = MediaOwnerKey.PROFILE_REGULAR,
                callbackSessionToken = 10L,
                callbackViewToken = 1L,
                callbackNavigationGeneration = 3L,
            ),
        )
        assertTrue(
            MediaIdentityRules.isStaleCallback(
                expectedOwner = regularOwner,
                callbackTabId = "tab-1",
                callbackProfileId = MediaOwnerKey.PROFILE_REGULAR,
                callbackSessionToken = 10L,
                callbackViewToken = 1L,
                callbackNavigationGeneration = 2L,
            ),
        )
        assertTrue(
            MediaIdentityRules.isStaleCallback(
                expectedOwner = regularOwner,
                callbackTabId = "tab-1",
                callbackProfileId = MediaOwnerKey.PROFILE_REGULAR,
                callbackSessionToken = 99L,
                callbackViewToken = 1L,
                callbackNavigationGeneration = 3L,
            ),
        )
        assertTrue(
            MediaIdentityRules.isStaleCallback(
                expectedOwner = regularOwner,
                callbackTabId = "tab-2",
                callbackProfileId = MediaOwnerKey.PROFILE_REGULAR,
                callbackSessionToken = 10L,
                callbackViewToken = 1L,
                callbackNavigationGeneration = 3L,
            ),
        )
    }

    @Test
    fun privateTabsNeverExposeSnapshotsOrPassCommandValidation() {
        assertFalse(MediaIdentityRules.canExposeExternally(isPrivate = true))
        assertTrue(MediaIdentityRules.canExposeExternally(isPrivate = false))

        assertNull(
            MediaIdentityRules.buildBoundedSnapshot(
                owner = privateOwner,
                rawTitle = "Secret Video",
                rawUrl = "https://private.example/watch?v=123",
                positionSeconds = 10.0,
                durationSeconds = 120.0,
                playbackRate = 1.0,
                isPlaying = true,
                hasVideo = true,
                videoWidth = 1280,
                videoHeight = 720,
            ),
        )
        assertFalse(
            MediaIdentityRules.isOwnerStillValid(
                captured = privateOwner,
                live = privateOwner,
                sessionReplaced = false,
                mediaEnded = false,
            ),
        )
    }

    @Test
    fun snapshotSanitizesTitleOriginBoundsDurationAndSeekability() {
        val longTitle = "Hello\n\tWorld " + "x".repeat(200)
        val snap = MediaIdentityRules.buildBoundedSnapshot(
            owner = regularOwner,
            rawTitle = longTitle,
            rawUrl = "https://user:secret@Video.Example.COM:8443/watch?v=abc&token=xyz#top",
            positionSeconds = 150.0,
            durationSeconds = 120.0,
            playbackRate = 1.5,
            isPlaying = true,
            hasVideo = true,
            videoWidth = 1920,
            videoHeight = 1080,
        )!!
        assertEquals(MediaIdentityRules.MAX_TITLE_CHARS, snap.title.length)
        assertFalse(snap.title.contains("\n"))
        assertEquals("video.example.com", snap.origin)
        assertEquals(120_000L, snap.durationMs)
        assertEquals(120_000L, snap.positionMs)
        assertEquals(1.5f, snap.playbackRate)
        assertTrue(snap.canSeek)

        val infiniteSnap = MediaIdentityRules.buildBoundedSnapshot(
            owner = regularOwner,
            rawTitle = null,
            rawUrl = "https://live.example/stream?id=9",
            positionSeconds = -1.0,
            durationSeconds = Double.POSITIVE_INFINITY,
            playbackRate = 1.0,
            isPlaying = true,
            hasVideo = true,
            videoWidth = 1280,
            videoHeight = 720,
        )!!
        assertEquals("live.example", infiniteSnap.title)
        assertEquals(-1L, infiniteSnap.durationMs)
        assertFalse(infiniteSnap.canSeek)
    }

    @Test
    fun ownerArbiterPrecedenceAndCommandRejectionAfterInvalidation() {
        val arbiter = MediaOwnerArbiter()
        val bgAudio = regularOwner.copy(tabId = "tab-bg", sessionToken = 5L)
        val pipVideo = regularOwner.copy(tabId = "tab-pip", sessionToken = 10L)

        arbiter.captureBackgroundOwner(bgAudio)
        arbiter.captureBackgroundOwner(privateOwner) // ignored / cleared
        assertNull(arbiter.backgroundOwner)

        arbiter.captureBackgroundOwner(bgAudio)
        assertEquals(pipVideo, arbiter.enterExplicitPip(pipVideo))
        assertEquals(pipVideo, arbiter.effectiveOwner())

        // Restores live bgAudio on PiP exit
        assertEquals(bgAudio, arbiter.exitExplicitPip { it == bgAudio })

        // Rejects restore if bgAudio died/navigated while in PiP
        arbiter.enterExplicitPip(pipVideo)
        assertNull(arbiter.exitExplicitPip { false })
        assertNull(arbiter.effectiveOwner())

        // Command validation rejects navigated/replaced/ended owner
        assertTrue(MediaIdentityRules.isOwnerStillValid(pipVideo, pipVideo, sessionReplaced = false, mediaEnded = false))
        assertFalse(
            MediaIdentityRules.isOwnerStillValid(
                captured = pipVideo,
                live = pipVideo.copy(navigationGeneration = pipVideo.navigationGeneration + 1),
                sessionReplaced = false,
                mediaEnded = false,
            ),
        )
        assertFalse(MediaIdentityRules.isOwnerStillValid(pipVideo, pipVideo, sessionReplaced = true, mediaEnded = false))
        assertFalse(MediaIdentityRules.isOwnerStillValid(pipVideo, pipVideo, sessionReplaced = false, mediaEnded = true))
    }

    @Test
    fun commandGatewayEnforcesOwnerMatchSeekFiniteDurationAndTeardownClear() {
        val gw = MediaCommandGateway()
        val liveSnap = MediaIdentityRules.buildBoundedSnapshot(
            owner = regularOwner,
            rawTitle = "Live Stream",
            rawUrl = "https://stream.example/live",
            positionSeconds = 5.0,
            durationSeconds = Double.POSITIVE_INFINITY,
            playbackRate = 1.0,
            isPlaying = true,
            hasVideo = true,
            videoWidth = 1280,
            videoHeight = 720,
        )!!
        assertEquals(liveSnap, gw.publishOrClear(liveSnap, backgroundEnabled = true, isPipActive = false))
        assertTrue(gw.canDispatchCommand(regularOwner, regularOwner, isLiveActive = true))
        // Infinite duration must block seek
        assertNull(gw.validateSeekTargetMs(regularOwner, regularOwner, isLiveActive = true, requestedPosMs = 10_000L))

        val vodSnap = MediaIdentityRules.buildBoundedSnapshot(
            owner = regularOwner,
            rawTitle = "VOD",
            rawUrl = "https://video.example/watch",
            positionSeconds = 10.0,
            durationSeconds = 90.0,
            playbackRate = 1.0,
            isPlaying = true,
            hasVideo = true,
            videoWidth = 1280,
            videoHeight = 720,
        )!!
        gw.publishOrClear(vodSnap, backgroundEnabled = true, isPipActive = false)
        assertEquals(90_000L, gw.validateSeekTargetMs(regularOwner, regularOwner, isLiveActive = true, requestedPosMs = 500_000L))
        assertEquals(0L, gw.validateSeekTargetMs(regularOwner, regularOwner, isLiveActive = true, requestedPosMs = -50L))
        // Reject seek & commands after navigation generation bumps
        val navigated = regularOwner.copy(navigationGeneration = regularOwner.navigationGeneration + 1L)
        assertFalse(gw.canDispatchCommand(regularOwner, navigated, isLiveActive = true))
        assertNull(gw.validateSeekTargetMs(regularOwner, navigated, isLiveActive = true, requestedPosMs = 12_000L))

        // Private snapshot clears gateway
        val privSnap = vodSnap.copy(owner = privateOwner)
        assertNull(gw.publishOrClear(privSnap, backgroundEnabled = true, isPipActive = false))
        assertNull(gw.publishedSnapshot)

        // Teardown clears snapshot & arbiter
        gw.publishOrClear(vodSnap, backgroundEnabled = true, isPipActive = false)
        gw.clearOnTeardown()
        assertNull(gw.publishedSnapshot)
        assertNull(gw.arbiter.effectiveOwner())
    }
}
