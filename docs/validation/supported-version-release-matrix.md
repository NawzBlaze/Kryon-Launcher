# Supported-version release validation

**Release status: BLOCKED — device validation has not been run.** Do not publish a
GitHub Release until every required row below passes and the full Android CI gates
are green.

## Scope

- Source: Mojang `version_manifest_v2.json`, official entries with `type = "release"`.
- The launcher's `MinecraftVersion.isSupported` rule accepts 1.13+ releases and the
  year-based 26.x releases.
- This is the release-only picker matrix; snapshots/pre-releases/RCs are not separate
  rows in this checklist.
- **1.20.x and 1.21.x are excluded from this test matrix only.** They remain supported
  and selectable in the application; they were not removed from the fallback picker.

## Required device matrix (34 versions)

For each version, install and launch with the same renderer, Java runtime, and mods
used for the release candidate. Record the device, ABI, renderer, Java version, and
whether the game reaches its first frame/world without a crash.

- [ ] 26.4.1
- [ ] 26.4
- [ ] 26.3
- [ ] 26.2
- [ ] 26.1.2
- [ ] 26.1.1
- [ ] 26.1
- [ ] 1.19.4
- [ ] 1.19.3
- [ ] 1.19.2
- [ ] 1.19.1
- [ ] 1.19
- [ ] 1.18.2
- [ ] 1.18.1
- [ ] 1.18
- [ ] 1.17.1
- [ ] 1.17
- [ ] 1.16.5
- [ ] 1.16.4
- [ ] 1.16.3
- [ ] 1.16.2
- [ ] 1.16.1
- [ ] 1.16
- [ ] 1.15.2
- [ ] 1.15.1
- [ ] 1.15
- [ ] 1.14.4
- [ ] 1.14.3
- [ ] 1.14.2
- [ ] 1.14.1
- [ ] 1.14
- [ ] 1.13.2
- [ ] 1.13.1
- [ ] 1.13

### Current field failure (not a passed row)

- MC 26.4.1 was launched on a vivo V2031 (Android 13/API 33, arm64-v8a,
  MobileGlues, Java 25) and exited before the first frame with
  `IllegalStateException: Failed to find or load pipeline minecraft:pipeline/gui_default`.
  The 26.4.1 row remains unchecked. The report contains `-XX:+ExitOnOutOfMemoryError`
  only as a JVM flag, not an `OutOfMemoryError` exception. The underlying native cause
  is not established without the complete MobileGlues and logcat diagnostics.

## Gates

- [x] Full Android CI unit tests pass (PR #176 Android CI, successful run
  `53314348485`).
- [x] Debug APK build passes (same CI run).
- [x] Release APK build passes as an unsigned CI check (same CI run; this is not a
  published or signed release artifact).
- [ ] All 34 device rows above pass on the release candidate.
- [ ] Any failure is fixed and the affected rows are rerun.
- [ ] GitHub Release is created only after all preceding gates are clear.

## Completed host-side checks

- Focused actual-source classifier harness: 26/26 tests passed, including the
  MC 26.4.1 `gui_default` pipeline signature and JVM-flag/OOM regressions.
- The earlier combined configuration/classifier/version/atomic-file harness passed
  33/33 tests; the full Android CI unit-test gate above covers the final sources.
- Fallback picker contains 53 unique official release IDs; the filtered matrix above
  contains 34. The actual `MinecraftVersion` parser accepted all 53 entries. The
  1.20.x/1.21.x entries remain in application support.
- `git diff --check` passed.

These host-side checks are not Android builds or device launch validation.
