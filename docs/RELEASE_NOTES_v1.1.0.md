# Kryon Launcher v1.1.0 — Complete-Data Remaster

The follow-up to 1.0.0, built on a full audit of every surface with
current Mojang data (latest release: Java 26.4.1, Deep Freeze, Dec 2026).
This release fixes a real incompatibility bug, brings the version data
fully current, and centralizes the in-game look.

## Correctness fixes

- **Skin packs now load on modern versions.** The skin-pack writer
  declared `pack_format` 64 for every 26.x release (26.1 needs 84.0,
  26.2 88.0, 26.3 97.1, 26.4 104) and 46 for 1.21.5–1.21.11, so every
  skin pack on a current version showed as incompatible. A new
  wiki-verified `ResourcePackFormats` table (1.13 → 26.4.1, unit-tested)
  now generates correct `pack.mcmeta` files, including `min_format` /
  `max_format` for 1.21.9+ and `supported_formats` for 1.20.2–1.21.8.
- **Version picker is current.** The offline/curated fallback list now
  includes 26.4.1, 26.4, 26.2 and 1.21.11 (it topped out at 26.3).
- **Aspect-exact surface sizing everywhere.** Initial layout and
  surface creation used the stretching variant of the scaler; DRS steps
  used the aspect-preserving one, so the first DRS step visibly snapped
  the image on tall phones. All surface sizing now preserves aspect.
- **One version source.** All nine stale `User-Agent` literals
  (0.6.8–0.7.11) now use `KryonVersion.USER_AGENT` (1.1.0).

## UI remaster

- **Animated tab transitions** — directional slide + fade between
  Play / Discover / Skins / Settings, respecting reduced animations.
- **`HudPalette`** — all hardcoded overlay colors in the controls, HUD
  chrome, keyboard and boot overlay now live in one palette file with
  unchanged values, so the in-game look can be retuned in one place. The
  23 entries nothing referenced any more were deleted in this release.
- Error-banner heuristic deduplicated.

## Performance (unchanged, verified)

The adaptive engine, thermal governor and DRS from 1.0.0 are unchanged:
GPU-class starting caps, thermal ceilings on the DRS loop, 30-second
world-load grace, and the one-time surface-health revert. No FPS claims
are made here — field verification on device is still the gate
(see `docs/BENCHMARK_LOG.md`).

## Version data used

- Latest Java release: **26.4.1** (Deep Freeze, Dec 17 2026); 26.1+
  requires **Java 25** (1.20.5–1.21.11 → Java 21, 1.18–1.20.4 → Java 17).
- Runtime packs: Zalith 2.9.2, SHA-256-pinned, immutable commit.
- 26.4 made Vulkan the default on desktop; the mobile tuner keeps the
  OpenGL backend override for 26.1+ so the chosen renderer is used.

## In-game HUD editor, rebuilt

The old editor was a status strip on top plus a sheet underneath: on a
landscape phone that is ~60 % of the height gone, and the sheet covered
the bottom third — where every control actually lives.

- **A rail and one inspector.** Six icon buttons (Done, Undo, Redo,
  Element, Feel, Presets) live in a vertical rail; the inspector opens
  beside it and shows one job at a time. Tapping the active pane collapses
  the inspector, leaving the whole HUD visible for placing controls.
- **Docked opposite what you are editing.** Edit the attack cluster and
  the panel goes left; edit the move pad and it goes right. The control
  you are adjusting is never behind the panel. It re-docks only when a
  pane opens, so it cannot jump under your thumb mid-edit.
- **Undo and redo.** Every edit — a drag, a slider, a preset — is
  reversible, 40 steps deep. A whole drag collapses into one undo step
  instead of forty, and a spent Undo dims instead of doing nothing.
- **Reset that resets the right thing.** "Reset this control" drops its
  override; "Reset all controls" moves controls back but keeps look
  sensitivity, deadzone, sneak/sprint mode and keyboard scale. The old
  reset silently replaced the entire config, wiping settings nobody asked
  to lose.
- **Distance that means something.** Snapping was 8 *pixels* (≈2.7 dp on
  a 3× phone — a grid you cannot feel) and nudging was 6 px in one place
  and 8 px in another. Both are dp now, and the position readout is in dp.
- **Drag anywhere.** With a control selected, dragging empty space moves
  it, so you no longer have to hit a small button precisely.

## About, licences and housekeeping

- **About & licences** (Settings → Developer & Credits): version, build,
  package, architectures, supported Minecraft versions, Java targets,
  engine version, credits, and all 23 third-party components with their
  licences and source links — the GPL-3.0 notice this app owes its users.
- **Text no longer clips at large font scales.** The primary action button
  pinned a fixed 52 dp height around its label; it now uses a floor, so it
  grows with the system font.
- **Dead code removed** — retired boot-stage/tip tables, an unused HUD
  slot helper duplicated by the layout model, ~90 unused imports, 23
  unused palette entries, the unused CPS state, two unused strings, and
  the unused spacing/motion tokens.
- **Conflicting JVM flag fixed.** The potato profile appended
  `-XX:SurvivorRatio=8` after the G1 profile had already set
  `SurvivorRatio=32`; the JVM silently took the last value and cancelled
  the young-gen tuning. Only the SerialGC path states it now.
- **Lint gate.** `lint {}` is configured for the app module and CI runs
  `:app:lintDebug`, publishing the report on every build.
