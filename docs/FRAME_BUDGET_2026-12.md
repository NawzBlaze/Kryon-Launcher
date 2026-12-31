# Frame budget — why "60% scale" and 30–50 FPS, and what actually moves the needle

Date: 2026-12-27. Written after the field report: *"vivo V2031, potato mode, HUD shows
30–50 FPS at 60 % scale; I expected 120 FPS."*

This note is deliberately blunt. It states what the hardware can do, what the launcher
was doing wrong, and what changed. No number here is a promise; every number is either
physics (panel refresh) or something your own phone will print.

---

## 1. The 120 FPS question

**A display can only show frames at its own refresh rate.** The FPS chip counts frames the
game rendered; the panel decides how many of them you can see.

- On a **60 Hz panel**, 120 rendered FPS is invisible: the screen still shows 60 new images
  per second. Rendering above the refresh rate only lowers input latency by a few
  milliseconds and burns battery and heat — on a phone that heat is what then drops you to
  30-40 FPS ten minutes later.
- The vivo V2031 (Y20-series) ships a **60 Hz** panel. So on that phone the ceiling is 60,
  and everything the launcher does is about *reaching and holding 60*, not about 120.
- Kryon's own probe reads the panel rate at runtime (`fastestDisplayMode()`), and Settings →
  Memory, Display & Controls prints it: "Frame rate: 60 FPS, your screen's rate". If that
  line says 60, 120 is not a target that exists on that device.

`Uncapped` exists for one honest purpose: to see how much headroom the phone has (the
counter can read 70, 90, 110 while the panel shows 60). It is not a quality mode.

## 2. Why "60 % scale" did not save the frames

Render scale buys back **pixel** cost: shading, fill, framebuffer bandwidth. It does nothing
for:

- chunk mesh building (CPU) — the dominant cost while moving,
- entity/block-entity ticking and rendering setup (CPU),
- draw-call submission through a GL translation layer (CPU + driver),
- garbage collection pauses.

When the profile renders at 60 % of a 720p surface (≈432p) and still sits at 30-50 FPS, the
bottleneck is not the pixels — and lowering scale further mostly makes the picture softer
for 1-3 FPS. That was the trap: the launcher reported the scale it had chosen as if it were
the cause of the frame rate.

The other half of the frame cost is *detail*: fancy graphics, smooth lighting, clouds,
entity shadows, full mipmaps, all particles. On an Adreno 610 passing every draw through a
translation layer, that is 15-25 FPS on its own.

## 3. The bug this round fixed

`PotatoMinecraftOptionsTuner.applyOptimalVideoOptions()` writes exactly those detail keys
(fast graphics, no AO, no clouds, minimal particles, no entity shadows, small mipmaps,
reduced entity distance). It ran **once**, at the moment FPS Boost mods were installed.

After that, anything that rewrote `options.txt` — the in-game video settings screen, a mod
update carrying its own defaults, a restored backup, a hand edit — left the profile on
Fancy at full mipmaps, and no launch path ever put it back. The launcher kept reporting
"60 % scale" while the game paid 100 % of the per-frame cost. That is precisely the state
that produces 30-50 FPS at 60 %.

