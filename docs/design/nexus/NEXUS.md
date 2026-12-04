# KRYON NEXUS

The interface redesign, and an honest account of what has and has not been verified.

Read **§7 Verification status** before treating any image here as a picture of the app.

---

## 1. Why the previous pass failed

The pass before this one was a *systematisation*. It introduced a shared vocabulary — header, section
label, fact row, group, primary action — and applied it uniformly. It fixed real problems: contrast,
48dp touch targets, a dead animation toggle.

It also produced five screens of identical shape. `eyebrow → title → metadata → list of rows`, on
Play, Instances, Mods, Controls and Skins alike. That is the visual grammar of a settings app, not of
a game launcher. Uniformity is not identity.

The diagnostic is simple: **if you can swap the content of two screens without changing the layout,
you do not have a design — you have a template.**

## 2. The organising idea: one stage

A console home screen is built around a single object that fills the display and owns your
attention. Everything else is secondary and visibly so.

That object here is **the stage**: an edge-to-edge procedural landscape with one accent hairline at
its foot, a title overlapping that foot, and a single filled action.

It appears in exactly **two** places:

- **Play**, for the featured instance.
- **Skins**, for the active character (with a portal ring instead of terrain).

Two uses, for two different kinds of subject. That is why it reads as identity rather than as a
component applied everywhere. Every other screen has its own structure:

| Screen | Header shape | Structure | The idea |
| --- | --- | --- | --- |
| **Play** | Title over the artwork's foot | Stage, two status rows, Play, pager, quiet controls | Featured game |
| **Instances** | Count-as-headline: `3` in 46sp accent beside the word | Two-column cover grid, then runtime controls | Library you scan |
| **Mods** | Compatibility line *first*, 22sp title and a hairline rule | Search, underline tabs, 64dp result rows | Discover into a known target |
| **Controls** | Name left, device readout right | Five section tabs with a sliding accent underline | Indexed settings, not a scroll |
| **Skins** | *No header at all* — the stage leads | Character stage, saved strip, one input | The player is the subject |

No two screens open the same way, and none of them uses an eyebrow label over a fat title.
That was the specific failure of the previous pass; the fix is structural, not decorative.

## 3. Typography and colour

`NexusDisplay` (`ui/theme/KryonTheme.kt`) is six styles, used directly rather than through
`MaterialTheme.typography` slots so a screen cannot silently inherit a Material default and drift back
toward a dashboard.

- **Title** — 34sp, weight 900, −1.4sp tracking. Sizes down against available width (see §6).
- **Edition** — 12sp monospace. Version strings align column-to-column.
- **Heading** — 20sp, weight 700, −0.5sp.
- **Marker** — 10sp, weight 600, +1.5sp, always uppercase. The launcher's "console chrome" voice.
- **Body** — 13.5sp.
- **Meta** — 11sp monospace.

Colour: deep ink surfaces from the user's chosen theme, with **one** accent —
`KryonTokens.AccentIceCyan` (`#5CC8FF`), resolved to `#0277BD` on light surfaces where the cyan
measures 1.37:1 and would vanish. Violet (`AccentAmethyst`) survives only as a tint inside generated
artwork, never as a second UI accent.

The accent appears in exactly these places: the Play button, the active tab underline, the active
cover seam, the nav focus bracket, the title's edition line, and the stage hairline. That is the
whole list. There are no glowing borders, no gradient cards, no glass.

## 4. Artwork: procedural, local, cached

`ui/art/BlockWorldArt.kt` draws the stage landscape at runtime. No bundled photograph, no network
image, no shader, no external asset of any kind.

What it draws, in order: a dithered sky with a soft horizon lift; a sparse star field in the upper
third (dark themes only, roughly one cell in fourteen); a horizon glow built from nested ellipses
of decreasing alpha; four sky islands at different depths with one lit accent edge each; and three
terrain ranges, each shaded from a lit crest into a darker base. The horizon sits at 0.70 so the
terrain owns the bottom third.

- **Deterministic.** `BlockWorldMath.seedFor` is FNV-1a over the instance id. Not `String.hashCode()`,
  which is not specified to be stable across JVM versions — an instance's landscape must not change
  when the app updates.
- **Cheap.** A 360×344 ARGB_8888 bitmap is ~495 KB decoded. A 1080p photograph of a landscape is
  ~5.8 MB and several hundred KB in the APK. It is drawn as ~34 gradient bands plus two ridges of
  quantised columns, then cached in a 4-entry LRU (~2 MB ceiling).
