# Kryon Launcher v1.3.4 — you can swim again, and your storage is back

Field report, verbatim in spirit: *"game mein ab bhi problems hai like tum swimming nahi
kar paa rahe"*. That one sentence pointed at a bug that made three separate controls feel
broken, and it was not a Minecraft problem at all.

**In this release**

- **Holds hold.** Jump/Sprint/Sneak no longer release under your thumb — swimming, sprinting
  and diving work again, and a key can never stick down after you leave the game.
- **Backups cannot eat a world any more**, and a restore that fails rolls your world back
  instead of parking the only copy on disk. `level.dat` is never replaced by an unverified file.
- **You can see and reclaim your storage.** Settings → Storage shows each profile's size and
  frees the junk (old backups, crash dumps, old reports, rotated logs) — and never touches
  saves, mods, configs or packs.
- **Back up one world**, not all of them — the picker lists your worlds, newest first.
- **`.mrpack` import builds the profile the pack asks for** instead of dumping mods into
  whichever profile was selected.
- **Less work on the frame thread**: log lines coalesce, on-resume scans run on IO, sliders
  no longer fsync per step, and the boot screen's progress is a tested model.

## 1. Holding a button now actually holds it

Holding is how you swim: hold **Jump** to rise, hold **Sprint** to swim fast, hold
**Sneak** to dive. All three released themselves mid-hold — the key went down, then up
again under your thumb, so the player bobbed at the surface and sank back.

| What you did | What the launcher did | What the game did |
|---|---|---|
| Hold Jump in water | sent key-down, then cancelled it a moment later | one weak hop, then nothing |
| Hold Sprint in water | same | walk speed, never a swim |
| Slide your thumb slightly on the button | released immediately | stopped sprinting / sneaking mid-swing |

The cause: every HUD button waited for a release with `waitForUpOrCancellation()`, which
treats *sliding off the button* and *any other handler consuming the event* as a release.
The camera-look gesture underneath started on **every** finger, not only unclaimed ones,
so the same thumb both held the button and dragged the camera — and the drag cancelled the
button's hold. A tap on land still worked, which is exactly why this survived so long.

Now a control claims the finger that pressed it (`HudGestures.kt`), keeps it until that
finger lifts, and the look gesture only starts on a finger no control claimed. Holding
Sneak underwater finally makes you descend; holding Sprint makes you swim.

## 2. Keys can no longer be left "stuck down"

Pause, Home, focus loss and exit all released held keys — but the game screen's teardown
did not, so a finger on Jump during a teardown could leave the key down inside the game
with nothing left to send the release. The player then "walks on their own". Fixed.

## 3. Leaving a world no longer freezes for four seconds

Exit finished the activity, asked the JVM to shut down gracefully, and then slept **four
seconds on the main thread** before the hard kill. With "reopen the launcher" enabled the
launcher appeared underneath a still-frozen game process. Both halves now run on their own
threads: the graceful exit gets its four seconds, the UI thread gets none of it.

## 4. The touch HUD now uses the same GUI scale the game is drawing at

The overlay carried its own copy of Minecraft's `Window#calculateScale`. It had no upper
bound, while the game's own option stops at 4 — on a 3840×2160 panel the HUD computed **9**
and laid every button out at a density the game never used. The maths now lives next to the
GUI-scale resolver that already owned it, capped at the game's real maximum, and is covered
by tests.

## 5. Fewer things happen on the frame thread

None of this changes how the game looks; all of it removes work from the thread that draws
the HUD, which is the thread a phone runs out of first.

| Was | Now |
|---|---|
| every JVM log line = one UI-thread post (a mod failing in a loop = thousands per second) | lines are batched: one hand-over per batch, buffer bounded, order kept |
| the world-join check lowercased every log line and compiled a regex when it matched | case-insensitive matching, regex precompiled once |
| dragging the sensitivity or keyboard-size slider wrote + `fsync`ed the layout file **per step** | value updates instantly, the file is written once the drag stops (and on pause, so nothing is lost) |
| every JVM log line mirrored into logcat, forever | first 2 000 lines mirrored, then one closing note — `latest_kryon.log` still has every line |
| coming back from a session scanned the mods folder twice and read three files **on the main thread** | done on the IO dispatcher, one scan for both cards |
| repairing mod issues walked the mods folder once per file it was fixing (N + 3 scans) | two scans, whatever N is |

