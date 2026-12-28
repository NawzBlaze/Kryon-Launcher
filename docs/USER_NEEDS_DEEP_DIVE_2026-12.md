# Kryon Launcher — Deep Dive: What Players Actually Need

**Build audited:** `b667e95` (v1.3.7) · **Second pass**, going below the screens into the code that
decides what happens: installers, launch preparation, storage layout, account/token handling, mod
platform client, HUD input, world data.

**Companion to** `docs/GAMER_AUDIT_2026-12.md` (the first, screen-level pass). That document's
v3 findings are still correct except the three listed in §7 — this pass found evidence that
contradicts them, and they are corrected here rather than quietly left standing.

Same honesty rule as before: **no device was available**, so nothing here is an FPS claim. Everything
else is a code path, a file location, or a string, cited so it can be checked.

---

## 1. How this pass was done

1. **Followed the data, not the screens.** For every file the launcher writes, I traced who writes it,
   when, and whether anything tells the player: `options.txt`, `level.dat`, `controls_layout.json`,
   `config/iris.properties`, `kryon.json`, backups, logs, launch config.
2. **Read the failure paths.** Downloads, disk-full, offline, expired session, corrupt archive, killed
   process: what the player sees, and what they can do about it.
3. **Mapped storage.** Every constructor in `KryonApplication.kt` names a directory; that map is §4.
4. **Checked the manifest against the code.** Declared permissions and declared features were grepped
   for call sites — three of them have none (§3, D2).
5. **Re-verified the first pass's claims** against source. Three were wrong; §7 says which and why.

---

## 2. The player's needs, mapped honestly

Eight stages. "Today" is what the code does; "Gap" is what is missing for that need to be met.

### Stage 1 — "Is this going to work on my phone?" (before install)
| Need | Today | Gap |
|---|---|---|
| Know the download size | Engine step states "roughly 250 MB" (`InstancesScreen.kt:942`); base game is ~650 MB (`MojangInstaller.FRESH_INSTALL_BYTES`) | The 650 MB is never stated before the first Play; no total, no Wi-Fi/metered option anywhere |
| Know it fits | Per-install free-space check (`ensureFreeSpace`) with a clear message | Nothing before the first tap; no "this phone has 3.1 GB free, a profile needs ~1 GB" |
| Know it will work | Tier matrix + GPU probe + renderer A/B | Renderer picker offers choices the probe already knows are impossible (D14-adjacent) |

### Stage 2 — "Get me into a world."
| Need | Today | Gap |
|---|---|---|
| One obvious button | Hero card + launch preview | Good |
| Survive a bad connection | `NetworkRetry` (3 attempts, jitter), per-file sha1, resume by re-tapping Install | The modal that runs it **cannot be dismissed** (D1) |
| Survive a phone that kills apps | Nothing | No foreground service, no notification, no battery-opt prompt, despite declaring all three permissions (D2) |
| Know why it stopped | Retry-aware messages exist ("Press Install again to resume") | Offline start isn't detected (D3); raw exception text otherwise |

### Stage 3 — "Make it fast." (the reason most people are here)
| Need | Today | Gap |
|---|---|---|
| Fast without understanding it | 4 tiers, Max speed mode (reversible), measured check | Tier is **global**, not per profile (D9) |
| Prove it worked | 60 s benchmark report with p1/p95/stutter | No way to trigger it on demand from launcher (first-pass P1-7) |
| Not fight the launcher | Options written every launch | Launcher silently overwrites in-game choices (D4) |

### Stage 4 — "Add mods."
| Need | Today | Gap |
|---|---|---|
| Find + install | Modrinth search scoped to the profile's version/loader, dependency resolution | No install preview/size (first-pass P1-5); no pagination; no sort control (D11) |
| Add a jar I downloaded | `.mrpack` import only | **No file import for mods/shaderpacks/resourcepacks** (D7) |
| Remove a mod I hate | Toggle off, switch version | **No delete** (D7) |
| Keep them healthy | `ModHealthScanner` (duplicates, OptiFine+Sodium, Forge-in-Fabric) | No update check (first-pass P1-6) |