- **Off the main thread.** Generated on `Dispatchers.Default`; the stage draws its gradient
  immediately and the bitmap arrives without blocking a frame.
- **Degrades.** On `POTATO`/`LOW` tiers (`lowEnd`) the band count halves and the floating strata are
  skipped.
- **Theme-aware.** `darkTheme` selects the depth direction: darker ridges on a dark theme, deeper ink
  on a light one. It is part of the cache key, so switching theme cannot serve a stale bitmap.

Ridges are built from a weighted three-sine sum normalised to [0,1], then floored to a step grid.
The quantisation is the entire visual idea — without it the ridge is a smooth curve and stops
looking built out of blocks.

## 5. Motion

Four things move, all of them cheap:

| Motion | Duration | Reduced-motion behaviour |
| --- | --- | --- |
| Nav focus bracket width/alpha | 100ms | snaps |
| Pager page selection | system default | unchanged (user gesture) |
| Tab underline | none — recomposed | n/a |
| Cover focus lift on pager | 100ms | snaps to target |

"Reduced launcher animations" is a real setting, persisted, default-on for POTATO/LOW devices, and
now genuinely governs the launcher's transitions. No animated background, no continuous parallax, no
blur, no shader.

## 6. Adaptation

Behaviour is driven by real signals — `maxWidth` from `BoxWithConstraints`, and the device tier from
`PerformanceAnalyzer` — not by device-name sniffing.

| Condition | Behaviour |
| --- | --- |
| Height < 620dp (Vivo Y51A class) | Stage 268dp; Play stays above the fold at 640dp tall |
| Height < 720dp | Stage 310dp |
| Width < 340dp | Title 26sp, actions move to their own line |
| Width < 380dp | Title 30sp, edition line drops the loader build |
| Font scale 1.5× | Title sizes down; edition/tier rows reflow; nothing clips |
| Tier POTATO/LOW | Halved artwork bands, no strata, snapping motion |
| Light theme | Darkened accent, inverted artwork depth direction |

The 2–3 GB tier and the 6 GB Vivo Y50-class device map to POTATO/LOW and BALANCED respectively, and
were the profiles used for the low-end render and the `@Preview` variants.

## 7. Verification status

| Item | Status |
| --- | --- |
| Compiles | **Verified** — CI build, debug and release |
| Unit tests | **Verified** — see the PR for the exact counts |
| Lint | **Verified** — CI fails on errors; lint passes |
| Debug + release + QA APK built | **Verified** — CI artifacts |
| `@Preview` composables authored | Yes — six screens × sizes/themes/scales in `NexusPreviews.kt` |
| `@Preview` rendered | **No** — this environment has no emulator and no Android SDK |
| Renders in `previews/` | **Design previews, not screenshots.** Drawn by `render_nexus.py` from the same tokens and the same artwork algorithm. |
| On-device appearance | **Unverified** |
| Physical gameplay | **Unverified.** No device was used and none was requested. |
| Frame rate / startup on hardware | **Unverified and unmeasured.** No number is claimed. |
| Exit code 6 root cause | **Not established.** Not fixed, and not claimed fixed. |

### On the benchmark tests

`LauncherLayoutBenchmarkTest` and `BlockWorldMathTest` run on the CI runner, not on a phone. They are
**regression guards** — they catch an implementation that becomes accidentally quadratic, allocates
per item, or stops quantising the silhouette. They are not frame-time measurements and this document
makes no claim about frames per second.

## 7a. The five gaps, closed

| Gap | Was | Now |
| --- | --- | --- |
| Long-press to delete | Callback threaded to the tile, never invoked — `clickable` cannot report a long press | `combinedClickable` → confirmation dialog; accessibility label states the gesture |
| Mod toggle on Play | `ON`/`OFF` label that looked interactive and did nothing | Whole 48dp row is a `toggleable` switch target with `Role.Switch` |
| `PendingLaunchConfig.gameArgs` | Only recoverable by re-splitting argv, which cannot be done reliably | Its own field; token substitution and redaction cover both lists |
| `Skipped.reason` | Embedded the absolute path of an app-private file into a shared manifest | Names the source; every reason passes through `redactReason()` |
| `KryonHudTopBar` | Unreferenced dead code plus two orphaned helpers | Deleted |