No frame rate is claimed for any of this. What is claimed is that the work is gone: fewer
heap allocations per log line, fewer posts to the UI thread, no `fsync` inside a gesture.

## 6. Importing a `.mrpack` file now builds the profile that fits it

It used to install the pack into **whichever profile was selected**, then warn you if that
profile's loader was wrong. The pack's mods landed in someone's vanilla world profile, and
the fix was "go make a Fabric profile and import it again" — a dead end wearing a feature's
clothes.

Now the pack's own `modrinth.index.json` decides: its Minecraft version becomes the new
profile's version, its loader becomes the profile's loader, and the pack installs into that.
Importing twice gives you two profiles (`Cobbleverse`, `Cobbleverse (2)`) instead of a
refusal, and a pack this launcher cannot run (Forge/NeoForge/Quilt) fails **before** a single
file is written, with the loader it needs named. The Mod packs section no longer requires a
profile to be selected first, and its buttons say what they do: *Browse mod packs*, *Create a
profile*, *Import a pack file (.mrpack)*.

## 7. A backup can no longer eat a world

Three data-safety holes, all in the code that is supposed to be the last line of defence:

| Hole | What could happen |
|---|---|
| backups were written straight to their final file name | a crash or full disk mid-write left a truncated `.zip` that looked like a real backup — and restoring it replaced the live world with half a world |
| restore never checked that the archive contained anything | an empty or truncated archive "restored" by replacing every world with nothing |
| backup archives carried no record of what they held | a single-world backup would have been restored as if it were an all-worlds one: its files dropped into `saves/` and every other world deleted |

Now: a backup is written to a temporary file, read back, and only then moved into place with
an atomic rename (a backup that cannot be verified is not a backup); restore refuses an
archive with no files and leaves the live saves untouched; and every new backup starts with a
`kryon-backup.json` manifest naming its kind (and the world, for single-world backups), so a
single-world restore replaces **only that world's folder**. Older backups without a manifest
are still restorable — they are treated as all-worlds, which is all this launcher ever made —
and a failed restore now tells you why instead of saying "restore failed".

## 8. A control that did nothing, removed

Settings had a **Dynamic Resolution** switch. It saved a setting, showed a confirmation, and
changed nothing: the launch path pins dynamic resolution off by design — every resize of the
render surface also resized Minecraft's inventories and menus, so one resolution is held for
the whole session. Its own description said "Off since 1.0.11" while the switch rendered as
on. It is gone; the render-scale slider is the real lever and now says so in one sentence.

Settings also stopped speaking engine at the player: **"Profile Max Heap (-Xmx): 1024 MB"** is
now **"Memory for Minecraft: 1024 MB"**, with one line on what more memory buys, what it
costs, and the safe ceiling for this device.

A modpack's pinned loader version is no longer dropped on import: the profile records the
`fabric-loader` build the pack was tested against (the launch path still resolves its own for
now, and the audit says so rather than pretending otherwise).

## 9. Less code, and none of it earning its place

Deleted: the entire unused native input path (256-slot C ring buffer + three JNI exports,
110 lines that could never run), an unused enum, an unreferenced composable, a per-button
label flag no caller ever set, a stage-icon table no layout ever drew, six unused key
constants, 33 unused imports and two orphaned doc blocks.

And `libkryon_bridge.so` itself: 519 lines of C down to 127. Everything deleted had zero
callers — a second hand-rolled JVM launcher, an EGL surface prober, RAM/CPU/version
getters, an env setter and a native-log pipe that was never started. The one thing left is
the part that is actually used: pinning Minecraft's main thread to the SoC's big cluster.

## 10. The boot screen's progress is now a tested model, not string matching in a UI file

