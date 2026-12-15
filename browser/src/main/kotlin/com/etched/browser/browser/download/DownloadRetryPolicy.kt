// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.FailureKind
import kotlin.random.Random

data class RetrySettings(
    val enabled: Boolean = true,
    val retryUnrecoverable: Boolean = false,
    val maxAttempts: Int = 5,
    val intervalSeconds: Long = 2L,
)

sealed interface RetryDecision {
    data object WaitForNetwork : RetryDecision
    data class RetryAfter(val delaySeconds: Long) : RetryDecision
    data class GiveUp(val failure: DownloadFailure) : RetryDecision
}

object DownloadRetryPolicy {
    private const val DEFAULT_CAP_MILLIS = 600_000L

    fun classifyHttp(code: Int): FailureKind = when (code) {
        408, 425, 429, in 500..599 -> FailureKind.TRANSIENT
        401, 403, 407 -> FailureKind.NEEDS_USER_ACTION
        in 400..499 -> FailureKind.SERVER_REJECTED
        else -> FailureKind.TRANSIENT
    }

    fun httpFailure(code: Int): DownloadFailure = DownloadFailure(
        kind = classifyHttp(code),
        httpStatus = code,
        message = "Server error $code",
    )

    fun kindOfMessage(message: String): FailureKind =
        if (
            message.contains("No space left on device", ignoreCase = true) ||
            message.contains("ENOSPC", ignoreCase = true)
        ) {
            FailureKind.DISK_FULL
        } else {
            FailureKind.TRANSIENT
        }

    fun backoffMillis(
        baseMillis: Long,
        attempt: Int,
        capMillis: Long = DEFAULT_CAP_MILLIS,
        jitterFraction: () -> Double = { Random.nextDouble() },
    ): Long {
        val base = baseMillis.coerceAtLeast(1L)
        val shift = (attempt - 1).coerceIn(0, 16)
        val capped = maxOf(base, minOf(capMillis, base shl shift))
        val jitter = ((capped / 5L) * jitterFraction().coerceIn(0.0, 1.0)).toLong()
        return capped + jitter
    }

    fun rateLimitWaitSeconds(retryAfterSeconds: Long?, attempt: Int): Long =
        (retryAfterSeconds ?: (5L shl attempt.coerceIn(0, 6))).coerceIn(1L, 300L)

    fun decide(
        failure: DownloadFailure,
        attempt: Int,
        settings: RetrySettings,
        retryable: Boolean = true,
        networkAvailable: Boolean = true,
        resumable: Boolean = true,
        retryAfterSeconds: Long? = null,
        jitterFraction: () -> Double = { Random.nextDouble() },
    ): RetryDecision {
        if (!retryable) return RetryDecision.GiveUp(failure)
        if (failure.kind == FailureKind.TRANSIENT && !networkAvailable) {
            return RetryDecision.WaitForNetwork
        }
        if (failure.kind == FailureKind.NEEDS_USER_ACTION || !settings.enabled) {
            return RetryDecision.GiveUp(failure)
        }
        val unrecoverable = failure.kind == FailureKind.SERVER_REJECTED ||
            failure.kind == FailureKind.DISK_FULL
        if (!settings.retryUnrecoverable && unrecoverable) {
            return RetryDecision.GiveUp(failure)
        }
        if (settings.maxAttempts != 0 && attempt >= settings.maxAttempts) {
            return RetryDecision.GiveUp(failure)
        }
        if (failure.httpStatus == 429 || retryAfterSeconds != null) {
            return RetryDecision.RetryAfter(rateLimitWaitSeconds(retryAfterSeconds, attempt))
        }
        val intervalMs = settings.intervalSeconds.coerceAtLeast(1L) * 1000L
        val delayMs = if (resumable) {
            backoffMillis(intervalMs, attempt + 1, DEFAULT_CAP_MILLIS, jitterFraction)
        } else {
            intervalMs
        }
        return RetryDecision.RetryAfter((delayMs / 1000L).coerceAtLeast(1L))
    }
}
