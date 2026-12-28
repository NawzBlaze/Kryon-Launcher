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
      (`.github/releases/v0.7.7.json`) + `docs/release-notes/0.7.7.md`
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
- [x] Shader pre-warn shipped: `requestInstallProject` gates SHADER installs
      when `performanceTier` is POTATO/LOW → AlertDialog with the measured
      "4–8 FPS on Potato" warning, one-tap **Switch to Balanced & install**
      (`applyPerformancePreset(BALANCED)` mutex-ordered before the install),
      Install anyway, and Cancel. Tier now tracked in UiState (bootstrap,
      onboarding, preset switch).
- [x] Investigate why non-BSL shaderpacks fail on the potato stack — root
  cause: the potato stack is GL4ES and Iris needs a modern GL. Fixed by
  auto-upgrading the launch renderer GL4ES → MobileGlues whenever an active
  shaderpack is present (LaunchArgsBuilder, with test), so shader installs
  work on every tier instead of only after a manual preset switch.
- [x] Peak shader performance pass (v0.7.10): mid-range (4.2–6 GB) profile —
  shadow pass 3-chunk / 384px / 24-block (between low-end and default),
  shader render-scale mid step50% (was40% low /55% higher), Iris shadow RD3.

## Batch 9 — HUD editor & controls premium pass ✅ (PR D+E)
- [x] HUD editor redesigned: gradient accent strip, sectioned layout
      (Position & Size / Camera & Movement / Overlay), title + editing label.
- [x] New features: per-element Size slider (0.5–1.6×), 4-way Nudge pad
      (8 px steps) + Center element, Joystick Deadzone slider, Auto-Jump toggle
      (wired to options.txt at launch, 1.11+ gated), Snap-to-grid toggle
      (new `snapToGrid` config + 8 px quantized drag), Reset-all pill,
      proper Save button.
- Deferred (needs behavior wiring first): `dynamicJoystick`, `sneakMode`
  — config fields are currently unwired; do not expose until consumed.

## Batch 10 — Premium UI sweep ✅ (PR D+E, focused scope)
- [x] Shared `SectionHeader` component (gradient accent bar + bold title)
      applied to Settings (Accounts, Appearance), Skins (Saved Skins),
      Discover (Results).
- [x] Discover result cards: hairline `outlineVariant` border.
- Remaining polish (non-blocking): OnboardingScreen sweep, Skins gallery
  card borders.

## Batch 11 — Local Server Hosting: SHIPPED (v0.7.15) then REMOVED (v0.7.17)

Removed by explicit user decision ("server host karne wala option100% remove":
no use for it). All hosting UI, the `:server` process, MQTT remote-start,
KRYONSYNC backups, RCON and Paper/Geyser integration were deleted from the
codebase. Superseded by the PVP/modpack roadmap in `docs/ROADMAP.md`.

## Batch 12 — Startup: AppCDS + boot phase timing
- [x] **AppCDS for Java 17/21** (ask: "Starting JVM" minimization):
  `LaunchArgsBuilder.cdsArchiveArgs` adds `-Xshare:auto` +
  `-XX:SharedArchiveFile=<cache>/kryon-cds-<jreVersion>-<homeHash>.jsa`;
  while the archive is absent (or > 400 MB) it also passes
  `-XX:+ArchiveClassesAtExit` so the first clean JVM exit dumps it. The
  archive name pins the exact JRE version (from the JRE `release` file) so a
  JRE upgrade starts fresh; stale `kryon-cds-*.jsa` files are swept from
  cache. Stale/unusable archives degrade to a JVM warning under
  `-Xshare:auto` — they can never block a launch. Java 8 skipped (no dynamic
  archiving; needs a separate dump run) — deferred.
- [x] **Boot phase timing already in place** (`bootMark` `BOOT[+Xms]` marks:
  config → surface → thread → env → dlopen → VMLauncher → first JVM log
  line (new) → first frame). First-JVM-log mark closes the gap between
  "calling VMLauncher" and "first frame" so the CDS win is measurable.
- Follow-up: verify on device that `BOOT` lines show a shorter
  first-frame window on launch 2+; add Java 8 CDS only if1.8 startup
  still hurts.
- **v0.7.8 hotfix (0.7.9)**: `-XX:+ArchiveClassesAtExit` aborted ALL
  Java 17/21 launches ("Unexpected +/- setting in VM option") —
  `ArchiveClassesAtExit` is a **ccstr path flag** (openjdk
  `cds_globals.hpp`), not a boolean. Corrected to the official two-step
  flow: dump run `-XX:ArchiveClassesAtExit=<path>`, use run
  `-XX:SharedArchiveFile=<path>`; added <256 KB truncated-archive
  re-dump guard.

## Batch 13 — "All versions run smooth, latest included, even potato" (ask, v0.7.22)

End-to-end audit of the latest-version launch chain (2026-12-21), every link
verified before changing anything:

- [x] Version picker: live Mojang manifest (newest 30) + curated defaults
      (26.3/26.1/...), pre-1.13 filtered by `isSupported`.
