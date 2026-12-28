# Kryon Launcher v1.0.24 — the two field reports, answered

Both reports in this round were checked against the current code. One was already
fixed after those builds; the other was a real, still-open hole in the launch path.

## Report A (v1.0.18) — `Minecraft JVM Exit (1)`, 26.4.1, `-Xmx495M`

What the report actually says:

| Fact | Value |
|---|---|
| Device | 2,836 MB total RAM, 835 MB free |
| ABI | `armeabi-v7a` — a **32-bit** process |
| Heap passed to the JVM | `-Xms495M -Xmx495M` |
| Version | Minecraft 26.4.1 (needs ≈1,400 MB to reach its title screen) |
| Renderer | gl4es |
| Last log line | `[warning][cds] -XX:ArchiveClassesAtExit is unsupported…` |

Everything checked out — page alignment, `libjli` mode 0711, linker search path,
JRE root — and then the JVM exited with code 1 immediately after `JLI_Launch`,
before a single line of Minecraft output. That is not a crashing game; that is a
JVM that was handed 495 MB to run a game that needs ~1.4 GB. On a 32-bit process
there is no way up: this phone cannot address more than **700 MB** of heap, so
26.4.1 on that hardware is impossible, not merely slow.

Kryon knew all of this at planning time and launched anyway, so the player got an
opaque native exit instead of the sentence that explains it.

**Fixed in this build:**

- **Pre-launch memory verdict** (`LaunchViability` in `core/runtime`): version
  requirement vs. the heap the launcher is about to pass vs. the 32-bit ceiling vs.
  live free RAM. When the achievable heap is below 65% of what the version needs,
  the launch is **refused** with the real numbers:
  > Minecraft 26.4.1 needs about 1400 MB of memory for the game itself, but this
  > launch can only be given 495 MB (2836 MB total, 835 MB free; this phone runs
  > 32-bit apps, which cannot address more than 700 MB). The game exits before its
  > title screen. Close other apps and press Play again.
- **"Start anyway"** is offered for players who want to try after freeing memory.
  The dialog states plainly that it will most likely exit at the loading screen.
- A gap between 65% and 100% is **not** blocked: it starts with a warning telling
  the player to keep other apps closed. Blocking something the device could just
  barely survive would be worse than warning about it.
- No lighter version is suggested unless it genuinely fits: 1.12.2 and older are
  excluded (they need LWJGL 2 ARM natives the engine pack does not ship — trading
  an honest memory message for a guaranteed "unsupported version" is not a fix).

**If the same report arrives again, the crash text itself is now classified:**
`Minecraft JVM Exit (n)` + no Java exception + `-Xmx` smaller than the version
floor is `STARTUP_MEMORY`, and the "Why:" line reads:

> The JVM was given less memory than this Minecraft version needs and exited
> before the game could start — no mod is involved.

## Report B (v1.0.17) — `NoClassDefFoundError: …OshiLibcFunctionsStub`

```
[MioLibPatcher/INFO]: Patch target class: oshi/ffm/platform/linux/LinuxLibcFunctions
java.lang.NoClassDefFoundError: com/mio/libpatcher/transformer/oshi/OshiLibcFunctionsStub
  at oshi.ffm.platform.linux.LinuxLibcFunctions.<clinit>
  … net.minecraft.SystemReport → CrashReport.preload
```

This is **already fixed** in current builds, and it was never a mod:

1. The engine's `MioLibPatcher.jar` ships a javaagent *and* helper classes that
   Fabric's Knot class loader could not see. `LaunchArgsBuilder` now puts the jar on
   the game classpath as well as the agent path, so `OshiLibcFunctionsStub` is
   visible when oshi's FFM path initialises during `CrashReport.preload`.
2. `CrashCauseClassifier` recognises this signature as `ENGINE_AGENT` (checked
   before the generic class-loading rule), so the launcher no longer tells the
   player "A mod was built for a different Minecraft or Java version" — the exact
   wrong line that appears in the v1.0.17 report. That sentence is what a player
   would have acted on (disabling innocent mods).
3. There is a regression test for both halves (`CrashCauseClassifierTest`,
   `LaunchArgsBuilderTest`).

If it ever reappears on a current build, the dialog will say *"The engine's Java
agent could not hand its helper classes to Minecraft's class loader… this is a
launcher component, not a mod you added"* — and the fix is an engine-pack update,
not a mod hunt.

## Also worth knowing about that hardware

The 32-bit process limit is not something a launcher can work around: 700 MB of
heap is the address-space limit, not a setting. On that phone the realistic
choices are **1.16.5 or 1.18.2** (640 / 768 MB floors, LWJGL 3, supported), and
the new verdict dialog says so when a version actually fits.

## Verification

Sandbox has no device, so no screenshots. Evidence: `LaunchViabilityTest`
(including the exact v1.0.18 numbers), the two new `CrashCauseClassifierTest`
cases, and `lintVitalRelease` + `assembleRelease` in CI.
