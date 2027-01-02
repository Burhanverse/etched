// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

(function () {
  if (window.__etchedDtHooked) return;
  window.__etchedDtHooked = true;

  var MAX_DEPTH = 6;
  var NODE_BUDGET = 4000;
  var MAX_CHARS = 4000;
  var MAX_PER_SEC = 120;
  var windowStart = Date.now();
  var sentCount = 0;

  function allowEmit() {
    var now = Date.now();
    if (now - windowStart >= 1000) {
      windowStart = now;
      sentCount = 0;
    }
    if (sentCount >= MAX_PER_SEC) return false;
    sentCount++;
    return true;
  }

  function clamp(str) {
    var s = String(str == null ? "" : str);
    return s.length > MAX_CHARS ? s.slice(0, MAX_CHARS) + "…" : s;
  }

  function describeNode(node) {
    try {
      var html = node.outerHTML;
      if (typeof html === "string") return clamp(html);
    } catch (_) {}
    return String(node);
  }

  function walk(value, depth, seen, budget) {
    var type = typeof value;
    if (value === null) return "null";
    if (type === "undefined") return "undefined";
    if (type === "string") return depth ? JSON.stringify(clamp(value)) : clamp(value);
    if (type === "bigint") return value + "n";
    if (type === "number" || type === "boolean") return String(value);
    if (type === "symbol") return value.toString();
    if (type === "function") return "f " + (value.name || "anonymous") + "()";
    if (value instanceof Error) return clamp(value.stack ? String(value.stack) : String(value));
    if (value && value.nodeType) return describeNode(value);
    if (seen.indexOf(value) !== -1) return "[Circular]";
    if (depth > MAX_DEPTH || --budget.left < 0) return Array.isArray(value) ? "[...]" : "{...}";
    seen.push(value);
    var out;
    try {
      if (Array.isArray(value)) {
        var items = [];
        for (var i = 0; i < value.length && i < 100; i++) {
          items.push(walk(value[i], depth + 1, seen, budget));
        }
        out = "[" + items.join(", ") + "]";
      } else {
        var keys = Object.keys(value);
        var parts = [];
        for (var k = 0; k < keys.length && k < 100; k++) {
          var key = keys[k];
          parts.push(key + ": " + walk(value[key], depth + 1, seen, budget));
        }
        var name = value.constructor && value.constructor.name;
        out = (name && name !== "Object" ? name + " " : "") + "{" + parts.join(", ") + "}";
      }
    } catch (_) {
      out = String(value);
    }
    seen.pop();
    return out;
  }

  function format(value) {
    try {
      return clamp(walk(value, 0, [], { left: NODE_BUDGET }));
    } catch (_) {
      return "[unprintable]";
    }
  }

  function emitLog(level, message, source, line) {
    if (!allowEmit()) return;
    try {
      browser.runtime.sendMessage({
        type: "devtools_console",
        level: level,
        message: clamp(message),
        source: clamp(source || ""),
        line: typeof line === "number" ? line : 0,
      }).catch(function () {});
    } catch (_) {}
  }

  var pageWin = window.wrappedJSObject || window;
  var pageConsole = pageWin.console;
  if (pageConsole) {
    ["log", "info", "warn", "error", "debug"].forEach(function (level) {
      var original = pageConsole[level];
      if (typeof original !== "function") return;
      var wrapped = function () {
        try {
          var parts = [];
          for (var i = 0; i < arguments.length && i < 20; i++) {
            parts.push(format(arguments[i]));
          }
          emitLog(level, parts.join(" "), "", 0);
        } catch (_) {}
        return original.apply(this, arguments);
      };
      try {
        if (typeof exportFunction === "function") {
          pageConsole[level] = exportFunction(wrapped, pageWin);
        } else {
          pageConsole[level] = wrapped;
        }
      } catch (_) {}
    });
  }

  window.addEventListener("error", function (event) {
    try {
      var target = event.target;
      if (target && target !== window && target.tagName) {
        emitLog("error", "Failed to load <" + target.tagName.toLowerCase() + "> " + (target.currentSrc || target.src || target.href || ""), "", 0);
        return;
      }
      var msg = event.error && event.error.stack ? String(event.error.stack) : String(event.message || "Error");
      emitLog("error", msg, event.filename || "", event.lineno || 0);
    } catch (_) {}
  }, true);

  window.addEventListener("unhandledrejection", function (event) {
    try {
      emitLog("error", "Uncaught (in promise) " + format(event.reason), "", 0);
    } catch (_) {}
  });
})();
