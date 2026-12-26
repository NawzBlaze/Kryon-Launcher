# Kryon Launcher v1.0.20 — the leftovers release

The items that were still open after v1.0.19, finished instead of promised: other players' skins on offline servers, cheaper shadows under a shader pack, and a plain answer for the versions that cannot run here.

## What changed in this build

- **Skin support is one tap.** The Skins tab now explains why friends on an offline-mode server look like default skins — the server never sends skin data — and installs CustomSkinLoader for the active profile through the same Modrinth pipeline as every other mod, with the version matching and tracking that implies. A Vanilla profile gets an honest sentence instead of a download that cannot work, and the result is reported truthfully (installed / already installed / no build for this MC version).
- **Shadow cost is capped under a shader pack.** Picking the pack's own low profile was already the biggest lever; the pack can still carry a 192-block shadow distance or a 4K shadow map from its defaults. The tuner now lowers those two numbers to what the device class can pay for (96 / 2048 mid-range, 64 / 1024 low-end) — and only downward: a pack already using 32-block shadows keeps them, and an option the pack does not use is never invented. Nothing else in the pack is touched, so the look is preserved.
- **1.7.10 / 1.8.9 / 1.12.2 now say what is actually wrong.** The refusal names the cause — LWJGL 2, which the arm64 engine does not ship — and the way forward (1.13 or newer, 1.21.1 for mods). The same sentence is visible before a profile is created, on both the onboarding version step and the new-profile dialog, so nobody builds a profile that was never going to start.

## Limits, unchanged and honest

- **Minecraft 1.13 → 26.x** run on this engine. Pre-1.13 is LWJGL 2; no arm64 LWJGL 2 native set is available to package, so those versions are refused up front rather than crashing inside the JVM.
- **Shaders on an Adreno 618 / Snapdragon 720G**: 25–40 FPS with a mid pack, 40–55 with a light one. 60 FPS *with shaders* is not reachable on that GPU class; without shaders, Sodium plus the mobile profile gives 45–70.
- **Other players' skins on offline servers** come from a client-side mod (now one tap on the Skins tab). Your own skin always worked — this only changes how you see everyone else.

## Everything still in place from v1.0.19 and earlier

Touch HUD always composed and always escapable from keyboard + mouse mode, pre-frame launch deaths reported with a crash-safe retry, storage preflight, MC 26.x classpath fix, asset downloads that never look frozen, shader sessions capped at 6 chunks by both the launch path and the quality ladder, and 1.13–1.17 profiles kept free of 1.18-only keys.
