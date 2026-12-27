/* Kryon Launcher — interface behaviour. Dependency-free. */
(function () {
  "use strict";

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var put = function (id, value) { var el = document.getElementById(id); if (el) el.textContent = value; };

  /* ---------- navigation state ---------- */
  var nav = $("#nav");
  var onScroll = function () { if (nav) nav.classList.toggle("scrolled", window.scrollY > 12); };
  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  var links = $$(".nav-links a");
  var sections = links.map(function (a) { return document.querySelector(a.getAttribute("href")); }).filter(Boolean);
  if ("IntersectionObserver" in window && sections.length) {
    var navObserver = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (!e.isIntersecting) return;
        links.forEach(function (a) { a.classList.toggle("active", a.getAttribute("href") === "#" + e.target.id); });
      });
    }, { rootMargin: "-45% 0px -50% 0px" });
    sections.forEach(function (s) { navObserver.observe(s); });
  }

  var menuBtn = $("#menu-btn");
  var navLinks = $("#nav-links");
  if (menuBtn && navLinks) {
    menuBtn.addEventListener("click", function () {
      var open = navLinks.classList.toggle("open");
      menuBtn.classList.toggle("open", open);
      menuBtn.setAttribute("aria-expanded", String(open));
    });
    $$("a", navLinks).forEach(function (a) {
      a.addEventListener("click", function () {
        navLinks.classList.remove("open");
        menuBtn.classList.remove("open");
        menuBtn.setAttribute("aria-expanded", "false");
      });
    });
  }

  /* ---------- scroll progress ---------- */
  var progress = $("#scroll-progress");
  if (progress) {
    var tick = function () {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      var p = max > 0 ? Math.min(1, window.scrollY / max) : 0;
      progress.style.transform = "scaleX(" + p.toFixed(4) + ")";
    };
    window.addEventListener("scroll", tick, { passive: true });
    window.addEventListener("resize", tick);
    tick();
  }

  /* ---------- animated proof counters ---------- */
  var counters = $$("[data-count]");
  var animateCount = function (el) {
    var target = parseInt(el.getAttribute("data-count"), 10);
    if (isNaN(target)) return;
    if (target === 0) { el.textContent = "0"; return; }
    var start = performance.now();
    var dur = 1100;
    var step = function (now) {
      var t = Math.min(1, (now - start) / dur);
      var eased = 1 - Math.pow(1 - t, 3);
      el.textContent = String(Math.round(target * eased));
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  };
  if ("IntersectionObserver" in window && counters.length) {
    var countObserver = new IntersectionObserver(function (entries, obs) {
      entries.forEach(function (e) {
        if (!e.isIntersecting) return;
        animateCount(e.target);
        obs.unobserve(e.target);
      });
    }, { threshold: 0.6 });
    counters.forEach(function (c) { countObserver.observe(c); });
  }

  /* ---------- hero pointer spotlight + stage tilt ---------- */
  var hero = $(".hero");
  var spot = $("#hero-spot");
  var stage = $(".stage");
  var crystal = $(".visual-crystal");
  var finePointer = window.matchMedia("(pointer: fine)").matches;
  var wideEnough = function () { return window.innerWidth > 900; };
  var reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  if (hero && finePointer && !reduced) {
    hero.addEventListener("pointermove", function (e) {
      var r = hero.getBoundingClientRect();
      var x = (e.clientX - r.left) / r.width;
      var y = (e.clientY - r.top) / r.height;
      if (spot) {
        spot.style.setProperty("--mx", (x * 100).toFixed(2) + "%");
        spot.style.setProperty("--my", (y * 100).toFixed(2) + "%");
      }
      if (stage && wideEnough()) {
        stage.style.setProperty("--ry", ((x - 0.5) * 5).toFixed(2) + "deg");
        stage.style.setProperty("--rx", ((0.5 - y) * 4).toFixed(2) + "deg");
      }
    });
    hero.addEventListener("pointerleave", function () {
      if (stage) { stage.style.setProperty("--rx", "0deg"); stage.style.setProperty("--ry", "0deg"); }
    });
  }

  /* ---------- crystal parallax ---------- */
  if (crystal && !reduced) {
    var parallax = function () {
      if (!wideEnough()) { crystal.style.translate = ""; return; }
      var y = window.scrollY;
      if (y < window.innerHeight * 1.4) crystal.style.translate = "0 " + (y * 0.12).toFixed(1) + "px";
    };
    window.addEventListener("scroll", parallax, { passive: true });
    parallax();
  }

  /* ---------- scroll reveal ---------- */
  var items = $$(".reveal");
  if ("IntersectionObserver" in window) {
    var reveal = new IntersectionObserver(function (entries, obs) {
      entries.forEach(function (e) {
        if (!e.isIntersecting) return;
        e.target.classList.add("is-visible");
        obs.unobserve(e.target);
      });
    }, { threshold: 0.1, rootMargin: "0px 0px -40px 0px" });
    items.forEach(function (el, i) {
      el.style.transitionDelay = Math.min(i % 4, 3) * 60 + "ms";
      reveal.observe(el);
    });
  } else {
    items.forEach(function (el) { el.classList.add("is-visible"); });
  }

  /* ---------- product stage tabs ---------- */
  $$(".stage-tab").forEach(function (tab) {
    tab.addEventListener("click", function () {
      var key = tab.getAttribute("data-tab");
      $$(".stage-tab").forEach(function (t) {
        var active = t === tab;
        t.classList.toggle("is-active", active);
        t.setAttribute("aria-selected", String(active));
      });
      $$(".stage-panel").forEach(function (p) { p.classList.toggle("is-active", p.id === "panel-" + key); });
    });
  });

  /* ---------- hardware tiers ---------- */
  var TIERS = {
    potato:   { title: "Minecraft 1.16.5", sub: "Potato · Go / 32-bit", badge: "1.16.5 · FABRIC", heap: "512 MB", renderer: "GL4ES (Shrink=2)", scale: "50%", fps: "45 FPS", gc: "SerialGC · C1-Only", device: "2 GB device · 512 MB heap · 50% scale", name: "Potato tier" },
    low:      { title: "Minecraft 1.20.1", sub: "Low · 4-Core", badge: "1.20.1 · FABRIC", heap: "1024 MB", renderer: "GL4ES / MobileGlues", scale: "55%", fps: "60 FPS", gc: "SerialGC · Tenuring 15", device: "3 GB device · 1024 MB heap · 55% scale", name: "Low tier" },
    balanced: { title: "Minecraft 1.21.1", sub: "Balanced · arm64-v8a", badge: "1.21.1 · FABRIC", heap: "1536 MB", renderer: "MobileGlues", scale: "75%", fps: "60 FPS", gc: "G1GC · StringDedup", device: "4 GB device · 1536 MB heap · 75% scale", name: "Balanced tier" },
    high:     { title: "Minecraft 1.21.4", sub: "High · Flagship", badge: "1.21.4 · FABRIC", heap: "2560 MB", renderer: "MobileGlues", scale: "100%", fps: "120 FPS", gc: "G1GC · AlwaysPreTouch", device: "8+ GB device · 2560 MB heap · 100% scale", name: "High tier" }
  };

  var tierButtons = $$(".tier-row button");
  tierButtons.forEach(function (btn) {
    btn.addEventListener("click", function () {
      var t = TIERS[btn.getAttribute("data-tier")];
      if (!t) return;
      tierButtons.forEach(function (b) { b.classList.toggle("is-active", b === btn); });
      put("app-title", t.title); put("app-sub", t.sub); put("app-badge", t.badge);
      put("app-device", t.device); put("app-heap", t.heap); put("app-renderer", t.renderer);
      put("app-scale", t.scale); put("app-fps", t.fps); put("app-gc", t.gc);
      put("detail-tier", t.name); put("detail-heap", t.heap); put("detail-scale", t.scale);
      put("detail-fps", t.fps); put("detail-gc", t.gc);
    });
  });

  /* ---------- boost toggles ---------- */
  var mods = $$(".boost-list input");
  var updateBoost = function () {
    var on = mods.filter(function (m) { return m.checked; });
    var gain = on.reduce(function (n, m) { return n + (parseInt(m.getAttribute("data-fps"), 10) || 0); }, 0);
    put("boost-count", on.length + " / " + mods.length + " active");
    put("boost-gain", "+" + gain + "% frame stability");
  };
  mods.forEach(function (m) { m.addEventListener("change", updateBoost); });
  updateBoost();

  /* ---------- FAQ: one open at a time ---------- */
  var faqs = $$(".faq details");
  faqs.forEach(function (item) {
    item.addEventListener("toggle", function () {
      if (item.open) faqs.forEach(function (other) { if (other !== item) other.open = false; });
    });
  });

  /* ---------- live release metadata ---------- */
  fetch("https://api.github.com/repos/NawzBlaze/Kryon-Launcher/releases/latest", {
    headers: { Accept: "application/vnd.github+json" }
  })
    .then(function (r) { return r.ok ? r.json() : null; })
    .then(function (rel) {
      if (!rel || !rel.tag_name) return;
      var tag = rel.tag_name;
      var apk = (rel.assets || []).find(function (a) { return a.name && a.name.endsWith(".apk"); });
      var dl = apk ? apk.browser_download_url : null;
      var size = apk ? (apk.size / (1024 * 1024)).toFixed(1) + " MB" : "";

      ["nav-version", "app-version", "nav-download-version", "cta-version", "footer-version"].forEach(function (id) { put(id, tag); });
      put("hero-size", size ? tag + " · " + size : tag);
      // The release ledger states the build, its size and where the checksum lives — the
      // three things a sideloader checks before trusting a file.
      put("dl-latest-tag", tag);
      put("dl-latest-size", size);
      put("dl-btn-meta", size ? ".apk · " + size : ".apk");
      if (dl) {
        ["hero-download", "dl-apk-btn"].forEach(function (id) { var el = document.getElementById(id); if (el) el.href = dl; });
      }
      var sha = (rel.assets || []).find(function (a) { return a.name && /sha256|\\.sha/i.test(a.name); });
      if (sha && sha.browser_download_url) {
        var shaEl = document.getElementById("dl-sha");
        if (shaEl) shaEl.href = sha.browser_download_url;
      }
    })
    .catch(function () {});

  /* ---------- release ledger: APK installs only, no tallies of releases ---------- */
  /*
   * Two deliberate rules, both from the project owner:
   *   1. never print how many releases exist — the history is a table, not a score;
   *   2. the headline number is APK downloads, not "total assets" (which counts the
   *      checksums and metadata files as if someone had installed them).
   * A version row shows its own APK count so the table stays honest per build.
   */
  var dlApiBase = /(^|\.)github\.io$/i.test(window.location.hostname)
    ? "https://kryonlauncher.pages.dev"
    : "";
  var dlSearch = document.getElementById("dl-search");
  var dlTbody = document.getElementById("dl-all-tbody");
  var allReleases = [];
  var fmt = function (n) { return Number(n || 0).toLocaleString(); };

  var renderDlTable = function (query) {
    if (!dlTbody) return;
    dlTbody.innerHTML = "";
    var q = (query || "").trim().toLowerCase();
    var filtered = allReleases.filter(function (rel) {
      return !q || String(rel.tag || "").toLowerCase().indexOf(q) !== -1;
    });
    if (!filtered.length) {
      var trEmpty = document.createElement("tr");
      var tdEmpty = document.createElement("td");
      tdEmpty.colSpan = 3;
      tdEmpty.className = "dl-empty";
      tdEmpty.textContent = allReleases.length ? "No version matches that filter." : "Release data is unavailable right now.";
      trEmpty.appendChild(tdEmpty);
      dlTbody.appendChild(trEmpty);
      return;
    }
    filtered.forEach(function (rel) {
      var tr = document.createElement("tr");
      var tdTag = document.createElement("td");
      if (rel.url) {
        var a = document.createElement("a");
        a.href = rel.url;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        a.className = "mono";
        a.textContent = rel.tag;
        tdTag.appendChild(a);
      } else {
        tdTag.className = "mono";
        tdTag.textContent = rel.tag;
      }
      var tdDate = document.createElement("td");
      tdDate.className = "dl-date";
      tdDate.textContent = rel.publishedAt ? new Date(rel.publishedAt).toLocaleDateString() : "—";
      var tdApk = document.createElement("td");
      tdApk.className = "num";
      tdApk.textContent = fmt(rel.apkDownloads);
      tr.appendChild(tdTag);
      tr.appendChild(tdDate);
      tr.appendChild(tdApk);
      dlTbody.appendChild(tr);
    });
  };

  if (dlSearch) {
    dlSearch.addEventListener("input", function () { renderDlTable(dlSearch.value); });
  }

  var dlFetch = function (url) {
    return fetch(url, { headers: { Accept: "application/json" } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .catch(function () { return null; });
  };

  if (dlTbody || document.getElementById("dl-apk-total") || document.getElementById("hero-dl-total")) {
    var dlRequest = dlApiBase
      ? dlFetch(dlApiBase + "/api/downloads")
      // Same-origin first: on Pages the Functions are right there.
      : dlFetch("/api/downloads");
    dlRequest
      .then(function (d) {
        // A plain static host (a local preview, for example) has no /api; the production
        // endpoint serves the same data and answers with CORS enabled, so fall back to it
        // instead of leaving the ledger empty.
        if (d || dlApiBase) return d;
        return dlFetch("https://kryonlauncher.pages.dev/api/downloads");
      })
      .then(function (d) {
        if (!d) return;
        allReleases = Array.isArray(d.releases) ? d.releases : [];
        // APK installs only: `apkTotal` is the sum of the .apk assets, so a version page
        // view or a checksum download never inflates it.
        var apk = Number(d.apkTotal || 0);
        put("dl-apk-total", fmt(apk));
        put("hero-dl-total", fmt(apk));
        // The GitHub metadata call wins when it has a tag; this is the fallback for a
        // page that renders before (or without) that request.
        var tagEl = document.getElementById("dl-latest-tag");
        if (d.latestTag && tagEl && !tagEl.dataset.filled) put("dl-latest-tag", d.latestTag);
        renderDlTable(dlSearch ? dlSearch.value : "");
      })
      .catch(function () {
        if (dlTbody) renderDlTable("");
      });
  }
})();
