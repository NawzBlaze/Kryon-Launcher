# Kryon Improvement Backlog

Self-audit from the 2026-12-18 session (user: "tum khud bhi ek baar dekh lena aur
improve karne wali cheezein likh ke fir batches me kar dena"). Items are picked up
in batches; each batch ships as its own PR through the normal CI pipeline.

## Batch 1 — Launch & setup feedback (multi-instance "dusra instance chalta nahi")
Field report: a second profile is created but Play appears to do nothing. Static
review of the launch pipeline (selectInstance → playActiveInstance → preview
dialog → launchGameSurface → GameActivity `:game`) found the flow correct but
**many failure paths return silently** — the user gets no reason. Ship:
- [x] Every silent early-return in `playActiveInstance` / `launchGameSurface` /
      `selectInstance` / mutex-guarded operations now sets an explanatory
      `statusBanner` (busy, no account, no plan, launch already dispatching).
- [x] Status chips on the Play card are actionable: "Java N needed" and
      "Engine needed" tap straight into the 1-Tap Download & Verify flow.
- [x] `createInstance` banner says when Java N still has to be downloaded on
      first Play (removes the "created but won't run" surprise).
- [ ] Field-test the second-instance flow on device; if it still fails, read
      Settings → Diagnostics (Batch 3) or the crash dialog for the exact stage.

## Batch 2 — UI consistency pass ("sab kuch ek jaisa modern nahi lagta")
Play / Discover / Skins / Onboarding share a design language (uppercase
`labelSmall` micro-label + `headlineSmall` title + 24 dp gradient cards).
Settings is the outlier and mixes header styles/radii.
- [x] Settings: screen intro already matched; section titles unified to
      `titleSmall` Bold (Accounts, Appearance & Themes, Compatibility card).
- [x] Card radius standardized to 18 dp in Settings (was a 16/18 mix).
- [x] `animateItem()` on dynamic rows (Settings accounts + theme swatches,
      Play profile chips, Skins saved list) for modern list motion.
- [x] Visible "Import" button in the Play hero action row — the folder icon
      alone was too easy to miss for world import.

## Batch 3 — Diagnostics surface
Crash reports (`filesDir/crashes/`) and the launch checkpoint
(`active_game_session.txt`) already exist; `checkLastGameCrash()` shows a
copy/share crash dialog on every resume until dealt with, so a failed second
instance already surfaces its exact stage. Deferred: a persistent Settings →
Diagnostics row (lower priority — dialog covers field reports).

## Batch 4 — Skins in-game (Ely.by)
- [x] Root cause shipped in PR #26: authlib-injector target was bare `ely.by`
      (wrong API discovery) → session textures never loaded → Steve under the
      account's name. Fixed to the full `authserver.ely.by/api/authlib-injector`
      URL in both agent-arg paths.
- [ ] Field-verify in-game skin on an Ely.by account after v0.7.7.

## Batch 5 — Zalith parity: Zink/Vulkan renderer research
Findings (2026-12-18, ZalithLauncher/ZalithLauncher2 tree):
- Renderers ship as **in-repo AARs**: `ZalithLauncher/libs/NG-GL4ES-release.aar`,
  `ZalithLauncher/libs/kopper-zink-release.aar` (GPL-3 → compatible with our
  LICENSE).
- Their `game/renderer/` layer: `RendererInterface`, `Renderers.kt`,
  `RenderersList.kt` (order: NGGL4ES, GL4ES, KopperZink, MobileGlues, VirGL,
  Freedreno, Panfrost) plus a plugin system (`RendererPlugin` v1 and
  `renderer_v2` with `RendererConfig` data classes) so third-party renderers
  drop in with their own env config.
- LWJGL bundles are Vulkan-enabled (`lwjgl-vulkan/shaderc/vma` jars) — the
  KopperZink (GL-over-Vulkan) path needs them.
- [x] **Integration shipped (manual opt-in first)** — `RendererBackend.ZINK`
      ("Kopper Zink (Vulkan)") added to the enum; `RendererPackManager`
      extracts the Zink stack from the already-pinned Zalith 2.9.2 engine APK
      (`libglxshim.so`, `libEGL_mesa.so`, `libzink_dri.so`, `libglapi.so`,
      `libcutils.so` — all present in tag 2.9.2's `kopper-zink-release.aar`),
      `findRendererLib(ZINK)` requires both glxshim + EGL_mesa (else the
      existing missing-pack fallback swaps to MobileGlues with a banner), and
      `LaunchArgsBuilder` emits the exact Kopper contract:
      `POJAV_RENDERER=opengles3_desktopgl_zink_kopper`, `LIBGL_ES=3`,
      `POJAVEXEC_EGL=libEGL_mesa.so`, `SDL_EGL_LIBRARY` (absolute),
      `LIB_MESA_NAME=libglxshim.so`, `MESA_LOADER_DRIVER_OVERRIDE=zink`,
      `MESA_GL/GLSL_VERSION_OVERRIDE=4.6/460`, the three
      `allow_*`/`force_glsl_extensions_warn` flags, plus
      `LIBGL_DRIVERS_PATH=<native_engine>` (deviation from Zalith: our engine
      libs are not in the app's native dir) and `MESA_GLSL_CACHE_DIR`.
      Crash fallback = existing `renderer_fallback_pending` one-shot flip
      (Zink crash → MobileGlues). Tests: LaunchArgsBuilder Zink contract.
- [ ] **AUTO gating deferred**: `PotatoOptimizer` never auto-picks Zink
      (manual selection only; Sodium/Iris still force MobileGlues). Enable
      AUTO selection after field results show which Vulkan devices handle it.
- [ ] Field-verify Zink on real Vulkan devices (smoothness/FPS vs MobileGlues
      on 1.21.x; older MC versions) before considering it for AUTO.

## Batch 6 — Release v0.7.7
- [x] versionCode 25 + versionName 0.7.7 bump, release marker
      (`.github/releases/v0.7.7.json`) + `docs/RELEASE_NOTES_v0.7.7.md`
      covering PRs #29–#34; tag + APK publish happen automatically when this
      PR merges (Release workflow, same keystore → in-place update).
- [ ] User: in-place install over v0.7.6 and verify (instances/settings kept,
      Play feedback banners visible, Import button, Ely auto-skin, Zink opt-in).

## Batch 7 — Performance deep-dive (field report 2026-12-20, Vivo V2031 class)
Findings (user field report + research):
- "Starting JVM" (tap → first MC frame) = 1–2 min Balanced, ~50 s Potato;
  world creation/open slow; chunks pop in late; ~1 s freezes while moving;
  inventory lags. Root: CPU-bound chunk generation + preset weight — the
  launcher can only shave this, not delete it (device CPU is the floor).
- Recommended-profile bug: RAM/core-only tiering puts every 6 GB phone on
  BALANCED (26 FPS unstable on V2031-class) while Zalith hits 60–100 on the
  same device — their default `options.txt` is far lighter (RD4, fancy off,
  ao off, mipmap 0, particles decreased).
- Wiki ground truth: `prioritizeChunkUpdates` = 0 Threaded (non-blocking) /
  1 Semi Blocking / 2 Fully Blocking — our 0 is correct (comment was wrong);
  `particles` = 0 All / 1 Decreased / 2 Minimal — Potato stays at 1.
- [x] PR A: entry-level SoC detection → LOW tier (SoC tokens: sm4xxx /
      sm6115/6125/6225, atoll/trinket/bengal, Helio mt673x–677x, Unisoc
      ums/sc98xx, entry Exynos/Kirin, mali-g51/g52) so 6 GB entry-SoC phones
      stop landing on Balanced; Balanced preset trims toward Zalith defaults
      (RD 5→4, mipmaps 3→2, entity shadows off, biome blend 2→1); Balanced
      `-Xms` 512→256 MB for faster JVM boot; chunk-option comments corrected.
- [ ] Field-verify: V2031 now plans LOW? FPS vs previous 26; startup time;
      world-load and freeze frequency.
- [ ] Deeper startup work if tap→menu still >60 s: AppCDS archive generated
      at runtime-pack install for the shipped JREs; phase timing breakdown
      (Preparing vs JVM vs MC) surfaced in the boot log.
- [ ] GPU truth source: DeviceProfiler uses the SoC hint (zero-EGL by
      design); an optional EGL-pbuffer GL_RENDERER capture would rank GPUs
      precisely instead of curated token lists.

## Batch 8 — In-game feel & shader policy (field report 2026-12-20)
- [x] PR B: quick-menu gamemode switcher spread F3/F4 across frames (was
      four synthetic events in one instant → MC never saw F3 held during F4);
      second F3 tap restores the debug-overlay state; on-screen keyboard's
      green Enter key now shows a Send icon (pill label "Send" too).
- [ ] Pre-warn before installing a shader when the tier is POTATO/LOW:
      measured 4–8 FPS with BSL on Potato (unplayable, poor quality) —
      suggest Balanced for shaders with a one-tap switch.
- [ ] Investigate why non-BSL shaderpacks fail on the potato stack.

## Batch 9 — HUD editor & controls premium pass
- [ ] HUD editor: richer features + premium visuals after dedicated research
      (user: "edit HUD ka UI acha banao aur bhi jyada features add karo").

## Batch 10 — Premium UI sweep
- [ ] Replace remaining "cheap"-looking UI with premium treatments across
      screens (user report 2026-12-20), after Batches 7–9 land.

## Standing rules (do not regress)
- Never cap FPS at 60 — 260 is the engine ceiling everywhere.
- Renderer policy: MobileGlues for modern 64-bit non-PowerVR; GL4ES only for
  Go-edition / API < 29 / PowerVR / 32-bit.
- Potato C1-only JIT only on ≤ 2.6 GB devices.
- Shader ultra-low profile (≤ 2.6 GB): RD2, 1-chunk shadows, 128 px maps.
- Microsoft sign-in UI stays removed until the flow is reworked.
- Quality-first tuning: cut render distance before cutting visual quality.
