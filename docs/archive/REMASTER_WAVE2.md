# Kryon 1.0 Remaster — Wave 2 (whole-project pass)

Follows `docs/archive/REMASTER_v1.0.0.md`. Wave 1 built the adaptive performance
layer; wave 2 remasters the rest of the codebase behind it.

## core:model
- `RetryPolicy` — exponential backoff with an 8 s cap and bounded jitter
  (concurrent retries no longer fire in lockstep against a 429-ing CDN).
  `NetworkRetry.retrying` now delegates to it.
- `ChecksumVerifier` — one implementation of SHA-1/SHA-256 verification:
  well-formedness validation (fails closed), constant-time comparison,
  streamed hashing. Mojang and Modrinth downloads now use it.
- `InstanceSettings.sanitized()` — clamps scale/heap/render-distance/GUI
  scale on every save, so a hand-edited `kryon.json` cannot persist
  engine-unsafe values.

## core:runtime
- `JvmArgMerger.dedupe` — keyed JVM options (`-D`, `-XX:`, `-javaagent`,
  `-Xlog`) collapse to their last occurrence, matching JVM semantics
  while making the effective launch configuration visible in the log.
  Applied to every built launch spec.
- `BenchmarkAnalyzer` — p5/p95 percentiles, stutter-second counting and a
  verdict + quality-first recommendation, now written into
  `benchmark/latest.json`.

## core:instances
- `WorldBackupManager` — timestamped, capped (10) zip backups of `saves/`,
  staged + swapped restores with path-traversal rejection.
  Wired: ViewModel `backupActiveWorld`/`restoreWorldBackup`/`deleteWorldBackup`
  + Settings → Worlds UI.
- `InstanceManager.storageUsage` / `allStorageUsage`.

## core:auth / core:modplatform
- `TokenExpiry` — refresh-skew policy extracted from the inline check in
  `AccountRepository.validateSession`.
- `ModVersionSelector` — client-side compatibility re-check before any
  install, wired into `ModrinthClient.getCompatibleVersions`.

## app / build
- Play hero shows the adaptive decision (GPU class, start scale, DRS floor).
- ProGuard: whole `core.**` tree kept unobfuscated so R8 cannot rename
  `@Serializable`/native entry points in release builds.

## Verification
6 new unit-test files (model, runtime, instances, auth, modplatform).
CI channel: the GitHub Actions log download is blocked from the sandbox,
so failures are diagnosed via check-run annotations instead. Device FPS
benchmarks still require field runs — see `docs/archive/BENCHMARK_LOG.md`.
