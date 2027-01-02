// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

let devToolsEnabled = false;
let devToolsNetWired = false;
const dtNetPending = new Map();
const DT_MAX_NET_PENDING = 500;
let nativePort = null;

const DT_NET_TYPES = {
  main_frame: "document", sub_frame: "frame", stylesheet: "stylesheet", script: "script",
  image: "image", imageset: "image", font: "font", media: "media",
  xmlhttprequest: "xhr", websocket: "websocket", beacon: "beacon", ping: "ping",
};

function dtIsWebUrl(u) {
  return typeof u === "string" && (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("ws://") || u.startsWith("wss://"));
}

function dtWanted(d) {
  if (!devToolsEnabled || !d || d.tabId < 0 || !dtIsWebUrl(d.url)) return false;
  if ((d.originUrl && d.originUrl.startsWith("moz-extension:")) || (d.documentUrl && d.documentUrl.startsWith("moz-extension:"))) return false;
  return true;
}

function dtPairs(list) {
  if (!Array.isArray(list)) return [];
  return list.slice(0, 64).map((h) => [String(h.name || "").slice(0, 128), String(h.value === undefined ? "" : h.value).slice(0, 1024)]);
}

function dtLength(headers) {
  let len = -1;
  if (Array.isArray(headers)) {
    for (let i = 0; i < headers.length; i++) {
      if (String(headers[i].name || "").toLowerCase() === "content-length") {
        len = parseInt(headers[i].value, 10);
        break;
      }
    }
  }
  return isNaN(len) ? -1 : len;
}

function dtPageUrl(d) {
  if (d.type === "main_frame") return d.url || "";
  if (d.frameAncestors && d.frameAncestors.length > 0) return d.frameAncestors[d.frameAncestors.length - 1].url || "";
  return d.documentUrl || d.originUrl || "";
}

function dtReport(d, entry, error) {
  if (!devToolsEnabled || !nativePort) return;
  try {
    nativePort.postMessage({
      type: "devtools_net",
      tabId: d.tabId,
      pageUrl: dtPageUrl(d),
      incognito: !!d.incognito,
      nav: d.type === "main_frame",
      u: String(d.url || "").slice(0, 2048),
      mt: String(d.method || "GET").slice(0, 16),
      t: DT_NET_TYPES[d.type] || "other",
      st: d.statusCode || entry.st || 0,
      stx: String(entry.stx || "").slice(0, 128),
      ms: Math.max(0, Math.round((d.timeStamp || 0) - entry.t)),
      sz: entry.sz,
      cache: !!d.fromCache,
      err: String(error || "").slice(0, 256),
      rq: entry.rq,
      rs: entry.rs,
    });
  } catch (_) {}
}

function dtOnBeforeRequest(d) {
  if (!dtWanted(d)) return;
  if (dtNetPending.size >= DT_MAX_NET_PENDING) dtNetPending.delete(dtNetPending.keys().next().value);
  dtNetPending.set(d.requestId, { t: d.timeStamp || Date.now(), st: 0, stx: "", sz: -1, rq: [], rs: [] });
}

function dtOnSendHeaders(d) {
  const entry = dtNetPending.get(d.requestId);
  if (entry) entry.rq = dtPairs(d.requestHeaders);
}

function dtOnHeadersReceived(d) {
  const entry = dtNetPending.get(d.requestId);
  if (!entry) return;
  entry.st = d.statusCode || 0;
  entry.stx = d.statusLine || "";
  entry.rs = dtPairs(d.responseHeaders);
  entry.sz = dtLength(d.responseHeaders);
}

function dtOnBeforeRedirect(d) {
  const entry = dtNetPending.get(d.requestId);
  if (!entry) return;
  dtReport(d, entry, "");
  dtNetPending.set(d.requestId, { t: d.timeStamp || Date.now(), st: 0, stx: "", sz: -1, rq: [], rs: [] });
}

function dtOnCompleted(d) {
  const entry = dtNetPending.get(d.requestId);
  if (!entry) return;
  dtNetPending.delete(d.requestId);
  dtReport(d, entry, "");
}

function dtOnErrorOccurred(d) {
  const entry = dtNetPending.get(d.requestId);
  if (!entry) return;
  dtNetPending.delete(d.requestId);
  if (d.error === "NS_BINDING_ABORTED") return;
  dtReport(d, entry, d.error || "error");
}