**Fix:** `VideoDetailProfile` (new, `core/performance`) owns the detail keys and re-asserts
them on **every launch**, idempotently (the file is only rewritten when a value differs, so
it cannot fight the game's own save on exit). Render distance, GUI scale, simulation
distance and frame pacing stay with the launch path, so the two never write the same key.

It is also now a **setting** — Settings → Memory, Display & Controls → *Graphics detail*:

| Level | What it writes | When it is the default |
|---|---|---|
| Performance | fast graphics, no AO, no clouds, minimal particles, no entity shadows, mipmaps 2 (0 under 3 GB), entity distance 0.4, biome blend 0 | POTATO / LOW tier (`auto`) |
| Balanced | fancy graphics, AO on, fast clouds, decreased particles, no entity shadows, mipmaps 3 | BALANCED tier (`auto`) |
| Quality | vanilla: fancy, AO, clouds, entity shadows, mipmaps 4 | HIGH tier (`auto`) |

An explicit choice always wins over the tier — including "Quality" on a weak phone, because
that is the player's call, not the launcher's.

## 4. HUD editor changes

- **Empty-space drags no longer move the selected control.** Touching the sky used to shift
  whichever control was selected; on a screen where the HUD covers a third of the surface
  that reads as "the editor is broken". Drags now move only the control you grabbed; the
  nudge arrows remain for pixel-exact work.
- **The snap grid is visible** while editing (8 dp lines at low alpha), because "snap to
  grid" used to be an invisible rule that quietly decided where your buttons landed.
- Hint text in the inspector states both facts instead of "drag empty space to move it".

## 5. What to check on your phone (2 minutes)

1. Settings → Memory, Display & Controls → **Graphics detail**. On a V2031 with `Auto` it
   must read **Performance**. Then launch once.
2. In the profile folder, `options.txt` should now contain
   `graphicsMode:0`, `renderClouds:false`, `ao:false`, `particles:2`, `entityShadows:false`,
   `mipmapLevels:2`, `entityDistanceScaling:0.4`. If it says `graphicsMode:1`, the launch
   did not re-assert — report it, that is a bug.
3. Let the world load, stand still for 20 s, then walk for 20 s. The FPS chip shows the
   live number; the Play screen's performance card shows the sustained average plus the
   device's own panel rate.
4. If it is still under ~45 FPS: open the profile's mods list and confirm **Sodium** is
   enabled (FPS Boost installs it on first launch; a `.disabled` Sodium counts as
   "not running"). Then try the renderer comparison below.

## 6. If it is still slow — the honest order of levers

1. **Sodium actually running** (not disabled, matching your MC version). Without it,
   Minecraft's own chunk renderer through a translator is the whole story.
2. **Renderer**: MobileGlues vs GL4ES for your exact MC version. They differ by tens of
   percent on Adreno 610-class GPUs, and which one wins depends on the driver. Settings →
   Advanced Runtime & Renderers, launch, measure, switch, measure again. This is the one
   comparison that no amount of code can decide for you.
3. **Shaders off** for the test, and a shader pack removed rather than disabled if it is
   still active (Iris keeps its shadow pass alive otherwise).
4. **Mod load**: a modpack with 150 mods that tick entities cannot be made fast by render
   settings.
5. **Thermals**: 10+ minutes of uncapped rendering heats the phone, and the SoC then
   *clamps* — which reads as "the launcher slowed down". Peak/Match-display pacing exists
   for exactly this.

## 7. What is still not done (and must not be claimed)

- Nothing here was measured on a device in this workspace. These are code changes plus the
  device's own measurement path; the numbers have to come from your phone.
- Server-side / native-side work that would move the CPU ceiling (a better GL translation
  path than the current engine pack ships, for example) is out of scope for a Compose change
  and would be its own round. §8 fixed the decision loop, which is a launcher-side bug; it
  does not change what the GPU can draw.

## 8. The measurement loop was asking for the wrong thing (fixed after §1–§7)

The auto quality ladder (`QualityAutoPick`, `quality_ladder.txt`) is the only part of the
launcher that decides, from a real 60-second measurement, whether the *next* launch renders
more or fewer pixels. Its two thresholds were absolute numbers: raise at **40 FPS**, cut
below **25 FPS**.

On a 60 Hz phone that is backwards. A session averaging 40–55 FPS was classified as
"headroom" and the ladder handed out **+8 % render scale and +1 chunk** for the next launch,
which lowers the frame rate again — a profile that drifts into 30–50 FPS and then sits in the
"hold" band forever because 30–50 is above 25. The one reading that should have caused a cut
caused a raise.

Both thresholds are now derived from the panel (`stepUpFps` / `stepDownFps`):

| Panel | Raise above | Cut below |
|---|---|---|
| unknown | 40 FPS | 25 FPS |
| 60 Hz | 57 FPS | 48 FPS |
| 90 Hz | 86 FPS | 72 FPS |
| 120 Hz | 114 FPS | 96 FPS |

95 % of the panel is headroom; less than 80 % of it for two sessions in a row is a cut. The
two-strike rule, the anti-ping-pong ceiling (`maxStep`) and the ±2 step clamp are unchanged.
At the ladder's floor the log line (and `QualityAutoPick.describe`) now says so plainly —
"this profile does not reach 60 FPS on this phone" — instead of reporting "holding" while the
phone misses a third of its frames.

The renderer A/B trigger had the same shape of bug: a flat **45 FPS**. A phone at 50–54 FPS on
a 60 Hz screen — the most common "almost there" result — never ran the comparison at all. The
trigger is now 92 % of the panel, never below 45 (55 on 60 Hz, 110 on 120 Hz), and the A/B
still keeps the winner and costs one extra launch.

**Not changed, deliberately:** dynamic resolution stays off (`dynamicResolution = false`).
Each DRS step resized the render surface and Minecraft derives its GUI scale from that
surface, so inventories and menus changed size mid-session, and every resize cost frames. The
per-session render-scale slider plus the detail profile in §2 are the levers; re-enabling DRS
would trade a visible interface bug for a few recovered milliseconds.

## 9. The interface is not free: why "60% scale" made the inventory small

Reported after the §1–§8 work: "in potato mode the inventory is very small". It is the same
subject as this whole document — render scale — but the cost lands on the interface, not on
the world.

Minecraft draws its GUI at an **integer** scale, chosen from the window it renders into, and
Kryon hands it a scaled surface. So the interface size is a property of the render scale:

| Phone (panel) | Panel's own GUI | 35 % | 50 % | 55 % | 60 % | 65 % | 89 % | 100 % |
|---|---|---|---|---|---|---|---|---|
| 720 x 1600 | GUI 2, 360 units | GUI 1, 252 units | **GUI 1, 360** | GUI 1, 396 | GUI 1, 432 | GUI 1, 468 | GUI 2, 320 | GUI 2, 360 |
| 1080 x 2400 | GUI 3, 360 units | GUI 1, 378 | GUI 1, 540 | GUI 1, 594 | GUI 2, 324 | GUI 2, 351 | GUI 3, 320 | GUI 3, 360 |

"Units across the screen" is the size meter: **fewer units means bigger buttons**. The
panel's own number (360 on both phones) is the reference. On the 720-pixel phone a 60 %
surface shows 432 units — a fifth smaller than the panel, which is exactly the "tiny
inventory"; at 50 % it shows 360, the panel's size, with **28 % fewer pixels to fill**.

`GuiScaleResolver.plan` therefore no longer accepts a coarser interface than the panel's:

1. Walk **down** from the profile's slider to the first render scale whose GUI is at least
   the panel's size. On a 720p phone, 60 % → 50 %: the interface is fixed *and* the frame
   budget improves.
2. Only if no scale at or below the profile can host it, walk **up** (1080p @ 50 % — GUI 2
   needs a 640-px window, i.e. 60 %). `GuiPlan.raisedForInterface` says when this happened.
3. The panel's density is the reference, never a percentage of it: the old rule allowed the
   GUI to be 30 % coarser ("within 1.3x") and every profile between those two points took
   the whole allowance.

### The dead zone, stated plainly

On a 720-pixel-wide panel, Minecraft can only draw GUI 1 below a 640-px window and GUI 2 at
or above it. **Any slider value between 51 % and 88 % cannot show a panel-sized interface**,
so those values now run at 50 % (GUI 1, panel size) unless the slider is at 89 % or more
(GUI 2, 320 units — 11 % *bigger* than the panel). This is not a rounding choice; there is
no integer GUI scale in that range. Pick ≤ 50 % for "interface correct, cheapest picture",
or ≥ 89 % for "sharp picture, GUI 2".

### The one escape hatch: "Compact" interface

`InstanceSettings.compactInterface` (Settings → Inventory / GUI Scale → **Compact**) keeps
the profile's render scale exactly and accepts whatever GUI Minecraft can manage there —
the old behaviour, 432 units instead of 360 on the 720p phone, 28 % more pixels' worth of
frames. It is a switch with the cost written next to it, not a hidden default.

### Per-tier result with the readable default

| Tier (slider) | 720 x 1600 runs at | 1080 x 2400 runs at |
|---|---|---|
| POTATO (50 %) | 50 %, GUI 1, 360 units | 60 %, GUI 2, 324 units (raised) |
| LOW (55 %) | 50 %, GUI 1, 360 units | 60 %, GUI 2, 324 units (raised) |
| BALANCED (65 %) | 50 %, GUI 1, 360 units | 65 %, GUI 2, 351 units |
| HIGH (100 %) | 100 %, GUI 2, 360 units | 100 %, GUI 3, 360 units |

The quality ladder (§8) still steps scale in ±8-point moves; when a step lands inside the
dead zone the launch uses the interface-safe scale instead, so the ladder's own file can
read 58 % while the session runs at 50 %. The measurement is taken at the real scale, so the
ladder's verdict is about the session that actually ran.

## 10. Addendum 2026-12-29 (v1.3.18) — "20 FPS on Low, inventory tiny" on a V2031

Field report: vivo V2031, Low mode, ~20 FPS, inventory feels very small. Both
symptoms were launcher decisions, and §9's plan was not the one Low actually ran:

1. **Forced compact froze Low at the worst GUI rung.** `preferCompactInterface`
   returned true for every POTATO/LOW/≤4.2 GB profile, so §9's walk-down never
   ran there: 45 % surface (720×324 landscape) → GUI 1 → **720 units**, the
   smallest inventory Minecraft can draw, *below* the panel's own 533. The fix
   is a never-raise search: Auto may lower the surface (never raise it) looking
   for the comfort window — 420 units on ≤1700 px landscape panels, 480 above —
   taking the largest surface still inside it. On 720p that is the 30 % floor
   (480 units, ~37 % of screen width for the inventory) at 44 % of the pixels
   of the old 45 %. Explicit GUI choices still raise; Compact still freezes.
2. **RD4 meshing, not fill, was the 20 FPS.** At 640×288-class surfaces fill is
   trivial even for Mali-G52/Adreno-610; building 81 chunks through a translator
   on a 1.6–1.8 GHz entry CPU is not. LOW is now RD3 (49 chunks), POTATO RD3 to
   4 GB, and a v3 one-time retune rewrites stored profiles (defaults alone
   never reach a saved profile). The quality ladder's RD floor dropped 3 → 2,
   and a severe miss (<½ panel) steps **twice in one measured window** instead
   of −1 step per two sessions.
3. **DRS could resize the inventory mid-session.** Frame-time DRS now stops at
   `sameGuiScaleFloorPercent` — the lowest percent hosting the launch GUI scale.
   Thermal caps bypass it; the ladder re-plans GUI+scale between launches.
4. **The 480×270 surface floor silently overrode small panels** (a chosen 30 %
   on 854×480 ran at 56 %). Floor is now 256×144.

What this does not change: §1. The V2031 panel is 60 Hz, so 60 FPS held steady
is the ceiling that exists on that phone; 120 needs a 120 Hz panel *and* a GPU
that fills it. These fixes spend the existing budget on holding the panel rate
(Sodium running, RD3 meshing, GUI-1-floor surface, panel-paced `maxFps`) rather
than on pixels and chunks the CPU cannot afford. Verify on device: Settings →
Performance check should show sustained FPS climbing session over session as
the ladder settles, and `options.txt` should read `guiScale:1` with the
profile card showing the planned 30 % surface on a 720p panel.

## 11. Round 2 (same v1.3.18 release) — delivery, not just defaults

§10 changed defaults; this round closes the two delivery gaps that would have
kept them from landing:

1. **The FPS Boost self-heal only checked for Sodium.** `applyFpsBoostMods`
   early-returned on `potatoBoostApplied && sodiumPresent`, freezing every
   existing profile's mod set at first-boost time. Enhanced Block Entities
   (§10's catalog addition) and MemoryLeakFix (added here: vanilla GUI/font
   leaks grow the heap until old-gen GC reads as an FPS cliff on 1–1.5 GB
   heaps) would never have arrived. The check now verifies *every* catalog
   mod — tracked slug records (file-on-disk proof, `.disabled` respected)
   plus `PotatoBoostCatalog.isPresentAsFile` jar-name fragments
   (`ferritecore-…`, `enhancedblockentities-…`; Sodium and Sodium Extra kept
   strictly separate) — and installs only the missing subset. The first-boost
   scale clamp now fires only when Sodium itself was missing, so a top-up
   never silently lowers a slider the player raised.
2. **Stale Settings copy claimed "Kryon no longer resizes mid-game"** while
   band-locked DRS (§10.3) does exactly that on weak tiers. Copy corrected;
   the removed DRS switch stays removed (the slider is the ceiling DRS
   borrows down from).

Deliberately *not* changed after re-audit: Sodium chunk-builder threads stay
at 3 on 8-core chips (the field evidence cuts both ways and the in-file
rationale documents the pop-in failure of 2), the big-cluster affinity pin
already no-ops on 2+6 layouts (picked == ncpu guard in kryon_bridge.c), and
Zink stays out of the Sodium path — hosting Sodium on an unmeasured backend
risks a black-screen loop the fallback policy cannot escape while a GL3 mod
forces the renderer. Those need device measurements, not confident guesses.

## 12. Post-merge CI fixes, libSDL3 crash family, self-identifying reports (2026-12-30)

Post-merge `main` CI for #154 failed on three defects that were not in the
merged tree (edits lost in transit) plus one latent string bug:

1. **`PerformanceDiagnosis` `$facts.tier` interpolation.** The RD>4 title read
   `"...on a $facts.tier device"`, which dumps the whole `Facts` data class
   (`...hasSodium=false...`) into the player's diagnosis card. Fixed to
   `${facts.tier}`. This is why CI complained about "Sodium" appearing in a
   vanilla diagnosis — the object dump, not the logic.
2. **`SpeedPreset.MIN_SCALE` left at 35.** Round 1 unified every other scale
   floor at 30%, but the preset's private clamp stayed 35, so `maxSpeed()`
   shipped 35% while docs/tests said 30%. Now 30.
3. **MemoryLeakFix catalog entry missing** from `PotatoBoostCatalog` (the
   `isPresentInNames` branch survived; the entry did not). Restored with its
   test asserts.

**Field crash family — `libSDL3.so+0xb699c` SIGSEGV (two phones, MC 26.x).**
Two hs_err reports (SM6150 and BENGAL/Adreno 61x) died at the identical
libSDL3 offset with healthy host headroom (~800 MB RSS, ~2 GB free) — same
native SDL3 path, not OOM, not driver-specific. `CrashCauseClassifier` now
has a dedicated `SDL_NATIVE_CRASH` family (libSDL3 + sigsegv/problematic
frame, checked before the generic native rule) with honest advice instead of
"try the other renderer" (useless when SDL3 owns the window on 26.x) and the
1.21.x/GLFW escape hatch.

**Reports are now self-identifying.** Both report paths used to append only
`hs_err.takeLast(6000)` — the meminfo tail — while the fault line and native
frames sit near the head. They now use `CrashCauseClassifier.fatalLogExcerpt`
(head + fault/frames window + tail, omissions marked) and open with a context
header: Kryon version + code, device manufacturer/model, Android release +
API, SoC (`Build.SOC_MODEL`/`HARDWARE`), plus RAM/cores/panel/ABI/GL probe on
the recovered-report path. One pasted report is now enough to fix from.

Not fixed here (needs the next field report's Native-frames section, now
preserved): the exact SDL3 function at `+0xb699c`. If it repeats on the same
offset with frames visible, the fix belongs in the SDL3 hand-off
(`org.lwjgl.sdl.libname` / `nativeEngineDir/libSDL3.so` ->
`sdlSetMainReady`) or the bundled libSDL3 build.

## 13. In-app update prompt (2026-12-30, player-requested)

When a new Kryon release is published, installs on older builds now learn
about it from inside the app — politely, and never as a forced gate.

- **Source of truth is the release itself.** `LatestReleaseFetcher`
  (core:runtime) reads the GitHub `releases/latest` payload for
  `NawzBlaze/Kryon-Launcher`; `GithubReleaseJsonParser` picks out the
  `KryonLauncher-v<version>.apk` asset and its `.sha256` sibling by the
  release workflow's own naming. No server, no extra dependency (OkHttp and
  the existing `KryonVersion.USER_AGENT` were already in place). Every
  failure mode (offline, rate-limited, malformed) fails soft to "no update".
