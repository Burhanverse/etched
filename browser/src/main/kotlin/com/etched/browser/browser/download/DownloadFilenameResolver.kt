// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.browser.download

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale

object DownloadFilenameResolver {

    private const val DEFAULT_FILENAME = "download"
    private const val MAX_FILENAME_LENGTH = 200
    private const val MAX_PRESERVED_EXT_LENGTH = 32

    private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|]""")
    private val MULTI_DOTS = Regex("""\.{2,}""")
    private val CD_FILENAME_STAR = Regex("""(?:^|[;\s])filename\*\s*=\s*(?:"([^"]*)"|([^;\s]+))""", RegexOption.IGNORE_CASE)
    private val CD_FILENAME_QUOTED = Regex("""(?:^|[;\s])filename\s*=\s*"((?:\\.|[^"\\])*)"""", RegexOption.IGNORE_CASE)
    private val CD_FILENAME_UNQUOTED = Regex("""(?:^|[;\s])filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE)
    private val ESCAPED_CHAR = Regex("""\\(.)""")

    private val QUERY_FILENAME_PARAMS = listOf(
        "filename", "file_name", "fname", "fn", "file", "name", "title", "download", "dl", "attachment"
    )

    private val GENERIC_MIME_TYPES = setOf(
        "application/octet-stream", "binary/octet-stream", "application/binary",
        "application/force-download", "application/download", "application/x-download",
        "application/unknown", "application/x-unknown", "application/save", "application/x-octet-stream"
    )

    private val UNTRUSTED_EXTENSIONS = setOf(
        "php", "asp", "aspx", "jsp", "cgi", "bin", "tmp", "download", "crdownload", "part"
    )

    private val MARKUP_EXTENSIONS = setOf("html", "htm", "xhtml")

    private val ZIP_CONTAINER_EXTENSIONS = setOf(
        "apk", "apks", "apkm", "xapk", "jar", "xpi", "docx", "xlsx", "pptx", "epub", "cbz",
    )

    private val COMPOUND_EXTENSIONS = listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tar.zst")

    private val KNOWN_EXTENSION_MIMES = mapOf(
        "apk" to "application/vnd.android.package-archive",
        "apks" to "application/octet-stream",
        "apkm" to "application/octet-stream",
        "xapk" to "application/octet-stream",
        "jar" to "application/java-archive",
        "xpi" to "application/x-xpinstall",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "epub" to "application/epub+zip",
        "cbz" to "application/vnd.comicbook+zip",
        "tgz" to "application/octet-stream",
        "gz" to "application/gzip",
        "tar" to "application/x-tar",
        "zip" to "application/zip",
        "7z" to "application/x-7z-compressed",
        "rar" to "application/vnd.rar",
        "bz2" to "application/x-bzip2",
        "xz" to "application/x-xz",
        "zst" to "application/zstd",
        "log" to "application/octet-stream",
        "conf" to "application/octet-stream",
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "html" to "text/html",
        "htm" to "text/html",
        "json" to "application/json",
        "xml" to "application/xml",
        "csv" to "text/csv",
        "md" to "text/markdown",
        "doc" to "application/msword",
        "xls" to "application/vnd.ms-excel",
        "ppt" to "application/vnd.ms-powerpoint",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "avif" to "image/avif",
        "heic" to "image/heic",
        "bmp" to "image/bmp",
        "svg" to "image/svg+xml",
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "ttf" to "font/ttf",
        "woff" to "font/woff",
        "woff2" to "font/woff2",
        "torrent" to "application/x-bittorrent",
    )

    private val TEXT_EXTENSIONS = setOf(
        "txt", "html", "htm", "xhtml", "xml", "json", "csv", "md", "markdown",
        "css", "js", "mjs", "ts", "svg", "yaml", "yml", "log", "ini", "conf", "cfg"
    )

    private val PLACEHOLDER_MIMES = setOf(
        "text/html", "text/plain", "application/json", "application/xml", "text/xml", "application/xhtml+xml"
    )

    private val PLACEHOLDER_PREFIXES = listOf("<!DOCTYPE", "<HTML", "<?XML", "<HEAD", "<BODY")

    private val MIME_TO_EXTENSION = mapOf(
        "video/mp4" to "mp4", "video/x-m4v" to "m4v", "video/webm" to "webm",
        "video/x-matroska" to "mkv", "video/quicktime" to "mov", "video/x-msvideo" to "avi",
        "video/avi" to "avi", "video/3gpp" to "3gp",
        "audio/mpeg" to "mp3", "audio/mp3" to "mp3", "audio/mp4" to "m4a", "audio/x-m4a" to "m4a",
        "audio/m4a" to "m4a", "audio/aac" to "aac", "audio/x-aac" to "aac", "audio/ogg" to "ogg",
        "application/ogg" to "ogg", "audio/opus" to "opus", "audio/flac" to "flac",
        "audio/x-flac" to "flac", "audio/wav" to "wav", "audio/x-wav" to "wav", "audio/wave" to "wav",
        "audio/webm" to "webm",
        "image/jpeg" to "jpg", "image/jpg" to "jpg", "image/png" to "png", "image/gif" to "gif",
        "image/webp" to "webp", "image/avif" to "avif", "image/heic" to "heic", "image/heif" to "heic",
        "image/bmp" to "bmp", "image/x-ms-bmp" to "bmp", "image/svg+xml" to "svg",
        "application/pdf" to "pdf", "application/zip" to "zip", "application/x-zip-compressed" to "zip",
        "application/x-7z-compressed" to "7z", "application/vnd.rar" to "rar",
        "application/x-rar-compressed" to "rar", "application/x-rar" to "rar",
        "application/gzip" to "gz", "application/x-gzip" to "gz", "application/x-tar" to "tar",
        "application/x-bzip2" to "bz2", "application/x-xz" to "xz", "application/zstd" to "zst",
        "application/vnd.android.package-archive" to "apk", "application/vnd.android.apks" to "apks",
        "application/x-apks" to "apks", "application/vnd.android.apkm" to "apkm",
        "application/vnd.android.xapk" to "xapk", "application/java-archive" to "jar",
        "application/x-xpinstall" to "xpi", "application/epub+zip" to "epub",
        "application/vnd.comicbook+zip" to "cbz",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/json" to "json", "text/json" to "json", "application/xml" to "xml",
        "text/xml" to "xml", "text/plain" to "txt", "text/html" to "html",
        "application/xhtml+xml" to "html", "text/csv" to "csv", "text/markdown" to "md",
        "text/x-markdown" to "md", "font/ttf" to "ttf", "application/x-font-ttf" to "ttf",
        "font/woff" to "woff", "application/font-woff" to "woff", "font/woff2" to "woff2",
        "application/x-bittorrent" to "torrent"
    )

    fun sanitize(raw: String): String = sanitizeOrNull(raw) ?: DEFAULT_FILENAME

    fun extractContentDispositionFilename(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null

        CD_FILENAME_STAR.find(contentDisposition)?.let { match ->
            val value = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            val parts = value.split('\'', limit = 3)
            if (parts.size == 3) {
                val charset = runCatching {
                    Charset.forName(parts[0].trim().ifEmpty { "UTF-8" })
                }.getOrDefault(Charsets.UTF_8)
                val decoded = decodePercent(parts[2], charset, plusAsSpace = false)
                sanitizeOrNull(decoded)?.let { return it }
            }
        }

        CD_FILENAME_QUOTED.find(contentDisposition)?.let { match ->
            val unescaped = ESCAPED_CHAR.replace(match.groupValues[1], "$1")
            sanitizeOrNull(unescaped)?.let { return it }
        }

        CD_FILENAME_UNQUOTED.find(contentDisposition)?.let { match ->
            sanitizeOrNull(match.groupValues[1])?.let { return it }
        }

        return null
    }

    fun extensionForMime(mimeType: String?): String? {
        val normalized = normalizeMime(mimeType) ?: return null
        if (normalized in GENERIC_MIME_TYPES) return null
        return MIME_TO_EXTENSION[normalized]
    }

    fun mimeTypeForExtension(extension: String?): String? =
        extension?.let { ext ->
            val lower = ext.lowercase(Locale.ROOT)
            KNOWN_EXTENSION_MIMES[lower]
                ?: MIME_TO_EXTENSION.entries.firstOrNull { it.value.equals(lower, ignoreCase = true) }?.key
        }

    fun mimeTypeForFilename(
        filename: String,
        platformLookup: (String) -> String? = ::defaultPlatformMimeType,
    ): String {
        val ext = extractExtension(filename) ?: return DEFAULT_MIME_TYPE
        KNOWN_EXTENSION_MIMES[ext]?.let { return it }
        val platformMime = platformLookup(ext)?.let(::normalizeMime)
        if (!platformMime.isNullOrBlank()) return platformMime
        return DEFAULT_MIME_TYPE
    }

    fun resolveFinalFilenameAndMime(
        filename: String,
        declaredMime: String?,
        headerBytes: ByteArray?,
        platformLookup: (String) -> String? = ::defaultPlatformMimeType,
    ): Pair<String, String> {
        val finalName = refineForMime(filename, declaredMime, headerBytes)
        val finalMime = mimeTypeForFilename(finalName, platformLookup)
        return finalName to finalMime
    }

    fun hasExtension(filename: String): Boolean = extractExtension(filename) != null

    private fun defaultPlatformMimeType(ext: String): String? =
        runCatching { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()

    private const val DEFAULT_MIME_TYPE = "application/octet-stream"

    fun refineForMime(name: String, mimeType: String?, headerBytes: ByteArray? = null): String =
        refine(sanitize(name), mimeType, headerBytes)

    fun sniffExtension(headerBytes: ByteArray): String? {
        if (headerBytes.size < 2) return null

        if (headerBytes.startsWithAscii("ftyp", offset = 4) && headerBytes.size >= 12) {
            val brand = String(headerBytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
            return when {
                brand == "qt  " -> "mov"
                brand == "m4a " || brand == "m4b " || brand == "m4p " -> "m4a"
                brand == "m4v " -> "m4v"
                brand.startsWith("3gp") || brand.startsWith("3g2") -> "3gp"
                brand == "avif" || brand.startsWith("avis") -> "avif"
                brand == "heic" || brand == "heix" || brand == "mif1" -> "heic"
                else -> "mp4"
            }
        }

        if (headerBytes.startsWithBytes(0x1A, 0x45, 0xDF, 0xA3)) {
            val probe = String(headerBytes, 0, minOf(headerBytes.size, 64), Charsets.ISO_8859_1)
            return if (probe.contains("webm", ignoreCase = true)) "webm" else "mkv"
        }

        if (headerBytes.startsWithAscii("RIFF") && headerBytes.size >= 12) {
            return when {
                headerBytes.startsWithAscii("AVI ", offset = 8) -> "avi"
                headerBytes.startsWithAscii("WAVE", offset = 8) -> "wav"
                headerBytes.startsWithAscii("WEBP", offset = 8) -> "webp"
                else -> null
            }
        }

        return when {
            headerBytes.startsWithAscii("%PDF") -> "pdf"
            headerBytes.startsWithBytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "png"
            headerBytes.startsWithBytes(0xFF, 0xD8, 0xFF) -> "jpg"
            headerBytes.startsWithAscii("GIF87a") || headerBytes.startsWithAscii("GIF89a") -> "gif"
            headerBytes.startsWithAscii("OggS") -> "ogg"
            headerBytes.startsWithAscii("fLaC") -> "flac"
            headerBytes.startsWithBytes(0x50, 0x4B, 0x03, 0x04) -> "zip"
            headerBytes.startsWithAscii("Rar!") -> "rar"
            headerBytes.startsWithBytes(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> "7z"
            headerBytes.startsWithBytes(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> "xz"
            headerBytes.startsWithBytes(0x1F, 0x8B) -> "gz"
            headerBytes.startsWithAscii("ID3") || isMp3FrameSync(headerBytes) -> "mp3"
            headerBytes.startsWithAscii("BM") -> "bmp"
            else -> null
        }
    }

    fun resolve(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        headerBytes: ByteArray? = null
    ): String {
        val (rawPath, rawQuery) = extractPathAndQuery(url)
        val pathCandidate = extractPathCandidate(rawPath)
        val candidate = extractContentDispositionFilename(contentDisposition)
            ?: pathCandidate?.takeIf { hasTrustedExtension(it) }
            ?: extractQueryCandidate(rawQuery)
            ?: pathCandidate
            ?: DEFAULT_FILENAME
        return refine(candidate, mimeType, headerBytes)
    }

    fun looksLikePlaceholder(filename: String, mimeType: String?, headerBytes: ByteArray?): Boolean {
        val ext = extractExtension(filename) ?: return false
        if (ext in TEXT_EXTENSIONS) return false
        val normalizedMime = normalizeMime(mimeType)
        if (normalizedMime != null && normalizedMime in PLACEHOLDER_MIMES) return true
        if (headerBytes == null || headerBytes.isEmpty()) return false

        var idx = if (headerBytes.startsWithBytes(0xEF, 0xBB, 0xBF)) 3 else 0
        while (idx < headerBytes.size && headerBytes[idx].toInt().let { it == 0x20 || it == 0x09 || it == 0x0A || it == 0x0D }) {
            idx++
        }
        if (idx >= headerBytes.size) return false
        val prefix = String(headerBytes, idx, minOf(headerBytes.size - idx, 16), Charsets.US_ASCII)
            .uppercase(Locale.ROOT)
        return PLACEHOLDER_PREFIXES.any { prefix.startsWith(it) }
    }

    fun deduplicate(candidate: String, existing: Set<String>): String {
        val clean = sanitize(candidate)
        val existingLower = existing.mapTo(HashSet(existing.size)) { it.lowercase(Locale.ROOT) }
        if (clean.lowercase(Locale.ROOT) !in existingLower) return clean

        val cleanLower = clean.lowercase(Locale.ROOT)
        val compound = COMPOUND_EXTENSIONS.firstOrNull { cleanLower.endsWith(it) && clean.length > it.length }
        val dot = if (compound != null) clean.length - compound.length else clean.lastIndexOf('.')
        val hasExt = dot > 0 && dot < clean.lastIndex
        val base = if (hasExt) clean.substring(0, dot) else clean
        val ext = if (hasExt) clean.substring(dot) else ""

        var index = 1
        while (true) {
            val suffix = " ($index)"
            val maxBase = (MAX_FILENAME_LENGTH - suffix.length - ext.length).coerceAtLeast(1)
            val truncatedBase = if (base.length > maxBase) {
                base.substring(0, maxBase).trimEnd('.', ' ').ifEmpty { DEFAULT_FILENAME }
            } else {
                base
            }
            val next = "$truncatedBase$suffix$ext"
            if (next.lowercase(Locale.ROOT) !in existingLower) return next
            index++
        }
    }

    private val RESERVED_BASE_NAMES = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    fun isApkDownload(filename: String, mimeType: String?): Boolean {
        val normMime = normalizeMime(mimeType)
        return normMime == "application/vnd.android.package-archive" ||
            filename.endsWith(".apk", ignoreCase = true)
    }

    private fun sanitizeOrNull(raw: String): String? {
        val basename = raw.substringAfterLast('/').substringAfterLast('\\')
        val stripped = buildString(basename.length) {
            for (ch in basename) {
                val type = Character.getType(ch)
                val isControlOrFormat = type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt()
                if (!isControlOrFormat) append(ch)
            }
        }
        val replaced = ILLEGAL_CHARS.replace(stripped, "_")
        val noTraversal = MULTI_DOTS.replace(replaced, ".")
        val trimmed = noTraversal.trim { it.isWhitespace() || it == '.' }
        if (trimmed.isEmpty()) return null
        val dotIdx = trimmed.indexOf('.')
        val basePart = if (dotIdx > 0) trimmed.substring(0, dotIdx) else trimmed
        val safeName = if (basePart.uppercase(Locale.ROOT) in RESERVED_BASE_NAMES) "_$trimmed" else trimmed
        if (safeName.length <= MAX_FILENAME_LENGTH) return safeName

        val dot = safeName.lastIndexOf('.')
        val ext = if (dot > 0 && dot < safeName.lastIndex) safeName.substring(dot) else ""
        val truncated = if (ext.length in 2..MAX_PRESERVED_EXT_LENGTH) {
            val maxBase = MAX_FILENAME_LENGTH - ext.length
            safeName.substring(0, maxBase).trimEnd('.', ' ') + ext
        } else {
            safeName.take(MAX_FILENAME_LENGTH).trimEnd('.', ' ')
        }
        return truncated.trim { it.isWhitespace() || it == '.' }.ifEmpty { null }
    }

    private fun refine(name: String, mimeType: String?, headerBytes: ByteArray?): String {
        val ext = extractExtension(name)
        val sniffed = headerBytes?.let { sniffExtension(it) }
        val mimeExt = extensionForMime(mimeType)
        val preferred = when {
            sniffed == "zip" && mimeExt in ZIP_CONTAINER_EXTENSIONS -> mimeExt
            sniffed != null -> sniffed
            else -> mimeExt
        }

        return when {
            ext == null -> if (preferred != null) sanitize("$name.$preferred") else name
            ext in UNTRUSTED_EXTENSIONS -> {
                if (preferred != null) replaceExtension(name, preferred) else name
            }
            ext in MARKUP_EXTENSIONS -> {
                if (sniffed != null) replaceExtension(name, sniffed) else name
            }
            else -> name
        }
    }

    private fun replaceExtension(name: String, newExt: String): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        return sanitize("$base.$newExt")
    }

    private fun extractExtension(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.lastIndex) return null
        val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
        return ext.takeIf { it.isNotEmpty() && it.length <= 16 && it.all(Char::isLetterOrDigit) }
    }

    private fun hasTrustedExtension(name: String): Boolean {
        val ext = extractExtension(name) ?: return false
        return ext.any(Char::isLetter) && ext !in UNTRUSTED_EXTENSIONS && ext !in MARKUP_EXTENSIONS
    }

    private fun extractPathAndQuery(url: String): Pair<String?, String?> {
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri != null) return uri.rawPath to uri.rawQuery

        val noFragment = url.substringBefore('#')
        val query = noFragment.substringAfter('?', "").ifEmpty { null }
        val beforeQuery = noFragment.substringBefore('?')
        val afterScheme = beforeQuery.substringAfter("://", beforeQuery)
        val pathStart = afterScheme.indexOf('/')
        val path = if (pathStart >= 0) afterScheme.substring(pathStart) else null
        return path to query
    }

    private fun extractPathCandidate(rawPath: String?): String? {
        if (rawPath.isNullOrBlank()) return null
        val segment = rawPath.split('/').lastOrNull { it.isNotBlank() } ?: return null
        return sanitizeOrNull(decodePercent(segment, Charsets.UTF_8, plusAsSpace = false))
    }

    private fun extractQueryCandidate(rawQuery: String?): String? {
        if (rawQuery.isNullOrBlank()) return null
        val params = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val key = decodePercent(pair.substring(0, eq), Charsets.UTF_8, plusAsSpace = true)
                .lowercase(Locale.ROOT)
            val value = decodePercent(pair.substring(eq + 1), Charsets.UTF_8, plusAsSpace = true)
            params.putIfAbsent(key, value)
        }
        for (param in QUERY_FILENAME_PARAMS) {
            val candidate = params[param]?.let { sanitizeOrNull(it) }
            if (candidate != null && hasTrustedExtension(candidate)) return candidate
        }
        return null
    }

    private fun normalizeMime(mimeType: String?): String? =
        mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.ifEmpty { null }

    private fun decodePercent(value: String, charset: Charset, plusAsSpace: Boolean): String =
        runCatching {
            val prepared = if (plusAsSpace) value else value.replace("+", "%2B")
            URLDecoder.decode(prepared, charset.name())
        }.getOrDefault(value)

    private fun isMp3FrameSync(bytes: ByteArray): Boolean {
        if (bytes.size < 2 || (bytes[0].toInt() and 0xFF) != 0xFF) return false
        val b1 = bytes[1].toInt() and 0xFF
        return (b1 and 0xE0) == 0xE0 && (b1 and 0x18) != 0x08 && (b1 and 0x06) == 0x02
    }

    private fun ByteArray.startsWithBytes(vararg bytes: Int, offset: Int = 0): Boolean {
        if (size < offset + bytes.size) return false
        for (i in bytes.indices) {
            if ((this[offset + i].toInt() and 0xFF) != bytes[i]) return false
        }
        return true
    }

    private fun ByteArray.startsWithAscii(ascii: String, offset: Int = 0): Boolean {
        if (size < offset + ascii.length) return false
        for (i in ascii.indices) {
            if ((this[offset + i].toInt() and 0xFF) != ascii[i].code) return false
        }
        return true
    }
}
