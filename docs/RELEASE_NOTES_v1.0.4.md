# Kryon Launcher v1.0.4 — Boot-Screen Crash Fix

v1.0.3 crashed instantly on Start Game on a field unit (uncaught
exception on the main thread during the first draw of the loading
screen). This release fixes it.

## Crash fix

- The animated aurora backdrop recomposed a full-screen Canvas every
  frame while the JVM was booting. It is now a static backdrop (light
  wash + pixel grid) — same look, no per-frame draw work.
- The Minecraft bevel buttons no longer use raw canvas
  `clipPath`/`save`/`restore` inside the draw phase; they clip through
  a proper `clip()` modifier, and the speckle drawing is guarded
  against zero-size draws.
- The loading-screen progress shimmer fraction is clamped so it can
  never exceed the bar.

No other behavior changes. Installs over v1.0.3.
