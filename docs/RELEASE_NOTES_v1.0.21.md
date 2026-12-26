# Kryon Launcher v1.0.21 — the full pass

Every module was read end to end — install, launch, performance, mods, skins, accounts, storage, UI — instead of only the last reported bug. Seven real defects came out of it; all seven are fixed in this build, with tests where the behaviour is unit-testable.

## Defects found and fixed

- **First-run profiles were tuned blind.** The starter profile and the onboarding wizard both read the device profile out of UI state *before* it was published, so RAM and panel refresh were always `null` during the first tune: a 3 GB phone and a 12 GB phone received the same render distance and FPS pacing on their very first profile. Both now use the profile inspected in the same function.
- **The shader render-scale cap used a stale RAM reading.** The launch path measures free RAM immediately before the game starts, then ignored that measurement for the shader scale band and read the (possibly hours-old) UI state instead — or `4096` when there was none. A 3 GB phone could be treated as a 4 GB one and given the larger surface. It now uses the fresh measurement.
- **`simulationDistance` was written into 1.13–1.17 profiles.** v1.0.19 fixed this in the shader tuner but the launch-time options writer still emitted the key for every version. Both paths now ask the same `MinecraftVersion` property.
- **`syncChunkWrites` was written into 1.13 profiles.** It arrived in 1.14; older `Options` classes only drop it again on the next save. Gated.
- **A fully installed game could refuse to launch for "no storage".** `installVanilla` demanded 650 MB free on every call — even when the client, libraries and assets were already downloaded and verified. That turned a healthy install into "not enough storage" on a nearly-full phone. The preflight is now sized to the work actually left: 650 MB for a fresh install, 64 MB working set for a verified one.
- **OptiFine shader sessions had no guards at all.** Shader state was only read from `config/iris.properties`, so a profile running shaders through OptiFine got none of the shader-session protections: no 6-chunk world ceiling, no shadow caps, no pack profile pick. `optionsshaders.txt` is now read too (Iris stays authoritative when installed), and Iris-only config is never written into an OptiFine profile.
- **The mod-health card could hide a "will crash" behind a warning.** Issues are appended in detection order, not by severity, so the headline could be a note while a blocker sat in the folded-away list. Worst-first ordering is now part of the scanner and covered by a test.

## What the audit confirmed already correct

Path-traversal and symlink hardening in every archive path, constant-time checksum verification, Keystore-encrypted session tokens with cross-process key locking, atomic file replacement everywhere state is persisted, offline manifest fallback, download stall watchdogs with byte-level heartbeats, JVM-arg deduplication, launch-config redaction (no token ever written to disk), crash-report scrubbing on every start, and the touch-HUD/gamepad invariants from v1.0.18–v1.0.20.

## Limits, unchanged and honest

- **Minecraft 1.13 → 26.x** run on this engine. **1.7.10 / 1.8.9 / 1.12.2** are LWJGL 2 games; no arm64 LWJGL 2 native set is available to package, so they are refused up front with a sentence that names the cause.
- **Shaders on an Adreno 618 / Snapdragon 720G**: 25–40 FPS with a mid pack, 40–55 with a light one; 60 FPS *with shaders* is not reachable on that GPU class. Without shaders: 45–70.
- **Other players' skins on offline servers** come from a client-side mod — one tap on the Skins tab. No launcher can invent skin data a server never sends.
