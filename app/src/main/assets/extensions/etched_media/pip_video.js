// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

(function () {
  if (window !== window.top) return;
  if (window.__etchedPipBridgeInstalled) return;
  window.__etchedPipBridgeInstalled = true;

  const state = {
    expected: false,
    allowPause: false,
    video: null,
    hadControls: false,
    ancestors: [],
    resizeObserver: null,
    mutationObserver: null,
    alignFrame: null,
    alignTimer: null,
    resizeHandler: null,
    fullscreenHandler: null,
    pauseRecoverHandler: null,
    pauseRecoverVideo: null,
    lastMetaWidth: 0,
    lastMetaHeight: 0,
    lastMetaUrl: "",
    latestNonce: "",
    latestRequestId: 0,
    navigationGeneration: 0
  };

  const pageWin = window.wrappedJSObject || window;
  const pageDoc = document.wrappedJSObject || document;
  const wrapFn = typeof exportFunction === "function"
    ? (fn) => exportFunction(fn, pageWin)
    : (fn) => fn;

  function makePagePropDesc(getterOrValue, isGetter) {
    const d = new pageWin.Object();
    if (isGetter) {
      d.get = wrapFn(getterOrValue);
    } else {
      d.value = getterOrValue;
      d.writable = true;
    }
    d.configurable = true;
    return d;
  }

  const isYoutubeHost = /(^|\.)youtube(?:-nocookie)?\.com$/.test(location.hostname);
  if (isYoutubeHost) {
    try {
      const falseGetter = () => false;
      const visibleGetter = () => "visible";
      const docProto = pageWin.Document && pageWin.Document.prototype;
      if (docProto) {
        pageWin.Object.defineProperty(docProto, "hidden", makePagePropDesc(falseGetter, true));
        pageWin.Object.defineProperty(docProto, "visibilityState", makePagePropDesc(visibleGetter, true));
        pageWin.Object.defineProperty(docProto, "webkitHidden", makePagePropDesc(falseGetter, true));
        pageWin.Object.defineProperty(docProto, "webkitVisibilityState", makePagePropDesc(visibleGetter, true));
      }
      pageWin.Object.defineProperty(pageDoc, "hidden", makePagePropDesc(falseGetter, true));
      pageWin.Object.defineProperty(pageDoc, "visibilityState", makePagePropDesc(visibleGetter, true));
      pageWin.Object.defineProperty(pageDoc, "webkitHidden", makePagePropDesc(falseGetter, true));
      pageWin.Object.defineProperty(pageDoc, "webkitVisibilityState", makePagePropDesc(visibleGetter, true));
    } catch (_) {}
    const stopVis = (event) => { event.stopImmediatePropagation(); };
    window.addEventListener("visibilitychange", stopVis, true);
    document.addEventListener("visibilitychange", stopVis, true);
    window.addEventListener("webkitvisibilitychange", stopVis, true);
    document.addEventListener("webkitvisibilitychange", stopVis, true);
  } else {
    const stopPipVis = (event) => {
      if (state.expected) event.stopImmediatePropagation();
    };
    window.addEventListener("visibilitychange", stopPipVis, true);
    document.addEventListener("visibilitychange", stopPipVis, true);
    window.addEventListener("webkitvisibilitychange", stopPipVis, true);
    document.addEventListener("webkitvisibilitychange", stopPipVis, true);
  }

  const xrayPause = HTMLMediaElement.prototype.pause;

  function syncPlayingUi(video) {
    if (!video || !video.isConnected || video.paused || video.ended) return;
    try {
      video.dispatchEvent(new Event("play"));
      video.dispatchEvent(new Event("playing"));
    } catch (_) {}
  }

  function uninstallVideoPauseGuard(video) {
    if (state.pauseRecoverVideo && state.pauseRecoverHandler) {
      try {
        state.pauseRecoverVideo.removeEventListener("pause", state.pauseRecoverHandler, true);
      } catch (_) {}
      state.pauseRecoverVideo = null;
      state.pauseRecoverHandler = null;
    }
    if (!video) return;
    try {
      const rawVideo = video.wrappedJSObject || video;
      if (pageWin.Reflect && typeof pageWin.Reflect.deleteProperty === "function") {
        pageWin.Reflect.deleteProperty(rawVideo, "pause");
      } else {
        delete rawVideo.pause;
      }
    } catch (_) {}
  }

  function installVideoPauseGuard(video) {
    if (!video) return;
    uninstallVideoPauseGuard(video);
    const recoverHandler = () => {
      if (!state.expected || state.allowPause || video.ended) return;
      setTimeout(() => {
        if (state.expected && !state.allowPause && video.isConnected && video.paused && !video.ended) {
          try {
            const p = video.play();
            if (p && typeof p.catch === "function") p.catch(() => {});
          } catch (_) {}
          syncPlayingUi(video);
        }
      }, 0);
    };
    try {
      video.addEventListener("pause", recoverHandler, true);
      state.pauseRecoverVideo = video;
      state.pauseRecoverHandler = recoverHandler;
    } catch (_) {}
    try {
      const rawVideo = video.wrappedJSObject || video;
      const noopPause = wrapFn(function () {
        if (video.ended || !state.expected || state.allowPause) {
          uninstallVideoPauseGuard(video);
          return xrayPause.call(video);
        }
        setTimeout(() => {
          if (state.expected && !state.allowPause) {
            syncPlayingUi(video);
          }
        }, 0);
      });
      pageWin.Object.defineProperty(rawVideo, "pause", makePagePropDesc(noopPause, false));
    } catch (_) {}
  }

  const ROOT_ATTR = "data-etched-pip";
  const VIDEO_ATTR = "data-etched-pip-video";
  const ANCESTOR_ATTR = "data-etched-pip-ancestor";
  const STYLE_ATTR = "data-etched-pip-style";

  function findBestVideo() {
    const videos = Array.from(document.querySelectorAll("video"));
    if (!videos.length) return null;
    const playing = videos.find((v) => v.isConnected && !v.paused && !v.ended && v.readyState >= 2);
    if (playing) return playing;
    let best = null;
    let bestArea = -1;
    for (const v of videos) {
      if (!v.isConnected || v.readyState < 1) continue;
      const r = v.getBoundingClientRect();
      const area = Math.max(0, r.width) * Math.max(0, r.height);
      if (area > bestArea) {
        bestArea = area;
        best = v;
      }
    }
    return best || videos[0];
  }

  function alignPipVideo(video) {
    if (!state.expected || !video || !video.isConnected || state.video !== video) return;
    video.style.setProperty("--etched-pip-x", "0px");
    video.style.setProperty("--etched-pip-y", "0px");
    let offsetX = 0;
    let offsetY = 0;
    for (let pass = 0; pass < 2; pass += 1) {
      const bounds = video.getBoundingClientRect();
      const scaleX = bounds.width / (video.offsetWidth || bounds.width || 1);
      const scaleY = bounds.height / (video.offsetHeight || bounds.height || 1);
      if (!Number.isFinite(scaleX) || scaleX <= 0 || !Number.isFinite(scaleY) || scaleY <= 0) return;
      offsetX -= bounds.left / scaleX;
      offsetY -= bounds.top / scaleY;
      // YouTube mobile/desktop player containers can introduce sub-container top offsets
      if (isYoutubeHost && pass === 0 && bounds.width > 0 && bounds.height > 0) {
        const vw = video.videoWidth || 0;
        const vh = video.videoHeight || 0;
        if (vw > 0 && vh > 0) {
          document.documentElement.style.setProperty("--etched-pip-aspect", `${vw} / ${vh}`);
        }
      }
      video.style.setProperty("--etched-pip-x", `${offsetX}px`);
      video.style.setProperty("--etched-pip-y", `${offsetY}px`);
    }
  }

  function scheduleAlign() {
    const video = state.video;
    if (!state.expected || !video || !video.isConnected) return;
    if (state.alignFrame !== null) cancelAnimationFrame(state.alignFrame);
    state.alignFrame = requestAnimationFrame(() => {
      state.alignFrame = null;
      if (state.expected && state.video && state.video.isConnected) {
        alignPipVideo(state.video);
      }
    });
    if (state.alignTimer !== null) clearTimeout(state.alignTimer);
    state.alignTimer = setTimeout(() => {
      state.alignTimer = null;
      if (state.expected && state.video && state.video.isConnected) {
        alignPipVideo(state.video);
      }
    }, 120);
  }

  function reattachIfSwapped() {
    if (!state.expected) return;
    const current = state.video;
    const candidate = findBestVideo();
    if (candidate && (!current || !current.isConnected || (current.paused && !candidate.paused))) {
      applyVideoTarget(candidate);
    }
  }

  function clearVideoTarget(prevVideo) {
    if (!prevVideo) return;
    uninstallVideoPauseGuard(prevVideo);
    if (state.hadControls) prevVideo.setAttribute("controls", "");
    prevVideo.style.removeProperty("--etched-pip-x");
    prevVideo.style.removeProperty("--etched-pip-y");
    prevVideo.removeAttribute(VIDEO_ATTR);
    state.hadControls = false;
  }

  function applyVideoTarget(video) {
    if (state.video && state.video !== video) {
      clearVideoTarget(state.video);
    }
    state.video = video;
    installVideoPauseGuard(video);
    state.hadControls = video.hasAttribute("controls");
    if (state.hadControls) video.removeAttribute("controls");

    for (const a of state.ancestors) {
      a.removeAttribute(ANCESTOR_ATTR);
    }
    const ancestors = [];
    for (let el = video.parentElement; el && el !== document.body && el !== document.documentElement; el = el.parentElement) {
      el.setAttribute(ANCESTOR_ATTR, "");
      ancestors.push(el);
    }
    state.ancestors = ancestors;
    video.setAttribute(VIDEO_ATTR, "");
    if (video.videoWidth > 0 && video.videoHeight > 0) {
      document.documentElement.style.setProperty("--etched-pip-aspect", `${video.videoWidth} / ${video.videoHeight}`);
    }
    alignPipVideo(video);
  }

  function clearIsolation() {
    state.expected = false;
    state.allowPause = false;
    if (state.alignFrame !== null) {
      cancelAnimationFrame(state.alignFrame);
      state.alignFrame = null;
    }
    if (state.alignTimer !== null) {
      clearTimeout(state.alignTimer);
      state.alignTimer = null;
    }
    if (state.resizeObserver) {
      state.resizeObserver.disconnect();
      state.resizeObserver = null;
    }
    if (state.mutationObserver) {
      state.mutationObserver.disconnect();
      state.mutationObserver = null;
    }
    if (state.resizeHandler) {
      window.removeEventListener("resize", state.resizeHandler);
      state.resizeHandler = null;
    }
    if (state.fullscreenHandler) {
      document.removeEventListener("fullscreenchange", state.fullscreenHandler, true);
      document.removeEventListener("webkitfullscreenchange", state.fullscreenHandler, true);
      state.fullscreenHandler = null;
    }
    const prevVideo = state.video;
    clearVideoTarget(prevVideo);
    state.video = null;
    for (const a of state.ancestors) {
      a.removeAttribute(ANCESTOR_ATTR);
    }
    state.ancestors = [];
    document.documentElement?.style?.removeProperty("--etched-pip-aspect");
    document.documentElement?.removeAttribute(ROOT_ATTR);
    const style = document.querySelector(`style[${STYLE_ATTR}]`);
    if (style && style.parentNode) style.parentNode.removeChild(style);
    if (prevVideo && prevVideo.isConnected && !prevVideo.paused && !prevVideo.ended) {
      syncPlayingUi(prevVideo);
      setTimeout(() => syncPlayingUi(prevVideo), 80);
    }
  }

  function applyCssIsolation(video) {
    document.documentElement.setAttribute(ROOT_ATTR, "");

    if (!document.querySelector(`style[${STYLE_ATTR}]`)) {
      const style = document.createElement("style");
      style.setAttribute(STYLE_ATTR, "");
      style.textContent = `
html[${ROOT_ATTR}],
html[${ROOT_ATTR}] body {
  width: 100vw !important;
  height: 100vh !important;
  margin: 0 !important;
  padding: 0 !important;
  overflow: hidden !important;
  background: #000 !important;
}
html[${ROOT_ATTR}] body * {
  visibility: hidden !important;
}
html[${ROOT_ATTR}] body [${ANCESTOR_ATTR}] {
  visibility: visible !important;
  background: transparent !important;
  overflow: visible !important;
  clip-path: none !important;
  contain: none !important;
  transform: none !important;
  translate: none !important;
  scale: none !important;
  filter: none !important;
  perspective: none !important;
  border-radius: 0 !important;
  mask: none !important;
  will-change: auto !important;
}
html[${ROOT_ATTR}] video[${VIDEO_ATTR}] {
  visibility: visible !important;
  display: block !important;
  position: fixed !important;
  inset: 0 !important;
  top: 0 !important;
  left: 0 !important;
  width: 100vw !important;
  height: 100vh !important;
  aspect-ratio: var(--etched-pip-aspect, auto) !important;
  max-width: none !important;
  max-height: none !important;
  margin: 0 !important;
  transform: translate3d(var(--etched-pip-x, 0px), var(--etched-pip-y, 0px), 0) !important;
  object-fit: contain !important;
  background: #000 !important;
  z-index: 2147483647 !important;
}
`;
      (document.head || document.documentElement).appendChild(style);
    }

    applyVideoTarget(video);
  }

  function attachIsolationObservers(video) {
    if (!state.resizeObserver) {
      state.resizeObserver = new ResizeObserver(scheduleAlign);
      state.resizeObserver.observe(video);
      for (let el = video.parentElement; el; el = el.parentElement) {
        state.resizeObserver.observe(el);
      }
    }
    if (!state.mutationObserver && document.body) {
      state.mutationObserver = new MutationObserver(() => reattachIfSwapped());
      state.mutationObserver.observe(document.body, { childList: true, subtree: true });
    }
    if (!state.resizeHandler) {
      state.resizeHandler = scheduleAlign;
      window.addEventListener("resize", state.resizeHandler);
    }
    if (!state.fullscreenHandler) {
      state.fullscreenHandler = () => {
        if (!state.expected) return;
        const activeVideo = state.video && state.video.isConnected ? state.video : findBestVideo();
        if (activeVideo && (!document.fullscreenElement || document.fullscreenElement !== activeVideo)) {
          applyCssIsolation(activeVideo);
        }
        reattachIfSwapped();
        scheduleAlign();
      };
      document.addEventListener("fullscreenchange", state.fullscreenHandler, true);
      document.addEventListener("webkitfullscreenchange", state.fullscreenHandler, true);
    }
  }

  function enableIsolation() {
    const video = findBestVideo();
    if (!video) return { prepared: false };

    state.expected = true;
    state.allowPause = false;
    state.video = video;
    installVideoPauseGuard(video);

    if (document.fullscreenElement === video) {
      attachIsolationObservers(video);
      return {
        prepared: true,
        videoWidth: video.videoWidth || 0,
        videoHeight: video.videoHeight || 0
      };
    }

    applyCssIsolation(video);
    attachIsolationObservers(video);
    scheduleAlign();
    return {
      prepared: true,
      videoWidth: video.videoWidth || 0,
      videoHeight: video.videoHeight || 0
    };
  }

  function isNewerOrMatchingRequest(msg) {
    const reqId = Number(msg.requestId) || 0;
    const nonce = typeof msg.nonce === "string" ? msg.nonce : "";
    if (!nonce && reqId === 0) return true; // disconnect cleanup fallback
    if (nonce !== state.latestNonce) {
      state.latestNonce = nonce;
      state.latestRequestId = reqId;
      state.navigationGeneration = Number(msg.navigationGeneration) || 0;
      return true;
    }
    if (reqId < state.latestRequestId) return false;
    state.latestRequestId = reqId;
    state.navigationGeneration = Number(msg.navigationGeneration) || 0;
    return true;
  }

  function reportVideoMeta(candidate) {
    const v = candidate instanceof HTMLVideoElement ? candidate : findBestVideo();
    if (!v || !v.isConnected) return;
    const w = Number(v.videoWidth) || 0;
    const h = Number(v.videoHeight) || 0;
    if (w <= 0 || h <= 0) return;
    const url = location.href || "";
    if (w === state.lastMetaWidth && h === state.lastMetaHeight && url === state.lastMetaUrl) return;
    state.lastMetaWidth = w;
    state.lastMetaHeight = h;
    state.lastMetaUrl = url;
    try {
      const res = browser.runtime.sendMessage({
        type: "pip_video_meta",
        videoWidth: w,
        videoHeight: h
      });
      if (res && typeof res.catch === "function") res.catch(() => {});
    } catch (_) {}
  }

  const onVideoMetaEvent = (event) => {
    const target = event && event.target;
    if (target instanceof HTMLVideoElement) {
      reportVideoMeta(target);
    }
  };
  document.addEventListener("loadedmetadata", onVideoMetaEvent, true);
  document.addEventListener("play", onVideoMetaEvent, true);
  document.addEventListener("playing", onVideoMetaEvent, true);
  document.addEventListener("resize", onVideoMetaEvent, true);

  browser.runtime.onMessage.addListener((msg) => {
    if (!msg) return undefined;
    if (msg.type === "pip_control") {
      if (msg.action === "pause") {
        state.allowPause = true;
        const v = state.video || findBestVideo();
        uninstallVideoPauseGuard(v);
        if (v && !v.paused) {
          try { xrayPause.call(v); } catch (_) {}
        }
      } else if (msg.action === "play") {
        state.allowPause = false;
        if (state.expected && state.video) {
          installVideoPauseGuard(state.video);
        }
      }
      return Promise.resolve({ ok: true });
    }
    if (msg.type !== "pip_video") return undefined;
    if (!isNewerOrMatchingRequest(msg)) {
      return Promise.resolve({
        prepared: false,
        ignored: true,
        requestId: msg.requestId || 0
      });
    }
    if (msg.expected) return Promise.resolve(enableIsolation());
    clearIsolation();
    return Promise.resolve({ prepared: false, restored: true });
  });
})();
