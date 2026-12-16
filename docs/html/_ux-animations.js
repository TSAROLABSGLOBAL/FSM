/**
 * Mirrors WFMApp load animations: fade-in, staggered KPI cards,
 * slide-in panels (dispatch-map pattern), and card hover affordances.
 */
(function () {
  function reducedMotion() {
    return (
      typeof window !== "undefined" &&
      window.matchMedia &&
      window.matchMedia("(prefers-reduced-motion: reduce)").matches
    );
  }

  function play(el, className, delayMs) {
    if (!el || reducedMotion()) return;
    el.classList.add(className);
    if (delayMs != null && delayMs > 0) {
      el.style.animationDelay = delayMs + "ms";
    }
  }

  function stagger(nodes, className, startMs, stepMs) {
    for (var i = 0; i < nodes.length; i++) {
      play(nodes[i], className, startMs + i * stepMs);
    }
  }

  function markCardHovers(root) {
    if (!root) return;
    var sel =
      ".kpi, .job-card, .integration-card, .panel, .slot, table.data tbody tr";
    root.querySelectorAll(sel).forEach(function (el) {
      el.classList.add("ux-card-hover");
    });
  }

  function animateMockFrame(frame, frameIndex) {
    play(frame, "ux-fade-in-up", frameIndex * 120);

    var sidebar = frame.querySelector(".sidebar");
    play(sidebar, "ux-slide-in-left", 100);

    var topbar = frame.querySelector(".topbar");
    play(topbar, "ux-slide-in-left", 300);

    var kpis = frame.querySelectorAll(".kpi-row .kpi");
    stagger(kpis, "ux-slide-in-bottom", 200, 100);

    var grid = frame.querySelector(".grid-2");
    if (grid) {
      var panels = grid.querySelectorAll(":scope > .panel");
      if (panels[0]) play(panels[0], "ux-slide-in-left", 200);
      if (panels[1]) play(panels[1], "ux-slide-in-right", 300);
    }

    frame.querySelectorAll(".content > .panel").forEach(function (panel, i) {
      if (grid && grid.contains(panel)) return;
      play(panel, "ux-slide-up", 400 + i * 80);
    });

    stagger(frame.querySelectorAll("table.data tbody tr"), "ux-fade-in-up", 450, 70);

    stagger(
      frame.querySelectorAll(".integration-card"),
      "ux-slide-in-bottom",
      250,
      100
    );

    var customerHero = frame.querySelector(".customer-hero");
    play(customerHero, "ux-fade-in-up", 150);
    stagger(frame.querySelectorAll(".slot-grid .slot"), "ux-fade-in", 350, 80);

    var confirmBtn = frame.querySelector(".content > .btn-primary");
    if (confirmBtn && !topbar) play(confirmBtn, "ux-fade-in-up", 500);
  }

  function animatePhoneFrames() {
    document.querySelectorAll(".phone-frame").forEach(function (frame, i) {
      play(frame, "ux-fade-in-up", i * 150);
      stagger(
        frame.querySelectorAll(".job-card, .step-list li, .panel"),
        "ux-fade-in-up",
        250 + i * 50,
        90
      );
    });

    document.querySelectorAll(".progress-bar span").forEach(function (bar) {
      if (reducedMotion()) return;
      var target = bar.style.width || "50%";
      bar.style.setProperty("--progress-target", target);
      bar.style.width = "";
      bar.classList.add("ux-progress-animate");
      bar.style.animationDelay = "600ms";
    });
  }

  function animateHero() {
    var hero = document.querySelector(".hero");
    if (!hero) return;
    var steps = [
      { sel: ".eyebrow", delay: 0 },
      { sel: "h1", delay: 80 },
      { sel: "p", delay: 160 },
      { sel: ".concept-nav", delay: 240 },
      { sel: "#theme-bar", delay: 320 },
    ];
    steps.forEach(function (s) {
      var el = hero.querySelector(s.sel);
      play(el, "ux-fade-in", s.delay);
    });
  }

  function animateDocSections() {
    document.querySelectorAll(".doc-panel").forEach(function (panel, i) {
      play(panel, "ux-fade-in", 120 + i * 60);
    });

    document.querySelectorAll(".doc-section").forEach(function (section, i) {
      play(section, "ux-fade-in-up", 80 + i * 50);
    });
  }

  function init() {
    if (reducedMotion()) return;

    animateHero();
    animateDocSections();

    document.querySelectorAll(".mock-frame").forEach(function (frame, i) {
      animateMockFrame(frame, i);
    });

    animatePhoneFrames();
    markCardHovers(document.body);
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