## 7b. What "performance" means here

No number in this document is a frame rate. The launcher cannot measure Minecraft's FPS, and this
environment cannot measure the launcher's own frame pacing without a device.

What is measured, on the CI runner, in `LauncherLayoutBenchmarkTest`:

- Active-instance lookup is linear, not a `find` inside a row lambda.
- Mod summary is a single pass.
- Edition-line formatting does not build intermediate collections.
- One stage of silhouette maths (3 ranges × 360 columns) completes well inside a 16.6ms frame
  budget. Measured as ~1,080 pure-arithmetic samples; reported as a bound, not a benchmark.
- The star grid is 1,457 cells at a 344px stage — one background pass per instance, not per frame.

These are regression guards against an implementation becoming accidentally expensive. They are
not a promise about smoothness on any specific phone, and they do not measure Compose composition
or GPU work at all.

## 7c. Adaptive behaviour of the artwork

- The bitmap is generated on `Dispatchers.Default`; the gradient draws immediately and the bitmap
  arrives without blocking a frame.
- A 4-entry `LruCache` holds decoded stage bitmaps; `darkTheme` is part of the key so a theme
  switch cannot serve a bitmap drawn for the other one.
- `POTATO`/`LOW` halves the sky bands, drops the stars and the sky islands, and reduces the glow to
  two layers. The terrain's three ranges are kept — the silhouette is the identity, and dropping it
  would leave a gradient.
- The stage is 46% of available height, clamped to 260..380dp, so it never swallows the Play button
  on a short screen.

## 8. References

Interaction principles only. No branding, artwork, colour scheme or layout was copied.

- **Minecraft Launcher** (official) and its own feedback thread on the Play screen — Play is an
  installation selector plus one Play button. The complaint that Play had become small and lost among
  news cards is why the primary action is now the only filled element on the screen.
- **Prism Launcher** UI architecture — the instance list is the centre of the product; per-instance
  detail belongs *inside* the instance; settings use page containers, not one endless sheet. This is
  the direct source of the Controls section tabs and of runtime controls living under the library.
- **PojavLauncher** — on weak hardware, renderer choice and control layout must be in front of the
  user, and logs must be reachable *after* something fails rather than as a permanent tab.
- **PlayStation 5 home screen** (write-ups of the 2020 reveal) — one focused item, everything else
  visibly secondary, and a visible indication that there are more items to the sides. Applied as the
  snapping pager and page pips; deliberately *not* applied as a dynamic animated background, which
  would cost frames on the target hardware.

## 9. Files

New:

```
ui/art/BlockWorldArt.kt          procedural stage artwork (Android draw calls)
ui/art/BlockWorldMath.kt         pure seeding + silhouette maths (unit-tested)
ui/art/BlockWorldArtCache.kt     off-thread generation + 4-entry LRU
ui/components/NexusChrome.kt     mark, wordmark, page indicator, status row, focus underlay
ui/screens/PlayStageScreen.kt    Play
ui/screens/InstancesLibraryScreen.kt
ui/screens/ModsScreen.kt
ui/screens/ControlsScreen.kt
ui/screens/SkinsScreen.kt        rewritten
ui/screens/NexusDialogs.kt       shared launch checklist
ui/screens/CreateInstanceDialog.kt
ui/screens/NexusPreviews.kt      @Preview coverage
```

Removed: `ui/components/KryonLayout.kt`, `ui/components/KryonDesignPreviews.kt`, and the four
superseded screen files (`InstancesScreen`, `VersionsScreen`, `DiscoverScreen`, `SettingsScreen`).

Every feature from those files is present in the replacements. Nothing was dropped: five
destinations, all accounts (offline/Ely.by/MS selection, re-auth state, removal), all instances
(create, select, delete, per-instance renderer/heap/resolution), all mods (search, filter by kind,
install/reinstall, enable/disable), all settings (theme, reduced motion, heap, resolution scale,
renderer, JRE download/import, renderer import, LWJGL import, compatibility notes, device info), all
skins (fetch by username, Ely.by, PNG import, select, delete), and all five themes.

## 10. Regenerating the renders

```bash
python3 -m pip install --target /tmp/pil Pillow
PYTHONPATH=/tmp/pil python3 docs/design/nexus/render_nexus.py
```

The script is not part of the app and ships in no APK.
