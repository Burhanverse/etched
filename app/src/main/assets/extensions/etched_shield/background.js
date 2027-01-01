// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

let blockedDomains = new Set();
let blockedPatterns = [];
let allowlistedHosts = new Set();
let profileAllowlistedHosts = new Set();
let privateAllowlistedHosts = new Set();
let autoconsentEnabled = true;
let cookieBannerMode = "decline";
let cookieBannerSitesOff = new Set();
let privateCookieBannerSitesOff = new Set();
let cosmeticEnabled = true;
let nativePort = null;
let cosmeticReqSeq = 1;
const pendingCosmeticRequests = new Map();
const autoconsentInjectedUrls = new Map();
const autoconsentInjectedFrames = new Map();
const CMP_FRAME_PROBE_CODE = `(function(){if(window.top===window||window.__etchedCmpProbed)return;window.__etchedCmpProbed=1;var h=(location.hostname||"").toLowerCase();var rx=/(^|[.-])(cmp\\d*|cmp-cdn|cp|consent|sp|sourcepoint|privacy|cookies?|gdpr|onetrust|cookiebot|didomi|quantcast|trustarc|usercentrics|klaro|axeptio|tcf|iubenda|termly|civic)[.-]/i;var hit=rx.test(h);if(!hit&&document.body){hit=!!document.querySelector('[id*="sp_message"],[id*="consent"],[class*="consent"],[id*="cookie"],[class*="cookie"],[id*="onetrust"],[id*="CybotCookiebot"]');}if(hit){try{browser.runtime.sendMessage({type:"autoconsent_cmp_frame",url:location.href}).catch(function(){});}catch(_){}}})();`;

function isCookieBannerOffUrl(url, incognito) {
  const scoped = incognito ? privateCookieBannerSitesOff : cookieBannerSitesOff;
  const h = hostOf(url);
  return !!(h && domainMatches(h, scoped));
}

function cookieModePrelude(mode) {
  const safeMode = mode === "accept" ? "accept" : "decline";
  return `(function(){try{window.etchedCookieMode="${safeMode}";if(!window.__etchedBannerClickWired){window.__etchedBannerClickWired=true;var reported=false;["pointerdown","touchstart","mousedown","keydown"].forEach(function(t){window.addEventListener(t,function(ev){if(!ev.isTrusted||!reported)return;reported=false;try{browser.runtime.sendMessage({type:"cookie_banner_click",event:"input",url:location.href}).catch(function(){});}catch(_){}},true);});var nativeClick=HTMLElement.prototype.click;HTMLElement.prototype.click=function(){if(arguments[0]===window.__etchedClickSentinel){reported=true;try{browser.runtime.sendMessage({type:"cookie_banner_click",event:"click",url:location.href}).catch(function(){});}catch(_){}}return nativeClick.apply(this,arguments);};}}catch(_){}})();var etchedCookieMode="${safeMode}";`;
}

function maybeInjectAutoconsent(tabId, tab) {
  if (!autoconsentEnabled || cookieBannerMode === "off" || !tab || tab.status !== "complete") return;
  if (!tab.active) return;
  const url = typeof tab.url === "string" ? tab.url : "";
  if (!url.startsWith("http://") && !url.startsWith("https://")) return;
  if (isAllowlistedUrl(url, !!tab.incognito) || isCookieBannerOffUrl(url, !!tab.incognito)) return;
  if (autoconsentInjectedUrls.get(tabId) === url) return;
  autoconsentInjectedUrls.set(tabId, url);
  autoconsentInjectedFrames.set(tabId, new Set([0]));

  browser.tabs.executeScript(tabId, {
    code: cookieModePrelude(cookieBannerMode),
    allFrames: false,
    runAt: "document_idle",
  }).then(() => browser.tabs.executeScript(tabId, {
    file: "autoconsent.js",
    allFrames: false,
    runAt: "document_idle",
  })).catch(() => {});
  browser.tabs.executeScript(tabId, {
    code: CMP_FRAME_PROBE_CODE,
    allFrames: true,
    runAt: "document_idle",
  }).catch(() => {});
}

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

function isAllowlistedUrl(url, incognito) {
  const scoped = incognito ? privateAllowlistedHosts : profileAllowlistedHosts;
  const hp = hostPortOf(url);
  if (hp && (allowlistedHosts.has(hp) || scoped.has(hp))) return true;
  const h = hostOf(url);
  return !!(h && (domainMatches(h, allowlistedHosts) || domainMatches(h, scoped)));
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
      if (!cosmeticEnabled || (t.url && isAllowlistedUrl(t.url, !!t.incognito))) {
        browser.tabs.sendMessage(t.id, { type: "etched_cosmetic_clear" }).catch(() => {});
      }
    }
  }).catch(() => {});
}

