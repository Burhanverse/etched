// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipFile

enum class LocalExtensionErrorCode {
    NOT_ENABLED,
    INVALID_EXTENSION,
    TOO_LARGE,
    CORRUPT_ARCHIVE,
    UNSAFE_PATH,
    MISSING_MANIFEST,
    INVALID_MANIFEST,
    INCOMPATIBLE_MANIFEST,
    MISSING_ID,
    IO_ERROR,
}

sealed interface LocalExtensionValidationResult {
    data class Valid(
        val stagedFile: File,
        val declaredId: String?,
        val name: String,
        val version: String,
        val hasSignatureFiles: Boolean,
    ) : LocalExtensionValidationResult

    data class Invalid(
        val code: LocalExtensionErrorCode,
        val message: String,
    ) : LocalExtensionValidationResult
}

/**
 * Copies a user-picked `.xpi` or `.zip` stream into app-private staging storage and validates
 * archive structure, size caps, entry paths, and `manifest.json` before passing to GeckoView.
 */
object LocalExtensionPackageValidator {
    const val MAX_COMPRESSED_BYTES: Long = 50L * 1024L * 1024L
    const val MAX_UNCOMPRESSED_BYTES: Long = 100L * 1024L * 1024L
    const val MAX_ENTRIES: Int = 5_000
    const val MAX_MANIFEST_BYTES: Int = 2 * 1024 * 1024

    fun isAllowedFileName(displayName: String?): Boolean {
        val clean = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val lower = clean.lowercase()
        return lower.endsWith(".xpi") || lower.endsWith(".zip")
    }

    fun isSafeZipEntryPath(rawPath: String): Boolean {
        if (rawPath.isEmpty()) return false
        if (rawPath.indexOf('\u0000') >= 0) return false
        if (rawPath.contains('\\')) return false
        if (rawPath.startsWith('/')) return false
        if (rawPath.length >= 2 && rawPath[0].isLetter() && rawPath[1] == ':') return false
        val segments = rawPath.split('/')
        for (i in segments.indices) {
            val seg = segments[i]
            if (seg == "." || seg == "..") return false
            if (seg.isEmpty() && i < segments.lastIndex) return false
        }
        return true
    }

    fun cleanupStagingDir(stagingDir: File) {
        if (!stagingDir.exists()) return
        stagingDir.listFiles()?.forEach { deleteQuietly(it) }
    }

    fun deleteQuietly(file: File?) {
        if (file == null) return
        runCatching {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }
    }

