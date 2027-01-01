<p align="center">
  <img src="docs/assets/kryon-logo.png" width="140" alt="Kryon Launcher Logo" />
</p>

<h1 align="center">Kryon Launcher</h1>

<p align="center">
  <strong>An open-source Minecraft: Java Edition launcher for Android focused on low-RAM reliability, safe JVM sizing, and transparent compatibility.</strong><br/>
  Built with Kotlin, Jetpack Compose, and the Pojav/Zalith Android JNI runtime bridge.<br/>
  <a href="https://nawzblaze.github.io/Kryon-Launcher/"><strong>Official Website</strong></a> · <a href="https://github.com/NawzBlaze/Kryon-Launcher/releases/latest"><strong>Download Latest APK</strong></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-GPL--3.0-cba6f7?style=flat-square" alt="GPL-3.0 License" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-89b4fa?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-a6e3a1?style=flat-square" alt="Kotlin + Compose" />
  <img src="https://img.shields.io/badge/Native-C11%20JNI%20%2B%20EGL-f9e2af?style=flat-square" alt="C11 JNI" />
</p>

---

## Screenshots

<p align="center">
  <img src="docs/assets/screenshots/01_home.png" width="22%" alt="Home & World Profile" />
  <img src="docs/assets/screenshots/02_explore.png" width="22%" alt="Discover Mods & Shaders" />
  <img src="docs/assets/screenshots/03_skins.png" width="22%" alt="Character & Skins" />
  <img src="docs/assets/screenshots/04_settings.png" width="22%" alt="Launcher Settings" />
</p>

---

## Supported Compatibility Matrix

| Dimension | Supported | Unsupported / Notes |
| --- | --- | --- |
| **Minecraft Versions** | **1.13 – 1.21.11** (LWJGL 3.3.3), **26.1 – 26.4.1** (LWJGL 3.4.1) — latest release 26.4.1 (Deep Freeze) | **< 1.13** (LWJGL 2) is blocked in UI & installer until a verified LWJGL 2 bridge is added. 26.1+ needs Java 25. |
| **Mod Loaders** | **Vanilla**, **Fabric** | **Forge, NeoForge, Quilt** are not implemented and not offered in the UI. |
| **Modpacks** | **Modrinth `.mrpack`** — imported into a profile and installed file-by-file with SHA-1/SHA-512 verification, zip-slip guards and a per-file success/failure report | **CurseForge packs** (need an API key and a different format) are not handled; packs that require Forge/NeoForge are refused with a readable reason instead of half-installing |
| **Java Runtimes** | **OpenJDK 8, 17, 21, 25** (Zalith 2.9.2 runtime packs + validated local `.tar.xz`/`.zip` import) | Exact version/ABI match enforced (`release` + ELF header check); never falls back to older incompatible Java. |
| **Android & ABIs** | **Android 8.0+ (API 26–35+)** on **`arm64-v8a`**, **`armeabi-v7a`**, **`x86_64`** | 32-bit `x86` is not built. 32-bit ARM devices are heap-clamped to `<= 700 MB` (`-Xmx`). |
| **Renderers** | **Auto (smart detect)**, **GL4ES** (`opengles2`), **NG-GL4ES** (Mali-friendly, GL 3.1), **MobileGlues** (`opengles3_mobileglues` — Sodium/Iris), **Kopper Zink** (desktop GL over Vulkan, experimental) | GPU driver bugs vary across Adreno, Mali, PowerVR, and emulators; test on target hardware. Shader packs force a shader-capable renderer (MobileGlues), because Iris needs GL 3.3+. |
| **Accounts** | **Offline**, **Ely.by** and **Custom Authlib** (`authlib-injector 1.2.8` SHA-256 verified); access tokens encrypted at rest with the Android Keystore | **Microsoft sign-in is not implemented** — official servers, Realms and Microsoft skins are unavailable. Offline names cannot join online servers; Ely.by works on servers that accept it. |

---

## Key Features

