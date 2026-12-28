# Kryon Launcher — System Audit

> Snapshot: v0.7.16 (2026-12-20), branch `arena/3e2414e7`. Code-level audit of the
> repository as it stands. Device benchmarks are tracked separately in
> `docs/archive/BENCHMARK_LOG.md`; every claim below is verifiable from the source.

## 1. What this is

Single-APK Android launcher for Minecraft: Java Edition. Modules:

| Module | Role |
|---|---|
| `:app` | UI (Jetpack Compose), `GameActivity` + GL surface, launcher screens |
| `:core/model` | `PerformanceTier`, `DeviceProfile`, `MinecraftInstance` data model |
| `:core/performance` | `PotatoOptimizer` (tier → JVM args/heap/renderer), `PotatoMinecraftOptionsTuner`, shader/mobile-glues tuning |
| `:core/runtime` | `SurfaceScaleHelper` (internal resolution), launch arg assembly, runtime bridges |
| `.github/releases` | Release markers consumed by `release.yml` (push = release) |

Distribution: GitHub Releases (signed APK + SHA-256). In-place updates via
versionCode. CI: GitHub Actions (build + unit tests on every PR).

## 2. Shipped strengths (v0.7.x line)

- **Zero-crash track record** since the v0.7.13 launch-crash fix (option-after-
  main-class + missing unlock); CDS/DynamicAgentDumpLocked path hardened.
- **Performance tiers** with a per-device plan: renderer matrix (Mali weak →
  NG-GL4ES, PowerVR → GL4ES, else MobileGlues), fixed Xms=Xmx heap sized from
  live free RAM, resolution scaling (35–100 %, floor 480×270; FSR1 off), uncapped
  260 FPS engine ceiling (never re-capped at 60).
- **GC by heap size** (this branch): ≤1 GB / 32-bit → Serial; larger fixed
  heaps → G1 with 35 ms pause target — the root-cause fix for the reported
  1–2 s walking freezes (Serial young GCs copy the whole 1.4–2 GB eden).
- **Server path**: readiness-gated join (JVM `Done (` + TCP probe before
  RUNNING), cancellable start, Paper→VANILLA auto-fallback, profile→world
  two-step creation with world-marker preservation, plain-language copy.
- **Quality-first options tuning**: fancy graphics/smooth lighting preserved
  on Balanced, full mipmaps restored on ≥4 GB devices, sanctioned cut order
  (render distance first), no fake FPS claims anywhere.
- **Security/hygiene**: log redaction of tokens/paths, `:game` JVM isolation,
  AppCDS kept, explicit-GC disabled (frame-spike source), no credentials in
  the repo.

## 3. Known gaps (honest list)

| Gap | Status |
|---|---|
| Shader FPS on potato GPUs (P1-A prebuilt routes) | queued, needs device run |
| `Surface.setFrameRate` adoption (P1-B) | queued |
| Legacy LWJGL2 path (modern 1.8.9+/OptiFine = P1-C) | queued, biggest visual-FPS win |
| Device benchmark numbers in-repo | pending — CI cannot run Android; field runs only |
| Modrinth in-app discovery | roadmap (P2) |
| Crash triage UX (v0.7.13 report → actionable advice) | roadmap (P2) |
| Storage analyzer / world backups / safe mode | roadmap (P2) |

## 4. Out of scope by design (desktop-only ideas filtered out)

Command palette (Ctrl+K), window controls, light/dark theme toggle, drag-drop
file management, keyboard navigation, desktop cold-start budgets — the target
is a phone with touch input; these do not apply.

## 5. Guard rails for future work

1. Quality-first: cut render distance before texture/shader quality; restore
   free wins (mipmaps) whenever RAM allows.
2. Never re-cap FPS at 60; engine ceiling stays 260.
3. Full tiered C2 ships on every device (v0.7.23) — C1-only
   (`TieredStopAtLevel=1`) and the `ReservedCodeCacheSize` caps are removed;
   never re-gate JIT by RAM or bitness (the A/B never ran on device and
   Zalith/Mojo ship plain HotSpot defaults on the same silicon).
4. Keep-list is inviolable: AppCDS, memory budget, DisableExplicitGC, launch
   timeline markers, log redaction, `:game` isolation.
5. Every perf claim needs a before/after field benchmark — no estimates.
