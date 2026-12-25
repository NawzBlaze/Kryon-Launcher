# Kryon Launcher v1.0.10 — Crashes that explain themselves

Two crash reports came in. Both are fixed at the cause.

## "Incompatible mods found! … cloth-config … is missing!"

Minecraft 1.20.1 exited with code 1 before the window ever opened, because
FPS Boost installed **MoreCulling** and MoreCulling requires **cloth-config**.
Modrinth's project page lists that dependency as *optional*; the mod jar lists
it as required. Kryon trusted the wrong one.

- Kryon now reads `fabric.mod.json` out of every installed jar — the file the
  Fabric loader itself reads — and knows each mod's real dependencies.
- Before every Fabric launch it installs whatever is missing from Modrinth,
  then checks again.
- If a dependency still cannot be installed (no connection, not on Modrinth),
  the launch stops with a readable reason and a card on the Play screen
  instead of a crash.

For the 1.20.1 profile: just press Play again with a connection. cloth-config
installs itself, and the game starts.

## "JVM Exit (-1)" with no explanation

The launcher used to show only its own exit dump, which says *when* the JVM
died and never *why*. It now attaches the head of Minecraft's own
`crash-reports/crash-*.txt` (only if written in the last 10 minutes) and leads
with one classified sentence:

- **mod dependency** — a mod needs something that is not installed
- **mod conflict** — two mods patch the same code (Mixin failure)
- **version mismatch** — a mod built for another Minecraft/Java
- **out of memory** — heap too large or device too full
- **renderer** — the graphics layer could not initialise (EGL/GLFW/no surface)
- **native crash** — a fault inside a driver or a native library
- **unknown** — says so instead of guessing

So the next 26.4.1-style crash comes with an answer attached, not a stack
trace to decode.

## Also

- Mod health card (duplicates, OptiFine + Sodium, Iris without Sodium, Forge
  jars) from v1.0.9.
- Redesigned boot screen with the orbit spinner.
- Performance card with your measured FPS and one next step.
