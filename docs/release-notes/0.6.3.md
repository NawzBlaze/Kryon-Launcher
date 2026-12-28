# Kryon Launcher v0.6.3 — Bug Fix Release

Three priority bug fixes reported on v0.6.2, merged via PR #10.

## Fixed

### 1. App crashes are no longer silent
The `:game` process already wrote full crash reports, but the launcher process (Main Menu, Instances, Settings UI) had no uncaught-exception handler — any Compose/ViewModel exception closed the app with nothing to debug. The launcher process now installs a global crash handler that writes a full report (device info, thread name, exception chain) into `crashes/launcher_<timestamp>.txt`, which shows up in the existing Crash Report dialog with Copy/Share actions. The last 10 reports are kept, and the handler always chains to the previous handler.

### 2. Keyboard button no longer types a stray "T" in menus
The HUD keyboard button used to send an unconditional T keypress. In GUI screens (server address field, signs, world names) the stray key got typed into the focused text field instead of opening the Android keyboard. Now:

- **In-world (grabbed):** T opens Minecraft chat, as before.
- **In menus (ungrabbed):** the button only toggles the Android IME overlay — so joining a server now reliably brings up the keyboard without corrupting the address field.

### 3. Audio failure diagnostics (no-sound investigation)
Silent game audio could not be reproduced locally, so v0.6.3 detects the cause on-device instead. JVM log output is matched against four OpenAL/sound-engine failure patterns (OpenAL library load failure, OpenAL device errors, audio-device open failures, sound engine shutdown). On a match:

- an amber **Audio** warning chip appears in the HUD (top-left, under the status chip), and
- an `Audio diagnostics:` line is appended to any crash report from that session.

If the game stays silent, first check media volume; if it persists, share `latest_kryon.log` — the diagnostics line names the failing subsystem.

## Full changelog
- fix(launcher): capture launcher-process crashes into the crash dialog (#10)
- fix(game): context-aware keyboard button + OpenAL audio diagnostics (#10)
- chore(patches): remove redundant GameActivity patch file (#10)
