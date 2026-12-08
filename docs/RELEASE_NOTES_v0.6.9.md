# Kryon Launcher v0.6.9 — Touch Accuracy, Inventory Scale & HUD Editor Fixes

## Controls & HUD
- **Tap accuracy fix**: taps now click where your finger goes down, not where it lifts. This fixes the "tapped the 5th inventory slot, the 4th activated" drift and makes tapping text fields (Add Server) far more reliable.
- **Customize HUD is scrollable** and no longer runs off-screen in landscape, with a direct selector chip for every control - including buttons currently hidden from the HUD.
- **Cleaner default HUD**: Offhand and the mic/extra-key button now start hidden; enable them in Customize HUD when you need them. The duplicate Offhand icon was removed from the quick bar.
- **Extra Key button** (default `V`, for Simple Voice Chat) stays available and fully customizable.
- **FPS counter** with a launcher-side toggle, and **two-finger scroll** in game menus.

## Settings that actually work
- **Inventory / GUI Scale** per instance: Auto, Small, Normal, Large, Huge.
- **Render Distance** is now applied on launch (it was previously stored but never used), together with a sane simulation distance.

## Keyboard
- The game surface now resizes above the keyboard (`adjustResize`) instead of being covered.
- Hardware keys edit the focused text field while the keyboard bar is open.
- Mid-field edits no longer scramble server addresses, and Clear truly clears the field.

## Diagnostics
- New `BOOT[+1234ms] …` startup timeline in logcat and `latest_kryon.log`, so slow launches can be attributed to a specific stage instead of guessed at.

## Notes
- Verified with the full unit-test suite, `lintVitalRelease` and the minified release build.
- Touch behavior should be smoke-tested on your device; report anything that still drifts.
