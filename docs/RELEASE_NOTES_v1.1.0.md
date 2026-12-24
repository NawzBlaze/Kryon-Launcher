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
- **`HudPalette`** — all 159 hardcoded overlay colors (80 entries) in
  the controls, HUD chrome, keyboard and boot overlay now live in one
  palette file with unchanged values, so the in-game look can be retuned
  in one place.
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
