# Kryon Launcher v0.7.4 — Cross-Device Stability, Shader Smoothness & Quality Balanced

## Cross-Device Launch Hardening
- **Zero-Crash Launch Path**: fixed the "works on phone A, won't open on phone B" class of failures — per-version JVM heap floors, install-timeout recovery, and hard `exit(-1)` handling so a failed native stage never leaves a frozen black screen.
- **Renderer Self-Heal**: if the game dies before the first frame, the launcher automatically retries with the other OpenGL backend on the next launch (now never applied to Sodium/Iris instances, which require MobileGlues).
- **Network Retry**: flaky Wi-Fi during download/install now retries automatically instead of aborting.
- **Version Picker Union**: the version list now unions launcher defaults with every version Mojang actually serves — no more picking a version that fails to download.

## Smoother Shaders
- **Shader-Aware Render Distance**: with a shader pack active, view/simulation distance is clamped to 4 chunks automatically (restored when shaders are off) so mid-range phones hold their frame rate.
- **Chunk-Priority Fix**: chunk mesh rebuilds no longer pre-empt frames while the GPU is already busy with shaders — the #1 exploration stutter source.
- **Sodium Always Tuned**: Sodium's performance profile is now applied to existing installs too (previously first-run only), so older setups stop keeping un-tuned defaults.
- **FSR1 + Iris Shadow Caps retained**: automatic upscaling on shader launches, shadow render distance capped at 4, and low-RAM devices drop shader resolution scale — all still in place.

## Balanced Preset: Quality-First
- The **Balanced** tier now keeps fancy graphics, smooth lighting (AO), biome blend, entity shadows and 3-level mipmaps — the FPS levers are render distance (6), simulation distance (4), vsync off and chunk priority, not flat graphics quality.

## HUD & Keyboard Polish
- **Every HUD button is movable**: the hotbar was the last fixed element — it can now be dragged in the HUD editor like all other buttons.
- **In-game keyboard reliability**: typing in chat/menus no longer drops input (focus fallback to the built-in keyboard, Mini keyboard pill always reachable).

## Honest Startup Screen
- The boot overlay now shows the **real launch stage** (preparing JVM → loading mods → starting game) with an ETA derived from measured timings instead of a fake progress bar.

## Install Troubleshooting
- **"App not installed as package conflicts with an existing package"**: a copy of Kryon Launcher is still on the phone (often in Dual Apps / Second Space / a work profile, or left behind by an older debug build). Fix: **Settings → Apps → search "Kryon" → Uninstall** (also remove any dual/cloned copy), **reboot**, then install the APK again. With a PC: `adb uninstall com.kryon.launcher` removes the package for every user/profile at once, then `adb install KryonLauncher-v0.7.4.apk`.
