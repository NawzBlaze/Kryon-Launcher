# Open Verifications (Gate H)

> Device-, GPU-, network- or human-judgement checks that the coding agent cannot run.
> Each line: what, why, exact command, expected observation. Fill the result when a human runs it.
> Nothing here blocks code work; see the gate policy in the project brief.

## H-1 Cold start / time to first frame

- Status: **open**
- Command: follow `docs/BENCHMARKS.md` §1 on a real phone (`adb logcat -c` then `adb logcat -s KryonBoot:V`, launch the game).
- Expected: a sequence of `BOOT[+Nms] …` lines ending with `Minecraft rendered its first frame`; paste all lines here.
- Result: _not run yet_

## H-2 Sustained FPS (60 s, potato-class device)

- Status: **open**
- Command: `docs/BENCHMARKS.md` §2 (fixed flat world/seed, 60 s walk, record chip every 5 s).
- Expected: min / avg / max and 1% low, plus the settings used (scale, distance, cap, renderer).
- Result: _not run yet_

## H-3 Thermal behaviour (30-minute session)

- Status: **open**
- Command: `docs/BENCHMARKS.md` §4 (30 min continuous, FPS every minute, battery temperature).
- Expected: no >30% FPS cliff without an explicit step-down; report the temperature curve.
- Result: _not run yet_

## H-4 Mod install success on device

- Status: **open**
- Command: `docs/BENCHMARKS.md` §5 (install → launch → enabled → game sees it), 10 popular mods on 2 devices.
- Expected: ≥95% success; every failure with its exact error text.
- Result: _not run yet_

## H-5 Add Server typing (keyboard)

- Status: **open**
- Command: Multiplayer → Add Server; tap the address field and type an IP with the launcher keyboard.
- Expected: text lands in the address field; the field stays visible above the IME.
- Result: _not run yet_

## H-6 Inventory touch accuracy

- Status: **open**
- Command: open the inventory and tap the 5th slot, then the 9th, then a text field in a menu.
- Expected: exactly the tapped element activates (no off-by-one).
- Result: _not run yet_

## H-7 GL4ES texture-quality A/B (LIBGL_SHRINK=7 vs 0)

- Status: **open**
- Command: same world and seed, screenshot a stone wall from 8 blocks away once with `LIBGL_SHRINK=7` and once with `LIBGL_SHRINK=0`.
- Expected: document the visible difference and decide whether 7 stays the Potato/Low default.
- Result: _not run yet_

## H-8 Tap-to-attack

- Status: **open**
- Command: in survival, tap a block once; then drag to look 90°.
- Expected: a single tap breaks/swings once; a look-drag never swings.
- Result: _not run yet_

## H-9 Deadzone hysteresis

- Status: **open**
- Command: rest a thumb exactly on the joystick deadzone edge for 5 s and watch logcat for key events.
- Expected: no repeated W/A/S/D press/release flicker.
- Result: _not run yet_

## H-10 Sprint double-flick

- Status: **open**
- Command: double-flick the joystick forward; then hold forward for 10 s.
- Expected: the double flick engages sprint; a long single hold does not engage it spuriously.
- Result: _not run yet_

## H-11 Default HUD on a 6" phone

- Status: **open - RECHECK after HOTFIX-1** (fractional anchors, pads under panels)
- Command: launch a world on a 6" phone and inspect the default HUD.
- Expected: no control overlaps, attack is reachable without moving the thumb, nothing hides under the notch or gesture bar; the HUD menu is a left-side sheet and never covers the right 40%.
- Result: _not run yet_

## H-12 Fade while looking

- Status: **open - RECHECK after HOTFIX-1** (only chrome fades, 0.45 floor)
- Command: drag to look around for a few seconds and stop; also open the HUD menu while looking.
- Expected: only optional chrome dims to 45%; joystick/attack/jump/use/crouch/sprint/hotbar stay fully visible; no fade while a menu or text field is open; no flicker.
- Result: _not run yet_

## H-13 Haptics

- Status: **open - RECHECK after HOTFIX-1** (VIBRATE permission + per-button throttle)
- Command: press/release buttons, lock crouch, change hotbar slots.
- Expected: app does not crash on the first press; exactly one vibration per press (not twice), crouch lock pulse longer; hotbar slot changes do NOT vibrate; nothing vibrates while editing the HUD.
- Result: _not run yet_

## H-14 Keyboard injection and Unicode

- Status: **open**
- Command: type a server IP with the keyboard bar and join it; then send one Devanagari and one Cyrillic string in chat.
- Expected: the text lands in the focused field and the server joins; non-Latin text arrives correctly (clipboard injection, no tofu/scramble).
- Result: _not run yet_

## H-15 Clear on a pre-filled field

- Status: **open**
- Command: focus a field that already contains text, open the keyboard bar and tap Clear.
- Expected: the field is empty, with no visible backspace storm.
- Result: _not run yet_

## H-16 Live render scale

- Status: **open**
- Command: in-game, HUD menu → Render scale `-`/`+`.
- Expected: the image changes immediately with no black frame, no stretched HUD and no crash - tested on both GL4ES and MobileGlues.
- Result: _not run yet_

## H-17 Cold-start timeline after AppCDS

- Status: **open**
- Command: place a generated `kryon.jsa` (an "Optimise instance" action is not exposed in the UI yet), launch with the `KryonBoot` logcat filter, and compare `BOOT[+Nms]` lines against a run without the archive.
- Expected: a shorter gap between `JVM boot begin` and `Minecraft rendered its first frame`, with no archive-mismatch warning in the log.
- Result: _not run yet_

## H-18 AppCDS cold-start A/B (UI trigger)

- Status: **open**
- Command: Settings → "Speed up launch (one-time)" once, then compare two cold launches' `BOOT[+Nms]` lines (before/after).
- Expected: shorter JVM boot → first-frame time; paste both timelines side by side.
- Result: _not run yet_

## H-19 Optimise while a game is running

- Status: **open**
- Command: start a game, return to the launcher, tap "Speed up launch".
- Expected: it refuses with a message; no second game instance starts and the cache is not corrupted.
- Result: _not run yet_

## H-20 Launch cache from a real recording

- Status: **open**
- Command: tap "Speed up launch", play once, exit. Then launch again with `adb logcat -s KryonBoot`.
- Expected: `kryon.jsa` exists after exit; the second launch's `BOOT[+Nms]` lines are faster than the first.
- Result: _not run yet_

## H-21 Corrupt launch archive

- Status: **open**
- Command: delete or corrupt `files/cds/kryon-*.jsa`, then launch.
- Expected: the game still launches (`-Xshare:auto` falls back), no crash; the status becomes stale/absent.
- Result: _not run yet_

