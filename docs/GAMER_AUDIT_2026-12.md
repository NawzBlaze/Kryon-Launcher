# Kryon Launcher — Gamer's Product Audit

**Build reviewed:** `b667e95` (v1.3.7, the merge of PR #142)
**Reviewer's seat:** a player, not an engineer. Same hands, same phone, same impatience.
**Repo at audit time:** 12 Gradle modules · 197 Kotlin files · 48,208 lines · 77 test files · `minSdk 26` / `targetSdk 35`

> **Second pass:** `docs/USER_NEEDS_DEEP_DIVE_2026-12.md` goes below the screens (installers, launch
> preparation, storage layout, accounts, HUD input) and **corrects three claims** in this document —
> see its §7.

---

## 0. How this review was done — and what it is not

I could not install the APK on a physical phone from this environment, so **nothing here is an FPS
claim, a "feels smooth" claim, or a benchmark result.** Any number about frame rate belongs to the
Performance check on a real device, not to this document.

What I did instead is the next most honest thing: I walked the app the way a player walks it —
install → first screen → profile → mods → launch → inside the game → exit → settings — and read the
exact code behind every step: the composable that draws it, the view-model function that decides it,
and the string the player actually reads. Every finding below cites where it happens, so it can be
checked rather than believed.

That is why the findings are about **what a player hits**, not about code hygiene. The engineering
pass already exists in `docs/archive/AUDIT_2026-12.md`; this is the other half.

---

## 1. The first ten minutes, as a player

| # | What I do | What happens now | Verdict |
|---|---|---|---|
| 1 | Install and open | Onboarding, 4 steps: Welcome → Your player → Version → Performance | Good: short, no wall of text |
| 2 | Name my player | Offline username only. Nothing says "you cannot join online servers with this" | **Gap** |
| 3 | Pick a version | 1.13+ list, with the Java major shown per version | Good |
| 4 | Pick a tier | Potato/Low/Balanced/High, each with scale % and FPS ceiling | Good |
| 5 | Tap "Create my world" | Lands on Play. Hero card says "CURRENT WORLD PROFILE", section says "Your worlds" | **Confusing**: is this a world or a profile? |
| 6 | Tap Play | Launch preview: "Setting up Engine…", "1-Tap Download & Verify", "Start Game", "Why can't I play yet?" | Good — this is the best screen in the app |
| 7 | Watch the download | Progress bar, stage text, **no cancel button anywhere** | **Gap** |
| 8 | Download fails once | Banner: `Game install failed: java.net.UnknownHostException: …`, auto-dismisses in 9 s | **Gap** |
| 9 | Get in-game | Bedrock-style pad, pause menu, chat, quick actions, edit HUD, FPS toggle, look sensitivity | Excellent |
| 10 | Plug in a Bluetooth controller | Launcher detects it and hides the touch pad, then the controller does nothing | **Gap** |
| 11 | Want to show a friend the base | No screenshot button, no gallery, no share | **Gap** |
| 12 | Come back next week | Nothing tells me a newer Kryon exists | **Gap** |
| 13 | Try to join a server | Offline account cannot. No Microsoft sign-in offered (removed in 0.7.7, code still present) | **Blocker** |

Scorecard, grading the parts a player actually feels:

| Area | Grade | Why |
|---|---|---|
| First-run setup | **A−** | 4 steps, real choices, no dead ends — but it never mentions accounts |
| In-game controls & HUD | **A** | Comparable to dedicated PvP clients; hold-bugs fixed, editor has undo/redo |
| Performance tooling | **A−** | Measured, honest, now reversible — but the benchmark is hard to trigger deliberately |
| Mod library | **B** | Modrinth search is fast and version-scoped; no sort, no updates, no install preview |
| Online play | **D** | Offline/Ely.by only; the code for Microsoft auth exists but is unreachable |
| Trust & recovery | **B−** | Excellent backups/storage cleaning; poor at "what do I do now?" after a failure |
| Polish & copy | **B** | Voice is warm and consistent; two words ("world"/"profile") fight each other |

---

## 2. Gaps — every one I hit, in priority order

Severity: **P0** = stops a player from doing something they came for · **P1** = costs them time,
trust or patience every session · **P2** = papercut.

### P0-1 · No official account, and the code for it is stranded
`SettingsScreen.kt:296-300` carries the comment *"Microsoft sign-in is intentionally absent for now
(removed in 0.7.7)"*, while `KryonViewModel.kt:191-193` still holds `microsoftDeviceCode`,
`microsoftVerificationUrl`, `isWaitingForMicrosoftLogin` and `:3619 startMicrosoftSignIn()` /
`:3678 cancelMicrosoftSignIn()` — **no screen calls either function.** So today: offline and Ely.by
accounts only, which means no Hypixel-class servers, no Realms, no official skin/cape entitlement.

*Why it hurts:* a gamer's default next question after "it runs" is "can I play with friends on a
real server". Right now the answer is no, and the launcher never says so until the join fails.

*Fix, pick one and be explicit:* (a) finish the device-code flow behind a card that states plainly
what it unlocks, or (b) delete the dead state + functions and put one honest sentence on the
Accounts card: *"Online servers & Realms need a Microsoft account — not supported yet. Ely.by works
for servers that accept it."* Leaving dead-but-real-looking auth code is the worst of both worlds.

### P0-2 · An install can be started but never stopped (and the dialog traps you)
`InstancesScreen.kt:151` computes `actionsLocked = state.isBusyOperation || installProgress != null`
and disables every button on the screen while a download runs. `KryonViewModel` cancels exactly
three kinds of job — `microsoftLoginJob` (`:3620`, `:3679`) and the two search jobs (`:3848-3869`).
There is **no cancel path for an install**; and during the engine/runtime download the dialog is
explicitly made unescapable — `dismissOnClickOutside = false`, `dismissOnBackPress = false`
(`InstancesScreen.kt:893-900`) and the Cancel button is removed (`:983-986`). Resume, at least, does
exist: finished files are sha1-verified and kept, so pressing Install again continues where it stopped.

*Why it hurts:* a 400 MB modpack on patchy mobile data is the normal case, not the edge case. The
only exits are wait it out or kill the app — and killing mid-install is exactly when players get
scared about their data. (The MrpackInstaller already rolls back a *failed* install; the player
cannot trigger that path on purpose.)

*Fix:* a `Job` handle on the install, a "Cancel" text button inside the progress card, and reuse the
existing rollback when cancelled. Show "Cancelled — nothing was changed" when it unwinds.

### P0-3 · The launcher never tells you it has been updated
No reference to `api.github.com` or `releases/latest` exists anywhere in `app/src/main` — I grepped
the whole tree. Updates are discovered by remembering to visit the site.

*Why it hurts:* every bug fixed in 1.3.5/1.3.6/1.3.7 is invisible to the phone that still runs 1.3.4.
It also breaks the feedback loop: you ship a fix, the person who reported it never learns.

*Fix:* one `HEAD`/`GET` on `releases/latest` at most once per 24 h, cached; if newer, a dismissible
row above the Play hero: *"v1.3.8 is out · 2.5 MB · what changed"* → opens the APK. No auto-download,
no nagging. This is the highest trust-per-line-of-code feature in the whole report.

### P1-4 · "World" and "profile" are used for the same thing, and "world" already means a save
`InstancesScreen.kt:174` says *"Your worlds, your way."* / *"Pick up where you left off."*;
`:217` labels the hero **"CURRENT WORLD PROFILE"**; `:578` heads the instance carousel **"Your
worlds"**; `OnboardingScreen.kt:387` mixes both in one field label: **"World / Profile Name"**. Then
`SettingsScreen.kt:445` has a **Worlds** section that means actual `saves/` folders — backups,
import, export.

*Why it hurts:* the two most different nouns in the app are the same word. A new player reads "Your
worlds" as survival saves, taps one expecting to resume a save, and gets a Java runtime profile.

*Fix, one vocabulary, everywhere:* **Profile** = version + loader + mods + settings. **World** =
what you build inside it. Play tab becomes "Your profiles"; the hero label becomes "CURRENT PROFILE";
onboarding field becomes "Player name" + "Profile name" as two separate fields. `Max speed mode` and
Performance copy already speak "profile" correctly — it is only the Play tab and onboarding that drift.

### P1-5 · Installing a mod never asks, and never shows what comes with it
`KryonViewModel.kt:1050-1059 requestInstallProject()` goes straight to `installModrinthProject()`.
The only pre-install dialog in the app is for shaders on POTATO/LOW tiers. Dependencies **are**
resolved and auto-installed, but the player only learns that *afterwards*, from a banner
(`:2503 "Installing missing mod dependency: …"`). No download size, no list, no "this will also add
Fabric API".

*Why it hurts:* the single most common support question in mobile launchers is "why did installing
one mod add five files". Silent dependency installation is correct behaviour with the wrong timing.

*Fix:* a small confirm sheet — mod name, size, "also installs: …" (deps from the existing resolver),
target profile, and Install/Cancel. Same in the shader path so there is one pattern, not two.

### P1-6 · Installed mods never age
`InstalledResource` (`core/model/MinecraftInstance.kt:23-30`) already stores `version` and
`modrinthProjectId` per file — everything needed to ask "is there a newer release for this profile".
Nothing does. `docs` mention "outdated" only in a comment inside `ModDependencyResolver`.

*Why it hurts:* mod bugs get fixed upstream every week; a 1.21.1 Fabric profile pinned to
Sodium 0.5.x stays on it forever. Players end up reinstalling from scratch because the launcher has
no maintenance story.

*Fix:* "Check updates" on the Installed mods header → one bulk Modrinth call (`?ids=`, already the
same client) → per-mod "0.6.13 → 0.6.14" with one-tap update that keeps the old jar until the new one
verifies. Most of the plumbing is already in the version picker at `InstancesScreen.kt:709`.

### P1-7 · The 60-second benchmark is real, but hard to ask for
The measurement exists and is good: `PerformanceCard.kt:145-148` shows avg / worst second / 95th /
stutter / scale, and `:102` / `:195` offer *"Measure on next launch"* and *"Re-measure"*. But you
cannot say "run it now, for 60 seconds, and show me the number". A player who just applied **Max speed
mode** — the exact feature 1.3.7 shipped — has no direct way to prove it worked.

*Why it hurts:* the launcher's honest differentiator is "measured, not promised". If measuring takes a
launch plus a return, most players will never do it, and the honesty is spent on nobody.

*Fix:* an explicit **"Run 60s test"** button beside Apply/Undo that launches the game with a visible
`FPS test · 43 s left` strip in the HUD, returns to the launcher on completion, and shows the report
directly under the preset that was applied — with a one-line before/after when a previous report for
that profile exists ("worst second 41 → 58"). This is also the most shareable screenshot the app
could produce.

### P1-8 · No screenshot, no gallery, no share
No `MediaStore`, no `ScreenCapture` usage anywhere in `app/src/main`. In-game F2 goes nowhere a player
can find, and there is no HUD button for it.

*Why it hurts:* for a mobile Minecraft launcher, screenshots are word-of-mouth. Every player who posts
"look, 60 FPS on my C1" is a free ad; right now they have to use the system recorder and fight the HUD.

*Fix:* HUD quick-action "Screenshot" + F2 → PNG into `Pictures/Kryon`, then a share sheet with the
image and one line of context (device, tier, current FPS). On a crash, offer the same for a
"HUD + log" composite so bug reports get real.

### P1-9 · A controller works, but the launcher never says so
**Corrected in the deep pass** (`docs/USER_NEEDS_DEEP_DIVE_2026-12.md`, D13): gamepad buttons, both
sticks, both triggers and mouse events *are* mapped (`GameActivity.kt:2255-2360` via
`GlfwInputMapper`). What is missing is everything around it: `hardwarePcMode` is `keyboard && mouse`
only (`:766-770`), so with a controller and no keyboard the **touch pad stays on screen over the
controller-driven camera**; there is no "controller connected" indicator, no remapping, no rumble.

*Fix:* a `hardwareGamepad` state that hides the pad (with the existing manual override), one HUD chip
naming the controller, and a remap sheet over the already-present `GlfwInputMapper`.

### P1-10 · Discover is one page, one sort, and it never retries
**Corrected in the deep pass** (D11): `ModrinthClient.search()` already sends `index=downloads`
(`:119`), so popular-first is what players get — there is no way to choose another sort, and the UI
never sends an `offset`, so **every search is page 1 and nothing more** (`DiscoverScreen.kt:155-228`).
A 429 or flaky connection surfaces as `"Modrinth error: … (429): {json}"` in a banner that clears
itself, with no retry in the client.

*Fix:* sort chips (downloads / updated / newest), offset + "Load more", one retry with backoff, and a
rate-limit-specific line.

### P2-11 · Errors are one-line, raw, and they vanish
Install failures pipe exception text straight to the banner:
`KryonViewModel.kt:2197 "Game install failed: ${vanillaResult.exceptionOrNull()?.message}"`. The
banner auto-clears after 9 s for errors (`core/model/StatusTone.kt:59-65`, `MainActivity.kt:183-188`),
and launcher banners have no copy affordance — only the crash dialog has Copy/Share
(`KryonFeedback.kt`).

*Why it hurts:* `UnknownHostException` is not a sentence a player can act on, and by the time they
find a friend to ask, the message is gone.

*Fix:* keep the raw text but lead with the action — "No internet — check your connection and try
again" + "Details" expanding a copyable block. Error banners should not auto-dismiss at all; a
dismiss tap is one gesture and the information is worth more than the pixels.

### P2-12 · Onboarding never mentions accounts, and offline is the silent default
`OnboardingScreen.kt:114` is the four-step list; the player name step (`:361-394`) collects a name with
no mention that this account is offline-only.

*Fix:* one line under the name field — "Offline name. To join online servers later, add an Ely.by
account in Settings → Accounts." Honesty at the moment of choice beats a compatibility paragraph
nobody reads at `SettingsScreen.kt:1129`.

### P2-13 · `lastPlayedEpochMs` is written and never shown
`KryonViewModel.kt:3258` updates it on every launch; `MinecraftInstance.kt:120` carries it; **no UI
reads it.** The hero card therefore cannot answer "what did I play last, and when".

*Fix:* one subtitle line — "Last played 2 days ago · 47 min this week". Zero new storage, and it makes
the Play tab feel like a launcher rather than a form.

### P2-14 · Profiles are told apart by name alone
The carousel (`InstancesScreen.kt:596-628`) renders name + version + loader, all in the same two type
sizes. `iconName` was deliberately deleted as dead code, so there is no badge, colour or glyph.

*Fix:* derive a stable colour + initial tile from the instance id (no assets, no new fields). Four
profiles become glanceable, and the Play tab stops reading like a list of identical rectangles.

### P2-15 · Download sizes are stated in exactly one place
**Refined in the deep pass:** the runtime/engine dialog does say *"roughly 250 MB of free storage"*
(`InstancesScreen.kt:942`). Everything else is silent — the ~650 MB base game
(`MojangInstaller.FRESH_INSTALL_BYTES`) is never mentioned before the first Play, and mods/packs carry
no size at all (no `estimatedSize` in the tree).

*Fix:* state the first-launch total ("about 900 MB: game, Java and engine") on the launch preview, and
"≈ 12 MB" on the install confirm sheet from Modrinth's version endpoint.

### P2-16 · "Install skin support (CustomSkinLoader)" is an unexplained extra step
`SkinsScreen.kt:184`. A player picks a skin, then learns they need a mod for it to appear.

*Fix:* state the dependency in the picker itself ("skins need CustomSkinLoader — 1 tap, 300 KB") or
auto-install it as part of the first skin apply, with the mod clearly listed in Installed mods.

### P2-17 · Competitive HUD lost its counters (deliberate — worth a second look)
`game/PvpHudState.kt` documents that CPS counters and LMB/RMB widgets were removed with their
widgets. That was a scope decision, not an accident — but PvP players do ask for FPS + CPS + ping in
one corner. If they come back, bring them as one optional "PvP overlay" chip rather than five widgets.

### P2-18 · Nothing is translatable
All UI copy is inline English in Compose; `res/values/strings.xml` holds **7 strings**. For an Indian
audience (and every non-English one) this is the single biggest reach limiter left.

*Fix (later, but design for it now):* keep new copy short and screenshot-friendly; extract Play/Settings
copy into resources when a translation actually starts, not before.

---

## 3. What already works — do not regress these

Listing this as carefully as the gaps, because most of the polish is real:

- **Launch preview** (`InstancesScreen.kt:930-990`): every precondition on one card, each chip tappable
  to fix itself, plus "Why can't I play yet?" — this is the screen that makes Kryon usable by a
  non-technical player.
- **In-game HUD** (`BedrockHudChrome.kt`): pause, chat/keyboard, quick actions, gamemode switching,
  F5 camera, offhand, joystick↔D-pad, FPS toggle, look sensitivity, logs — all reachable in two taps.
- **HUD editor with undo/redo** (`GameActivity.kt:689-706`) and hold-bugs fixed in `HudGestures.kt`
  (swimming, sprinting) — the two things every mobile Java launcher gets wrong.
- **Hardware PC mode**: keyboard + mouse genuinely hides the touch pad (`GameActivity.kt:766-770`) and
  the player can override it — nobody gets locked out of their own controls.
- **Crash handling**: dialog with Copy/Share, log scrubber, exit-failure dialog that leads to the log
  instead of dumping the player on the home screen.
- **Backups and storage**: atomic world backup with manifest + read-back verification, single-world
  restore, `StorageCleaner` that never touches `saves/`, `mods/`, `config/`.
- **Performance honesty**: measured report with p1/p95/stutter, "max speed" that is reversible, and a
  Performance check that says what the phone *did*, never what it might.
- **No ads, no telemetry, opt-in feedback only.**

---

## 4. New features worth building (ranked by what a player feels per unit of work)

| # | Feature | Why a gamer cares | Effort | Risk |
|---|---|---|---|---|
| 1 | **In-app update check** (P0-3) | Stay on the build that actually works | S | None — read-only HTTP |
| 2 | **Cancel/resume installs** (P0-2) | Freedom on bad networks | M | Rollback correctness (already exists) |
| 3 | **Mod updates** (P1-6) | Profiles that stay healthy | M | Version compatibility — reuse existing picker rules |
| 4 | **Screenshot + share** (P1-8) | Word of mouth; also better bug reports | S–M | Storage permission handling |
| 5 | **Microsoft sign-in** (P0-1) | The whole online half of the game | L | Biggest risk in the repo; must be honest or absent |
| 6 | **Controller mapping** (P1-9) | The pad stops being decoration | M | Input capture conflicts with touch HUD |
| 7 | **Benchmark 2.0: before/after proof** (P1-7) | Makes Max speed mode provable | M | Needs two reports per profile |
| 8 | **Profile badges + last played** (P2-13/14) | Play tab feels like a launcher | S | None |
| 9 | **Server bookmarks + ping** | "Play with friends" without the in-game dance | M | Servers must accept offline/Ely.by accounts — say so |
| 10 | **Worlds tab** (move Settings → Worlds) | Worlds are a first-class thing in Minecraft | L | Navigation restructure, keep backup logic untouched |
| 11 | **Crash triage**: "crashed 12 min after installing X → disable X" | Turns a mystery into a tap | M | Needs per-instance install timestamps |
| 12 | **Device-tier curation** in Discover ("Runs on your phone") | Stops potato phones installing shaders that eat them | M | Uses the tier + measured data we already have |
| 13 | **Public field data** (opt-in): "Redmi-class phones average N FPS on this preset" | Gives new players a realistic expectation | M | Privacy wording must be airtight |
| 14 | **Profile export/import** (a small json + optional mods list) | Moving to a new phone without redoing 40 mods | M | Versioning of the format |
| 15 | **LAN "play together"** — shipped in 0.7.15, removed in 0.7.17 (`IMPROVEMENT_BACKLOG.md`, Batch 11) | The killer social feature on mobile | L | Revive only with the reason it was removed in hand |

Deliberately **not** recommended: re-adding CPS/keystroke widgets as defaults, a one-tap "install these
10 FPS mods" bundle, or anything that auto-lowers the resolution cap to make a number look good. Those
conflict with the standing rules that made this launcher trustworthy.

---

## 5. A plan that fits three releases

**v1.3.8 — "Trust"** (small, high value, no new surfaces)
- In-app update check + "what changed" link (P0-3)
- Cancel install (P0-2)
- Error banners: actionable first line, expandable raw details, no auto-dismiss (P2-11)
- One vocabulary: Play tab says "profile" everywhere (P1-4)
- `lastPlayedEpochMs` on the hero card (P2-13)
- Delete or finish the stranded Microsoft auth code (P0-1, honesty half)
- Acceptance: cancel an install on airplane mode → banner says "Cancelled — nothing changed" and the
  profile still launches; a 1.3.7 install sees the update row within one app start.

**v1.3.9 — "Library"** (mods become maintainable)
- Install confirm sheet with deps + size (P1-5, P2-15)
- Mod updates with per-mod one-tap update (P1-6)
- Discover sort + load more (P1-10)
- Screenshot button + share (P1-8)
- Acceptance: a 1.21.1 profile with 20 mods shows "N updates", updating one keeps the old jar until
  the new one verifies, and the report card still reads the same measurement file.

**v1.4.0 — "Online"** (the big one, only if the owner wants official servers)
- Microsoft device-code sign-in, or the final honest "not supported" copy
- Server bookmarks with ping, gated on what the active account can actually join
- Benchmark 2.0 before/after proof (P1-7), controller mapping (P1-9)
- Acceptance: sign in → join an online server → the launcher says which account a server will see
  before the join, not after the kick.

---

## 6. Questions only the owner can answer

1. **Microsoft auth** — finish it, or declare it out of scope for good? Both are fine; silence is not,
   because the code and the copy currently disagree.
2. **Forge/NeoForge** — documented as unsupported. Is that permanent? It decides how much Discover can
   ever offer (a large slice of 1.16.5/1.20.1 packs is Forge).
3. **"Worlds" tab** — worth the navigation change, or keep worlds inside Settings for now?
4. **Servers** — is "offline/Ely.by only" a promise or a stage? It changes what the Play tab should
   promise in its copy.
5. **Field data** — would opt-in anonymous "your phone model, this preset, this FPS" ever be acceptable?
   It would let the launcher answer "what will this phone do" with data instead of a tier table.

---

## 7. One-paragraph verdict

Kryon's hard parts are already better than its marketing: a Bedrock-grade touch HUD with an undo-able
editor, atomic world backups, a storage cleaner that knows what not to touch, and a performance story
that measures instead of promising. What is missing is the connective tissue a gamer notices within a
minute — an account that can join a real server, a download you can stop, an error that says what to
do, a screenshot you can post, and a launcher that tells you when it has been fixed. None of that is
architectural. Three honest releases — trust, library, online — and Kryon stops reading as "impressive
for a phone launcher" and starts reading as "the one I actually use".
