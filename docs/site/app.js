(() => {
  const TIERS = {
    POTATO: {
      sub: "Potato Tier · Java Edition",
      mcBadge: "1.16.5 · Fabric",
      renderer: "GL4ES",
      hw: "2 GB Device (Go / arm32) · 512 MB heap · 50% scale · 45 FPS",
      heap: "512 MB",
      scale: "50%",
      fps: "45 FPS",
      gc: "SerialGC · C1-Only JIT"
    },
    LOW: {
      sub: "Low Tier · Java Edition",
      mcBadge: "1.20.1 · Fabric",
      renderer: "GL4ES",
      hw: "3 GB Device (4-Core) · 1024 MB heap · 55% scale · 60 FPS",
      heap: "1024 MB",
      scale: "55%",
      fps: "60 FPS",
      gc: "SerialGC · Tenuring 15"
    },
    BALANCED: {
      sub: "Balanced Tier · Java Edition",
      mcBadge: "1.21.1 · Fabric",
      renderer: "MobileGlues",
      hw: "4 GB Device (arm64-v8a) · 1536 MB heap · 75% scale · 60 FPS",
      heap: "1536 MB",
      scale: "75%",
      fps: "60 FPS",
      gc: "G1GC · StringDedup"
    },
    HIGH: {
      sub: "High Tier · Java Edition",
      mcBadge: "1.21.4 · Fabric",
      renderer: "MobileGlues",
      hw: "8+ GB Flagship (arm64-v8a) · 2560 MB heap · 100% scale · 120 FPS",
      heap: "2560 MB",
      scale: "100%",
      fps: "120 FPS",
      gc: "G1GC · AlwaysPreTouch"
    }
  };

  // Interactive Tier Switcher on Hero Console Mockup
  const tabs = document.querySelectorAll(".tier-tab");
  const setTier = (key) => {
    const t = TIERS[key];
    if (!t) return;
    tabs.forEach((b) => {
      const active = b.dataset.tier === key;
      b.classList.toggle("active", active);
      b.setAttribute("aria-selected", String(active));
    });
    document.getElementById("mockup-tier-sub").textContent = t.sub;
    document.getElementById("mockup-mc-badge").textContent = t.mcBadge;
    document.getElementById("mockup-renderer-badge").textContent = t.renderer;
    document.getElementById("mockup-hw-line").textContent = t.hw;
    document.getElementById("mockup-heap").textContent = t.heap;
    document.getElementById("mockup-scale").textContent = t.scale;
    document.getElementById("mockup-fps").textContent = t.fps;
    document.getElementById("mockup-gc").textContent = t.gc;
  };
  tabs.forEach((btn) => btn.addEventListener("click", () => setTier(btn.dataset.tier)));

  // Live Button Opacity Slider (15% - 100%)
  const opacitySlider = document.getElementById("opacity-slider");
  const opacityReadout = document.getElementById("opacity-readout");
  const hudTop = document.getElementById("hud-preview-top");
  const hudBottom = document.getElementById("hud-preview-bottom");
  if (opacitySlider && opacityReadout && hudTop && hudBottom) {
    opacitySlider.addEventListener("input", () => {
      const val = Number(opacitySlider.value);
      opacityReadout.textContent = `${val}%`;
      const alpha = (val / 100).toFixed(2);
      hudTop.style.opacity = alpha;
      hudBottom.style.opacity = alpha;
    });
  }

  // Sync Latest GitHub Release & APK Asset
  const REPO_API = "https://api.github.com/repos/NawzBlaze/Kryon-Launcher/releases/latest";
  fetch(REPO_API, { headers: { Accept: "application/vnd.github+json" } })
    .then((r) => (r.ok ? r.json() : null))
    .then((rel) => {
      if (!rel || !rel.tag_name) return;
      const tag = rel.tag_name;
      const apk = (rel.assets || []).find((a) => a.name && a.name.endsWith(".apk"));
      const dlUrl = apk ? apk.browser_download_url : rel.html_url;
      const sizeMb = apk ? `${(apk.size / (1024 * 1024)).toFixed(1)} MB` : "";

      const navPill = document.getElementById("nav-version-pill");
      const statVer = document.getElementById("stat-version");
      const boxTag = document.getElementById("release-box-tag");
      const boxTitle = document.getElementById("release-box-title");
      const boxMeta = document.getElementById("release-box-meta");
      const heroMeta = document.getElementById("hero-download-meta");
      const installApk = document.getElementById("install-apk-name");

      if (navPill) navPill.textContent = tag;
      if (statVer) statVer.textContent = tag;
      if (boxTag) boxTag.textContent = tag;
      if (boxTitle && rel.name) boxTitle.textContent = rel.name;
      if (heroMeta) heroMeta.textContent = sizeMb ? `${tag} · ${sizeMb}` : tag;
      if (apk && installApk) installApk.textContent = apk.name;
      if (apk && boxMeta) boxMeta.textContent = `Asset: ${apk.name} · ${sizeMb}`;

      ["nav-download-btn", "hero-download-btn", "box-download-btn"].forEach((id) => {
        const el = document.getElementById(id);
        if (el && dlUrl) el.href = dlUrl;
      });
    })
    .catch(() => {
      // Keep graceful static fallback links.
    });
})();
