# Kryon Launcher v0.7.24 — PVP Feature Removed Completely

Field decision: the PVP feature goes away entirely and the screen stays as
empty as possible for the best game experience.

- **Everything PVP is gone**: the Play-screen PVP card (master switch, smart
  aim, HUD, aim sensitivity, pack button), the hold+tap smart-aim engine, the
  PVP launch-config plumbing, the keystrokes/CPS overlay, and all related
  settings. Touch controls are back to pure Bedrock parity (tap = place,
  hold = mine).
- **One-time cleanup on first load**: wherever the retired controls preset had
  flipped the layout (left-hand swap, 1.2× attack/place scales), it is reverted
  once and the marker clears itself — layouts are the user's own again.
- **Model fields dropped** (`pvpMode`, `pvpSmartAim`, `pvpControlsPreset`,
  `showPvpHud`): old instance/layout files decode cleanly (unknown keys are
  ignored) and the legacy keys disappear on the next save.
- **Unchanged**: performance work (thread priority, scheduler hints, Mali
  timer queries, shader cache), renderer routing, the redesigned Quick
  Actions menu, and every standing quality rule.

## Mod packs section reworked — download and install, no suggestions

- **Curated pack suggestions removed** — the launcher no longer proposes or
  auto-installs packs of its own (catalog and Apply flow are gone).
- The section is a plain hub now: **Browse modpacks to download** (opens
  Discover on the Modrinth modpacks tab — installing a pack creates the
  pack's own profile), **Install client (new profile)** (the existing
  version picker), and **Import .mrpack file...** for local packs.

Ship notes: Android 8.0+ (minSdk 26), tests + assembleDebug green in CI.