function resolveCookieStoreId(msg) {
  if (msg.isPrivate) return Promise.resolve("firefox-private");
  if (!browser.tabs || !browser.tabs.query) {
    return Promise.resolve(msg.isDefaultProfile ? "firefox-default" : null);
  }
  return browser.tabs.query({ active: true }).then((tabs) => {
    const exact = tabs.find((t) => t && !t.incognito && t.url === msg.url && t.cookieStoreId);
    if (exact) return exact.cookieStoreId;
    const activeNormal = tabs.find((t) => t && !t.incognito && t.active && t.cookieStoreId);
    if (msg.isDefaultProfile) {
      return (activeNormal && activeNormal.cookieStoreId === "firefox-default") ? "firefox-default" : "firefox-default";
    }
    if (activeNormal && activeNormal.cookieStoreId && activeNormal.cookieStoreId !== "firefox-default") {
      return activeNormal.cookieStoreId;
    }
    return null;
  }).catch(() => (msg.isDefaultProfile ? "firefox-default" : null));
}

function handleSiteCookieMessage(msg) {
  const reqId = msg.requestId;
  const reply = (payload) => {
    if (!nativePort) return;
    try {
      nativePort.postMessage(Object.assign({ type: "cookies_result", requestId: reqId }, payload));
    } catch (_) {}
  };
  const url = typeof msg.url === "string" ? msg.url : "";
  if (!browser.cookies || (!url.startsWith("http://") && !url.startsWith("https://"))) {
    reply({ ok: false, cookies: [] });
    return;
  }
  resolveCookieStoreId(msg).then((storeId) => {
    if (!storeId) {
      reply({ ok: false, cookies: [] });
      return;
    }
    if (msg.type === "cookies_list") {
      return browser.cookies.getAll({ url: url, storeId: storeId }).then((list) => {
        const out = (list || []).map((c) => ({
          name: String(c.name || ""),
          value: String(c.value || ""),
          domain: String(c.domain || ""),
          path: String(c.path || "/"),
          secure: !!c.secure,
          httpOnly: !!c.httpOnly,
          hostOnly: !!c.hostOnly,
          exp: typeof c.expirationDate === "number" ? Math.floor(c.expirationDate) : 0,
          storeId: String(c.storeId || storeId),
        }));
        reply({ ok: true, cookies: out });
      });
    }
    if (msg.type === "cookies_delete") {
      const targetStore = (typeof msg.storeId === "string" && msg.storeId) ? msg.storeId : storeId;
      if (targetStore !== storeId) {
        reply({ ok: false, deleted: 0 });
        return;
      }
      return browser.cookies.remove({
        url: String(msg.removalUrl || url),
        name: String(msg.name || ""),
        storeId: storeId,
      }).then((removed) => {
        reply({ ok: !!removed, deleted: removed ? 1 : 0 });
      });
    }
    if (msg.type === "cookies_delete_all") {
      return browser.cookies.getAll({ url: url, storeId: storeId }).then((list) => {
        const items = list || [];
        return Promise.all(items.map((c) => {
          const dom = String(c.domain || "").replace(/^\./, "");
          const scheme = c.secure ? "https" : (url.startsWith("https://") ? "https" : "http");
          const path = String(c.path || "/");
          const rmUrl = dom ? `${scheme}://${dom}${path.startsWith("/") ? path : "/" + path}` : url;
          return browser.cookies.remove({ url: rmUrl, name: String(c.name || ""), storeId: storeId }).catch(() => null);
        })).then((res) => {
          const deleted = res.filter(Boolean).length;
          reply({ ok: true, deleted: deleted });
        });
      });
    }
  }).catch(() => reply({ ok: false, cookies: [], deleted: 0 }));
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
      if (msg.type === "cookies_list" || msg.type === "cookies_delete" || msg.type === "cookies_delete_all") {
        handleSiteCookieMessage(msg);
        return;
      }
      if (msg.type === "autoconsent_config") {
        if (typeof msg.mode === "string") {
          cookieBannerMode = (msg.mode === "accept" || msg.mode === "off") ? msg.mode : "decline";
          autoconsentEnabled = cookieBannerMode !== "off";
        } else {
          autoconsentEnabled = msg.enabled !== false;
          cookieBannerMode = autoconsentEnabled ? "decline" : "off";
        }
        if (Array.isArray(msg.sitesOff)) {
          cookieBannerSitesOff = new Set(msg.sitesOff);
        }
        if (Array.isArray(msg.privateSitesOff)) {
          privateCookieBannerSitesOff = new Set(msg.privateSitesOff);
        }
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
      if (msg.type === "profile_allowlist") {
        profileAllowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
        notifyTabsCosmeticClear();
        return;
      }
      if (msg.type === "private_allowlist") {
        privateAllowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
        notifyTabsCosmeticClear();
        return;
      }
      if (msg.type === "rules_begin") {
        blockedDomains = new Set();
        blockedPatterns = Array.isArray(msg.patterns) ? msg.patterns : [];
        allowlistedHosts = new Set(Array.isArray(msg.allowlist) ? msg.allowlist : []);
        if (Array.isArray(msg.profileAllowlist)) {
          profileAllowlistedHosts = new Set(msg.profileAllowlist);
        }
        if (Array.isArray(msg.privateAllowlist)) {
          privateAllowlistedHosts = new Set(msg.privateAllowlist);
        }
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
    const isIncognito = !!(sender && sender.tab && sender.tab.incognito);
    if (!cosmeticEnabled || !nativePort || !tabUrl || isAllowlistedUrl(tabUrl, isIncognito)) {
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
        incognito: isIncognito,
        pageUrl: tabUrl,
        host: host,
        hostPort: hostPort,
      });
    } catch (_) {
      resolvePendingCosmetic(requestId, { enabled: false });
      return false;
    }
    return true;
  }
  if (msg.type === "autoconsent_cmp_frame") {
    const tab = sender && sender.tab ? sender.tab : null;
    const frameId = sender && typeof sender.frameId === "number" ? sender.frameId : 0;
    if (!autoconsentEnabled || cookieBannerMode === "off" || !tab || frameId <= 0) return false;
    const tabUrl = typeof tab.url === "string" ? tab.url : "";
    if (!tabUrl.startsWith("http://") && !tabUrl.startsWith("https://")) return false;
    if (isAllowlistedUrl(tabUrl, !!tab.incognito) || isCookieBannerOffUrl(tabUrl, !!tab.incognito)) return false;
    let frameSet = autoconsentInjectedFrames.get(tab.id);
    if (!frameSet) {
      frameSet = new Set();
      autoconsentInjectedFrames.set(tab.id, frameSet);
    }
    if (frameSet.has(frameId)) return false;
    frameSet.add(frameId);
    browser.tabs.executeScript(tab.id, {
      code: cookieModePrelude(cookieBannerMode),
      frameId: frameId,
      runAt: "document_idle",
    }).then(() => browser.tabs.executeScript(tab.id, {
      file: "autoconsent.js",
      frameId: frameId,
      runAt: "document_idle",
    })).catch(() => {});
    return false;
  }
  if (msg.type === "cookie_banner_click") {
    if (nativePort) {
      try {
        nativePort.postMessage({
          type: "cookie_banner_click",
          event: msg.event === "click" ? "click" : "input",
          url: (sender && typeof sender.url === "string" && sender.url) || (typeof msg.url === "string" ? msg.url : ""),
        });
      } catch (_) {}
    }
    return false;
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
  autoconsentInjectedFrames.delete(tabId);
});