### Stage 5 — "Keep my worlds safe."
| Need | Today | Gap |
|---|---|---|
| Not lose a world | Atomic backup with read-back verification + manifest; restore verifies | No scheduled/auto backup; backups private and un-shareable (D6, D19) |
| Move to a new phone | Export world (one at a time) | No profile export, no backup export, no `.zip` share |
| Undo a launcher edit | `level.dat.kryon-original` is kept | No UI to restore it; cheats edit is silent (D5) |
| Manage worlds | Import/export/backup | **No delete, rename or duplicate** (D8) |

### Stage 6 — "Make it mine." (controls, skins, look)
| Need | Today | Gap |
|---|---|---|
| Controls that fit my hands | Full HUD editor with undo/redo, per-control sizes, sensitivity | Layout is **global**, not per profile (D10) |
| Play with a controller | Gamepad buttons + both sticks + triggers + mouse mapped to GLFW | Pad never hides for controller-only play, no indicator, no remapping, no rumble (D13) |
| My skin | mc-heads lookup, PNG picker, CustomSkinLoader install | CSL installs into the **active profile only**, skin is global (D12) |

### Stage 7 — "Remember me."
| Need | Today | Gap |
|---|---|---|
| Stay signed in | Keystore-protected tokens, refresh, pre-launch validation with actionable copy | Good |
| Official servers | Not supported (documented) | Dead auth code (first-pass P0-1) |
| Per-account identity | Accounts switch cleanly | Skin is not per account (D17) |

### Stage 8 — "When it breaks."
| Need | Today | Gap |
|---|---|---|
| Tell me what happened | Crash dialog with Copy/Share, scrubbed logs, launcher-process crash handler | No launcher-side log viewer/export (D16) |
| Let me fix it | "Fix" on mod-health card, storage cleaner | Nothing ties "crash at 12 min" to "you installed X" |
| Let me see the truth | In-game log viewer + `latest_kryon.log` | Reachable only in-game or after a crash |

---

## 3. Deep findings

### P0

**D1 · The engine/runtime download is a modal trap.**
`InstancesScreen.kt:893-900` sets `dismissOnClickOutside = !isDownloadingRuntime` and
`dismissOnBackPress = !isDownloadingRuntime`; `:983-986` removes the Cancel button while
`isDownloadingRuntime`. So during the ~250 MB Java + engine download the player cannot back out, cannot
tap outside, cannot cancel — while `state.statusBanner` (the only progress text) is a thin line under a
progress bar. One bar of signal on a bad connection means the only exit is killing the app.
*Fix:* a real Cancel that cancels the coroutine, plus "Downloading 82 MB of 250 MB · 4 min left" and a
"Continue in background" affordance. `RuntimePackManager.downloadAndInstallJre` already stages into
`jre-N.staging` and moves atomically, so an abandoned download leaves nothing behind.

**D2 · Long installs have no way to survive the phone.**
The manifest declares `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`
and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (`AndroidManifest.xml:7-10`). In the code: **no `<service>`
element, no notification code, no battery-optimisation request** — all four are declared and unused.
Installs run in a `viewModelScope` coroutine inside the launcher process.
On the phones this launcher targets (Realme/Xiaomi/Redmi-class aggressive LMK + battery savers), a
650 MB install with the screen off is a coin flip. The failure looks like "install failed by itself".
*Fix:* foreground service for installs with a progress notification + "keep screen on" hint + one
optional battery-optimisation prompt (with a settings deep link, not a nag). Or delete the four
permissions — declaring them without using them is also a policy liability.

**D3 · Nothing checks whether the phone is online.**
`ConnectivityManager` appears **zero times** in `app/src/main`. The first Play on a fresh install goes
straight into a 650 MB download and reports whatever the socket says
(`"Game install failed: java.net.UnknownHostException…"`, `KryonViewModel.kt:2197`).
*Fix:* one connectivity check before install/search; message states the useful distinction: *"You're
offline. Installing needs internet; a profile that's already downloaded plays offline."*

### P1

