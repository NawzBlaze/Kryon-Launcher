# Kryon Launcher — Remaster Record (v1.1.0, pre-release)

v1.0.0 shipped as an incremental patch series and was rejected as a
production rebuild. This branch (`arena/ac104b37-kryon-launcher`,
PR #79) rebuilds the areas that matter on a low-end phone, researched
against Zalith 2, Pojav, Mojo and FCL field behaviour. **No release
yet**: the user device-tests the CI debug APK first; the
`.github/releases/v1.1.0.json` marker is deliberately absent.

## Performance (P1) — research first, then code

Field consensus (Zalith 2 / Reddit / GitHub issues): FPS on mobile is
won by **renderer choice + lower render scale + client-tuned JVM
flags**, not by PC optimizer mods (Sodium/Embeddium hurt mobile GPUs).

- **SoC tuning database** (`SocTuningDatabase`): curated per-SoC
  renderer/scale priors (Adreno 830/660/642L, Tensor, Mali G83/G52,
  Xclipse) used as a last-resort renderer pick and a second DRS
  ceiling. Hard rules (32-bit, API < 29, GLES < 3.1, PowerVR) still win.
- **Client-tuned G1 flags** in every G1 profile:
  `SurvivorRatio=32`, `G1MixedGCCountTarget=3`,
  `G1MixedGCLiveThresholdPercent=90`, `G1HeapWastePercent=20`
  (client benchmarks, not Aikar's server set).
- **SFPEW** opt-in per instance (`useSfpew`): routes MobileGlues
  through `libSimpleFPEWrapper.so` for Minecraft <= 1.16.5, matching
  Zalith 2.9's warning behaviour; off by default.
- **System Game Mode**: `game_mode_config` manifest opt-in; the app
  reads `GameManager.getGameMode()` (apps cannot set it) and caps the
  DRS ceiling/start at 50% in BATTERY mode.
- **JNA pins** for year releases: 26.3 -> 5.17.0, 26.4 -> 5.19.1,
  as the fallback when a cached launch has no version-JSON JNA.

## HUD / controls (P2)

- Frosted-glass control buttons (`hudGlass`): drop shadow, radial
  top-left sheen, light rim; sky/emerald hot gradients for held or
  locked controls. Applied to hold, toggle, crouch, D-pad, joystick
  base/knob, SPRINT pill and inventory button. Purely visual — masks,
  rim-lock (88% / 380 ms), tap/hold thresholds and gesture code are
  untouched.
- Launcher UI: signature gradient `KryonPrimaryButton` for Play;
  `KryonCard` radius/elevation polish.

## Data & correctness (Wave A)

- Wiki-verified resource-pack format table (`ResourcePackFormats`,
  incl. `min_format`/`max_format` for 1.21.9+).
- Version data current to **26.4.1** (Dec 2026); 26.1+ needs Java 25.
- Single version source of truth (`KryonVersion`, version 1.1.0);
  all stale User-Agents centralized.
- Preserve-aspect surface sizing everywhere in `GameActivity`;
  snapshot-era gating for modern video options.

## Verification

- CI (`Android CI` on PR #79): unit tests + debug + unsigned release
  build. Green on the current head.
- **Pending**: on-device FPS/thermal verification of the SoC caps,
  SFPEW and Game Mode paths. No FPS claims are made until then.
