# Kryon Launcher v0.7.23 — Peak Performance: Full C2 JIT, Every Core, Leaner Flags

The ask (field report): *"Kryon ki in-game performance kaafi weak hai — wahi
ZL2 aur Mojo mein kaafi high [on the same hardware]. Boost it 2-4x, as much as
you can, peak performance, without much quality compromises."*

This release is a line-by-line performance diff of Kryon against both
reference launchers (ZalithLauncher2 at 2.9.2/2.9.3 and Mojo) — same silicon,
same Minecraft, different launcher — followed by the changes that diff
exposed. Every claim below is verifiable from source; FPS numbers stay
pending until device runs fill `docs/BENCHMARK_LOG.md`.

## What the diff found

**The reference launchers run plain HotSpot defaults.** ZL2 and Mojo ship no
GC flags, no JIT-throttling flags, full tiered C2, and all cores — with
*lighter* default options than Kryon (RD 4, fancy off, mipmap 0). Kryon
already beats them on options (RD 4 on Balanced with the quality floor
preserved, 55–75 % render scale + FSR1), so the gap was JVM-side:

1. **C1-only JIT on 32-bit and ≤1.7 GB devices** (`TieredStopAtLevel=1`) —
   the handoff's own estimate: −20–40 % steady-state FPS vs C2, and the A/B
   that was supposed to decide it never ran (no rows in the benchmark log).
2. **`Tier4InvocationThreshold=10000`** — 2× HotSpot's default 5000, so
   frame-loop methods needed twice as many invocations before C2 promotion
   (at 60 FPS: ~167 s vs ~83 s) — the documented "17 FPS at start, settles
   after minutes" curve.
3. **`ReservedCodeCacheSize` capped at 48–64 MB** — 5× below HotSpot's
   240 MB ergonomic default; on modded instances a full cache sweeps and
   recompiles mid-session (the "settles then dips" pattern the cap was
   meant to avoid).
4. **`ActiveProcessorCount` capped at 6** — 8-core SoCs lost JIT, common-pool
   and ergonomic parallelism that ZL2/Mojo get for free.
5. **G1-tiny pinned to 2+1 GC threads** — a 6–8 core LOW device with a
   ≤1 GB heap queued allocation bursts behind two threads (lean/balanced
   already scaled 2–4; tiny didn't).
6. **LWJGL `Debug`/`DebugLoader` shipped on 26.x** — the v0.6.5 spvc-crash
   diagnostics (fixed long ago); Debug instruments every binding call for
   zero production value. ZL2 ships neither flag.

## What changed (code-verifiable)

- **Full tiered C2 on every device** — `TieredStopAtLevel=1`,
  `CICompilerCount=1` and every `ReservedCodeCacheSize` override removed;
  Tier4 at HotSpot's default 5000 on all tiers (POTATO / LOW / BALANCED /
  HIGH).
- **`CICompilerCount` scales with cores (2–4)** — 4-core keeps the shipped 2;
  8-core gets 4 (was 2/3) — what ZL2/Mojo get from HotSpot ergonomics.
- **All cores passed to the JVM** — the 6-cap is gone.
- **G1-tiny GC threads scale like lean** — `ParallelGCThreads` 2–4 /
  `ConcGCThreads` 1–2 by core count.
- **G1-tiny gets the young-gen floor + parallel ref processing** — the
  `UnlockExperimentalVMOptions` + `G1NewSizePercent=10` and
  `ParallelRefProcEnabled` pair that lean/balanced already shipped was
  missing on exactly the 512–1024 MB potato/low heaps where the "start
  janky, settles later" young-GC storm bites worst.
- **Big-cluster affinity for the game's main thread** — right before
  `VMLauncher.launchJVM`, the `KryonJvmThread` (which blocks inside
  `JLI_Launch` and becomes Minecraft's render/tick thread) is pinned to the
  SoC's big cluster, so the frame loop can never sit on a little core and
  every thread the game spawns inherits the mask. Kill-switch:
  `KRYON_BIGCORE=0`. Uniform SoCs and unreadable cpufreq sysfs are silent
  no-ops. (Zalith's `bigcoreaffinity.c` is dead code; Mojo ships the same
  trick only as an opt-in pref.)
- **Game thread priority raised to `THREAD_PRIORITY_DISPLAY`** on that same
  thread — standard Android render-thread practice so the frame loop wins
  CPU against background apps; best-effort (the kernel may clamp).
- **No LWJGL Debug flags** on the 3.4.1 (26.x) path.

## What deliberately did NOT change (quality-first)

- The quality floor: Balanced keeps fancy graphics + smooth lighting/AO,
  mipmaps stay on ≥4 GB, render distance is still the first cut.
- Render scale (55–75 % + FSR1 sharp upscale), DRS floor 50, engine ceiling
  260 FPS (never re-capped at 60), and the keep-list (AppCDS, memory budget,
  `DisableExplicitGC`, redaction, `:game` isolation).
- GC pause targets, G1 reserve, metaspace caps — latency-tuned from field
  reports; no blind edits (guard rail: every perf claim needs data).
- Engine stays pinned at Zalith 2.9.2 — 2.9.3's SDL/GLFW context fixes are a
  candidate follow-up that needs device validation before the pin moves.

## Verified in this change

- The shipped `buildJvmArgs` was extracted and executed twice — 41 + 38
  scenario checks (POTATO/LOW/BALANCED/HIGH × 32/64-bit × 2/4/8 cores):
  no `TieredStopAtLevel=1`, Tier4 = 5000, no code-cache caps, GC/compiler
  threads scaled, tiny/lean/balanced all carry the young-gen floor with
  `UnlockExperimentalVMOptions` strictly before `G1NewSizePercent`.
- The big-cluster pin was compiled `-Wall -Wextra` clean and executed: both
  the kill-switch and the no-cpufreq no-op paths behave as designed.
- GL4ES/NG-GL4ES/MobileGlues/Zink env contracts were re-diffed against
  Zalith + Mojo line by line (`LIBGL_NOERROR`, `NORMALIZE`,
  `MESA_GLSL_CACHE_DIR`, MG `config.json`) — already at or above reference;
  nothing to change there.
- Unit tests updated to lock the new contract; CI runs them on every PR.
- Field numbers: pending — run the 60-second benchmark harness and fill
  `docs/BENCHMARK_LOG.md`; no FPS figure in this release is estimated.

## Also investigated, not shipped

- **ZL2 2.9.3 engine**: its two SDL/GLFW context fixes matter for 26.x;
  queued as a follow-up with SHA-pin updates + an on-device smoke test.
- **Android ADPF** (`PerformanceHintManager` frame-duration hints): a real
  lever on supported SoCs but it needs per-frame work reporting the engine
  doesn't expose yet — queued as a follow-up, not shipped blind.
- **Tier-option inversions** (Potato `particles:1` is heavier than Low's
  `:2`; Low `entityDistanceScaling:0.75` is farther than Balanced's `:0.6`):
  documented as available dials — both flips are visible cuts, so they wait
  for field data instead of shipping under the quality-first rule.
