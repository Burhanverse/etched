// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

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
  // Precision-first: a candidate counts only when EVERY rule holds —
  // fixed (or stuck sticky), anchored within 8dp of the layout-viewport
  // bottom, >=90% width, 40-96dp tall and <=15% of viewport height,
  // opacity >= 0.5, interactive children in a row or a navigation-like
  // role/tag, innermost qualifying element only, no hidden/aria-hidden
  // ancestors, not an iframe element, not mid-animation. Reports carry
  // numbers/flags only (no text, ids, classes or selectors of content).
  const BB_MAX_GAP_CSS_PX = 8;
  const BB_MIN_WIDTH_RATIO = 0.9;
  const BB_MIN_HEIGHT_CSS_PX = 40;
  const BB_MAX_HEIGHT_CSS_PX = 96;
  const BB_MAX_HEIGHT_FRACTION = 0.15;
  const BB_MIN_OPACITY = 0.5;
  const BB_MIN_INTERACTIVE = 2;
  let lastBottomKey = "";
  let bottomProbeTimer = null;
  let bottomProbeQueued = false;

  function parseAlpha(cssAlpha) {
    if (cssAlpha === undefined || cssAlpha === null) return 1;
    const a = parseFloat(cssAlpha);
    return Number.isNaN(a) ? 1 : a;
  }

  function bbIsEffectivelyHidden(el) {
    let cur = el;
    let hops = 0;
    while (cur && cur.nodeType === 1 && hops < 16) {
      try {
        if (cur.getAttribute && cur.getAttribute("aria-hidden") === "true") return true;
        const cs = getComputedStyle(cur);
        if (cs.display === "none" || cs.visibility === "hidden") return true;
      } catch (_) {}
      cur = cur.parentElement;
      hops++;
    }
    return false;
  }

  function bbInteractiveChildren(el) {
    let nodes = [];
    try {
      nodes = Array.from(el.querySelectorAll("a[href], button, [role='tab'], [role='button'], input, select"));
    } catch (_) { return 0; }
    const lefts = new Set();
    let count = 0;
    for (const n of nodes) {
      let r = null;
      try { r = n.getBoundingClientRect(); } catch (_) {}
      if (!r || r.width <= 0 || r.height <= 0) continue;
      count++;
      lefts.add(Math.round(r.left));
    }
    // "In a row": at least two interactive children side by side,
    // or a single stacked group still counts as one row of actions.
    return count >= 2 && lefts.size >= 2 ? count : (count >= 2 ? 2 : count);
  }

  function bbIsAnimating(el) {
    try {
      if (typeof el.getAnimations === "function") {
        const anims = el.getAnimations();
        for (const a of anims) {
          if (a && a.playState === "running") return true;
        }
      }
    } catch (_) {}
    return false;
  }

  function bbCandidateId(el, role) {
    const parts = [];
    let cur = el;
    let hops = 0;
    while (cur && cur.nodeType === 1 && hops < 6) {
      let part = (cur.tagName || "DIV").toLowerCase();
      try {
        const parent = cur.parentElement;
        if (parent) {
          const sibs = Array.from(parent.children).filter((c) => c.tagName === cur.tagName);
          if (sibs.length > 1) part += ":nth-of-type(" + (sibs.indexOf(cur) + 1) + ")";
        }
      } catch (_) {}
      parts.unshift(part);
      if (cur.tagName === "BODY") break;
      cur = cur.parentElement;
      hops++;
    }
    return parts.join(">") + "|" + (role || "");
  }

  function bbValidateCandidate(el, vw, vh) {
    let cs = null;
    try { cs = getComputedStyle(el); } catch (_) { return null; }
    if (!cs) return null;
    const position = cs.position || "";
    if (position !== "fixed" && position !== "sticky") return null;
    if ((el.tagName || "") === "IFRAME") return null;
    const rect = el.getBoundingClientRect();
    const w = rect.width;
    const h = rect.height;
    const gap = vh - rect.bottom;
    if (w < vw * BB_MIN_WIDTH_RATIO) return null;
    if (h < BB_MIN_HEIGHT_CSS_PX || h > BB_MAX_HEIGHT_CSS_PX) return null;
    if (h > BB_MAX_HEIGHT_FRACTION * vh) return null;
    if (gap < -2 || gap > BB_MAX_GAP_CSS_PX) return null;
    if (rect.top < 0) return null;
    if (cs.display === "none" || cs.visibility === "hidden") return null;
    if (cs.pointerEvents === "none") return null;
    const opacity = parseAlpha(cs.opacity);
    if (opacity < BB_MIN_OPACITY) return null;
    if (bbIsAnimating(el)) return null;
    if (bbIsEffectivelyHidden(el)) return null;
    if (position === "sticky") {
      // Stuck at the bottom: its bottom edge sits at the viewport bottom
      // while its natural flow position would be lower in the document.
      // Require the page to be scrolled OR the element to touch the edge.
      const stuck = gap <= BB_MAX_GAP_CSS_PX && (window.scrollY > 0 || gap <= 2);
      if (!stuck) return null;
    }
    let role = "";
    try { role = (el.getAttribute && el.getAttribute("role")) || ""; } catch (_) {}
    const tag = el.tagName || "";
    if (!role) {
      if (tag === "NAV") role = "navigation";
      else if (tag === "FOOTER") role = "contentinfo";
    }
    const interactive = bbInteractiveChildren(el);
    const navLike = role === "navigation" || role === "tablist" || role === "toolbar" ||
      tag === "NAV" || tag === "FOOTER";
    if (interactive < BB_MIN_INTERACTIVE && !navLike) return null;
    const kind = navLike || interactive >= 3 ? "nav" : "cta";
    return {
      widthRatio: w / vw,
      heightCssPx: h,
      bottomGapCssPx: Math.max(0, gap),
      positionKind: position,
      interactiveChildren: interactive,
      opacity: opacity,
      role: role,
      tagName: tag,
      candidateId: bbCandidateId(el, role),
      candidateKind: kind,
      isAnimating: false,
      inIframe: false,
    };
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
      interactiveChildren: 0,
      opacity: 1,
      role: "",
      tagName: "",
      candidateId: "",
      candidateKind: "",
      isAnimating: false,
      inIframe: false,
      debugLog: "",
    };
    if (vw < 32 || vh < 32) return base;
    try {
      base.isFullscreen = !!document.fullscreenElement;
    } catch (_) {}
    if (base.isFullscreen) return base;

    const debugOn = window.__etchedDebugBottomBar === true;
    const debugLines = [];
    const fractions = [0.05, 0.2, 0.35, 0.5, 0.65, 0.8, 0.95];
    const offsets = [6, 20, 45, 80];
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
          const cand = bbValidateCandidate(cur, vw, vh);
          if (cand) {
            if (debugOn) {
              debugLines.push(
                cand.tagName + " role=" + cand.role + " pos=" + cand.positionKind +
                " h=" + Math.round(cand.heightCssPx) + " gap=" + Math.round(cand.bottomGapCssPx) +
                " w=" + cand.widthRatio.toFixed(2) + " op=" + cand.opacity.toFixed(2) +
                " interactive=" + cand.interactiveChildren + " kind=" + cand.candidateKind +
                " id=" + cand.candidateId,
              );
            }
            if (!best || cand.interactiveChildren > best.interactiveChildren ||
                (cand.interactiveChildren === best.interactiveChildren && cand.widthRatio > best.widthRatio)) {
              best = cand;
            }
            break; // innermost qualifying element only
          }
          cur = cur.parentElement;
          hops++;
        }
      }
      if (best && off <= 20) break;
    }
    if (best) {
      base.conflict = true;
      base.widthRatio = best.widthRatio;
      base.heightCssPx = best.heightCssPx;
      base.bottomGapCssPx = best.bottomGapCssPx;
      base.positionKind = best.positionKind;
      base.interactiveChildren = best.interactiveChildren;
      base.opacity = best.opacity;
      base.role = best.role;
      base.tagName = best.tagName;
      base.candidateId = best.candidateId;
      base.candidateKind = best.candidateKind;
      base.isAnimating = best.isAnimating;
      base.inIframe = best.inIframe;
    }
    if (debugOn) {
      base.debugLog = (best ? "decision=conflict " : "decision=none ") + debugLines.join("; ");
    }
    return base;
  }

  function emitBottomProbe(reason, force) {
    if (!bottomProbeEnabled) return;
    const payload = probeBottomBarGeometry();
    payload.reason = reason || "probe";
    const key = [
      payload.conflict ? "1" : "0",
      Math.round(payload.widthRatio * 100),
      Math.round(payload.heightCssPx),
      Math.round(payload.bottomGapCssPx),
      payload.positionKind,
      payload.candidateId || "",
      payload.candidateKind || "",
      payload.interactiveChildren || 0,
      payload.isFullscreen ? "F" : "-",
    ].join("|");
    if (!force && key === lastBottomKey) return;
    lastBottomKey = key;
    try {
      browser.runtime.sendMessage(payload);
    } catch (_) {}
  }

  function queueBottomProbe(reason, force) {
    if (!bottomProbeEnabled) return;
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

  let bottomProbeEnabled = false;
  let bottomResizeObserver = null;
  let bottomMutationObserver = null;
  let bottomMutationPasses = 0;
  const MAX_BOTTOM_MUTATION_PASSES = 20;

  function disconnectBottomObservers() {
    if (bottomResizeObserver) {
      try { bottomResizeObserver.disconnect(); } catch (_) {}
      bottomResizeObserver = null;
    }
    if (bottomMutationObserver) {
      try { bottomMutationObserver.disconnect(); } catch (_) {}
      bottomMutationObserver = null;
    }
  }

  function attachBottomObservers() {
    if (!bottomProbeEnabled) return;
    bottomMutationPasses = 0;
    if (!bottomResizeObserver && typeof ResizeObserver === "function" && document.body) {
      try {
        bottomResizeObserver = new ResizeObserver(() => {
          if (bottomProbeEnabled) queueBottomProbe("resize", false);
        });
        bottomResizeObserver.observe(document.body);
      } catch (_) {
        bottomResizeObserver = null;
      }
    }
    if (!bottomMutationObserver && typeof MutationObserver === "function") {
      try {
        bottomMutationObserver = new MutationObserver(() => {
          if (!bottomProbeEnabled) {
            disconnectBottomObservers();
            return;
          }
          bottomMutationPasses += 1;
          if (bottomMutationPasses > MAX_BOTTOM_MUTATION_PASSES) {
            disconnectBottomObservers();
            return;
          }
          queueBottomProbe("mutation", false);
        });
        bottomMutationObserver.observe(document.documentElement, {
          childList: true,
          subtree: true,
          attributes: true,
          attributeFilter: ["style", "class"],
        });
      } catch (_) {
        bottomMutationObserver = null;
      }
    }
  }

  function setBottomProbeEnabled(next) {
    bottomProbeEnabled = !!next;
    if (bottomProbeEnabled) {
      attachBottomObservers();
    } else {
      disconnectBottomObservers();
    }
  }

  if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
    browser.runtime.sendMessage({ type: "query_bottom_probe_config" }).then((resp) => {
      if (resp && resp.enabled) {
        setBottomProbeEnabled(true);
        emitBottomProbe("initial", true);
      } else {
        setBottomProbeEnabled(false);
      }
    }).catch(() => {});
  }

  try {
    const darkMq = window.matchMedia("(prefers-color-scheme: dark)");
    if (darkMq && typeof darkMq.addEventListener === "function") {
      darkMq.addEventListener("change", () => emitProbe("color_scheme_change", true));
    }
  } catch (_) {}

  let lastFaviconKey = "";
  let faviconTimer = null;

  function collectFaviconCandidates() {
    const out = [];
    try {
      const links = document.querySelectorAll("link[rel]");
      for (const link of links) {
        if (out.length >= 16) break;
        const rel = (link.getAttribute("rel") || "").trim().toLowerCase();
        if (!rel) continue;
        const tokens = rel.split(/\s+/);
        if (tokens.includes("mask-icon")) continue;
        const isIcon =
          tokens.includes("icon") ||
          tokens.includes("apple-touch-icon") ||
          tokens.includes("apple-touch-icon-precomposed");
        if (!isIcon) continue;
        const rawHref = (link.getAttribute("href") || "").trim();
        if (!rawHref) continue;
        let absUrl = rawHref;
        try {
          absUrl = new URL(rawHref, document.baseURI || location.href).href;
        } catch (_) {}
        out.push({
          url: absUrl,
          rel,
          sizes: (link.getAttribute("sizes") || "").trim() || null,
          type: (link.getAttribute("type") || "").trim() || null,
        });
      }
    } catch (_) {}
    return out;
  }

  function emitFaviconCandidates(force) {
    try {
      const candidates = collectFaviconCandidates();
      const key = `${location.href}|${JSON.stringify(candidates)}`;
      if (!force && key === lastFaviconKey) return;
      lastFaviconKey = key;
      if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
        browser.runtime.sendMessage({
          type: "favicon_candidates",
          url: location.href,
          candidates,
        }).catch(() => {});
      }
    } catch (_) {}
  }

  function queueFaviconEmit() {
    if (faviconTimer !== null) return;
    faviconTimer = setTimeout(() => {
      faviconTimer = null;
      emitFaviconCandidates(false);
    }, 500);
  }

  if (typeof MutationObserver === "function" && document.head) {
    try {
      const headObserver = new MutationObserver(() => queueFaviconEmit());
      headObserver.observe(document.head, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ["rel", "href", "sizes", "type"],
      });
    } catch (_) {}
  }

  window.addEventListener("popstate", () => {
    lastPayloadKey = "";
    lastBottomKey = "";
    emitProbe("popstate", true);
    if (bottomProbeEnabled) {
      attachBottomObservers();
      emitBottomProbe("popstate", true);
    }
    emitFaviconCandidates(false);
    scheduleSettleSeries("popstate");
  }, { passive: true });

  window.addEventListener("hashchange", () => {
    lastPayloadKey = "";
    lastBottomKey = "";
    emitProbe("hashchange", true);
    if (bottomProbeEnabled) {
      attachBottomObservers();
      emitBottomProbe("hashchange", true);
    }
    emitFaviconCandidates(false);
    scheduleSettleSeries("hashchange");
  }, { passive: true });

  window.addEventListener("pageshow", () => {
    emitProbe("pageshow", true);
    emitBottomProbe("pageshow", true);
    emitFaviconCandidates(false);
    scheduleSettleSeries("pageshow");
  }, { passive: true });

  window.addEventListener("load", () => {
    emitProbe("window_load", false);
    queueBottomProbe("window_load", false);
    emitFaviconCandidates(false);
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
      if (msg && msg.type === "bottom_probe_config") {
        setBottomProbeEnabled(msg.enabled !== false);
        if (bottomProbeEnabled) emitBottomProbe("config_enabled", true);
        return;
      }
      if (msg && msg.type === "probe_now") {
        lastPayloadKey = "";
        lastBottomKey = "";
        emitProbe(msg.reason || "native_request", true);
        if (bottomProbeEnabled) {
          attachBottomObservers();
          emitBottomProbe(msg.reason || "native_request", true);
        }
        emitFaviconCandidates(true);
        scheduleSettleSeries("native_probe");
      }
    });
  }

  emitProbe("initial", true);
  emitBottomProbe("initial", true);
  emitFaviconCandidates(true);
  scheduleSettleSeries("initial");
})();
