# Kryon Launcher v1.0.2 — Full-Screen, Steady FPS & Premium HUD

Follow-up to 1.0.1, driven by on-device field reports: a grey strip on
the left edge in landscape, FPS swinging 46–160, a HUD editor that
looked broken, and a keyboard that did not feel finished.

## Full screen

- GameActivity is now truly edge-to-edge (`setDecorFitsSystemWindows`
  off, black decor background), so the game surface reaches the panel
  edge in landscape instead of stopping at the status-bar inset.

## Steady FPS

- `maxFps` is now paced to the panel's actual refresh rate (60/90/120
  Hz, probed from the display) instead of uncapped 260 in every tier.
  Frame cadence is steady instead of bursting and dropping every
  second.
- Tier order fixed: Potato was 75% (above Low's 55%). Tiers are now
  monotonic — Potato 50%, Low 55%, Balanced 65%, High 100%.
- The Adaptive Engine card reports the paced Hz target instead of
  "Uncapped".

## Loading screen

- The boot screen is an honest stage checklist (Preparing runtime →
  Starting Java → Launching Minecraft → First frame) mapped from live
  launch stages, with a real elapsed timer, a progress bar that only
  advances on real stage completion, and rotating real-feature tips.
  The invented 35-second ETA and gear emoji are gone.

## HUD, keyboard & controls

- HUD editor is opaque and stacked above the controls (game buttons
  no longer bleed through it), with one slider per row, a nudge pad
  with live offsets, and a taller panel.
- Look sensitivity in the quick menu is a continuous line slider
  (0.1–5.0×), replacing the Slower/Faster buttons.
- Built-in keyboard rebuilt on standard QWERTY geometry, with press
  feedback on every key, a size slider row, and a built-in-keyboard
  icon button in the chat bar.
- Control buttons use full-word labels (Attack, Use, Jump, …) and
  meaningful icons (hammer for Attack/Mine, hand for Use/Place).
- Tier chips on the Play screen show scale and FPS on separate lines
  instead of truncating.

No FPS claims are made in these notes — measure on your device with
the in-game FPS chip (see `docs/BENCHMARK_LOG.md`).
