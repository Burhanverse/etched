// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

(function () {
  const MAX_RULES = 40;
  const MAX_NODES_PER_RULE = 250;
  const MAX_PASSES = 12;
  const OBSERVER_THROTTLE_MS = 250;

  const rules = Array.isArray(window.__etchedCosmeticRules)
    ? window.__etchedCosmeticRules.slice(0, MAX_RULES)
    : [];
  if (rules.length === 0) return;

  function parseHasText(raw) {
    if (!raw || typeof raw !== "string") return null;
    if (raw.startsWith("/") && raw.length > 2) {
      const lastSlash = raw.lastIndexOf("/");
      if (lastSlash > 0 && lastSlash <= 129) {
        const pattern = raw.slice(1, lastSlash);
        const flags = raw.slice(lastSlash + 1).replace(/[^gimsuy]/g, "");
        try {
          return new RegExp(pattern, flags);
        } catch (_) {
          return null;
        }
      }
    }
    return raw.toLowerCase();
  }

  function matchesText(el, matcher) {
    if (!matcher) return true;
    const text = (el.textContent || "").trim();
    if (typeof matcher === "string") return text.toLowerCase().includes(matcher);
    return matcher.test(text);
  }

  function resolveUpward(el, upward) {
    if (!upward) return el;
    const steps = Number(upward);
    if (Number.isInteger(steps) && steps > 0 && steps <= 15) {
      let cur = el;
      for (let i = 0; i < steps && cur && cur.parentElement; i++) {
        cur = cur.parentElement;
      }
      return cur;
    }
    try {
      return el.closest(upward) || el;
    } catch (_) {
      return el;
    }
  }

  function isSafeStyle(cssText) {
    if (!cssText || typeof cssText !== "string") return false;
    const lower = cssText.toLowerCase();
    return !lower.includes("url(") && !lower.includes("expression(") && !lower.includes("@import");
  }

  const compiled = rules.map((r) => ({
    selector: r.s,
    matcher: parseHasText(r.t),
    upward: r.u || null,
    style: isSafeStyle(r.st) ? r.st : null,
  }));

  function runPass() {
    for (let i = 0; i < compiled.length; i++) {
      const rule = compiled[i];
      if (!rule.selector) continue;
      let nodes;
      try {
        nodes = document.querySelectorAll(rule.selector);
      } catch (_) {
        continue;
      }
      const limit = Math.min(nodes.length, MAX_NODES_PER_RULE);
      for (let j = 0; j < limit; j++) {
        const node = nodes[j];
        if (!matchesText(node, rule.matcher)) continue;
        const target = resolveUpward(node, rule.upward);
        if (!target || target === document.documentElement || target === document.body) continue;
        if (rule.style) {
          target.style.cssText += ";" + rule.style;
        } else {
          target.style.setProperty("display", "none", "important");
        }
      }
    }
  }

  runPass();

  if (!document.body || typeof MutationObserver !== "function") return;
  let passes = 1;
  let scheduled = false;
  const observer = new MutationObserver(() => {
    if (passes >= MAX_PASSES) {
      observer.disconnect();
      return;
    }
    if (scheduled) return;
    scheduled = true;
    setTimeout(() => {
      scheduled = false;
      passes++;
      runPass();
      if (passes >= MAX_PASSES) observer.disconnect();
    }, OBSERVER_THROTTLE_MS);
  });
  observer.observe(document.body, { childList: true, subtree: true });
})();