function setDevToolsEnabled(enabled) {
  devToolsEnabled = !!enabled;
  if (devToolsEnabled && !devToolsNetWired) {
    devToolsNetWired = true;
    browser.webRequest.onBeforeRequest.addListener(dtOnBeforeRequest, { urls: ["<all_urls>"] });
    browser.webRequest.onSendHeaders.addListener(dtOnSendHeaders, { urls: ["<all_urls>"] }, ["requestHeaders"]);
    browser.webRequest.onHeadersReceived.addListener(dtOnHeadersReceived, { urls: ["<all_urls>"] }, ["responseHeaders"]);
    browser.webRequest.onBeforeRedirect.addListener(dtOnBeforeRedirect, { urls: ["<all_urls>"] });
    browser.webRequest.onCompleted.addListener(dtOnCompleted, { urls: ["<all_urls>"] });
    browser.webRequest.onErrorOccurred.addListener(dtOnErrorOccurred, { urls: ["<all_urls>"] });
  } else if (!devToolsEnabled && devToolsNetWired) {
    devToolsNetWired = false;
    dtNetPending.clear();
    try { browser.webRequest.onBeforeRequest.removeListener(dtOnBeforeRequest); } catch (_) {}
    try { browser.webRequest.onSendHeaders.removeListener(dtOnSendHeaders); } catch (_) {}
    try { browser.webRequest.onHeadersReceived.removeListener(dtOnHeadersReceived); } catch (_) {}
    try { browser.webRequest.onBeforeRedirect.removeListener(dtOnBeforeRedirect); } catch (_) {}
    try { browser.webRequest.onCompleted.removeListener(dtOnCompleted); } catch (_) {}
    try { browser.webRequest.onErrorOccurred.removeListener(dtOnErrorOccurred); } catch (_) {}
  }
}

function injectDevToolsConsoleIfEnabled(tabId, tab) {
  if (!devToolsEnabled || !tab || !tab.url) return;
  if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) return;
  browser.tabs.executeScript(tabId, { file: "devtools_console_hook.js", allFrames: false, runAt: "document_start" }).catch(() => {});
}

function resolveDevToolsTab(msg) {
  if (!browser.tabs || !browser.tabs.query) return Promise.resolve(null);
  const wantIncognito = !!msg.incognito;
  const wantUrl = typeof msg.url === "string" ? msg.url : "";
  return browser.tabs.query({}).then((tabs) => {
    const candidates = (tabs || []).filter((t) => {
      if (!t || typeof t.id !== "number" || !!t.incognito !== wantIncognito) return false;
      if (!wantIncognito && typeof t.cookieStoreId === "string") {
        if (msg.isDefaultProfile && t.cookieStoreId !== "firefox-default") return false;
        if (!msg.isDefaultProfile && t.cookieStoreId === "firefox-default") return false;
      }
      return true;
    });
    const exactActive = candidates.find((t) => t.active && t.url === wantUrl);
    if (exactActive) return exactActive;
    const active = candidates.find((t) => t.active);
    if (active) return active;
    return candidates.find((t) => t.url === wantUrl) || null;
  }).catch(() => null);
}

function replyDevTools(type, requestId, payload) {
  if (!nativePort) return;
  try {
    nativePort.postMessage(Object.assign({ type: type, requestId: requestId }, payload));
  } catch (_) {}
}

function handleDevToolsEval(msg) {
  const reqId = msg.requestId;
  if (!devToolsEnabled) {
    replyDevTools("devtools_eval_result", reqId, { ok: false, output: "Developer tools disabled" });
    return;
  }
  const expr = typeof msg.expression === "string" ? msg.expression : "";
  if (!expr) {
    replyDevTools("devtools_eval_result", reqId, { ok: false, output: "Empty expression" });
    return;
  }
  resolveDevToolsTab(msg).then((tab) => {
    if (!tab) {
      replyDevTools("devtools_eval_result", reqId, { ok: false, output: "No active page tab" });
      return;
    }
    const code = `(function(){try{var w=window.wrappedJSObject||window;var r=w.eval(${JSON.stringify(expr)});var s;if(r===null)s="null";else if(r===undefined)s="undefined";else if(typeof r==="object"){try{s=JSON.stringify(r);}catch(_){s=String(r);}}else{s=String(r);}return {ok:true,output:String(s).slice(0,4000)};}catch(e){return {ok:false,output:String(e&&e.stack?e.stack:e).slice(0,4000)};}})();`;
    return browser.tabs.executeScript(tab.id, { code: code, allFrames: false }).then((res) => {
      const item = Array.isArray(res) && res[0] ? res[0] : null;
      replyDevTools("devtools_eval_result", reqId, item ? { ok: !!item.ok, output: String(item.output || "") } : { ok: false, output: "Evaluation failed" });
    });
  }).catch((err) => {
    replyDevTools("devtools_eval_result", reqId, { ok: false, output: String(err || "Evaluation blocked") });
  });
}