- [x] `MinecraftVersion`: 26.x -> Java 25, LWJGL 3.4.1, heap floor 1400,
      modern option keys; snapshot year rules (2026 -> 25).
- [x] jre-25 pins checked file-by-file against the pinned Zalith commit via
      GitHub API — arm/arm64/x86_64/universal all match; `bin-x86` absent
      upstream on purpose (Java 25 has no 32-bit x86 build).
- [x] First Play downloads a missing JRE (`presetForDevice` ->
      `downloadAndInstallJre`, progress banner); create-instance banner
      announces it.
- [x] AppCDS gate is `< 17` -> Java 25 already included (KDoc corrected;
      Java-25 dump lifecycle now test-locked).
- [x] Fabric loader resolves per-version from meta.fabricmc.net (cache is
      per MC version, new versions always fetch).
- [x] Options tuner: all four tiers, modern/26.x keys; boost-mod catalog is
      min-gated (latest gets every mod Modrinth actually ships; dead mods
      keep accurate max caps only).
- [x] AUTO renderer consumes the GPU probe (ES version / PowerVR / Mali
      tier matrix); renderer packs carry LWJGL 3.4.1 + 26.x SDL bindings.
- [ ] Field: first Play on a 26.x profile downloads Java 25 and reaches the
      world (checklist in RELEASE_NOTES_v0.7.22).
- [ ] Field: Zink manual opt-in on a Vulkan phone (P5 validation, still
      open from Batch 5).

**Fixed here:** HIGH tier was the only tier missing
`prioritizeChunkUpdates=0` (threaded chunk builds) — the field report's #1
exploration-stutter source; the old "quality" assertion conflated block
order with build scheduling. Plus matrix-lock tests: CDS-on-Java-25,
tuner-on-26.3-HIGH, `1.21.11`/2026-snapshot Java buckets.

## Batch 14 — PVP Mode: smart aim + professional controls (ask, v0.7.23)

- [x] `PvpAimSnap`: tap -> mouse-count delta using Minecraft's exact turn
      curve `1.2·(0.6s+0.2)³` deg/count (1.8→26.x verified) + vertical-FOV
      projection; options.txt `fov` parsed across BOTH era encodings
      (normalized -1..1 and raw 30–110 degrees).
- [x] Hold-to-smart-aim engine: hold Attack + tap anywhere -> aim snaps and
      the hit engages until release; hold Place + tap -> snap + one place.
      Gated entirely on button hold — bare taps do nothing in PVP Mode and
      the whole engine is off outside it, so survival mining/breaking is
      untouched. CPS HUD counts smart taps.
- [x] Controls preset: Attack/Place (and the action cluster) move LEFT via
      the existing `leftHanded` layout flag at 1.2x size; `pvpPresetApplied`
      records the change so toggle-off reverts exactly what toggle-on set
      (offsets never touched).
- [x] Play-screen PVP card (top slot): master switch, smart-aim / left-
      controls / PVP HUD toggles, aim-sensitivity slider written straight to
      options.txt, one-tap PVP pack, Fight button.
- [x] Quick Actions menu redesign: titled header + hairline divider, light-
      on-dark tiles (white 10% fill, hairline border) for daylight
      legibility, sky accent for active state; PVP HUD tile removed — PVP
      lives only on its card (standing rule: never in the quick menu).

### P6/P7 follow-ups from the performance brief (same release)

- [x] P6a game-thread priority (boot + world-load re-apply).
- [x] P6b PerformanceHintManager session, frame times from the DRS sampler
      (tid via /proc comm scan — Java exposes no cross-thread tid).
- [x] ~~P7a FSR1 default-on below native scale~~ — reverted: FSR1 is now
      always off (reason in `MobileGluesConfig`).
- [x] P7b timer query extended to Mali (field-verify: revert on regression).
- [x] ~~P7c maxGlslCacheSize 256 -> 512~~ — the unit is MB; now 32, as in
      ZalithLauncher2.
- [x] PVP feature RETIRED ENTIRELY (v0.7.24 field: keep the screen empty) —
      card, smart-aim engine, keystrokes/CPS overlay, launch-config plumbing
      and all model fields removed; one-time ControlLayoutStore.load migration
      reverts the preset's leftHanded/scale changes; touch input is pure
      Bedrock parity again.
