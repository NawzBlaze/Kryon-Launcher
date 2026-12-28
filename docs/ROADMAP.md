# Kryon Launcher — Product & Engineering Plan

> Living plan, rewritten 2026-12-21 from: the external product-vision draft
> (written without repository access — desktop assumptions filtered out), the
> field report on v0.7.16 (19–30 FPS, late chunk loads, broken game-mode
> switch, "AI-looking" quick menu), and an outside Minecraft expert's review
> (weak performance, no modpacks, no PVP story, no client-style features).
> Every claim below is sourced in `## Research digest`; every phase has an
> acceptance bar. No FPS number is ever claimed that was not measured on a
> device.

---

## 1. Research digest (A-to-Z, 2026-12)

### 1.1 Mod vs modpack (the expert's question)

| | Mod | Modpack |
|---|---|---|
| What | One addon jar that changes the game | A **recipe**: exact MC version + loader + curated mod list + configs/resource packs |
| Analogy | One app on your phone | A whole configured phone setup |
| Install | Drop one jar in `mods/` | Launcher reads a manifest, downloads every pinned file with checksums, installs the right loader, copies overrides |

Formats: **`.mrpack`** (Modrinth — open spec, `modrinth.index.json`, SHA hashes,
any launcher can install it) and **CurseForge zip** (`manifest.json`, needs a
CurseForge API key — secondary target). Our launcher already ships a Modrinth
API client (`core/modplatform`) and a Fabric installer, so `.mrpack` support is
the natural first step.

### 1.2 PVP client landscape (why the expert is right — and where the gap is)

| Client | Owner (2026) | Notes |
|---|---|---|
| Lunar Client | Moonsworth | 65+ mods, keystrokes/FPS/replay; desktop only |
| Badlion | Moonsworth (launched inside Lunar) | 100+ PVP mods; desktop only |
| Dawn (ex-Feather) | InPvP | 100+ modules (keystrokes, CPS, reach display); desktop only |
| Laby Client (ex-LabyMod) | LabyMod GmbH | 300+ mods; desktop only |
| NoRisk / Fabulously Optimized | community | desktop launchers |

**Fact: every mainstream PVP client is a desktop launcher.** None runs on
Android. Pojav/Zalith-class launchers are general-purpose, not PVP-focused.
There is no serious **Android Java PVP launcher** — that is Kryon's opening,
exactly what the expert described ("bohot kam PVP based launchers hain").

We cannot bundle Lunar/Dawn/Badlion (closed source, desktop binaries). What we
*can* do — and what their feature lists actually consist of — is ship the same
capabilities as (a) launcher-rendered HUD overlays (we already draw an overlay
over the game) and (b) curated mod packs (keystrokes/CPS/reach mods, low-fire,
hit color, toggle-sprint…). That is the honest "client" story: **Kryon Client**
profiles inside PVP mode.

### 1.3 Performance: what actually fixes the field report

- **Sodium** (rendering rewrite): 2–5× FPS on weak hardware, multithreaded
  chunk building, fewer micro-stutters while chunks load. Already in our
  auto-install catalog; requires MobileGlues (we auto-flip the renderer).
- **Chunk pop-in** ("chunks load late"): chunk building + worldgen + light.
  Fixes = Sodium + **C2ME** (parallel chunk management) + **Noisium**
  (worldgen) + **Starlight/Phosphor** (light engine, version-gated) + **Lithium**.
  All added/offered by the boost catalog; this is the correct lever — settings
  alone cannot buy chunk throughput.
- Launcher-side keep-rules unchanged: fixed Xms=Xmx heap, G1 on >1 GB heaps,
  render scale, uncapped 260 engine ceiling, full tiered C2 JIT on every
  device (v0.7.23).

### 1.4 Quality-first rule (standing)

Cut render distance before texture/shader quality; restore free wins
(mipmaps ≥4 GB) whenever RAM allows; never re-cap FPS at 60.

---

## 2. Product shape: two modes

```
Kryon Launcher
├── Normal Mode  — today's launcher: profiles, play, mods, settings
└── PVP Mode     — one tap away; a different skin + a pro feature stack
```

**Normal Mode** keeps everything current users know. **PVP Mode** is a
first-class mode (not a buried toggle) containing:

1. **Kryon PVP HUD** — launcher-rendered overlay over the game: keystrokes
   (WASD/space/LMB/RMB state from events we already forward), CPS counter,
   FPS + ping slot, reach display. No game mods required for these — they are
   our own overlay, like the existing quick menu.
2. **PVP packs** — one-tap curated mod sets (Sodium + hit-color + low-fire +
   toggle-sprint + fullbright…) per version (1.8.9-class and 1.21-class).
3. **PVP control presets** — touch layouts tuned for bridging/combat, with
   the HUD editor's existing machinery.
4. **Clients shelf** — "Kryon Client" profiles (built from1+2+3) presented
   client-style; honest copy that Lunar/Dawn/Badlion are desktop-only, with
   links for desktop users. Never fake an install that cannot work.
5. **Crazy-but-real polish** — mode-specific theming, boot animation, profile
   templates; the goal the user stated: players remember one name, *Kryon
   Launcher*.

