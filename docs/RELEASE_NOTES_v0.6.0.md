## Kryon Launcher v0.6.0 — Critical Performance & Controls

The complete v0.6.0 "Critical Performance & Controls" release: 22 commits — 14 feature commits across Phases 1-4 plus CI-hardening and release-prep fixes — directly resolving the user-reported issues from the v0.5.0-beta round.

### Offline Play After First Setup (Phase 1)
- **Mojang version manifests are cached**: after a successful first setup, the launcher installs and launches versions with no network (version_manifest_v2.json fall-back, with a clear error when neither network nor cache exists).
- **Fabric loader/profile metadata is cached offline**, with SHA-1 verification of every Fabric library before an install is trusted.
- First-run instances are no longer misleadingly named "Survival": the default is "Minecraft <version>", with a rename step in the first-run wizard.

### Extreme Performance — 2 GB playable, 4 GB at 60 FPS (Phase 2)
- Live-RAM heap clamping extended to Balanced-tier devices (≤ 4.5 GB RAM); Potato/LOW keep the strict caps.
- G1GC gains `DisableExplicitGC` + `UseStringDeduplication`; SerialGC tiers gain heap-shrink ratios and tenuring tuning.
- **`prioritizeChunkUpdates=0` on Balanced** — the single biggest mid-game stutter fix (chunk rebuilds no longer stall the render thread).
- `bobView`, `showCape` and `attackIndicator` become tier-gated options.txt keys.
- Balanced render scale 65 % → 75 %; `LIBGL_MIPMAP` is now tier-dependent (forced on Potato, auto on Balanced/High).

### MCPE-Parity Touch Controls (Phase 3)
- Full `ControlLayoutConfig` schema: look sensitivity, invert-Y, joystick deadzone (5-50 %), dynamic joystick, sneak/sprint HOLD vs TOGGLE modes, hotbar offset and named profiles — legacy JSON layouts upgrade transparently.
- GameActivity wiring for all of the above, including double-tap-forward sprint (vanilla double-tap-W behavior) and the floating joystick.
- `autoJump` is written to options.txt, version-gated to Minecraft ≥ 1.11.

### Professional First-Run Onboarding (Phase 4)
- 4-step wizard: Welcome (with device profile) → Name → Version → Tier (with a Recommended badge). The main UI never appears until the wizard completes or is skipped.
- Tier and theme copy professionalized: "Minimal" → "Potato", "Obsidian Violet" → "Catppuccin Mocha", consistent top-bar subtitles.

### Correct Version Ordering (production fix)
- MinecraftVersion pre-1.13 fallback months previously clumped into one month, so 1.10.2 sorted above 1.11 and wrongly opened version gates (e.g. autoJump). Replaced with the real per-minor release-month table plus a monotonicity regression test.

### Security Hardening (production fix)
- SkinRepository filename sanitization closes the mid-string `..` path-traversal gap and the whitespace-only-name fallback.

### QA
- ~145 unit tests (up from 94 on v0.5.0-beta): full `./gradlew test` and `assembleDebug` green in CI and on a CI-identical local setup (Temurin JDK 21, Android SDK platform 35, build-tools 34.0.0).

### Not included yet (follow-up phases)
Forge/NeoForge/Quilt loaders, modpack import, Microsoft OAuth, the skin editor and full i18n extraction.

---
**Install APK:** download `KryonLauncher-v0.6.0.apk` — the CI debug build (applicationId `com.kryon.launcher.debug`, debug-signed, so it installs *alongside* release-signed builds instead of upgrading them). Store-grade signed release builds follow once the release keystore is configured. The runtime and renderer engine is downloaded inside the app on first launch.
