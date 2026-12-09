# Kryon Launcher v0.6.10 — Smarter HUD, Floating Keyboard & Safer Shutdown

## Controls & HUD
- **Buttons only when you need them**: movement and action pads now hide automatically in menus
  (inventory, chat, server list) and appear in-world. Edit mode still shows everything.
- **Floating keyboard bar**: drag it anywhere with the handle, and it is narrower (62%) so the
  game stays visible while typing.
- **Keyboard auto-open**: the keyboard bar opens by itself when you focus a text field
  (driven by Minecraft's I-beam cursor). Closing it does not instantly reopen it.
- **Minimal quick bar**: the top bar is now just Back/Pause; F5, Inventory, Drop and the
  keyboard moved into the labelled HUD menu.
- **Bigger touch targets** for jump, attack, use, crouch, offhand, sprint and the joystick.
- Removed the duplicate Offhand icon and the dead "Reduced launcher animations" toggle.

## Accounts & servers
- **Session check before launch**: if an Ely.by/custom-auth token has expired, Play now shows a
  clear "sign in again" message instead of booting for a minute and failing with
  "invalid session" at the server.
- Note: an offline account joining an online-mode server will still be rejected by that server.

## Stability
- Exiting the game now requests a graceful JVM shutdown (shutdown hooks can save state)
  before any forced kill.
- JVM boot aborts cleanly if the game surface disappears while it is starting.
- A cancelled touch gesture can no longer leave the attack button stuck down.
- The JVM log listener is released and the crash handler restored when the game Activity is destroyed.
- Crash dialog can be closed while keeping the logs ("Keep & Close").

## Security
- The Zalith native engine APK is verified against pinned SHA-256 hashes per ABI before
  extraction and execution.

## Notes
- Verified with the full unit-test suite, `lintVitalRelease` and the minified release build.
