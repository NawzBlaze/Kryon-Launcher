# Kryon Launcher v1.0.3 — Loading Screen, Minecraft-Vibe HUD & Shader Fix

A field-report release: the loading screen, in-game controls, shaders,
downloads and FPS stability rebuilt after on-device reports.

## Loading screen

- Aurora backdrop with rising dust and a pixel grid, brand hero with
  glow ring, and version/renderer chips.
- Stage timeline (Preparing runtime → Starting Java → Launching
  Minecraft → First frame) with spinning active rings and a progress
  bar that only fills on real stage completion — still no fake ETA.
- Live output card showing the last real log lines, so the wait shows
  actual work instead of a spinner.

## In-game controls — Minecraft vibe

- Attack / Use / Jump / Sprint / Crouch / D-pad are now Canvas-drawn
  Minecraft stone buttons: speckled fill, light top/left bevel, dark
  bottom/right bevel, sink-in press feedback. Labels carry text shadows.
- Joystick rebuilt as a physical control: stone base, recessed well
  with engraved direction arrows and a deadzone ring, beveled knob
  with a center pip, and an emerald sprint-lock ring + SPRINT badge.
- Inventory is a proper button beside the hotbar — chest icon, real
  "INVENTORY" label and an `E` key chip — instead of a cryptic "⋯".
- The exit confirmation is a beveled stone panel with Keep Playing /
  Exit Game buttons, replacing the generic dialog.

## FPS stability

- DRS thresholds now track the panel's refresh rate. On 60 Hz panels
  the old fixed thresholds could never step up, so FPS never recovered
  after a dip; the controller now climbs back when headroom is real.
- Shader compiles and world loads drop FPS to 1–3 for seconds — DRS
  now holds the scale during those stalls instead of resizing the
  surface mid-compile (the freeze that needed a display off/on).
- Surface health checks re-verify once before giving up on DRS.

## Shaders

- Root cause found: the tuner wrote ~35 guessed option values into
  every pack's settings file. Iris only accepts values a pack actually
  declares in its shader sources, so most packs failed with "Iris
  encountered an issue trying to load the shader" (only BSL tolerated
  the guesses). The new scanner discovers each pack's real options —
  exactly as Iris does — and only writes values from the pack's own
  declared allowed sets. Shadow caps stay device-tiered.

## Downloads, modpacks, skins

- Downloads now use parallel byte-range chunks with resume and zip
  integrity validation (1–5 minute single-stream downloads are gone).
- The version fallback never installs a release built for a newer
  Minecraft version, whose pack format the game rejects.
- Modpack installs stream files to disk instead of loading whole
  files into RAM.
- The skin pack always stays last in `options.txt`, so enabling a
  resource pack can no longer override your selected skin.

No FPS claims are made in these notes — measure on your device with
the in-game FPS chip (see `docs/BENCHMARK_LOG.md`).
