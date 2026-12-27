# Shader & frame-stability engineering: what we measured, what we changed

Written 2026-12 after the field report *"FPS is never stable on a Galaxy A14 or
Vivo V2031 — sometimes 60, sometimes 30, sometimes 1 — and shaders look worse
than they run."* This is the research the changes in 1.2.0 are built on, with the
sources it came from, and an honest statement of what is physically impossible.

---

## 1. Why "60, then 30, then 1" happens on Android

Three independent mechanisms, none of which is fixed by rendering harder.

### 1.1 An uncapped render loop cannot be steady
Kryon's default pacing was `PEAK`: `maxFps = max(120, 2 × panel)`. On a 90 Hz
A14 that writes **180**, on a 60 Hz V2031 **120** — on hardware that sustains
35–50 FPS that is indistinguishable from *unlimited*. The GPU runs flat out, the
SoC heats within minutes, and the frame rate wanders with scene load and
thermal state. Guidance is unambiguous: *"lock frame rates to your panel's
sustained capacity rather than setting 'Unlimited'"* and *"a capped, steady frame
rate usually feels better than an uncapped one that jumps around and heats the
machine"* ([frame-time guide](https://mohagaminglab.vercel.app/guides/understanding-frame-time),
[lightweight-shaders guide](https://space-node.net/blog/lightweight-minecraft-shaders-low-end-pc-2026)).

**Changed:** the cap is chosen from a measured sustained rate, and the panel rate
is the ceiling — frames above it cannot be displayed, they only cost heat.

### 1.2 A cap that is not a whole fraction of the panel judders
Android's compositor (`SurfaceFlinger`) presents on vsync. A 45 FPS stream on a
60 Hz panel alternates 16.7 ms and 33.3 ms frames forever — the average looks
fine, the motion does not ([Android frame pacing](https://source.android.com/docs/core/graphics/frame-pacing)).
Only the panel rate and its integer divisors are stable cadences:

| Panel | Cadences worth offering |
|---|---|
| 60 Hz | 60, 30 |
| 90 Hz | 90, 45, 30 |
| 120 Hz | 120, 60, 40, 30 |

**Changed:** `FrameStability.alignedCaps()` — 45 is never offered on a 60 Hz panel.

### 1.3 The surface never told the compositor its cadence
`Surface.setFrameRate()` exists so an app can state the cadence it will produce.
Without it, SurfaceFlinger infers the rate from present timestamps, fails to
resolve the layer, and buffers frames ahead of vsync — "buffer stuffing", visible
as judder *at any FPS*, including a nominal 60
([maplibre-native #4617](https://github.com/maplibre/maplibre-native/issues/4617)).
Kryon voted the panel's fastest rate unconditionally, even when the game was
paced far below it.

**Changed:** the vote is the paced cap (`FRAME_RATE_COMPATIBILITY_FIXED_SOURCE`).

### 1.4 "1 FPS" is not a frame rate
Sub-4-FPS seconds are stalls: chunk generation, shader program compilation,
GC pauses, and low-memory kills. Feeding them into a controller that reacts to
frame time is how a resize storm starts (the recorded A14 black-screen report).
`GameActivity` already masks them (`fps < 4`), and `FrameStability.sustainedFps`
drops samples ≤ 1 so a stall can never become the basis of a cap.

---

## 2. Shader cost: what actually costs the frame

Every source ranks the same effects, in roughly the same order.

| Effect | Visual weight | Cost | Kryon policy |
|---|---|---|---|
| **Shadow distance** | Low past ~80 blocks | **Very high** | 64 blocks low-end, 96 mid (was 8–16) |
| **Shadow map resolution** | High up to ~1024 px | High | 1024 px low-end, 2048 mid (was 128–384) |
| PCSS / soft-filtered shadows | Medium | High | Hard shadows on weak GPUs |
| Volumetric light / god rays | High | **Very high** | Off (cheapest declared value) |
| Volumetric clouds | High | **Very high** | Off / flat |
| SSR / water refraction | Situational | High | Cheapest declared value |
| SSAO | Subtle but grounding | Medium–high | Kept, at the pack's cheapest value |
| TAA | Medium | Medium | Off; FXAA instead |
| DOF, motion blur, bloom | Low in gameplay | Medium | Off |
| Parallax / POM / PBR | Only with a PBR pack | Medium | Off |
| **Internal render scale** | Small at 1080p | **Very high** | Launcher-managed (55–65 %) |

Sources: [Optimum Realism](https://optimumrealism.com/info/increase-minecraft-fps-with-shaders),
[shaderLABS performance tips](https://shaderlabs.org/wiki/Performance_Tips),
[shader cost breakdown](https://visualfoodie.com/understanding-minecraft-shader-performance/),
[lightweight shader guide](https://space-node.net/blog/lightweight-minecraft-shaders-low-end-pc-2026),
[Photon's own Low profile (1024 px / SSAO 2 steps)](https://deepwiki.com/sixthsurge/photon/2.2-feature-flags-and-settings),
[Iris shadow docs](https://shaders.properties/current/guides/your-first-shaderpack/4_shadows/).

### The mistake this release fixes

Kryon's previous shader profile cut the **visible** part and kept the expensive
one: `shadowMapResolution=128–384` with `shadowDistance=8–24` blocks. Shadows
then disappear a few blocks from the player and what remains is blocky — the
"shaders look broken" report — while the volumetric light, SSR, PCSS filtering
and TAA that actually dominate frame time were only sometimes disabled.

New profile, per device band:

| Band | Shadow map | Shadow distance | Filtered shadows | Volumetrics | SSR | TAA | Render scale |
|---|---|---|---|---|---|---|---|
| ≤2.6 GB | 1024 px | 48 blocks | off | off | cheapest | off (FXAA) | 50 % |
| ≤4.2 GB | 1024 px | 64 blocks | off | off | cheapest | off (FXAA) | 55 % |
| ≤6 GB | 2048 px | 96 blocks | low | low | cheapest | off | 60–65 % |

A 1024 px map at 64 blocks is *sharper per block* than 2048 at 128, covers
everything a player sees while walking, and costs a quarter of the shadow-pass
geometry. The frame money comes from volumetrics, filtering and SSR instead.

---

## 3. What is physically impossible (stated plainly)

These are hardware limits, not tuning problems:

- **120 FPS on a 90 Hz panel is not a frame rate you can see.** The Galaxy A14's
  panel refreshes 90 times a second; a 120 FPS render shows 90 unique frames and
  wastes 30. On the Vivo V2031's 60 Hz panel the visible ceiling is 60.
- **Shaders on an Adreno 610 / Mali-G52 cannot reach 60 FPS.** Those GPUs have
  roughly 3–5× less fill rate and bandwidth than the entry desktop parts that
  benchmark 30–55 FPS under Complementary's *Balanced* preset at 1080p. Kryon's
  shader path therefore runs at 40–65 % render scale with 48–64-block shadows:
  the target there is a *steady 25–40 FPS*, which reads far better than the
  30–60–12 oscillation this release removes.
- **Emulation costs what it costs.** Desktop OpenGL is translated through
  GL4ES or MobileGlues on top of GLES; Sodium's chunk meshing runs on the four
  little A55 cores as often as not. No settings change makes an A14 render like
  an Adreno 730.

Honest expectations after this release (estimates, not measurements — see §5):

| Device | Vanilla + Sodium, no shaders | With the tuned shader profile |
|---|---|---|
| Galaxy A14 (Exynos 850, 90 Hz) | steady 45–60, capped to a cadence it holds | 20–30, steady |
| Vivo V2031 (Adreno 610, 60 Hz) | steady 40–60 | 20–28 |
| OPPO K13 class (Adreno 710-class, 120 Hz) | 90–120 in open terrain | 45–60 at 60–65 % scale |

"Steady" is the point: a 45 that never moves feels better than a 60 that spends
half its time at 30.

---

## 4. What changed in 1.2.0

| Area | Change |
|---|---|
| `FrameStability` (new) | Aligned-cadence ladder, p20 sustained-rate estimator, cap recommendation, PEAK→sync collapse on hardware that cannot hold the panel, session record format |
| `DynamicScaleController` | Flap guard: after two down→up round trips the scale is pinned for the session instead of breathing |
| `GameActivity` | Always-on session sampler (was inside the DRS loop, which is disabled by design since 1.0.11); votes the paced cadence to SurfaceFlinger |
| Options writer | `maxFps` comes from the measured sustained rate, not `2 × panel` |
| `ShaderMobileTuner` | Quality-preserving shadow budget (§2) |

## 5. What was verified, and what was not

- **Verified here:** 173 unit tests across the performance/runtime modules,
  including the new cadence maths, the flap guard, and the retuned shader
  profile. The launcher compiles in CI (`assembleDebug`, `assembleRelease`).
- **Not verified here:** actual FPS on a Galaxy A14, Vivo V2031 or OPPO K13 —
  this sandbox has no Android device, no GPU and no Minecraft. Every FPS figure
  in §3 is an estimate derived from the sources above and the hardware specs, not
  a measurement of your phone.
- **How to check it:** the launcher now writes `session_perf.txt` in the
  instance folder (`sustained=…;drsFloor=…;panel=…`). Play 10 minutes, then read
  that line — the next launch paces to exactly that number. If the sustained
  figure looks wrong for your phone, that file plus the FPS chip is the evidence
  needed to tune the policy for your hardware.

---

## 6. What 1.3.0 changes: shaders that survive contact with a phone

1.2.0 made a running pack cheap enough to hold a frame rate. It did nothing about
the two ways shaders still ruined a session: **the pack was never going to run**,
and **the pack took the game down and nobody said why**. `ShaderSafety`
(`core/performance`) is the policy for both, and this is what it promises.

### 6.1 Diagnosis, not guessing

The generic crash classifier has no shader branch at all — it cannot tell a
shader-compile death from a random native kill. `ShaderSafety.diagnose()` reads
the game log for a short list of phrases only Iris and the GL driver print:

| Failure | Recognised from | What the player is told |
|---|---|---|
| `OUT_OF_MEMORY` | `GL_OUT_OF_MEMORY`, "out of memory (GL)" | The GPU ran out of memory building the pack's targets |
| `COMPILE_ERROR` | "shader compilation failed", "error: 0(", GLSL compile errors | The pack's shaders do not compile on this driver |
| `LINK_ERROR` | "failed to link", "program link failed" | Programs compiled but the driver refused to link them |
| `PACK_INCOMPATIBLE` | "failed to load shaderpack", "shaderpack is not compatible" | The pack is not built for this Iris version |
| `NO_FRAMES` | Kryon's own `kryon:zero-frames` marker | The window opened and never drew a frame |

The words "iris", "shader" or "compiled" on their own never decide anything —
a healthy launch prints all three. Every verdict quotes the log line it came from,
and that line goes into the crash report, so a report says *what* failed instead
of "the game closed".

`NO_FRAMES` comes from the launcher's own 20-second zero-FPS fail-safe, which now
writes `kryon:zero-frames` into `latest_kryon.log` before aborting. It ranks last:
if the log also contains a compile error, that is the real story and it wins.

### 6.2 Self-healing

When a death is diagnosed as a shader failure **and** a pack is enabled, the
recovery path turns shaders off for that profile (`enableShaders=false` in
`iris.properties`) and keeps the pack selected. The banner names the pack and the
reason, and the pack comes back with one tap in Settings.

Before this, a pack that could not compile killed every launch of that profile.
The player saw "the launcher is broken" and had to find the shader screen — which
they could not reach without launching the game.

### 6.3 Refusing the impossible, before the launch

Some packs ask for hardware throughput no entry GPU has at *any* setting. These
are refused at install time rather than applied and left to crash:

| Pack class | Examples | LEGACY / WEAK | MID | STRONG |
|---|---|---|---|---|
| `PATH_TRACED` | SEUS PTGI, Continuum RT, Kappa, Solaris, Bliss RT | **refused** | runs, ~10–20 FPS at lowest profile | runs, at a cost |
| `VOXEL_GI` | Rethinking Voxels, VoxelGI | **refused** | runs, ~15–25 FPS | runs |
| `DEFERRED` / `UNKNOWN` | Complementary, BSL, Sildur's, MakeUp, Photon | runs, ~20–30 FPS at 1024 px | runs, ~40–60 FPS | runs, no FPS claim |

Classification is a curated name list, not keyword guessing: "PTGI" means
path-traced, "ultra" means nothing consistent. An unknown pack is treated as
`DEFERRED` because a shadow-map pack is what most packs are, and the GPU class
decides the profile rather than a guess about the name.

Refusal wording says *not runnable on this device* and why; nothing is deleted,
so moving the instance to a stronger phone keeps the pack.

### 6.4 The profile has to match the promise

The tuner used to pick the shader profile from **RAM**, which is the wrong input:
a 6 GB phone with an Adreno 610 got the MID_END profile because it had memory,
while the GPU paying for the shadow pass could not afford it. `gpuClass` and
`packClass` are now inputs to `ShaderMobileTuner.tuneForExtremePerformance`:

- WEAK/LEGACY GPU → cheapest profile regardless of RAM.
- `PATH_TRACED`/`VOXEL_GI` pack on anything below STRONG → cheapest profile,
  because that is exactly what the verdict promises ("runs at the lowest profile").
- No classification passed → the old RAM-only behaviour, so nothing silently
  changes for callers that have no probe data.

### 6.5 What was verified, and what was not

- **Verified here:** 183 JVM tests (the 173 of 1.2.0 plus 10 for this policy:
  diagnosis precedence, evidence quoting, pack classification, per-GPU verdicts,
  and the GPU-class-driven profile pick). The `:app` wiring is inspection plus
  CI compilation — no Android SDK in this sandbox.
- **Not verified here:** none of the FPS figures above were measured on a phone.
  They are estimates from the sources in §3, and they are worded as estimates in
  the UI ("roughly", "expect") on purpose. The measured numbers remain the ones in
  `session_perf.txt` from your own device.
