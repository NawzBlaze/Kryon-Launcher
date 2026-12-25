# Kryon Launcher v1.0.9 — New boot screen + mod health checks

## The loading screen, rebuilt

The JVM boot screen now has the motion it was missing, without the crash
history that came with animated canvases:

- The Kryon logo sits inside a **revolving orbit ring** (a sweep-gradient
  ring rotating around it) with a breathing halo behind — the "spinner"
  look, done as a hardware layer transform so it costs almost nothing
  while the JVM is loading a whole game underneath.
- **A phase header**: the current stage in letterspaced caps, the launch's
  own live stage line under it, and the seconds actually spent in that
  stage. No invented percentages, no fake ETA.
- **Stage checklist**: completed stages fill emerald with a check, the
  active stage is a real indeterminate indicator, pending stages stay
  hollow with their number.
- Progress bar still fills only for *completed* stages; the active one
  shows a sweeping highlight.
- Live output now cross-fades between log tails instead of swapping hard.
- `View logs` and `Cancel` are unchanged and always reachable.

## Mod health: the crash you would have hit, before you hit it

New scan of the profile's mods folder, shown as one compact card on the Play
screen (and nothing at all when the folder is healthy):

- **Two versions of the same mod** — the classic startup crash. Kryon ranks
  them by version and can disable the older duplicates in one tap.
- **OptiFine beside Sodium** — guaranteed crash; OptiFine alone blocks the
  biggest FPS win on Android.
- **Iris without Sodium** — cannot start.
- **Forge/NeoForge jar in a Fabric profile** — silently ignored today.
- **Fabric API missing** with two or more mods installed.
- **Sodium installed but disabled**, or mods switched off — the real reason
  FPS sits at pre-Sodium levels.

## Also

- Performance card (measured FPS + one next step) from v1.0.8.
- Theme tonal surfaces fixed so cards follow every preset.
- Steady-FPS work from v1.0.8: simulation distance capped at render
  distance, async chunk writes, corrected Sodium thread profile.
