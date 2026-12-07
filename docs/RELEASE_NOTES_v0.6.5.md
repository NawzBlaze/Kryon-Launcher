# Kryon Launcher v0.6.5 — Production Overhaul & Pro Controls HUD

## Highlights
- **Minecraft 26.3 / LWJGL 3.4.1 `spvc` Crash Fix**: Configured `-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared` (or verified path), added `libspirv-cross-c-shared.so` / `libspvc.so` / `libshaderc_shared.so` to `ALLOWED_ENGINE_LIBS`, and enabled full LWJGL native-loader diagnostics (`-Dorg.lwjgl.util.Debug=true`).
- **Pro Compact Controls HUD**:
  - Replaced the cluttered 6-pill top-right strip with a single `Menu` pill + floating Quick Drawer and a compact top-center icon bar.
  - Redesigned the gameplay overlay into sleek, circular glass controls with haptic feedback, a compact `98dp` thumbstick with sprint-ring indicator, and an ergonomic thumb-arc action cluster.
  - Non-blocking top-center layout editor with one-tap `Compact`, `Standard`, and `Lefty` presets.
- **P0 & P1 Stability Hardening**:
  - `KR-01` / `KR-05`: Expanded `GameActivity` `configChanges`, added `launchMode="singleTask"`, process-static launch config retention, and double-tap Play re-entrancy guard.
  - `KR-02` / `KR-03`: Fail-fast on launch-config write errors, startup stale-config cleanup, and explicit `EXTRA_PREVIEW_ONLY` flag (corrupt configs preserve raw bytes in crash reports instead of silently opening the editor).
  - `KR-04`: Stopped re-saving the recovery checkpoint after handled non-zero JVM exits.
  - `KR-06` / `KR-07` / `KR-08`: Guarded `bootstrap()` against startup crash-loops, backed up corrupt `accounts.json` files instead of wiping them, and preserved encrypted tokens during transient Keystore errors.
  - `KR-09`: Shared `AtomicFileWriter` (no delete-before-rename data-loss window) across all config, account, instance, installer, and `options.txt` writers.
  - `KR-10` / `KR-12` / `KR-15` / `KR-18` / `KR-19` / `KR-31`: Offloaded launch config writes to `Dispatchers.IO`, raised storage preflight to 650 MB, re-profiled live free RAM at launch, NULL-terminated `JLI_Launch` `argv`, redacted & pruned crash reports, and capped live-RAM floor safely.
- **CI/CD & Release Hardening**:
  - `KR-53` / `KR-54`: Added workflow concurrency groups, keystore shred trap, and hard-fail when release signing secrets are missing so `.debug` APKs are never published as releases.
