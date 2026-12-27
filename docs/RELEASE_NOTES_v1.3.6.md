# Kryon Launcher v1.3.6 — uncapped FPS is now your choice

v1.3.5 made the frame cap the panel's own refresh rate, which was the fix for a real bug
(a 90 Hz phone stuck at 60, a 120 Hz phone rendering frames nobody could see). It also made
one thing impossible: seeing how fast a phone can actually go. So the lock is now a choice.

**In this release**

- **Three frame-rate modes, one tap apart, per profile** — Settings → *Memory, Display &
  Controls*:

  | Mode | `maxFps` | vsync | What it is for |
  |---|---|---|---|
  | **Peak FPS** (default) | panel rate | off | smooth cadence, lowest touch latency |
  | **Match display** | panel rate | on | coolest, tear-free, best battery |
  | **Uncapped** | 260 (engine) | off | seeing real headroom — FPS may go above the refresh rate |

- **Uncapped is honest about its cost.** The card says it: more heat, more battery. It is
  never the default, it is per profile, and switching back is the same button.
- **Everything else still holds**: nothing halves the cap after a slow session, the panel
  rate is the largest of the probe and the last session, and a profile's own lower ceiling
  (a 45 FPS battery profile) is still respected below the panel rate.

## Why "panel rate" and "uncapped" are both needed

A cap is a ceiling, not a prediction. On a 90 Hz phone, capping at 90 is the right default:
the compositor presents on vsync, so 90 is the most frames the screen can *show*, and the
extra work above it buys heat, not smoothness — except for one thing, latency, which is what
Peak's vsync-off gets you.

But a ceiling also hides data. If you want to know whether a device could hold 70 FPS on a
90 Hz panel, or whether the Thermal Governor is really what is costing you frames, you need a
session with no ceiling at all. That is exactly what **Uncapped** is: `maxFps:260`, vsync
off, and the FPS counter free to read above the refresh rate. The performance report
(`Settings → Performance Feedback`) records `framePacing` alongside the measured numbers, so
an uncapped session and a capped one are never confused when they reach the team.

## What changed underneath

- `PotatoMinecraftOptionsTuner.FramePacing` gained `UNCAPPED("uncapped")`; `maxFpsFor` returns
  the engine ceiling for it, and `applyFramePacing` keeps vsync off (uncapped with vsync on
  would be clamped back to the panel — the mode would do nothing).
- `FrameStability.capFor(panelHz, userCap, uncapped)` is now the one place the ceiling is
  decided, so the "legacy 60/120 meant *no cap*" rule and the panel clamp live in tested code
  instead of a ViewModel branch.
- `KryonViewModel.pacingFor` passes "uncapped" through untouched: it is not collapsed to
  display-sync on a weak device, because the player asked for it deliberately.
- Settings shows the effective line — *"Frame cap: Uncapped · up to 260 FPS"* or
  *"Frame cap: 120 FPS · your screen's rate · Peak FPS"*.

## Notes

- Updating from 1.3.5: nothing changes until you pick Uncapped. Existing profiles keep Peak.
- A switch applies on the next launch (the launcher rewrites `maxFps`/`enableVsync` at launch
  and keeps `options.txt.bak`).
- Unit tests for the new ceiling rule and the uncapped patch run in `core:performance`.
