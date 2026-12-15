let mediaPort = null;
let connectRetryTimer = null;
let retryAttempt = 0;
let lastPipExpected = false;
const RETRY_DELAYS_MS = [100, 250, 600, 1200, 2500];

function reportMeta(res) {
  if (!mediaPort || !res || !res.prepared) return;
  try {
    mediaPort.postMessage({
      type: "pip_video_meta",
      videoWidth: Number(res.videoWidth) || 0,
      videoHeight: Number(res.videoHeight) || 0
    });
  } catch (_) {}
}

function sendPipToTab(tabId, expected) {
  browser.tabs.sendMessage(tabId, { type: "pip_video", expected }).then(
    (res) => {
      if (expected) reportMeta(res);
    },
    () => {
      if (!expected) return;
      browser.tabs.executeScript(tabId, { file: "pip_video.js" })
        .then(() => browser.tabs.sendMessage(tabId, { type: "pip_video", expected: true }))
        .then((res) => reportMeta(res))
        .catch(() => {});
    }
  );
}

function sendPipToActiveWebTab(expected) {
  browser.tabs.query({ active: true }).then((tabs) => {
    const webTabs = (tabs || []).filter((t) => t.url && !t.url.startsWith("moz-extension://"));
    const target = webTabs[0] || (tabs && tabs[0]);
    if (target) {
      sendPipToTab(target.id, expected);
      return;
    }
    return browser.tabs.query({}).then((all) => {
      const fallback = (all || []).find((t) => t.active && t.url && !t.url.startsWith("moz-extension://"))
        || (all || []).find((t) => t.url && /^https?:/.test(t.url));
      if (fallback) sendPipToTab(fallback.id, expected);
    });
  }).catch(() => {});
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
            browser.tabs.sendMessage(t.id, { type: "pip_control", action }).catch(() => {});
          }
        }).catch(() => {});
        return;
      }
      if (msg.type !== "pip_video") return;
      const expected = !!msg.expected;
      lastPipExpected = expected;
      if (expected) {
        sendPipToActiveWebTab(true);
      } else {
        browser.tabs.query({}).then((tabs) => {
          for (const t of tabs) {
            sendPipToTab(t.id, false);
          }
        }).catch(() => {});
      }
    });
    port.onDisconnect.addListener(() => {
      if (mediaPort === port) {
        mediaPort = null;
        if (lastPipExpected) {
          lastPipExpected = false;
          browser.tabs.query({}).then((tabs) => {
            for (const t of tabs) sendPipToTab(t.id, false);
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

connectMediaNative();
