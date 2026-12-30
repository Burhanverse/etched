// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONObject
import java.net.URI

class FxAWebLogin(
    val email: String,
    val uid: String,
    val sessionToken: String,
    val keyFetchToken: String,
    val unwrapBKey: String,
)

/**
 * Contract for the isolated Mozilla Accounts `fx_desktop_v3` WebChannel sign-in flow.
 * Uses `WebMessagePort` message passing (no injected JS interface object).
 */
object FxAWebSignInContract {
    const val AUTH_ORIGIN = "https://accounts.firefox.com"
    const val LOGIN_URL =
        "https://accounts.firefox.com/?service=sync&context=fx_desktop_v3&entrypoint=etched&action=email"
    const val FIREFOX_DESKTOP_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:140.0) Gecko/20100101 Firefox/140.0"

    val signInCookieURLs: List<String> = listOf("https://accounts.firefox.com/")
    val signInCookieDomains: List<String> = listOf(".firefox.com")
    val signInOrigins: List<String> = listOf(AUTH_ORIGIN)

    /** True only for the real Mozilla Accounts origin: https, exact host, default port. */
    fun isAuthOrigin(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return isAuthOrigin(uri.scheme, uri.host, uri.port)
    }

    fun isAuthOrigin(scheme: String?, host: String?, port: Int): Boolean =
        scheme.equals("https", ignoreCase = true) &&
            host.equals("accounts.firefox.com", ignoreCase = true) &&
            (port == -1 || port == 443)

    /** Blocks Continue with Google / Apple inside the isolated auth WebView. */
    fun isSocialAuthHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "appleid.apple.com" || h.endsWith(".appleid.apple.com") ||
            h == "accounts.google.com" || h.endsWith(".accounts.google.com")
    }

    fun isSocialAuthUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { URI(url).host }.getOrNull()
        return isSocialAuthHost(host)
    }

    /**
     * WebChannel shim matching Firefox desktop (`fx_desktop_v3`), sending messages to native
     * strictly through the nonce-authenticated `WebMessagePort` transferred from native.
     */
    fun bridgeJS(ua: String, nonce: String): String = """
    (function() {
      if (window.__etchedFxaBridge) return;
      window.__etchedFxaBridge = true;
      window.__etchedNonce = '$nonce';
      var pending = [];
      var port = null;
      try {
        Object.defineProperty(navigator, 'userAgent', {
          get: function() { return '$ua'; }
        });
      } catch (e) {}

      function flush() {
        if (!port) return;
        while (pending.length > 0) {
          var item = pending.shift();
          try { port.postMessage(JSON.stringify(item)); } catch (e) {}
        }
      }

      window.addEventListener('message', function(ev) {
        if (ev.origin !== '$AUTH_ORIGIN' && ev.origin !== '') return;
        if (ev.data !== window.__etchedNonce) return;
        if (ev.ports && ev.ports.length > 0) {
          port = ev.ports[0];
          flush();
        }
      });

      function post(obj) {
        if (!obj) return;
        obj.enonce = window.__etchedNonce;
        pending.push(obj);
        flush();
      }
      window.__etchedPost = post;

      function reply(message) {
        var payload = { id: 'account_updates', message: message };
        try {
          window.dispatchEvent(new CustomEvent('WebChannelMessageToContent', { detail: payload }));
        } catch (e) {}
        try {
          window.dispatchEvent(new CustomEvent('WebChannelMessageToContent', {
            detail: JSON.stringify(payload)
          }));
        } catch (e) {}
      }

      function flattenLogin(data) {
        if (!data) return null;
        var email = data.email || '';
        var uid = data.uid || '';
        var sessionToken = data.sessionToken || data.session_token || '';
        var keyFetchToken = data.keyFetchToken || data.key_fetch_token || '';
        var unwrapBKey = data.unwrapBKey || data.unwrap_b_key || '';
        if (!email || !uid || !sessionToken || !keyFetchToken || !unwrapBKey) return null;
        return {
          command: 'etched:login',
          email: email,
          uid: uid,
          sessionToken: sessionToken,
          keyFetchToken: keyFetchToken,
          unwrapBKey: unwrapBKey
        };
      }

      function capture(data) {
        var flat = flattenLogin(data);
        if (!flat) return false;
        try { sessionStorage.setItem('etched.fxa.login', JSON.stringify(flat)); } catch (e) {}
        post(flat);
        return true;
      }

      function replay() {
        try {
          var raw = sessionStorage.getItem('etched.fxa.login');
          if (raw) post(JSON.parse(raw));
        } catch (e) {}
      }

      function handle(event) {
        var detail = event.detail;
        if (typeof detail === 'string') {
          try { detail = JSON.parse(detail); } catch (e) { return; }
        }
        if (!detail || detail.id !== 'account_updates' || !detail.message) return;
        var msg = detail.message;
        var command = msg.command || '';
        if (command === 'fxaccounts:fxa_status') {
          reply({
            command: command,
            messageId: msg.messageId,
            data: {
              signedInUser: null,
              clientId: (msg.data && msg.data.service) ? msg.data.service : 'sync',
              capabilities: {
                engines: ['addresses', 'creditcards'],
                choose_what_to_sync: false,
                pairing: false,
                multiService: false
              }
            }
          });
          replay();
          return;
        }
        if (command === 'fxaccounts:can_link_account') {
          reply({ command: command, messageId: msg.messageId, data: { ok: true } });
          return;
        }
        if (command === 'fxaccounts:login' || command === 'fxaccounts:verified' || command === 'fxaccounts:change_password' || command === 'fxaccount:change_password') {
          if (msg.data && msg.data.verified === false) {
            post({ command: 'etched:unverified' });
          }
          capture(msg.data);
        }
      }

      window.addEventListener('WebChannelMessageToChrome', handle);
      document.addEventListener('WebChannelMessageToChrome', handle);
      replay();

      function etchedHideSocial() {
        try {
          var buttons = document.querySelectorAll('button');
          for (var i = 0; i < buttons.length; i++) {
            var el = buttons[i];
            var label = (el.getAttribute('aria-label') || '').toLowerCase();
            var text = (el.innerText || el.textContent || '').toLowerCase();
            var html = (el.innerHTML || '').toLowerCase();
            var blob = (label + ' ' + text + ' ' + html).replace(/[\u200e\u200f\u2066-\u2069]/g, '');
            text = text.replace(/[\u200e\u200f\u2066-\u2069]/g, '');
            var social = /continue with apple|continue with google|sign in with apple|sign in with google/.test(blob);
            if (!social && /apple|google/.test(blob) && text.replace(/\s+/g, '') === '') social = true;
            var w = el.offsetWidth, h = el.offsetHeight;
            if (!social && w >= 52 && w <= 72 && h >= 52 && h <= 72) social = true;
            if (!social) continue;
            var parent = el.parentElement;
            try { el.remove(); } catch (err) {}
            if (parent && parent.children && parent.children.length === 0) {
              try { parent.remove(); } catch (err2) {}
            }
          }
        } catch (err) {}
      }
      window.__etchedHideSocial = etchedHideSocial;
      etchedHideSocial();
      var socialTicks = 0;
      var socialIv = setInterval(function() {
        etchedHideSocial();
        if (++socialTicks > 80) clearInterval(socialIv);
      }, 250);
      try {
        new MutationObserver(etchedHideSocial).observe(document.documentElement, {
          childList: true,
          subtree: true,
          attributes: true
        });
      } catch (err) {}

      function etchedHidePasskeys() {
        try {
          var nodes = document.querySelectorAll('button, a');
          for (var i = 0; i < nodes.length; i++) {
            var el = nodes[i];
            var text = (el.innerText || el.textContent || '').toLowerCase();
            var html = el.innerHTML || '';
            var passkey = /passkey/.test(text) ||
              html.indexOf('M5.625 9.063') >= 0 ||
              html.indexOf('M4.627 4.774') >= 0;
            if (!passkey) continue;
            var container = el.parentElement;
            var root = container ? container.parentElement : null;
            try { el.remove(); } catch (err) {}
            var removedContainer = false;
            if (container && container.children.length === 0) {
              try { container.remove(); removedContainer = true; } catch (err2) {}
            }
            if (removedContainer && root && root.querySelectorAll('button, a, input').length === 0) {
              try { root.remove(); } catch (err3) {}
            }
          }
          var lines = document.querySelectorAll('div.flex-1.h-px');
          for (var j = 0; j < lines.length; j++) {
            var divider = lines[j].parentElement;
            var box = divider ? divider.parentElement : null;
            if (!box || box.querySelector('button, a')) continue;
            try { divider.remove(); } catch (err4) {}
            if (box.children.length === 0) {
              try { box.remove(); } catch (err5) {}
            }
          }
        } catch (err) {}
      }
      window.__etchedHidePasskeys = etchedHidePasskeys;
      etchedHidePasskeys();
      var passkeyTicks = 0;
      var passkeyIv = setInterval(function() {
        etchedHidePasskeys();
        if (++passkeyTicks > 80) clearInterval(passkeyIv);
      }, 250);
      try {
        new MutationObserver(etchedHidePasskeys).observe(document.documentElement, {
          childList: true,
          subtree: true,
          attributes: true
        });
      } catch (err) {}
    })();
    """.trimIndent()

    fun replayJS(): String =
        "try { var r = sessionStorage.getItem('etched.fxa.login'); if (r && window.__etchedPost) { window.__etchedPost(JSON.parse(r)); } } catch (e) {} " +
            "try { window.__etchedHidePasskeys && window.__etchedHidePasskeys(); } catch (e) {} " +
            "try { window.__etchedHideSocial && window.__etchedHideSocial(); } catch (e) {}"

    /** Builds expiring `Set-Cookie` lines by name only (never reads or stores values). */
    fun expiringCookieLines(
        cookieHeader: String?,
        domains: List<String> = emptyList(),
    ): List<String> {
        val names = cookieHeader.orEmpty()
            .split(';')
            .mapNotNull { part -> part.substringBefore('=').trim().ifEmpty { null } }
            .distinct()
        return names.flatMap { name ->
            buildList {
                add("$name=; Max-Age=0; Path=/; Secure")
                domains.forEach { domain -> add("$name=; Max-Age=0; Path=/; Secure; Domain=$domain") }
            }
        }
    }

    /** Parses one nonce-validated message from the isolated auth bridge. */
    fun parseBridgeMessage(json: String, expectedNonce: String? = null): FxAWebLogin? {
        val body = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (expectedNonce != null && body.optString("enonce") != expectedNonce) return null
        val command = body.optString("command")
        if (command == "etched:unverified") return null
        if (command != "etched:login" &&
            command != "fxaccounts:login" &&
            command != "fxaccounts:verified" &&
            command != "fxaccounts:change_password" &&
            command != "fxaccount:change_password"
        ) {
            return null
        }
        val data = body.optJSONObject("data") ?: body
        fun str(key: String, altKey: String? = null): String? {
            if (data.has(key) && !data.isNull(key)) {
                val v = data.optString(key)
                if (v.isNotEmpty()) return v
            }
            if (altKey != null && data.has(altKey) && !data.isNull(altKey)) {
                val w = data.optString(altKey)
                if (w.isNotEmpty()) return w
            }
            return null
        }
        val email = str("email") ?: return null
        val uid = str("uid") ?: return null
        val session = str("sessionToken", "session_token") ?: return null
        val keyFetch = str("keyFetchToken", "key_fetch_token") ?: return null
        val unwrap = str("unwrapBKey", "unwrap_b_key") ?: return null
        return FxAWebLogin(email, uid, session, keyFetch, unwrap)
    }

    fun isUnverifiedHint(json: String, expectedNonce: String): Boolean {
        val body = runCatching { JSONObject(json) }.getOrNull() ?: return false
        return body.optString("enonce") == expectedNonce && body.optString("command") == "etched:unverified"
    }
}
