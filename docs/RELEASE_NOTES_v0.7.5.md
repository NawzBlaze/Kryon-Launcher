# Kryon Launcher v0.7.5 — Seamless In-Place Updates & Production Hardening

## Update without losing anything
- **Direct in-place update**: install this APK over any existing Kryon Launcher — **no uninstall required**. This release is built by the same CI pipeline and signed with the same release key as previous GitHub releases, and `versionCode` moves 22 → 23 (strictly higher), so Android accepts it as a normal update.
- **Everything is preserved**: your instances, worlds, settings, skins and HUD layout carry over untouched.

## Install hardening
- **Debug and release builds now use separate package IDs** — debug/test builds install as `com.kryon.launcher.debug` and can never conflict with your installed release again. This permanently removes the *"App not installed as package conflicts with an existing package"* class of failures caused by mixing test and release APKs.
- **Install Troubleshooting added to the release notes**: exact recovery steps if Android ever reports a package conflict (Settings → Apps cleanup, Dual Apps / Second Space / work-profile checks, reboot, and a one-line `adb` fallback that removes the package for every profile at once).

## If you are updating from v0.7.3 or older
- **Cross-device launch hardening** — per-version JVM heap floors, install-timeout recovery, renderer self-heal, network retry, and hard `exit(-1)` handling (no more frozen black screens).
- **Smoother shaders** — shader-aware render distance clamp, automatic FSR1 upscaling, chunk-rebuild stutter fix, and the Sodium performance profile applied to existing installs.
- **Quality-first Balanced preset** — fancy graphics, smooth lighting (AO), biome blend, entity shadows and 3-level mipmaps stay ON; the FPS levers are render distance and chunk priority, not visual quality.
- **HUD & keyboard** — every HUD button is draggable (hotbar included); in-game typing is reliable with focus fallback to the built-in keyboard.
- **Honest boot screen** — real launch stages (preparing JVM → loading mods → starting game) with an ETA from measured timings.

## Verify your download
- `KryonLauncher-v0.7.5.apk` — signed release build (~2.2 MB)
- `KryonLauncher-v0.7.5.apk.sha256` — checksum for integrity verification
