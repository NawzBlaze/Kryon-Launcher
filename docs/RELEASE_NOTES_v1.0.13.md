# Kryon Launcher v1.0.13 — The HUD editor gets out of the way

## The panel covered the controls it edits

The Customize HUD sheet was anchored to the top and could take **55% of the
screen**, so the top bar, jump/attack cluster and half the buttons were behind
it — you could not see what you were positioning.

- It is now a **bottom sheet**, capped at 42% of the screen. The top of the
  screen always belongs to the HUD.
- The **Hide** pill collapses it to its header, so positioning elements leaves
  the whole screen free; **Show** brings the controls back.

## The sliders looked broken

They were Material3 `Slider`s drawn inside the game overlay, so they picked up
Material's own purple track and white thumb over an ink panel — inconsistent
with every other control in the HUD.

They are now drawn by hand: a 34 dp touch strip, a 10 dp track, an emerald
fill, a white thumb with a mint halo, and a monospaced value readout. Nothing
in the panel can inherit a theme colour any more.

Drags also read their callback through `rememberUpdatedState`, so a drag can
never write a stale layout snapshot.

## Unchanged

Everything from 1.0.10–1.0.12: dependency repair that never blocks Play, crash
reports that explain themselves, one render/GUI scale per session, and the
loading screen rebuilt to the reference.