if (browser.tabs && browser.tabs.onActivated) {
  browser.tabs.onActivated.addListener((activeInfo) => {
    if (!activeInfo || typeof activeInfo.tabId !== "number") return;
    browser.tabs.get(activeInfo.tabId).then((tab) => {
      maybeInjectAutoconsent(activeInfo.tabId, tab);
    }).catch(() => {});
  });
}

browser.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  const url = tab && typeof tab.url === "string" ? tab.url : "";
  if (!url.startsWith("http://") && !url.startsWith("https://")) return;
  if (changeInfo.status === "loading") {
    autoconsentInjectedUrls.delete(tabId);
    autoconsentInjectedFrames.delete(tabId);
    return;
  }
  if (changeInfo.status !== "complete") return;
  maybeInjectAutoconsent(tabId, tab);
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
    const topFrameUrl = (details.frameAncestors && details.frameAncestors.length > 0)
      ? (details.frameAncestors[details.frameAncestors.length - 1].url || "")
      : "";
    const pageUrl = topFrameUrl || details.documentUrl || details.originUrl || "";
    const isIncognito = !!details.incognito;
    if (pageUrl && isAllowlistedUrl(pageUrl, isIncognito)) return {};
    if (details.url && isAllowlistedUrl(details.url, isIncognito)) return {};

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
            pageUrl: pageUrl,
            tabId: typeof details.tabId === "number" ? details.tabId : -1,
            incognito: isIncognito,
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
