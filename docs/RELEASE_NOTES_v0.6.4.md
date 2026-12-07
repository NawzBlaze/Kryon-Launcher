# Kryon Launcher v0.6.4 — Bridge Crash Fix & Native Hotbar Touch

Fixes for the two launch-blocking issues reported on v0.6.3, merged via PR #11.

## Fixed

### 1. "Native engine directory is not configured" crash before the first frame
`GameActivity` crashed with `UnsatisfiedLinkError` as soon as Compose laid out the
game surface, because the bridge static initializers load `libpojavexec.so` from
the engine directory stored in the pending-launch config — and a stale, corrupt,
or preview-only config left that value blank. Now:

- `GameActivity.onCreate` resolves the engine directory **before** Compose's first
  layout pass, falling back to `files/runtimes/native_engine` (the same path the
  renderer pack manager computes) when the config value is blank.
- The host bridge is loaded eagerly during `onCreate`, so a missing or corrupt
  engine pack now degrades to the "Engine load failed" console state with a full
  crash report instead of an uncatchable static-initializer crash.
- `CallbackBridge` / `ZLBridge` / `LoggerBridge` static initializers catch
  `UnsatisfiedLinkError`, log a warning, and fall back to direct gamepad buffers —
  the touch controls editor preview (which intentionally ships a blank engine
  path) can no longer be killed by its first layout pass.
- Boot-time diagnostics (engine path log, NATIVE ENGINE ERROR console line,
  OpenAL dlopen) use the resolved path, so stale configs can no longer silently
  skip the required OpenAL library load.

### 2. Launcher hotbar widget no longer covers Minecraft's own hotbar
The Bedrock-style 9-slot hotbar widget rendered on top of Minecraft's rendered
hotbar, hiding it and swallowing every touch in that strip. It is now **off by
default**:

- With the widget hidden, an invisible native-touch strip sits over the game's
  hotbar while the pointer is grabbed: taps press slots 1–9, horizontal swipes
  cycle slots. When the game releases the pointer (inventory, chests, menus) the
  strip detaches so every tap reaches the game as a native click.
- A **Show Bar / Hide Bar** HUD pill brings the widget back or hides it again;
  the choice persists in the control layout.
- A **Shrink / Enlarge** HUD pill cycles the control scale 1.0 → 0.8 → 0.6 → 1.0;
  also persisted.
- An **Open Inventory (E)** icon button joins the top-center cluster, so the
  inventory stays reachable without the hotbar widget.

## Known issue (mod-side, not a launcher bug)
JVM Exit 1 right after boot with Sodium installed is a Fabric dependency
conflict: Sodium Extra 0.9.7-beta.2+mc26.3 requires Sodium **0.9.4-beta.2**+mc26.3,
so running Sodium 0.9.4-beta.3+mc26.3 fails the dependency check. Fix it in the
instance's `mods` folder: replace the Sodium jar with 0.9.4-beta.2+mc26.3 (or
update Sodium Extra to a build that matches your Sodium version).

## Full changelog
- fix(bridge): make native engine load failures in `<clinit>` non-fatal
- feat(controls): add showHotbarWidget flag (default off) for native hotbar touch
- feat(game): native hotbar touch + engine-dir resolution before first frame (#11)
