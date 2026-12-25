# Kryon Launcher v1.0.18 — controls that stay, launches that explain themselves

This build exists because of three field reports: touch buttons that "don't press" and vanish, a game that closed while loading with no report at all, and an install that appeared to hang on assets. All three had a concrete cause in the code.

## 1. The touch HUD never disappears again

The controls were drawn only while the engine reported the pointer as *grabbed*. That flag is also how Minecraft tells a launcher that a GUI opened — so a tap that opened the inventory, chat or a chest **unmounted the joystick and every button under the player's thumb**, and the press was lost. Some engines and versions (the new SDL3 window on MC 26.x, sessions that never grab) never report the flag at all, so the HUD never appeared.

- The HUD is now **always on screen** while controls are enabled. Grab state only decides **interactivity**, and only after the engine has proven it reports grab at all.
- While a GUI owns the screen the controls dim to 35% and **let taps pass through**, so the inventory stays usable.
- The switch is debounced by 300 ms and releases held keys — a grab wobble can no longer cancel a half-finished joystick drag and leave W stuck.
- A gamepad is no longer mistaken for "keyboard + mouse": controllers are excluded from detection, and the PC-mode chip is tappable to bring the touch controls straight back.

## 2. A launch that fails now says why — and retries safely

- Any death **before the first frame** is written to the crash report, even when the JVM returned exit code 0. That case used to close the game silently.
- The report keeps **400 log lines** instead of 100, plus the exact last line. A log that simply stops is classified honestly: *"the process was killed from outside — a native crash in the driver, or Android reclaiming memory"*, instead of blaming a mod.
- **Crash-safe retry**: after a pre-frame death, the next launch of that profile skips Kryon's own shader tuning, deletes the pack profile files *Kryon wrote* (your own edits are untouched), drops the auto-quality state and caps the render scale at 75%. The banner says so, and the restriction lifts as soon as one session renders a frame.
- **Storage preflight**: a full data partition kills the game before it can write anything. Every launch now needs 200 MB free and refuses with a plain sentence instead of dying inside the JVM.
- **MC 26.x**: the engine's `MioLibPatcher` javaagent helper class is now on the game classpath as well as `-javaagent:`, so Fabric's Knot loader can resolve it (the `NoClassDefFoundError: OshiLibcFunctionsStub` launch failure).

## 3. Asset downloads can't hang silently

- Progress is measured in **bytes as they arrive**, not in finished files, so the installer shows movement (and MB) even while a big file or a slow socket works.
- Re-verifying thousands of already-downloaded files also ticks the heartbeat, so it can't look dead.
- **No data for 45 s** cancels the stage with a sentence that says how many files were done and that pressing Install again keeps finished files.
- One bad file no longer throws away a 99%-complete batch: stragglers get one retry pass, then the installer reports exactly how many failed.

## Versions

Minecraft **1.13 through 26.x** use LWJGL 3 and run on this engine. **1.7.10 / 1.8.9 / 1.12.2** need LWJGL 2 natives built for arm64, which this engine pack does not contain — that is a separate packaging job, and the launcher still says so plainly instead of pretending.

## Honest ceiling, unchanged

Shaders on an Adreno 618 / Snapdragon 720G: 25–40 FPS with a mid pack at 55% render scale, 40–55 with a light one. 60 FPS with shaders is not available on this GPU class; without shaders Sodium plus the mobile profile gives 45–70.
