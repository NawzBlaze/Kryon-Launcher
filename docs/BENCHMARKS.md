# Benchmarks & Measurement Recipe

> Every performance claim in this repository must point to a row measured with this recipe.
> **No numbers are stored here yet: none have been measured in this environment.**
> Add rows only from real runs, with the device and commit recorded.

## Rules

1. One variable at a time: same world, same seed, same settings, same renderer, same loader.
2. Rest the device 10 minutes between runs (thermal), or record the battery temperature.
3. Record the exact commit (`git rev-parse --short HEAD`), APK variant and device.
4. Never paste a number you did not observe. "Not measured" is a valid value.

## Environment template

| Field | Value |
| --- | --- |
| Device | _not measured_ |
| SoC / GPU | _not measured_ |
| RAM | _not measured_ |
| Android version / API | _not measured_ |
| ABI | _not measured_ |
| Commit | _not measured_ |
| APK (debug/release) | _not measured_ |
| Renderer (GL4ES / MobileGlues) | _not measured_ |
| JRE major | _not measured_ |
| Minecraft version / loader | _not measured_ |
| Resolution scale / render distance / FPS cap | _not measured_ |

## 1. Cold start (time to first frame)

1. Force-stop the app and clear it from recents; do not clear app data (that changes the run).
2. `adb logcat -c`
3. `adb logcat -s KryonBoot:V` in one terminal.
4. Launch the game from the launcher and stop when the world is visible.
5. Copy every `BOOT[+Nms] …` line. The last one before the world appears is the time-to-first-frame.

Stages to compare: `GameActivity.onCreate` → `game surface attached` → `starting KryonJvmThread` →
`JVM boot begin` → `calling VMLauncher.launchJVM` → `Minecraft rendered its first frame`.

## 2. Sustained FPS

1. Enable the FPS chip (HUD Menu → FPS Counter, or Customize HUD).
2. Load a fixed flat world at a fixed seed and stand still for 15 s.
3. Record the chip value every 5 s for 60 s while walking in a straight line.
4. Report min / average / max and the 1% low (lowest value seen).

Do not report a single peak number.

## 3. Memory & GC

Add per-instance JVM args in the launcher:
- Java 9+: `-Xlog:gc*:file=gc.log`
- Java 8: `-XX:+PrintGCDetails -XX:+PrintGCDateStamps`

After a 10-minute session, report heap high-water mark, GC pause count and longest pause from `gc.log`.

## 4. Thermal / 30-minute session

Run the FPS protocol for 30 minutes continuously. Record FPS every minute and the battery temperature.
A cliff is a drop of more than 30% from the starting average.

## 5. Mod install success

For each mod: install → launch → confirm the mod list shows it enabled → confirm the game loads.
Record success/failure and the error text. Success rate = installed / attempted.

## Report template

```
Device: <model> · <Android> · <RAM> · <ABI> · <GPU>
Commit: <sha>   Variant: <debug|release>   Renderer: <GL4ES|MobileGlues>
MC: <version>   Loader: <vanilla|fabric>   JRE: <major>
Settings: scale=<%> distance=<chunks> fpsCap=<n>

Cold start : BOOT first-frame = <N> ms   (stage breakdown: …)
FPS 60 s   : min <n> / avg <n> / max <n>   1% low <n>
Memory     : heap peak <n> MB, GC pauses <n>, longest <n> ms
Thermal    : <n> min, FPS <n> → <n>, battery <n>°C
Mods       : <installed>/<attempted>
```

## Current status

**Not measured.** No Android device is available in the development environment used so far, so the
tables above are intentionally empty. A device run is required before any performance claim can be
made or verified.

## Expected but unmeasured

- **AppCDS launch cache**: expected to cut JVM class-loading time. Unmeasured - see `H-17`/`H-18`.
- **Baseline Profile**: expected to speed up startup. Unmeasured - see `docs/BASELINE-PROFILE.md`.
- **Build time**: the 8m 17s `assembleDebug` right after adding `profileinstaller` was a one-off
  (cold artifact download + full reconfiguration after the version-catalog change), not a permanent
  regression. Measured on the same machine afterwards: **incremental 1m 51s**, **clean app module
  (after `:app:clean`) 1m 29s**. Nothing to fix, and the Baseline Profile stays.
