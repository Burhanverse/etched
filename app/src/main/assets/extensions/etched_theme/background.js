// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

let themePort = null;
let bottomProbeEnabled = true;
let retryAttempt = 0;
let retryTimer = null;
let pendingProbe = null;
const RETRY_DELAYS_MS = [100, 250, 600, 1200, 2500];

function scheduleReconnect() {
  if (themePort || retryTimer !== null) return;
  const delay = RETRY_DELAYS_MS[Math.min(retryAttempt, RETRY_DELAYS_MS.length - 1)];
  retryAttempt += 1;
  retryTimer = setTimeout(() => {
    retryTimer = null;
    connectNative();
  }, delay);
}

function sendProbePayload(payload) {
  pendingProbe = payload;
  if (!themePort) connectNative();
  if (!themePort) return;
  try {
    themePort.postMessage(payload);
    pendingProbe = null;
  } catch (_) {
    themePort = null;
    scheduleReconnect();
  }
}

function connectNative() {
  if (retryTimer !== null) {
    clearTimeout(retryTimer);
    retryTimer = null;
  }
  if (themePort) return;
  try {
    const port = browser.runtime.connectNative("etched_theme");
    themePort = port;
    port.onMessage.addListener((msg) => {
      retryAttempt = 0;
      if (!msg) return;
      if (msg.type === "bottom_probe_config") {
        bottomProbeEnabled = msg.enabled !== false;
        browser.tabs.query({}).then((tabs) => {
          (tabs || []).forEach((t) => {
            if (t && typeof t.id === "number" && t.url && /^https?:/.test(t.url)) {
              browser.tabs.sendMessage(
                t.id,
                { type: "bottom_probe_config", enabled: bottomProbeEnabled },
                { frameId: 0 },
              ).catch(() => {});
            }
          });
        }).catch(() => {});
        return;
      }
      if (msg.type !== "probe_now") return;
      browser.tabs.query({ active: true }).then((tabs) => {
        const list = (tabs || []).filter((t) => t.url && /^https?:/.test(t.url));
        const target = list[list.length - 1];
        if (target) {
          browser.tabs.sendMessage(
            target.id,
            { type: "probe_now", reason: msg.reason || "native_request" },
            { frameId: 0 },
          ).catch(() => {});
        }
      }).catch(() => {});
    });
    port.onDisconnect.addListener(() => {
      if (themePort === port) {
        themePort = null;
        scheduleReconnect();
      }
    });
    if (pendingProbe) {
      sendProbePayload(pendingProbe);
    }
  } catch (_) {
    themePort = null;
    scheduleReconnect();
  }
}

connectNative();

const lastMessageAt = new Map();
const MESSAGE_THROTTLE_MS = 80;

function allowProbeMessage(sender, msg) {
  if (!msg || typeof msg.type !== "string") return false;
  if (sender && typeof sender.frameId === "number" && sender.frameId !== 0) return false;
  const tabKey = `${sender && sender.tab && typeof sender.tab.id === "number" ? sender.tab.id : "global"}:${msg.type}`;
  const now = Date.now();
  const prev = lastMessageAt.get(tabKey) || 0;
  if (now - prev < MESSAGE_THROTTLE_MS) return false;
  lastMessageAt.set(tabKey, now);
  if (lastMessageAt.size > 64) {
    const oldest = lastMessageAt.keys().next().value;
    lastMessageAt.delete(oldest);
  }
  return true;
}

browser.runtime.onMessage.addListener((msg, sender) => {
  if (msg && msg.type === "query_bottom_probe_config") {
    return Promise.resolve({ enabled: bottomProbeEnabled });
  }
  if (!allowProbeMessage(sender, msg)) return;
  if (msg && msg.type === "bottom_bar_probe") {
    if (!bottomProbeEnabled) return;
    const tab = sender && sender.tab ? sender.tab : null;
    sendProbePayload({
      type: "bottom_bar_probe",
      url: (tab && tab.url) || msg.url || "",
      incognito: !!(tab && tab.incognito),
      tabActive: !!(tab && tab.active),
      conflict: !!msg.conflict,
      widthRatio: Number(msg.widthRatio) || 0,
      heightCssPx: Number(msg.heightCssPx) || 0,
      bottomGapCssPx: Number(msg.bottomGapCssPx),
      viewportWidthCssPx: Number(msg.viewportWidthCssPx) || 0,
      viewportHeightCssPx: Number(msg.viewportHeightCssPx) || 0,
      positionKind: msg.positionKind || "",
      isFullscreen: !!msg.isFullscreen,
      reason: msg.reason || "probe",
      interactiveChildren: Number(msg.interactiveChildren) || 0,
      opacity: Number(msg.opacity),
      role: msg.role || "",
      tagName: msg.tagName || "",
      candidateId: msg.candidateId || "",
      candidateKind: msg.candidateKind || "",
      isAnimating: !!msg.isAnimating,
      inIframe: !!msg.inIframe,
      debugLog: msg.debugLog || "",
    });
    return;
  }
  if (msg && msg.type === "favicon_candidates") {
    const tab = sender && sender.tab ? sender.tab : null;
    sendProbePayload({
      type: "favicon_candidates",
      url: (tab && tab.url) || msg.url || "",
      incognito: !!(tab && tab.incognito),
      tabActive: !!(tab && tab.active),
      candidates: Array.isArray(msg.candidates) ? msg.candidates.slice(0, 16) : [],
    });
    return;
  }
  if (!msg || msg.type !== "theme_probe") return;
  const tab = sender && sender.tab ? sender.tab : null;
  sendProbePayload({
    type: "theme_probe",
    url: (tab && tab.url) || msg.url || "",
    incognito: !!(tab && tab.incognito),
    tabActive: !!(tab && tab.active),
    metaColor: msg.metaColor || null,
    hasMeta: !!msg.hasMeta,
    headerBgColor: msg.headerBgColor || null,
    chromaticHeaderColor: msg.chromaticHeaderColor || null,
    rootBgColor: msg.rootBgColor || null,
    prefersDark: !!msg.prefersDark,
    reason: msg.reason || "probe",
  });
});
