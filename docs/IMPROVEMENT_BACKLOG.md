# Kryon Improvement Backlog

Self-audit from the 2026-12-18 session (user: "tum khud bhi ek baar dekh lena aur
improve karne wali cheezein likh ke fir batches me kar dena"). Items are picked up
in batches; each batch ships as its own PR through the normal CI pipeline.

## Batch 1 — Launch & setup feedback (multi-instance "dusra instance chalta nahi")
Field report: a second profile is created but Play appears to do nothing. Static
review of the launch pipeline (selectInstance → playActiveInstance → preview
dialog → launchGameSurface → GameActivity `:game`) found the flow correct but
**many failure paths return silently** — the user gets no reason. Ship:
- [x] Every silent early-return in `playActiveInstance` / `launchGameSurface` /
      `selectInstance` / mutex-guarded operations now sets an explanatory
      `statusBanner` (busy, no account, no plan, launch already dispatching).
- [x] Status chips on the Play card are actionable: "Java N needed" and
      "Engine needed" tap straight into the 1-Tap Download & Verify flow.
- [x] `createInstance` banner says when Java N still has to be downloaded on
      first Play (removes the "created but won't run" surprise).
- [ ] Field-test the second-instance flow on device; if it still fails, read
      Settings → Diagnostics (Batch 3) or the crash dialog for the exact stage.

## Batch 2 — UI consistency pass ("sab kuch ek jaisa modern nahi lagta")
Play / Discover / Skins / Onboarding share a design language (uppercase
`labelSmall` micro-label + `headlineSmall` title + 24 dp gradient cards).
Settings is the outlier and mixes header styles/radii.
- [x] Settings: screen intro already matched; section titles unified to
      `titleSmall` Bold (Accounts, Appearance & Themes, Compatibility card).
- [x] Card radius standardized to 18 dp in Settings (was a 16/18 mix).
- [x] `animateItem()` on dynamic rows (Settings accounts + theme swatches,
      Play profile chips, Skins saved list) for modern list motion.
- [x] Visible "Import" button in the Play hero action row — the folder icon
      alone was too easy to miss for world import.

## Batch 3 — Diagnostics surface
Crash reports (`filesDir/crashes/`) and the launch checkpoint
(`active_game_session.txt`) already exist; `checkLastGameCrash()` shows a
copy/share crash dialog on every resume until dealt with, so a failed second
instance already surfaces its exact stage. Deferred: a persistent Settings →
Diagnostics row (lower priority — dialog covers field reports).

## Batch 4 — Skins in-game (Ely.by)
- [x] Root cause shipped in PR #26: authlib-injector target was bare `ely.by`
      (wrong API discovery) → session textures never loaded → Steve under the
      account's name. Fixed to the full `authserver.ely.by/api/authlib-injector`
      URL in both agent-arg paths.
- [ ] Field-verify in-game skin on an Ely.by account after v0.7.7.

## Batch 5 — Zalith parity: Zink/Vulkan renderer research
Findings (2026-12-18, ZalithLauncher/ZalithLauncher2 tree):
- Renderers ship as **in-repo AARs**: `ZalithLauncher/libs/NG-GL4ES-release.aar`,
  `ZalithLauncher/libs/kopper-zink-release.aar` (GPL-3 → compatible with our
  LICENSE).
- Their `game/renderer/` layer: `RendererInterface`, `Renderers.kt`,
  `RenderersList.kt` (order: NGGL4ES, GL4ES, KopperZink, MobileGlues, VirGL,
  Freedreno, Panfrost) plus a plugin system (`RendererPlugin` v1 and
  `renderer_v2` with `RendererConfig` data classes) so third-party renderers
  drop in with their own env config.
- LWJGL bundles are Vulkan-enabled (`lwjgl-vulkan/shaderc/vma` jars) — the
  KopperZink (GL-over-Vulkan) path needs them.
- [ ] Integration plan if pursued: vendor `kopper-zink-release.aar`, add
      `RendererBackend.ZINK` to the enum (touches every exhaustive `when`),
      teach `LaunchArgsBuilder` the Zink `POJAV_RENDERER`/env contract, gate
      selection in `PotatoOptimizer` AUTO policy on Vulkan-capable devices,
      and reuse the existing `renderer_fallback_pending` one-shot flip as the
      crash fallback (Vulkan driver bugs on Android 8–10 are common).
- [ ] Effort is medium-large and needs per-device testing — deliberately not
      attempted blind; renderer-policy + MobileGlues default (PR #26) already
      removed the biggest non-Vulkan gap.

## Batch 6 — Release v0.7.7
- [ ] After Batches 1–4 are merged: versionCode 25, release notes, tag, CI
      release run, in-place update verification (same keystore).

## Standing rules (do not regress)
- Never cap FPS at 60 — 260 is the engine ceiling everywhere.
- Renderer policy: MobileGlues for modern 64-bit non-PowerVR; GL4ES only for
  Go-edition / API < 29 / PowerVR / 32-bit.
- Potato C1-only JIT only on ≤ 2.6 GB devices.
- Shader ultra-low profile (≤ 2.6 GB): RD2, 1-chunk shadows, 128 px maps.
- Microsoft sign-in UI stays removed until the flow is reworked.
- Quality-first tuning: cut render distance before cutting visual quality.