* **Adaptive Performance Engine (`:core:performance`, v1.0)** — a live layer on top of the presets: a GPU classifier (real `GL_RENDERER` → fill-rate class with a quality-first maximum scale), a thermal governor with asymmetric hysteresis (heat applies instantly, cooling steps down one level at a time), and an adaptive profile (starting scale, DRS floor, render-distance trim, FPS target) whose quality ladder cuts resolution → render distance → particles and *never* textures, mipmaps or shaders. Dynamic resolution is now thermal-aware and aspect-exact; a launch timeline stamps tap → preparing → JVM → first frame into the boot log.
  * Profiles total RAM, free RAM, 32/64-bit ABI, CPU cores, and SoC hints without stalling UI (`DeviceProfiler`); Android Go devices (`isLowRamDevice`) are forced to the Potato tier regardless of total RAM.
  * Recomputes complete, consistent `OptimizationPlan` presets (`Potato`, `Low-End`, `Balanced`, `High`) across heap `-Xmx`, GC (`SerialGC` vs `G1GC`), renderer backend, resolution scale, and FPS cap—while honoring per-profile memory overrides within safe device ceilings.
  * **Live-RAM heap budgeting**: on Potato/Low tiers (and every device with `<= 3.5 GB` total RAM) the heap is also clamped to `80% of currently free RAM - 128 MB headroom` (floor 384 MB), so a crowded device launches with a smaller JVM instead of being LMK-killed mid-game.
  * **Lean Potato JVM**: `SerialGC` on 32-bit (G1 tiny/lean on 64-bit) with a fixed `Xms = Xmx` heap, full tiered C2 JIT everywhere (HotSpot-default Tier4 promotion, `CICompilerCount` scaled 2–4 per CPU, no code-cache cap), and a `256 MB` metaspace cap keep 1–2 GB devices alive without the old shrink→grow GC thrash.
  * Version-aware `options.txt` tuner (supports both traditional `1.x` and year-based `26.x` IDs) that backs up `options.txt.bak` and preserves keybinds, and writes `prioritizeChunkUpdates:0` on Potato/Low for MC >= 1.16.2 (chunk rebuilds stop pre-empting frames while exploring).
  * **The cap is the panel rate** (`FrameStability`, `session_perf.txt`, v1.3.5): 60 Hz → 60 FPS, 90 → 90, 120 → 120, 144 → 144. Nothing is halved after a slow session any more (that rule locked a 120 Hz phone to 60 for good), and "Peak" no longer writes 2× the panel, which made a 120 Hz phone render 240 frames the screen could never show. The three choices are per profile and one tap apart in Settings: **Peak** (panel rate, vsync off — lowest touch latency), **Match display** (panel rate, vsync on — coolest, tear-free) and **Uncapped** (the engine's own `maxFps:260` ceiling, vsync off), which is the one mode where the FPS counter is allowed to read *above* the refresh rate — it exists so a player can see how much headroom the phone actually has, and it costs heat and battery, so it is never the default. A player's own lower cap (45, a battery profile) is still honoured. The panel rate itself is the largest of the probe and the last session's report, because a probe taken before the window asked for a fast display mode often says 60 while the session measured 120; the probe also takes the fastest mode at the current resolution across every supported mode, so a 120 Hz-at-reduced-resolution panel reports 120. The game still writes what it actually sustained each session (p20 of its per-second samples, dynamic-resolution floor, panel rate, plus average/worst/sample count), and no frame rate is claimed for a device that has not written that file.
  * **Potato-tier GL4ES memory knob**: `LIBGL_SHRINK=2`, verified against upstream gl4es docs (only textures with a side > 512 px are halved)—big atlases and pack textures use ~4x less GPU memory while vanilla 16 px block textures are untouched.
  * **Potato Boost**: Installs version- and loader-filtered Modrinth optimization mods with dependency resolution, conflict checks, JAR deduplication, and accurate installed/skipped/failed counts.
* **Touch HUD that knows what your mods need (`:app`, v1.3.4)**
  * **Mod keys appear on the HUD only when the mod that declares them is installed** — Cobblemon's `R`/`M`/`O`/`▲`/`▼`/`Alt`, Mod Menu's `M`, JourneyMap's `J`, zoom mods' `C` — and disappear again when the jar is deleted, taking their saved positions with them. Vanilla profiles get no extra buttons at all; a key the HUD already sends (V for Voice, F offhand, Ctrl sprint, Space, Shift, WASD, E) is never duplicated, and two mods wanting the same key share one button.
  * **Add any key yourself**: Customize HUD → Controls → *Mod & custom keys* opens the full PC keyboard (digits, A–Z, F1–F12, arrows, Space/Enter/Tab/Esc/Delete, modifiers). Every key — mod or manual — is an ordinary HUD slot, so drag, size, opacity, reset, undo/redo and the left/right-handed presets all apply.
  * Controls stay hidden until the world is actually joined, and the whole flow is documented in [docs/GUIDES.md](docs/GUIDES.md).

* **Worlds and storage you can see, and trust (`:app`, `:core:instances`, v1.3.4)**
  * **Backups that cannot eat a world**: the archive is written to a temp file, read back, and only then renamed into place; an empty or truncated archive is refused and the live saves are left alone; each archive carries a manifest, so a single-world backup restores only that world; and a restore that fails mid-swap rolls the world back instead of leaving the only copy parked in `.worlds-old`.
  * **Back up one world or all of them** from Settings → Worlds — a 3 GB survival world no longer drags every test world along — with the newest ten kept and the list showing size and time.
  * **Settings → Storage** shows the active profile's footprint and every other profile's size, and *Free up space* removes only what is safe: backups beyond the newest two, `hs_err` crash dumps, old crash reports, rotated logs and interrupted-restore leftovers. `saves/`, `mods/`, `config/`, resource/shader packs, datapacks and `kryon.json` are never touched — and `.worlds-old` is removed only once its world is back under `saves/` with a `level.dat`, because while it is missing that folder may be the only copy.
* **Every boost mod tuned for the phone (v1.3.22)**
  * EntityCulling gets a launch-time mobile profile: trace distance matched to the view (48 POTATO/LOW, 64 BALANCED, stock 128 elsewhere) instead of tracing past the render distance.
  * C2ME gets a worker cap (`globalExecutorParallelism = 2`) only where upstream's own heap/core-scaled default overshoots — entry SoCs with >= 4 GB RAM. Smaller phones keep upstream's smaller default; the cap can never raise a worker count.
  * Both follow the Sodium house pattern: jar-present gate, merge-preserving writes into the mod's own config file, `.bak`, silent no-op when the mod is absent.
* **Internal scaling: sharp GUI on weak phones, entry-SoC tuning (v1.3.21)**
  * Optional per-profile **Internal scaling** (30-90%): the surface stays at 100% and the Render Scale mod renders only the 3D view small inside it, so menus/inventory/text keep native panel sharpness instead of blurring with the world. Auto-off with shader packs; the quality ladder holds its scale steps while it owns the pixels. Off by default — profiles that never enable it behave exactly as before.
  * Sodium chunk-builder threads cap at 2 on entry SoCs (T606 class: two big cores total) via one shared `isEntryLevelSoc` predicate; ADPF hint reporting now runs on the always-on measurement loop (DRS-off profiles get hints too) with a one-time thread-name diagnostic; opt-in sustained-performance mode (default off, logged when requested).
  * Entry-tier device setup suggests Minecraft 1.20.1 (lighter meshing) instead of 1.21.1 — suggestion only, heap-fit walk unchanged.
* **Bottleneck-aware ladder, draggable HUD, Sharp mode (v1.3.20)**
  * The measured quality ladder classifies each session CPU-bound vs GPU-bound from how frame time answers scale changes: CPU-bound steps hold render scale and trim render distance (the lever that actually touches the CPU wall), a step-up raises scale only, and unclear evidence changes nothing. Benchmark 1%-low seconds now earn slow strikes even when the average FPS passes.
  * Edit HUD: controls drag directly (free 1:1 placement, grid snap on release), top-bar dragging lives on a grip handle so Done taps always register, and Size/Opacity sliders for the selected control sit in the bottom move bar.
  * **Sharp mode** (Settings → Performance check, low-tier phones): render scale raised toward 55–70% with 3-chunk render distance — the manual CPU-bound trade (pixels up, chunks down), never lowering a scale you chose, Undo included.
* **Update prompt that respects the player (`:core:runtime`, `:app`, v1.3.19)**
  * When a newer Kryon release is published, the launcher checks GitHub once a day and — only for a strictly newer version — offers it in a single dialog with the release-notes highlights: **Update now**, **Later** (quiet for 7 days) or **Skip this version** (that exact release never asks again). Nothing is forced and nothing interrupts a launch.
  * Update downloads inside the app (progress + cancel), is verified against the release's published SHA-256, then handed to the system installer. The downloaded APK is deleted automatically once this build supersedes it — or after 7 days if never installed — so it never becomes permanent disk use. Every check failure (offline, rate-limited) is silent. The prompt ships in v1.3.19, so it announces the *next* release and beyond.
* **Potato 60: Low mode reaches the panel, inventory sized for fingers (v1.3.18)**
  * **Weak-tier GUI planning no longer freezes at the slider.** The old forced-compact path pinned a 45% Low profile on a 720p phone to GUI 1 over a 720-px surface — 720 GUI units across, the smallest inventory Minecraft can draw. Auto now searches *downward only* (never above the slider) for the largest surface inside a panel-aware comfort window (420 units on ≤1700px landscape panels, 480 above): on 720p that is the 30% floor — a ~37%-of-screen inventory at 44% of the old pixels. Explicit GUI 2/3/4 still raises the surface; the Compact toggle still keeps your exact scale.
  * **Low render distance is 3 chunks** (was 4; Potato RD3 now extends to 4 GB devices) — at entry-CPU frame rates the wall is chunk meshing through the GL translator, not fill rate. A one-time v3 retune rewrites existing profiles onto the new defaults. The measured quality ladder steps **twice** on a severe miss (under half the panel rate) and may walk render distance to 2.
  * **Dynamic resolution is GUI-band-locked**: frame-time steps stop at the lowest percent hosting the launch GUI scale, so DRS can no longer halve/double your inventory mid-session. Thermal caps still bypass the lock.
  * Smaller: surface floor 480×270 → 256×144 (a chosen 30% on small panels no longer silently runs at 56%), stored scale floor unified at 30%, Performance detail re-asserts `bobView`/screen/FOV effects every launch, FPS Boost gains Enhanced Block Entities and MemoryLeakFix — and existing profiles are now topped up automatically, since the boost self-heal verifies every catalog mod instead of only Sodium. The panel-rate ceiling is unchanged and stated plainly in Settings (a 60 Hz screen shows 60 FPS on any launcher); these fixes spend the budget on *holding* the panel rate.
* **Max speed mode for genuinely weak phones (`:core:performance`, `:app`, v1.3.7)**
  * Settings → Performance check → **Apply max speed mode** sets the profile to **30% render scale and 2 chunks** on every device (the launcher floor since v1.3.18 — on 720p panels also the largest-inventory surface) — roughly a fifth of the pixels of 70% and a fraction of the geometry of 6 — writing scale, GUI plan, view/simulation distance, `maxFps` and vsync immediately. Heap, renderer, mods and GUI scale are untouched, and the FPS cap stays the screen's rate: the preset cuts work, it does not lower a ceiling to flatter a number. Frame rate is still measured per session; nothing is promised on the device's behalf. Offered on Potato/Low-tier profiles that render more than the preset, and whenever the diagnosis says the profile is still too heavy.
* **Performance check (`:core:performance`, `:app`, v1.3.6)**
  * Settings → **Performance check** explains a low or unstable frame rate with this device's own measurements, blockers first: a `maxFps` written below the panel, Sodium/Lithium missing, GL4ES on a driver that reports ES 3.2 (so MobileGlues is available), a heap sized for a flagship on a 3 GB phone, a render distance set too high for the tier — and, when the panel is 60 Hz, the plain fact that the screen cannot present more than 60 frames. Each finding carries the one action that changes it; nothing is inferred from a device name, and no verdict is issued before a session has been measured.
* **Performance feedback you choose to send (`:core:performance`, `:app`, v1.3.5)**
  * Settings → **Performance Feedback** shows the exact report built from the last measured session — phone model, panel Hz, sustained/average/worst FPS, tier, renderer, heap, render scale, mod count, active shader pack, frame pacing — and offers *Send report* (one HTTPS POST through the same endpoint and token as crash reports) or *Share instead* (any app, no server).
  * Nothing is uploaded on a timer or at first launch; there is no consent screen, because there is nothing to send until the player taps. The payload carries no account, world name, server address, file path or install identifier, and a session shorter than 10 one-second samples is never offered. `PerformanceFeedback` (pure JVM) is unit-tested for JSON escaping, size bounds and the real-session rule.
* **HUD editor that closes when you say so (`:app`, v1.3.5)**
  * The dock's touch-claimer is a layer *behind* the panel instead of a pointer handler on top of it, so it still stops drags leaking into the HUD but no longer swallows the taps meant for its own buttons — which is why Done did nothing. Done is a labelled 36 × 46 dp button, and every exit path (rail, top bar, Back) flushes the pending layout save and closes the quick menu.
  * The "world is still loading" card is now **"Building the world"**, one line plus a hairline that fills as chunks stream in, dismissible with a ✕ and animated in and out — no countdown, no instruction.
* **Isolated `:game` Process & Native Bridge (`:core:runtime`, `:app`)**
  * Uses the ZalithLauncher `2.9.2` host JNI contract (`POJAV_RENDERER`, `CriticalNativeTest`, `CallbackBridge`, `ZLBridge`, `LoggerBridge`, `VMLauncher`, Caciocavallo, `MioLibPatcher`, `MioLaunchWrapper`, JNA natives, DNS `resolv.conf`).
  * Single-pass surface resolution scaling, `FLAG_KEEP_SCREEN_ON` during active sessions, lifecycle key/modifier release on pause/focus loss/surface destroy, touch-to-game coordinate mapping for menus + grabbed camera look, hardware keyboard/mouse/gamepad input, and clean `:game` process termination on exit so relaunching never hits a zombie JVM.
* **Security & Privacy**
  * Account access tokens encrypted at rest via **Android Keystore AES-256-GCM** (`AndroidKeystoreTokenProtector`), with automatic non-destructive migration of legacy plaintext `accounts.json`.
  * `allowBackup="false"` plus `data_extraction_rules.xml` / `backup_rules.xml` excluding `accounts/`, `pending_launch.json`, and `crashes/`.
  * Short-lived `pending_launch.json` deleted in `try/finally` on launch; `--accessToken` redacted from launcher/game logs.
  * Hardened `.tar.xz` and `.zip` extractors blocking path traversal, escaping symlinks, and archive bombs, plus SHA-1/SHA-256 verification on downloads and Zalith component manifests.

---

## Required Runtime Downloads

To keep the APK lean, Kryon downloads open-source runtime components on demand from pinned upstream releases:
* **Engine & LWJGL Pack (~185 MB APK fetch, selective verified extraction)**: `ZalithLauncher-2.9.2-<abi>.apk`
* **Java Runtimes (`jre-8`, `jre-17`, `jre-21`, `jre-25`)**: `ZalithLauncher/ZalithLauncher2` tag `2.9.2`
* **authlib-injector (`1.2.8`)**: GitHub release `v1.2.8` / `authlib-injector.yushi.moe` (verified by SHA-256)

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for full license attribution.

---

## Building & Release Signing

```bash
# Unit tests across all modules
./gradlew test --no-daemon

# Debug APK
./gradlew assembleDebug --no-daemon

# Release APK (unsigned unless signing credentials are provided)
./gradlew assembleRelease --no-daemon
```

Requirements: **JDK 21**, **Android SDK 35**, **NDK 27+**, **CMake 3.22.1+**.

### Release Signing
Release builds do **not** use the Android debug key. To produce a signed release APK, supply credentials via environment variables (`KRYON_KEYSTORE_PATH`, `KRYON_KEYSTORE_PASSWORD`, `KRYON_KEY_ALIAS`, `KRYON_KEY_PASSWORD`) or a local git-ignored `keystore.properties` file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Without those, `assembleRelease` outputs an unsigned APK at `app/build/outputs/apk/release/app-release-unsigned.apk` that can be signed later with `apksigner`.

---

## Known Limitations

* Background gameplay service is not implemented: backgrounding `GameActivity` releases held inputs and unfocuses the GLFW window.
* Native C/GPU signals (`SIGSEGV`/`SIGABRT`) outside Dalvik cannot always produce a Java stack trace; Kryon retains `hs_err.log` and `latest_kryon.log` tails for diagnosis.
* Device/GPU verification is explicitly scoped to tested environments in the release notes; universal compatibility across every Android GPU driver is not guaranteed.
