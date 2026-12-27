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
