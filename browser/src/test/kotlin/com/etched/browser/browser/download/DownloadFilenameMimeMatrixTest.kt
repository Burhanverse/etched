// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import android.app.Application
import android.provider.MediaStore
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadFilenameMimeMatrixTest {

    private val pkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
    private val gzBytes = byteArrayOf(0x1F, 0x8B.toByte(), 0x08, 0x00)
    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    @Test
    fun resolveFinalFilenameAndMimeNeverRenamesKnownExtensions() {
        val cases = listOf(
            Triple("app.apk", "application/zip", pkBytes) to ("app.apk" to "application/vnd.android.package-archive"),
            Triple("bundle.apks", "application/zip", pkBytes) to ("bundle.apks" to "application/octet-stream"),
            Triple("split.apkm", "application/zip", pkBytes) to ("split.apkm" to "application/octet-stream"),
            Triple("pkg.xapk", "application/zip", pkBytes) to ("pkg.xapk" to "application/octet-stream"),
            Triple("lib.jar", "application/zip", pkBytes) to ("lib.jar" to "application/java-archive"),
            Triple("ext.xpi", "application/zip", pkBytes) to ("ext.xpi" to "application/x-xpinstall"),
            Triple("doc.docx", "application/zip", pkBytes) to ("doc.docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Triple("sheet.xlsx", "application/zip", pkBytes) to ("sheet.xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Triple("deck.pptx", "application/zip", pkBytes) to ("deck.pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Triple("book.epub", "application/zip", pkBytes) to ("book.epub" to "application/epub+zip"),
            Triple("comic.cbz", "application/zip", pkBytes) to ("comic.cbz" to "application/vnd.comicbook+zip"),
            Triple("archive.tgz", "application/gzip", gzBytes) to ("archive.tgz" to "application/octet-stream"),
            Triple("archive.tar.gz", "text/plain", gzBytes) to ("archive.tar.gz" to "application/gzip"),
            Triple("app.log", "text/plain", "line1\n".toByteArray()) to ("app.log" to "application/octet-stream"),
            Triple("app.conf", "text/plain", "a=b\n".toByteArray()) to ("app.conf" to "application/octet-stream"),
        )
        for ((input, expected) in cases) {
            val (name, declaredMime, bytes) = input
            assertEquals(
                "Mismatch for $name with $declaredMime",
                expected,
                DownloadFilenameResolver.resolveFinalFilenameAndMime(name, declaredMime, bytes),
            )
            assertEquals(
                "Mismatch for $name with missing MIME",
                expected,
                DownloadFilenameResolver.resolveFinalFilenameAndMime(name, null, bytes),
            )
            assertEquals(
                "Mismatch for $name with generic octet-stream",
                expected,
                DownloadFilenameResolver.resolveFinalFilenameAndMime(name, "application/octet-stream", bytes),
            )
        }
    }

    @Test
    fun sniffingOnlyFillsMissingOrUntrustedExtensions() {
        assertEquals(
            "download.png" to "image/png",
            DownloadFilenameResolver.resolveFinalFilenameAndMime("download", null, pngBytes),
        )
        assertEquals(
            "download.zip" to "application/zip",
            DownloadFilenameResolver.resolveFinalFilenameAndMime("download.bin", "application/octet-stream", pkBytes),
        )
        assertEquals(
            "download.apk" to "application/vnd.android.package-archive",
            DownloadFilenameResolver.resolveFinalFilenameAndMime(
                "download.php",
                "application/vnd.android.package-archive",
                pkBytes,
            ),
        )
        assertEquals(
            "plainfile" to "application/octet-stream",
            DownloadFilenameResolver.resolveFinalFilenameAndMime("plainfile", null, "hello".toByteArray()),
        )
    }

    @Test
    fun platformLookupAndOctetStreamFallback() {
        val customLookup: (String) -> String? = { ext ->
            if (ext == "customext") "application/x-custom" else null
        }
        assertEquals(
            "application/x-custom",
            DownloadFilenameResolver.mimeTypeForFilename("data.customext", customLookup),
        )
        assertEquals(
            "application/octet-stream",
            DownloadFilenameResolver.mimeTypeForFilename("data.unknownext", customLookup),
        )
        assertEquals(
            "application/octet-stream",
            DownloadFilenameResolver.mimeTypeForFilename("noextension", customLookup),
        )
    }

    @Test
    fun deduplicatePreservesCompoundTarExtensionsAndNormalExtensions() {
        assertEquals("app (1).apk", DownloadFilenameResolver.deduplicate("app.apk", setOf("app.apk")))
        assertEquals(
            "archive (1).tar.gz",
            DownloadFilenameResolver.deduplicate("archive.tar.gz", setOf("archive.tar.gz")),
        )
        assertEquals(
            "archive (2).tar.gz",
            DownloadFilenameResolver.deduplicate(
                "archive.tar.gz",
                setOf("archive.tar.gz", "archive (1).tar.gz"),
            ),
        )
    }

    @Test
    fun storageContentValuesAlwaysMatchFilenameMime() {
        val storage = MediaStoreDownloadStorage(Application())
        assertEquals(
            "release.apk" to "application/vnd.android.package-archive",
            storage.resolvedPendingSpec("release.apk"),
        )
        assertEquals(
            "debug.log" to "application/octet-stream",
            storage.resolvedPendingSpec("debug.log"),
        )
        assertEquals(
            "bundle.apkm" to "application/octet-stream",
            storage.resolvedPendingSpec("bundle.apkm"),
        )
    }
}
