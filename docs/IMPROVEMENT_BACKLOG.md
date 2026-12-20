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

## Batch 11 — Local Server Hosting (NEW FEATURE, spec 2026-12-20)
Spec: host a MC Java server locally from the launcher; smooth on2 GB entry
phones; owner plays on the same device while hosting; friends who already
played get a way to start the server even when the owner isn't playing;
research first, magic optimization, minimal quality loss.

### Research & architecture (read before coding)
- **Process model**: client JLI runs in-process; the server must be a
  **second OS process** (`ProcessBuilder` on the JRE's `java` binary —
  reuse `runtimePackManager.findBestJre(serverMcVersion.requiredJavaMajor)`).
  Lifecycle held in an app singleton so it survives navigation; graceful
  stop = stdin `stop` → destroy timeout.
- **Server jar**: vanilla via Mojang piston-meta version manifest
  (`downloads.server.url` + sha1 verify) downloaded on-device. PaperMC
  (`api.papermc.io`) = big CPU wins on weak phones (async chunk IO, mob
  caps) → planned v1.1 toggle, vanilla first for simplicity.
- **"Magic" server.properties preset** (biggest levers, least visible loss):
  `view-distance`4 weak /6 mid (per-player chunk load = the CPU killer),
  `simulation-distance`5 (vanilla floor), `max-players`2-4 by tier,
  `sync-chunk-writes=false` (async region IO — removes save hitches),
  `online-mode=false` v1 (friends join with launcher usernames; Ely.by
  server-side validation via authlib-injector javaagent = phase2; security
  model = LAN/trusted-friends only).
- **Play-while-hosting budget**: client heap + server heap ≤55% of total
  RAM minus OS reserve.2 GB phone: client Potato512 + server256 + OS →
  warn and force Potato client + view-distance4 server (older MC hosts
  much lighter:1.16.5 server runs in256-384 MB).
- **LAN join**: dedicated servers do NOT broadcast LAN discovery — show a
  shareable `192.168.x.x:25565` string via Android share sheet.
- **Remote start (friends)**: phone is behind carrier NAT — control plane
  and data plane are separate problems:
  - Control: **public MQTT broker over TLS** (no backend we must run):
    owner gate = Android foreground service (battery-whitelist prompt)
    subscribes `<inviteToken>/cmd`; friends' Kryon launchers (invite token
    issued when they disconnect from a session) publish `start/stop/status`;
   128-bit token = authorization, rotate to revoke. Document broker-operator
    visibility in the threat model.
  - Data: remote friends still can't reach25565 through NAT → v1 remote
    start targets **same-WiFi friends** (LAN IP) first; Tailscale/playit
    tunnel research = phase2b.
- **Phasing**: S1 = ServerManager core (download+verify, preset, JRE,
  process lifecycle) + Start/Stop UI + share address; S2 = play-while-host
  budget + console + tier polish; S3 = MQTT invite gate + remote start.
- [x] **S1 shipped**: `LocalServerManager` (Mojang manifest → server jar with
  SHA-1 verify + progress, tier-tuned `server.properties` with motd
  sanitization, RAM/version-scaled server heap, SerialGC/G1 server JVM args,
  second-process launch with log streaming, graceful `stop`, latest-world
  copy that never clobbers, LAN IPv4 detection); `ServerPhase` UI state +
  `serverStart`/`serverStop` in the ViewModel (no operationMutex — a slow
  download must not block Play); **Server** button in the instance hero row →
  dialog with EULA checkbox, world-copy checkbox, ≤3 GB warning, live
  address + Android share sheet, stop, and log tail; unit tests for preset,
  heap, JVM args, SHA-1 vector, world copy, EULA.
- **Full design (read before coding): `docs/SERVER_ARCHITECTURE.md`** —
  process model, CPU/RAM budget math, the `KRYONSYNC/1` world-backup
  protocol (raw-socket rationale vs cleartext HTTP, single-writer
  invariant, SHA-256 verification, zip-slip guards), S3 MQTT plan.
- [x] **S2 shipped** (PR #39): play-while-host budget —
  `-XX:ActiveProcessorCount` pool sizing, co-run server heap step-down,
  launch-time client tier override POTATO/LOW with visible banner; console
  autoscroll + Copy. → SERVER_ARCHITECTURE §2
- [x] **S2.5 shipped** (world backup sync): owner snapshots
  (`save-all flush` → zip → SHA-256 → manifest, keep 5, periodic 10 min +
  on Stop + manual button) served over `KRYONSYNC/1` (raw socket, token
  auth) with SHA-256-verified, zip-slip-guarded restore into `saves/`;
  share line carries `host:port/token`. → SERVER_ARCHITECTURE §3
- [x] **S3 shipped**: MQTT invite gate + remote start — `RemoteStartGate`
  in a user-opt-in foreground service (Paho over TLS to public brokers,
  backoff + failover), strict `reqId` protocol on `<inviteToken>/cmd`,
  friend-side session + status polling in the Server dialog, battery-opt
  exemption prompt, Paho R8 keeps. Reuses the S2.5 invite token.
  → SERVER_ARCHITECTURE §4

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

## Batch 13 — Server v2: in-process JLI in `:server` + RCON + MOTD
- [x] **Exec fix (the `error=13` bug)**: Android 10+ (W^X on API 33 /
  targetSdk 35) refuses `exec()` of `jre/bin/java` inside app-private
  storage. New `ServerHostService` (`:server` process, specialUse FGS)
  boots the server JVM **in-process** via `VMLauncher.launchJVM` after the
  game's proven prepare/dlopen sequence; `chdir(serverDir)` replaces
  `ProcessBuilder.directory()`.
- [x] **Cross-process lifecycle**: `.kryon_status` file
  (`starting` → `exited:<code>` / `failed:<msg>`) + `server.log` tailing
  (LoggerBridge) replace `Process.waitFor()`; a vanished `:server` process
  stuck on `starting` settles as a crash.
- [x] **RCON control plane** (`MinecraftRcon`, loopback :25575, per-session
  random password in `server/.kryon_rcon`): graceful `stop` and snapshot
  `save-all flush` — no stdin exists anymore. `serverProperties` now writes
  `enable-rcon=true` + port + password.
- [x] **Custom server name (rename)**: `InstanceSettings.serverMotd` +
  Server-dialog field ("Server name (friends see this)"); written as MOTD
  at next server start; default `Kryon • <profile>`.
- Removed dead exec path: `launchServer` / `stopGracefully` / `sendCommand`.
- Follow-up: per-friend start permissions on the remote gate (token-only
  auth today), owner-visible `:server` crash reports.

## Standing rules (do not regress)
- Never cap FPS at 60 — 260 is the engine ceiling everywhere.
- Renderer policy: MobileGlues for modern 64-bit non-PowerVR; GL4ES only for
  Go-edition / API < 29 / PowerVR / 32-bit.
- Potato C1-only JIT only on ≤ 2.6 GB devices.
- Shader ultra-low profile (≤ 2.6 GB): RD2, 1-chunk shadows, 128 px maps.
- Microsoft sign-in UI stays removed until the flow is reworked.
- Quality-first tuning: cut render distance before cutting visual quality.
