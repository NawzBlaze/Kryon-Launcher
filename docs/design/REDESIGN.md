# Kryon — interface redesign

This document describes the redesign that is in `app/src/main/kotlin/com/kryon/launcher/ui/`, what
it changed, why each decision was made, and — importantly — what has and has not been verified.

Read the **Verification status** section before treating any image here as a screenshot of the app.

---

## 1. What was wrong before

The previous round of work on this branch fixed three things: text contrast, 48dp touch targets on
the bottom navigation, and a reduced-animation toggle that had never actually been wired to anything.
Those are real fixes. They are not a redesign, and the screens still did not look like one product:

- Every screen invented its own title treatment. Play had a large headline over a bordered hero card;
  Instances had a headline plus a filled "New Instance" pill; Mods had a title plus a second line for
  the target instance; Settings had a headline plus a supporting line; Skins jumped straight into a
  gradient card. Nothing shared a type scale.
- Play, the screen a player actually uses, had roughly ten competing elements above the fold: an
  artwork layer, a gradient scrim over it, a gradient border, a version pill, a delete icon button, a
  progress bar, three status chips, a two-button row, and a four-cell "telemetry" strip. Two of those
  cells were labelled with an FPS ceiling in a way that reads as live telemetry.
- Instances rendered a 176dp artwork card per entry, decoding a bitmap for each tile, with an
  "ACTIVE" badge floating over the artwork.
- Everything was a rounded card with a tinted border. That is the single most recognisable
  "generated dashboard" cue, and it made hierarchy impossible: if everything is a card, nothing is
  important.

## 2. The references, and what was taken from each

Interaction principles only. No branding, artwork, colour scheme or layout was copied.

| Source | Principle taken |
| --- | --- |
| Minecraft Launcher (official, `minecraft.wiki/w/Minecraft_Launcher`) and its own feedback thread on the Play screen | Play is a *single installation selector plus one Play button*; news and secondary content sit below it. The feedback thread's complaint was that Play had become small and lost among news cards, and that the Home page "hides away all the actual functions" — so the primary action must never be demoted, and settings must never be buried. |
| Prism Launcher UI architecture (`deepwiki.com/PrismLauncher/PrismLauncher/6-user-interface`) | The instance list is the centre of the product; per-instance detail (version, mods, logs) belongs *inside* the instance, not smeared across global chrome. Settings use page containers rather than one endless sheet. |
| PojavLauncher (`apkpure.com/pojavlauncher`) | A launcher for weak hardware must put renderer choice and control layout in front of the user, and make logs reachable *when something has already gone wrong*, rather than as a permanent tab. |
| PlayStation 5 home screen (design write-ups of the 2020 reveal) | One row of options, one focused item, and everything else visibly secondary. The dynamic background reacts to the selection — applied here as the 3dp position marker on the instance list rather than as an animated background, which would cost frames on the target hardware. |

The rule that came out of all four: **one screen, one dominant action, everything else quiet.**

## 3. The design system

`ui/components/KryonLayout.kt` — six primitives, used by all five screens:

| Primitive | Purpose |
| --- | --- |
| `KryonScreenHeader(eyebrow, title, supporting, trailing)` | One title treatment everywhere. Eyebrow first so the first thing the eye lands on is *what this page is*. No container, no colour, so it can never compete with a primary action. |
| `KryonSectionLabel(text, trailing)` | Uppercase, tracked eyebrow. The cheapest way to make a dense settings page scannable. |
| `KryonGroup` | A hairline and space. Explicitly *not* a card. |
| `KryonFactRow(label, value)` | Quiet label, monospace right-aligned value. Used for configuration facts — the things that are true rather than the things that are happening. |
| `KryonPrimaryAction(label, enabled, onClick)` | Flat fill, fixed **52dp** height so the touch target does not grow or clip with the system font scale, uppercase tracked label, and a real disabled state. |
| `KryonTextAction(label, enabled, onClick)` | Quiet secondary action. |

`ui/theme/KryonTheme.kt` — `KryonTypography`. Material's default type scale was being used
unchanged, which is a large part of why the app read as generic. The redesign replaces it with one
scale: a 34sp display at weight 900 with −1.0sp tracking, a 26sp headline at weight 700 with −0.6sp
tracking, and labels at 10–11sp with 0.5–0.9sp positive tracking. No screen uses more than three
sizes at once.

The typographic contrast — very tight, heavy headlines against very wide, light eyebrows — is what
carries the hierarchy. Not colour, not elevation.

