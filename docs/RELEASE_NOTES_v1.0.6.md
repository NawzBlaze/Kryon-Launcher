# Kryon Launcher v1.0.6 — Peak-Frame Remaster + T606 Deep Floor

The FPS remaster from field reports (10–20 FPS on entry-level phones).

## Faster, adaptive dynamic resolution

- DRS now reacts in ~3 seconds instead of ~18: heavy scenes
  double-step, catastrophic scenes (e.g. 15 FPS on a 60 Hz panel) drop
  straight to the floor in one step. The loop ticks every 500 ms with a
  1.5 s startup grace.
- The FPS chip shows the live render scale (`27 FPS · 55%`) so a dip
  explains itself.

## Entry-level SoC prior — Vivo V2031 class

- Unisoc T606 / Mali-G52 MC2 devices now get a curated SoC prior:
  MobileGlues (cheaper GL translation than the NG-GL4ES wrapper on this
  silicon) and a deep 35% DRS floor, so dynamic resolution has room
  below the classic 50% when terrain blows the frame budget. Mali-G52
  MC2/MC4 gets a 40% floor; MC1/G71/G72 gets 35%.
- The pinned resolution ceiling is untouched — the floor only binds
  under proven load.

## Potato / Low render trims

- Clouds off, minimal particles, and tighter entity distance
  (0.4 / 0.6) on the low tiers — the FPS-first trims from launcher
  research, replacing marginal quality that cost frames.
- JVM: UTF-8 stream encodings pinned (Zalith parity).

## Boot screen & HUD editor

- Boot spinner is a rotating icon, not a per-frame Canvas redraw; the
  active stage shows honest elapsed seconds.
- HUD editor: real slider colours (no more Material3 purple/white
  track), panel capped at 55% of screen height, grip handle.

## On 70–120 FPS

A 60 Hz panel can only display 60 FPS, and entry-level phones are
CPU-bound on chunk meshing — no launcher flag beats that. Kryon's
levers are DRS, the right renderer, and the FPS Boost pack (Sodium +
Lithium + FerriteCore + EntityCulling + ImmediatelyFast, auto-installed
with pinned dependencies on Fabric launches). Expect stable 45–60 FPS
in open terrain and 30–45 FPS in dense terrain on T606-class devices,
instead of 10–20. No FPS claims are made beyond that.
