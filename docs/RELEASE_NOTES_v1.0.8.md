# Kryon Launcher v1.0.8 — Steady FPS + a GUI that stays put

Three things you reported, fixed at the cause.

## "Inventory looks small when I enter a world, then grows back"

Kryon renders into a scaled surface (50-70% of your screen) for FPS, and
Minecraft was computing its GUI scale from **that** window instead of your
real screen. At 55% of a 720x1600 panel the game saw a 396x880 window and
picked GUI 1 instead of 2 — then picked again after every dynamic-resolution
step, so the interface kept changing size mid-session.

Kryon now writes an explicit GUI scale resolved from the physical panel. The
inventory is the same size at 35% render scale and at 100%, before and after
every DRS step. Auto in Settings still means auto — it is just computed
correctly now.

## "20 FPS for the first few minutes, then 60-100"

Simulation distance had a 5-chunk floor, so every low profile simulated
**more** chunks than it drew (render distance 4 → simulate 5). The integrated
server generated, lit and ticked a ring of terrain you could never see — on a
1.6 GHz chip, during exactly the minutes after you enter a world. That was
the warm-up stall.

- Simulation distance now never exceeds render distance (floor 3).
- Chunk writes are asynchronous on Potato/Low, so terrain generation does not
  hitch on storage.
- Dynamic resolution waits 6 seconds after a world loads (was 1.5) and skips
  the first 4 gameplay samples instead of 2, so terrain generation can no
  longer drag your render scale to the floor and leave it there.

## "FPS hard-drops 70 → 30 when I move"

The Sodium profile was writing `cpu_render_ahead_limit: 1`, which makes the
render thread wait for chunk uploads — cheap in a built-up world, and the
direct cause of those collapses when walking into new terrain. Back to
Sodium's own value of 3, with chunk builder threads at half your cores
(4 on an 8-core chip instead of 2): enough to mesh terrain at a playable
rate, few enough to keep the big core free for the game tick.

## Also in this build

- Play screen shows your **measured** FPS (average, worst second, 95th,
  stutter seconds) with a sparkline and one concrete next step.
- Theme fix: cards and dividers follow every theme instead of falling back to
  Material grey (most visible on AMOLED).
- Peak FPS pacing (uncapped, VSync off) and the Unisoc T606 renderer prior
  from v1.0.6/v1.0.7.

## What to expect on a V2031-class phone

Steady state with Sodium installed: 45-60 FPS in open terrain, 60-100 where
the chip has headroom, and a much shorter warm-up after entering a world. The
first 30-60 seconds still run slower than the rest — that is terrain
generation on a 1.6 GHz CPU, and no launcher setting removes it.
