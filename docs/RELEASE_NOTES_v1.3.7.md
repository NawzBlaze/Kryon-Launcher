# Kryon Launcher v1.3.7 — a "make it move" preset for 2 GB phones

Field ask 2026-12: *"Realme C1 jaise potato mobiles mein bhi 60 FPS mein chale"*.

Let us be straight about the hardware first. A Snapdragon 450 with 2 GB of RAM running
**Minecraft Java** through a GL translation layer is not going to hold 60 FPS with a normal
view distance — that is not a setting anyone can click away. But frame rate on that class of
device is dominated by two numbers the player *does* control, and both of them were still set
for a mid-range phone: the **render scale** and the **render distance**.

**In this release**

- **Max speed mode** (Settings → Performance check → *Apply max speed mode*): sets this
  profile to **35% render scale on a 2 GB device (40% otherwise) and 2 chunks** — the
  smallest world Minecraft accepts. It writes `options.txt` immediately (scale, GUI plan,
  view/simulation distance, `maxFps`, vsync), leaves the heap, renderer, mods and GUI scale
  alone, and the FPS cap **stays at your screen's rate**: the preset buys frames by cutting
  work, it never lowers a ceiling to look good.
- **Offered when it will help** — the Performance check card shows the button when the
  diagnosis finds the profile still heavier than the preset, and on any Potato/Low-tier
  profile that is rendering more than it. No measured session is required to use it.
- **Honest copy on the button**: it says what it changes, and that the frame rate you end up
  with is measured after you play, not promised before.

- **Reversible**: applying it remembers the profile's previous scale and view distance, and
  the card offers **Undo** for the rest of the session — a preset that changes three settings
  with no way back is a trap.
- **One place**: the two neighbouring performance headers are now a single *Performance*
  section with two cards, and the action lives inside the findings card as the answer to a
  finding rather than a floating button under a list of problems.

## What this actually does on a 2 GB phone

| Knob | Typical profile | Max speed mode |
|---|---|---|
| Render scale | 50–75% | **35%** (720p → ~252p) |
| Render distance | 4–6 chunks | **2 chunks** |
| Graphics / AO / clouds / particles | already fast | unchanged (fast) |
| Heap | 512–768 MB | unchanged |
| FPS cap | screen rate | screen rate |

Fill rate is what an entry GPU runs out of first, and 35% scale is roughly **a quarter of the
pixels** of 70%. Render distance is what the CPU runs out of: 2 chunks is a fraction of the
geometry of 6, and the simulation distance follows it down. That combination is the
difference between a world that crawls and a world that moves.

What it is not: a promise of 60. On this class of hardware the launcher measures each session
(`session_perf.txt`), shows it in the Performance check card, and reports it — it does not
invent a number.

## Everything from 1.3.6 is still here

- Frame cap: **Peak FPS** / **Match display** / **Uncapped** (opt-in).
- **Performance check**: what is actually costing frames — stale `maxFps`, missing Sodium,
  GL4ES on an ES 3.2 driver, heap, render distance, and a 60 Hz panel stated as the ceiling it
  is.
- **Performance feedback** you choose to send, with the exact payload shown first.

## Notes

- Switching profiles keeps each profile's own settings; max speed mode applies to the profile
  you are on when you tap it, and you can undo it with the Render Scale / Render Distance
  sliders a few lines above.
- A Realme C1-class device should pair this with **Minecraft 1.16.5** (the plan suggests it for
  Potato tier) and **GL4ES** — MobileGlues needs OpenGL ES 3.2, which that GPU does not report.
- Unit tests: the preset's numbers and its "already at max speed" rule, plus the diagnosis
  nudge, run in `core:performance`.
