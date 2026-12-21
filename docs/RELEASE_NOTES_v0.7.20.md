# Kryon Launcher v0.7.20 — Crash Hotfix + GPU Probe + Mod Packs

Three things in one batch: the v0.7.19 crash fix (blocking), the real GPU
probe, and Phase 1 of the modpack engine.

## 1. Fix: v0.7.19 crash on launch (blocking)

v0.7.19 died before the first frame:

```
Error: VM option 'G1NewSizePercent' is experimental and must be enabled
via -XX:+UnlockExperimentalVMOptions.
```

The young-generation floor flag added in v0.7.19 is an experimental
HotSpot option — without the unlock in front of it the JVM refuses to
start on **every** 64-bit, >1 GB-heap launch (the whole Minimal/Low G1
path). Fixed with the unlock in the correct position, plus an
order-sensitive test so this exact crash can never ship again.

**If you updated to v0.7.19: this release is mandatory.**

## 2. Real GPU probe (P2)

First launch now probes the actual GPU in the background (one tiny
offscreen context, 2 s deadline, cached per device):

- **True GL_RENDERER / vendor / GLES level** recorded — no more guessing
  from SoC name strings alone.
- **Renderer routing gated on the measured GLES level**: MobileGlues
  (needs GLES 3.1+) is kept off stacks that measured below it — those
  get the GL4ES compatibility wrapper instead, on any tier.
- Probe failure is always safe: no data → exact pre-P2 behavior.

## 3. Mod packs — Phase 1 of the modpack engine

New **"Mod packs"** section in the instance flow (Play screen):

- **Kryon Performance Pack** — the entire boost catalog as one visible
  one-tap install ("late chunks" packaged fix: Sodium, C2ME, Noisium,
  Lithium, FerriteCore…). The banner reports exactly how many of the
  pack's mods are present afterwards — partial installs are visible,
  never silent.
- **Kryon Vanilla+** — Mod Menu, AppleSkin, Controlling, Zoomify.
  Quality-of-life only.
- **Import .mrpack file…** — install any Modrinth pack: hash-verified
  downloads (SHA-512/SHA-1), `overrides/` applied, hostile paths
  blocked (zip-slip guard), per-file failure reasons, and an explicit
  note when a pack needs Fabric but the profile is Vanilla.

Every pack entry is checked against the profile's Minecraft version —
incompatible mods are skipped with a count, never forced.

## Test checklist

- [ ] **v0.7.19 crash gone**: play starts to the world on Minimal/Low
- [ ] First launch after update: background GPU probe (check
      `files/gpu_probe.json` after a minute) — no UI delay
- [ ] Play screen → **Mod packs** → Apply "Kryon Performance Pack" →
      banner shows "all N mods present"
- [ ] Apply "Kryon Vanilla+" → banner counts present mods
- [ ] Import a `.mrpack` → files land, failures (if any) are listed by
      name; Fabric-pack-on-Vanilla shows the loader note
- [ ] FPS report (this batch's field data feeds P3/P4/P5: renderer
      auto-pick, fail-safe, Zink)