- [x] Mod-pack suggestions RETIRED (v0.7.24 field: no self-suggested packs) —
      KryonPacks catalog + applyKryonPack removed; the section is a hub now:
      browse Modrinth modpacks (Discover, creates the pack's own profile),
      install client via the existing version picker, import .mrpack.
- [ ] P5 Zink AUTO gating + field verify; P8 MAX tier (opt-in, quality-trade —
      held back until explicitly requested); P9 thermal notice; P6c big-core
      affinity (needs in-tree bridge source — skipped while bridge ships
      prebuilt).

## Batch 15 — Peak performance vs ZL2/Mojo (ask, v0.7.23)

**Ask (2026-12-22):** *"Kryon ki in-game performance kaafi weak hai — wahi ZL2
aur Mojo mein kaafi high [same hardware]. Boost it 2-4x, as much as you can,
peak performance, without much quality compromises."*

Line-by-line JVM/launch diff against ZalithLauncher2 (2.9.2/2.9.3 source) and
Mojo — both run plain HotSpot defaults (no GC/JIT flags, full tiered C2, all
cores) with lighter default options than Kryon. Kryon already wins on options
(RD 4 + quality floor + 55–75 % scale/FSR1), so the gap was launcher-side
flags:

- [x] **Full tiered C2 on every device** — `TieredStopAtLevel=1`,
      `CICompilerCount=1` and all `ReservedCodeCacheSize` caps removed;
      Tier4 = HotSpot default 5000 (was 10000 = 2× later C2). Was: 32-bit /
      ≤1.7 GB on POTATO and !64-bit/<4-core on LOW stuck on C1 — the
      documented −20–40 % steady-state FPS with an A/B that never ran.
- [x] **`ActiveProcessorCount` uncapped** (was 6) — 8-core SoCs recover
      JIT/common-pool/ergonomic parallelism (ZL2 passes all cores; their
      `bigcoreaffinity.c` is dead code and Mojo's affinity is default-off —
      not the gap, not shipped).
- [x] **G1-tiny GC threads scale** with cores (2–4 / 1–2, was hardcoded
      2+1) — matches lean/balanced; HotSpot ergonomics run 4–5 on 8 cores.
- [x] **LWJGL `Debug`/`DebugLoader` removed** from the 26.x (3.4.1) path —
      v0.6.5 diagnostics; ZL2 ships neither flag.
- [x] **`CICompilerCount` = cores/2 clamped 2–4** on every arm (was 2/3 flat).
- [x] **G1-tiny finally gets the young-gen floor** (`Unlock` +
      `G1NewSizePercent=10`) **and `ParallelRefProcEnabled`** — the pair
      lean/balanced already shipped; tiny serves the 512–1024 MB potato/low
      heaps where the "start janky, settles" storm bites worst.
- [x] **Big-cluster affinity for the game main thread** — new
      `nativePinCurrentThreadToBigCluster` in `kryon_bridge.c`, called on
      `KryonJvmThread` right before `VMLauncher.launchJVM` (that thread
      becomes MC's render/tick thread; children inherit the mask).
      Kill-switch env contract `KRYON_BIGCORE=1` (read natively); uniform
      SoC / missing cpufreq sysfs = silent no-op. Plus
      `THREAD_PRIORITY_DISPLAY` on the same thread. Refined 2026-12-28:
      the mask now takes cores above ⅔ of max frequency and never pins
      fewer than three cores — inherited workers (GC/JIT/chunk) must not be
      caged on 1–2 cores; most entry layouts are left unpinned for the
      scheduler/ADPF instead.
- [x] Re-diffed every renderer env (GL4ES/NG/MG/Zink incl. `MESA_GLSL_CACHE_DIR`
      and MG `config.json`) against ZL2 + Mojo — already at/above reference;
      no change needed. GameActivity loops audited: all delay-gated, no busy
      pumps (log pipe is blocking-read).
- [x] Docs synced: README, ARCHITECTURE, AUDIT rail, ROADMAP standing rules,
      site copy, BENCHMARK_LOG JIT A/B decision; `release-notes/0.7.23.md`.
- [x] Verification: shipped `buildJvmArgs` extracted and executed — 41 + 38
      scenario checks across two passes (4 tiers × 32/64-bit × 2/4/8 cores);
      affinity C function compiled `-Wall -Wextra` clean and executed
      (kill-switch + no-op paths); unit tests updated (CI runs them).

**Open:**
- [ ] Field: 60-second benchmark harness per tier → fill BENCHMARK_LOG
      JIT/GC rows; no FPS numbers estimated anywhere (guard rail 5).
- [ ] Follow-up: engine pin 2.9.2 → 2.9.3 (SDL/GLFW context fixes, ZL2 PRs
      #2400 et al) — needs SHA-pin updates + on-device smoke before moving.
- [ ] Follow-up: Android ADPF (`PerformanceHintManager`) frame hints —
      needs per-frame work reporting from the engine path.
- [ ] Available quality dials (need field data first): Potato `particles`
      1 → 2 (Low already ships 2 — tier inversion), Low
      `entityDistanceScaling` 0.75 → 0.6 (Balanced ships 0.6 — inversion).
- [ ] Follow-up: `Surface.setFrameRate` (P1-B) still queued.

## Standing rules (do not regress)
- Never cap FPS at 60 — 260 is the engine ceiling everywhere.
- Renderer policy: MobileGlues for modern 64-bit non-PowerVR; GL4ES only for
  Go-edition / API < 29 / PowerVR / 32-bit.
- Full tiered C2 JIT on every device (v0.7.23) — never re-introduce
  `TieredStopAtLevel=1` or a `ReservedCodeCacheSize` cap; Tier4 stays at
  HotSpot's default 5000.
- Shader ultra-low profile (≤ 2.6 GB): RD2, 1-chunk shadows, 128 px maps.
- Microsoft sign-in UI stays removed until the flow is reworked.
- Quality-first tuning: cut render distance before cutting visual quality.
