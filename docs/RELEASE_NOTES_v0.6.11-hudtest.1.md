# Kryon Launcher v0.6.11-hudtest.1 (TEST BUILD / PRE-RELEASE)

> This is an installable test build from the `perf/hud-pass-2026-12` branch.
> It is NOT a stable release and is not merged to `main`.

## Please test

- **Tap-to-attack**: in survival, a short still tap breaks/swings once; dragging to look never swings.
- **HUD geometry**: default button placement (joystick, jump, attack, use, crouch) - no overlaps, big enough touch targets, reachable thumb positions; try left-handed mode.
- **HUD editor**: the Customize HUD panel scrolls, the button selector chips work (including hidden buttons), per-button size/opacity/visibility, Minimal preset.
- **Live render scale**: in-game HUD menu -> Render scale `-`/`+` changes the image immediately (no black frame); test on GL4ES and MobileGlues.
- **Keyboard injection**: tap a server address field, type an IP with the floating keyboard bar, join; try Send / Paste / Clear; test one Devanagari or Cyrillic string in chat.
- **CDS / launch cache**: Settings -> "Speed up launch", play once, exit; the launch cache should be built after exit (check the status text). The benefit is expected but unmeasured.
- **FPS counter**: HUD menu -> FPS Counter, and check the value in-game.
- **Two-finger scroll** in the server list / inventory.
- **Haptics**: press buttons, lock crouch, change hotbar slots.

## Known limits

- Tested by the build gates only (`test`, `lintVitalRelease`, minified release build); not yet on a real device.
- If anything regresses, report it with `latest_kryon.log` and the `BOOT[+Nms]` lines.
