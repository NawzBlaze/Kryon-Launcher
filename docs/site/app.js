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
      if (dl) {
        ["hero-download"].forEach(function (id) { var el = document.getElementById(id); if (el) el.href = dl; });
      }
    })
    .catch(function () {});

  /* ---------- live all-time downloads across all releases ---------- */
  var dlApiBase = /(^|\.)github\.io$/i.test(window.location.hostname)
    ? "https://kryonlauncher.pages.dev"
    : "";
  var dlToggle = document.getElementById("dl-toggle-all");
  var dlAllWrap = document.getElementById("dl-all-wrap");
  var dlSearch = document.getElementById("dl-search");
  var dlTbody = document.getElementById("dl-all-tbody");
  var dlTopList = document.getElementById("dl-top-list");
  var allReleases = [];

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
      tdEmpty.colSpan = 4;
      tdEmpty.className = "dl-empty";
      tdEmpty.textContent = "No matching release versions.";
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
      tdApk.textContent = Number(rel.apkDownloads || 0).toLocaleString();
      var tdTotal = document.createElement("td");
      tdTotal.className = "num";
      tdTotal.textContent = Number(rel.downloads || 0).toLocaleString();
      tr.appendChild(tdTag);
      tr.appendChild(tdDate);
      tr.appendChild(tdApk);
      tr.appendChild(tdTotal);
      dlTbody.appendChild(tr);
    });
  };

  if (dlToggle && dlAllWrap) {
    dlToggle.addEventListener("click", function () {
      var opening = dlAllWrap.hidden;
      dlAllWrap.hidden = !opening;
      if (dlSearch) dlSearch.hidden = !opening;
      dlToggle.setAttribute("aria-expanded", String(opening));
      dlToggle.textContent = opening
        ? "Hide all releases"
        : "Show all " + (allReleases.length || "") + " releases";
    });
  }
  if (dlSearch) {
    dlSearch.addEventListener("input", function () {
      renderDlTable(dlSearch.value);
    });
  }

  if (dlTopList || document.getElementById("hero-dl-total")) {
    fetch(dlApiBase + "/api/downloads", { headers: { Accept: "application/json" } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (d) {
        if (!d || !d.total) return;
        allReleases = Array.isArray(d.releases) ? d.releases : [];

        put("hero-dl-total", Number(d.total).toLocaleString());
        put("hero-dl-meta", "downloads · " + (d.releaseCount || allReleases.length) + " releases");
        put("dl-total", Number(d.total).toLocaleString());
        put("dl-apk-total", Number(d.apkTotal || 0).toLocaleString());
        put("dl-release-count", String(d.releaseCount || allReleases.length));
        if (d.latestTag) {
          put("dl-latest-label", "Latest (" + d.latestTag + ")");
          put("dl-latest-count", Number(d.latestDownloads || 0).toLocaleString());
        }
        if (dlToggle && allReleases.length) {
          dlToggle.textContent = "Show all " + allReleases.length + " releases";
        }
        if (dlTopList) {
          dlTopList.innerHTML = "";
          var top5 = allReleases.slice().sort(function (a, b) {
            return (Number(b.downloads) || 0) - (Number(a.downloads) || 0);
          }).slice(0, 5);
          var max = top5.length ? Math.max(1, Number(top5[0].downloads) || 1) : 1;
          top5.forEach(function (rel) {
            var row = document.createElement("a");
            row.className = "dl-bar-row";
            row.href = rel.url || "https://github.com/NawzBlaze/Kryon-Launcher/releases";
            row.target = "_blank";
            row.rel = "noopener noreferrer";
            var tag = document.createElement("span");
            tag.className = "dl-bar-tag";
            tag.textContent = rel.tag;
            var track = document.createElement("span");
            track.className = "dl-bar-track";
            var fill = document.createElement("span");
            fill.className = "dl-bar-fill";
            fill.style.width = Math.max(3, Math.round(((Number(rel.downloads) || 0) / max) * 100)) + "%";
            track.appendChild(fill);
            var num = document.createElement("span");
            num.className = "dl-bar-num";
            num.textContent = Number(rel.downloads || 0).toLocaleString();
            row.appendChild(tag);
            row.appendChild(track);
            row.appendChild(num);
            dlTopList.appendChild(row);
          });
        }
        renderDlTable("");
      })
      .catch(function () {});
  }
})();