- **Decision logic is pure and unit-tested** (`UpdatePolicy`): a network
  check at most once per 24 h (timestamp stamped only on a successful
  fetch, so offline launches retry next time), version-tag comparison
  against the running `VERSION_NAME`.
- **Prompt etiquette:** one dialog at the root of the launcher, only on a
  strictly newer release. "Later" snoozes 7 days (dialog dismiss / back
  press counts as Later), "Skip this version" silences that exact tag
  forever, and an install clears it. Nothing ever blocks play.
- **Install path:** tap "Update now" downloads the APK in-app with progress
  in the same dialog (cancellable), verifies the published SHA-256, then
  opens the system installer through a narrowly-scoped FileProvider
  (cache `updates/` only) with `REQUEST_INSTALL_PACKAGES`. Without
  Android's per-app install grant, the player is sent to that one settings
  screen and the downloaded APK is kept for the retry tap.
- **Disk hygiene:** `cacheDir/updates` is swept on every startup check —
  a downloaded APK is deleted once the installed build catches up with it,
  or after 7 days uninstalled, whichever comes first. Partial `.part`
  downloads are reaped after a day.

## 14. v1.3.19 release (2026-12-30)

Version bump 1.3.18/149 → 1.3.19/150 carrying §13's update prompt as the
only functional delta. The prompt announces releases *after* this one —
1.3.18 installs are never told 1.3.19 exists, by construction (the checker
did not exist in that build to tell them). Known issue carried over, still
open: Minecraft 26.x libSDL3 SIGSEGV at +0xb699c; §12's richer reports are
the instrument for pinning it, 1.21.x/GLFW remains the workaround.

