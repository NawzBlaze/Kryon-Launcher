# Kryon Launcher — Roadmap

> Adapted 2026-12-20 from an external product-vision draft (written without
> repository access, desktop-oriented) to Kryon's actual Android reality.
> Phases are ordered by user-visible impact per unit of risk. Each perf phase
> ships alone, with a before/after field benchmark, per
> `Kryon_Potato_Performance_Handoff.md` §11.

## P0 — Lag & quality (SHIPPED in v0.7.16)

- [x] Root-cause the "potato still lags" field report: SerialGC young
      collections on the fixed 1.4–2 GB heap = 300–800 ms freezes. Fix:
      heap-aware GC (G1 ≥1 GB on 64-bit, pause target 35 ms).
- [x] Quality-first restore: vanilla mipmap level (4) on ≥4 GB devices —
      mipmaps cut aliasing and sampling cost, i.e. free quality.
- [x] (v0.7.15) fixed Xms=Xmx heap, preset render distances, readiness-gated
      server join, gamemode picker, HUD/exit-dialog polish.

## P1 — Frame throughput (next)

- **P1-A — Shader routes (biggest potato-GPU win).** Prebuilt mobile shader
  packs selected per GPU tier instead of user-supplied ones; keeps visuals
  while cutting fragment cost. Needs device benchmark before/after.
- **P1-B — `Surface.setFrameRate`** so Android's scheduler stops throttling
  the game surface mid-session (low-risk, small win).
- **P1-C — Modern-Minecraft path**: retire the LWJGL2-era stack for 1.8.9+
  (OptiFine-capable) so mid-range devices get the faster render pipeline.
  Largest visual-FPS win; largest risk — ships behind its own gate.

## P2 — Management & trust (post-performance)

- **Mod management**: in-app Modrinth search/install per instance, dependency
  resolution, conflict warnings; per-instance mod enable/disable list.
- **Crash diagnostics**: turn the v0.7.13-style launch report into actionable
  in-app advice (which flag/agent failed, one-tap safe-mode relaunch).
- **World backups**: one-tap zip of `saves/` before risky actions
  (version switch, mod install), restore with confirmation.
- **Storage analyzer**: per-instance breakdown (worlds vs mods vs screenshots)
  with safe delete.
- **Instance health dashboard**: one card per instance — last version, last
  crash, RAM/FPS tier, storage — green/yellow/red.
- **Safe mode**: relaunch with shaders/mods disabled + defaults restored.

## Explicitly deferred

| Idea (from external draft) | Why not |
|---|---|
| Ctrl+K command palette | desktop keyboard assumption |
| Window controls / light-dark theme toggle | not a desktop app; phone chrome |
| Drag-drop file management | touch-first UX uses pickers |
| Keyboard navigation requirements | touch-first |
| Desktop perf budgets (cold start < 2 s etc.) | Android process model differs; measured on device instead |

## Release cadence

Every merged phase → in-place update (versionCode bump) with release notes in
`docs/RELEASE_NOTES_vX.Y.Z.md` + marker in `.github/releases/`. Field test
checklists ship with each release.
