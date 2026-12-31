(() => {
  "use strict";

  const root = document.documentElement;
  const storageKey = "etched-theme";
  const modes = ["system", "light", "dark"];
  const themeColors = {
    light: "#fff8f8",
    dark: "#191114",
  };
  const systemDark = window.matchMedia("(prefers-color-scheme: dark)");

  const toggleButton = document.querySelector("[data-theme-toggle]");
  const themeMetaLight = document.querySelector('meta[name="theme-color"][data-theme-meta="light"]');
  const themeMetaDark = document.querySelector('meta[name="theme-color"][data-theme-meta="dark"]');

  function readStoredMode() {
    try {
      const value = localStorage.getItem(storageKey);
      return modes.includes(value) ? value : "system";
    } catch {
      return "system";
    }
  }

  function writeStoredMode(mode) {
    try {
      if (mode === "system") {
        localStorage.removeItem(storageKey);
      } else {
        localStorage.setItem(storageKey, mode);
      }
    } catch {
      // Ignore storage errors in restricted browsing modes.
    }
  }

  function applyTheme(mode) {
    if (mode === "light" || mode === "dark") {
      root.setAttribute("data-theme", mode);
    } else {
      root.removeAttribute("data-theme");
    }

    const effective = mode === "system" ? (systemDark.matches ? "dark" : "light") : mode;
    if (themeMetaLight) themeMetaLight.setAttribute("content", themeColors[effective]);
    if (themeMetaDark) themeMetaDark.setAttribute("content", themeColors[effective]);

    if (toggleButton) {
      const labels = {
        system: "Theme: System (click for Light)",
        light: "Theme: Light (click for Dark)",
        dark: "Theme: Dark (click for System)",
      };
      toggleButton.dataset.mode = mode;
      toggleButton.setAttribute("aria-label", labels[mode]);
      toggleButton.setAttribute("title", labels[mode]);
    }
  }

  let currentMode = readStoredMode();
  applyTheme(currentMode);

  if (toggleButton) {
    toggleButton.addEventListener("click", () => {
      const nextIndex = (modes.indexOf(currentMode) + 1) % modes.length;
      currentMode = modes[nextIndex];
      writeStoredMode(currentMode);
      applyTheme(currentMode);
    });
  }

  const onSystemChange = () => {
    if (currentMode === "system") {
      applyTheme("system");
    }
  };
  if (typeof systemDark.addEventListener === "function") {
    systemDark.addEventListener("change", onSystemChange);
  } else if (typeof systemDark.addListener === "function") {
    systemDark.addListener(onSystemChange);
  }

  // Screenshot lightbox
  const dialog = document.getElementById("shot-lightbox");
  const triggers = Array.from(document.querySelectorAll("[data-shot-index]"));
  if (!dialog || typeof dialog.showModal !== "function" || triggers.length === 0) {
    return;
  }

  const dialogImage = dialog.querySelector("[data-lightbox-img]");
  const dialogTitle = dialog.querySelector("[data-lightbox-title]");
  const dialogCaption = dialog.querySelector("[data-lightbox-caption]");
  const closeButton = dialog.querySelector("[data-lightbox-close]");
  const prevButton = dialog.querySelector("[data-lightbox-prev]");
  const nextButton = dialog.querySelector("[data-lightbox-next]");

  const items = triggers.map((button) => {
    const img = button.querySelector("img");
    return {
      src: img ? img.currentSrc || img.getAttribute("src") : "",
      alt: img ? img.getAttribute("alt") || "" : "",
      title: button.getAttribute("data-shot-title") || "",
      caption: button.getAttribute("data-shot-caption") || "",
    };
  });

  let activeIndex = 0;

  function renderShot(index) {
    activeIndex = (index + items.length) % items.length;
    const item = items[activeIndex];
    if (dialogImage) {
      dialogImage.setAttribute("src", item.src);
      dialogImage.setAttribute("alt", item.alt);
    }
    if (dialogTitle) dialogTitle.textContent = item.title;
    if (dialogCaption) dialogCaption.textContent = item.caption;
  }

  triggers.forEach((button, index) => {
    button.addEventListener("click", () => {
      renderShot(index);
      dialog.showModal();
    });
  });

  if (closeButton) closeButton.addEventListener("click", () => dialog.close());
  if (prevButton) prevButton.addEventListener("click", () => renderShot(activeIndex - 1));
  if (nextButton) nextButton.addEventListener("click", () => renderShot(activeIndex + 1));

  dialog.addEventListener("click", (event) => {
    if (event.target === dialog) {
      dialog.close();
    }
  });

  dialog.addEventListener("keydown", (event) => {
    if (event.key === "ArrowLeft") {
      event.preventDefault();
      renderShot(activeIndex - 1);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      renderShot(activeIndex + 1);
    }
  });
})();
