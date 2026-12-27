// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

sealed interface DownloadOutcome {
    data class Completed(val file: File) : DownloadOutcome
    data object Cancelled : DownloadOutcome
    data class Failed(val message: String) : DownloadOutcome
}

class UpdateDownloader(
    private val cacheDir: File,
    private val userAgent: String,
    private val debugMockBaseUrlProvider: () -> String? = { null },
) {
    private val updatesDir: File
        get() = File(cacheDir, "updates").apply { mkdirs() }

    fun targetFileFor(release: UpdateRelease): File {
        val safeVersion = release.versionName.replace(Regex("""[^0-9A-Za-z._-]"""), "_")
        return File(updatesDir, "etched-$safeVersion.apk")
    }

    fun cleanupStaleFiles(keepVersionName: String? = null) {
        val dir = File(cacheDir, "updates")
        if (!dir.isDirectory) return
        val keepName = keepVersionName?.let {
            "etched-${it.replace(Regex("""[^0-9A-Za-z._-]"""), "_")}.apk"
        }
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepName) {
                file.delete()
            }
        }
    }

    fun download(
        release: UpdateRelease,
        cancelFlag: AtomicBoolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadOutcome {
        if (!UpdateUrlPolicy.isValidApkSize(release.apkSizeBytes)) {
            return DownloadOutcome.Failed("Invalid update size.")
        }
        val mockBase = debugMockBaseUrlProvider()?.takeIf { it.isNotBlank() }
        if (!UpdateUrlPolicy.isAllowedDownloadUrl(release.apkUrl, mockBase)) {
            return DownloadOutcome.Failed("Untrusted update download URL.")
        }

        val target = targetFileFor(release)
        val existingBytes = if (target.isFile) target.length() else 0L
        if (existingBytes == release.apkSizeBytes) {
            onProgress(existingBytes, release.apkSizeBytes)
            return DownloadOutcome.Completed(target)
        }
        if (existingBytes > release.apkSizeBytes) {
            target.delete()
        }

        val resumeFrom = if (target.isFile && target.length() in 1L until release.apkSizeBytes) target.length() else 0L
        val neededBytes = (release.apkSizeBytes - resumeFrom).coerceAtLeast(0L) + UpdaterConfig.MIN_FREE_SPACE_BUFFER_BYTES
        if (updatesDir.usableSpace < neededBytes) {
            return DownloadOutcome.Failed("Not enough free storage space to download this update.")
        }

        return executeWithRedirects(
            initialUrl = release.apkUrl,
            mockBase = mockBase,
            target = target,
            resumeFrom = resumeFrom,
            expectedTotal = release.apkSizeBytes,
            cancelFlag = cancelFlag,
            onProgress = onProgress,
        )
    }

    private fun executeWithRedirects(
        initialUrl: String,
        mockBase: String?,
        target: File,
        resumeFrom: Long,
        expectedTotal: Long,
        cancelFlag: AtomicBoolean,
        onProgress: (Long, Long) -> Unit,
    ): DownloadOutcome {
        var currentUrl = initialUrl
        var redirects = 0
        while (true) {
            if (cancelFlag.get()) {
                target.delete()
                return DownloadOutcome.Cancelled
            }
            val allowed = if (redirects == 0) {
                UpdateUrlPolicy.isAllowedDownloadUrl(currentUrl, mockBase)
            } else {
                UpdateUrlPolicy.isAllowedRedirectTarget(currentUrl, mockBase)
            }
            if (!allowed) {
                target.delete()
                return DownloadOutcome.Failed("Blocked redirect to untrusted host.")
            }

            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = UpdaterConfig.CONNECT_TIMEOUT_MS
                readTimeout = UpdaterConfig.READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                if (resumeFrom > 0L) {
                    setRequestProperty("Range", "bytes=$resumeFrom-")
                }
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    if (redirects >= UpdaterConfig.MAX_REDIRECTS) {
                        target.delete()
                        return DownloadOutcome.Failed("Too many redirects.")
                    }
                    val loc = conn.getHeaderField("Location")?.trim() ?: run {
                        target.delete()
                        return DownloadOutcome.Failed("Redirect missing Location header.")
                    }
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    return DownloadOutcome.Failed("Download failed (HTTP $code).")
                }

                val append = code == HttpURLConnection.HTTP_PARTIAL && resumeFrom > 0L
                if (!append && target.exists()) {
                    target.delete()
                }
                var downloaded = if (append) resumeFrom else 0L
                onProgress(downloaded, expectedTotal)

                conn.inputStream.use { input ->
                    FileOutputStream(target, append).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            if (cancelFlag.get()) {
                                target.delete()
                                return DownloadOutcome.Cancelled
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > expectedTotal || downloaded > UpdaterConfig.MAX_APK_BYTES) {
                                target.delete()
                                return DownloadOutcome.Failed("Downloaded file exceeded expected size.")
                            }
                            output.write(buf, 0, read)
                            onProgress(downloaded, expectedTotal)
                        }
                        output.flush()
                        runCatching { output.fd.sync() }
                    }
                }
                if (downloaded != expectedTotal) {
                    return DownloadOutcome.Failed("Download incomplete ($downloaded / $expectedTotal bytes).")
                }
                return DownloadOutcome.Completed(target)
            } catch (t: Throwable) {
                if (cancelFlag.get()) {
                    target.delete()
                    return DownloadOutcome.Cancelled
                }
                return DownloadOutcome.Failed(t.message ?: "Download error")
            } finally {
                conn.disconnect()
            }
        }
    }
}
