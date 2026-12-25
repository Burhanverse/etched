// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.DownloadWaitReason
import com.etched.browser.engineapi.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPureLogicTest {

    private fun item(
        id: String = "d1",
        url: String = "https://example.org/file.bin",
        total: Long = 1000L,
        done: Long = 0L,
        status: DownloadStatus = DownloadStatus.QUEUED,
        etag: String? = "\"v1\"",
        lastModified: String? = null,
        isPrivate: Boolean = false,
        generation: Long = 0L,
    ) = DownloadItem(
        id = id, url = url, filename = "file.bin", totalBytes = total, bytesDownloaded = done,
        status = status, etag = etag, lastModified = lastModified, isPrivate = isPrivate,
        generation = generation,
    )

    // ---- PartMap / ranges ----
    @Test fun partMapRoundTripWithOffsets() {
        val parts = PartMap.equal(1000L, 4)
        parts[1].done.addAndGet(50L)
        val encoded = PartMap.encode(parts)
        val decoded = PartMap.decode(encoded, 1000L)!!
        assertEquals(4, decoded.size)
        assertEquals(50L, decoded[1].done.get())
        assertEquals(0L, decoded.first().start)
        assertEquals(999L, decoded.last().end)
    }

    @Test fun partMapRejectsGapsAndBadTotals() {
        assertNull(PartMap.decode("0-99:10;200-299:0", 300L))
        assertNull(PartMap.decode("0-99:10", 300L))
        assertNull(PartMap.decode("", 300L))
        assertNull(PartMap.decode("0-99:10", 0L))
    }

    @Test fun partMapEqualHonorsCompletedMaskAndOffsets() {
        val parts = PartMap.equal(400L, 4, completedMask = 0b0101L, offsets = "1:10,3:20")
        assertEquals(100L, parts[0].done.get())
        assertEquals(10L, parts[1].done.get())
        assertEquals(100L, parts[2].done.get())
        assertEquals(20L, parts[3].done.get())
    }

    @Test fun splitInHalfRespectsMinimum() {
        val victim = PartRange(0L, 999L)
        val split = PartMap.splitInHalf(victim, 100L)
        assertNotNull(split)
        assertEquals(499L, victim.end)
        assertEquals(500L, split!!.start)
        assertEquals(999L, split.end)
        val tiny = PartRange(0L, 99L)
        assertNull(PartMap.splitInHalf(tiny, 100L))
    }

    @Test fun contentRangeParsing() {
        val cr = ContentRangeInfo.parse("bytes 500-999/2500")!!
        assertEquals(500L, cr.start); assertEquals(999L, cr.end); assertEquals(2500L, cr.total)
        assertNull(ContentRangeInfo.parse("bytes 999-500/2500"))
        assertNull(ContentRangeInfo.parse("bytes */2500"))
        assertEquals(2500L, ContentRangeInfo.parseUnsatisfiedTotal("bytes */2500"))
        assertEquals(120L, parseRetryAfterSeconds("120"))
        assertEquals(0L, parseRetryAfterSeconds("0"))
        assertNull(parseRetryAfterSeconds("garbage"))
        assertNull(parseRetryAfterSeconds(null))
    }

    // ---- Retry policy ----
    @Test fun retryClassifiesHttp() {
        assertEquals(FailureKind.TRANSIENT, DownloadRetryPolicy.classifyHttp(503))
        assertEquals(FailureKind.TRANSIENT, DownloadRetryPolicy.classifyHttp(429))
        assertEquals(FailureKind.NEEDS_USER_ACTION, DownloadRetryPolicy.classifyHttp(401))
        assertEquals(FailureKind.SERVER_REJECTED, DownloadRetryPolicy.classifyHttp(404))
        assertEquals(FailureKind.DISK_FULL, DownloadRetryPolicy.kindOfMessage("No space left on device"))
    }

    @Test fun retryDecisions() {
        val transient = DownloadFailure(FailureKind.TRANSIENT, 503)
        val settings = RetrySettings(maxAttempts = 3, intervalSeconds = 2)
        assertTrue(DownloadRetryPolicy.decide(transient, 1, settings, jitterFraction = { 0.0 }) is RetryDecision.RetryAfter)
        assertTrue(DownloadRetryPolicy.decide(transient, 3, settings) is RetryDecision.GiveUp)
        assertTrue(DownloadRetryPolicy.decide(transient, 1, settings, networkAvailable = false) is RetryDecision.WaitForNetwork)
        val rejected = DownloadFailure(FailureKind.SERVER_REJECTED, 404)
        assertTrue(DownloadRetryPolicy.decide(rejected, 1, settings) is RetryDecision.GiveUp)
        val needsUser = DownloadFailure(FailureKind.NEEDS_USER_ACTION, 401)
        assertTrue(DownloadRetryPolicy.decide(needsUser, 1, settings.copy(retryUnrecoverable = true)) is RetryDecision.GiveUp)
        val rateLimited = DownloadRetryPolicy.decide(DownloadFailure(FailureKind.TRANSIENT, 429), 1, settings, retryAfterSeconds = 42L)
        assertEquals(42L, (rateLimited as RetryDecision.RetryAfter).delaySeconds)
    }

    // ---- Filename resolver ----
    @Test fun filenameResolution() {
        assertEquals("report.pdf", DownloadFilenameResolver.resolve("https://x.org/a/report.pdf", null, "application/pdf"))
        assertEquals("data file.zip", DownloadFilenameResolver.resolve("https://x.org/dl", "attachment; filename=\"data file.zip\"", "application/zip"))
        assertEquals(
            "diagram image.png",
            DownloadFilenameResolver.extractContentDispositionFilename(
                "attachment; filename=\"fallback.png\"; filename*=UTF-8''diagram%20image.png",
            ),
        )
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        assertEquals("download.png", DownloadFilenameResolver.resolve("https://x.org/dl", null, null, pngHeader))
        assertEquals(
            "download.png",
            DownloadFilenameResolver.resolve("https://x.org/dl", null, "text/plain", pngHeader),
        )
        assertEquals("evil_name.txt", DownloadFilenameResolver.sanitize("../../evil:name.txt"))
        assertEquals("file.bin", DownloadFilenameResolver.resolve("https://x.org/file.bin?x=1", null, null))
        assertEquals("download.mp4", DownloadFilenameResolver.resolve("https://x.org/download", null, "video/mp4"))
        assertEquals("a (1).txt", DownloadFilenameResolver.deduplicate("a.txt", setOf("a.txt")))
        assertEquals("a.txt", DownloadFilenameResolver.deduplicate("a.txt", setOf("b.txt")))
        assertEquals("report_gpj.exe", DownloadFilenameResolver.sanitize("report_\u202Egpj.exe"))
        assertEquals("_CON.txt", DownloadFilenameResolver.sanitize("CON.txt"))
        assertEquals("_nul", DownloadFilenameResolver.sanitize("nul"))
        assertTrue(DownloadFilenameResolver.isApkDownload("app.APK", null))
        assertTrue(DownloadFilenameResolver.isApkDownload("file.bin", "application/vnd.android.package-archive"))
        assertFalse(DownloadFilenameResolver.isApkDownload("notes.txt", "text/plain"))
    }

    // ---- Metering / ETA ----
    @Test fun speedLimiterBatchAndEffectiveLimit() {
        val limiter = SpeedLimiter(1000L)
        assertEquals(1000, TransferMeter("d", limiter, null).effectiveLimit().toInt())
        assertTrue(limiter.batchBytes(64 * 1024) <= 64 * 1024)
        val unlimited = SpeedLimiter(0L)
        assertEquals(64 * 1024, unlimited.batchBytes(64 * 1024))
    }

    @Test fun speedSamplerAndHistory() {
        var now = 0L
        val sampler = SpeedSampler(windowMs = 1000L, clockMs = { now })
        sampler.sample(10_000L, now = 0L)
        now = 2000L
        assertEquals(5000L, sampler.sample(10_000L, now = 2000L))
        val history = DownloadSpeedHistory(3)
        history.push(10); history.push(20); history.push(30); history.push(40)
        assertEquals(listOf(20L, 30L, 40L), history.snapshot())
    }

    @Test fun etaWarmsUpThenEstimates() {
        var now = 0L
        val eta = DownloadEta(clockMs = { now })
        val downloading = item(status = DownloadStatus.DOWNLOADING, total = 10_000L, done = 0L)
        eta.observe(downloading)
        assertNull(eta.secondsLeft(downloading))
        now = 6000L
        val later = downloading.copy(bytesDownloaded = 5000L)
        eta.observe(later)
        val left = eta.secondsLeft(later)
        assertNotNull(left)
        assertTrue(left!! in 0..30)
    }

    // ---- Lifecycle / generations ----
    @Test fun lifecycleTransitionsAndStaleGeneration() {
        val q = item(generation = 7L)
        val connecting = DownloadLifecycle.transition(q, DownloadStatus.CONNECTING, expectedGeneration = 7L)
        assertNotNull(connecting)
        assertEquals(8L, connecting!!.generation)
        assertNull(DownloadLifecycle.transition(q, DownloadStatus.CONNECTING, expectedGeneration = 6L))
        assertNull(DownloadLifecycle.transition(item(status = DownloadStatus.COMPLETE), DownloadStatus.DOWNLOADING, 0L))
        val paused = DownloadLifecycle.pause(item(status = DownloadStatus.DOWNLOADING), DownloadWaitReason.USER)
        assertEquals(DownloadWaitReason.USER, paused!!.waitReason)
        assertFalse(DownloadLifecycle.waitIsOver(paused, networkAvailable = true, isMetered = false))
        val offlinePaused = paused.copy(waitReason = DownloadWaitReason.OFFLINE)
        assertTrue(DownloadLifecycle.waitIsOver(offlinePaused, networkAvailable = true, isMetered = true))
    }

    @Test fun userResumeClearsUnmeteredOnlyWait() {
        // DL-01: a PAUSED/UNMETERED_ONLY item resumed manually by the user must proceed
        // on a metered network instead of being parked again by runTransfer's check.
        val parked = item(
            status = DownloadStatus.PAUSED,
        ).copy(waitReason = DownloadWaitReason.UNMETERED_ONLY, unmeteredOnly = true)
        val resumed = DownloadLifecycle.userResume(parked)
        assertFalse(resumed.unmeteredOnly)
        assertEquals(DownloadWaitReason.NONE, resumed.waitReason)
        assertEquals(DownloadStatus.QUEUED, resumed.status)
        // System-resume path must not clear the user's unmetered preference:
        assertTrue(parked.unmeteredOnly)
    }

    @Test fun recoverParkedAtInitOnlyForSystemWaitsAtZeroBytes() {
        // The pre-fix broken state: PAUSED at 0 B by UNMETERED_ONLY (default-on
        // unmetered wait on metered-hint Wi-Fi) must auto-recover on next start.
        val parked = item(status = DownloadStatus.PAUSED, done = 0L)
            .copy(waitReason = DownloadWaitReason.UNMETERED_ONLY, unmeteredOnly = true)
        val recovered = DownloadLifecycle.recoverParkedAtInit(parked)
        assertNotNull(recovered)
        assertEquals(DownloadStatus.QUEUED, recovered!!.status)
        assertFalse(recovered.unmeteredOnly)
        assertEquals(DownloadWaitReason.NONE, recovered.waitReason)
        // User pauses and in-progress pauses are never auto-recovered.
        val userPaused = parked.copy(waitReason = DownloadWaitReason.USER)
        assertNull(DownloadLifecycle.recoverParkedAtInit(userPaused))
        val progressed = parked.copy(bytesDownloaded = 500L)
        assertNull(DownloadLifecycle.recoverParkedAtInit(progressed))
        val running = item(status = DownloadStatus.DOWNLOADING, done = 0L)
        assertNull(DownloadLifecycle.recoverParkedAtInit(running))
    }

    @Test fun probeFallbackOnlyForFreshDownloads() {
        assertTrue(DownloadLifecycle.shouldFallBackToSingle(true, 0L, false))
        assertFalse(DownloadLifecycle.shouldFallBackToSingle(true, 10L, false))
        assertFalse(DownloadLifecycle.shouldFallBackToSingle(true, 0L, true))
        assertFalse(DownloadLifecycle.shouldFallBackToSingle(false, 0L, false))
    }

    @Test fun watchdogStallDetection() {
        assertTrue(DownloadLifecycle.isStalled(DownloadStatus.CONNECTING, 0L, 21_000L))
        assertTrue(DownloadLifecycle.isStalled(DownloadStatus.QUEUED, 0L, 60_000L))
        assertFalse(DownloadLifecycle.isStalled(DownloadStatus.CONNECTING, 0L, 5_000L))
        assertFalse(DownloadLifecycle.isStalled(DownloadStatus.DOWNLOADING, 0L, 60_000L))
        assertFalse(DownloadLifecycle.isStalled(DownloadStatus.CONNECTING, 100L, 60_000L))
    }

    @Test fun generationsRejectStale() {
        val gens = DownloadGenerations()
        val g1 = gens.next("x"); val g2 = gens.next("x")
        assertFalse(gens.isCurrent("x", g1))
        assertTrue(gens.isCurrent("x", g2))
        assertFalse(gens.isCurrent("x", 0L))
    }

    // ---- Resume / privacy ----
    @Test fun resumeEligibility() {
        val strong = item(done = 500L, etag = "\"abc\"")
        assertTrue(ResumeEligibility.canResume(strong, sameProcess = false))
        val weak = item(done = 500L, etag = "W/\"abc\"")
        assertFalse(ResumeEligibility.canResume(weak, sameProcess = false))
        val weakButLastMod = weak.copy(lastModified = "Wed, 01 Jan 2025 00:00:00 GMT")
        assertTrue(ResumeEligibility.canResume(weakButLastMod, sameProcess = false))
        val unknownLen = item(done = 500L, total = -1L)
        assertFalse(ResumeEligibility.canResume(unknownLen, sameProcess = false))
        val blob = item(done = 500L, url = "blob:https://x.org/123")
        assertFalse(ResumeEligibility.canResume(blob, sameProcess = true))
        val priv = item(done = 500L, isPrivate = true)
        assertFalse(ResumeEligibility.canResume(priv, sameProcess = false))
        assertTrue(ResumeEligibility.canResume(priv, sameProcess = true))
        assertTrue(ResumeEligibility.canRetryFreshAfterInterrupt(priv))
    }

    @Test fun privacyPersistenceRules() {
        assertTrue(DownloadPrivacyPolicy.shouldPersist(item()))
        assertFalse(DownloadPrivacyPolicy.shouldPersist(item(isPrivate = true)))
        assertFalse(DownloadPrivacyPolicy.shouldPersist(item(url = "blob:https://x.org/1")))
        assertFalse(DownloadPrivacyPolicy.shouldPersist(item(url = "data:text/plain,hi")))
        val filtered = DownloadPrivacyPolicy.persistableHeaders(
            mapOf("Cookie" to "a=b", "Authorization" to "Bearer x", "Referer" to "https://x.org")
        )
        assertEquals(mapOf("Referer" to "https://x.org"), filtered)
        assertEquals("Downloading file", DownloadPrivacyPolicy.notificationTitle(item(isPrivate = true)))
        assertNull(DownloadPrivacyPolicy.notificationText(item(isPrivate = true)))
        assertEquals("file.bin", DownloadPrivacyPolicy.notificationTitle(item()))
    }

    // ---- Auto tuner / limiter / stall ----
    @Test fun hostLimiterCapsPerHost() {
        val limiter = HostConnectionLimiter(maxPerHost = 2)
        assertTrue(limiter.tryAcquire("a.org"))
        assertTrue(limiter.tryAcquire("a.org"))
        assertFalse(limiter.tryAcquire("a.org"))
        assertTrue(limiter.tryAcquire("b.org"))
        limiter.release("a.org")
        assertTrue(limiter.tryAcquire("a.org"))
        assertEquals(2, limiter.activeFor("a.org"))
    }

    @Test fun autoTunerChoosesPartsBySize() {
        assertEquals(1, DownloadAutoTuner.chooseParts(1024L, manualParts = 0))
        assertTrue(DownloadAutoTuner.chooseParts(32L * 1024 * 1024, manualParts = 0) >= 1)
        assertEquals(4, DownloadAutoTuner.chooseParts(4L * 1024 * 1024, manualParts = 8))
        val controller = AutoConcurrencyController(initial = 4, maxParts = 6)
        repeat(3) { controller.observeSpeed(1000L) }
        assertEquals(5, controller.currentParts)
        assertEquals(4, controller.onStallOrError())
    }

    @Test fun stallMonitorFlagsIdle() {
        val monitor = DownloadStallMonitor(stallTimeoutMs = 1000L)
        monitor.recordActivity("d1", nowMs = 0L)
        assertFalse(monitor.isStalled("d1", nowMs = 999L))
        assertTrue(monitor.isStalled("d1", nowMs = 1000L))
        assertEquals(setOf("d1"), monitor.stalledIds(nowMs = 2000L))
        monitor.forget("d1")
        assertFalse(monitor.isStalled("d1", nowMs = 5000L))
    }

    // ---- Notification queue ----
    @Test fun notificationQueueCoalescesProgressAndPrioritizesState() {
        val queue = DownloadNotificationQueue(minIntervalMs = 1000L)
        val d = item(status = DownloadStatus.DOWNLOADING, done = 100L)
        assertEquals(1, queue.offerItems(d, nowMs = 0L).size)
        assertEquals(0, queue.offerItems(d.copy(bytesDownloaded = 200L), nowMs = 100L).size)
        assertTrue(queue.hasPending("d1"))
        val due = queue.flushDue(nowMs = 2000L)
        assertEquals(1, due.size)
        assertEquals(200L, due[0].bytesDownloaded)
        val state = queue.offerItems(d.copy(status = DownloadStatus.COMPLETE), nowMs = 2001L)
        assertEquals(1, state.size)
        assertEquals(DownloadStatus.COMPLETE, state[0].status)
    }

    @Test fun activeDownloadPolicyMatchesNormalizedUrlAndSession() {
        val running = item(id = "a", status = DownloadStatus.DOWNLOADING)
        val items = listOf(running)
        // Same URL (scheme/host case + fragment differ) in same session -> active hit.
        assertEquals(
            "a",
            ActiveDownloadPolicy.findActive(items, "HTTPS://EXAMPLE.org/file.bin#frag", false)?.id,
        )
        // Different private session -> no hit.
        assertEquals(null, ActiveDownloadPolicy.findActive(items, "https://example.org/file.bin", true))
        // Different path -> no hit.
        assertEquals(null, ActiveDownloadPolicy.findActive(items, "https://example.org/other.bin", false))
        // Terminal statuses are not active.
        val done = item(id = "b", status = DownloadStatus.COMPLETE)
        assertEquals(null, ActiveDownloadPolicy.findActive(listOf(done), "https://example.org/file.bin", false))
        val paused = item(id = "c", status = DownloadStatus.PAUSED)
        assertEquals(null, ActiveDownloadPolicy.findActive(listOf(paused), "https://example.org/file.bin", false))
        val queued = item(id = "d", status = DownloadStatus.QUEUED)
        assertEquals("d", ActiveDownloadPolicy.findActive(listOf(queued), "https://example.org/file.bin", false)?.id)
    }

    @Test fun interceptTokenSuppressesSecondDeliveryWithinWindow() {
        var now = 100_000L
        val tokens = InterceptTokenSet(windowMs = 10_000L, clock = { now })
        assertTrue(tokens.tryConsume("k") { false })
        // Immediate redelivery suppressed (and does not extend the window).
        assertFalse(tokens.tryConsume("k") { false })
        now += 5_000L
        assertFalse(tokens.tryConsume("k") { false })
        // Completed item reopens the gate (duplicate-file prompt decides).
        assertTrue(tokens.tryConsume("k") { true })
        // After the window, a fresh delivery consumes again.
        now += 11_000L
        assertTrue(tokens.tryConsume("k") { false })
        // Different key unaffected.
        assertTrue(tokens.tryConsume("other") { false })
    }

    @Test fun notificationChannelsAndIdsAreStable() {
        assertEquals(
            AndroidDownloadNotifications.CHANNEL_DONE_ID,
            AndroidDownloadNotifications.channelFor(DownloadStatus.COMPLETE),
        )
        assertEquals(
            AndroidDownloadNotifications.CHANNEL_DONE_ID,
            AndroidDownloadNotifications.channelFor(DownloadStatus.FAILED),
        )
        assertEquals(
            AndroidDownloadNotifications.CHANNEL_ID,
            AndroidDownloadNotifications.channelFor(DownloadStatus.DOWNLOADING),
        )
        assertEquals(
            AndroidDownloadNotifications.CHANNEL_ID,
            AndroidDownloadNotifications.channelFor(DownloadStatus.PAUSED),
        )
        // One stable notification id per download id, never zero.
        val id = AndroidDownloadNotifications.notificationId("abc-123")
        assertEquals(id, AndroidDownloadNotifications.notificationId("abc-123"))
        assertTrue(id > 0)
        assertTrue(AndroidDownloadNotifications.notificationId("xyz") != id)
    }

    @Test fun notificationEtaFormats() {
        assertEquals("45 s left", AndroidDownloadNotifications.etaTextOf(45))
        assertEquals("1 min left", AndroidDownloadNotifications.etaTextOf(119))
        assertEquals("1 h 2 min left", AndroidDownloadNotifications.etaTextOf(3720))
    }

    @Test fun duplicatePolicyMatchesCaseInsensitive() {
        assertEquals("FILE.ZIP", DuplicatePolicy.findDuplicate("file.zip", listOf("FILE.ZIP", "other.txt")))
        assertNull(DuplicatePolicy.findDuplicate("missing.zip", listOf("other.txt")))
    }
}
