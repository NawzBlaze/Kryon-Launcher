# Kryon Launcher v1.3.2 — mods: told what they need, and given the heap they need

Field report: *"mods don't work — Cobblemon and others — the game opened but the world
crashed, and modpacks don't work either."* This patch fixes the two causes that can be
proven from the launcher's own code, and is honest about what is still unknown.

## 1. Mods now tell you what they need, before anything downloads

The installer was already dependency-aware — it walked the dependency graph and
installed what a mod required — but it did it silently. Tapping Install on Cobblemon
and then finding five extra jars in the list gave no way to tell whether the launcher
did something clever or grabbed the wrong things.

Now, tapping Install on a mod first resolves what that **specific build** declares as
required and asks:

> **Cobblemon needs 2 more mods**
> • Fabric API
> • GeckoLib
> *Mods already in this profile are not listed. Tapping download installs these and
> Cobblemon together.*

- Only `required` dependencies are listed — `optional`, `embedded` and `incompatible`
  entries are not downloads.
- Loader, game and JVM ids, plus libraries the loader already ships (MixinExtras),
  are never offered.
- A dependency you already have is not offered again, including the id/slug spelling
  differences (`cloth-config2` vs `cloth-config`, dashes vs underscores).
- When the mod pins an exact version for a dependency, that version is what the
  installer receives, so the pair that was tested together is what lands on disk.

Cancel installs nothing. The check never blocks an install if Modrinth is unreachable —
the installer remains dependency-aware on its own.

*New: `ModDependencyPlanner` (core/modplatform, 6 unit tests), `ModDependencyPrompt`,
and a pre-flight step in the install path.*

## 2. Modded profiles get a heap that can survive a world load

This is the most likely explanation for "the game opened but the world didn't, it
crashed": a modded world needs far more heap than the same profile with vanilla
content. A potato-tier profile is sized at ~768 MB, which boots the title screen
happily and then dies with `OutOfMemoryError` during world generation the moment a
content mod is present — Cobblemon alone ships hundreds of megabytes of models,
textures and world-gen data.

`ModMemoryBudget` now sizes the heap for the mods that are actually installed:

| Situation | Heap |
|---|---|
| Fewer than 5 mods | unchanged — the tier's vanilla budget is right |
| Any modded profile | at least **1536 MB** |
| Large packs | 1536 MB, plus 8 MB per mod and 192 MB per content mod (Cobblemon, Create, Terralith-class) |
| Device ceiling | always wins — a heap Android cannot back is a process kill, which is worse than a smaller heap |

These are documented estimates, not measurements: nothing here was profiled on a
phone. They only ever move a heap **up** toward a ceiling the device can back, never
down.

*New: `ModMemoryBudget` (core/performance, 4 unit tests), wired into the per-instance
plan so it applies to the launch args as well as the profile card.*

## 3. What this patch does **not** claim

"Everything works 100%" is not something this release can promise, and saying it
would be the same dishonesty the earlier releases were written to avoid:

- **Not verified here:** no Android device, no GPU and no Minecraft in this sandbox.
  Cobblemon, a modpack and a high-render-distance world were not run against this
  build. Every number above is an estimate.
- **Likely causes not yet fixed:** a mod built for a newer Fabric Loader than the
  profile has, an OptiFine jar next to Sodium (the health scanner already blocks
  that), a modpack whose loader is Forge/NeoForge (no runtime exists for those yet),
  and mods that need Java 21 while the profile has Java 17.
- **What makes the next patch possible:** the crash report from a failing modded
  world. It carries the game log tail, the mods folder listing and the heap that was
  used, which is enough to name the offending mod instead of guessing. Send one from
  a Cobblemon world that fails and 1.3.3 can fix that specific crash.

## Verification

- 202 JVM unit tests green, including 6 new dependency-planner tests and 4 new heap
  budget tests.
- `:app` changes compile in CI; they are not runtime-tested (no device here).
