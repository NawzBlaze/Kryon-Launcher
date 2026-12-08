# Kryon Launcher v0.6.8 — HUD Customization, FPS Counter & Stability Fixes

## Highlights
- **Per-button HUD customization**: every control (joystick, jump, crouch, use, attack, offhand, sprint, extra key) now has its own position, size (50–160%) and opacity (10–100%), plus show/hide. A new **Minimal** preset hides secondary buttons for a cleaner, easier-to-play HUD.
- **Custom Key button (voice chat)**: a new extra HUD button sends a configurable key (default `V` for Simple Voice Chat), pickable from the Customize HUD panel.
- **Live FPS counter**: toggle it from the in-game Menu or the Customize HUD panel; the chip shows the real frame rate from the native engine counter, and the setting is saved with your layout.
- **Two-finger scroll in game menus**: server lists, settings, inventory and resource packs now scroll with a two-finger drag, and finishing a scroll never turns into a stray tap.

## Keyboard & text fields
- Fixed mid-field edits scrambling server addresses: text is now diffed with a common prefix **and** suffix before backspaces/characters are forwarded.
- **Clear** now really clears the focused field, including text typed before the keyboard bar was opened.
- Hardware keyboard keys reach the focused text field while the keyboard bar is open instead of being consumed by the game.

## Stability & performance
- Mod enable/disable runs under the shared operation lock: no half-toggled mods, and the switch gives feedback instead of dying during installs.
- Account and skin mutations (Keystore crypto + disk writes) moved off the main thread, avoiding ANRs on low-RAM devices.
- Stale Modrinth search responses can no longer overwrite newer results.
- Crash recovery is single-flight, never reports a still-running game as crashed, and tolerates files disappearing underneath it.
- `GameActivity` keeps HUD state across font-scale, color-mode and touchscreen configuration changes.

## Security & correctness
- Tar hard links are now charged against the archive extraction budget (archive-bomb protection).
- Authentication servers must use HTTPS before credentials are sent.
- Instance ids read from disk metadata are validated before being used as paths.
- The skin catalog is written atomically, and a corrupt catalog is backed up instead of silently discarded.
- Version ordering fixed for 1.21.5+ releases and future minors.
- Offline manifest/Fabric caches are only rewritten after the network response parsed successfully.

## Notes
- Verified locally with the full unit-test suite, `lintVitalRelease` and the minified release build.
