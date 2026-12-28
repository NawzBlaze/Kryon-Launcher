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
