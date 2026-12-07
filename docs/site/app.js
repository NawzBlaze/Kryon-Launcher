(() => {
  const TIERS = {
    POTATO: {
      title: "Minecraft 1.16.5",
      sub: "Potato Tier · arm32 / Go",
      stageName: "Potato Tier",
      mcBadge: "1.16.5 • Fabric",
      renderer: "GL4ES (Shrink=2)",
      hw: "2 GB Device (Go / arm32) • 512 MB heap • 50% scale • 45 FPS",
      heap: "512 MB",
      scale: "50%",
      fps: "45 FPS",
      gc: "SerialGC · C1-Only JIT"
    },
    LOW: {
      title: "Minecraft 1.20.1",
      sub: "Low Tier · 4-Core",
      stageName: "Low Tier",
      mcBadge: "1.20.1 • Fabric",
      renderer: "GL4ES / MobileGlues",
      hw: "3 GB Device (4-Core) • 1024 MB heap • 55% scale • 60 FPS",
      heap: "1024 MB",
      scale: "55%",
      fps: "60 FPS",
      gc: "SerialGC · Tenuring 15"
    },
    BALANCED: {
      title: "Minecraft 1.21.1",
      sub: "Balanced Tier · arm64-v8a",
      stageName: "Balanced Tier",
      mcBadge: "1.21.1 • Fabric",
      renderer: "MobileGlues",
      hw: "4 GB Device (arm64-v8a) • 1536 MB heap • 75% scale • 60 FPS",
      heap: "1536 MB",
      scale: "75%",
      fps: "60 FPS",
      gc: "G1GC · StringDedup"
    },
    HIGH: {
      title: "Minecraft 1.21.4",
      sub: "High Tier · Flagship",
      stageName: "High Tier",
      mcBadge: "1.21.4 • Fabric",
      renderer: "MobileGlues (GLES 3.2)",
      hw: "8+ GB Flagship (arm64-v8a) • 2560 MB heap • 100% scale • 120 FPS",
      heap: "2560 MB",
      scale: "100%",
      fps: "120 FPS",
      gc: "G1GC · AlwaysPreTouch"
    }
  };

  const setText = (id, value) => {
    const el = document.getElementById(id);
    if (el) el.textContent = value;
  };

  // Tier switcher
  const tierCards = document.querySelectorAll(".tier-card");
  const setTier = (key) => {
    const t = TIERS[key];
    if (!t) return;
    tierCards.forEach((btn) => {
      const active = btn.dataset.tier === key;
      btn.classList.toggle("active", active);
      btn.setAttribute("aria-selected", String(active));
    });

    setText("mockup-title", t.title);
    setText("mockup-tier-sub", t.sub);
    setText("mockup-mc-badge", t.mcBadge);
    setText("mockup-renderer-badge", t.renderer);
    setText("mockup-hw-line", t.hw);
    setText("mockup-heap", t.heap);
    setText("mockup-scale", t.scale);
    setText("mockup-fps", t.fps);
    setText("mockup-gc", t.gc);

    setText("stage-tier-name", t.stageName);
    setText("stage-tier-hw", t.gc);
    setText("stage-heap", t.heap);
    setText("stage-scale", t.scale);
    setText("stage-fps", t.fps);
  };
  tierCards.forEach((btn) => btn.addEventListener("click", () => setTier(btn.dataset.tier)));

  // Showcase mode tabs (Launcher UI vs In-Game Touch HUD)
  const stageTabs = document.querySelectorAll(".stage-tab");
  const stageViews = document.querySelectorAll(".stage-view");
  stageTabs.forEach((tab) => {
    tab.addEventListener("click", () => {
      const target = tab.dataset.stage;
      stageTabs.forEach((t) => {
        const active = t.dataset.stage === target;
        t.classList.toggle("active", active);
        t.setAttribute("aria-selected", String(active));
      });
      stageViews.forEach((v) => v.classList.toggle("active", v.id === `stage-${target}`));
    });
  });

  // Interactive Touch HUD opacity slider + Hide/Show Pad toggle
  const hudRange = document.getElementById("hud-opacity-range");
  const hudLayer = document.getElementById("hud-opacity-layer");
  const hudVal = document.getElementById("hud-opacity-val");
  const hudPadToggle = document.getElementById("hud-pad-toggle");
  let padHidden = false;
  if (hudRange && hudLayer && hudVal) {
    hudRange.addEventListener("input", () => {
      const val = hudRange.value;
      if (!padHidden) {
        hudLayer.style.opacity = String(Number(val) / 100);
      }
      hudVal.textContent = `${val}%`;
    });
  }
  if (hudPadToggle && hudLayer && hudRange) {
    hudPadToggle.addEventListener("click", () => {
      padHidden = !padHidden;
      hudLayer.style.opacity = padHidden ? "0" : String(Number(hudRange.value) / 100);
      hudLayer.style.pointerEvents = padHidden ? "none" : "auto";
      hudPadToggle.textContent = padHidden ? "Show Pad" : "Hide Pad";
    });
  }

  // Interactive Potato Boost Modrinth toggles
  const modToggles = document.querySelectorAll(".mod-toggle");
  const updateModsSummary = () => {
    let active = 0;
    let boost = 0;
    modToggles.forEach((cb) => {
      if (cb.checked) {
        active += 1;
        boost += Number(cb.dataset.fps || 0);
      }
    });
    setText("mods-active-count", `${active} / ${modToggles.length} Active`);
    setText("mods-fps-gain", active > 0 ? `+${boost}% Frame Stability` : "Vanilla Baseline");
  };
  modToggles.forEach((cb) => cb.addEventListener("change", updateModsSummary));

  // Cursor spotlight glow on cards
  document.querySelectorAll(".showcase-panel, .bento-card, .ctrl-card").forEach((el) => {
    el.addEventListener("mousemove", (e) => {
      const rect = el.getBoundingClientRect();
      el.style.setProperty("--mx", `${e.clientX - rect.left}px`);
      el.style.setProperty("--my", `${e.clientY - rect.top}px`);
    });
  });

  // Interactive Hotbar slots inside HUD preview
  const hotbarSlots = document.querySelectorAll(".hb-slot");
  hotbarSlots.forEach((slot) => {
    slot.style.cursor = "pointer";
    slot.addEventListener("click", () => {
      hotbarSlots.forEach((s) => s.classList.remove("active"));
      slot.classList.add("active");
    });
  });

  // Live GitHub Releases metadata
  fetch("https://api.github.com/repos/NawzBlaze/Kryon-Launcher/releases/latest", {
    headers: { Accept: "application/vnd.github+json" }
  })
    .then((r) => (r.ok ? r.json() : null))
    .then((rel) => {
      if (!rel || !rel.tag_name) return;
      const tag = rel.tag_name;
      const apk = (rel.assets || []).find((a) => a.name && a.name.endsWith(".apk"));
      const sha = (rel.assets || []).find((a) => a.name && a.name.endsWith(".apk.sha256"));
      const dlUrl = apk ? apk.browser_download_url : rel.html_url;
      const sizeMb = apk ? `${(apk.size / (1024 * 1024)).toFixed(1)} MB` : "";

      setText("nav-version-pill", tag);
      setText("window-version-pill", tag);
      setText("hero-pill-text", sizeMb ? `${tag} · ${sizeMb} · GPL-3.0` : `${tag} · Open-Source GPL-3.0`);
      setText("hero-version-tag", sizeMb ? `${tag} · ${sizeMb}` : tag);
      if (sizeMb) {
        setText("footer-apk-meta", sha ? `${tag} · ${sizeMb} · SHA-256` : `${tag} · ${sizeMb}`);
      }

      const shaLink = document.getElementById("hero-sha-link");
      if (shaLink) {
        if (sha) {
          shaLink.href = sha.browser_download_url;
          shaLink.textContent = "SHA-256 Checksum";
        } else if (rel.html_url) {
          shaLink.href = rel.html_url;
        }
      }

      ["nav-download-btn", "hero-download-btn", "hero-pill-link"].forEach((id) => {
        const el = document.getElementById(id);
        if (el && dlUrl) el.href = dlUrl;
      });
    })
    .catch(() => {});
})();
