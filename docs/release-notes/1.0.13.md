# Kryon Launcher v1.0.13 — Failures surface, and the HUD editor gets out of the way

## "The game loads, then exits by itself, and no crash report appears"

The exit handler was working — it wrote the report and opened the console
drawer. But the drawer opens *behind* the HUD, so a failed launch read as a
silent close. That is exactly what it must never look like.

- **Exit before the first frame, or with a non-zero code / native signal** →
  a **"The game stopped"** dialog with the reason and a **View log** button
  straight into the log and crash report.
- **Exit code 0 without ever drawing a frame** → now reported too. That case
  used to leave no trace at all.
- Dismissing the dialog returns to the launcher, which keeps the report and
  attaches it to **Send report**.

To get a launch fixed quickly: let it fail → **View log** (or **Send report**).
The report carries the launch stage, renderer, JVM arguments, free RAM, the
last log lines, Minecraft's own crash file when one was written, and the
native page-size check.

## The HUD editor covered the controls it edits

The Customize HUD sheet was top-anchored and could take 55% of the screen, so
the top bar and the jump/attack cluster sat behind it.

- It is now a **bottom sheet** capped at 42% — the top of the screen always
  belongs to the HUD — and the **Hide** pill collapses it to its header while
  you drag elements.
- Its sliders were Material3 `Slider`s, so they drew purple/white Material
  defaults over the ink panel. They are drawn by hand now: 34 dp touch strip,
  10 dp track, emerald fill, white thumb with a mint halo, mono value. No theme
  colour can leak in, and drags read through `rememberUpdatedState` so they can
  never write a stale layout snapshot.

## Unchanged

Dependency repair that never blocks Play, crash reports that explain
themselves, one render/GUI scale per session, and the reference-matched
loading screen.