**D4 · The launcher rewrites your in-game settings on every launch — silently.**
`applyInstanceOptions()` runs on every launch path (`KryonViewModel.kt:2169`) and writes `guiScale`,
`renderDistance`, `simulationDistance`, `maxFps`, `enableVsync`, `autoJump` (`:1495-1600`). The
docblock is explicit: *"Called on every launch so launcher choices always win over stale files."*
There is **no reverse path** — nothing ever reads an in-game change back into the profile — and no UI
says which keys are launcher-owned.
*So:* a player who raises render distance in-game for a screenshot finds it reverted next session and
has no idea why, because the launcher never told them it owns that value.
*Fix:* a "Launcher manages: GUI scale, render distance, FPS cap" line in Settings → Display, plus
"Use the value from my last session" (read `options.txt` on return) as a one-tap adopt. The write
should then be conditional on a per-profile `launcherOwnsDisplay` flag.

**D5 · Cheats are switched on in every world before every launch, unmentioned.**
`LevelDatCheats.enableCheatsForWorlds()` patches `allowCommands=1` into each `saves/*/level.dat`
(`KryonViewModel.kt:2086`, gated by `InstanceSettings.enableCheatsOnLaunch`, default **true**,
toggle at `SettingsScreen.kt:923`). The reasoning is documented and sound (quick-menu gamemode needs
it; Java has no achievement lockout). What is missing is **consent and visibility**: no Play-card line,
no first-launch note, no list of which worlds were edited, no restore button (even though the original
file is kept as `level.dat.kryon-original`).
*Why it matters:* worlds get shared — exported to a friend, opened in a vanilla PC install — and
`allowCommands:1` travels with them. A player who deliberately created a no-cheats world will not know
Kryon overrode that.
*Fix:* surface the toggle where the quick menu is explained, show "2 worlds had cheats enabled" once
after the first launch, and add "Restore original level.dat" beside the toggle.

**D6 · The launcher hides its own footprint — and uninstalling destroys everything.**
Storage map (`KryonApplication.kt:36-66`), all inside app-private `filesDir`:

| Path | What | Visible to player | Deletable | Exportable |
|---|---|---|---|---|
| `instances/` | profiles: mods, worlds, `backups/`, options | Size per profile (Storage card) | whole profile only | worlds only, one at a time |
| `minecraft_shared/` | versions, libraries, assets (~650 MB per version) | **never** | **no** | no |
| `runtimes/` | JREs (8/17/21), renderers, authlib | **never** | **no** | no |
| `skins/`, `crashes/`, logs | small | no | via cleaner (logs/crashes only) | no |

Two or three MC versions plus two JREs is easily 2–3 GB that the Storage card never mentions, and no
screen can free it. And because everything is app-private, **uninstalling Kryon — or "Clear data" —
erases every world and every backup.** The only escape hatch is Export world, one world at a time.
*Fix:* a "Kryon storage" card: per-category sizes (profiles / game files / runtimes / junk), delete
buttons for unused runtimes and unused MC versions, and one "Export everything" that zips profiles +
worlds to a folder the player picks (SAF). Then say the uninstall truth in one sentence.

**D7 · You can install a mod but never remove one, and you cannot add a jar you downloaded.**
`InstancesScreen.kt:678-700` shows per-mod Switch + "Versions". There is no delete action anywhere
(`onDeleteMod` / `deleteResource` do not exist), and no import for `mods/*.jar`,
`shaderpacks/*.zip` or `resourcepacks/*.zip` — only `.mrpack`, worlds, JRE, renderer and LWJGL.
*Why it matters:* on Android the normal way to get a mod is "download the jar in Chrome". Today that
file is unreachable for Kryon, and a mod that breaks the game can only be disabled, never deleted, so
it accumulates forever.
*Fix:* "Add file" (SAF, multi-select) on the mods header, mapped by extension to `mods/`,
`shaderpacks/`, `resourcepacks/`; a delete action per row (with the existing undo-banner pattern).

**D8 · Worlds cannot be managed.**
Settings → Worlds (`SettingsScreen.kt:445-660`) offers import, export, back up all, back up one,
restore, delete *backup*. A world itself can never be renamed, duplicated or deleted from the
launcher. Players delete worlds by mistake in-game and then discover the launcher cannot tidy up.
*Fix:* list the profile's worlds (already read on IO for the single-world backup picker) with
rename / duplicate / delete / backup per row; delete goes through the verified backup path first.

