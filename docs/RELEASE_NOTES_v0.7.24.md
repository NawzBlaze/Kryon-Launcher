# Kryon Launcher v0.7.24 — Clean Screen: PVP Controls Preset Retired

Field feedback on v0.7.23: the screen should stay as empty as possible for the
best game experience, and the left-side controls system was not what was
wanted. Both are removed:

- **PVP controls preset retired entirely** — no more automatic left-hand swap
  or button resizing, no toggle, no launcher plumbing. Control layout is
  always the user's own again.
- **Keystrokes/CPS overlay off by default** — a one-time cleanup reverts the
  preset (leftHanded, attack/place scales) and clears the PVP HUD flag on
  first load, so the WASD/SPACE/LMB block stops stealing screen space on
  upgrade. The PVP card keeps an explicit HUD switch if it's ever wanted back.
- **Unchanged**: PVP Mode master switch, hold+tap smart aim, aim sensitivity,
  PVP pack, and the redesigned Quick Actions menu all stay.

Ship notes: Android 8.0+ (minSdk 26), tests + assembleDebug green in CI.
