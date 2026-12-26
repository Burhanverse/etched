// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

(function () {
  if (window.__etchedCosmeticInit) return;
  window.__etchedCosmeticInit = true;

  const MAX_RULES = 40;
  const MAX_NODES_PER_RULE = 250;
  const MAX_PASSES = 12;
  const OBSERVER_THROTTLE_MS = 250;
  const STYLE_ATTR = "data-etched-cosmetic";

  let activeObserver = null;

  function removeInjectedStyle() {
    const existing = document.querySelector("style[" + STYLE_ATTR + "='1']");
    if (existing && existing.parentNode) {
      existing.parentNode.removeChild(existing);
    }
    if (activeObserver) {
      activeObserver.disconnect();
      activeObserver = null;
    }
  }

  function injectCss(cssText) {
    if (!cssText || typeof cssText !== "string") return;
    let style = document.querySelector("style[" + STYLE_ATTR + "='1']");
    if (!style) {
      style = document.createElement("style");
      style.setAttribute(STYLE_ATTR, "1");
      const parent = document.head || document.documentElement;
      if (parent) {
        parent.appendChild(style);
      } else {
        document.addEventListener("DOMContentLoaded", () => {
          const fallback = document.head || document.documentElement;
          if (fallback && !style.parentNode) fallback.appendChild(style);
        }, { once: true });
      }
    }
    style.textContent = cssText;
  }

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

  function startProcedural(rawRules) {
    if (!Array.isArray(rawRules) || rawRules.length === 0) return;
    const compiled = rawRules.slice(0, MAX_RULES).map((r) => ({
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

    function attach() {
      runPass();
      if (!document.body || typeof MutationObserver !== "function") return;
      if (activeObserver) activeObserver.disconnect();
      let passes = 1;
      let scheduled = false;
      activeObserver = new MutationObserver(() => {
        if (passes >= MAX_PASSES) {
          activeObserver.disconnect();
          return;
        }
        if (scheduled) return;
        scheduled = true;
        setTimeout(() => {
          scheduled = false;
          passes++;
          runPass();
          if (passes >= MAX_PASSES && activeObserver) activeObserver.disconnect();
        }, OBSERVER_THROTTLE_MS);
      });
      activeObserver.observe(document.body, { childList: true, subtree: true });
    }

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", attach, { once: true });
    } else {
      attach();
    }
  }

  if (browser && browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener((msg) => {
      if (msg && msg.type === "etched_cosmetic_clear") {
        removeInjectedStyle();
      }
    });
  }

  if (browser && browser.runtime && browser.runtime.sendMessage) {
    browser.runtime.sendMessage({
      type: "etched_cosmetic_request",
      url: location.href,
    }).then((resp) => {
      if (!resp || !resp.enabled) {
        removeInjectedStyle();
        return;
      }
      if (typeof resp.css === "string" && resp.css.length > 0) {
        injectCss(resp.css);
      }
      if (typeof resp.procedural === "string" && resp.procedural.length > 2) {
        try {
          const parsed = JSON.parse(resp.procedural);
          startProcedural(parsed);
        } catch (_) {}
      }
    }).catch(() => {});
  }
})();
