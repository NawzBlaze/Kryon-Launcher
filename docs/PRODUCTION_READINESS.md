# Kryon Launcher — Production Readiness Review

**Scope:** what separates "a very good hobby build" from "a product someone would pay for".
**Date:** 2026-12-27 · **Revision reviewed:** working tree at `1.0.24` (`versionCode 124`).
**Method:** static review of every UI surface, build config, CI, resources and release artefacts.
No device rendering was available, so nothing here claims a visual verdict on pixels — every
finding is something a reader can confirm in the repository at the cited line.

---

## 1. Verdict

Engineering quality is **well above** what the current version number suggests: this codebase
already has a design system, a motion vocabulary, a status classifier, archive hardening,
crash-log scrubbing and a 430-test suite. It does **not** feel like a production product for a
different reason: *the product layer around the code is thin*. There is no About/licenses
surface, no way for a user to report a problem, no localization, no lint gate, no build over
the app module itself, and release metadata has drifted away from the code.

Rubric, 0–5 per dimension (5 = indistinguishable from a commercial launcher at this size):

| # | Dimension | Score | Why |
|---|---|---|---|
| 1 | Core engineering (modules, layering, tests) | **4.5** | 8 modules, 430 `@Test`, pure logic extracted out of `:app`. |
| 2 | Crash & failure handling | **4.0** | Classifier + renderer ladder + scrubbing. Still no in-app "report this" path. |
| 3 | Visual system (tokens, typography, motion) | **4.5** | `KryonTheme`, `KryonMotion`, `KryonShapes`, per-theme surface ramp. |
| 4 | Interaction feedback (haptics, press states) | **4.0** | `KryonPrimaryButton` haptic + spring squash; 6 `clickable` sites lack `role`. |
| 5 | State coverage (empty / loading / error) | **3.5** | `KryonEmptyState` exists and is used 2×; loading is a bare spinner 3×. |
| 6 | Localisation readiness | **1.0** | 556 distinct hardcoded literals, 287 `Text(`, **5** `stringResource` calls. |
| 7 | Accessibility / large fonts | **2.5** | 0 labelled icons (fine), but fixed 52 dp action height clips at `fontScale ≥ 1.3`. |
| 8 | Build & release engineering | **3.5** | R8 + shrinking + signing via env; no `lint` gate, no baseline profile, no ABI/size report. |
| 9 | Test coverage of the app layer | **0.5** | **0** test files in `:app` — 4,228-line `KryonViewModel` is untested. |
| 10 | Product surface (About, licences, diagnostics, update, privacy) | **1.5** | No About screen, no licence browser, no privacy statement, no update check. |
| 11 | Dependency hygiene | **2.0** | AGP 8.7.3 / Kotlin 2.0.21 / Compose BOM 2024.10 — an Oct-2024 toolchain. |
| 12 | Docs & community | **4.5** | 80+ release notes, audit, architecture, contributing, CoC, site. |

**Overall: 3.2 / 5.** Everything in the 4s is why the app *works*. Everything in the 1s–2s is why
it doesn't *feel* finished. That is the whole answer to "it's production but doesn't feel it".

---

## 2. Findings, ranked

### P0 — a user can hit this today

1. **Nothing in `:app` is tested.** `find app/src -name '*Test*.kt'` → 0. `KryonViewModel.kt`
   is 4,228 lines and owns launch, auth, mod install and self-heal. Every regression lands on a
   device. *Fix:* view-model unit tests with a fake `SharedPreferences` (Robolectric or a hand
   rolled interface), starting with the renderer self-heal path — it is stateful and it is the
   one that used to crash-loop.
2. ✅ **Large-font clipping — fixed in Wave 0.** `KryonPrimaryButton` pinned `.height(52.dp)`
   together with `Modifier.matchParentSize()`, so the Box could never grow and the label clipped
   at `fontScale ≥ 1.3` (several OEM ROMs ship 1.15 by default). The button is now sized by
   `heightIn(min = 52.dp)`, so it measures exactly 52 dp at 1.0x and grows with its text.
3. **No way to report a problem.** A crash produces a dialog (copy/share) but the user has no
   path to "here is my device, my renderer, my heap, my last log — help". *Fix:* a Diagnostics
   sheet with one "Copy report" action producing a structured block.
4. **Release discipline, not drift.** `tag v1.0.24` exists and `versionName = "1.0.24"` matches
   it, so nothing is wrong today — but `docs/RELEASE_NOTES_v1.1.0.md` is already written while
   the build still reports 1.0.24. Any APK built from `main` between now and the v1.1.0 bump
   installs as 1.0.24 while containing 1.1.0 changes, and a user reporting a bug will quote the
   wrong version. *Fix:* bump `versionCode`/`versionName` in the same commit that lands the
   release notes for that version — never before, never after.

### P1 — what a reviewer means by "not production"

5. **Localisation is not started.** 5 `stringResource` calls against 556 literals. Even if you
   only ever ship English, extracting copy is what makes tone consistent and typos fixable
   without touching Compose. *Fix:* extract one screen per PR, `strings.xml` first.
6. **Loading looks like a spinner, not a product.** Three `CircularProgressIndicator` sites
   (Discover 285/…, Instances 936, Skins 322) where a skeleton of the real layout reads as
   instant. *Fix:* `KryonSkeleton` + use it for first paint only.