The boot bar decided which stage it was in by substring-matching the English stage text
that `GameActivity` produces. Nothing tested that pair, so rewording one message would have
frozen the bar at "Preparing runtime" on a screen people stare at for minutes. That mapping
now lives in `:core:runtime` as `BootProgress`, with a test that lists the exact messages
the activity emits, verbatim.

## 11. You can finally see — and reclaim — the space a profile uses

Nothing in the launcher ever told you how big a profile was, and nothing ever cleaned up after
it. A modded profile quietly grows: world backups (kept ten deep), `hs_err_pid*.log` dumps from
killed JVMs, crash reports, rotated logs, and leftovers from a restore that was interrupted.
On a phone with 40 GB, that is the difference between playing and not.

**Settings → Storage** now shows the active profile's footprint, every other profile's size,
and one **Free up space** button. What it removes is deliberately boring and listed in the app:
backups beyond the newest two, crash dumps, old crash reports, old rotated logs, and restore
leftovers. What it never touches: `saves/`, `mods/`, `config/`, resource packs, shader packs,
datapacks and `kryon.json`. Afterwards the banner says exactly what went — "Freed 412 MB (37
files) — old backups (398 MB), crash dumps (14 MB)" — or "Already tidy — nothing to remove."

The rules live in `StorageCleaner` in `:core:instances` with 9 tests, including one that a
`../..` instance id is refused outright. One of those tests came from a real hole found while
writing it: a restore that fails halfway leaves the player's world parked in `.worlds-old`, and
a cleanup that deletes "restore leftovers" would have deleted the only copy. That folder is now
removed only once its world is back in `saves/` with its `level.dat` — and the restore itself
rolls back properly for single-world backups, which it did not before.

## 12. Back up one world, not all of them

Backups have been able to hold a single world since the last release, but no screen could pick
one, so protecting a 3 GB survival world also copied every throwaway test world with it.
**Settings → Worlds → Back up one world** lists the profile's worlds, newest first, and backs
up just the one you tap. Restores know which kind they are restoring, so a single-world backup
still replaces only that world.

## Verification, stated honestly

| Suite | Result |
|---|---|
| `core:model` (15 classes) | 108 passed, 0 failed, including 4 for `HudLabel` and 6 for `ProfileNaming` |
| `core:instances` (`LevelDatCheatsTest`) | 10 passed, 0 failed |
| `core:runtime` (`AbiUtilsTest`, `BootProgressTest`, `UiLogCoalescerTest`, `WorldJoinDetectorTest`) | 28 passed, 0 failed |
| `core:instances` (`WorldBackupManagerTest`) | 12 passed, 0 failed (8 new: atomicity, empty/truncated archives, single-world restore, legacy zips) |
| `core:performance` (GUI-scale suites, incl. 5 new) | 15 passed, 0 failed |
| `core:instances` (`StorageCleanerTest`, new) | 9 passed, 0 failed (keeps the newest backups, dumps, reports and logs; never touches saves/mods/config; refuses a traversal id) |

A combined run of the ten test classes covering this release — **65 passed, 0 failed**.

Then the real gate: **CI green on the whole project** — `./gradlew test` (every module),
`assembleDebug`, `assembleRelease` and the advisory lint, 7m35s on PR #139.

That run — plus a local harness rebuilt to behave like JUnit — caught **six tests that only
passed inside this sandbox**, because the harness reused one test instance per class and
counted a thrown exception as a pass. Six? The audit's "What CI caught that the local harness
did not" table lists each one: three backup tests, one writer test, a log-coalescer bound and
a GUI-scale expectation. All six are fixed, and nothing in these notes claims a test that CI
has not seen pass.

This sandbox has no Android SDK or Compose artifacts, so every touched UI file was
syntax-gated with `kotlinc` and read line by line there; the CI run above is what actually
compiled the `app` module end to end. No FPS
number is claimed anywhere in this release: the only real frame-rate figures are the ones
`session_perf.txt` writes on your device. The vivo v2031 report is still open and still
needs that file plus the session's Share text.
