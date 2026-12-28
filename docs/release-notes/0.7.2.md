# Kryon Launcher v0.7.2 — Controls, Floating Keyboard, Iris/Sodium & Auto-Pause Fixes

## Keyboard & Dialogs
- **Unobstructed Top-Left Keyboard**: Moved the compact floating keyboard bar to the top-left corner so it no longer covers center Minecraft dialogs like **Edit Server Info** or **Create World**.
- **Reliable Auto-Open**: Tapping any Minecraft text field (Server Name, Server Address, Search) now re-opens the keyboard even when the cursor was already an I-beam.
- **Clean Done vs Enter**: In menus, tapping the green checkmark (`Done`) closes the keyboard without accidentally submitting/closing your Minecraft dialog; `Enter` and `Paste` work cleanly.

## Controls & HUD
- **Fixed D-Pad Sneak Toggle**: Fixed stale state inside the D-Pad gesture handler so tapping the center Sneak tile toggles crouch ON on first tap and OFF on second tap.
- **Normal Player Walk Speed**: Removed the accidental joystick rim auto-sprint lock so movement feels natural; sprint via the Sprint button or double-tap-forward mode.
- **Smart Mic Button**: The Voice/Mic HUD button is now hidden unless a voice-chat mod (`Simple Voice Chat` / `Plasmo Voice`) is actually installed and enabled.

## Performance, Mods & Auto-Pause
- **Iris + Sodium Exact Version Matching**: `ModInstallCoordinator` now installs the exact required Sodium version specified by Iris (`dep.versionId`), preventing Iris startup/version-mismatch errors.
- **Mid-End FPS Tuning**: Tuned `BALANCED` preset to `65%` render scale, `5` chunk render distance, `ao=false`, and `particles=minimal` for smoother, steadier frame rates on mobile GPUs.
- **Auto-Pause on Background**: Switching apps or pressing Home while in-world now automatically sends `Esc` to open Minecraft's Pause Menu and mutes background audio.
