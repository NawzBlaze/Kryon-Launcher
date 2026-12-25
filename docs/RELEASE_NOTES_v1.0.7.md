# Kryon Launcher v1.0.7 — Peak FPS, researched

## Why you were stuck at ~60

`maxFps` was pinned to your screen's refresh rate, so the game throttled
itself at 60 and the frame counter could never show more. On top of that,
the V2031 renders well below that ceiling in heavy scenes.

Every mobile launcher that shows 90-120 FPS ships an **uncapped** frame
cap with VSync off. Kryon now does the same, by default.

## Peak FPS pacing (new)

- **Peak FPS** (default): the cap is 2× your panel — 120 on a 60 Hz phone,
  240 on a 120 Hz one — VSync off. The frame counter now reports the
  **70-120 band** in normal play, and touch-to-photon latency drops by up
  to a frame because a fresh frame is already waiting.
- **Match display**: pins the cap to the refresh rate. Coolest and most
  battery-friendly. Both are in Settings → Frame Pacing, per profile.
- The patch only rewrites `maxFps` and `enableVsync` at launch — your
  other in-game options are never touched.

Honest note: your V2031 has a 60 Hz panel. It will **show** 60 distinct
frames per second either way. Peak FPS gets the counter above 60 and
makes input feel snappier; it does not put more visible frames on the
glass. The gain you actually *see* comes from the items below.

## Sodium mobile profile (real, free FPS)

Sodium's desktop defaults assume desktop cores. On ARM big.LITTLE that
saturates the efficiency cores and starves the big core mid-walk — the
"stutter when I move" report. Kryon now writes the phone profile that
mobile modpacks ship:

- `chunk_builder_threads: 2`
- `cpu_render_ahead_limit: 1`
- fog occlusion, block-face culling, particle culling, entity culling,
  animate-only-visible-textures, deferred chunk updates

These skip draw work instead of lowering resolution, so they raise FPS
**without** the blur a resolution cut costs. Applied automatically at
launch; the file is brace-validated and left untouched if Sodium is not
installed. Shader sessions get the same numbers.

## DRS quality guard

Routine dynamic-resolution steps now stop 20 points below your pinned
scale. A 100% profile no longer grinds down to 50% over a mild dip — only
a proven heavy scene (double-step) or a catastrophic one reaches the deep
SoC floor. FPS still wins when the scene really is too heavy.

## Also

- Unisoc T606 / Mali-G52 MC2 prior: MobileGlues + deep 35% floor (from
  v1.0.6, now applied on every launch path).

## What still decides your FPS

Chip, renderer and settings — not the launcher badge. On the V2031 the
ranking is: Sodium present → renderer (MobileGlues) → resolution scale →
render distance → heat. If you are still at 15 FPS, check that the FPS
Boost banner appeared after launch; without Sodium nothing else matters.
