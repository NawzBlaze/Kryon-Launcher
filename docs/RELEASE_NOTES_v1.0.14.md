# Kryon Launcher v1.0.14 — A failed launch tells you why

## "The game loads, then exits by itself, and no crash report appears"

The exit handler was running — it wrote the report and opened the console
drawer. But the drawer opens *behind* the HUD, and if it was dismissed or the
screen had already changed, the launch looked like a silent close. That is
exactly what a failed launch must never look like.

Now:

- **Exit before the first frame, or with a non-zero code / native signal** →
  a **"The game stopped"** dialog with the reason and a **View log** button
  straight into the log and crash report.
- **Exit code 0 without ever drawing a frame** → also reported. That case used
  to leave no trace at all.
- Dismissing the dialog returns to the launcher, which keeps the report and
  attaches it to **Send report**.

## How to get help with a failure

1. Let the launch fail.
2. Tap **View log** in the dialog (or **Send report** from the launcher).
3. The report contains the launch stage, the renderer, the JVM arguments, the
   device's free RAM, the last log lines, Minecraft's own crash file when it
   wrote one, and the native page-size check.

## Unchanged

Everything from 1.0.10–1.0.13: dependency repair that never blocks Play, crash
reports that explain themselves, one render/GUI scale per session, the
reference-matched loading screen, and the HUD editor bottom sheet.
