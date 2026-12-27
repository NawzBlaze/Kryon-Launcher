# Kryon Launcher v1.2.0 — steady frame rate, and shaders retuned for what they cost

Built from the field report *"FPS is never stable — sometimes 60, sometimes 30,
sometimes 1 — and I want 120+ on a Galaxy A14."* The full research write-up, with
sources and the hardware limits, is in `docs/SHADER_OPTIMIZATION.md`. This page is
what changed and what to expect.

## The frame rate is now chosen, not hoped for

The launcher used to pace `maxFps` to `max(120, 2 × panel)` on every device — 180
on a 90 Hz A14, 120 on a 60 Hz phone. On hardware that sustains 40 FPS that is
just *unlimited*: the GPU runs flat out, heats, and the frame rate wanders. Four
changes:

1. **Measure, then pace.** The game writes `session_perf.txt` in the profile
   folder every 30 s (`sustained=<fps>;drsFloor=<0|1>;panel=<hz>`), and the next
   launch paces to a cadence the device demonstrably holds. Sessions that end
   abruptly still leave a usable measurement.
2. **Cadences land on vsync.** Only the panel rate and its integer divisors are
   offered (90 → 90/45/30, 60 → 60/30, 120 → 120/60/40/30). 45 on a 60 Hz panel is
   never written, because it alternates 16.7 ms and 33.3 ms frames forever.
3. **The surface votes its real cadence.** `Surface.setFrameRate()` now receives
   the paced cap with `FIXED_SOURCE` instead of the panel's fastest rate. Without
   that vote SurfaceFlinger mis-detects the layer, buffers frames ahead of vsync,
   and judders at *any* FPS.
4. **A device one drop short of its panel keeps the panel.** 80 FPS on a 90 Hz
   panel is 89 % — halving that to 45 would throw away frames the phone
   demonstrably shows. Below 85 %, and only when resolution has no range left,
   does the cadence step down.

"PEAK" pacing (render ahead for lower touch latency) now collapses to display-sync
on hardware that cannot hold the panel, and stays available where it is real.

## Dynamic resolution stops breathing

The flap guard pins the scale for the rest of the session after two down→up round
trips. A device that lives exactly on the boundary between two steps used to
oscillate forever — a picture that visibly changed size every few seconds. Pinning
is the honest answer: pick the lower scale and keep it. (DRS itself remains off by
default since 1.0.11 for the GUI-scale reason; the guard protects users who turn
it on.)

## Shaders: keep the look, cut the cost

Every source ranks the same effects, and the old profile cut the wrong ones:

| | Before | Now |
|---|---|---|
| Shadow map | 128–384 px | **1024 px** (2048 mid-range) |
| Shadow distance | 8–24 blocks | **48–64 blocks** (96 mid-range) |
| Where the frames come from | — | volumetrics, SSR, PCSS filtering, TAA |

Shadows at 1024 px / 64 blocks are sharper per block than 2048 / 128, cover
everything you see while walking (the old 8–16 blocks made them vanish a few
blocks away, which is what "shaders look broken" was), and cost a quarter of the
shadow-pass geometry. The frame money now comes from the effects that actually
benchmark as expensive: volumetric light and clouds, screen-space reflections
beyond water, soft-filtered shadows, TAA, DOF and motion blur — all off or at the
pack's own cheapest declared value. Colour grading, water, ambient occlusion and
tonemapping stay.

## What to expect, honestly

- **120 FPS on a 90 Hz panel is not a frame rate you can see.** The A14 panel
  refreshes 90 times a second; on the V2031's 60 Hz panel the ceiling is 60.
- **Shaders on an Adreno 610 / Mali-G52 cannot hit 60.** The tuned profile targets
  a *steady 20–30* there. A steady 25 reads far better than the 30–60–12
  oscillation this release removes.
- **Mid-range (OPPO K13 class)**: 90–120 vanilla in open terrain, 45–60 with the
  tuned shader profile.
- Every number above is an estimate from hardware specs and published benchmarks,
  not a measurement of your device — this release was built and tested without an
  Android GPU.

## How to check it on your phone

1. Play 10 minutes in a normal world.
2. Read `session_perf.txt` in the profile folder (Settings → profile folder).
3. The next launch paces to that sustained figure. If the number looks wrong for
   your hardware, that file plus the in-game FPS chip is exactly the evidence
   needed to tune the policy for your phone.

## Also in this release

- Version single-sourced to `1.2.0` / `130`.
- 173 unit tests green across the performance and runtime modules, including the
  new cadence maths, the flap guard, and the retuned shader profile.
