// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

window.__etchedDtStorage = function (req) {
  var MAX_ENTRIES = 200;
  var MAX_VAL_CHARS = 4000;

  function area(name) {
    try {
      return name === "session" ? window.sessionStorage : window.localStorage;
    } catch (_) {
      return null;
    }
  }

  function entries(store) {
    var out = [];
    if (!store) return out;
    var limit = Math.min(store.length, MAX_ENTRIES);
    for (var i = 0; i < limit; i++) {
      var key = store.key(i);
      if (key === null) continue;
      out.push([String(key).slice(0, 512), String(store.getItem(key)).slice(0, MAX_VAL_CHARS)]);
    }
    return out;
  }

  try {
    var store = area(req.area);
    if (req.op === "set" && store && req.key) {
      store.setItem(req.key, req.value || "");
    } else if (req.op === "remove" && store && req.key) {
      store.removeItem(req.key);
    } else if (req.op === "clear" && store) {
      store.clear();
    }
  } catch (_) {}

  return {
    local: entries(area("local")),
    session: entries(area("session"))
  };
};
