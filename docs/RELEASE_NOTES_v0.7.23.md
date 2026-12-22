# Kryon Launcher v0.7.23 — PVP Mode: Smart Aim That Actually Works, Quick Menu Reborn

## PVP Mode — a real first-class combat feature

**Hold Attack + tap anywhere → the aim snaps to that exact spot and the hit lands.**
Hold Place + tap → aim snaps first, then the block places there. Same moment,
zero delay — the snap rides the same input channel the camera already uses, and
the math is Minecraft's own turn curve (`1.2·(0.6·s+0.2)³` degrees per mouse
count, verified 1.8 → 26.x), so the crosshair goes exactly where you tapped.

- **Fight-gated by design**: the smart aim only exists while the Attack/Place
  button is held. Release → nothing armed. PVP Mode off → the whole engine is
  off. Your survival mining, breaking and placing are untouched.
- **Attack & Place on the left**, slightly bigger (1.2×) — one-tap toggle in
  the PVP card, cleanly reverted when you switch it off (your custom HUD
  positions are never touched).
- **Aim sensitivity slider** in the card writes straight to the profile's
  `options.txt`, and the snap reads your real FOV/sensitivity/invert settings
  at launch — the engine and the game always agree.
- **PVP HUD** (keystrokes / CPS / FPS) toggle + curated **PVP pack** button +
  a **Fight** shortcut, all in one card — right at the top of the Play screen,
  under the hero card. PVP is a launcher feature, not a quick-menu afterthought.

## Quick Actions menu, reborn

The menu was rebuilt around one problem: buttons you can't see. Tiles are now
light-on-dark (white 10% fill + hairline borders) so they read in daylight,
under a titled header with a hairline divider, one consistent tile system with
a sky accent for active states and red for danger — no neon, no template look.
The old dark-on-dark PVP tile is gone; PVP lives on its card where it belongs.

## Performance: CPU/GPU pressure rebalance (zero quality cost)

Your observation — CPU pegged, GPU idle — is exactly this launcher's known
profile (the GL→GLES translation + JVM + tick loop are CPU-bound while the GPU
naps at 50–75% render scale). This release divides the pressure:

- **Game-thread priority**: the :game main thread (surface, input, Choreographer
  delivery) now runs at urgent-display priority from boot and again after world
  load — the scheduler stops parking frame-critical work behind background noise.
- **Scheduler hint session (Android 12+)**: the JVM's render thread is registered
  with PerformanceHintManager and fed the real frame time every second from the
  DRS sampler — the kernel holds boost clocks on exactly the cores running the
  game. Silent no-op on older Android.
- **Mali GPU timer queries**: `enableExtTimerQuery` now also arms on Mali (all
  MobileGlues config writers) — field-verify flag: revert if a Mali device
  regresses.
- **Shader cache doubled**: `maxGlslCacheSize` 256 → 512 across all config
  writers — fewer shader-recompile hitches after world load.
- **Already in place** (shipped earlier, verified): FSR1 default-on whenever
  rendering below native (the idle GPU does the upscale — free quality), DRS
  walks scale back to your pinned value when both CPU and GPU have headroom,
  full-tiered JIT + G1 on every 64-bit device, renderer A/B auto-pick and the
  20 s fail-safe.

Honesty note: these levers target the exact bottleneck you measured; actual FPS
gains are claimed only after a field run lands in `BENCHMARK_LOG.md`.

## Unchanged

Performance foundation, renderer policy, quality rules and every standing
keep-list item (Xms==Xmx, DisableExplicitGC, heap clamps, fpsCap 260,
`POJAV_RENDERER`/`LIBGL_*` contract) are untouched.

Ship notes: Android 8.0+ (minSdk 26), tests + assembleDebug green in CI.
