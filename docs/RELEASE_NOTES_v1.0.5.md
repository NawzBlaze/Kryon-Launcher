# Kryon Launcher v1.0.5 — Glass HUD Back, FPS Peak & Usable HUD Editor

Field-report release: the stone-bevel controls were rejected in-game,
FPS stuck at 6–7, and the HUD editor was unusable.

## Controls restored

- In-game controls are back to the v1.0.2 frosted-glass design —
  circular joystick, hold/toggle buttons, D-pad, and the hotbar-side
  inventory button. The stone-bevel experiment is gone from gameplay
  (it remains only in the exit dialog and boot Cancel).

## FPS — DRS can climb back now

- Root cause: with `maxFps` paced to the panel refresh rate, frame
  time floors at the panel rate, so the previous "fast" DRS threshold
  sat *below* the floor and could never trigger — DRS only ever
  stepped down and stayed pinned at the lowest scale. Bands are now
  1.05x (climb back) / 1.25x (borrow resolution) of the panel frame
  time, so peak scale is restored as soon as the scene allows it.
- Thermal caps are observed during compile stalls too; only the
  frame-time EMA is held back while a shader compiles.

## Loading screen — alive, not frozen

- Breathing halo behind the logo, a light sweep across the stage
  card, staggered stage-row entrance and a pulsing active dot. All
  UI-level animations (no Canvas), so the screen stays crash-free.

## HUD editor redesigned

- The panel now stacks naturally above the controls (no z-index
  hack) and docks at the top with a capped height, so the joystick,
  action cluster and hotbar stay visible and draggable in edit mode.
- Collapsible: only the header bar shows when collapsed.
- Element picker is a tappable icon grid; the selected element gets
  its own section (36 dp nudge pad, live offset readout, Size and
  Opacity sliders); global sliders are separated from per-element
  ones; movement/camera/overlay use proper switch rows and a sprint
  segmented control.

No FPS claims are made in these notes — measure on your device with
the in-game FPS chip (see `docs/BENCHMARK_LOG.md`).
