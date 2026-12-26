# Kryon Launcher v1.0.23 — HUD in the world, honest performance numbers

This release is the in-world HUD pass plus two honesty fixes: the launcher no
longer measures itself during loading screens, and it no longer recommends
years-old Minecraft versions.

## Controls now appear only inside a world

Tapping Play used to drop a joystick and an action cluster on top of the title
screen — controls for a world that did not exist yet, stealing touches meant for
the menu.

The touch HUD is now gated on the engine's pointer grab, which Minecraft only
performs once a world is running:

- **Title screen, loading, "Generating world": no gameplay controls.** The top
  bar (menu, FPS chip, log, exit) stays, because it is the only way back out.
- **In a world: the whole HUD appears**, exactly as before.
- **Latched for the session.** A single dropped grab callback can never erase the
  controls mid-fight — the v1.0.x rule that the HUD must never disappear under
  the player's thumb still holds; it now only decides when the HUD *first*
  appears.
- **Two-minute safety net.** If a future engine build never reports grab at all,
  the controls reveal themselves anyway instead of leaving the player with no way
  to move.

## Customize HUD, redesigned

The editor was one endless scroll inside a sheet capped at 42% of the screen, so
everything below the fold was effectively invisible. It is now three panes:

| Pane | What it does |
|---|---|
| **Controls** | Pick an element, drag it, nudge it, set its own size and opacity, hide it, snap to the 8 px grid, or scale every button at once |
| **Feel** | Look sensitivity, invert Y, joystick deadzone, joystick vs D-pad, auto-jump, sprint and sneak button modes, FPS chip, button labels |
| **Presets** | Compact, Standard, Large, Left-handed, plus a full reset |

Three real fixes came with it:

- **Presets keep your positions.** A preset now changes size, opacity and
  handedness only; the offsets you dragged stay exactly where they are. The old
  "Minimal" pill replaced the whole layout and silently threw your work away.
- **Defaults are findable.** Button opacity is 0.85 instead of 0.78 (78% glass
  disappeared against desert, snow and lava), and the 8 px snap grid is on by
  default so a hand-built layout looks placed instead of dropped.
- **Bigger targets.** Tab rail and preset rows are 38–44 dp, not 24 dp pills.

## Themes, designed properly (AMOLED is now the default)

Two things were wrong with the colour system, and only one of them was cosmetic.

**The card system was never themed.** Each preset was a hand-written
`darkColorScheme(...)` that omitted the `surfaceContainer*` ramp. Compose then
filled those roles from the Material baseline, so every card, banner and divider
rendered in M3's default grey-purple no matter which theme you picked — the accent
changed, the surfaces did not. Each preset now derives its own five-step container
ramp from its own background and foreground, so a card is always *that theme's*
card.

**AMOLED Black is now the default**, and it is a proper pure-black theme rather
than a tinted dark one:

| Role | Value |
|---|---|
| background | `#000000` (true pixels-off) |
| card ramp | `#08080A → #0C0C0E → #131316 → #1A1A1E` |
| primary / secondary / tertiary | emerald `#4ADE80` / sky `#7DD3FC` / amber `#FBBF24` |
| outline / outlineVariant | `#2E2E33` / `#232327` |

The card steps are hand-placed greys instead of percentages of a tinted
background: on true black a derived ramp is either invisible or mud. The cold-start
window colour is now `#000000` too, so launch → first frame has no visible seam.

Your saved theme is kept; only new installs and the "no preference yet" path use
AMOLED. The picker lists the default first.

## No more old-version recommendations

Potato used to suggest **1.16.5** and Low suggested **1.20.1**. Getting dropped
into a build from years ago reads as "this launcher is broken", not as "this is
tuned for my phone" — the interface, the world generation and every screenshot
the player has seen online are 1.21.x.

| Tier | Suggested start |
|---|---|
| Potato | 1.21.1 |
| Low | 1.21.1 |
| Balanced | 1.21.4 |
| High | 1.21.4 |

Any version can still be chosen by hand from the full list, legacy ones included.
The performance work stays where it belongs — render distance, render scale,
heap and renderer.

## The FPS number the launcher stores was measured at the wrong time

The first-launch benchmark started sampling the moment a frame appeared. That
window covers the title screen, terrain generation and shader compilation, so the
stored "average FPS" was mostly load time — and that number drove both the
quality ladder and the renderer A/B test. A slow first launch could therefore
quietly hand the player a *worse* renderer or smaller render distance on the next
launch, which is exactly the shape of "it used to run much better" reports.

Now:

- measurement **waits for a world** (up to 3 minutes) and skips the first 8 s of
  chunk meshing;
- only in-world samples count (a menu opened mid-window no longer counts);
- fewer than 30 in-world samples ⇒ **nothing is written** — no ladder step, no
  renderer flip, no verdict. Better no data than poisoned data.

Also removed: a fullscreen `alpha(1f)` layer that Compose kept allocated over the
live game surface on every frame when no GUI was open. It is now only created
while a GUI actually dims the HUD.

## Still open, and what is needed to close it

Three reports from this round cannot be reproduced without the device, and I will
not pretend otherwise:

1. **~20 FPS in Potato** — the plan for Potato is 50% render scale, render
   distance 4, simulation distance 4, `maxFps` 260, VSync off. If the chip still
   reads 20 in-world, the bottleneck is downstream of those knobs (renderer path,
   missing Sodium, thermal throttling). The instance folder now contains the
   measured evidence: `benchmark/latest.json` (in-world average, renderer,
   version, scale) and `quality_ladder.txt`.
2. **1.20.1 crashed while loading** — 1.20.1 requires Java 17 and that mapping is
   correct, so the crash cause is in the log, not in the version gate. Crash files
   are written to `<instance>/crash-reports/`. Send the newest one and it can be
   classified (driver signal vs. OOM vs. missing library) instead of guessed.
3. **World generation is slow** — render distance 4 with simulation distance ≤ 4
   is already the cheapest honest configuration; below that the game rejects the
   value and uses 12. Remaining time is CPU-bound terrain generation on the
   device, and the fix is a faster version/loader combination, not a lower draw
   distance.

## Verification

Sandbox has no device and no display, so no screenshots. Evidence for this build:
the unit-test suite (new `ControlLayoutPresetTest`, a Potato/Low/High "no
suggestion older than 1.21.1" case, and an "AMOLED Black is the default and
listed first" case), `lintVitalRelease` and `assembleRelease` in CI.
