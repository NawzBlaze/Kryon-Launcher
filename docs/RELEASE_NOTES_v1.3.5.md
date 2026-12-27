# Kryon Launcher v1.3.5 — the frame rate is now your screen's frame rate

Three of these came from playing on a real phone and noticing something small was wrong.
One is a feature the project has been missing since the first build.

**In this release**

- **120 Hz means 120 FPS.** The cap is your display's own refresh rate — 60 on a 60 Hz
  panel, 90 on 90, 120 on 120. The launcher used to halve it after a session that measured
  short, and "Peak" wrote *twice* the panel: a 120 Hz phone rendered 240 while the screen
  could show 120. Both are gone.
- **HUD editor → Done works.** It is a labelled button now, and the dock no longer swallows
  the taps meant for its own controls.
- **The loading note looks like it belongs** — one line, a hairline that fills as chunks
  stream in, and a dismiss ✕ instead of an instruction.
- **Performance feedback you choose to send.** After a world has settled, Settings can send
  the numbers your phone already measured — sustained FPS against the panel rate, tier,
  renderer, mod count — so the next release is tuned on devices instead of guesses. Nothing
  is uploaded unless you tap it, and the card shows the payload first.
- **A quieter website**: only APK install counts, no release tally, and the download panel
  now leads with the build, its size and the checksum.

## 1. The cap is the panel, not a fraction of it

Two rules were fighting, and both made a fast phone slower than it should be.

The first: the launcher remembered each session's sustained FPS in `session_perf.txt` and
*lowered the ceiling* when the number came in under the panel rate. A 120 Hz phone that
sustained 78 FPS in a heavy scene was then capped at 60 — forever, because the next session
never got the chance to be fast. A measurement is not a verdict.

The second: "Peak FPS" wrote `maxFps = max(120, 2 × panel)`. On a 120 Hz panel that is 240.
The frame counter read 240 while the display could present 120, and the GPU burned the
difference — on a throttling phone, that extra work is exactly what turns a steady 120 into
a stuttering 80.

Now:

| Panel | Old cap (Peak) | New cap |
|---|---|---|
| 60 Hz | 120 | **60** |
| 90 Hz | 180 | **90** |
| 120 Hz | 240 | **120** |
| 144 Hz | 260 | **144** |

The modes still differ, in the way that actually costs nothing: **Peak** leaves vsync off
for the snappiest touch response, **Match display** turns vsync on for the coolest,
tear-free run. Same cadence, different trade-off. A player who deliberately set a lower cap
(45, a battery profile) keeps it — nothing may raise a session above its panel, and a
player's own ceiling is still honoured below it.

Two supporting fixes came with this:

- the panel rate is now the **largest** of what the device probe and the last session
  reported, because a probe taken before the window asked for a fast display mode often
  says 60 while the session measured 120;
- the refresh probe itself read only the *current* display mode on some OEMs; it now takes
  the fastest mode at the current resolution across every supported mode. A 60 Hz-at-native,
  120 Hz-at-reduced-resolution panel reports 120 instead of 60.

The settings card says it plainly: *"Frame cap: 120 FPS · Peak FPS"*, with the panel rate it
is capping to.

## 2. Done in the HUD editor

The editor's Done button sat directly under a pointer handler that claimed the first finger
down anywhere in the dock — including on its own buttons. The tap went into that handler and
never reached the button, so the only way out was the top-bar pill or Back.

That handler had a reason to exist: without it, a drag across the inspector's empty space
reached the HUD underneath and moved whichever control was selected. It is still there —
as a layer *behind* the dock instead of on top of it, so it only sees touches that miss the
controls. Done is also a labelled 36 × 46 dp button now, not a bare tick, and every exit path
(rail, top bar, Back) flushes the pending layout save and closes the quick menu.

## 3. The "world is still loading" note

Rewritten, not reworded. It said *"World is still loading — Chunks and shaders are still
warming up, expect rough frames for another 47s. Tap to hide."*: a countdown, a warning and
an instruction on a card that looked like a debug overlay.

Now: **"Building the world"** with *"Chunks and textures are still streaming in."*, a 2 dp
hairline that fills as the world settles, and a ✕ that dismisses it without asking for
attention. It fades in from just above and leaves after a minute. No FPS claim, because this
says the game is busy — not how fast it will run.

## 4. Performance feedback (opt-in)

The launcher already measures the things that decide whether Minecraft runs well: the panel
rate it asked for, what the session sustained, whether dynamic resolution spent its whole
range, the tier, the renderer, the mod count. That data sat in files nobody read.

Settings → **Performance Feedback** now shows the exact report — for example:

```
OnePlus CPH2385 · 96 FPS sustained (under the 120 Hz panel)
MC 1.21.1 · Fabric · BALANCED tier · 24 mods · Kryon 1.3.5
```

and two buttons: **Send report** (one HTTPS POST, with a human-readable message plus the
machine payload) and **Share instead** (hands the same text to any app, no server needed).

What it carries: phone model, Android version, RAM, ABI, panel Hz, sustained/average/worst
FPS, sample count, tier, renderer, heap, render scale, mod count, active shader pack and the
profile's frame-pacing choice. What it never carries: your worlds, your account, server
addresses, file paths or any install identifier. Nothing is sent on a timer or at first
launch; there is no consent screen, because there is nothing to consent to until you tap.
A session shorter than 10 one-second samples is never offered — it would say nothing about
frame rate.

The payload builder is in `core/performance/PerformanceFeedback.kt` and is unit-tested:
JSON escaping, size bounds, and the "is this a real session" rule.

## 5. Website

The download section dropped the ledger of self-congratulation: no release count, no
all-file total (which counted checksums as installs), no "most downloaded" bars. It leads
with the build, its size, the APK button and the checksum, states the **APK download** count
once, and keeps version history behind a disclosure with per-version APK counts — and it
loads the production endpoint when the page is served by a plain static host.

## Notes

- Updating from 1.3.4: launch each profile once. The first launch rewrites `maxFps` in that
  profile's `options.txt` to the panel rate (a backup is kept at `options.txt.bak`).
- Unit tests for the pacing maths, the session record and the feedback payload run in CI
  (`core:performance`), and the release workflow runs the full suite before building the APK.
