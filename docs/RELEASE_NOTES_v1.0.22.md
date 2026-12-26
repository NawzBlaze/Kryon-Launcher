# Kryon Launcher v1.0.22 — the premium pass

This release is the visual and interaction quality pass. No gameplay path was
rewritten, no render setting was traded away: everything below is about the
launcher behaving and looking like a paid product instead of a test harness.

## The status line is now a real status system

Before: one banner with two moods. A message containing the word "fail" was red,
everything else was the same neutral card — so "Sodium installed for 1.21.4" and
"Checking the library…" looked identical, and a download that *worked* could be
painted as a failure because the sentence happened to contain "reject".

Now every message is classified into one of four tones — success, information,
warning, error — by a rule that lives in `core/model` (`StatusClassifier`) and is
covered by unit tests, not by a heuristic inside a composable:

- **Tone beats text.** An explicit failure word wins over a success word, so
  "mod installed, but the shader pack failed to unpack" is red, not green.
- **Colour and dwell time come from the same rule.** Failures stay 9 s, warnings
  7 s, confirmations 3.8 s. They can never disagree with the colour again.
- **It animates in and out** (respecting reduced animations) instead of popping
  into the layout and shoving the screen down.
- **Errors can be copied** with one tap, so a report to us is a paste, not a
  retyped screenshot.
- Each tone carries its own icon, accent border and tinted container.

## Cold start no longer flashes white

The app theme had no window background at all, so Android painted the default
white window for the first frames of every launch, then swapped to the dark UI.
`Theme.KryonLauncher` now sets the brand surface colour, and on Android 12+ the
system splash screen is pinned to the same colour with the Kryon mark. The
launcher opens on its own colour.

## Waiting looks like loading, not like a hang

- The Explore screen shows **skeleton result rows** while the first Modrinth page
  is in flight, plus the profile it is fetching for, instead of a lone spinner in
  the middle of an empty screen.
- An empty search is now a real **empty state**: it repeats what was searched,
  explains that results are filtered by the active profile's version and loader,
  and offers a "Search again" action.
- The Character screen's online gallery gets the same treatment: if a category or
  username search returns nothing, it says why, offers "Clear filters", and keeps
  the upload path visible. No more blank gap under the search field.

## Chrome and typography

- **Top bar** now carries a live status line — performance tier and whether the
  engine and the required Java are ready (`Balanced · ready to play`,
  `Potato · Java 21 needed`). The two facts that matter before pressing Play are
  always on screen instead of buried in Settings.
- **Bottom navigation** has a hairline seam above it, a haptic tick on every tab
  change, and a selected state that changes both icon size and label weight.
- **Cards** gained a 1 dp hairline border. Material elevation is close to
  invisible on a dark surface; the seam is what makes a card read as a card.
- **Numbers use tabular figures**, so live values in stat chips stop shifting
  sideways as digits change.
- **The Play button ticks on press.** The most important tap in the app should
  never feel ambiguous.

## First run

The onboarding wizard had four anonymous dots as its progress indicator. It now
has a proper header: `STEP 2 OF 4`, the name of the step, and an animated
progress bar that snaps instantly when reduced animations are enabled.

## What did not change

- Every optimisation gate from v1.0.20 / v1.0.21 is untouched: shader sessions
  stay capped at render distance ≤ 6, `simulationDistance` and
  `entityDistanceScaling` are still only written on 1.18+, the heap still obeys
  `minOf(...)` with the 384 MB floor and the device ceiling.
- The touch HUD, controller path and PC-mode chip are unchanged.
- Reduced animations still collapse every motion duration to zero, including the
  new banner, skeletons and onboarding bar.

## Honest limits

The sandbox this release was built in has no Android device and no display, so
the screenshots above are described in words, and the proof for this build is the
unit-test suite plus the Gradle `lintVitalRelease` and `assembleRelease` steps in
CI. The FPS expectations published with v1.0.20 still hold — 25–40 FPS with the
mid shader pack, 40–55 with the light pack, 45–70 with no shaders on an
Adreno 618 / Snapdragon 720G class device. A UI polish pass does not change those
numbers, and no render distance was cut to pretend otherwise.