Defer until Normal Mode's performance bar is met (see Phase gates): nothing in
PVP Mode matters if basic play is19–30 FPS.

---

## 3. Phases

### Phase 0 — v0.7.17 (SHIPPED in this release)

- [x] Server hosting feature removed entirely (user decision) — UI, `:server`
      process, MQTT remote-start, backups, RCON, Paper/Geyser integration.
- [x] Game-mode switcher root-caused & fixed: menu-scoped coroutine was
      cancelled on dismiss (command never ran) → scope hoisted to the HUD;
      chat-injection timings raised for 12–20 FPS phones; pre-launch
      `allowCommands` patch (`LevelDatCheats`, opt-out toggle, Java has no
      achievements lockout) so the command is accepted.
- [x] Quick Actions menu redesigned — neutral monochrome, flat tiles, no neon
      glow, gamemode on its own page (the "AI look" removed).
- [x] Chunk-load mods: **C2ME + Noisium + MoreCulling** added to the boost
      catalog (version-gated, skip-not-fail).
- [x] Boost self-heal (Sodium missing → reinstall even if the flag says done)
      + visible outcome in the launch banner (success/failure was silent).

### Phase 1 — Modpack engine (code SHIPPED in v0.7.20; acceptance pending field)

Deliverable: `.mrpack` install + **Kryon Performance Pack**.

1. [x] `.mrpack` reader (`MrpackInstaller`: zip-slip guarded, hash-verified, per-file failure reasons): `modrinth.index.json` (files, hashes, dependencies),
   download with SHA-1/512 verification, `overrides/` extraction.
2. [x] Curated in-house packs, versioned in-repo (`KryonPacks`): **Kryon Performance**
   (Sodium/Lithium/C2ME/Starlight/FerriteCore… — the boost catalog as a
   single atomic install with a friendly progress UI) and **Kryon Vanilla+**.
3. [x] Pack page in the instance flow (+ "Import .mrpack file…" picker): what it is, what it fixes ("late chunks"),
   one-tap apply with entry count, verify step (present-mods count in the banner).
4. [ ] Acceptance (field, pending): on the V2031-class phone, Performance Pack on = chunk pop-in
   visibly reduced and FPS ≥ the Phase-0 build's, measured over a 10-minute
   walk; failures surface a readable reason, never a silent no-op.

### Phase 2 — Modpacks for everyone (the expert's ask, productized)

1. Modrinth modpack browser (search `.mrpack` projects) → install into an
   instance (loader auto-installed from the manifest).
2. In-UI education, plain words: "mod = one change; modpack = a whole setup"
   (copy in Hindi-English the audience uses).
3. Per-instance pack binding + "verify/repair" (re-check hashes, re-fetch
   missing).
4. Acceptance: a stranger installs a known Modrinth pack in ≤3 taps with no
   terminal/jargon; wrong-loader packs are blocked with a clear message.

### Phase 3 — PVP Mode (the expert's north star)

Prerequisites: Phase 1 done and Phase-0 FPS bar held on device.

1. Mode switcher (Normal ⇄ PVP) with distinct visual identity; persisted.
2. Kryon PVP HUD overlay (keystrokes, CPS, reach, FPS) — launcher-side.
3. PVP packs + control presets + profile templates (1.8.9 combat, 1.21).
4. Clients shelf with honest positioning (see §2.4).
5. Acceptance: a buyer on a ₹5k phone plays a bedwars-style game with
   keystrokes/CPS visible, ≥45 FPS average in the agreed test scene, and can
   describe the mode in one sentence: "Kryon ka PVP mode".

### Phase 4 — Trust & diagnostics (carried from the vision draft)

Crash triage (turn launch reports into one-line advice + safe-mode relaunch),
world backups before risky actions, storage analyzer, instance health card.
Deferred: command palette, window controls, themes, drag-drop, desktop perf
budgets — desktop-only ideas, see `docs/archive/AUDIT.md` §4.

---

## 4. Standing rules (do not regress)

1. Quality-first cut order: render distance → cheap trims; never silently
   lower texture/shader quality.
2. Never re-cap FPS at 60; engine ceiling stays 260.
3. JIT/GC gates (updated v0.7.23): full tiered C2 on EVERY device —
   `TieredStopAtLevel=1` and `ReservedCodeCacheSize` caps are removed
   (Tier4 at HotSpot's default 5000); GC is Serial on 32-bit only, G1
   everywhere on 64-bit (tiny profile ≤1 GB, lean above); GC threads and
   `CICompilerCount` scale with `cpuCores` (2–4). Experimental JVM flags
   require
   `-XX:+UnlockExperimentalVMOptions` in front of them (v0.7.19 field
   crash) — every new flag ships with an order-sensitive test.
4. Keep-list: AppCDS, memory budget, DisableExplicitGC, launch timeline
   markers, log redaction, `:game` isolation.
5. Every perf claim = before/after field benchmark (`docs/archive/BENCHMARK_LOG.md`).
6. Feature removals are total: no dead buttons, no orphan settings, no
   stranded dependencies (v0.7.17 server removal:20 files, −4688 lines).
7. Release discipline: versionCode bump + notes + marker per release;
   field checklist ships with every release.