**D9 · The performance tier is device-wide, not profile-wide.**
`performanceTier` lives in `KryonUiState` (`KryonViewModel.kt:165`), so a PvP profile and a
shader-screenshot profile share one tier; only scale, distance, heap, renderer and pacing are per
profile (`InstanceSettings`). On a single phone that is exactly backwards: the whole reason to have two
profiles is different budgets.
*Fix:* move the tier into `InstanceSettings` (default from the current global), migrate existing
instances with the global value.

**D10 · One HUD layout for every profile.**
`ControlLayoutStore` reads/writes `filesDir/controls_layout.json` — one file, no instance id
(`ControlLayoutStore.kt:12`), called with `app.filesDir` from the view model (`:1567`) and
`filesDir` from `GameActivity` (`:631`). So a PvP layout (big attack button, no chat) and a building
layout cannot coexist, even though the profiles they belong to can.
*Fix:* `controls_layout_<instanceId>.json` with fallback to the existing global file as the default
template (no migration risk), plus "Use this layout for all profiles" in the editor.

### P2

**D11 · Modrinth is one page, one sort, no retry.**
`ModrinthClient.search()` hard-codes `index=downloads` (`:119`) and the UI never sends an offset
(`offset` unused in `KryonViewModel`), so every search is page 1 sorted by downloads. There is no
`NetworkRetry` in the client; a 429 or a flaky connection becomes
`"Modrinth error: Modrinth search failed (429): {json…}"` (`:3890`) in a banner that clears itself.
*Fix:* sort chips (downloads / updated / newest), offset + "Load more", one retry with backoff, and a
429-specific line ("Modrinth is rate-limiting — try again in a moment").

**D12 · Skins are global, but skin *support* is per profile.**
The skin lives in `filesDir/skins` (global); CustomSkinLoader is installed into the **active** profile
only (`KryonViewModel.kt:2646-2649`, `SKIN_SUPPORT_SLUG`). Apply a skin, switch profile, and the skin
silently stops appearing — with no hint that the provider mod is missing there.
*Fix:* on skin apply, offer "install skin support in all Fabric profiles"; show per-profile CSL status
in the Character tab.

**D13 · A controller works, but the launcher never admits it.**
Correction to the first pass (see §7): gamepad input **is** mapped — `dispatchKeyEvent` routes
`mapGamepadButtonIndex` into `sGamepadButtonBuffer`, `onGenericMotionEvent` maps both sticks, both
triggers (with `applyDeadzone`) and mouse hover/scroll/buttons (`GameActivity.kt:2255-2360`). What is
missing: `hardwarePcMode` is `keyboard && mouse` only (`:766-770`), so with a controller and no
keyboard the **touch pad stays on screen**, over the controller-driven camera. No "controller
connected" chip, no button remapping, no rumble.
*Fix:* a `hardwareGamepad` state that hides the pad (with the same manual override), a HUD chip naming
the controller, and a remap sheet over `GlfwInputMapper`.

**D14 · The renderer picker ignores what the probe knows.**
`SettingsScreen.kt:1025-1040` lists all five renderers with marketing copy and no gate, while
`DeviceProfile.gpuGlEsVersion` (`PerformanceModels.kt:92`) exists precisely to keep MobileGlues off
stacks that cannot host GLES 3.2. The launch path uses it; the screen where the player *chooses*
does not.
*Fix:* annotate each backend with "recommended for this GPU" / "your GPU reports GLES 3.1 — needs
3.2", and keep the choice free.

**D15 · Three artifacts disagree about dynamic resolution.**
`InstanceSettings.dynamicResolution` defaults **true** (`MinecraftInstance.kt:67`);
`LaunchArgsBuilder:449` therefore emits `KRYON_DYNAMIC_SCALE=1` + `KRYON_MIN_SCALE=50` into the game
env on every launch (a unit test asserts it); the launch config pins it **false**
(`KryonViewModel.kt:3363`); and Settings tells the player *"Kryon no longer resizes mid-game"*
(`SettingsScreen.kt:781-790`). Nothing in this repository consumes the env var.
So the field is unreachable, the env var is either ignored or — if the out-of-repo engine reads it —
re-enables a behaviour the UI promises is gone. Either way one of the three is lying.
*Fix:* delete the field + the two env puts + the test assertion, or wire them. Do not leave three
sources of truth for a display feature.

