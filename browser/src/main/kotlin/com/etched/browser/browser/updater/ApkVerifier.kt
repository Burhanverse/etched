// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

data class ApkPackageMetadata(
    val packageName: String,
    val versionCode: Long,
    val minSdkVersion: Int,
    val signingCertSha256Digests: Set<String>,
)

interface ApkInspector {
    fun inspectArchive(apkFile: File): ApkPackageMetadata?
    fun installedAppMetadata(): ApkPackageMetadata?
}

class AndroidApkInspector(private val context: Context) : ApkInspector {
    @Suppress("DEPRECATION")
    override fun inspectArchive(apkFile: File): ApkPackageMetadata? {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return null
        val appInfo = info.applicationInfo ?: return null
        val certs = extractSigningCertSha256(info.signingInfo)
        if (certs.isEmpty()) return null
        return ApkPackageMetadata(
            packageName = info.packageName,
            versionCode = info.longVersionCode,
            minSdkVersion = appInfo.minSdkVersion,
            signingCertSha256Digests = certs,
        )
    }

    @Suppress("DEPRECATION")
    override fun installedAppMetadata(): ApkPackageMetadata? {
        val pm = context.packageManager
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val appInfo = info.applicationInfo ?: return null
        val certs = extractSigningCertSha256(info.signingInfo)
        if (certs.isEmpty()) return null
        return ApkPackageMetadata(
            packageName = info.packageName,
            versionCode = info.longVersionCode,
            minSdkVersion = appInfo.minSdkVersion,
            signingCertSha256Digests = certs,
        )
    }

    private fun extractSigningCertSha256(signingInfo: android.content.pm.SigningInfo?): Set<String> {
        if (signingInfo == null) return emptySet()
        return extractSigningCertSha256(
            hasMultipleSigners = signingInfo.hasMultipleSigners(),
            apkContentsSigners = signingInfo.apkContentsSigners?.map { it.toByteArray() },
            signingCertificateHistory = signingInfo.signingCertificateHistory?.map { it.toByteArray() },
        )
    }

    internal companion object {
        fun extractSigningCertSha256(
            hasMultipleSigners: Boolean,
            apkContentsSigners: List<ByteArray>?,
            signingCertificateHistory: List<ByteArray>?,
        ): Set<String> {
            val signers = if (hasMultipleSigners) {
                apkContentsSigners
            } else {
                signingCertificateHistory?.takeIf { it.isNotEmpty() } ?: apkContentsSigners
            } ?: return emptySet()
            val md = MessageDigest.getInstance("SHA-256")
            return signers.map { sig ->
                md.digest(sig).joinToString("") { "%02x".format(it) }
            }.toSet()
        }
    }
}

sealed interface ApkVerifyResult {
    data object Valid : ApkVerifyResult
    data class Invalid(val reason: String) : ApkVerifyResult
}

class ApkVerifier(
    private val inspector: ApkInspector,
    private val deviceSdkInt: Int = Build.VERSION.SDK_INT,
) {
    fun verify(
        apkFile: File,
        expectedSha256Hex: String?,
        expectedSizeBytes: Long,
    ): ApkVerifyResult {
        if (!apkFile.isFile) {
            return ApkVerifyResult.Invalid("Update file is missing.")
        }
        if (expectedSizeBytes > 0L && apkFile.length() != expectedSizeBytes) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("Downloaded file size does not match release metadata.")
        }
        if (!expectedSha256Hex.isNullOrBlank()) {
            val actualSha = computeFileSha256(apkFile)
            if (!actualSha.equals(expectedSha256Hex.trim(), ignoreCase = true)) {
                apkFile.delete()
                return ApkVerifyResult.Invalid("Checksum verification failed. The download may be corrupted.")
            }
        }

        val archiveMeta = inspector.inspectArchive(apkFile)
        val installedMeta = inspector.installedAppMetadata()
        if (archiveMeta == null || installedMeta == null) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("Could not read APK package metadata or signature.")
        }
        if (archiveMeta.packageName != installedMeta.packageName) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("Package name mismatch (${archiveMeta.packageName}).")
        }
        if (archiveMeta.signingCertSha256Digests.isEmpty() ||
            archiveMeta.signingCertSha256Digests != installedMeta.signingCertSha256Digests
        ) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("Signing certificate mismatch. Refusing to install.")
        }
        if (archiveMeta.versionCode <= installedMeta.versionCode) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("Update version (${archiveMeta.versionCode}) is not newer than installed (${installedMeta.versionCode}).")
        }
        if (archiveMeta.minSdkVersion > deviceSdkInt) {
            apkFile.delete()
            return ApkVerifyResult.Invalid("This update requires Android API ${archiveMeta.minSdkVersion} or newer.")
        }
        return ApkVerifyResult.Valid
    }

    companion object {
        fun computeFileSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
