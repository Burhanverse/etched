let themePort = null;

function connectNative() {
  try {
    themePort = browser.runtime.connectNative("etched_theme");
    themePort.onMessage.addListener((msg) => {
      if (!msg || msg.type !== "probe_now") return;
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
    themePort.onDisconnect.addListener(() => {
      themePort = null;
    });
  } catch (_) {
    themePort = null;
  }
}

connectNative();

browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg || msg.type !== "theme_probe") return;
  if (!themePort) connectNative();
  if (!themePort) return;
  const tab = sender && sender.tab ? sender.tab : null;
  try {
    themePort.postMessage({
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
  } catch (_) {}
});
