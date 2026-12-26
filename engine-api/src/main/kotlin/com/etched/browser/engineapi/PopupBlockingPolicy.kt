// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.engineapi

import java.net.URI

/** What a window a page asked for becomes: a page, a blocked notice, or nothing. */
enum class PopupWindowDecision { OPEN, BLOCK, DROP }

enum class BlockedNavigationKind { POPUP, REDIRECT }

data class BlockedNavigationEvent(
    val url: String,
    val kind: BlockedNavigationKind,
    val message: String,
)

/**
 * Popups and redirects a page makes on its own, without a tap: a page may
 * still open windows and send you elsewhere when you ask it to. Both are
 * stopped here, each with a notice that can open the address anyway.
 */
object PopupBlockingPolicy {
    /** A touch this recent is what the page is answering. */
    const val TOUCH_WINDOW = 5_000L

    /** A page just loaded may still be finishing its own redirect. */
    const val SETTLE_TIME = 3_000L

    /** How long a reported `window.open` counts for the window it opens. */
    const val POPUP_OPEN_WINDOW = 1_000L

    /** The notice's button, for a navigation the reader can still allow. */
    const val OPEN_ANYWAY = "Open anyway"

    /**
     * A new window from a script, to another site, that isn't sized like a
     * sign-in or payment window. A tapped link, a window on the page's own
     * site, a sized window and a blank window all open.
     */
    fun blocksPopup(linkTapped: Boolean, fromUrl: String?, toUrl: String?, sized: Boolean): Boolean {
        if (linkTapped || sized) return false
        val target = hostOf(toUrl) ?: return false
        val page = hostOf(fromUrl) ?: return false
        return !isSameSite(page, target)
    }

    /**
     * What a new-window request does with a window the page asked for: keep it,
     * block it with the notice that opens it anyway, or drop it without one.
     */
    fun windowDecision(
        isUserGesture: Boolean,
        linkTapped: Boolean,
        reported: Boolean,
        fromUrl: String?,
        toUrl: String?,
        sized: Boolean,
    ): PopupWindowDecision {
        if (!reported) return if (isUserGesture) PopupWindowDecision.OPEN else PopupWindowDecision.DROP
        return if (blocksPopup(
                linkTapped = isUserGesture && linkTapped,
                fromUrl = fromUrl,
                toUrl = toUrl,
                sized = sized,
            )
        ) {
            PopupWindowDecision.BLOCK
        } else {
            PopupWindowDecision.OPEN
        }
    }

    /**
     * A page that, once loaded and with no touch, sends the tab to another
     * site. Loading, the app's own loads, a recent touch and the same site all
     * go through.
     */
    fun blocksRedirect(
        fromUrl: String?,
        toUrl: String?,
        navigationInFlight: Boolean,
        pageFinishedAt: Long,
        lastTouchAt: Long,
        appLoadAt: Long,
        now: Long,
    ): Boolean {
        if (navigationInFlight) return false
        if (pageFinishedAt <= 0L || now - pageFinishedAt <= SETTLE_TIME) return false
        if (lastTouchAt > 0L && now - lastTouchAt <= TOUCH_WINDOW) return false
        if (appLoadAt > 0L && now - appLoadAt <= TOUCH_WINDOW) return false
        val target = hostOf(toUrl) ?: return false
        val page = hostOf(fromUrl) ?: return false
        return !isSameSite(page, target)
    }

    /** The notice for a blocked popup, named by the site it would open. */
    fun popupBlockedMessage(url: String): String = "Popup blocked \u00b7 ${siteName(url)}"

    /** The notice for a blocked redirect, named by the site it would open. */
    fun redirectBlockedMessage(url: String): String = "Redirect blocked \u00b7 ${siteName(url)}"

    /** The address's host, or null for a blank address or one without a host. */
    fun hostOf(url: String?): String? {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val host = runCatching { URI(raw).host }.getOrNull() ?: return null
        return host.lowercase().takeIf { it.isNotEmpty() }
    }

    /** The site as a notice names it: its host without the "www." prefix. */
    fun siteName(url: String): String = hostOf(url)?.removePrefix("www.") ?: url

    /**
     * Whether a tapped link opened the window `window.open` reported.
     */
    fun tapOpens(target: String?, tapped: String?): Boolean {
        if (target == null) return true
        if (tapped.isNullOrBlank()) return false
        return withoutFragment(target) == withoutFragment(tapped)
    }

    /**
     * Whether two hosts belong to the same site, for the popup and redirect rules.
     */
    fun isSameSite(a: String, b: String): Boolean = siteOf(a) == siteOf(b)

    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    private val genericSecondLevelLabels = setOf(
        "co", "com", "org", "net", "ac", "gov", "edu", "or", "ne", "go", "mil", "gob", "nom", "sch",
    )

    private val countrySecondLevelSuffixes = setOf("id.au", "asn.au")

    private fun siteOf(host: String): String {
        val name = host.trimEnd('.')
        if (name.isEmpty() || ':' in name || ipv4.matches(name)) return name
        val labels = name.split('.')
        if (labels.size <= 2) return name
        val countryDomain = labels.last().length == 2
        val genericSecondLevel = labels[labels.size - 2] in genericSecondLevelLabels
        val completeSuffix = labels.takeLast(2).joinToString(".") in countrySecondLevelSuffixes
        val keep = if ((countryDomain && genericSecondLevel) || completeSuffix) 3 else 2
        return labels.takeLast(keep).joinToString(".")
    }

    private fun withoutFragment(url: String): String {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
        if (uri == null || !uri.isAbsolute || uri.host == null) return url.trim().substringBefore('#')
        return buildString {
            append(uri.scheme.lowercase()).append("://")
            uri.rawUserInfo?.let { append(it).append('@') }
            append(uri.host.lowercase())
            if (uri.port != -1) append(':').append(uri.port)
            append(uri.rawPath.orEmpty())
            uri.rawQuery?.let { append('?').append(it) }
        }
    }

    /**
     * Whether `window.open`'s features ask for a window of its own size: an
     * OAuth or payment popup a button opens, which always opens.
     */
    fun sizedFeatures(features: String?): Boolean = features
        ?.replace(Regex("""\s*=\s*"""), "=")
        ?.split(',', ' ', '\t', '\n', '\r', ';')
        ?.any { part ->
            val name = part.substringBefore('=').trim().lowercase()
            name in sizeFeatures
        } == true

    private val sizeFeatures = setOf("width", "height", "innerwidth", "innerheight")
}
