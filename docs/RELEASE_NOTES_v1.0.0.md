# Kryon Launcher v1.0.0 — The Remaster

First 1.0 release. A full A→Z remaster: new adaptive performance layer,
thermal-aware dynamic resolution, aspect-exact scaling, a launch-phase
timeline, and a unified design system — built on the tuned 0.7.x presets
without changing their pinned heap/GC/renderer behaviour.

## Performance (the core of this release)

- **Adaptive Performance Engine** (`:core:performance`) — fuses the tier
  preset with measured GPU class and thermal state into one live profile:
  a starting scale, a DRS floor, a render distance and an FPS target.
  Weak GPUs (e.g. Adreno 610) now start capped at 55% instead of a
  too-optimistic plan scale; flagships start at 100% uncapped.
- **GPU Classifier** — classifies real `GL_RENDERER` strings (Adreno,
  Mali with core counts, Xclipse, Dimensity, PowerVR) into LEGACY → FLAGSHIP
  with a fill-rate score and a quality-first maximum scale. Measured GLES
  < 3.2 hard-caps the scale regardless of marketing.
- **Thermal Governor** — `PowerManager` thermal status mapped to a budget
  (scale cap, render-distance trim, FPS target, particles). Heating applies
  instantly; cooling requires 3 consecutive cooler readings and steps
  down one level at a time, so hot devices never resize-storm.
- **Thermal-aware DRS** — `DynamicScaleController` now takes a thermal
  ceiling under the user's pinned ceiling: heat borrows resolution away
  on the next tick, cooling hands it back gradually. The slider itself is
  never mutated.
- **Aspect-exact DRS resizes** — `computeScaledSizePreserveAspect`
  derives buffer height from width so dynamic-resolution steps never
  subtly stretch the world on odd display sizes.
- **Launch Timeline** — tap → preparing → JVM → first frame, stamped on a
  monotonic clock and summarized into the boot log
  (`launch: requested→preparing … (total …s)`), so slow-launch reports
  arrive with their diagnosis attached.
- **Quality-first cut order (hard rule)** — the engine cuts resolution
  scale, then render distance, then particles. Texture resolution,
  mipmaps and shader quality are never cut automatically.

## UI remaster

- Unified design system in `KryonTheme`: one type scale, one shape language
  (18/24 dp), one motion vocabulary with reduced-animation support, and
  signature gradients — replacing per-screen magic numbers.
- New shared components (`KryonCard`, `KryonHeroCard`, `KryonStatChip`) and
  an **Adaptive Engine** panel in Settings showing GPU class, device
  score, starting scale, DRS floor and the thermal budget.
- Onboarding now shows the classified GPU and device score on the welcome
  step.

## Build

- versionCode 100 / versionName 1.0.0. Native bridge compiled with `-O3`.
- CI now also verifies `assembleRelease` (unsigned) on every PR so R8 /
  resource-shrinking breaks surface before a release tag.

## What did not change (on purpose)

- `PotatoOptimizer` preset values: heap sizes, G1/SerialGC selection,
  renderer routing, resolution scales and JVM flags are all pinned by
  existing unit tests and field reports. The adaptive layer sits *on top*
  of them and only caps initial scales — it never rewrites a tuned preset.
- The 260 FPS engine ceiling, `:game` process isolation, Keystore-encrypted
  tokens and all security hardening from 0.7.x are unchanged.

## Honest limits

- No Android SDK/JDK is available in the authoring sandbox, so this
  release is verified by the GitHub Actions unit-test + debug/release
  build pipeline, not by a local APK build. Device field benchmarks
  (FPS before/after on Adreno 610 / Mali / flagship) are still pending —
  see `docs/BENCHMARK_LOG.md`. Numbers in this file are design targets,
  not measured claims.
