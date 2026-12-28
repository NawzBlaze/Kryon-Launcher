# Kryon Launcher v0.7.21 — The Mega Batch

One release, everything queued since v0.7.19 — the A14 black screen, shader
packs that refused to apply, peak performance on every tier, in-game look
sensitivity, PVP Mode, the modpack browser, and the renderer A/B + fail-safe
from the performance brief.

## 1. Black screen on Android 14 — fixed

The A14 field unit showed a black screen with the FPS chip still counting.
Root cause: **Dynamic Resolution was resizing the surface in a storm** — a
device sitting at 30 FPS (33 ms/frame) fired a down-step every ~2 seconds,
about `setFixedSize` calls in half a minute, and the Mali surface died while
swaps continued. Three guards, all tested:

- **10 s step cooldown** — the controller holds at the threshold during
  cooldown instead of stepping again; one step per interval, max.
- **30 s loading grace** — no sampling (and no resizing) while the world is
  still generating.
- **Post-step health check** — 1.5 s after every resize: surface valid AND
  frames flowing, else the previous scale is restored **once** and DRS turns
  off for the session, with the reason in the log.

## 2. Shader packs apply again

- **Wrapper-folder normalizer** — packs that ship their files under a single
  top folder (`MyPack/shaders/...`) are repacked on install (and self-healed
  at launch for packs already on disk), so Iris actually finds `shaders/`.
  Rooted, multi-root and no-shader zips are left untouched; the pass is
  idempotent.
- **iris.properties is merged, never overwritten** — the shader pack selection
  now matches the pack you asked for by slug (not "whatever installed
  first"), and existing Iris keys survive.
- **Launch tip** — when shaders are active, the launch banner tells you the
  one tap (Settings → turn off Dynamic Resolution) if the world comes up
  black.

## 3. Peak performance on every tier

- **DRS on every profile** — the gate is now the Settings switch alone; Low
  and Mid tiers get the same measured scaling High tiers had.
- **Adaptive floor** — shader sessions cap at 40 %, so the floor follows the
  ceiling (`min(50, ceiling−10)`, floor ≥30): quality range without ever
  exceeding the shader cap.
- **Balanced/High JVM** — young-generation floor (`G1NewSizePercent=10`,
  experimental options unlocked first) cuts GC churn on mid-range phones.
- **Low tier** — `Tier4InvocationThreshold` set so hot loops keep JIT-ing at
  the tier's real working set.

## 4. Look sensitivity, in the game

The full slider already lived in the HUD editor; it is now **in the quick
menu**: `Look − / Look +` steps of 0.1× (0.1–5.0×), applied to the very next
drag and saved immediately. No more digging through the controls editor mid-
session.

## 5. PVP Mode

- **Kryon PVP HUD** — launcher-drawn overlay over the game: WASD/space
  keystrokes, LMB/RMB keycaps with a **live CPS** counter, and an FPS slot.
  Zero game mods required; toggle it from the quick menu (`PVP HUD`).
  Ping and reach display are deliberately **not** faked — they need
  game-side data the launcher doesn't have.
- **Kryon PVP Pack** (Play screen → one tap) — Sodium + Entity Culling
  (frames in fights), Toggle Sprint, Low Fire, HitColor, Gamma Utils
  (fullbright). Every slug verified against its Modrinth page; anything your
  version doesn't support is skipped with a visible count.
- **Desktop-clients shelf** (Discover) — Lunar, Badlion and Dawn cards with
  honest `DESKTOP ONLY` badges and site links, plus Kryon's Android
  alternative. Never a fake install: none of them can run on Android.
- Control/profile presets for bridging layouts are **deferred** — the preset
  machinery isn't built yet, and a half-working template would be worse than
  none.

## 6. Modpack browser (Phase 2)

Discover → new **Modpack** kind → search Modrinth → Install creates a **new
profile**: the pack's own `modrinth.index.json` decides the Minecraft
version and loader *before* the files land, then the pack installs into the
fresh profile and switches to it. Duplicate-name guard, full rollback on
failure (no half-made profiles), and honest blocks — Forge/NeoForge/Quilt
packs are refused with a clear message because Kryon runs Fabric + Vanilla.

## 7. Renderer A/B auto-pick (P3)

The 60-second auto-benchmark is now the A-leg measurement: below 45 FPS and
a **GPU-probe-proven** ES 3.2 alternative exists, the next launch tries the
other backend; the following session measures it against the first and the
higher average wins (one A/B per profile, `renderer_ab.txt` — delete it to
cancel). Sodium/Iris profiles are excluded — a performance pick must never
break the shader stack. MobileGlues is never chosen without probe proof.

## 8. No-frame fail-safe (P4)

- **Pre-frame** — 20 s with *no boot progress at all* (boot marks and JVM
  log lines reset the clock; a slow-but-streaming device is never killed)
  aborts once to the launcher with the reason logged, instead of hanging on
  the boot overlay forever.
- **Post-frame** — frames existed, then `fps=0` for 20 s while you're
  looking at the app (backgrounding and the keyboard don't count) aborts
  with the reason logged.

## Not in this release (honest list)

- **Send Report** — explicitly excluded, per request.
- **PVP control/profile templates** — deferred until the preset machinery
  exists (see §5).
- **HUD ping + reach slots** — deferred; no fabricated numbers.
- **Zink trial (P5)** — still manual, as before; next batch after this one's
  field data.

## Test checklist

- [ ] A14 (or any Android 14): play 10+ minutes with DRS on — no black
      screen; log shows at most one step per 10 s.
- [ ] Install a wrapper-folder shader pack → launch → it appears in Iris and
      applies; old packs self-heal on next launch.
- [ ] Quick menu → `Look +/−` → drag feels different immediately; persists
      across launches.
- [ ] Quick menu → `PVP HUD: On` → keystrokes light up, CPS counts on
      clicks, FPS slot moves; toggle off restores the screen.
- [ ] Play screen → **Kryon PVP Pack** → banner reports present/skipped
      counts for your version.
- [ ] Discover → **Modpack** chip → search a Fabric pack → Install → new
      profile appears, selected, playable; a Forge pack is refused with a
      clear message; tapping twice doesn't duplicate.
- [ ] Below-45-FPS profile (after first launch + benchmark): log shows the
      A/B flip; second launch uses the other backend; third uses the winner;
      `renderer_ab.txt` deleted → back to the probe's pick.
- [ ] Kill network mid-boot or hang a launch → within ~20 s of silence the
      session aborts to the launcher with `Fail-safe:` in the log.
- [ ] Discover → shelf shows the three DESKTOP ONLY cards with working site
      links.
- [ ] Zero crashes across the above on Android 8+; startup time unchanged.
