// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

let blockedDomains = new Set();
let blockedPatterns = [];
let allowlistedHosts = new Set();
let autoconsentEnabled = true;
let nativePort = null;

function hostOf(url) {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
  } catch (_) {
    return "";
  }
}

function domainMatches(host, domainSet) {
  let cur = host;
  while (cur) {
    if (domainSet.has(cur)) return cur;
    const idx = cur.indexOf(".");
    if (idx < 0) break;
    cur = cur.slice(idx + 1);
  }
  return null;
}

function connectNative() {
  try {
    nativePort = browser.runtime.connectNative("etched_shield");
    nativePort.onMessage.addListener((msg) => {
      if (msg && msg.type === "reader") {
        // Reader view toggle for the active tab (see reader.js).
        browser.tabs.query({ active: true }).then((tabs) => {
          if (tabs[0]) browser.tabs.executeScript(tabs[0].id, { file: "reader.js" }).catch(() => {});
        });
        return;
      }
      if (!msg) return;
      if (msg.type === "autoconsent_config") {
        autoconsentEnabled = msg.enabled !== false;
        return;
      }
      if (msg.type === "rules_begin") {
        blockedDomains = new Set();
        blockedPatterns = Array.isArray(msg.patterns) ? msg.patterns : [];
        allowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
        return;
      }
      if (msg.type === "rules_chunk") {
        if (typeof msg.domains === "string" && msg.domains.length > 0) {
          const lines = msg.domains.split("\n");
          for (let i = 0; i < lines.length; i++) {
            const h = lines[i];
            if (h) blockedDomains.add(h);
          }
        }
        return;
      }
      if (msg.type !== "rules") return;
      blockedDomains = new Set(Array.isArray(msg.domains) ? msg.domains : []);
      blockedPatterns = Array.isArray(msg.patterns) ? msg.patterns : [];
      allowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
    });
  } catch (_) {
    nativePort = null;
  }
}

connectNative();

browser.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  if (!autoconsentEnabled || changeInfo.status !== "complete") return;
  const url = tab && typeof tab.url === "string" ? tab.url : "";
  if (!url.startsWith("http://") && !url.startsWith("https://")) return;
  const pageHost = hostOf(url);
  if (!pageHost || domainMatches(pageHost, allowlistedHosts)) return;
  browser.tabs.executeScript(tabId, {
    file: "autoconsent.js",
    allFrames: true,
    runAt: "document_idle",
  }).catch(() => {});
});

browser.webRequest.onBeforeRequest.addListener(
  (details) => {
    if (
      (details.url && details.url.startsWith("moz-extension:")) ||
      (details.originUrl && details.originUrl.startsWith("moz-extension:")) ||
      (details.documentUrl && details.documentUrl.startsWith("moz-extension:"))
    ) {
      return {};
    }
    if (details.type === "main_frame") return {};
    const pageHost = hostOf(details.originUrl || details.documentUrl || "");
    if (pageHost && domainMatches(pageHost, allowlistedHosts)) return {};

    const reqHost = hostOf(details.url);
    if (reqHost && domainMatches(reqHost, allowlistedHosts)) return {};

    // Never block first-party subresources by domain list alone
    let matchedRule = null;
    if (reqHost && reqHost !== pageHost) {
      const hit = domainMatches(reqHost, blockedDomains);
      if (hit) matchedRule = "||" + hit + "^";
    }
    if (!matchedRule && reqHost && reqHost !== pageHost) {
      const lower = (details.url || "").toLowerCase();
      for (let i = 0; i < blockedPatterns.length; i++) {
        if (lower.includes(blockedPatterns[i])) {
          matchedRule = blockedPatterns[i];
          break;
        }
      }
    }

    if (matchedRule) {
      if (nativePort) {
        try {
          nativePort.postMessage({
            type: "blocked",
            url: details.url,
            host: reqHost || pageHost,
            rule: matchedRule,
            category: matchedRule.startsWith("||") ? "AD" : "TRACKER"
          });
        } catch (_) {}
      }
      return { cancel: true };
    }
    return {};
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);
