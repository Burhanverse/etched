(function () {
  if (window.__etchedPipBridgeInstalled) return;
  window.__etchedPipBridgeInstalled = true;

  const state = {
    expected: false,
    allowPause: false,
    video: null,
    hadControls: false,
    ancestors: [],
    resizeObserver: null,
    alignFrame: null,
    resizeHandler: null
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

  function collectVideos(doc, out) {
    try {
      doc.querySelectorAll("video").forEach((v) => out.push(v));
      doc.querySelectorAll("iframe").forEach((frame) => {
        try {
          if (frame.contentDocument) collectVideos(frame.contentDocument, out);
        } catch (_) {}
      });
    } catch (_) {}
  }

  function findBestVideo() {
    const videos = [];
    collectVideos(document, videos);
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
      alignPipVideo(video);
    });
  }

  function clearIsolation() {
    state.expected = false;
    state.allowPause = false;
    if (state.alignFrame !== null) {
      cancelAnimationFrame(state.alignFrame);
      state.alignFrame = null;
    }
    if (state.resizeObserver) {
      state.resizeObserver.disconnect();
      state.resizeObserver = null;
    }
    if (state.resizeHandler) {
      window.removeEventListener("resize", state.resizeHandler);
      state.resizeHandler = null;
    }
    const prevVideo = state.video;
    if (state.video) {
      uninstallVideoPauseGuard(prevVideo);
      if (state.hadControls) state.video.setAttribute("controls", "");
      state.video.style.removeProperty("--etched-pip-x");
      state.video.style.removeProperty("--etched-pip-y");
      state.video.removeAttribute(VIDEO_ATTR);
      state.video = null;
    }
    state.hadControls = false;
    for (const a of state.ancestors) {
      a.removeAttribute(ANCESTOR_ATTR);
    }
    state.ancestors = [];
    document.documentElement?.removeAttribute(ROOT_ATTR);
    const style = document.querySelector(`style[${STYLE_ATTR}]`);
    if (style && style.parentNode) style.parentNode.removeChild(style);
    if (prevVideo && prevVideo.isConnected && !prevVideo.paused && !prevVideo.ended) {
      syncPlayingUi(prevVideo);
      setTimeout(() => syncPlayingUi(prevVideo), 80);
    }
  }

  function enableIsolation() {
    if (document.fullscreenElement) return { prepared: false };
    const video = findBestVideo();
    if (!video) return { prepared: false };

    if (state.video && state.video !== video) clearIsolation();
    state.expected = true;
    state.allowPause = false;
    state.video = video;
    installVideoPauseGuard(video);
    state.hadControls = video.hasAttribute("controls");
    if (state.hadControls) video.removeAttribute("controls");

    const ancestors = [];
    for (let el = video.parentElement; el && el !== document.body && el !== document.documentElement; el = el.parentElement) {
      const cs = getComputedStyle(el);
      const clipsOrTransforms = [
        cs.transform, cs.translate, cs.scale, cs.filter,
        cs.perspective, cs.clipPath, cs.mask, cs.contain
      ].some((v) => v && v !== "none") || [cs.overflowX, cs.overflowY].some((v) => v && v !== "visible");
      if (clipsOrTransforms) {
        el.setAttribute(ANCESTOR_ATTR, "");
        ancestors.push(el);
      }
    }
    state.ancestors = ancestors;

    video.setAttribute(VIDEO_ATTR, "");
    document.documentElement.setAttribute(ROOT_ATTR, "");

    if (!document.querySelector(`style[${STYLE_ATTR}]`)) {
      const style = document.createElement("style");
      style.setAttribute(STYLE_ATTR, "");
      style.textContent = `
html[${ROOT_ATTR}],
html[${ROOT_ATTR}] body {
  width: 100% !important;
  height: 100% !important;
  margin: 0 !important;
  padding: 0 !important;
  overflow: hidden !important;
  background: #000 !important;
}
html[${ROOT_ATTR}] body * {
  visibility: hidden !important;
}
html[${ROOT_ATTR}] [${ANCESTOR_ATTR}] {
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
  width: 100vw !important;
  height: 100vh !important;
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

    if (!state.resizeObserver) {
      state.resizeObserver = new ResizeObserver(scheduleAlign);
      state.resizeObserver.observe(video);
      for (let el = video.parentElement; el; el = el.parentElement) {
        state.resizeObserver.observe(el);
      }
    }
    if (!state.resizeHandler) {
      state.resizeHandler = scheduleAlign;
      window.addEventListener("resize", state.resizeHandler);
    }

    alignPipVideo(video);
    scheduleAlign();
    return {
      prepared: true,
      videoWidth: video.videoWidth || 0,
      videoHeight: video.videoHeight || 0
    };
  }

  if (self === top) {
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
      if (msg.expected) return Promise.resolve(enableIsolation());
      clearIsolation();
      return Promise.resolve({ prepared: false });
    });
  }
})();