## 4. What changed, screen by screen

**Play.** Now: eyebrow ("Ready to launch"), instance name, one supporting line, a five-row fact list
(Java, engine, heap, renderer, resolution), one 52dp Play action, two quiet text actions, the
performance segmented control, and the instance list. The artwork layer, the gradient scrim, the
gradient border, the version pill, the status chips and the telemetry strip are gone. The one
frame-rate-shaped fact is labelled **"cap 60 FPS"**, because it is the ceiling the launcher passes to
the game, not a measurement. Removing the per-tile bitmap decode also removes an allocation per
recomposition on exactly the hardware this launcher targets.

**Instances.** The artwork carousel is a plain list. The active instance is marked by a fixed 3dp
column, so "where am I" is a position cue, which the eye reads instantly, instead of a badge over an
image.

**Performance preset.** Four filled pills competing for attention became a segmented control with
the consequence stated once, underneath: "2048 MB heap · 100% resolution · 60 FPS cap".

**Mods.** Shared header, with the target instance as the eyebrow — so the scope of the search is the
first thing you read, and it is not repeated in a second title line.

**Controls & Settings.** Shared header, and five ad-hoc section headings (`titleMedium` bold,
`titleSmall` bold, `labelLarge` bold) collapsed into one `KryonSectionLabel` treatment. Every account,
memory, display, renderer, compatibility and theme control is still present and in its original
order.

**Skins.** The vertical gradient and the tinted border around the active-character card are gone. The
148dp render is now the only large element, which makes it the emphasis rather than something sitting
on top of a decoration. The auth-type pill became a line of text, because "Microsoft" is a fact, not
a status worth a badge.

## 5. Previews

`ui/components/KryonDesignPreviews.kt` contains `@Preview` composables at 320dp and 360dp, in light
and dark themes, at `fontScale` 1.0, 1.3 and 1.5. Font scale is the variable that breaks naive fixed-
height layouts, and it is invisible to anyone testing at default settings.

The images in `docs/design/previews/` were produced by `docs/design/render_previews.py`, a layout
renderer that draws the same structure, type sizes, spacing tokens and colours as the Compose code at
360×800. **They are design previews, not emulator screenshots.** This environment has no Android
emulator, no JDK and no Android SDK, so `@Preview` output and instrumented screenshots could not be
captured. The renders are honest about their own nature but they are not proof that the app compiles,
and they are not proof of how the app looks on a device.

| File | Content |
| --- | --- |
| `play-dark.png` | Play, dark theme, 360×800 |
| `play-light.png` | Play, light theme |
| `play-dark-320dp.png` | Play at the narrowest supported width |
| `play-dark-font13.png` | Play at 1.3× font scale |
| `instances-dark.png` | Instances |
| `mods-dark.png` | Mods |
| `settings-dark.png`, `settings-light.png`, `settings-dark-font13.png` | Controls & Settings |
| `skins-dark.png` | Skins |

## 6. Performance

The redesign is aimed at weak phones, so it removes work rather than adding effects:

- No blur, no glass or translucent cards, no animated gradients, no glow, and no remote images.
- The Play screen no longer decodes or draws per-tile artwork bitmaps.
- The gradient border and gradient scrim are gone; a flat fill draws in one pass.
- Type and space carry hierarchy, which costs nothing to draw, in place of elevation and shadows.

`app/src/test/kotlin/com/kryon/launcher/ui/LauncherLayoutBenchmarkTest.kt` adds three wall-clock
regression guards over the per-recomposition work (active-instance lookup, mod summary counting,
fact-row formatting), each with a deliberately loose ceiling so a slow CI runner does not fail the
build. **These run on the CI runner, not on a phone. They are regression guards, not a frame-rate
measurement, and this document makes no claim about frames per second.**

## 7. Verification status

| Item | Status |
| --- | --- |
| Redesign compiles | Verified by CI on `187f706` — see the PR check |
| Existing features preserved | All five screens, all settings, all five themes retained; no destination or control removed |
| Unit tests | See the PR check for the exact pass/fail counts |
| `@Preview` rendering | Not rendered — no emulator or Android SDK in the build environment |
| Renders in `docs/design/previews/` | Design previews drawn from the code's own tokens, **not** screenshots |
| Physical gameplay | **Unverified.** No device was used and none was requested. |
| Frame rate / startup time | **Unverified and unmeasured on hardware.** No number is claimed. |
| Exit-code-6 root cause | **Not established.** Not fixed, and not claimed to be fixed. |
