# Kryon Benchmark Log (P0-C)

Foundation for every performance phase that follows: one harness, honest numbers,
per-tier decisions recorded as data — never as guesses.

## How the harness works

- **Counter**: the host engine's real rendered-frame counter
  (`CallbackBridge.getCurrentFps()`), the same one the in-game FPS chip shows.
  No second, potentially divergent swap counter was added to `kryon_bridge.c`
  — the engine already provides the ground truth.
- **Run**: auto-runs once per instance, starting after Minecraft's first frame,
  sampling once per second for **60 seconds**.
- **Output**: `<instance>/benchmark/latest.json`
  (`kryon-benchmark-v1`: device block, settings block, `settingsHash`,
  `avgFps`, `minFps`, `p1LowFps`, per-second samples).
- **Re-run**: delete `benchmark/latest.json` in the instance directory and
  launch again. (A "Device Score" UI screen is staged for a follow-up; the
  JSON file is the source of truth until then.)

## Acceptance gates (from the performance handoff)

| Gate | Target | Status |
| --- | --- | --- |
| Repeatability | two runs on the same device within ±5% avg FPS | pending device runs |
| Fabric + boost vs vanilla | ≥ +25% on potato, first A/B pair | pending device runs |
| Potato vanilla | ≥ 40 avg / ≥ 25 1%-low FPS | pending device runs |
| Cold start | < 25 s to first frame | pending device runs |
| 30-min soak | never below 60% of starting FPS | pending device runs |

_Status stays `pending device runs` until real measurements land here. Never
fill a row from memory or from a claim made in chat._

## JIT A/B decision table (P0-C 7.2)

Protocol: same device, same instance, same world — variant (a) then (b),
one `latest.json` per run, both rows filled from those files.

| Tier | (a) C1-only `TieredStopAtLevel=1` (removed in code v0.7.23) | (b) full tiered C2 (Tier4 = HotSpot default 5000, `CICompilerCount` scaled 2–4, no code-cache cap) | Decision |
| --- | --- | --- | --- |
| POTATO | n/a | pending | ships (b) since v0.7.23; FPS cells pending field runs |
| LOW | n/a | pending | ships (b) since v0.7.23; FPS cells pending field runs |
| BALANCED | n/a | pending | ships (b) since v0.7.23; FPS cells pending field runs |

Hypothesis under test (handoff §7.2): C1-only trades 20–40% steady-state FPS
for startup speed. Code-side decision (v0.7.23): ship (b) on every tier without
waiting for this table — Zalith and Mojo (the field FPS reference) run plain
HotSpot defaults on the same silicon, the old `ReservedCodeCacheSize` 48–64m
caps could sweep mid-session on modded instances, and no device had ever run
the (a) half of this A/B. FPS cells stay pending; if a field run ever shows
(a) faster on a tier, reopen the decision from those rows. Keep-list stays
untouched meanwhile: dynamic AppCDS, `-XX:+DisableExplicitGC`.

## GC A/B decision table (2 GB devices)

| Tier | SerialGC (current) | G1 (`-XX:MaxGCPauseMillis=40`) | Decision |
| --- | --- | --- | --- |
| POTATO (2 GB) | pending | pending | pending |
| LOW (2 GB) | pending | pending | pending |

## Phase results archive

Append each validated phase below (date, phase, device, before → after avg FPS,
1%-low, notes). P0-B (potato scale 75% + FSR1 gate, no `LIBGL_MIPMAP`) and
P0-A (NG-GL4ES for Mali potato/low) have landed in code; their device numbers
get recorded here when the harness runs on hardware.

| Date | Phase | Device | Before avg / 1% low | After avg / 1% low | Notes |
| --- | --- | --- | --- | --- | --- |
| pending | P0-B | — | — | — | awaiting first harness run |
| pending | P0-A | — | — | — | awaiting first harness run |
