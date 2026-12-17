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

  // ── Bottom-bar geometry probe (geometry only, never page content) ──
  // Samples points in the bottom band, walks ancestors for a fixed/sticky
  // element, and validates its rect. A floating chat bubble fails the
  // width/height checks; a full-width page tab bar passes.
  const BOTTOM_BAND_CSS_PX = 120;
  const MIN_BAR_HEIGHT_CSS_PX = 40;
  const MIN_BAR_WIDTH_RATIO = 0.6;
  const MAX_BOTTOM_GAP_CSS_PX = 24;
  let lastBottomKey = "";
  let bottomProbeTimer = null;
  let bottomProbeQueued = false;

  function parseAlpha(cssAlpha) {
    if (cssAlpha === undefined || cssAlpha === null) return 1;
    const a = parseFloat(cssAlpha);
    return Number.isNaN(a) ? 1 : a;
  }

  function probeBottomBarGeometry() {
    const vw = window.innerWidth || document.documentElement.clientWidth || 0;
    const vh = window.innerHeight || document.documentElement.clientHeight || 0;
    const base = {
      type: "bottom_bar_probe",
      url: location.href,
      conflict: false,
      widthRatio: 0,
      heightCssPx: 0,
      bottomGapCssPx: 2147483647,
      viewportWidthCssPx: vw,
      viewportHeightCssPx: vh,
      positionKind: "",
      isFullscreen: false,
      reason: "probe",
    };
    if (vw < 32 || vh < 32) return base;
    try {
      base.isFullscreen = !!document.fullscreenElement;
    } catch (_) {}
    if (base.isFullscreen) return base;

    const fractions = [0.05, 0.2, 0.35, 0.5, 0.65, 0.8, 0.95];
    const offsets = [6, 20, 45, 80, 115];
    let best = null;
    for (const off of offsets) {
      const y = vh - off;
      if (y < 0) continue;
      for (const fx of fractions) {
        let el = null;
        try {
          el = document.elementFromPoint(Math.round(vw * fx), y);
        } catch (_) {}
        let cur = el;
        let hops = 0;
        while (cur && cur.nodeType === 1 && hops < 12) {
          let position = "";
          try {
            position = getComputedStyle(cur).position || "";
          } catch (_) {}
          if (position === "fixed" || position === "sticky") {
            const rect = cur.getBoundingClientRect();
            const w = rect.width;
            const h = rect.height;
            const gap = vh - rect.bottom;
            if (
              w >= vw * MIN_BAR_WIDTH_RATIO &&
              h >= MIN_BAR_HEIGHT_CSS_PX &&
              h <= BOTTOM_BAND_CSS_PX &&
              gap >= -2 &&
              gap <= MAX_BOTTOM_GAP_CSS_PX &&
              rect.top >= 0
            ) {
              let style = null;
              try {
                style = getComputedStyle(cur);
              } catch (_) {}
              if (
                style &&
                style.display !== "none" &&
                style.visibility !== "hidden" &&
                style.pointerEvents !== "none" &&
                parseAlpha(style.opacity) > 0.02
              ) {
                const candidate = {
                  widthRatio: w / vw,
                  heightCssPx: h,
                  bottomGapCssPx: Math.max(0, gap),
                  positionKind: position,
                };
                if (!best || candidate.widthRatio > best.widthRatio) best = candidate;
              }
            }
            break;
          }
          cur = cur.parentElement;
          hops++;
        }
        if (best && off <= 20) break;
      }
      if (best && off <= 20) break;
    }
    if (best) {
      base.conflict = true;
      base.widthRatio = best.widthRatio;
      base.heightCssPx = best.heightCssPx;
      base.bottomGapCssPx = best.bottomGapCssPx;
      base.positionKind = best.positionKind;
    }
    return base;
  }

  function emitBottomProbe(reason, force) {
    const payload = probeBottomBarGeometry();
    payload.reason = reason || "probe";
    const key = [
      payload.conflict ? "1" : "0",
      Math.round(payload.widthRatio * 100),
      Math.round(payload.heightCssPx),
      Math.round(payload.bottomGapCssPx),
      payload.positionKind,
      payload.isFullscreen ? "F" : "-",
    ].join("|");
    if (!force && key === lastBottomKey) return;
    lastBottomKey = key;
    try {
      browser.runtime.sendMessage(payload);
    } catch (_) {}
  }

  function queueBottomProbe(reason, force) {
    if (force) {
      emitBottomProbe(reason, true);
      return;
    }
    if (bottomProbeQueued) return;
    bottomProbeQueued = true;
    if (bottomProbeTimer) clearTimeout(bottomProbeTimer);
    bottomProbeTimer = setTimeout(() => {
      bottomProbeTimer = null;
      bottomProbeQueued = false;
      emitBottomProbe(reason, false);
    }, 250);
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
          emitBottomProbe(reasonPrefix + "_" + delay + "ms", false);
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

  if (typeof ResizeObserver === "function" && document.body) {
    try {
      const resizeObserver = new ResizeObserver(() => queueBottomProbe("resize", false));
      resizeObserver.observe(document.body);
    } catch (_) {}
  }
  if (typeof MutationObserver === "function") {
    try {
      const bottomObserver = new MutationObserver(() => queueBottomProbe("mutation", false));
      bottomObserver.observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ["style", "class"],
      });
    } catch (_) {}
  }

  try {
    const darkMq = window.matchMedia("(prefers-color-scheme: dark)");
    if (darkMq && typeof darkMq.addEventListener === "function") {
      darkMq.addEventListener("change", () => emitProbe("color_scheme_change", true));
    }
  } catch (_) {}

  window.addEventListener("popstate", () => {
    lastPayloadKey = "";
    lastBottomKey = "";
    emitProbe("popstate", true);
    emitBottomProbe("popstate", true);
    scheduleSettleSeries("popstate");
  }, { passive: true });

  window.addEventListener("hashchange", () => {
    lastPayloadKey = "";
    lastBottomKey = "";
    emitProbe("hashchange", true);
    emitBottomProbe("hashchange", true);
    scheduleSettleSeries("hashchange");
  }, { passive: true });

  window.addEventListener("pageshow", () => {
    emitProbe("pageshow", true);
    emitBottomProbe("pageshow", true);
    scheduleSettleSeries("pageshow");
  }, { passive: true });

  window.addEventListener("load", () => {
    emitProbe("window_load", false);
    queueBottomProbe("window_load", false);
    scheduleSettleSeries("load");
  }, { passive: true });

  window.addEventListener("scroll", () => {
    if (scrollTimer) clearTimeout(scrollTimer);
    scrollTimer = setTimeout(() => {
      scrollTimer = null;
      emitProbe("scroll_settle", false);
      queueBottomProbe("scroll_settle", false);
    }, 220);
  }, { passive: true });

  if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener((msg) => {
      if (msg && msg.type === "probe_now") {
        lastPayloadKey = "";
        lastBottomKey = "";
        emitProbe(msg.reason || "native_request", true);
        emitBottomProbe(msg.reason || "native_request", true);
        scheduleSettleSeries("native_probe");
      }
    });
  }

  emitProbe("initial", true);
  emitBottomProbe("initial", true);
  scheduleSettleSeries("initial");
})();
