# Kryon Launcher v1.0.15 — A silent exit can no longer hide

## "No error came, it just exited"

The launcher already recovered a game session that died before it rendered —
but it trusted the process table to decide whether the session was really
dead, and when it did recover one it saved a raw dump that never reached you.

- A launch checkpoint older than **10 minutes** now counts as a dead session
  whatever the process table says: a boot stage takes seconds, so a checkpoint
  that survives that long means the game process is gone while Android still
  lists a zombie `:game`.
- The recovered report now **leads with a classified cause** — mod dependency,
  mod conflict, version mismatch, out of memory, renderer, native crash, or an
  honest "unknown" — instead of a wall of log.
- The launcher raises a banner naming the profile, the renderer that was in
  use, and that the next Play tries a **different renderer** automatically.

So a failure now always leaves three traces: a report file, a classified
sentence, and something visible on the Play screen.

## Next: version coverage (in progress, not in this release)

**1.13 → 26.x** runs today. The plan for the rest, in order:

1. **A1** Java 8 runtime auto-install, legacy launch arguments, legacy
   `options.txt` keys, and `isSupported` opened to 1.7.10.
2. **A2** the real blocker — LWJGL 2 has **no official arm64 natives**, so a
   patched LWJGL 2 arm64 build has to be bundled and verified against
   NG-GL4ES (LWJGL 2 wants OpenGL 2.1). This decides whether 1.8.9 runs at all.
3. **A3** legacy mods: Forge for 1.12.2, Legacy Fabric for 1.8.9.

A2 is where the risk lives, so it gets a small proof first (create a LWJGL 2
`Display` on device) before the full plumbing.