**D16 · No launcher-side log access.**
`latest_kryon.log`, `hs_err.log` and `crashes/*` exist on disk; the only launcher-side entry point is
the crash dialog. Settings has no "Export logs" / "Open logs". A player reporting "it crashed
yesterday" has nothing to attach.
*Fix:* Settings → About → "Export logs" (zip of the profile's log + `hs_err` + last 3 crash reports),
reusing the scrubbing that already happens at start.

**D17 · No skin per account, no reorder, no "primary" marker.**
`Account` selection is a checkmark (`SettingsScreen.kt:258`); the skin is global. Two accounts with
different Ely.by skins cannot both look right.
*Fix:* store `skinFileName` per account, fall back to the global skin for offline.

**D18 · Pressing Play on a second profile while a game runs does nothing — visibly.**
`GameActivity` drops duplicate launch intents while its JVM is alive (`:291-293`), but the launcher
never checks for a live `:game` process before writing the launch config and starting the activity, so
the tap produces a no-op. (The process table is already read for crash detection at
`KryonViewModel.kt:4555-4558` — the knowledge exists in the wrong place.)
*Fix:* before launching, if `:game` is alive, show "Minecraft is already running — switch to it or
close it first".

**D19 · Backups are capped, private and un-shareable.**
`MAX_BACKUPS_PER_INSTANCE = 10` (`WorldBackupManager.kt:91`), stored inside the instance directory,
never exportable. The cleaner removes older ones (`DEFAULT_KEEP_BACKUPS` in `StorageCleaner` — 2 at
audit time, 5 since v1.3.9, see I-16), so a player who relies on backups for a long build can still
lose the older ones — and none of them would have survived a reinstall anyway.
*Fix:* show the cap in the Worlds card ("3 of 10 backups"), and add Export/Share backup (the archive is
already a plain zip).

**D20 · Nothing ties a crash to a cause.**
The crash dialog shows the report; `ModHealthScanner` flags known-bad stacks. But the most common real
cause — "the session died after I installed X" — is not connected, even though the install time is
implicit in the file mtime.
*Fix:* on a crash, if the profile's `mods/` has a file written in the last 24 h, put one line at the
top: "Newest mod: X (installed 2 h ago) — disable it and try again" with a one-tap disable.

---

## 4. The silent-behaviour register

Everything the launcher changes **without the player being told at that moment**. This list is the
single most useful thing in this document, because each line is a future "why did it do that?" ticket:

| Behaviour | Where | Told? |
|---|---|---|
| Overwrites `guiScale`, `renderDistance`, `simulationDistance` | `applyInstanceOptions` every launch | No |
| Overwrites `maxFps` + `enableVsync` (pacing) | `PotatoMinecraftOptionsTuner.applyFramePacing` | Partly (Settings line) |
| Enables cheats in every world (`allowCommands`) | `LevelDatCheats` | No |
| Applies the measured quality ladder (~auto-lowering distance/scale) | `QualityAutoPick.pendingTuning` | Banner after the fact |
| Installs Sodium/Lithium/FerriteCore/ModernFix on first Fabric launch | `potatoBoostAutoInstall` (default on) | Media mention only |
| Disables an active shader pack when the tier can't host it | `disableShaderPack` | Banner |
| Switches renderer after an A/B experiment | `RendererAutoPick` | Banner |
| Emits `KRYON_DYNAMIC_SCALE=1` by default while DRS is off | `LaunchArgsBuilder:449` | No (contradiction, D15) |
| Restores/replaces worlds during a backup restore | `WorldBackupManager` | Banner |

The pattern is good — several of these *do* end with a banner. The gap is the ones that don't, and the
absence of a single "Kryon may change these" screen that a curious player can read once.

---

## 5. What is genuinely well built (so it survives the next refactor)

Deep-pass credit, with the mechanism, not just the outcome:

- **Downloads:** sha1 per file, atomic writes, batch retry of stragglers, stall timeout (45 s), free-space
  pre-check, shared `minecraft_shared/` so a second profile of the same version downloads nothing.
- **Network:** `NetworkRetry` with exponential backoff + jitter and a non-retryable set; `OkHttp`
  timeouts tuned from field reports (30 s connect / 60 s read).
- **Runtimes:** multiple mirror URLs per preset, sha256 pinning, staging dir + atomic move, ABI
  verification via `release` file and `libjli.so`, local archive import.
- **Worlds:** backup to temp → read-back verification → atomic rename; manifest makes single-world
  restore replace only that world; empty/truncated archives refused with the live saves untouched.
- **Level data:** the `level.dat` patch keeps the original and never blocks a launch on failure.
- **Tokens:** Android Keystore protection + cross-process file lock; refresh before launch; expired
  session is caught *before* the JVM starts with copy that tells the player exactly what to do.
- **Crash plumbing:** launcher-process uncaught handler writing `crashes/`; `:game` liveness check so a
  live game is not reported as a crash; 10-minute staleness rule for checkpoints.
- **Performance:** measured report (p1/p95/stutter), reversible max-speed preset, renderer A/B that
  promotes a winner, GUI-scale plan resolved against the physical panel.

---

## 6. What to do next (ordered by player impact per unit of work)

| Order | Item | Why now | Size |
|---|---|---|---|
| 1 | D1 + D2: cancellable download that survives backgrounding | Every first-run goes through it | M |
| 2 | D3: connectivity pre-flight + honest offline copy | Removes the most common confusing failure | S |
| 3 | D6: "Kryon storage" card with real sizes + delete runtimes/versions + export everything | Data loss is the only unforgivable bug class | M |
| 4 | D4/D5: tell the player what the launcher changes; add the toggles/adopt path | Trust in the performance story | M |
| 5 | D7 + D8: add/delete files, manage worlds | Basic library hygiene | M |
| 6 | D9 + D10: per-profile tier and HUD layout | Makes multiple profiles mean something | M |
| 7 | D11: sort/pagination/retry in Discover | Discovery quality | S–M |
| 8 | D14 + D13: renderer honesty, controller mode | Fewer failed launches, better input | S |
| 9 | D15: delete or wire the DRS remnants | One truth per feature | S |
| 10 | D16 + D20: export logs, crash-cause hint | Turns reports into fixes | S–M |

Everything in this list is inside the existing architecture: no new module, no new dependency, no
engine change. The three that touch the launch path (D2, D4, D5) should ship together so they can be
tested on one device session.

---

## 7. Corrections to the first audit (`GAMER_AUDIT_2026-12.md`)

Three claims from the screen-level pass were contradicted by the code. They are corrected here, and
the original document is patched so nothing false stays published:

1. **"A controller is detected and then ignored" — wrong.** Gamepad buttons, both sticks, both
   triggers and mouse events are all mapped to the GLFW bridge (`GameActivity.kt:2255-2360`). The real
   gaps are: the touch pad does not hide in controller-only play, no connected-controller indicator, no
   remapping, no rumble → now **D13**.
2. **"Discover is stuck on relevance" — wrong.** `ModrinthClient.search()` sends `index=downloads`
   (popularity is already the sort). The real gaps are: no other sort can be chosen, and there is no
   pagination at all → now **D11**.
3. **"No size is ever shown before a download" — partly wrong.** The runtime/engine step does state
   *"roughly 250 MB of free storage"* (`InstancesScreen.kt:942`). What is missing is the ~650 MB base
   game and per-mod/per-pack sizes → now part of **D6** and **D12**'s siblings in §2 stage 1.

Everything else in that document survived re-checking, including the P0 findings (update check,
install cancellation, online accounts) and the terminology collision.

---

## 8. Closing note

The pattern across both passes is consistent: **Kryon's internals are more careful than its
explanations.** Retries, checksums, atomic writes, verified restores, token protection — all present,
all reasoned. What a player meets instead is a modal that won't close, a 650 MB download that starts
without saying so, settings that revert themselves, worlds edited without being told, and a storage
number that hides two-thirds of the truth. None of that needs new engineering; it needs the launcher to
say out loud what it is already doing.
