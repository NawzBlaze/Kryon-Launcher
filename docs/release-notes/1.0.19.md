# Kryon Launcher v1.0.19 — the audit release

Everything reported so far was walked end to end, not patched around. This release closes the last loose ends v1.0.18 left behind and states the remaining limits in plain words.

## What changed in this build

- **The PC-input escape hatch always works.** The "keyboard + mouse — touch controls hidden · tap to show" chip used to live inside the touch-HUD block, so hiding the controls left no way back. It now sits above it and restores both the chip and the controls.
- **The auto-quality ladder respects the shader ceiling.** It could raise the render distance to 7–8 while the launch path clamped the world to 6 chunks; the settings screen then promised something the game never did. Both now share the same 6-chunk ceiling.
- **1.13–1.17 profiles stay clean.** `simulationDistance` and `entityDistanceScaling` only exist from 1.18 on, and the shader tuner wrote them everywhere. Both keys are now version-gated.

## Everything still fixed from v1.0.18

- **Touch HUD never disappears**: always composed, grab state only decides interactivity, dimmed + tap-through while a GUI owns the screen, 300 ms debounce so a grab wobble cannot cancel a joystick drag, and a gamepad is never mistaken for keyboard + mouse.
- **Pre-frame launch deaths are always reported** (even exit code 0), with 400 log lines, the exact last line, and a one-shot **crash-safe retry** that skips Kryon's shader tuning, removes only the pack files Kryon wrote, drops the quality ladder and caps the scale at 75% until a session renders a frame.
- **Storage preflight** (200 MB) before every launch, because a full partition kills the game before it can write anything.
- **MC 26.x** launches: the engine agent's helper classes are on the game classpath, so Fabric's Knot loader can resolve them.
- **Asset downloads** report bytes as they arrive, abort with a clear message after 45 s of no data, and retry stragglers instead of failing a 99%-complete batch.

## Limits, stated honestly

- **Minecraft 1.13 → 26.x** run on this engine. **1.7.10 / 1.8.9 / 1.12.2** are LWJGL 2 and need arm64 LWJGL 2 natives that the engine pack does not ship — the launcher refuses them with a clear sentence instead of failing inside the JVM.
- **Shaders on an Adreno 618 / Snapdragon 720G**: 25–40 FPS with a mid pack at 55% scale, 40–55 with a light one. 60 FPS *with shaders* is not available on this GPU class; without shaders, Sodium plus the mobile profile gives 45–70.
- **Other players' skins on offline servers** need a skin-provider mod (CustomSkinLoader) — an offline server never sends skin data, and no launcher can invent it. Install it from the Mods tab.
- Anything that still goes wrong now produces a report with the last 400 log lines and a plain-language cause line. Send that, not a screenshot of a black screen.