## 15. Bottleneck-aware ladder + 1%-low strikes (2026-12-30)

Two evidence upgrades to the measured quality ladder, from the same field
lesson as §10: on V2031-class phones the wall is CPU chunk meshing, not
pixels — and a ladder that only knows "average FPS" keeps paying for scale
cuts that buy nothing.

- **BottleneckClassifier** (`core:performance`): compares consecutive
  measured windows by frame-time responsiveness to pixel change
  (ΔframeTime / Δpixels). ≈1.0 = GPU_FILL, ≈0 = CPU_SIM, between = MIXED;
  thin, confounded, or panel-capped evidence = UNKNOWN (behave exactly as
  before). The ladder's own steps move scale+RD together, so confounded
  pairs are asymmetric: both-cuts-bought-nothing proves CPU_SIM; any gain
  stays UNKNOWN rather than inventing attribution. Verdicts persist in
  `quality_ladder.txt` (`lastMeasuredFps/Scale/Rd` + `bottleneck`), and the
  last proven verdict carries across same-scale windows until fresh
  evidence supersedes it.
- **Ladder spend:** on CPU_SIM evidence a step-down holds render scale and
  spends the step on render distance (the CPU-side lever); a step-up raises
  scale only and holds RD. At the RD floor the normal cut resumes.
  `describe()` tells the player which lever was spent and why.
