(function () {
  if (window !== window.top) return;
  if (window.__etchedThemeObserverInstalled) return;
  window.__etchedThemeObserverInstalled = true;

  const SETTLE_DELAYS_MS = [150, 400, 1000, 2500];
  let settleTimers = [];
  let scrollTimer = null;
  let lastPayloadKey = "";
  let probeQueued = false;

  function resolveCssColor(raw) {
    if (!raw || typeof raw !== "string") return null;
    const trimmed = raw.trim();
    if (!trimmed) return null;
    try {
      const probe = document.createElement("span");
      probe.style.color = "";
      probe.style.color = trimmed;
      if (!probe.style.color) return null;
      probe.style.display = "none";
      const parent = document.head || document.documentElement;
      if (!parent) return trimmed;
      parent.appendChild(probe);
      const computed = getComputedStyle(probe).color;
      probe.remove();
      return computed || trimmed;
    } catch (_) {
      return trimmed;
    }
  }

  function isOpaqueRgb(css) {
    if (!css || css === "transparent") return false;
    const m = /^rgba?\(([^)]+)\)$/i.exec(css.trim());
    if (!m) return true;
    const parts = m[1].split(/[,/]/).map((s) => s.trim());
    if (parts.length < 4) return true;
    const a = parts[3].endsWith("%")
      ? parseFloat(parts[3]) / 100
      : parseFloat(parts[3]);
    return !Number.isNaN(a) && a >= 0.96;
  }

  function pickMetaThemeColor() {
    const metas = Array.from(document.querySelectorAll('meta[name="theme-color" i]'));
    if (metas.length === 0) return { hasMeta: false, color: null };
    let matchedWithMedia = null;
    let genericFallback = null;
    for (const meta of metas) {
      const content = (meta.getAttribute("content") || "").trim();
      if (!content) continue;
      const media = (meta.getAttribute("media") || "").trim();
      if (media) {
        try {
          if (window.matchMedia(media).matches && matchedWithMedia === null) {
            matchedWithMedia = resolveCssColor(content) || content;
          }
        } catch (_) {}
      } else if (genericFallback === null) {
        genericFallback = resolveCssColor(content) || content;
      }
    }
    const chosen = matchedWithMedia || genericFallback;
    return { hasMeta: chosen !== null, color: chosen };
  }

  function firstOpaqueBackground(el) {
    let cur = el;
    let hops = 0;
    while (cur && cur.nodeType === 1 && hops < 10) {
      try {
        const style = getComputedStyle(cur);
        const bg = style.backgroundColor;
        if (bg && isOpaqueRgb(bg)) {
          return bg;
        }
      } catch (_) {}
      cur = cur.parentElement;
      hops++;
    }
    return null;
  }

  function rgbChromaEstimate(css) {
    const m = /^rgba?\((\d+),\s*(\d+),\s*(\d+)/i.exec(css || "");
    if (!m) return 0;
    const r = Number(m[1]);
    const g = Number(m[2]);
    const b = Number(m[3]);
    return Math.max(r, g, b) - Math.min(r, g, b);
  }

  function probeTopHeaderColors() {
    const w = window.innerWidth || document.documentElement.clientWidth || 0;
    if (w < 32) return { headerBgColor: null, chromaticHeaderColor: null };
    const xs = [0.1, 0.3, 0.5, 0.7, 0.9];
    const headerVotes = Object.create(null);
    let bestChromatic = null;
    let bestChroma = 28;
    for (const fx of xs) {
      const x = Math.min(w - 1, Math.max(0, Math.round(w * fx)));
      let el = null;
      try {
        el = document.elementFromPoint(x, 3);
      } catch (_) {}
      const bg = el ? firstOpaqueBackground(el) : null;
      if (bg) {
        headerVotes[bg] = (headerVotes[bg] || 0) + 1;
        const chroma = rgbChromaEstimate(bg);
        if (chroma > bestChroma) {
          bestChroma = chroma;
          bestChromatic = bg;
        }
      }
    }
    let headerBgColor = null;
    let bestCount = 0;
    for (const [color, count] of Object.entries(headerVotes)) {
      if (count > bestCount) {
        bestCount = count;
        headerBgColor = color;
      }
    }
    if (bestCount < 3) headerBgColor = null;
    return { headerBgColor, chromaticHeaderColor: bestChromatic };
  }

  function pickRootBgColor() {
    const candidates = [document.body, document.documentElement];
    for (const el of candidates) {
      if (!el) continue;
      try {
        const bg = getComputedStyle(el).backgroundColor;
        if (bg && isOpaqueRgb(bg)) return bg;
      } catch (_) {}
    }
    return null;
  }

  function emitProbe(reason, force) {
    probeQueued = false;
    const meta = pickMetaThemeColor();
    const { headerBgColor, chromaticHeaderColor } = probeTopHeaderColors();
    const rootBgColor = pickRootBgColor();
    let prefersDark = false;
    try {
      prefersDark = window.matchMedia("(prefers-color-scheme: dark)").matches;
    } catch (_) {}

    const key = [
      location.href,
      meta.hasMeta ? "1" : "0",
      meta.color || "",
      headerBgColor || "",
      chromaticHeaderColor || "",
      rootBgColor || "",
      prefersDark ? "D" : "L",
    ].join("|");
    if (!force && key === lastPayloadKey) return;
    lastPayloadKey = key;

    try {
      browser.runtime.sendMessage({
        type: "theme_probe",
        url: location.href,
        metaColor: meta.color,
        hasMeta: meta.hasMeta,
        headerBgColor,
        chromaticHeaderColor,
        rootBgColor,
        prefersDark,
        reason: reason || "probe",
      });
    } catch (_) {}
  }

  function queueProbe(reason, force) {
    if (force) {
      emitProbe(reason, true);
      return;
    }
    if (probeQueued) return;
    probeQueued = true;
    queueMicrotask(() => emitProbe(reason, false));
  }

  function scheduleSettleSeries(reasonPrefix) {
    for (const id of settleTimers) clearTimeout(id);
    settleTimers = [];
    for (const delay of SETTLE_DELAYS_MS) {
      settleTimers.push(
        setTimeout(() => {
          emitProbe(reasonPrefix + "_" + delay + "ms", false);
        }, delay),
      );
    }
  }

  const headTarget = document.head || document.documentElement;
  if (headTarget && typeof MutationObserver === "function") {
    const observer = new MutationObserver((mutations) => {
      let relevant = false;
      for (const m of mutations) {
        if (m.type === "attributes") {
          if (m.target && m.target.nodeName === "META") {
            relevant = true;
            break;
          }
        } else if (m.type === "childList") {
          for (const n of m.addedNodes) {
            if (n.nodeName === "META" || (n.querySelector && n.querySelector('meta[name="theme-color" i]'))) {
              relevant = true;
              break;
            }
          }
          if (!relevant) {
            for (const n of m.removedNodes) {
              if (n.nodeName === "META" || (n.querySelector && n.querySelector('meta[name="theme-color" i]'))) {
                relevant = true;
                break;
              }
            }
          }
          if (relevant) break;
        }
      }
      if (relevant) {
        queueProbe("meta_mutation", false);
      }
    });
    observer.observe(headTarget, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["content", "media", "name"],
    });
  }

  try {
    const darkMq = window.matchMedia("(prefers-color-scheme: dark)");
    if (darkMq && typeof darkMq.addEventListener === "function") {
      darkMq.addEventListener("change", () => emitProbe("color_scheme_change", true));
    }
  } catch (_) {}

  window.addEventListener("popstate", () => {
    lastPayloadKey = "";
    emitProbe("popstate", true);
    scheduleSettleSeries("popstate");
  }, { passive: true });

  window.addEventListener("hashchange", () => {
    lastPayloadKey = "";
    emitProbe("hashchange", true);
    scheduleSettleSeries("hashchange");
  }, { passive: true });

  window.addEventListener("pageshow", () => {
    emitProbe("pageshow", true);
    scheduleSettleSeries("pageshow");
  }, { passive: true });

  window.addEventListener("load", () => {
    emitProbe("window_load", false);
    scheduleSettleSeries("load");
  }, { passive: true });

  window.addEventListener("scroll", () => {
    if (scrollTimer) clearTimeout(scrollTimer);
    scrollTimer = setTimeout(() => {
      scrollTimer = null;
      emitProbe("scroll_settle", false);
    }, 220);
  }, { passive: true });

  if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener((msg) => {
      if (msg && msg.type === "probe_now") {
        lastPayloadKey = "";
        emitProbe(msg.reason || "native_request", true);
        scheduleSettleSeries("native_probe");
      }
    });
  }

  emitProbe("initial", true);
  scheduleSettleSeries("initial");
})();
