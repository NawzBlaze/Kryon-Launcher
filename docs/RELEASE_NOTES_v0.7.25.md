# Kryon Launcher v0.7.25 — Sharper Picture, Ignored Settings Fixed, Quick Menu Fits

A comparison with ZalithLauncher2 and with the game's own option parsing turned
up settings that lowered picture quality or FPS without anyone choosing them.
The causes are verified from source; FPS numbers still need device runs
(`docs/BENCHMARK_LOG.md`).

## Picture and performance

- **Resolution no longer drops on the title screen.** Dynamic Resolution counted
  Minecraft's 60 FPS menu cap, and the 30 FPS idle cap on 26.x, as lag. It
  lowered the render scale and saved it for the next launch. It now measures
  gameplay only, and scales saved by the old logic are reset once.
- **FSR1 is off.** It ran whenever render scale was below 100 % and added GPU
  work without adding detail in the bundled renderer.
- **Settings that were not taking effect now do:** low simulation distances
  (the game ran 12), render distance on new profiles (6 instead of 4), clouds on
  1.16–1.18, and the leaves, weather and vignette presets on 1.21.11+.
- **26.2+ renders with OpenGL** through your profile's renderer instead of trying
  Vulkan first. You can still pick Vulkan in Video Settings.
- **Highest refresh rate** is requested from the screen, and the app is declared
  as a game. Some phones still hold 60.
- **MobileGlues config** now uses values the renderer actually reads.

## In-game

- Quick Actions fits landscape screens, is no longer see-through, and closes on
  an outside tap.
- The game draws beside the camera cutout instead of leaving a black strip.
- No false "Launch config file not found" crash report after Android closes the
  game in the background.
- Garbled punctuation in status messages is fixed.

## After updating

- Existing profiles keep their saved render distance. Apply a performance preset
  or set it to 4.
- Check that the first and last hotbar slots respond in both landscape
  directions.

Ship notes: Android 8.0+ (minSdk 26), installs over v0.7.24, tests +
assembleDebug green in CI.
