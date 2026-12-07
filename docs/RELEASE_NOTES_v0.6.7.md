# Kryon Launcher v0.6.7 — Fast Boot, Audio Fix, HUD Overhaul & 1,000+ Skins

## Highlights
- **Faster JVM Startup**: Removed synchronous `-XX:+AlwaysPreTouch`, skipped scanning unused JRE debug `.so` libraries during boot, enabled `-Xshare:auto` and `-Djava.security.egd=file:/dev/urandom`, and enabled C1-only JIT (`-XX:TieredStopAtLevel=1`) on Low-tier devices.
- **Audio Fix**: Updated OpenAL driver probing to `ALSOFT_DRIVERS=oboe,opensl,` with `AudioManager.STREAM_MUSIC` volume routing so game audio works reliably across Android devices.
- **Per-Device GPU & SoC Optimization**: Added GPU-vendor-aware renderer selection (Adreno, Mali, PowerVR, Xclipse) and per-GPU MobileGlues `config.json` tuning (`enableExtTimerQuery`, `maxGlslCacheSize`), plus big.LITTLE `ActiveProcessorCount` capping.
- **Mods, Shaders & In-Game Skins**:
  - Shaders now auto-install Iris (+ Sodium) on Fabric, auto-switch to MobileGlues, and pre-configure `iris.properties`.
  - Offline accounts now sync an automatic `KryonSkinPack` resource pack so selected skins appear in-game.
- **1,000+ Online Skins with Search**: Expanded the online skin catalog to 1,000+ skins with category filters, live search, and lazy previews (zero storage until you tap download).
- **Onboarding Player Name**: Added a Player Name field during first-run setup.
- **HUD, Controls & Keyboard Overhaul**:
  - Renamed **Edit Controls** to **Customize HUD** with independent per-button dragging and per-button opacity down to **10%**.
  - Added **Offhand (`F`)** button and smart **Crouch / Fly-Down** (hold to crouch/descend, double-tap to lock, tap again to stand).
  - Removed the Hotbar overlay widget and improved native hotbar touch + inventory tap/drag/long-press right-click accuracy.
  - Added a top-anchored **Live Keyboard Bar** (auto-opens for Add Server/Search/Chat so the keyboard never hides what you type), **Back** navigation in menus/settings, **Close/Copy** buttons on Console Logs, and auto-hide for the top-left status chip once rendering starts.
