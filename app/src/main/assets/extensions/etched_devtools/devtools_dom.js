// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

window.__etchedDtDom = function (req) {
  var HL = "__etched_devtools_hl";
  var STYLES = [
    "display", "position", "width", "height", "color", "background-color", "font-size", "font-family",
    "font-weight", "line-height", "text-align", "opacity", "overflow", "z-index", "visibility",
    "flex-direction", "justify-content", "align-items", "box-sizing", "cursor"
  ];
  var SIDES = ["top", "right", "bottom", "left"];
  var MAX_CHILDREN = 250;
  var MAX_HTML_CHARS = 32768;

  function elementChildren(node) {
    var out = [];
    for (var i = 0; i < node.children.length; i++) {
      if (node.children[i].id !== HL) out.push(node.children[i]);
    }
    return out;
  }

  function resolve(path) {
    var node = document.documentElement;
    if (!node) return null;
    for (var i = 0; i < path.length; i++) {
      node = elementChildren(node)[path[i]];
      if (!node) return null;
    }
    return node;
  }

  function ownText(node) {
    var text = "";
    for (var i = 0; i < node.childNodes.length; i++) {
      if (node.childNodes[i].nodeType === 3) text += node.childNodes[i].nodeValue;
    }
    return text.slice(0, 4000);
  }

  function setOwnText(node, value) {
    var first = null;
    var nodes = Array.prototype.slice.call(node.childNodes);
    nodes.forEach(function (child) {
      if (child.nodeType !== 3) return;
      if (!first) first = child;
      else node.removeChild(child);
    });
    if (first) first.nodeValue = value;
    else node.insertBefore(document.createTextNode(value), node.firstChild);
  }

  function directText(node) {
    var text = "";
    for (var i = 0; i < node.childNodes.length; i++) {
      if (node.childNodes[i].nodeType === 3) text += node.childNodes[i].nodeValue;
    }
    return text.replace(/\s+/g, " ").trim();
  }

  function className(node) {
    return typeof node.className === "string" ? node.className : (node.getAttribute("class") || "");
  }

  function summary(node, path) {
    return {
      p: path,
      t: node.tagName.toLowerCase(),
      i: node.id || "",
      c: className(node),
      n: elementChildren(node).length,
      x: directText(node).slice(0, 80)
    };
  }

  function unhighlight() {
    var overlay = document.getElementById(HL);
    if (overlay) overlay.remove();
  }

  function highlight(node, keepScroll) {
    unhighlight();
    if (!keepScroll) {
      try { node.scrollIntoView({ block: "center", inline: "nearest" }); } catch (_) {}
    }
    var r = node.getBoundingClientRect();
    var overlay = document.createElement("div");
    overlay.id = HL;
    overlay.style.cssText = "position:fixed;pointer-events:none;z-index:2147483647;background:rgba(66,133,244,.35);outline:2px solid rgb(66,133,244);" +
      "left:" + r.left + "px;top:" + r.top + "px;width:" + r.width + "px;height:" + r.height + "px";
    document.documentElement.appendChild(overlay);
  }

  function detail(node, path) {
    var attrs = [];
    for (var i = 0; i < node.attributes.length && i < 100; i++) {
      attrs.push([node.attributes[i].name, String(node.attributes[i].value).slice(0, 2000)]);
    }
    var styles = [];
    try {
      var computed = window.getComputedStyle(node);
      STYLES.forEach(function (name) {
        var value = computed.getPropertyValue(name);
        if (value) styles.push([name, value]);
      });
      ["margin", "padding"].forEach(function (prefix) {
        styles.push([prefix, SIDES.map(function (side) { return computed.getPropertyValue(prefix + "-" + side) || "0px"; }).join(" ")]);
      });
    } catch (_) {}
    var rect = node.getBoundingClientRect();
    return {
      s: summary(node, path),
      a: attrs,
      x: ownText(node),
      h: String(node.outerHTML || "").slice(0, MAX_HTML_CHARS),
      st: styles,
      w: Math.round(rect.width),
      ht: Math.round(rect.height)
    };
  }

  function pathOf(target) {
    var out = [];
    var node = target;
    while (node && node !== document.documentElement) {
      var parent = node.parentElement;
      if (!parent) return null;
      out.unshift(elementChildren(parent).indexOf(node));
      node = parent;
    }
    return node === document.documentElement ? out : null;
  }

  function stopPick() {
    var state = window.__etchedDtPick;
    if (!state) return;
    window.__etchedDtPick = null;
    state.events.forEach(function (name) { window.removeEventListener(name, state.handler, true); });
    unhighlight();
  }

  function startPick() {
    stopPick();
    var events = ["touchstart", "touchmove", "touchend", "touchcancel", "pointerdown", "pointermove", "pointerup", "mousedown", "mouseup", "click"];
    var done = false;
    var handler = function (e) {
      e.preventDefault();
      e.stopPropagation();
      e.stopImmediatePropagation();
      if (done) return;
      var point = e.changedTouches && e.changedTouches[0] ? e.changedTouches[0] : e;
      var el = document.elementFromPoint(point.clientX, point.clientY);
      if (!el || el.id === HL) return;
      if (e.type === "touchstart" || e.type === "touchmove" || e.type === "pointerdown" || e.type === "pointermove") {
        highlight(el, true);
        return;
      }
      if (e.type === "touchend" || e.type === "pointerup" || e.type === "click") {
        var found = pathOf(el);
        if (!found) return;
        done = true;
        highlight(el, true);
        try {
          browser.runtime.sendMessage({ type: "devtools_pick", path: found }).catch(function () {});
        } catch (_) {}
        setTimeout(stopPick, 450);
      }
    };
    events.forEach(function (name) { window.addEventListener(name, handler, { capture: true, passive: false }); });
    window.__etchedDtPick = { events: events, handler: handler };
  }

  if (req.op === "pickStart") {
    startPick();
    return { ok: true };
  }
  if (req.op === "pickStop") {
    stopPick();
    return { ok: true };
  }

  var path = Array.isArray(req.path) ? req.path : [];
  var node = resolve(path);
  if (req.op === "unhighlight") {
    unhighlight();
    return { ok: true };
  }
  if (!node) return { missing: true };

  try {
    if (req.op === "children") {
      var kids = elementChildren(node).slice(0, MAX_CHILDREN).map(function (child, index) {
        return summary(child, path.concat(index));
      });
      return { s: summary(node, path), k: kids };
    }
    if (req.op === "remove") {
      unhighlight();
      node.remove();
      return { removed: true };
    }
    if (req.op === "setAttr") node.setAttribute(req.name, req.value);
    else if (req.op === "removeAttr") node.removeAttribute(req.name);
    else if (req.op === "setText") setOwnText(node, req.value);
    if (req.op === "highlight") highlight(node);
    return detail(node, path);
  } catch (_) {
    return { missing: true };
  }
};
