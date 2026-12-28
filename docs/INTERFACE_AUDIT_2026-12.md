# Kryon Launcher — Interface Audit (A to Z)

**Build audited:** `b667e95` (v1.3.7). **Pass:** third — this one is about the *interface only*:
layout, state lifetime, tap targets, contrast, dialogs, copy, keyboard, back navigation, and the
in-game HUD.

**Companions:** `docs/GAMER_AUDIT_2026-12.md` (screen-level product review) and
`docs/USER_NEEDS_DEEP_DIVE_2026-12.md` (behaviour below the UI). This document does not repeat their
findings; where it overlaps it points at them.

**Honesty note:** no device was available, so every claim here is either a measured value (dp, contrast
ratio, strings) or a code-level certainty (state declared with `remember` vs `rememberSaveable`, a
clickable's size, a missing inset). Nothing is a "looks off" guess. Each item ships with a
**reproduce** line so it can be confirmed or thrown out on a real phone.

---

## 0. Summary

| Class | Count | Worst example |
|---|---|---|
| Honesty bugs (UI promises something that isn't true) | 6 | "keystrokes + CPS + Kryon PVP Pack" — none exist |
| Data-destroying UI (no confirm / no undo) | 2 | "Free up space" silently deletes up to 8 backups |
| State loss | 4 | every tab switch discards Settings' unsaved edits |
| Touch targets below 48 dp | 5 | banner's dismiss is 32 dp; Discover's install is 40 dp |
| Contrast failures (measured) | 8 | light theme warnings at 1.56:1 |
| Blocked or hidden interaction | 7 | onboarding Back exits the app |
| Copy / terminology | 9 | "world" means two different things |
| Layout risk (overflow, overlap, clipping) | 8 | chat bar can be dragged off-screen forever |

The pattern: **the surfaces are beautiful and the states underneath them are thin.** Almost every
bug here is "the UI did something and never told the player, or forgot what the player did".

---

## 1. Shell — what wraps every screen

**I-1 · The status banner pushes the whole app down (layout thrash).**
`MainActivity.kt:232-246` puts `KryonStatusHost` *inside* the `topBar` `Column`. `Scaffold` measures the
top bar, so every banner — success, info, error — increases the top bar height and `innerPadding`
shifts the entire screen down, then back up when it dismisses (`AnimatedVisibility` expand/shrink).
*What the player sees:* tap "Save Profile Display & Memory" → the card they just tapped slides down
under their thumb for 3.8 s, then jumps back. On Discover, the search field moves while typing.
*Fix:* draw the banner as an overlay (`Box` aligned top, inside the content, `zIndex`), not as a
top-bar child. Nothing in the layout should move because a message appeared.
*Reproduce:* tap any Settings toggle twice and watch the page underneath.

**I-2 · Every tab switch throws away scroll position and every local input.**
Tabs are animated with `AnimatedContent(targetState = selectedTabIndex)` (`MainActivity.kt:300-318`),
which disposes the outgoing screen. No screen hoists a `LazyListState` — `rememberLazyListState` appears
**zero times** in `app/src/main` — and Settings keeps its form state in plain `remember`
(`SettingsScreen.kt:129-171`: `showAdvanced`, `offlineUsername`, `elyLogin`, `elyPassword`,
`elyTwoFactor`, slider scratch values).
*What the player sees:* scroll to Storage in Settings → tap Character → back: you are at the top again.
Type a username, switch tabs to check something, come back: the field is empty. Drag the render-scale
slider, peek at Discover, return: the slider is back at the saved value and the change is gone, with no
warning.
*Fix:* hoist each tab's `LazyListState` in `KryonRootApp` (keyed by tab) or `rememberSaveable`, and move
the Settings form scratch state into the view model (or `rememberSaveable` at minimum).
*Reproduce:* Settings → scroll to the bottom → Discover → Settings. You are at the top.

**I-3 · Nothing consumes the keyboard inset.**
`MainActivity` calls `enableEdgeToEdge()`; the manifest uses `windowSoftInputMode="adjustResize"`; the
app targets SDK 35. There is **no `imePadding()` anywhere** in the launcher UI (only the HUD uses
`WindowInsets.safeDrawing`). `Scaffold`'s default content insets are system bars, which do not include
the IME.
*What the player sees:* on Android 15+, opening the keyboard in Settings → Accounts (the password field
sits low on the page) or in the Skins search can leave the focused field under the keyboard. Tapping
"Sign in with Ely.by" then requires dismissing the keyboard to find the button.
*Fix:* `Modifier.imePadding()` on the Scaffold content (or `contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime)`),
plus `imeNestedScroll` if the list should scroll the focused field into view.

**I-4 · Back during onboarding closes the app.**
`KryonRootApp` registers `BackHandler(enabled = selectedTabIndex != 0)` only *after* the onboarding
early-return (`MainActivity.kt:204-217`). Onboarding itself registers none.
*What the player sees:* first run, step 3 of 4, instinctive Back → the launcher disappears; the wizard
starts from scratch next launch and the typed name is gone.
*Fix:* `BackHandler` in onboarding: step > 0 → `step--`, else a confirm ("Leave setup? You can finish it later").

**I-5 · Same message, faster disappearance.**
`LaunchedEffect(state.statusBanner)` (`MainActivity.kt:183-188`) restarts its dwell timer only when the
*string changes*. Tap "Fix" twice with the same failure text, and the second banner inherits the first
timer — it can vanish in under a second.
*Fix:* key the effect on a monotonically increasing banner id in the state, not the text.

**I-6 · Heavy haptics on the two most-used controls.**
`KryonPrimaryButton` plays `HapticFeedbackType.LongPress` on every press (`KryonPrimaryButton.kt:82-84`);
the bottom nav plays the same on every tab tap (`MainActivity.kt:268`). `LongPress` is the strongest
feedback Android exposes; on many devices it is a double-buzz that reads as "warning".
*Fix:* `TextHandleMove` (a crisp tick) for tabs, `KeyPress`/`TextHandleMove` for the primary button.
*Reproduce:* tap tabs quickly — it feels like a rejection, not a selection.

**I-7 · Banner action targets are 32 dp.**
Copy and Dismiss are `IconButton(modifier = Modifier.size(32.dp))` (`KryonFeedback.kt:158-176`), side by
side. Material's minimum is 48 dp; two 32 dp targets adjacent on a phone means missed taps and
accidental copy-while-dismissing.
*Fix:* 48 dp boxes with 16-18 dp icons (visual size unchanged).

---

## 2. Play tab

**I-8 · The profile switcher is buried under diagnostics and creation buttons.**
Item order in `InstancesScreen.kt`: greeting (`:160`) → Play hero (`:188`) → mod-health (`:396`) →
performance card (`:400`) → 4-tier switcher (`:413`) → **three full-width create/import buttons**
(`:503`) → **profile carousel** (`:571`) → installed mods (`:630`).
*What the player sees:* with two profiles, changing profile means scrolling past a benchmark report, a
tier matrix and three buttons — often more than one screen. The hero says "Play world" but never
*which* world is next, and the selector is elsewhere.
*Fix:* put the profile carousel immediately under the hero (or a compact profile chip row inside it),
and move the create/import affordances behind a single "＋ New" action.
*Reproduce:* create a second profile, reopen the app, try to switch to it without scrolling.

**I-9 · "Play world" does not play.**
`onPlayInstance` opens the launch-checklist dialog (`:893`); the actual start is a second tap on
"Start Game" (`:974`).
*What the player sees:* tap Play → nothing happens except a checklist they have already satisfied
("Ready to Play!") → tap again. Two taps, every launch, forever.
*Fix:* when everything is ready, launch immediately and keep the checklist one long-press / "Details"
away. If the checklist must stay, label the first button "Check & play" so the two steps are honest.

**I-10 · "World" means profile here and save-file in Settings.**
"Your worlds, your way." (`:174`), "CURRENT WORLD PROFILE" (`:217`), "Your worlds" (`:578`), "Play world",
"Create my world" (`OnboardingScreen.kt:241`) — versus Settings → **Worlds** (`SettingsScreen.kt:445`)
which lists actual `saves/` worlds. (Also in the first audit; listed here because it is an interface
defect, not a copy nit.)
*Fix:* one vocabulary — **Profile** for the launchable unit, **World** only for saves.

**I-11 · A mod's version list can be 30 lines of text.**
`InstancesScreen.kt:761-765` renders `version.gameVersions.joinToString()` with **no `maxLines`** inside
a 300 dp-tall list. A mod that supports 1.13→26.4 prints every version in the row.
*Fix:* `maxLines = 1`, `overflow = Ellipsis`, and the full list in the detail sheet if ever needed.

**I-12 · The version dialog is a rigid 300 dp list.**
`:730` `LazyColumn(modifier = Modifier.height(300.dp))` inside an `AlertDialog` whose content does not
scroll. On a 640 dp-tall screen the title + 300 dp + footer sits at the very edge; at large system font
scales it exceeds it and the last rows are unreachable.
*Fix:* `heightIn(max = 300.dp)` with `weight(1f, fill = false)` in a `Column`, or a bottom sheet.

**I-13 · "Close" is disabled while busy, Back is not.**
In the same dialog the confirm button is `enabled = !state.isBusyOperation` (`:786-790`) while
`onDismissRequest` stays active — so the visible button says "not now" and the invisible gesture says
"yes". Same inconsistency in the create dialog (`:1042`).
*Fix:* pick one rule: either both disabled (with a "working…" note) or both free.

**I-14 · New-profile dialog can create a profile you cannot install.**
`CreateInstanceDialog` (`:1030-1091`): the version is chosen from chips; `suggestedVersion` may be a
version that is *not* in `availableVersions` (plan default `"1.21.1"` vs a manifest that has not loaded),
in which case **no chip is selected** yet Create stays enabled (`:1083`) and uses that version.
*What the player sees:* a profile whose version is not in the list, then a failed install later.
*Fix:* clamp `version` to the first available entry, disable Create while the chip set is empty, and put
a "Loading versions…" line in place of the chips.

**I-15 · Duplicate profile names are allowed, and names are unbounded.**
Create accepts any string, including an existing profile's name; the carousel then shows two identical
tiles (only the id differs). Rename (`:808`) likewise has no length cap or duplicate check.
*Fix:* reuse `ProfileNaming.unique` (already used for packs) and cap at ~32 chars with a counter.

**I-16 · "Free up space" destroys backups with one tap.**
`SettingsScreen.kt:692-697` says "Old backups beyond the newest two … are safe to delete";
`StorageCleaner.DEFAULT_KEEP_BACKUPS = 2` deletes every backup after the second **in the active profile**
(`cleanUpStorage` → `storageCleaner.clean(active.id)`, `KryonViewModel.kt:754`); the button (`:716-725`)
runs it immediately — no confirmation, no list of what will go, no undo.
`WorldBackupManager.MAX_BACKUPS_PER_INSTANCE = 10`, so a player who keeps ten restorable worlds loses
eight to a single tap on a button that reads like housekeeping.
*Fix:* confirm dialog listing "3 backups, 2 crash reports, 1 log — 412 MB", and raise the kept-backup
default to match the documented cap (or make it a slider).

---

## 3. Discover tab

**I-17 · The install button is a bare icon, below the touch minimum, and ambiguous when installed.**
`:356-369` — a `Button` whose entire content is an 18 dp `Download`/`Check` icon, with
`contentPadding(12.dp, 8.dp)` → ~40 dp tall, under the 48 dp guideline, with no label. When the mod is
already installed it renders a **check mark that still triggers a full reinstall** on tap.
*What the player sees:* a green tick reads as "done"; tapping it to "untick" re-downloads the mod.
*Fix:* a text button ("Install" / "Installed · reinstall?") at ≥48 dp, and make the installed state a
non-interactive badge with an overflow menu for "Reinstall" / "Change version".

**I-18 · The "PVP clients" shelf advertises features Kryon does not have.**
`:372-393` ends every search with Lunar/Badlion/Feather cards and this line:

> "Kryon's Android alternative: PVP HUD (**keystrokes + CPS + FPS**) in the quick menu, **plus the
> Kryon PVP Pack on the Play screen**."

Grepping the app: the only occurrences of "keystrokes"/"CPS" are these strings; the HUD has an FPS chip
and a gamepad, no keystroke or CPS widget (`game/PvpHudState.kt` documents that the CPS/LMB-RMB widgets
were *removed*), and **no "PVP Pack" exists anywhere**. The quick menu's actual items are gamemode,
keyboard, F5 camera, offhand, pad toggle, D-pad/joystick, Edit HUD, FPS, logs, look sensitivity.
*Why it matters most:* the project's standing rule is never to claim something that isn't measured or
shipped. This is the only place in the app that breaks it in the player's face.
*Fix:* rewrite to what exists ("FPS chip, quick gamemode/menu, full HUD editor"), or build the widgets.
Also: a shelf of desktop clients inside a mod browser is odd placement — move it to About.

**I-19 · "Results (N)" is one page, presented as the whole library.**
`:285-296` prints `Results (${state.searchResults.size})`, the client always sends `index=downloads`
and never an `offset` (deep-dive D11), and there is no "Load more".
*What the player sees:* "Results (30)" implying 30 matches exist; the 31st is unreachable.
*Fix:* "Top 30 by downloads" + Load more, and a sort control.

**I-20 · Search runs on a screen that cannot talk about offline.**
No connectivity check exists (deep-dive D3), so an offline search shows the skeleton, then
`"Modrinth error: … (429/UnknownHost) …"` in an auto-dismissing banner.
*Fix:* pre-flight check → "You're offline. Search needs internet; installed profiles still play."

---

## 4. Character (skins) tab

**I-21 · The "1,000+ skins" gallery is mostly generated names — and they all render as Steve.**
`OnlineSkinCatalog.featuredSkins` (`OnlineSkinCatalog.kt:232-268`) = ~20 curated names + name pools +
**200 synthesized combinations** ("CrimsonKnight", "AzureWolf", …). Previews are
`https://mc-heads.net/body/<name>`, which returns the default skin for names that do not exist; the
tiles use `AsyncImage` with no placeholder or error state (`SkinsScreen.kt:383-390`).
`SkinRepository.fetchOnlineSkin` (`SkinRepository.kt:97-102`) validates only the PNG's dimensions, so a
nonexistent name still "succeeds" and the banner says *"Applied skin 'CrimsonWolf'"* while the player
sees Steve.
*What the player sees:* a wall of identical Steves labelled "1,000+ skins", and Setup "succeeding" with
the wrong skin.
*Fix:* (1) only list names that resolve (probe `api.mojang.com/users/profiles/minecraft/<name>` or the
Ely.by lookup) and mark generated entries separately or drop them; (2) show a placeholder + "no skin
found" tile; (3) refuse a fetch that returns the default texture and say so.

**I-22 · "Nothing is downloaded until you tap Setup Skin" is false.**
`:289-291`. Every visible tile streams a body render (60+ requests on first paint).
*Fix:* "Previews stream from mc-heads.net — the skin file itself is only saved when you tap Setup."

**I-23 · Skin support is per profile, the skin is global, and the UI never says which.**
`KryonViewModel.kt:2646-2649` installs CustomSkinLoader into the **active** profile; the gallery and the
active skin are global (`filesDir/skins`). The Character tab shows no per-profile status, and the
button is enabled for a Vanilla profile even though the copy says "Needs a Fabric profile" (`:173-190`).
*Fix:* show "skin support: installed in <profile> / not installed", disable the button on Vanilla with
the reason inline, and offer "install in all Fabric profiles".

**I-24 · The search field has no keyboard hints.**
`SkinsScreen.kt:292-300`: no `KeyboardOptions` — autocorrect/capitalisation will mangle a player name
("dream" → "Dream" is fine; "xX_pvp_Xx" is not). Settings has the same gap (see I-30).

**I-25 · The gallery grid is hand-rolled rows with a fixed preview size.**
`:356-395` builds rows of `weight(1f)` tiles with 58×82 dp previews and no `LazyVerticalGrid`; on a wide
screen or with a large font scale the labels truncate to "Crimson…" while the tile still shows a
distinct skin, so two tiles can look identical.
*Fix:* `LazyVerticalGrid(GridCells.Adaptive(96.dp))` (needs the screen to become a grid root, or a
nested grid with fixed height) + label `maxLines = 2`.

---

## 5. Settings

**I-26 · Choosing a renderer does nothing until you press a button that is not about renderers.**
`selectedRenderer` is local state (`:184-185`); the only writer is the "Save Profile Display & Memory"
button (`:928-937`). Pacing, GUI scale, render distance, cheats and auto-boost mods all save
immediately.
*What the player sees:* tap "Kopper Zink (Vulkan)" → a check mark appears → leave Settings → come back →
the check mark is on the old renderer. Nothing was saved and nothing said so.
*Fix:* apply renderer on tap (it is a single enum), or move it into the same card as the save button and
label the button "Apply display, memory & renderer". Never let a radio group look applied when it isn't.
*Reproduce:* Settings → Advanced → tap Zink → back → Settings.

**I-27 · The heap label lies about the value that will be saved.**
Display: `(heapMb.roundToInt() / 64) * 64` (`:754-757`, truncation). Save:
`((heapMb.roundToInt() + 32) / 64) * 64` (`:930-931`, rounding).
*What the player sees:* label says **960 MB**, saved value is **1024 MB** (and vice versa around the
midpoint). Two different roundings of the same number in one card.
*Fix:* one `snapTo64(value)` used by the label, the slider (`steps`) and the save path.

**I-28 · The render-scale slider produces numbers like 39%.**
`:772-779`: `valueRange = 35f..100f, steps = 13` → 15 positions → 4.64% apart → the label shows 35, 40,
44, 49, 54… A settings screen that says "Game Resolution Scale: 44%" undermines every other number in it.
*Fix:* `steps = 12` (35, 40, … 100) or snap to 5%.

**I-29 · Settings has no way out of a half-finished form but losing it.**
Combined with I-2: the account form (username/email/password/2FA) and the advanced panel are `remember`
only, so rotation or a tab hop discards them silently.
*Fix:* `rememberSaveable` for text fields; keep the password out of the saved bundle by prompting again
(security trade-off worth stating in code).

**I-30 · Username, email and password fields have no input types.**
`SettingsScreen.kt:283-345`: no `KeyboardOptions` on any of them — so the username field capitalises and
autocorrects a Minecraft name, the email field opens a text keyboard instead of the email keyboard, and
there is no "Next" action to move from email to password. The password is masked
(`PasswordVisualTransformation`, `:319`) but has no show/hide toggle.
*Fix:* `KeyboardType.Ascii` + `autoCorrect = false` + `capitalization = None` for the username;
`KeyboardType.Email` + `ImeAction.Next` for the email; `KeyboardType.Password` + `ImeAction.Done` for
the password, plus a visibility toggle.

**I-31 · "Advanced Runtime & Renderers" collapses on rotation and forgets it was open.**
`:170` `showAdvanced` is `remember`; the section is where renderers, JRE import and LWJGL import live.
*Fix:* `rememberSaveable`.

**I-32 · No export/diagnostics entry point in the launcher.**
Deep-dive D16 in interface terms: Settings ends with About (version, credits, licences) and there is no
"Export logs" / "Open latest log". The crash dialog is the only place a player ever sees a log.
*Fix:* one row: "Export logs (zip)" sharing via `ACTION_SEND`.

---

## 6. Onboarding

**I-33 · The primary action is inside the scroll, so it can be off-screen.**
`OnboardingScreen.kt:204-247`: the Next/Create row is the last child of a `verticalScroll` Column.
On a 640 dp-tall device at a large font scale, or with the keyboard open on step 2, "Create my world" is
below the fold.
*Fix:* pin the navigation row to the bottom (`Column` with `weight(1f)` scrollable content + fixed
footer), and `imePadding()` it.

**I-34 · The player name silently stops at 16 characters.**
`:382-388`: `onValueChange = { if (it.length <= 16) ... }` — no counter, no hint, no error. A 17th
character simply does not appear; on a phone that reads as a broken key.
*Fix:* accept and truncate on blur with a "16 max" counter, or show `supportingText`.

**I-35 · "Skip" is available on every step, but the version step is where skipping hurts most.**
`:158-168` shows Skip on steps 0–2 only, i.e. also while the player is choosing a Minecraft version —
skipping there silently creates the recommended profile instead.
*Fix:* keep Skip on step 0 only, or name the consequence: "Skip → a balanced 1.21.1 profile will be
created".

---

## 7. In-game HUD (the part players live in)

**I-36 · The chat bar can be dragged off-screen and never comes back.**
`GameKeyboard.kt:256-262` positions the bar at `Alignment.TopStart` with `offset(offsetX, offsetY)`;
the drag handler (`GameActivity.kt:1858-1861`) is `offsetX += dx; offsetY += dy` — **no clamping** — and
the offsets are plain `remember` in the activity.
*What the player sees:* one careless drag and the chat bar is gone for the rest of the session; the
keyboard still opens, the messages still send, but there is nothing on screen.
*Fix:* clamp to the window minus the bar's size, and reset on `onConfigurationChanged`.

**I-37 · The chat bar overlaps the top bar on small landscape screens.**
Chat bar: `TopStart`, `fillMaxWidth(0.54f)` with `widthIn(min = 300.dp, max = 480.dp)`.
Top bar: `Alignment.TopCenter` (`BedrockHudChrome.kt:780`). On a 640×360 dp window the chat bar is
~345 dp wide from x=0, and a centred top bar of ~200 dp starts around x=220 — they collide, and the
later-drawn one wins.
*Fix:* give the chat bar a default below the top bar (offset y), or measure the top bar and animate it
away while chat is open.

**I-38 · The drag handle is a 16 sp glyph with 2 dp padding.**
`GameKeyboard.kt:276-286`: roughly a 20×22 dp target for the only way to move the bar.
*Fix:* 44 dp transparent hit area around the glyph.

**I-39 · HUD labels still speak PC.**
"Camera (F5)" (`:1024`), "Offhand (F)" (`:1035`), "Pause / Back (Esc)" (`:821`). On a touch device the
key name is noise; on a keyboard+mouse device the HUD is hidden anyway, so the keys are shown to the
audience that cannot use them.
*Fix:* "Camera view" / "Offhand" in the touch HUD; keep the key names in the hardware-mode HUD only.

**I-40 · HUD text contrast: one colour fails AA wherever it is used as text.**
`HudPalette.Slate500 = #64748B` is used for text at `BedrockHudChrome.kt:557`, `:1794` and
`GameKeyboard.kt:307`. Measured against the panels it sits on: **4.08:1** (`#0B0D14`), **4.03:1**
(`#0B0F17`), **3.52:1** (`#151E2C`) — below 4.5:1 for 11–12 sp text.
*Fix:* `Slate400` (#94A3B8, 7.5:1) for anything smaller than 14 sp.

**I-41 · Pause dialog buttons are 46 dp tall.**
`BedrockHudChrome.kt:706-731`: two `height(46.dp)` clickable boxes. Two dp under the guideline, and this
is the dialog that decides whether a session continues.
*Fix:* `heightIn(min = 48.dp)`.

**I-42 · Console drawer is a fixed 260 dp panel.**
`:2545`: fine at 720p landscape, tight on a short window with the top bar and the pad underneath.

---

## 8. Light theme: hardcoded colours fail hard (measured)

Five places hardcode a status colour instead of using the theme (`ModHealthCard.kt:46`,
`PerformanceCard.kt:347-348`, `PerformanceCheckCard.kt:149`, `InstancesScreen.kt:921`). They are used as
**text** colours. Measured against Catppuccin Latte's surfaces:

| Colour | Where | On light surface | On light card |
|---|---|---|---|
| `#E8B44A` (warning amber) | mod health, verdict "playable" | **1.87:1** | **1.68:1** |
| `#F5B942` (warning amber) | performance check action | **1.73:1** | **1.56:1** |
| `#4FD08B` (green "smooth") | benchmark verdict | **1.92:1** | **1.73:1** |

Under 2:1 means effectively invisible. The only light theme therefore turns every warning and every
"this is smooth" verdict into a ghost.

Also measured, the *theme-derived* colours that use alpha reductions:

| Theme | `onSurfaceVariant` at 70% alpha on a card |
|---|---|
| Kryon Signature | **4.04:1** (below AA) |
| Catppuccin Latte | **3.32:1** (below AA) |
| AMOLED | 4.98:1 ✓ |
| Rosé Pine | 4.86:1 ✓ |
| Fluent Dark | 5.46:1 ✓ |

*Fix:* replace the five literals with semantic roles (`tertiary` for warnings, a real success container)
and stop reducing label alpha below ~0.85 for anything under 14 sp. A one-line unit test can assert
"every severity colour ≥ 4.5:1 against `surfaceContainer`" for all five presets.

---

## 9. Destructive actions — the confirm matrix

| Action | Where | Confirm? | Undo? |
|---|---|---|---|
| Delete profile (with mods + worlds) | `InstancesScreen.kt:844-857` | Yes ("permanently deletes…") | No |
| Delete one skin | `SkinsScreen.kt:531` | Yes | No |
| Remove account | `SettingsScreen.kt:1229` | Yes | No |
| Delete a world backup | `SettingsScreen.kt:651-654` | Yes | No |
| **Free up space (deletes backups 3…10)** | `SettingsScreen.kt:716-725` | **No** | **No** |
| **Fix mod issues (disables jars)** | `ModHealthCard.kt:92-94` | **No** | **No** |
| Apply Max speed preset | `PerformanceCheckCard.kt` | n/a (safe) | Yes |
| Clear crash report ("Copy & Clear") | `MainActivity.kt:507-515` | n/a | No |

Two entries need work: I-16 (storage) and the mod repair (a "Fix" that disables files should list which
ones, or at least offer the existing undo banner).

**I-43 · The mod-health card hides issues beyond four.**
`ModHealthCard.kt:88-95`: `issues.drop(1).take(3)` with no "+N more" line. Six problems are shown as four.
*Fix:* append "and %d more" (tap → full list).

**I-44 · Two performance-feedback surfaces with two different voices.**
`PerformanceCard.kt:199-250` (benchmark card: "Send Performance Feedback", dialog with a note field) and
`SettingsScreen.kt:1113` (`PerformanceFeedbackCard`: preview, Send, Share). Both send the same payload
since the merge, but the copy, the state labels and the affordances differ, and a player who has
measured a session sees both.
*Fix:* one card. Keep the note field (better data) and drop the duplicate entry point.

**I-45 · Text links are 14 dp tall tap targets.**
Three places put a bare `Text` with `.clickable` where a real control belongs:
`DiscoverScreen.kt:428` (the desktop-client site link), `SettingsScreen.kt:356-362`
("Forgot password?" at `:358`, "Create account" beside it), and the same pattern in the About dialog's
licence rows.
A `labelSmall` line is ~14–16 dp tall, so the hit area is a third of the minimum.
*Fix:* `Modifier.clickable` + `padding(vertical = 12.dp)` (bigger invisible target), or a `TextButton`.

---

## 10. Copy that overpromises or misleads

1. `DiscoverScreen.kt:390` — "keystrokes + CPS + … Kryon PVP Pack" (**neither exists**). ← I-18
2. `SkinsScreen.kt:283` — "Online Skins Gallery (1,000+)" where ~200 entries are synthesized names. ← I-21
3. `SkinsScreen.kt:289` — "nothing is downloaded until you tap Setup Skin"; previews are downloads. ← I-22
4. `SettingsScreen.kt:692-697` — "…are safe to delete" (they are, but the count is 8 backups). ← I-16
5. `InstancesScreen.kt:742` — "Compatible with Minecraft X • Loader" (a claim about a list the launcher
   trusts Modrinth for; fine, but it should read "Modrinth lists this for X • Loader").
6. Tier chips "≤60 FPS" (`:483-490`) — a promise in a UI whose own philosophy is "measured, not promised".
   Softer: "targets 60".
7. `CreateInstanceDialog` — "Minecraft Version (1.13+ — LWJGL 3 engine)" while the first chips are "26.4.1";
   a player who reads "1.13+" and sees 26.x stops trusting the list. Say "newest first; 1.13 is the
   oldest this engine can run".
8. `PerformanceCheckCard.kt:76-79` — "the options.txt it will launch with" is accurate, but nothing on
   the Play tab says the launcher *owns* those keys (deep-dive D4).
9. Hero "Balanced settings · 75% render scale" while the launched session may run a different scale after
   the GUI-scale raise (the comment at `:263-268` acknowledges the plan is used — this one is correct,
   keep it as the model for the others).

---

## 11. What should be fixed first (one PR, ~1 day)

| Order | Item | Why |
|---|---|---|
| 1 | I-18 false PVP claims | It is the only place the app lies; delete or build |
| 2 | I-16 storage delete confirm + keep 10 | One tap can destroy 8 restorable worlds |
| 3 | I-26 renderer saves only via a mislabelled button | Makes a whole settings section feel broken |
| 4 | I-2 state loss on tab switch (list states + saveable forms) | Touches every session |
| 5 | I-3 imePadding | Every text field |
| 6 | I-4 onboarding Back | First five minutes |
| 7 | I-21/I-22 skins gallery honesty | The tab's whole premise |
| 8 | I-1 banner overlay instead of layout shift | Feels like jank on every action |
| 9 | I-17 install button label + tap size | The most-tapped control in Discover |
| 10 | §8 hardcoded colours → theme roles | The light theme is currently broken |

Everything here is a Compose-level change in `app/src/main` with no new dependency and no engine work.
Items 1, 2, 3 and 8 are each small enough to land with a test (a string assertion, a `StorageCleaner`
keep count, a colour-contrast unit test, none needing a device).

---

## 12. Verification checklist (30 seconds each, on your phone)

1. **Banner shift** — Settings, toggle "Reduced Launcher Animations" twice; the page should not move. (I-1)
2. **State loss** — Settings → scroll to Storage → Character → Settings; still at the top? (I-2)
3. **Renderer lie** — Advanced → tap Zink → leave and return; check mark back on the old one? (I-26)
4. **Storage delete** — Storage → "Free up space" with 5+ backups; any confirmation? (I-16)
5. **Skins** — Character → look for repeated Steve tiles and a tile whose Setup says "Applied 'CrimsonWolf'". (I-21)
6. **Install button** — Discover → search "sodium" → the button is an icon only, and shows a tick after install. (I-17)
7. **Onboarding Back** — fresh install (or Settings → clear data): press Back on step 3. (I-4)
8. **Keyboard** — Settings → Accounts → tap the password field on Android 15: is it above the keyboard? (I-3)
9. **Chat bar** — in-game → open chat → drag the ⠿ handle to the corner until it disappears. (I-36)
10. **Light theme** — switch to Catppuccin Latte and open the mod-health card with a warning. (I-41/§8)

---

## 13. Fix status — 2026-12-27 (implementation round)

Every finding above was re-read against the code before touching it; this table is the honest
state of the tree, not a plan. `kotlinc` parsed the whole `app/src/main` tree after the last edit
(no syntax errors), but that is **not** a Gradle build: this sandbox has no Android/Compose
classpath, so type-checking, unit tests and any device behaviour still have to come from CI and
the phone. Nothing here is claimed as verified on a device.

### Fixed in the source (cause, not symptom)

| ID | What changed | Where |
|---|---|---|
| I-1 | Banner moved out of `topBar` into an overlay on the content Box | `MainActivity.kt` |
| I-2 | `SaveableStateHolder` per tab + `SettingsScratch` for the account forms | `MainActivity.kt`, `SettingsScreen.kt` |
| I-3 | `Modifier.imePadding()` on the Scaffold (edge-to-edge is on) | `MainActivity.kt` |
| I-4 | `BackHandler` walks back a wizard step | `OnboardingScreen.kt` |
| I-6 | `TextHandleMove` instead of `LongPress` on tabs and the primary button | `MainActivity.kt`, `KryonPrimaryButton.kt` |
| I-7 | Banner actions are 48 dp | `KryonFeedback.kt` |
| I-8 | Profile switcher moved directly under the greeting | `InstancesScreen.kt` |
| I-9 | First tap on Play launches when nothing is missing | `KryonViewModel.playActiveInstance` |
| I-10 | "Profile" = launchable unit, "World" = saves only | `InstancesScreen.kt`, `OnboardingScreen.kt` |
| I-11 | Version rows: `maxLines = 1` + ellipsis | `InstancesScreen.kt` |
| I-12 | `heightIn(max = 300.dp)` instead of a hard 300 dp | `InstancesScreen.kt` |
| I-13 | Close and Back now behave the same in the version dialog | `InstancesScreen.kt` |
| I-14 | Version clamped to the loaded list, Create disabled while it loads | `InstancesScreen.kt` |
| I-15 | `ProfileNaming.unique` + 32-character cap with a counter | `InstancesScreen.kt` |
| I-16 | Confirmation dialog listing what is deleted; keep count 2 → 5 | `SettingsScreen.kt`, `StorageCleaner.kt` |
| I-17 | Install button: label + 48 dp minimum | `DiscoverScreen.kt` |
| I-18 | PVP shelf copy replaced with what the HUD actually has | `DiscoverScreen.kt` |
| I-19 | "Top N by downloads" instead of "Results (N)" | `DiscoverScreen.kt` |
| I-20 | Offline search says "you're offline", not `UnknownHostException` | `KryonViewModel.searchModrinth` |
| I-21/I-22 | Synthetic 200-name pool deleted; honest count, honest copy, fallback tile | `OnlineSkinCatalog.kt`, `SkinsScreen.kt` |
| I-23 | Per-profile skin-support status; button disabled on Vanilla with the reason | `SkinsScreen.kt` |
| I-24/I-30 | `KeyboardOptions` on every name/email/password/search field | `SkinsScreen.kt`, `SettingsScreen.kt`, `OnboardingScreen.kt` |
| I-25 | Tile drives the art (no fixed 58×82 dp), name gets two lines | `SkinsScreen.kt` |
| I-26 | Renderer persists on tap (`updateInstanceRendererOnly`) | `SettingsScreen.kt`, `KryonViewModel.kt` |
| I-27 | One `snapHeapMb()` for label and save path | `SettingsScreen.kt` |
| I-28 | `steps = 12` → 35/40/45…100 | `SettingsScreen.kt` |
| I-31 | `showAdvanced` survives rotation | `SettingsScreen.kt` |
| I-33 | Wizard footer pinned; content scrolls; `imePadding()` | `OnboardingScreen.kt` |
| I-34 | Player-name limit shown as `n/16` + why | `OnboardingScreen.kt` |
| I-35 | Skip hidden on the version step | `OnboardingScreen.kt` |
| I-36 | Drag clamped to the HUD layer (self-correcting, not just delta-limited) | `HudDragClamp.kt`, `GameKeyboard.kt`, `GameActivity.kt` |
| I-37 | Chat bar starts one top-bar height down | `GameActivity.kt` |
| I-38 | Drag handle is a 48 dp box | `GameKeyboard.kt` |
| I-39 | HUD labels no longer name desktop keys | `BedrockHudChrome.kt` |
| I-41 | Pause-dialog buttons 46 → 48 dp | `BedrockHudChrome.kt` |
| I-42 | Console drawer: 62% of height, capped at 320 dp | `BedrockHudChrome.kt` |
| I-43 | "+N more issues" line under the four shown | `ModHealthCard.kt` |
| I-44 | One feedback surface (Settings, with the note field); Play points at it | `PerformanceFeedbackCard.kt`, `PerformanceCard.kt` |
| I-45 | Text links and chips reach 48 dp | `AboutScreen.kt`, `DiscoverScreen.kt`, `SettingsScreen.kt` |
| §8 | Hardcoded amber/green → `KryonStatus` theme roles; 70 %-alpha body text → full colour; `Slate500` text → `Slate400` | `KryonTheme.kt`, `ModHealthCard.kt`, `PerformanceCard.kt`, `PerformanceCheckCard.kt`, `InstancesScreen.kt`, `BedrockHudChrome.kt`, `GameKeyboard.kt` |

### Still open

| ID | Why it is not in this round |
|---|---|
| I-5 | Needs a monotonic banner id in `KryonUiState`; ~60 `copy(statusBanner = …)` call sites would have to bump it. Doing it halfway (a counter bumped in three places) would be a lie about the rest. |
| I-29 | The half-typed form now survives a tab switch (I-2), but there is still no explicit "discard" control. |
| I-32 | "Export logs (zip)" needs a `FileProvider`, a `file_paths.xml` and a share sheet — a new surface with no way to test it in this sandbox. |
| I-40 | Every text use of `Slate500` is gone; one 13 dp icon keeps it (3.5:1, above the 3:1 floor for non-text). |

### What still has to be proved on hardware

The whole §12 checklist, plus: single-tap launch on a profile that is fully installed (I-9), the
chat bar staying on screen after a hard drag (I-36), and the pause dialog at a 1.3 font scale (I-41).

## 14. Edit-HUD v2 — 2026-12-27 (second implementation round)

Round 1 (§13) fixed the *behaviour* of the editor: empty-space drag no longer moved the
selected control, the 8 dp snap grid became visible, and `Done` saves on every exit path.
The layout itself was still the problem, and this section is what changed about it.

### What was wrong with the old pane

- **Selecting a control was the hard part.** A two-column grid of 48 dp cards, five rows of
  them, inside a `verticalScroll` column that is ~310 dp tall in landscape. Half the
  controls — and everything below them — needed a scroll, and switching between two
  controls meant scrolling up and down again. Meanwhile the controls themselves are small,
  overlap at the screen edges, and are partly behind the inspector.
- **Selection was a 1 dp grey border becoming a 2 dp blue one.** On a textured world that
  is not "selected", it is "one of the buttons".
- **Everything was in one column.** Selection grid + position pad + two sliders with their
  ± rows + the entire mod-key list + reset + the snap toggle, all stacked: three screens of
  scroll for a phone held sideways.
- **The rail's buttons were 36 dp**, below the 44 dp minimum that the `Done` button's own
  comment called out — in the single most-tapped surface of edit mode.
- **The entry point was one of eight equal tiles** in the quick menu, labelled "Edit HUD",
  with no indication of what it did or that it was the reason to open the menu at all.

### What it is now

- **One 34 dp strip of every control**, horizontally scrolling, always on screen, and it
  follows the selection when the selection changes on the HUD itself (tap or drag). All 10
  built-ins plus every mod/custom key, in one line.
- **Previous / next control arrows in the header**, with "Control 3 of 12" beside the name.
  Every control is two taps away without aiming at it.
- **Three collapsible sections** — POSITION, SIZE & OPACITY, MOD & CUSTOM KEYS — one open
  at a time (or none). Collapsed rows still carry their live value
  (`x 0 · y −48 dp`, `100% · 100%`, `2 keys`), so closing a section hides the controls, not
  the state.
- **Selection you can see**: a 16 % sky fill under the control plus the 2 dp border, so the
  control being edited reads as selected against a busy world.
- **Rail: 44 dp wide buttons** (40 dp tall so six buttons, `Done`, the grip and the spacing
  still fit in a 320 dp-tall landscape window without scrolling); `Done` is 44×48.
- **Primary entry**: a full-width "Edit HUD — move, resize and hide the on-screen controls"
  row at the top of the quick menu, 46 dp tall, the largest target in the menu.

### Not done, on purpose

- No drag-to-resize handles on the controls themselves. Corner handles on a 44 dp round
  button would be smaller than the touch slop and would fight the drag-to-move gesture that
  already works; size lives on a quantised slider with a hold-to-repeat ± row.
- No separate "cancel". The editor autosaves on `Done`/Back and every edit is undoable from
  the rail, which is the same guarantee with one less thing to press.

### Verified / not verified

`BedrockHudChrome.kt` and `BedrockControlsOverlay.kt` pass the syntax+symbol gate used in
this workspace (a full Gradle build is not available here, and `android-ci.yml` only runs on
`main`). Nothing here has been seen on a device: chip strip scroll-follow, the collapsed-row
values and the 44 dp rail all need a five-minute check on the phone.
