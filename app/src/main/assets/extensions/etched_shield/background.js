// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

let blockedDomains = new Set();
let blockedPatterns = [];
let allowlistedHosts = new Set();
let autoconsentEnabled = true;
let cosmeticEnabled = true;
let nativePort = null;
let cosmeticReqSeq = 1;
const pendingCosmeticRequests = new Map();
const autoconsentInjectedUrls = new Map();

function hostOf(url) {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
  } catch (_) {
    return "";
  }
}

function hostPortOf(url) {
  try {
    return new URL(url).host.toLowerCase().replace(/^www\./, "");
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

function isAllowlistedUrl(url) {
  const hp = hostPortOf(url);
  if (hp && allowlistedHosts.has(hp)) return true;
  const h = hostOf(url);
  return !!(h && domainMatches(h, allowlistedHosts));
}

function resolvePendingCosmetic(requestId, payload) {
  const pending = pendingCosmeticRequests.get(requestId);
  if (!pending) return;
  pendingCosmeticRequests.delete(requestId);
  clearTimeout(pending.timer);
  try {
    pending.sendResponse(payload);
  } catch (_) {}
}

function failAllPendingCosmetics() {
  for (const [reqId, pending] of pendingCosmeticRequests.entries()) {
    clearTimeout(pending.timer);
    try {
      pending.sendResponse({ enabled: false });
    } catch (_) {}
    pendingCosmeticRequests.delete(reqId);
  }
}

function notifyTabsCosmeticClear() {
  if (!browser.tabs || !browser.tabs.query) return;
  browser.tabs.query({}).then((tabs) => {
    for (let i = 0; i < tabs.length; i++) {
      const t = tabs[i];
      if (!t || typeof t.id !== "number") continue;
      if (!cosmeticEnabled || (t.url && isAllowlistedUrl(t.url))) {
        browser.tabs.sendMessage(t.id, { type: "etched_cosmetic_clear" }).catch(() => {});
      }
    }
  }).catch(() => {});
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
      if (msg.type === "cosmetic_config") {
        cosmeticEnabled = msg.enabled !== false;
        if (!cosmeticEnabled) notifyTabsCosmeticClear();
        return;
      }
      if (msg.type === "cosmetic_rules") {
        resolvePendingCosmetic(msg.requestId, {
          enabled: cosmeticEnabled,
          css: typeof msg.css === "string" ? msg.css : "",
          procedural: typeof msg.procedural === "string" ? msg.procedural : "",
        });
        return;
      }
      if (msg.type === "rules_begin") {
        blockedDomains = new Set();
        blockedPatterns = Array.isArray(msg.patterns) ? msg.patterns : [];
        allowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
        notifyTabsCosmeticClear();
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
      notifyTabsCosmeticClear();
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
      failAllPendingCosmetics();
    });
  } catch (_) {
    nativePort = null;
  }
}

connectNative();

browser.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg || typeof msg !== "object") return false;
  if (msg.type === "etched_cosmetic_request") {
    const tabUrl = (sender && sender.tab && typeof sender.tab.url === "string" && sender.tab.url)
      ? sender.tab.url
      : (typeof msg.url === "string" ? msg.url : "");
    if (!cosmeticEnabled || !nativePort || !tabUrl || isAllowlistedUrl(tabUrl)) {
      sendResponse({ enabled: false });
      return false;
    }
    const host = hostOf(tabUrl);
    const hostPort = hostPortOf(tabUrl);
    if (!host) {
      sendResponse({ enabled: false });
      return false;
    }
    const requestId = cosmeticReqSeq++;
    const timer = setTimeout(() => {
      resolvePendingCosmetic(requestId, { enabled: false });
    }, 1500);
    pendingCosmeticRequests.set(requestId, { sendResponse, timer });
    try {
      nativePort.postMessage({
        type: "cosmetic_query",
        requestId: requestId,
        tabId: sender && sender.tab && typeof sender.tab.id === "number" ? sender.tab.id : -1,
        frameId: sender && typeof sender.frameId === "number" ? sender.frameId : 0,
        host: host,
        hostPort: hostPort,
      });
    } catch (_) {
      resolvePendingCosmetic(requestId, { enabled: false });
      return false;
    }
    return true;
  }
  if (msg.type === "autoconsent_acted") {
    if (nativePort) {
      try {
        nativePort.postMessage({
          type: "autoconsent_acted",
          cmp: typeof msg.cmp === "string" ? msg.cmp : "",
          method: typeof msg.method === "string" ? msg.method : "",
        });
      } catch (_) {}
    }
    return false;
  }
  return false;
});

browser.tabs.onRemoved.addListener((tabId) => {
  autoconsentInjectedUrls.delete(tabId);
});

browser.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  const url = tab && typeof tab.url === "string" ? tab.url : "";
  if (!url.startsWith("http://") && !url.startsWith("https://")) return;
  if (changeInfo.status === "loading") {
    autoconsentInjectedUrls.delete(tabId);
    return;
  }
  if (!autoconsentEnabled || changeInfo.status !== "complete") return;
  if (isAllowlistedUrl(url)) return;
  if (autoconsentInjectedUrls.get(tabId) === url) return;
  autoconsentInjectedUrls.set(tabId, url);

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
    const pageUrl = details.originUrl || details.documentUrl || "";
    if (pageUrl && isAllowlistedUrl(pageUrl)) return {};
    if (details.url && isAllowlistedUrl(details.url)) return {};

    const pageHost = hostOf(pageUrl);
    const reqHost = hostOf(details.url);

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
