# Kryon Launcher v0.7.22 — Every Version Runs, Latest Included

The ask: *all Minecraft versions should run smoothly — the latest ones too —
even on potato devices, with more performance on top.* This release is the
end-to-end audit of exactly that, plus the one real smoothness gap the audit
found.

## The version matrix, verified link by link

Before changing anything, every step of "pick the newest version → play" was
checked against reality:

- **Version list is live** — Mojang's manifest (newest 30 releases) plus the
  curated classics; anything below 1.13 (LWJGL 2 era) is filtered out with
  an honest reason, never offered as a broken install.
- **26.x (year-based) support is complete** — Java 25 requirement, LWJGL
  3.4.1 bundle, the 1400 MB heap floor for modern worlds, and modern
  `options.txt` keys all resolve from the version itself.
- **Java 25 runtime verified against the source** — every pinned SHA-256 for
  `jre-25` was re-checked file-by-file against the immutable upstream commit
  (arm, arm64, x86_64, universal — all match; 32-bit x86 has no Java 25
  build upstream, which the pin table documents instead of guessing).
- **First Play sets Java up** — missing runtimes download with a progress
  banner (`Setting up Java 25...`); the instance card says so before you
  even tap Play.
- **AppCDS (startup archive) now confirmed on Java 25** — the gate was
  already `major >= 17`, so 26.x launches were quietly included; a stale
  comment said otherwise (fixed) and a new test locks the Java-25
  dump/reuse lifecycle so the newest versions can never silently lose the
  startup speedup.
- **Fabric loader resolves per version** from `meta.fabricmc.net` — a brand-
  new Minecraft version always fetches fresh; the cache is per-version, so
  it can only ever help, never block.
- **Performance mods follow the live catalog** — every boost mod is gated by
  minimum version only (so the latest Minecraft gets every mod Modrinth
  actually ships for it); only genuinely dead mods (Starlight, Phosphor)
  carry end-version caps.
- **AUTO renderer uses the real GPU probe** — measured GLES version,
  PowerVR/Mali rules and API/ABI floors decide GL4ES vs NG-GL4ES vs
  MobileGlues, with a safe fallback chain if a pack is missing.

## Smoother: HIGH tier exploration stutter fixed

`prioritizeChunkUpdates=0` (threaded chunk builds) was already on Potato,
Low and Balanced — HIGH was the only tier without it, exactly on the
profile where it hurts: a under-6 GB phone running 8 chunks is CPU-bound
during exploration, and lazy chunk rebuilds pre-empt the render loop (the
field report's #1 stutter source). Threaded builds use the spare cores and
keep the frame schedule — identical visuals, it is a scheduling choice, not
a quality trim. The old test that asserted the key absent "for quality"
conflated block order with build scheduling; it now asserts the fix, with
the reasoning on the record.

## Locked with tests (so "every version keeps working" is a guarantee)

- **CDS on Java 25** — dump pass, archive naming with the exact JRE
  version, blank-home contract.
- **HIGH tier on 26.3** — chunk priority + modern keys land on the newest
  engine generation.
- **Java buckets** — `1.21.11` → Java 21, `26w01a` → Java 25,
  `25w31a` → Java 21 (snapshot year rules), alongside the existing
  26.x / LWJGL 3.4.1 / heap-floor coverage.
- Existing locks kept: every runtime pin covers every major × ABI, the
  manifest filters unsupported versions, all four tuner tiers.

## Not in this release (honest list)

- **Zink (P5) field validation** — the manual toggle has shipped since the
  Zink integration; proving it on a real Vulkan phone needs that phone.
  Checklist item below.
- **Automatic Zink gating** — deliberately deferred (renderer selection is
  the highest-risk class of change; auto-pick stays on the proven matrix).
- No new JVM flags were added blind: the flag set (G1 floors, Tier4 JIT,
  StringDeduplication, AppCDS, DRS, heap floors) is already saturated by
  measured batches — untested additions would violate the quality rule.

## Test checklist

- [ ] **Newest version, potato device**: create a profile on `26.3` →
      first Play shows `Setting up Java 25…` → world loads and is playable
      at the tier's target (potato 30 / low 45–60).
- [ ] **Java 25 startup**: second launch of the same profile starts faster
      than the first (AppCDS dump ran; `BOOT` lines in the log show a
      shorter first-frame window).
- [ ] **HIGH tier exploration** (6 GB phone, 8 chunks): walking through
      terrain no longer hitches on chunk rebuilds.
- [ ] **Any old version**: 1.16.5 / 1.20.1 profiles still tune correctly
      (legacy keys where applicable, `prioritizeChunkUpdates` only from
      1.16.2).
- [ ] **Zink validation (P5, pending)**: Settings → Renderer → Kopper
      Zink on a Vulkan phone → compare FPS/smoothness vs MobileGlues;
      report back so AUTO gating can be decided with data.
- [ ] Zero crashes across the above on Android 8+; startup and FPS no
      worse than v0.7.21 on every tier.