function handleDevToolsDom(msg) {
  const reqId = msg.requestId;
  if (!devToolsEnabled) {
    replyDevTools("devtools_dom_result", reqId, { ok: false, json: "" });
    return;
  }
  resolveDevToolsTab(msg).then((tab) => {
    if (!tab) {
      replyDevTools("devtools_dom_result", reqId, { ok: false, json: "" });
      return;
    }
    const reqObj = {
      op: String(msg.op || "children"),
      path: Array.isArray(msg.path) ? msg.path : [],
      name: typeof msg.name === "string" ? msg.name : "",
      value: typeof msg.value === "string" ? msg.value : "",
    };
    return browser.tabs.executeScript(tab.id, { file: "devtools_dom.js", allFrames: false })
      .then(() => browser.tabs.executeScript(tab.id, {
        code: `(function(){return window.__etchedDtDom ? JSON.stringify(window.__etchedDtDom(${JSON.stringify(reqObj)})) : "";})();`,
        allFrames: false,
      }))
      .then((res) => {
        const json = Array.isArray(res) && typeof res[0] === "string" ? res[0] : "";
        replyDevTools("devtools_dom_result", reqId, { ok: json.length > 0, json: json });
      });
  }).catch(() => {
    replyDevTools("devtools_dom_result", reqId, { ok: false, json: "" });
  });
}

function handleDevToolsStorage(msg) {
  const reqId = msg.requestId;
  if (!devToolsEnabled) {
    replyDevTools("devtools_storage_result", reqId, { ok: false });
    return;
  }
  resolveDevToolsTab(msg).then((tab) => {
    if (!tab || !tab.url) {
      replyDevTools("devtools_storage_result", reqId, { ok: false });
      return;
    }
    const storeId = tab.cookieStoreId || (tab.incognito ? "firefox-private" : "firefox-default");
    const area = String(msg.area || "");
    const op = String(msg.op || "list");
    const cookieAction = (area === "cookies" && browser.cookies)
      ? (op === "set"
        ? browser.cookies.set({ url: tab.url, name: String(msg.key || ""), value: String(msg.value || ""), path: "/", storeId: storeId }).catch(() => null)
        : op === "remove"
          ? browser.cookies.remove({ url: tab.url, name: String(msg.key || ""), storeId: storeId }).catch(() => null)
          : op === "clear"
            ? browser.cookies.getAll({ url: tab.url, storeId: storeId }).then((list) => Promise.all((list || []).map((c) => {
              const dom = String(c.domain || "").replace(/^\./, "");
              const scheme = c.secure ? "https" : (tab.url.startsWith("https://") ? "https" : "http");
              const p = String(c.path || "/");
              const rmUrl = dom ? `${scheme}://${dom}${p.startsWith("/") ? p : "/" + p}` : tab.url;
              return browser.cookies.remove({ url: rmUrl, name: String(c.name || ""), storeId: storeId }).catch(() => null);
            }))).catch(() => null)
            : Promise.resolve(null))
      : Promise.resolve(null);

    const reqObj = {
      op: op,
      area: area,
      key: typeof msg.key === "string" ? msg.key : "",
      value: typeof msg.value === "string" ? msg.value : "",
    };
    const webStorageP = browser.tabs.executeScript(tab.id, { file: "devtools_storage.js", allFrames: false })
      .then(() => browser.tabs.executeScript(tab.id, {
        code: `(function(){return window.__etchedDtStorage ? window.__etchedDtStorage(${JSON.stringify(reqObj)}) : {local:[],session:[]};})();`,
        allFrames: false,
      }))
      .then((res) => (Array.isArray(res) && res[0] ? res[0] : { local: [], session: [] }))
      .catch(() => ({ local: [], session: [] }));

    const cookiesP = cookieAction.then(() => {
      if (!browser.cookies || (!tab.url.startsWith("http://") && !tab.url.startsWith("https://"))) return [];
      return browser.cookies.getAll({ url: tab.url, storeId: storeId }).then((list) =>
        (list || []).slice(0, 200).map((c) => ({
          name: String(c.name || ""),
          value: String(c.value || "").slice(0, 4000),
          domain: String(c.domain || ""),
          path: String(c.path || "/"),
          secure: !!c.secure,
          httpOnly: !!c.httpOnly,
        }))
      ).catch(() => []);
    });

    return Promise.all([cookiesP, webStorageP]).then(([cookies, web]) => {
      replyDevTools("devtools_storage_result", reqId, {
        ok: true,
        cookies: cookies,
        local: Array.isArray(web.local) ? web.local : [],
        session: Array.isArray(web.session) ? web.session : [],
      });
    });
  }).catch(() => {
    replyDevTools("devtools_storage_result", reqId, { ok: false });
  });
}

