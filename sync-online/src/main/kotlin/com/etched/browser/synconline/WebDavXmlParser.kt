// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class WebDavResource(
    val hrefPath: String,
    val name: String,
    val isCollection: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val etag: String?,
)

/**
 * Hardened parser for WebDAV PROPFIND multistatus XML responses.
 * Rejects DOCTYPE, entity declarations, XInclude, and external DTD/schema loading.
 */
object WebDavXmlParser {
    const val MAX_XML_BYTES = 4 * 1024 * 1024
    const val MAX_RESPONSES = 10_000
    private const val DAV_NS = "DAV:"

    fun parseMultistatus(xml: ByteArray): List<WebDavResource> {
        if (xml.isEmpty()) return emptyList()
        if (xml.size > MAX_XML_BYTES) {
            throw IllegalArgumentException("WebDAV XML response exceeds size limit")
        }
        val text = xml.toString(Charsets.UTF_8)
        val upper = text.uppercase()
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY") || upper.contains("SYSTEM ")) {
            throw SecurityException("WebDAV XML contains forbidden declarations")
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            isExpandEntityReferences = false
            runCatching { isXIncludeAware = false }
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ ->
            throw SecurityException("External XML entities are forbidden")
        }
        val doc = builder.parse(InputSource(StringReader(text)))
        val root = doc.documentElement ?: return emptyList()
        val responseNodes = root.childElementsByLocalName("response")
        if (responseNodes.size > MAX_RESPONSES) {
            throw IllegalArgumentException("WebDAV response contains too many entries")
        }

        val out = ArrayList<WebDavResource>(responseNodes.size)
        for (resp in responseNodes) {
            val hrefRaw = resp.firstChildText("href")?.trim().orEmpty()
            if (hrefRaw.isEmpty()) continue
            val hrefPath = extractPath(hrefRaw) ?: continue

            var isCollection = false
            var sizeBytes = 0L
            var lastModifiedMs = 0L
            var etag: String? = null
            var foundOkPropstat = false

            for (ps in resp.childElementsByLocalName("propstat")) {
                val statusText = ps.firstChildText("status")?.trim().orEmpty()
                if (statusText.isNotEmpty() && !isHttp2xxStatus(statusText)) continue
                val prop = ps.firstChildElement("prop") ?: continue
                foundOkPropstat = true

                val rt = prop.firstChildElement("resourcetype")
                if (rt != null && rt.firstChildElement("collection") != null) {
                    isCollection = true
                }
                prop.firstChildText("getcontentlength")?.trim()?.toLongOrNull()?.let { len ->
                    if (len >= 0L) sizeBytes = len
                }
                prop.firstChildText("getlastmodified")?.let { date ->
                    val parsed = WebDavUrlRules.parseHttpDateEpochMs(date)
                    if (parsed > 0L) lastModifiedMs = parsed
                }
                prop.firstChildText("getetag")?.let { rawTag ->
                    etag = WebDavUrlRules.normalizeEtag(rawTag)
                }
            }

            if (!foundOkPropstat) continue
            val decodedParts = hrefPath.split('/').filter { it.isNotEmpty() }.map { WebDavUrlRules.decodePathSegment(it) }
            if (decodedParts.any { it == ".." }) continue
            val name = decodedParts.lastOrNull().orEmpty()
            out.add(
                WebDavResource(
                    hrefPath = WebDavUrlRules.normalizedPathKey(hrefPath),
                    name = name,
                    isCollection = isCollection,
                    sizeBytes = sizeBytes,
                    lastModifiedMs = lastModifiedMs,
                    etag = etag,
                ),
            )
        }
        return out
    }

    private fun extractPath(href: String): String? {
        return try {
            val uri = URI(href)
            val path = uri.rawPath ?: return null
            if (path.isEmpty()) "/" else path
        } catch (_: Exception) {
            if (href.startsWith("/")) href else null
        }
    }

    private fun isHttp2xxStatus(statusLine: String): Boolean {
        val parts = statusLine.split(' ').filter { it.isNotEmpty() }
        val code = parts.getOrNull(1)?.toIntOrNull() ?: return false
        return code in 200..299
    }

    private fun Element.childElementsByLocalName(target: String): List<Element> {
        val out = ArrayList<Element>()
        val children = childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val el = n as Element
                val local = el.localName ?: el.tagName.substringAfter(':')
                val nsOk = el.namespaceURI == null || el.namespaceURI == DAV_NS || el.namespaceURI.isEmpty()
                if (nsOk && local.equals(target, ignoreCase = true)) {
                    out.add(el)
                }
            }
        }
        return out
    }

    private fun Element.firstChildElement(target: String): Element? =
        childElementsByLocalName(target).firstOrNull()

    private fun Element.firstChildText(target: String): String? =
        firstChildElement(target)?.textContent
}