7. ✅ **No `lint` in CI — gate added in Wave 0.** `app/build.gradle.kts` now has an explicit
   `lint {}` block (blocking for release artefacts) and CI runs `:app:lintDebug` with the HTML
   report uploaded. It is **advisory** on purpose: the module has never been linted, so the first
   report is an unknown baseline. Delete `continue-on-error` once a run comes back clean.
8. **Toolchain two years stale.** Kotlin 2.0.21 / AGP 8.7.3 / Compose BOM 2024.10. Newer Compose
   means better text rendering, fewer recomposition bugs and stronger lint. *Fix:* a dedicated
   upgrade PR, one coordinate at a time, CI green between each.
9. **Six `clickable` surfaces without `role`.** Screen readers announce them as generic clickable
   areas instead of buttons. One-line fixes.
10. **No update check.** GitHub-distributed apps live or die on this: users stay on a build with
    a fixed crash because nothing tells them there is a new one. *Fix:* read the latest release
    from the GitHub API on launch (already a permitted host), fail silently, banner once.

### P2 — polish that separates good from premium

11. **Baseline profile** (`androidx.profileinstaller` + macrobenchmark) — first-frame on a potato
    phone improves measurably and *feels* like a native app.
12. **Screenshot/golden tests** for the four tabs — the only way to notice a layout regression
    without a device.
13. **Predictive back** (`android:enableOnBackInvokedCallback`) + verified `BackHandler` paths.
14. **Empty-state illustrations** instead of icon + text.
15. **Changelog in-app** — the release notes already exist; show the newest one after a version
    bump.
16. **Per-app language** (`localeConfig`) once strings are extracted — Hindi first.
17. **APK size report** in CI (the APK is lean by design; prove it stays that way).
18. **Privacy statement** — the app collects nothing, but "we collect nothing" needs a page
    users can read, especially with account sign-in on board.

---

## 3. Sequence

Each wave is shippable on its own and leaves the app strictly better.

| Wave | Contents | Why here |
|---|---|---|
| **0 (this change)** | ✅ `heightIn` button fix · ✅ About & licences dialog (reachable from Settings → Developer & Credits) · ✅ `lint` gate + CI step · ✅ this review | Zero-risk, immediately visible or enforced |
| **1** | Partly done: in-game HUD editor (undo/redo, reset, dp snapping) shipped — see §5 | The surface the owner called "cheap": every edit is now reversible and distance is density-independent |
| **1b** | View-model tests for launch/self-heal, `KryonSkeleton`, `role` on clickables | Starts the P0 test deficit, biggest perceived-speed win |
| **2** | Diagnostics/report sheet, update check, in-app changelog | Turns users into contributors; kills "silent old build" |
| **3** | String extraction (screen by screen), `localeConfig`, Hindi | Only worth it once copy is stable |
| **4** | Toolchain upgrade, baseline profile, screenshot tests | Highest ceiling, highest risk — do it with CI green |

---

## 4. The ten-second test

What a reviewer actually judges before reading a single line of code:

1. Cold start: branded, no white flash, no spinner longer than a beat.
2. First screen has one obvious primary action, and it is the biggest thing on screen.
3. Every tap answers within 100 ms (press state or haptic).
4. Nothing says "Loading…" that could show the shape of what is coming.
5. Failures say what happened, what it means, and what to do next — all three.
6. No screen can be reached that has no content and no explanation.
7. Version number, licences and credits are findable without asking.
8. Text never clips, at any font scale, in any theme.
9. Back always goes where a person expects; nothing traps.
10. The app is honest about its limits (**1.13+ only**, no Forge/NeoForge) instead of failing later.

Items 1, 2, 3 and 6 are already true in code. Items 4, 5, 7 and 8 are Wave 0–1 work.

## 5. In-game HUD editor (Wave 1, shipped)

The owner's report was specific: the control editor "feels cheap… makes it hard to do
changes". Four mechanical causes, all now fixed:

| Cause | Effect before | Now |
|---|---|---|
| No undo | A mis-drag was permanent; the only recovery was dragging back by hand | `HudEditHistory` (snapshot + burst coalescing): one tap undoes a whole drag, 40 steps deep |
| Nudge in raw pixels | 6 px in the header and 8 px in the panel — 2 dp and 2.7 dp on a 3× phone (invisible), 6–8 dp on a 1× tablet (overshoot) | 1 dp per press at every density, via `HudGeometry.nudgeStepPx` |
| Grid in raw pixels | 8 px ≈ 2.7 dp on a phone: the grid could not be felt | 8 **dp** grid, converted once with the real density |
| No reset | Badly mangled control had to be fixed knob by knob | "Reset" per control (drops the override) + "Reset all controls" (keeps feel settings) |
| Small drag targets | Had to hit a 40–56 dp button precisely to move it | In edit mode, dragging empty space moves the selected control |
| Panel layout | A top strip plus a bottom sheet ate ~60 % of a landscape phone's height — and the sheet covered the bottom third, where every control lives | A vertical **rail** (Done / Undo / Redo / Element / Feel / Presets) plus one narrow scrollable **inspector**, docked to the half of the screen that does *not* hold the selected control. Rail only = whole HUD visible, one tap |

The readout is in dp now too (`x 24 dp  y -8 dp`), because a raw pixel number means a
different distance on every screen. Logic lives in `:core:model` (`HudEditing.kt`) with
22 tests, because "does undo do the right thing" is not something a screenshot can prove.