function handleDevToolsSource(msg) {
  const reqId = msg.requestId;
  if (!devToolsEnabled) {
    replyDevTools("devtools_source_result", reqId, { ok: false, source: "" });
    return;
  }
  resolveDevToolsTab(msg).then((tab) => {
    if (!tab) {
      replyDevTools("devtools_source_result", reqId, { ok: false, source: "" });
      return;
    }
    return browser.tabs.executeScript(tab.id, {
      code: `(function(){return String(document.documentElement ? document.documentElement.outerHTML : "").slice(0, 250000);})();`,
      allFrames: false,
    }).then((res) => {
      const src = Array.isArray(res) && typeof res[0] === "string" ? res[0] : "";
      replyDevTools("devtools_source_result", reqId, { ok: true, source: src });
    });
  }).catch(() => {
    replyDevTools("devtools_source_result", reqId, { ok: false, source: "" });
  });
}

function connectNative() {
  try {
    nativePort = browser.runtime.connectNative("etched_devtools");
    nativePort.onMessage.addListener((msg) => {
      if (!msg) return;
      if (msg.type === "devtools_config") {
        setDevToolsEnabled(msg.enabled === true);
        return;
      }
      if (msg.type === "devtools_attach") {
        if (!devToolsEnabled) return;
        resolveDevToolsTab(msg).then((tab) => {
          if (tab && typeof tab.id === "number") injectDevToolsConsoleIfEnabled(tab.id, tab);
        }).catch(() => {});
        return;
      }
      if (msg.type === "devtools_eval") {
        handleDevToolsEval(msg);
        return;
      }
      if (msg.type === "devtools_dom") {
        handleDevToolsDom(msg);
        return;
      }
      if (msg.type === "devtools_storage") {
        handleDevToolsStorage(msg);
        return;
      }
      if (msg.type === "devtools_source") {
        handleDevToolsSource(msg);
        return;
      }
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
      setDevToolsEnabled(false);
    });
  } catch (_) {
    nativePort = null;
  }
}

connectNative();

browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg || typeof msg !== "object" || !sender || sender.frameId !== 0) return false;
  if (!devToolsEnabled || !nativePort) return false;
  const tab = sender.tab || null;
  if (!tab || typeof tab.url !== "string" || (!tab.url.startsWith("http://") && !tab.url.startsWith("https://"))) {
    return false;
  }
  if (msg.type === "devtools_console") {
    try {
      nativePort.postMessage({
        type: "devtools_console",
        tabId: typeof tab.id === "number" ? tab.id : -1,
        pageUrl: tab.url,
        incognito: !!tab.incognito,
        level: typeof msg.level === "string" ? msg.level : "log",
        message: typeof msg.message === "string" ? msg.message.slice(0, 4000) : "",
        source: typeof msg.source === "string" ? msg.source.slice(0, 512) : "",
        line: typeof msg.line === "number" ? msg.line : 0,
      });
    } catch (_) {}
    return false;
  }
  if (msg.type === "devtools_pick" && Array.isArray(msg.path)) {
    try {
      nativePort.postMessage({
        type: "devtools_pick",
        tabId: typeof tab.id === "number" ? tab.id : -1,
        pageUrl: tab.url,
        incognito: !!tab.incognito,
        path: msg.path.slice(0, 64).map((n) => (typeof n === "number" ? Math.floor(n) : 0)),
      });
    } catch (_) {}
    return false;
  }
  return false;
});

browser.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  if (!devToolsEnabled || !tab || !tab.active) return;
  const url = typeof tab.url === "string" ? tab.url : "";
  if (!url.startsWith("http://") && !url.startsWith("https://")) return;
  if (changeInfo.status === "loading" || changeInfo.status === "complete") {
    injectDevToolsConsoleIfEnabled(tabId, tab);
  }
});
