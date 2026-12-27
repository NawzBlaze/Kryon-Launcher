# Kryon Launcher v1.3.1 — a HUD editor you can actually place, and controls that wait for the world

A small patch release, on purpose: from here the launcher steps `1.3.0 → 1.3.1 → 1.3.2`
rather than jumping minors, so each fix reaches you without waiting for a big drop.

## The HUD editor

- **The tools can be moved anywhere.** The editor used to be nailed to one screen
  edge, so it could sit exactly where your thumb needed to work. Grab the ribbed grip
  above the rail and drag the dock left or right; the inspector follows and flips to
  stay inboard of the nearest edge. It stays on screen when it opens, closes or the
  phone rotates.
- **Size and opacity are sliders now.** They were 5 % steppers: 22 taps to cross the
  size range and 18 more for opacity. Each is one drag end to end, quantised to 5 % so
  two controls matched by eye really are the same size. A ± row underneath still steps
  one notch at a time and **repeats while held**.
- **Placing a button now moves that button.** Two bugs sat behind "the buttons barely
  move":
  - The overlay's *empty-space* drag saw the same finger as the button's own drag, so
    both the touched control and the selected control moved, each by half the distance.
    The touch-down is now claimed by the control under the finger, and empty-space
    drags only fire on genuinely empty space.
  - With *snap to grid* on, every tiny delta was snapped back to the grid cell it came
    from, so a control sat still and then teleported a whole cell. Drags now accumulate
    the gesture and snap the result.
- **The nudge arrows work with the grid on.** A 1 dp nudge used to be snapped straight
  back; with snapping enabled a nudge is now one grid step, and one dp when it is off.
- **Dragging inside the editor no longer tugs at the game.** The dock's own background
  claims touches instead of passing them to the HUD underneath.

## Controls only exist in a world

The joystick used to appear as soon as the engine reported a pointer grab, which on
some ports happens at the **main menu** — a floating joystick over the title screen
looks unfinished and steals menu taps. The game's own log is now the primary signal
(`Preparing spawn area`, `Time elapsed:`, `Loaded N advancements`, `Joined the game`),
with the grab latch and a two-minute safety net kept so a version whose log we cannot
read still gets a HUD. Resource-reload lines like `Loaded 812 recipes` deliberately do
not count — those print on the title screen.

## "World is still loading" — said out loud

The first 30–90 seconds of a world are chunk generation, shader compilation and JIT
warmup, which is exactly when the frame rate is worst and exactly when you decide
whether the launcher is any good. A dismissible notice now says so, with a countdown,
and goes away by itself after a minute. No FPS claim is made in it — it says the game
is busy, not how fast it will be.

The launch timeline also gained a `WORLD_JOINED` phase, so the gap between "first
frame" (main menu) and "in a world" is measured separately from JVM startup. That is
the number needed to attack launch time honestly instead of guessing.

## What is verified, and what is not

- **Verified:** 192 JVM unit tests green, including 5 new ones for the world-join
  detector (join lines recognised, title-screen resource lines rejected, whole-log
  scan) and the existing launch-timeline tests. `:app` compiles in CI.
- **Not verified:** anything that needs a phone in hand — the editor's feel, the
  touch-drag fix under a real finger, and the notice's placement on a 720p panel.
  This sandbox has no Android device. Nothing here is an FPS or startup-time
  measurement.
- **Next patch (1.3.2), based on what this release makes measurable:** startup and
  world-entry timing from the new launch timeline, chunk-streaming budget per GPU
  class for high render distances, in-game menu touch, potato-mode GUI readability,
  and the skin page. Healthier to ship them as small steps than as one big drop.
