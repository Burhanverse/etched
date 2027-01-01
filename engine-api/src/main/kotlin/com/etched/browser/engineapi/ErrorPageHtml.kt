// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

enum class LoadErrorKind {
    GENERAL,
    SECURITY,
    SAFE_BROWSING,
}

enum class LoadErrorReason {
    OFFLINE,
    UNKNOWN_HOST,
    TIMEOUT,
    CONNECTION_REFUSED,
    CONNECTION_RESET,
    REDIRECT_LOOP,
    HTTPS_ONLY,
    BAD_CERT,
    SAFE_BROWSING,
    MALFORMED_URI,
    UNKNOWN_PROTOCOL,
    PORT_BLOCKED,
    PROXY,
    CONTENT_CRASHED,
    CORRUPTED_CONTENT,
    GENERAL,
}

object ErrorPageHtml {

    fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun buildMessage(
        targetLabel: String,
        errorCode: Int,
        kind: LoadErrorKind,
    ): String = buildMessage(
        targetLabel = targetLabel,
        errorCode = errorCode,
        kind = kind,
        reason = when (kind) {
            LoadErrorKind.SECURITY -> LoadErrorReason.BAD_CERT
            LoadErrorKind.SAFE_BROWSING -> LoadErrorReason.SAFE_BROWSING
            LoadErrorKind.GENERAL -> LoadErrorReason.GENERAL
        },
    )

    fun buildMessage(
        targetLabel: String,
        errorCode: Int,
        kind: LoadErrorKind,
        reason: LoadErrorReason,
        strictCertificates: Boolean = false,
    ): String {
        val safeTarget = targetLabel.ifBlank { "this page" }
        return when (reason) {
            LoadErrorReason.OFFLINE ->
                "You appear to be offline. Reconnect to the internet and try loading $safeTarget again."
            LoadErrorReason.UNKNOWN_HOST ->
                "Could not find the server for $safeTarget. Check the address and your DNS or network connection."
            LoadErrorReason.TIMEOUT ->
                "The connection to $safeTarget timed out before the server responded."
            LoadErrorReason.CONNECTION_REFUSED ->
                "$safeTarget refused the connection (code $errorCode)."
            LoadErrorReason.CONNECTION_RESET ->
                "The connection to $safeTarget was interrupted (code $errorCode)."
            LoadErrorReason.REDIRECT_LOOP ->
                "$safeTarget redirected too many times and could not finish loading."
            LoadErrorReason.HTTPS_ONLY ->
                "HTTPS-Only mode blocked an insecure connection to $safeTarget."
            LoadErrorReason.BAD_CERT ->
                if (strictCertificates) {
                    "Strict certificate checking blocked $safeTarget because its certificate could not be verified (code $errorCode). Bypassing is disabled."
                } else {
                    "Your connection to $safeTarget is not private (TLS/certificate error $errorCode)."
                }
            LoadErrorReason.SAFE_BROWSING ->
                "$safeTarget was blocked because it may be unsafe (code $errorCode)."
            LoadErrorReason.MALFORMED_URI ->
                "The address for $safeTarget is not valid."
            LoadErrorReason.UNKNOWN_PROTOCOL ->
                "Etched cannot open the protocol used by $safeTarget."
            LoadErrorReason.PORT_BLOCKED ->
                "The network port requested by $safeTarget is blocked for security."
            LoadErrorReason.PROXY ->
                "Could not reach the proxy server while loading $safeTarget (code $errorCode)."
            LoadErrorReason.CONTENT_CRASHED ->
                "The page process for $safeTarget stopped unexpectedly."
            LoadErrorReason.CORRUPTED_CONTENT ->
                "The response from $safeTarget could not be decoded safely (code $errorCode)."
            LoadErrorReason.GENERAL -> when (kind) {
                LoadErrorKind.SECURITY ->
                    "Your connection to $safeTarget is not private (TLS/certificate error $errorCode)."
                LoadErrorKind.SAFE_BROWSING ->
                    "$safeTarget was blocked because it may be unsafe (code $errorCode)."
                LoadErrorKind.GENERAL ->
                    "Unable to load $safeTarget (code $errorCode)."
            }
        }
    }

