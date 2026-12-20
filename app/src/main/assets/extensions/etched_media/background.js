// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

let mediaPort = null;
let connectRetryTimer = null;
let retryAttempt = 0;
let lastPipExpected = false;
let lastVideoTabId = null;
const RETRY_DELAYS_MS = [100, 250, 600, 1200, 2500];

function reportAck(req, res) {
  if (!mediaPort || !req) return;
  try {
    mediaPort.postMessage({
      type: "pip_video_ack",
      requestId: Number(req.requestId) || 0,
      nonce: typeof req.nonce === "string" ? req.nonce : "",
      navigationGeneration: Number(req.navigationGeneration) || 0,
      expected: !!req.expected,
      prepared: !!(res && res.prepared),
      videoWidth: Number(res && res.videoWidth) || 0,
      videoHeight: Number(res && res.videoHeight) || 0
    });
  } catch (_) {}
}

function buildPayload(req, expectedOverride) {
  return {
    type: "pip_video",
    requestId: Number(req.requestId) || 0,
    nonce: typeof req.nonce === "string" ? req.nonce : "",
    navigationGeneration: Number(req.navigationGeneration) || 0,
    expected: typeof expectedOverride === "boolean" ? expectedOverride : !!req.expected
  };
}

function sendPipToTab(tabId, req, shouldAck) {
  const payload = buildPayload(req);
  browser.tabs.sendMessage(tabId, payload, { frameId: 0 }).then(
    (res) => {
      if (shouldAck) reportAck(req, res || { prepared: !!req.expected });
    },
    () => {
      if (!req.expected) {
        if (shouldAck) reportAck(req, { prepared: false });
        return;
      }
      browser.tabs.executeScript(tabId, { file: "pip_video.js", allFrames: false })
        .then(() => browser.tabs.sendMessage(tabId, payload, { frameId: 0 }))
        .then((res) => {
          if (shouldAck) reportAck(req, res || { prepared: true });
        })
        .catch(() => {
          if (shouldAck) reportAck(req, { prepared: false });
        });
    }
  );
}

function selectActiveWebTab(tabs) {
  const httpTabs = (tabs || []).filter((t) => t.url && /^https?:/.test(t.url));
  if (lastVideoTabId !== null) {
    const known = httpTabs.find((t) => t.id === lastVideoTabId);
    if (known) return known;
  }
  return httpTabs.find((t) => t.active)
    || httpTabs[0]
    || (tabs || []).find((t) => t.active && t.url && !t.url.startsWith("moz-extension://"))
    || (tabs && tabs[0])
    || null;
}

function sendPipToActiveWebTab(req) {
  browser.tabs.query({}).then((all) => {
    const httpTabs = (all || []).filter((t) => t.url && /^https?:/.test(t.url));
    const known = lastVideoTabId !== null ? httpTabs.find((t) => t.id === lastVideoTabId) : null;
    const activeHttp = httpTabs.filter((t) => t.active);
    const target = known
      || (activeHttp.length ? activeHttp[activeHttp.length - 1] : null)
      || (httpTabs.length ? httpTabs[httpTabs.length - 1] : null)
      || selectActiveWebTab(all);
    if (target) {
      sendPipToTab(target.id, req, true);
    } else {
      reportAck(req, { prepared: false });
    }
  }).catch(() => {
    reportAck(req, { prepared: false });
  });
}

function restoreAllTabs(req) {
  browser.tabs.query({}).then((tabs) => {
    const webTabs = (tabs || []).filter((t) => t.url && !t.url.startsWith("moz-extension://"));
    if (!webTabs.length) {
      reportAck(req, { prepared: false });
      return;
    }
    const activeTab = selectActiveWebTab(webTabs);
    for (const t of webTabs) {
      sendPipToTab(t.id, req, activeTab ? t.id === activeTab.id : false);
    }
  }).catch(() => {
    reportAck(req, { prepared: false });
  });
}

function scheduleReconnect() {
  if (mediaPort || connectRetryTimer !== null) return;
  const delay = RETRY_DELAYS_MS[Math.min(retryAttempt, RETRY_DELAYS_MS.length - 1)];
  retryAttempt += 1;
  connectRetryTimer = setTimeout(() => {
    connectRetryTimer = null;
    connectMediaNative();
  }, delay);
}

function connectMediaNative() {
  if (connectRetryTimer !== null) {
    clearTimeout(connectRetryTimer);
    connectRetryTimer = null;
  }
  if (mediaPort) return;
  try {
    const port = browser.runtime.connectNative("etched_media");
    mediaPort = port;
    port.onMessage.addListener((msg) => {
      retryAttempt = 0;
      if (!msg) return;
      if (msg.type === "pip_control") {
        const action = msg.action;
        browser.tabs.query({}).then((tabs) => {
          for (const t of tabs) {
            browser.tabs.sendMessage(t.id, { type: "pip_control", action }, { frameId: 0 }).catch(() => {});
          }
        }).catch(() => {});
        return;
      }
      if (msg.type !== "pip_video") return;
      const expected = !!msg.expected;
      lastPipExpected = expected;
      if (expected) {
        sendPipToActiveWebTab(msg);
      } else {
        restoreAllTabs(msg);
      }
    });
    port.onDisconnect.addListener(() => {
      if (mediaPort === port) {
        mediaPort = null;
        if (lastPipExpected) {
          lastPipExpected = false;
          browser.tabs.query({}).then((tabs) => {
            for (const t of tabs) {
              browser.tabs.sendMessage(
                t.id,
                { type: "pip_video", requestId: 0, nonce: "", navigationGeneration: 0, expected: false },
                { frameId: 0 }
              ).catch(() => {});
            }
          }).catch(() => {});
        }
        scheduleReconnect();
      }
    });
  } catch (_) {
    mediaPort = null;
    scheduleReconnect();
  }
}

let lastPipMetaAt = 0;

browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg || msg.type !== "pip_video_meta") return undefined;
  if (!sender || (typeof sender.frameId === "number" && sender.frameId !== 0)) return undefined;
  const now = Date.now();
  if (now - lastPipMetaAt < 80) return undefined;
  lastPipMetaAt = now;
  if (sender.tab && typeof sender.tab.id === "number") {
    lastVideoTabId = sender.tab.id;
  }
  const w = Number(msg.videoWidth) || 0;
  const h = Number(msg.videoHeight) || 0;
  if (w > 0 && h > 0 && mediaPort) {
    try {
      mediaPort.postMessage({
        type: "pip_video_meta",
        videoWidth: w,
        videoHeight: h
      });
    } catch (_) {}
  }
  return undefined;
});

connectMediaNative();
