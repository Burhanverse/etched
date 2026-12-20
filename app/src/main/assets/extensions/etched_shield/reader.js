// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

// Etched reader view: injected into the active tab by background.js on request.
// Running it again (or on a page already in reader view) restores the original page.
(() => {
  if (document.documentElement.dataset.etchedReader === "1") {
    location.reload();
    return;
  }

  const DROP = "script,style,noscript,iframe,form,nav,aside,footer,header,button,input,select,textarea,svg,canvas,[aria-hidden=true],[role=navigation],[role=banner],[role=complementary]";
  const KEEP = new Set(["P", "H1", "H2", "H3", "H4", "H5", "H6", "UL", "OL", "LI", "BLOCKQUOTE", "PRE", "CODE", "FIGURE", "FIGCAPTION", "IMG", "PICTURE", "SOURCE", "A", "EM", "STRONG", "B", "I", "BR", "HR", "TABLE", "THEAD", "TBODY", "TR", "TD", "TH", "SUP", "SUB"]);

  // Pick the element holding the most paragraph text (prefers <article>/<main>).
  function score(el) {
    let total = 0;
    el.querySelectorAll("p").forEach((p) => { total += p.textContent.trim().length; });
    return total;
  }
  let best = null;
  let bestScore = 0;
  const candidates = document.querySelectorAll("article, main, [role=main], div, section");
  candidates.forEach((el) => {
    const s = score(el) * (el.matches("article, main, [role=main]") ? 1.5 : 1);
    // Prefer the deepest element that still holds most of the text.
    if (s > bestScore * 1.05 || (best && best.contains(el) && s >= bestScore * 0.85)) {
      best = el;
      bestScore = s;
    }
  });
  if (!best || bestScore < 300) {
    alertBanner("Reader view isn't available for this page.");
    return;
  }

  const content = best.cloneNode(true);
  content.querySelectorAll(DROP).forEach((n) => n.remove());
  function isSafeReaderUrl(raw) {
    if (!raw || typeof raw !== "string") return false;
    const cleaned = raw.replace(/[\u0000-\u0020\u007F]/g, "").trim();
    if (!cleaned) return false;
    if (cleaned.startsWith("#") || cleaned.startsWith("/")) return true;
    const lower = cleaned.toLowerCase();
    if (/^(javascript|vbscript|data|file|blob|about):/.test(lower)) return false;
    return /^https?:/.test(lower) || !/^[a-z][a-z0-9+.-]*:/.test(lower);
  }

  // Unwrap layout tags, keep text-bearing ones; strip attributes except sanitized src/href/alt.
  content.querySelectorAll("*").forEach((n) => {
    if (!KEEP.has(n.tagName)) {
      n.replaceWith(...n.childNodes);
      return;
    }
    for (const attr of Array.from(n.attributes)) {
      if (!["src", "srcset", "href", "alt"].includes(attr.name)) n.removeAttribute(attr.name);
    }
    const href = n.getAttribute("href");
    if (href !== null && !isSafeReaderUrl(href)) n.removeAttribute("href");
    const src = n.getAttribute("src");
    if (src !== null && !isSafeReaderUrl(src)) n.removeAttribute("src");
    const srcset = n.getAttribute("srcset");
    if (srcset !== null) {
      const safeEntries = srcset
        .split(",")
        .map((entry) => entry.trim())
        .filter((entry) => {
          const urlPart = entry.split(/\s+/)[0] || "";
          return isSafeReaderUrl(urlPart);
        });
      if (safeEntries.length) n.setAttribute("srcset", safeEntries.join(", "));
      else n.removeAttribute("srcset");
    }
    if (n.tagName === "IMG" && !n.getAttribute("src")) {
      const lazy = n.getAttribute("srcset");
      if (!lazy) n.remove();
    }
  });

  const title = (document.querySelector("h1")?.textContent || document.title || "").trim();
  const site = location.hostname.replace(/^www\./, "");
  const words = content.textContent.trim().split(/\s+/).length;
  const minutes = Math.max(1, Math.round(words / 220));

  const style = `
    :root { color-scheme: light dark; }
    html, body { margin: 0; background: Canvas; color: CanvasText; }
    body { font: 19px/1.65 Georgia, "Noto Serif", serif; padding: 28px 20px 140px; max-width: 42em; margin: 0 auto; }
    .etched-meta { font: 14px/1.4 system-ui, sans-serif; opacity: .65; margin-bottom: 6px; }
    h1 { font: 700 28px/1.25 system-ui, sans-serif; margin: 0 0 24px; }
    h2, h3, h4 { font-family: system-ui, sans-serif; line-height: 1.3; margin: 1.6em 0 .5em; }
    img, picture, figure { max-width: 100%; height: auto; margin: 1em 0; border-radius: 12px; }
    figcaption { font: 14px/1.4 system-ui, sans-serif; opacity: .7; }
    a { color: LinkText; }
    pre { overflow-x: auto; padding: 12px; border-radius: 10px; background: color-mix(in srgb, CanvasText 8%, Canvas); }
    blockquote { margin: 1em 0; padding-left: 1em; border-left: 3px solid color-mix(in srgb, CanvasText 30%, Canvas); }
    table { border-collapse: collapse; display: block; overflow-x: auto; }
    td, th { border: 1px solid color-mix(in srgb, CanvasText 20%, Canvas); padding: 4px 8px; }
  `;

  const firstHeading = content.querySelector("h1");
  if (firstHeading && firstHeading.textContent.trim() === title) firstHeading.remove();

  document.documentElement.dataset.etchedReader = "1";
  document.head.innerHTML = "";
  const meta = document.createElement("meta");
  meta.name = "viewport";
  meta.content = "width=device-width, initial-scale=1";
  const st = document.createElement("style");
  st.textContent = style;
  const t = document.createElement("title");
  t.textContent = title;
  document.head.append(meta, st, t);

  const body = document.createElement("body");
  const m = document.createElement("div");
  m.className = "etched-meta";
  m.textContent = `${site} · ${minutes} min read`;
  const h = document.createElement("h1");
  h.textContent = title;
  body.append(m, h, content);
  document.body.replaceWith(body);
  window.scrollTo(0, 0);

  function alertBanner(text) {
    const b = document.createElement("div");
    b.textContent = text;
    b.style.cssText = "position:fixed;left:16px;right:16px;top:16px;z-index:2147483647;padding:12px 16px;border-radius:14px;font:15px system-ui,sans-serif;background:CanvasText;color:Canvas;box-shadow:0 4px 16px rgba(0,0,0,.3)";
    document.documentElement.appendChild(b);
    setTimeout(() => b.remove(), 2500);
  }
})();
