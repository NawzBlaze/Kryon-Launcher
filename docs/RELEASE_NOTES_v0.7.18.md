# Kryon Launcher v0.7.18 — Faster Warmup (start FPS), Dynamic FPS Removed, GC Log

Field data from v0.7.17: start of session ~17 FPS (swinging9–30), settling at
~30 only after minutes. Four targeted changes:

## 1. Dynamic FPS removed from the auto boost

Dynamic FPS caps the game when it thinks the window is in the background —
default around20 FPS. Our HUD overlay sits in its own window layer, so that
detection can misfire right after launch: game in foreground, mod convinced
it is not → **the exact "stuck at ~17 until the session settles" curve**.
A battery saver must never decide the frame rate of a foreground game — it is
out of the pack.

## 2. Warmup window shortened (Potato/Low on 4GB+)

- Tier3 compiles at2000 (same value Balanced/High already ship) instead of
  the default5000 → hot render/chunk loops reach full speed sooner.
- A third JIT compiler thread (CICompilerCount=3) finishes warmup faster.
- Code cache48m on full-tiered Potato (was32m) — a full cache forces sweep +
  recompile cycles, i.e. mid-session dips.
- G1 young generation floored at10% (was5% ≈70MB on a1.4GB heap) → the first
  minutes of chunk generation no longer turn into a young-GC storm until G1
  adapts.

## 3. GC log (evidence for the9-FPS dips)

Every launch now writes the instance's `gc.log` (Java9+ `-Xlog:gc*`, Java8
`-verbose:gc`). Next time a dip happens, this file shows exactly how long the
pauses were — no more guessing.

## 4. Server host — what's actually left

The launcher-side Server feature was deleted in v0.7.17 (20 files, −4688
lines). If you still see a "server host" entry, check in this order:

1. **Settings → version** — it must say **0.7.18** (or at least0.7.17).
   An older APK still has the button.
2. **In-game → Multiplayer** — servers created with the old feature are saved
   inside the game itself (`servers.dat`) and still listed there. Delete them
   from that screen (tap the server → Edit → Delete). That list belongs to
   Minecraft, not the launcher.
3. **Pause → Open to LAN** — this is Minecraft's own button. It cannot be
   removed by any launcher.

## Also: three settings to try RIGHT NOW (no update needed)

- **Settings → Game Resolution Scale**: slider goes50–100%. At75% try **65–70%**
  — the single biggest FPS lever, sharpened by FSR.
- **Settings → Advanced Runtime & Renderers**: switch renderer (try **GL4ES**
  and **Zink** vs the current MobileGlues) — A/B one session each and note FPS.
- **Play screen → "N active mods"**: confirm Sodium/C2ME/Noisium are actually
  there, and tell me the launch banner text ("FPS Boost active…" or the
  failure reason).

## Test checklist

- [ ] First60 seconds in-world: FPS higher than v0.7.17's ~17 start
- [ ] Time until steady state: shorter than "kaafi time baad"
- [ ] Sustained target: >30 FPS average (with scale at65–70% if needed)
- [ ] `gc.log` appears in the instance folder after a session
- [ ] Version shows0.7.18; no Server button anywhere in the launcher
