# Kryon 1.0 Remaster — Scope & Decisions

Remaster request: "A to Z … highest performance … without much quality loss."

## What was remastered

| Area | Change |
|---|---|
| Performance brain | New `AdaptivePerformanceEngine`, `GpuClassifier`, `ThermalGovernor` (pure Kotlin, unit-tested) |
| Dynamic resolution | Thermal ceiling + aspect-exact resizes in `GameActivity` / `DynamicScaleController` |
| Launch diagnostics | `LaunchTimeline` (tap → preparing → JVM → first frame) |
| UI | Design system (typography, shapes, motion, gradients), shared cards, Adaptive Engine panel, onboarding GPU/score |
| Build | v1.0.0 (versionCode 100), native bridge `-O3`, CI release-build check |

## What was deliberately NOT changed

- `PotatoOptimizer` presets (heap, GC, renderer routing, scales, JVM flags)
  and `PotatoMinecraftOptionsTuner` values. They are pinned by ~30 unit
  tests and multiple field reports; the adaptive layer caps *initial*
  scales on top of them instead of rewriting them. Re-tuning a preset
  needs a device A/B, which a sandbox cannot run.
- The 260 FPS engine ceiling, `:game` isolation, Keystore token encryption,
  archive hardening, and all renderer/JRE SHA pins.

## Verification status

- 6 new unit-test files covering every new engine (GPU classification,
  thermal hysteresis, adaptive profile invariants, thermal-cap DRS,
  aspect-exact scaling, launch timeline).
- No local Gradle build: the sandbox has no JDK/Android SDK and outbound
  access is limited to GitHub/npm/PyPI, so the Gradle distribution and
  Android SDK cannot be fetched. Verification is delegated to GitHub
  Actions (`test` + `assembleDebug` + `assembleRelease`), which runs on
  this branch. If CI is red, the failure is in code, not environment.

## Next field-verification checklist (needs a device)

1. Adreno 610-class phone: initial scale 55%, DRS floor behaviour, FPS
   before/after in a chunk-heavy world.
2. Mali flagship: starts at 100%, thermal cap engages after sustained
   play without a resize storm.
3. Launch timeline: total tap→first-frame on 2 GB and 8 GB devices.
