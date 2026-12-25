# Kryon Launcher v1.0.10 — Crashes that explain themselves

Everything since v1.0.9. Two reported crashes, fixed or made diagnosable at
the cause — no guessing.

## "Incompatible mods found! … cloth-config … is missing!"

Minecraft 1.20.1 exited with code 1 before the window ever opened, because
FPS Boost installed **MoreCulling**, and MoreCulling's own jar requires
**cloth-config**. Modrinth's project page calls that dependency optional; the
jar does not. Kryon trusted the wrong source.

- Kryon now reads `fabric.mod.json` out of every installed jar — the same file
  Fabric Loader reads — so it knows each mod's real dependencies.
- Before every Fabric launch it installs whatever is missing from Modrinth,
  then checks again.
- If a dependency still cannot be installed (offline, or not on Modrinth), the
  launch stops with a readable reason and a card on the Play screen instead of
  crashing.

Fix: update, open the 1.20.1 profile, press Play.

## "JVM Exit (-1)" with nothing else

The launcher used to send only its own exit dump, which says *when* the JVM
died and never *why*. Reports now carry the answer:

- The head of Minecraft's own `crash-reports/crash-*.txt`, but only if it was
  written in the last 10 minutes, so an old report is never blamed on this
  launch.
- One classified sentence up front: **mod dependency**, **mod conflict**
  (Mixin), **version mismatch**, **out of memory**, **renderer** (EGL/GLFW/no
  surface), **native crash**, or an honest **unknown**.
- A new `=== Native page alignment ===` section: the device's memory page size
  and the ELF load alignment of `libjli.so`, `lib/server/libjvm.so` and
  `libjava.so`. Android 15+ ships 16 KB pages, where a 4 KB-aligned runtime
  dies inside the first `dlopen` — no window, no Java frame, exit -1. The
  report now names that case instead of leaving it indistinguishable from a
  renderer fault.

## Under the hood

- `NativePageAlignment`: ELF32/ELF64 program-header reader (both endiannesses)
  that answers "can this library be mapped on this page size?"
- `FabricModMetadataReader` + `ModDependencyResolver`: jar-level dependency
  reading, built-ins ignored, `provides` honoured, slugs deduplicated.
- `CrashCauseClassifier`: seven cause families, each covered by a test.
