// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalExtensionPackageValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    @Test
    fun validUnsignedXpiAndZipWithGeckoIdPass() {
        val manifest = """
            {
              "manifest_version": 3,
              "name": "Local Smoke",
              "version": "1.0.0",
              "browser_specific_settings": {
                "gecko": { "id": "local-smoke@etched.test" }
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val bytes = buildZip(listOf("manifest.json" to manifest, "content.js" to "console.log(1);".toByteArray()))
        val staging = tempFolder.newFolder("staging-valid")

        val xpiRes = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "smoke.xpi",
        )
        assertTrue(xpiRes is LocalExtensionValidationResult.Valid)
        val valid = xpiRes as LocalExtensionValidationResult.Valid
        assertEquals("local-smoke@etched.test", valid.declaredId)
        assertEquals("Local Smoke", valid.name)
        assertEquals("1.0.0", valid.version)
        assertFalse(valid.hasSignatureFiles)
        assertTrue(valid.stagedFile.name.endsWith(".xpi"))
        assertTrue(valid.stagedFile.isFile)

        val zipRes = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "smoke.ZIP",
        )
        assertTrue(zipRes is LocalExtensionValidationResult.Valid)
        assertTrue((zipRes as LocalExtensionValidationResult.Valid).stagedFile.name.endsWith(".xpi"))
    }

    @Test
    fun signedStructureWithoutGeckoIdPassesValidation() {
        val manifest = """{"manifest_version":2,"name":"Signed Addon","version":"2.1"}""".toByteArray(Charsets.UTF_8)
        val bytes = buildZip(
            listOf(
                "manifest.json" to manifest,
                "META-INF/mozilla.rsa" to byteArrayOf(1, 2, 3),
                "META-INF/mozilla.sf" to byteArrayOf(4, 5, 6),
            ),
        )
        val staging = tempFolder.newFolder("staging-signed")
        val res = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "signed.xpi",
        )
        assertTrue(res is LocalExtensionValidationResult.Valid)
        assertTrue((res as LocalExtensionValidationResult.Valid).hasSignatureFiles)
    }

    @Test
    fun unsignedMissingGeckoIdIsRejectedAndCleanedUp() {
        val manifest = """{"manifest_version":3,"name":"No ID","version":"1.0"}""".toByteArray(Charsets.UTF_8)
        val bytes = buildZip(listOf("manifest.json" to manifest))
        val staging = tempFolder.newFolder("staging-noid")

        val res = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "noid.xpi",
        )
        assertTrue(res is LocalExtensionValidationResult.Invalid)
        assertEquals(LocalExtensionErrorCode.MISSING_ID, (res as LocalExtensionValidationResult.Invalid).code)
        assertEquals(0, staging.listFiles()?.size ?: 0)
    }

    @Test
    fun rejectsDisallowedExtensionCorruptZipUnsafePathsMissingOrIncompatibleManifest() {
        val staging = tempFolder.newFolder("staging-invalid")

        val badExt = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(byteArrayOf(1, 2, 3)),
            stagingDir = staging,
            displayName = "addon.apk",
        )
        assertEquals(LocalExtensionErrorCode.INVALID_EXTENSION, (badExt as LocalExtensionValidationResult.Invalid).code)

        val corrupt = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream("not a zip".toByteArray()),
            stagingDir = staging,
            displayName = "corrupt.xpi",
        )
        assertEquals(LocalExtensionErrorCode.CORRUPT_ARCHIVE, (corrupt as LocalExtensionValidationResult.Invalid).code)

        val traversalZip = buildZip(
            listOf(
                "../evil.js" to "alert(1)".toByteArray(),
                "manifest.json" to """{"manifest_version":3,"name":"X","version":"1","browser_specific_settings":{"gecko":{"id":"x@y"}}}""".toByteArray(),
            ),
        )
        val traversal = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(traversalZip),
            stagingDir = staging,
            displayName = "evil.xpi",
        )
        assertEquals(LocalExtensionErrorCode.UNSAFE_PATH, (traversal as LocalExtensionValidationResult.Invalid).code)

        assertFalse(LocalExtensionPackageValidator.isSafeZipEntryPath("/abs/path.js"))
        assertFalse(LocalExtensionPackageValidator.isSafeZipEntryPath("dir\\file.js"))
        assertFalse(LocalExtensionPackageValidator.isSafeZipEntryPath("a\u0000b"))

        val missingManifest = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(buildZip(listOf("bg.js" to byteArrayOf(1)))),
            stagingDir = staging,
            displayName = "nomanifest.zip",
        )
        assertEquals(LocalExtensionErrorCode.MISSING_MANIFEST, (missingManifest as LocalExtensionValidationResult.Invalid).code)

        val badMv = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(
                buildZip(listOf("manifest.json" to """{"manifest_version":1,"name":"Old","version":"1"}""".toByteArray())),
            ),
            stagingDir = staging,
            displayName = "mv1.xpi",
        )
        assertEquals(LocalExtensionErrorCode.INCOMPATIBLE_MANIFEST, (badMv as LocalExtensionValidationResult.Invalid).code)

        val invalidJson = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(buildZip(listOf("manifest.json" to "{not json".toByteArray()))),
            stagingDir = staging,
            displayName = "badjson.xpi",
        )
        assertEquals(LocalExtensionErrorCode.INVALID_MANIFEST, (invalidJson as LocalExtensionValidationResult.Invalid).code)
        assertEquals(0, staging.listFiles()?.size ?: 0)
    }

    @Test
    fun rejectsOversizedCompressedAndUncompressedStreams() {
        val staging = tempFolder.newFolder("staging-size")
        val manifest = """{"manifest_version":3,"name":"Big","version":"1","browser_specific_settings":{"gecko":{"id":"big@y"}}}""".toByteArray()
        val payload = ByteArray(4096) { 0x41 }
        val bytes = buildZip(listOf("manifest.json" to manifest, "big.bin" to payload))

        val tooBigCompressed = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "big.xpi",
            maxCompressedBytes = 64L,
        )
        assertEquals(LocalExtensionErrorCode.TOO_LARGE, (tooBigCompressed as LocalExtensionValidationResult.Invalid).code)

        val tooBigUncompressed = LocalExtensionPackageValidator.stageAndValidate(
            input = ByteArrayInputStream(bytes),
            stagingDir = staging,
            displayName = "bomb.xpi",
            maxUncompressedBytes = 1024L,
        )
        assertEquals(LocalExtensionErrorCode.TOO_LARGE, (tooBigUncompressed as LocalExtensionValidationResult.Invalid).code)
        assertEquals(0, staging.listFiles()?.size ?: 0)
    }
}