    fun stageAndValidate(
        input: InputStream,
        stagingDir: File,
        displayName: String? = null,
        maxCompressedBytes: Long = MAX_COMPRESSED_BYTES,
        maxUncompressedBytes: Long = MAX_UNCOMPRESSED_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ): LocalExtensionValidationResult {
        if (!isAllowedFileName(displayName)) {
            return LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.INVALID_EXTENSION,
                "Select an .xpi or .zip extension file.",
            )
        }
        if (!stagingDir.exists() && !stagingDir.mkdirs()) {
            return LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.IO_ERROR,
                "Could not prepare temporary extension directory.",
            )
        }
        val stagedFile = File(stagingDir, "local-${UUID.randomUUID()}.xpi")
        try {
            val copiedBytes = copyBounded(input, stagedFile, maxCompressedBytes)
            if (copiedBytes < 0L) {
                deleteQuietly(stagedFile)
                return LocalExtensionValidationResult.Invalid(
                    LocalExtensionErrorCode.TOO_LARGE,
                    "Extension file exceeds the ${maxCompressedBytes / (1024L * 1024L)} MB size limit.",
                )
            }
            val result = validateArchiveFile(
                stagedFile = stagedFile,
                maxUncompressedBytes = maxUncompressedBytes,
                maxEntries = maxEntries,
            )
            if (result is LocalExtensionValidationResult.Invalid) {
                deleteQuietly(stagedFile)
            }
            return result
        } catch (_: IOException) {
            deleteQuietly(stagedFile)
            return LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.IO_ERROR,
                "Could not read the selected extension file.",
            )
        } catch (_: Throwable) {
            deleteQuietly(stagedFile)
            return LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.CORRUPT_ARCHIVE,
                "Extension file is corrupted or unreadable.",
            )
        }
    }

    private fun copyBounded(
        input: InputStream,
        target: File,
        maxBytes: Long,
    ): Long {
        var total = 0L
        val buf = ByteArray(8192)
        FileOutputStream(target).use { out ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) {
                    return -1L
                }
                out.write(buf, 0, n)
            }
            out.fd.sync()
        }
        return total
    }

    private fun validateArchiveFile(
        stagedFile: File,
        maxUncompressedBytes: Long,
        maxEntries: Int,
    ): LocalExtensionValidationResult {
        if (!hasZipMagic(stagedFile)) {
            return LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.CORRUPT_ARCHIVE,
                "Not a valid .xpi or .zip archive.",
            )
        }
        return try {
            ZipFile(stagedFile).use { zip ->
                val seenPaths = HashSet<String>()
                var entryCount = 0
                var totalUncompressed = 0L
                var manifestBytes: ByteArray? = null
                var hasMozillaRsa = false
                var hasMozillaSf = false

                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    entryCount++
                    if (entryCount > maxEntries) {
                        return LocalExtensionValidationResult.Invalid(
                            LocalExtensionErrorCode.TOO_LARGE,
                            "Extension archive contains too many files.",
                        )
                    }
                    if (!isSafeZipEntryPath(entry.name)) {
                        return LocalExtensionValidationResult.Invalid(
                            LocalExtensionErrorCode.UNSAFE_PATH,
                            "Extension archive contains an unsafe file path.",
                        )
                    }
                    val normalized = entry.name.trimEnd('/')
                    if (normalized.isNotEmpty() && !seenPaths.add(normalized)) {
                        return LocalExtensionValidationResult.Invalid(
                            LocalExtensionErrorCode.CORRUPT_ARCHIVE,
                            "Extension archive contains duplicate entry paths.",
                        )
                    }
                    if (!entry.isDirectory) {
                        val declaredSize = entry.size
                        if (declaredSize > maxUncompressedBytes) {
                            return LocalExtensionValidationResult.Invalid(
                                LocalExtensionErrorCode.TOO_LARGE,
                                "Extension archive expands past the size limit.",
                            )
                        }
                        if (entry.name == "manifest.json") {
                            manifestBytes = readBoundedEntry(zip.getInputStream(entry), MAX_MANIFEST_BYTES)
                                ?: return LocalExtensionValidationResult.Invalid(
                                    LocalExtensionErrorCode.TOO_LARGE,
                                    "manifest.json is too large.",
                                )
                            totalUncompressed += manifestBytes.size
                        } else {
                            val actualLen = countEntryBytesBounded(
                                zip.getInputStream(entry),
                                maxUncompressedBytes - totalUncompressed,
                            )
                            if (actualLen < 0L) {
                                return LocalExtensionValidationResult.Invalid(
                                    LocalExtensionErrorCode.TOO_LARGE,
                                    "Extension archive expands past the size limit.",
                                )
                            }
                            totalUncompressed += actualLen
                        }
                        if (totalUncompressed > maxUncompressedBytes) {
                            return LocalExtensionValidationResult.Invalid(
                                LocalExtensionErrorCode.TOO_LARGE,
                                "Extension archive expands past the size limit.",
                            )
                        }
                        when (entry.name) {
                            "META-INF/mozilla.rsa" -> hasMozillaRsa = true
                            "META-INF/mozilla.sf" -> hasMozillaSf = true
                        }
                    }
                }

                val rawManifest = manifestBytes
                    ?: return LocalExtensionValidationResult.Invalid(
                        LocalExtensionErrorCode.MISSING_MANIFEST,
                        "Extension archive is missing manifest.json.",
                    )
                val manifest = try {
                    JSONObject(rawManifest.toString(Charsets.UTF_8))
                } catch (_: JSONException) {
                    return LocalExtensionValidationResult.Invalid(
                        LocalExtensionErrorCode.INVALID_MANIFEST,
                        "Extension manifest.json is invalid JSON.",
                    )
                }
                val manifestVersion = manifest.optInt("manifest_version", -1)
                if (manifestVersion != 2 && manifestVersion != 3) {
                    return LocalExtensionValidationResult.Invalid(
                        LocalExtensionErrorCode.INCOMPATIBLE_MANIFEST,
                        "Unsupported manifest version (requires Manifest V2 or V3).",
                    )
                }
                val name = manifest.optString("name", "").trim()
                val version = manifest.optString("version", "").trim()
                if (name.isEmpty() || version.isEmpty()) {
                    return LocalExtensionValidationResult.Invalid(
                        LocalExtensionErrorCode.INVALID_MANIFEST,
                        "Extension manifest.json must include name and version.",
                    )
                }
                val declaredId = extractGeckoId(manifest)
                val hasSignatureFiles = hasMozillaRsa && hasMozillaSf
                if (!hasSignatureFiles && declaredId.isNullOrBlank()) {
                    return LocalExtensionValidationResult.Invalid(
                        LocalExtensionErrorCode.MISSING_ID,
                        "Unsigned add-on is missing an add-on ID in manifest.json (browser_specific_settings.gecko.id).",
                    )
                }
                LocalExtensionValidationResult.Valid(
                    stagedFile = stagedFile,
                    declaredId = declaredId,
                    name = name,
                    version = version,
                    hasSignatureFiles = hasSignatureFiles,
                )
            }
        } catch (_: ZipException) {
            LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.CORRUPT_ARCHIVE,
                "Extension archive is corrupted.",
            )
        } catch (_: IOException) {
            LocalExtensionValidationResult.Invalid(
                LocalExtensionErrorCode.IO_ERROR,
                "Could not read extension archive.",
            )
        }
    }

    private fun hasZipMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    (
                        (header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                            (header[2] == 0x05.toByte() && header[3] == 0x06.toByte())
                        )
            }
        }.getOrDefault(false)
    }

    private fun readBoundedEntry(input: InputStream, maxBytes: Int): ByteArray? {
        input.use { stream ->
            val buf = ByteArray(4096)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun countEntryBytesBounded(input: InputStream, maxBytes: Long): Long {
        input.use { stream ->
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return -1L
            }
            return total
        }
    }

    private fun extractGeckoId(manifest: JSONObject): String? {
        val bss = manifest.optJSONObject("browser_specific_settings")
            ?.optJSONObject("gecko")
            ?.optString("id", "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (bss != null) return bss
        return manifest.optJSONObject("applications")
            ?.optJSONObject("gecko")
            ?.optString("id", "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}
