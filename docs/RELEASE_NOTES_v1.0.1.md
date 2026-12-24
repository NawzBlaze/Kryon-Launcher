# Kryon Launcher v1.0.1 — Performance, Full-Screen & HUD Remaster

The follow-up to 1.0.0, researched against Zalith 2, Pojav, Mojo and
FCL field behaviour on low-end Android phones. Focus: constant FPS
from the first seconds of play, a game that fills the screen edge to
edge, and controls that look and feel like real buttons.

## Performance — FPS from the start, no waiting

- **DRS starts at your pinned scale.** Sessions used to resume a low
  scale saved from the previous session and climb at most 5% per
  10 seconds, so good FPS took a minute. Every launch now starts at
  the pinned ceiling and dynamic resolution only pulls down when real
  gameplay load demands it.
- **DRS reacts in seconds, not a minute.** World-load grace 30 s →
  5 s, warmup samples 20 → 4, step cooldown 10 s → 4 s.
- **No cascade down-steps.** Frame-time samples are suppressed for
  2 s after a resize, so the resize's own hitch no longer drags the
  EMA down and triggers a spiral of drops. Thermal caps still act
  immediately.
- **Per-SoC tuning database.** Curated renderer/scale priors for
  Adreno, Tensor, Mali and Xclipse devices (last-resort renderer
  pick + a second DRS ceiling); hard rules for 32-bit/GLES<3.1 still
  win.
- **Client-tuned G1 flags** in every G1 profile
  (`SurvivorRatio=32`, mixed-GC target 3, live threshold 90) — client
  benchmarks, not server flag sets.
- **SFPEW opt-in** for Minecraft ≤ 1.16.5 on MobileGlues, and system
  Game Mode support: BATTERY mode caps the DRS ceiling at 50%.
- **JNA version pins** for the year releases (26.3 → 5.17.0,
  26.4 → 5.19.1) so cached relaunches never load the wrong native.

## Full screen, no side borders

All dynamic-resolution sizing now derives from the surface view's own
measured width/height with a single uniform scale factor, so the
render buffer's aspect always matches the screen exactly — the game
fills edge to edge at every scale.

## Controls & HUD

- **Frosted-glass control buttons**: drop shadow, radial sheen and a
  light rim on hold, toggle, crouch, D-pad, joystick and inventory
  buttons; sky/emerald gradients while held or locked. Gesture math,
  rim sprint-lock and tap/hold timing are unchanged.
- **Inventory button** a touch larger (48 dp floor) for a clearer
  thumb target.
- Signature gradient **Play** button; animated tab transitions.

## Correctness & current data

- **Skin packs load on modern versions.** A wiki-verified
  `ResourcePackFormats` table (1.13 → 26.4.1) now generates correct
  `pack.mcmeta` files, including `min_format`/`max_format` for
  1.21.9+ (the old writer declared the wrong format for every 26.x).
- Version picker current to **26.4.1** (26.1+ needs Java 25).
- One version source of truth; all stale User-Agents centralized.

No FPS claims are made in these notes — measure on your device with
the in-game FPS chip (see `docs/BENCHMARK_LOG.md`).
