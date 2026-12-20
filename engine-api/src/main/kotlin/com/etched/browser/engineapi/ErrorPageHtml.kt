// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

enum class LoadErrorKind {
    GENERAL,
    SECURITY,
    SAFE_BROWSING,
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

    fun buildMessage(targetLabel: String, errorCode: Int, kind: LoadErrorKind): String {
        val safeTarget = targetLabel.ifBlank { "this page" }
        return when (kind) {
            LoadErrorKind.SECURITY ->
                "Your connection to $safeTarget is not private (TLS/certificate error $errorCode)."
            LoadErrorKind.SAFE_BROWSING ->
                "$safeTarget was blocked because it may be unsafe (code $errorCode)."
            LoadErrorKind.GENERAL ->
                "Unable to load $safeTarget (code $errorCode)."
        }
    }

    fun render(targetLabel: String, errorCode: Int, kind: LoadErrorKind): String {
        val title = when (kind) {
            LoadErrorKind.SECURITY -> "Connection is not secure"
            LoadErrorKind.SAFE_BROWSING -> "Deceptive or unsafe site"
            LoadErrorKind.GENERAL -> "Page didn't load"
        }
        val msg = escapeHtml(buildMessage(targetLabel, errorCode, kind))
        val safeTitle = escapeHtml(title)
        val retryButton = if (kind == LoadErrorKind.GENERAL) {
            """<button type="button" onclick="location.reload()">Try again</button>"""
        } else {
            ""
        }
        return """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'">
            <style>body{font-family:sans-serif;background:#16151a;color:#f3eff4;padding:32px;text-align:center}
            h2{margin-top:48px;font-size:20px}p{opacity:.82;font-size:14px;line-height:1.5;max-width:420px;margin:12px auto}
            button{margin-top:18px;padding:12px 24px;border:none;border-radius:24px;background:#efb8c8;color:#492532;font-weight:600;font-size:14px}</style></head>
            <body><h2>$safeTitle</h2><p id="s">$msg</p>
            $retryButton
            </body></html>
        """.trimIndent()
    }
}
