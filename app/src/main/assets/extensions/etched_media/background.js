let mediaPort = null;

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

function connectMediaNative() {
  try {
    mediaPort = browser.runtime.connectNative("etched_media");
    mediaPort.onMessage.addListener((msg) => {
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
      if (expected) {
        browser.tabs.query({ active: true }).then((tabs) => {
          if (tabs[0]) sendPipToTab(tabs[0].id, true);
        }).catch(() => {});
      } else {
        browser.tabs.query({}).then((tabs) => {
          for (const t of tabs) {
            sendPipToTab(t.id, false);
          }
        }).catch(() => {});
      }
    });
    mediaPort.onDisconnect.addListener(() => {
      mediaPort = null;
    });
  } catch (_) {
    mediaPort = null;
  }
}

connectMediaNative();
