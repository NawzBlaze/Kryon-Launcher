# Performance fix pass — 2026-12-28 (V2031-class / 2 GB targets)

Field symptom: vivo V2031 (Unisoc T606, Mali-G52 MC2, 6 GB, 60 Hz 720p panel)
sustained 30–55 FPS despite the LOW/Potato presets.

## Panel ceiling (read first)

The V2031 panel is 60 Hz. 60 FPS is the maximum *visible* frame rate on this
device; 90–120 FPS can only be measured in Uncapped mode or shown on a
90–120 Hz panel. The goal of this pass is therefore: **hold the panel rate
(60) steadily on V2031-class phones, and reach 60 on 2 GB phones at the
Potato preset** — not chase invisible frames above the panel.

## Root causes found

1. **Dynamic resolution was hard-disabled at launch** (`dynamicResolution = false`
   in `KryonViewModel.launchGameSurface`), even though the profile setting
   defaults on. The surface never borrowed pixels when terrain spiked.
2. **The GUI resolver raised the render scale back up.** A 55% LOW profile on a
   720×1600 panel was planned to ~67% just to host a panel-sized GUI — more
   pixels than the slider asked for, permanently, with DRS off.
3. **Weak devices were collapsed from PEAK to DISPLAY_SYNC** (`enableVsync: true`).
   A frame that misses its vsync waits a whole extra interval, so a phone
   rendering in ~20 ms presented at 30 FPS instead of ~50.
4. **DRS reacted too slowly**: 6 s grace + 4 skipped samples + a 1/30 EMA over
   500 ms samples ≈ 15–20 s before the first step down.
5. **Quality ladder floors were too high** (45% scale / RD4 minimum, two slow
   60 s windows before any cut), so measured-slow profiles stayed heavy.
6. **Sodium chunk workers = 4 on 8-core big.LITTLE phones** starved the render
   thread; `seedJson` also mis-seeded the thread count (`desired(threads*4)`).
7. **GC file logging on every launch** flushed to slow flash on every pause on
   512–1536 MB heaps; `KRYON_MIN_SCALE` was hardcoded to 50 (above a 40%
   POTATO ceiling); MobileGlues GLSL cache was 32 MB (mid-session eviction).

## Changes

- Starting scales: POTATO 50→40%, LOW 55→45%, BALANCED 65→60%; LOW heap
  1024→1536 MB on ≥4 GB devices (live free-RAM clamp still applies).
- Render distance: POTATO on ≤2.5 GB devices → RD3 (was RD4).
- Live DRS enabled on POTATO/LOW and ≤4.2 GB devices, with the compact
  (slider-exact) surface plan instead of the interface-raised plan.
- DRS loop: EMA alpha 1/30→1/10, grace 6 s→3 s, skipped samples 4→2.
- PEAK pacing kept on weak devices (vsync off, cap = panel rate).
- Quality ladder: floors 35% / RD3; a session under half the panel rate
  steps down immediately instead of waiting for a second strike.
- Sodium: chunk builder threads 3 (8-core) / 2 (below); `seedJson` bug fixed.
- GC logging only on BALANCED/HIGH; `KRYON_MIN_SCALE` from the plan floor;
  `LIBGL_VSYNC=0` on NG-GL4ES/MobileGlues arms; MobileGlues GLSL cache 64 MB.

## Verify on device

1. Existing V2031 profile: just launch — DRS + compact surface + vsync-off
   pacing apply immediately; the ladder persists lower scale/RD if sessions
   still measure slow. Re-applying the LOW preset picks up 45% / 1536 MB.
2. New profile on a 2 GB phone: POTATO gives 40% scale, RD3, sim 3, ~512 MB
   heap. Older MC versions (1.18.x/1.16.5) remain the realistic 60 FPS target
   there; 1.21.x will target the best stable rate the heap allows.
3. Watch the log line `Dynamic resolution: …` — steps should land within
   ~5 s of entering heavy terrain and hold, not oscillate.

## Second pass (same day, peak-FPS audit)

The first pass fixed launch-time behavior; the audit after it chased the
remaining per-frame CPU costs and the profiles those fixes could not reach:

- **Existing profiles are retuned once.** Profiles saved before the new
  tier defaults keep their stored 55% scale / RD6 / small LOW heap forever,
  because the plan only applies to new profiles and presets. A one-time
  bootstrap migration now maps stored scale/RD down to the current tier
  recommendations (and a too-small heap up to the plan), normalizes the
  legacy 60/120 caps to 260, and latches a pref flag so a later manual
  raise is never fought. Shader sessions keep the 6-chunk ceiling instead
  of the bare-metal tier distance.
- **Disabled mods no longer inflate the heap.** `planForInstance` counted
  every jar in `mods/`, including `.jar.disabled` content mods, when
  sizing the modded heap floor; `ModMemoryBudget` now ignores disabled
  jars defensively too. On a 2 GB phone that phantom heap was pure LMK
  risk.
- **Shader tuner merges Sodium config instead of overwriting it.** The
  shader path used to replace the whole `sodium-options.json` whenever it
  lacked our signature flag, silently resetting the player's quality keys.
  It now merges the mobile performance keys into the existing performance
  object (the launch path's `SodiumMobileProfile` pass remains the final
  word) and only seeds a file Sodium never initialized.
- **Threaded chunk updates are re-asserted every launch.**
  `prioritizeChunkUpdates:0` was written only when a profile was created;
  the first in-game video-screen visit could flip it back to a
  frame-blocking mode. `VideoDetailProfile` now writes it for the
  Performance/Balanced qualities (1.16.2+, version-gated; Quality keeps
  the player's choice).
- **ADPF hint target follows the real cadence.** The PerformanceHint
  session used a hard-coded 16 ms (60 Hz) target, so on 90/120 Hz panels a
  healthy 8.3 ms frame read as "half budget used" and the scheduler
  relaxed clocks. The target now follows the panel rate / explicit cap
  and is updated in place when it changes. DRS likewise defends an
  explicit lower cap instead of the unreachable panel budget.
- **Big-core pin no longer cages workers on 1–2 cores.** The affinity mask
  is inherited by every JVM thread (GC, JIT, chunk builders). The
  threshold is now >⅔ of max frequency (mid clusters count as performance
  silicon; most entry layouts end up unpinned for the scheduler/ADPF) and
  a cluster of fewer than three cores is never pinned at all.

Deliberately unchanged: PEAK pacing still caps at the panel rate. Raising
the cap above the panel on a 60 Hz phone cannot raise the *visible* rate;
it only renders frames the compositor drops, spending heat that later
reads as throttling. Uncapped mode remains the way to measure rendered
FPS above the panel, and on 90/120 Hz panels PEAK already targets the
full visible rate.
