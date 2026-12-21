# Kryon Launcher v0.7.21 — Black-Screen Fix, Shaders Apply Again, All-Tier Peak

Three field reports in one release: the Galaxy A14 black screen, "only BSL
works", and "peak performance in every mode, not just Potato".

## 1. Fix: black screen while the game keeps running (Galaxy A14)

Symptom: screen black for 10-20 minutes, but the FPS chip still counts
(52 FPS) — the game was rendering, the SURFACE had died.

**Cause:** the Dynamic Resolution controller from v0.7.19 fired a surface
resize (`setFixedSize`) every ~2 seconds on devices whose normal frame time
sits above the 60 FPS budget (a 30 FPS phone = 33 ms/frame, permanently
"slow") — a ~13-step resize storm in 30 seconds. Mali surfaces give up
mid-storm while swap calls keep succeeding: black screen, counter alive.

**Fixes (all three layers):**
- **10-second cooldown between steps** — one resize per interval, maximum.
- **30-second loading grace** — no resizes while the world is generating
  (mid-load resizes were the most dangerous moment).
- **Health check after every step** — 1.5 s later: if the surface died or
  frames stopped, DRS **reverts to the previous scale once and switches
  itself off for the session**. A broken screen is never an acceptable
  trade for FPS.

## 2. Fix: shader packs that "install but don't apply"

- **Wrapper-folder zips are repacked**: Iris needs `shaders/` at the ROOT
  of the pack zip. Downloads wrapped in a folder (`MyPack/shaders/...`)
  are listed by Iris but load nothing. The normalizer strips the wrapper
  — and self-heals at every launch, so packs you installed before this
  update start working too.
- **iris.properties now selects the pack YOU asked for** (a dependency
  could be picked instead of the pack itself) and **merges** instead of
  overwriting the file (Iris's other settings — like the shadow-distance
  cap — survive).
- **Banner when shaders are active**: the quick out
  (Video Settings → Shaders → None) plus a request for the pack name —
  packs that still render black on Mali/GLES are a per-pack compatibility
  issue and I need the exact name to track it down.

## 3. All-tier peak performance (not just Potato)

- **Dynamic Resolution now runs on EVERY profile** — Low, Balanced, High,
  and during shader sessions (shader render-scale caps stay the hard
  ceiling; below a 50% cap the floor adapts to cap−10 so the controller
  always has a working range). The quality guard is unchanged: your slider
  is never exceeded.
- **Balanced/High**: young-generation floor (fewer early GC storms —
  the "start janky, settles later" curve) with the required experimental
  unlock, order-tested.
- **Low (full-tiered)**: explicit Tier4 warmup threshold joins Tier3 —
  every full-tiered arm now ships the same shortened-warmup pair.

## Test checklist

- [ ] **Galaxy A14**: launch → no black screen; if DRS steps, the log
      shows `Dynamic resolution: … -> …` at ≥10 s intervals; a failed
      step logs `… lost the surface — reverted …, DRS off`
- [ ] **Shaders**: every pack you had "installed but not applying" now
      shows up AND renders (report the name of any that stay black)
- [ ] Low/Balanced/High: start FPS + 10-min stability vs v0.7.20
- [ ] Shader session: banner shows the black-screen tip; scale caps hold
- [ ] Version shows **0.7.21**