    private fun titleFor(kind: LoadErrorKind, reason: LoadErrorReason): String = when (reason) {
        LoadErrorReason.OFFLINE -> "You're offline"
        LoadErrorReason.UNKNOWN_HOST -> "Server not found"
        LoadErrorReason.TIMEOUT -> "Connection timed out"
        LoadErrorReason.CONNECTION_REFUSED -> "Connection refused"
        LoadErrorReason.CONNECTION_RESET -> "Connection interrupted"
        LoadErrorReason.REDIRECT_LOOP -> "Too many redirects"
        LoadErrorReason.HTTPS_ONLY -> "Secure connection unavailable"
        LoadErrorReason.BAD_CERT -> "Connection is not secure"
        LoadErrorReason.SAFE_BROWSING -> "Deceptive or unsafe site"
        LoadErrorReason.MALFORMED_URI -> "Invalid address"
        LoadErrorReason.UNKNOWN_PROTOCOL -> "Unsupported address"
        LoadErrorReason.PORT_BLOCKED -> "Address restricted"
        LoadErrorReason.PROXY -> "Proxy connection failed"
        LoadErrorReason.CONTENT_CRASHED -> "Tab crashed"
        LoadErrorReason.CORRUPTED_CONTENT -> "Content error"
        LoadErrorReason.GENERAL -> when (kind) {
            LoadErrorKind.SECURITY -> "Connection is not secure"
            LoadErrorKind.SAFE_BROWSING -> "Deceptive or unsafe site"
            LoadErrorKind.GENERAL -> "Page didn't load"
        }
    }

    fun render(
        targetLabel: String,
        errorCode: Int,
        kind: LoadErrorKind,
    ): String = render(
        targetLabel = targetLabel,
        errorCode = errorCode,
        kind = kind,
        reason = when (kind) {
            LoadErrorKind.SECURITY -> LoadErrorReason.BAD_CERT
            LoadErrorKind.SAFE_BROWSING -> LoadErrorReason.SAFE_BROWSING
            LoadErrorKind.GENERAL -> LoadErrorReason.GENERAL
        },
    )

    fun render(
        targetLabel: String,
        errorCode: Int,
        kind: LoadErrorKind,
        reason: LoadErrorReason,
        strictCertificates: Boolean = false,
    ): String {
        val safeTitle = escapeHtml(titleFor(kind, reason))
        val msg = escapeHtml(buildMessage(targetLabel, errorCode, kind, reason, strictCertificates))
        val allowRetry = kind == LoadErrorKind.GENERAL &&
            reason != LoadErrorReason.MALFORMED_URI &&
            reason != LoadErrorReason.UNKNOWN_PROTOCOL &&
            reason != LoadErrorReason.PORT_BLOCKED
        val actionButton = if (allowRetry) {
            """<button type="button" onclick="location.reload()">Try again</button>"""
        } else {
            """<button type="button" onclick="if(history.length>1)history.back()">Go back</button>"""
        }
        return """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'">
            <style>
            :root{color-scheme:dark light;--bg:#16151a;--fg:#f3eff4;--btn-bg:#efb8c8;--btn-fg:#492532}
            @media (prefers-color-scheme:light){:root{--bg:#f8f5f8;--fg:#1f1b20;--btn-bg:#7d4d5e;--btn-fg:#ffffff}}
            body{font-family:sans-serif;background:var(--bg);color:var(--fg);padding:32px;text-align:center}
            h2{margin-top:48px;font-size:20px}p{opacity:.82;font-size:14px;line-height:1.5;max-width:420px;margin:12px auto}
            button{margin-top:18px;padding:12px 24px;border:none;border-radius:24px;background:var(--btn-bg);color:var(--btn-fg);font-weight:600;font-size:14px}
            </style></head>
            <body><h2>$safeTitle</h2><p id="s">$msg</p>
            $actionButton
            </body></html>
        """.trimIndent()
    }
}