- **1%-low strikes:** `fold()` now takes the benchmark's `p1LowFps`
  (GameActivity passes `BenchmarkStats.p1Low` of the same samples). A window
  whose worst seconds fall under half the panel counts slow even when its
  average passes — the stutter is what the player feels. Callers without
  percentiles pass p1 == average and see no change. The benchmark JSON
  already carried p1Low/p95/stutter/verdict (recorder/analyzer); this round
  wires the percentile into decisions instead of only display.

Not done here: PerformanceDiagnosis surfacing the stored verdict (the
ladder's own log line already explains the spend), and frame-time
percentiles finer than the per-second samples — stated honestly in the
benchmark JSON schema.

## 17. HUD editor drag/Done/slider fixes + Sharp preset (2026-12-30)

Field reports from the V2031: in Edit HUD, controls could not be dragged
directly (only the arrow move-pad worked), the top-bar Done tap was eaten
by the bar's own drag detector, and size/opacity sliders lived in the
editor panel instead of next to the selected control. Same session: at
4 chunks / low scale the game looked bad and FPS swung 30–60 — because on
this class of phone pixels are cheap and chunks are dear, the exact
inverse of the max-speed preset.

- **Drag-to-place rewritten** on the standard detector: free 1:1 tracking
  during the drag, grid snap once on release. The previous hand-rolled
  awaitEachGesture+drag() combined with per-delta snapping left a
  touch-slop-plus-snap dead zone in which the control visibly refused to
  move. (All controls' own game-input handlers were already gated off in
  edit mode; the detector itself was the problem.)
- **Top-bar Done un-stolen:** the drag detector lived on the whole bar
  Surface, so a tap on Done whose finger drifted past touch slop became a
  drag and the click died. The detector now lives only on a grip handle;
  Done sits outside any drag surface.
- **Move-bar sliders:** `BedrockHudMoveBar` gains Size and Opacity
  `HudSliderRow`s for the selected control (same 5% quantisation as the
  panel), in a width-bounded surface so the tracks have room.
- **Sharp preset** (`SpeedPreset.sharp`): the manual CPU-bound trade —
  scale raised toward 55–70%, render distance 3 — offered on Potato/Low in
  the Performance check card, sharing the max-speed undo slot. The ladder
  automates the same trade on measured evidence (§15); this is the one-tap
  version before the evidence exists.

## 18. v1.3.20 consolidated release (2026-12-30)

The v1.3.20 release PR prepared on the old branch (version bump + notes
for §15/§16) was never merged — its CI run stalled and the branch
went stale. Rather than ship the ladder without the HUD/Sharp fixes
that field reports demanded in the same breath, the release was cut
once, consolidated: §15 (bottleneck ladder + 1%-low strikes), §16
(predictive back, scrubber off the cold path), and §17 (HUD drag/Done/
sliders, Sharp preset) all ship as **v1.3.20 / versionCode 151**. The
stale release PR was closed as superseded; its notes file was reused
verbatim as the base of the consolidated notes, with HUD/Sharp
sections added. English remains the default; Hinglish stays a planned
Settings opt-in, never automatic (standing decision 2026-12-30).

## 19. Internal scaling, entry-SoC Sodium threads, sustained mode (2026-12-30)

An external AI handoff (V2031-class performance work) was verified claim
by claim against this tree before any of it was implemented. Most of it
checked out; two corrections are recorded below. Implemented here:
Tasks 1, 2, 3 and 6 of that handoff. Task 0 (on-device baseline) cannot
be done from CI — the protocol is at the end of this section and the
numbers are still owed by the device. Task 4 (renderer pack refresh) is
deliberately untouched: the pin only moves on Kryon's own A/B. Task 5
(seeding configs for C2ME/EntityCulling/etc.) is deferred to its own
follow-up, one mod per change, each schema verified upstream first.
Nothing in this section is measured; no FPS number below is a claim.

- **Internal (mod-side) scaling (Task 1).** New per-profile setting
  `internalRenderScalePercent` (0 = off, 30..90 = on; default off).
  `RenderScaleMobileProfile` writes the Render Scale mod's own config
  (`config/renderscale.json5`, Cloth/Jankson — schema read from upstream
  `markuslool/SuperRenderScale` source, never invented: `scale` float +
  `forceLinear`, FSR keys only on >= 1.21.11 builds where upstream has
  them). While active the launch surface plans at 100% at all three
  `GuiScaleResolver.plan` sites, DRS is gated off, and the quality
  ladder holds its scale steps (`QualityAutoPick.fold` gained
  `holdScaleSteps`; render-distance steps still move). Presets
  (Sharp/Max speed) move the internal percent while active and restore
  it on undo. Catalog gains `renderscale` (Fabric, >= 1.20.1) — which
  means the FPS-Boost auto-install now installs it like every other
  catalog mod; safety rests on the mod being inert at its own default
  scale 1.0 while Kryon's setting is off, plus a reset-to-1.0 write
  when a shader pack forces internal scaling off for a launch.
  Correction to the handoff: no Fabulous guard was needed —
  `VideoDetailProfile` only ever writes graphicsMode 0/1 and re-asserts
  it every launch, so Fabulous cannot survive into a Kryon launch.
- **Sodium chunk-builder threads on entry silicon (Task 2).**
  `chunkBuilderThreads(cores, entryLevelSoc)`: entry SoCs (T606 class,
  two big cores total) cap at 2 builders; the previous 3-on-8-core
  choice stays for non-entry chips. The launch path passes
  `PotatoOptimizer.isEntryLevelSoc` (now public — one definition of
  "entry silicon" repo-wide). This is the mobile packs' measured
  value, adopted as data; the on-device A/B (sprint into ungenerated
  terrain, Task 0 protocol) is still owed before anyone calls it a win.
- **ADPF hints always-on + sustained-performance pref (Task 3).** Hint
  reporting moved from the DRS loop into the always-on session
  measurement loop, so profiles with DRS off get hints too (they got
  none before). Session creation still targets the thread named
  "Render thread"; if that name is absent in the :game process, the
  comm names are now logged once instead of retrying silently forever.
  New per-profile `sustainedPerformanceMode` (default off): requested
  on the window before JVM launch, released on destroy, support logged
  either way — Unisoc HALs may ignore it, and the log is the evidence.
- **CPU-aware version suggestion (Task 6).** `suggestVersionFor` gains
  an `entryLevelSoc` input: POTATO/LOW on entry silicon now suggests
  1.20.1 (lighter meshing, mature Sodium) instead of 1.21.1.
  Suggestion only, heap-fit walk unchanged, 1.20.1 added to
  `VERSION_LADDER` so the walk can land on it.

**Task 0 baseline protocol (owed by the device, unchanged):** confirm
the V2031 variant (SoC + GL_RENDERER + RAM); cool phone, unplugged,
same spot; delete `benchmark/latest.json`, 60 s standing + 60 s
sprinting into new terrain; sanity-check `options.txt` keys after one
launch; send one Performance Feedback. Every future perf change
compares against that table at the ±5% noise band.

## 20. v1.3.21 release (2026-12-30)

Ships §19 (internal scaling, entry-SoC Sodium threads, always-on ADPF
hints, sustained-performance pref, CPU-aware version suggestion) as
**v1.3.21 / versionCode 152** so the changes can be measured on the
device they were tuned for (Task 0 baseline protocol, §19). No FPS
claim is made for any of it until that baseline exists. Still
outstanding after this release: Task 5 (per-mod config seeding,
one mod at a time, schemas verified upstream) and Task 4 (renderer
pack refresh — only on Kryon's own A/B, never on say-so).

## 21. Task 5: seeded configs for C2ME + EntityCulling (2026-12-30)

Two more boost mods get launch-time mobile profiles, each schema read
from upstream source first (RelativityMC/C2ME-fabric `dev/1.21.4`
ModuleEntryPoint/ConfigSystem; tr7zw/EntityCulling versionless
Config/EntityCullingVersionlessBase). Jar-present gate, merge-only or
minimal seed, brace/root validation, `.bak` + atomic rename — the
SodiumMobileProfile house pattern throughout.

- **EntityCulling** (`config/entityculling.json`, Gson): Kryon owns
  `tracingDistance` (stock 128). POTATO/LOW get 48 (their 3-chunk
  view), BALANCED 64, HIGH+ untouched. Trace volume grows with
  distance squared, so this cuts background occlusion work several-fold
  at view distances where a 128-block trace buys nothing on screen.
  Seeding a one-key file is safe: Gson fills the rest from the Config
  constructor defaults and the missing `configVersion` keeps the
  current-version initializer.
- **C2ME** (`config/c2me.toml`, NightConfig): Kryon owns the root key
  `globalExecutorParallelism` — and the verification changed the plan.
  Upstream's stock default is already an expression
  (`min(cpus/1.3 - 1, (heapGb - 1)/0.6)`), evaluating to 1-2 workers on
  2-3 GB phones but 3-5 on 4-6 GB entry phones — more workers than the
  two big cores such chips have. So the cap (2) is written only for
  entry-level SoCs with >= 4 GB RAM, the exact region where stock
  overshoots; smaller phones keep upstream's own smaller default
  (forcing 2 there could *raise* their worker count). Merge-only, no
  seed: the file's root `version` key must match the installed build
  or C2ME resets the whole config. `threadPoolPriority` (upstream
  worker-priority key, stock 4) is noted as a future lever and left
  alone here — priority effects on Android-spawned JVM threads are
  unmeasured.

## 22. v1.3.22 release + full UI/engineering audit (2026-12-30)

Ships §21 (C2ME worker cap, EntityCulling trace distance) as
**v1.3.22 / versionCode 153**. The Task 0 device baseline is still the
missing input for every number in §§19-21; nothing here claims
measured FPS. Same day: a full UI and engineering audit pass was run
over the launcher (screens, ViewModel hot paths, build config) —
findings and fixes are recorded in the audit section that follows
this release entry in the changelog of the fix PR.

## 23. Update and state-safety audit fixes (2026-12-30)

A focused follow-up to the UI/engineering audit, kept separate from a
release bump:

- Update offers now require the tag-matching APK and checksum assets;
  malformed, draft/prerelease, missing-checksum and wrong-tag payloads are
  rejected. Download verification fails closed and deletes an unverified
  APK instead of handing it to Android's installer.
- FileProvider authority follows `applicationId`, so the debug
  applicationId suffix and release build do not collide.
- Account and skin repository mutations now finish before `_uiState.update`;
  CAS retries can no longer repeat a delete/select/write. Account upsert is
  one synchronized read/modify/write section.
- The heap label and save path share one clamped value, crash-report actions
  wrap on narrow screens, and the themed-window lookup unwraps Activity
  context correctly.
- Shader guidance no longer presents unmeasured FPS ranges as promises;
  ShaderSafety has a regression test for that copy contract.

Validation still required: GitHub Android CI (compile + unit tests) and an
on-device update/install smoke test. No FPS or device-performance claim is
made by this pass. Remaining audit work includes instance reads inside
`update` lambdas, AtomicFileWriter fallback/fsync review, bounded skin
downloads, and GameActivity lifecycle testing.

## 24. Potato interface sizing and portable profile backup (2026-12-29)

Weak-tier Auto interface planning can now use a 25% surface floor and chooses
the cheapest surface inside the existing comfort window. On the 720x1600
regression case this changes the planned GUI density from 480 to 400 units,
making the inventory about 20% larger on screen; the explicit profile slider
still starts at 30%. Surface/DRS clamps were aligned so the planned value is
the value the game actually receives. This is a visual sizing change only:
no FPS improvement is claimed, and the Task 0 same-spot device baseline and
±5% noise protocol remain required before any performance conclusion.

The HUD editor no longer has the duplicate bottom move bar; controls are
moved by dragging them directly, while the existing inspector retains size,
opacity and reset controls. Offhand is a direct HUD action by default, with
voice chat still optional. Settings also has a manual full-profile ZIP save
and restore flow: portable worlds/mods/configs/packs use the existing
`kryon.json` metadata, restore creates a new profile, and existing worlds are
never overwritten. JREs, renderer packs, logs and cache are excluded.

## 25. Iris shader option-file ownership (2026-12-29)

Source review of Zalith Launcher 2 and Fold Craft Launcher found renderer and
plugin configuration paths, not a universal shader-speed setting. MobileGlues
exposes device/renderer-specific JSON and environment options; Fold Craft
loads renderer plugins and leaves shader-pack enable/disable to Iris or
OptiFine. Those paths do not justify copying a renderer default into every
Kryon instance. The relevant upstream references are
[Zalith MobileGluesRenderer](https://github.com/ZalithLauncher/ZalithLauncher2/blob/main/ZalithLauncher/src/main/java/com/movtery/zalithlauncher/game/renderer/renderers/MobileGluesRenderer.kt),
[Fold Craft RendererManager](https://github.com/FCL-Team/FoldCraftLauncher/blob/main/FCL/src/main/java/com/mio/manager/RendererManager.kt),
and the Iris [loader](https://github.com/IrisShaders/Iris/blob/26.3-new/common/src/main/java/net/irisshaders/iris/Iris.java),
[profile matcher](https://github.com/IrisShaders/Iris/blob/26.3-new/common/src/main/java/net/irisshaders/iris/shaderpack/option/ProfileSet.java),
and [option values](https://github.com/IrisShaders/Iris/blob/26.3-new/common/src/main/java/net/irisshaders/iris/shaderpack/option/values/MutableOptionValues.java).

The Kryon shader profile writer used to write `option.PROFILE=<index>` and a
suffix-less second file in addition to the mobile option writer. Iris instead
reads `shaderpacks/<pack>.txt` as properties, applies the declared option
values, and matches `profile.*` constraints against those values. Kryon now
translates the selected profile's declared constraints into that one canonical
file. It does not write `option.PROFILE`, `profile=LOW`, or a second filename.
The same writer merges mobile caps and profile constraints, replaces only its
managed keys, preserves unrelated player lines, writes atomically, and makes
repeated launch re-assertion idempotent. Crash-safe revert removes only
Kryon-owned entries and retains player lines. OptiFine profile selection is
not invented or reasserted by this Iris fix.

This is a configuration-correctness fix, not a new performance lever: no new
render-distance tier, shadow cap, effect catalogue, or renderer default was
introduced. The persisted values now reflect the pack's declared profile and
the existing caps. No FPS improvement is claimed. Task 0's same-spot on-device
baseline and the ±5% noise protocol are still required, and renderer A/B remains deferred.
The separate MobileGlues whole-file JSON writer audit is intentionally not
bundled into this patch; it needs its own merge/idempotence change and tests.

## 26. MobileGlues JSON ownership (2026-12-29)

`MobileGluesConfig.write` now merges Kryon's existing MobileGlues keys into a
valid existing JSON object instead of replacing the whole file. Unknown keys
and nested player settings survive, while the declared integer values are
re-asserted. Repeated launches are no-ops once the merged object matches, and
writes use the shared `AtomicFileWriter`. Malformed or non-object JSON is left
byte-identical rather than destroyed. Regression tests cover preservation,
idempotence, and invalid-input safety.

This is a configuration-safety fix, not a performance lever. No FPS improvement
is claimed; the Task 0 same-spot device baseline and ±5% noise protocol remain
required, and renderer A/B remains deferred.
