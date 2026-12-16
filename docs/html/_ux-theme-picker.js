(function () {
  var STORAGE_KEY = "wfm-ux-theme";
  var DEFAULT = "light";

  (function early() {
    try {
      var v = localStorage.getItem(STORAGE_KEY);
      document.documentElement.setAttribute("data-theme", v || DEFAULT);
    } catch (e) {
      document.documentElement.setAttribute("data-theme", DEFAULT);
    }
  })();

  var THEMES = [
    { id: "light", label: "Light", hint: "Office / dispatch", swatch: ["#f4f6f9", "#2563eb"] },
    { id: "ocean", label: "Ocean", hint: "Trust & clarity", swatch: ["#f0f9ff", "#0284c7"] },
    { id: "field", label: "Field", hint: "Sunlight / mobile", swatch: ["#faf8f5", "#b45309"] },
    { id: "slate", label: "Slate", hint: "Night ops", swatch: ["#0a0e14", "#38bdf8"] },
    { id: "contrast", label: "High contrast", hint: "Accessibility", swatch: ["#000000", "#ffff00"] },
  ];

  function getStored() {
    try {
      var v = localStorage.getItem(STORAGE_KEY);
      if (THEMES.some(function (t) { return t.id === v; })) return v;
    } catch (e) { /* ignore */ }
    return DEFAULT;
  }

  function applyTheme(id) {
    document.documentElement.setAttribute("data-theme", id);
    try { localStorage.setItem(STORAGE_KEY, id); } catch (e) { /* ignore */ }
    document.querySelectorAll(".theme-btn").forEach(function (btn) {
      btn.setAttribute("aria-pressed", btn.getAttribute("data-theme") === id ? "true" : "false");
    });
    updateLivePalette();
  }

  function updateLivePalette() {
    var el = document.getElementById("palette-live");
    if (!el) return;
    var s = getComputedStyle(document.documentElement);
    var keys = [
      ["bg", "--bg"],
      ["surface", "--surface"],
      ["accent", "--accent"],
      ["ok", "--ok"],
      ["warn", "--warn"],
      ["err", "--err"],
    ];
    el.innerHTML = keys
      .map(function (pair) {
        var name = pair[0];
        var val = s.getPropertyValue(pair[1]).trim();
        var fg = name === "accent" || name === "ok" || name === "warn" ? "var(--on-accent, #fff)" : "var(--text)";
        return (
          '<span style="background:' +
          val +
          ";color:" +
          fg +
          '">' +
          val +
          " " +
          name +
          "</span>"
        );
      })
      .join("");
  }

  function mountPicker() {
    var hero = document.querySelector(".hero");
    if (!hero || document.getElementById("theme-bar")) return;

    var bar = document.createElement("div");
    bar.id = "theme-bar";
    bar.className = "theme-bar";
    bar.setAttribute("role", "group");
    bar.setAttribute("aria-label", "Color theme");

    var label = document.createElement("span");
    label.className = "theme-bar-label";
    label.textContent = "Color theme";
    bar.appendChild(label);

    var opts = document.createElement("div");
    opts.className = "theme-options";

    THEMES.forEach(function (t) {
      var btn = document.createElement("button");
      btn.type = "button";
      btn.className = "theme-btn";
      btn.setAttribute("data-theme", t.id);
      btn.setAttribute("title", t.hint);
      btn.setAttribute("aria-pressed", "false");

      var sw = document.createElement("span");
      sw.className = "theme-swatch";
      sw.setAttribute("aria-hidden", "true");
      t.swatch.forEach(function (c) {
        var seg = document.createElement("span");
        seg.style.background = c;
        sw.appendChild(seg);
      });

      var text = document.createElement("span");
      text.textContent = t.label;

      btn.appendChild(sw);
      btn.appendChild(text);
      btn.addEventListener("click", function () { applyTheme(t.id); });
      opts.appendChild(btn);
    });

    bar.appendChild(opts);
    hero.appendChild(bar);
  }

  applyTheme(getStored());
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", function () {
      mountPicker();
      applyTheme(getStored());
    });
  } else {
    mountPicker();
    applyTheme(getStored());
  }
})();
