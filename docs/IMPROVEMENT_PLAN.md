# Kryon Launcher Improvement Plan

> Living engineering report for turning Kryon into the best Minecraft: Java Edition launcher for Android.
> Based on: three deep code audits (UI, runtime, core/CI), a competitive scan of desktop and mobile launchers,
> and the v0.6.8 release. Update the status boxes as work lands.

---

## 1. Executive Summary

Kryon already has a genuinely differentiated core: potato-first JVM sizing, a hardened download/extraction
pipeline, an isolated `:game` process, and a fully offline-capable install flow. The v0.6.8 release fixed the
first wave of audited defects (HUD customization, FPS counter, touch scroll, keyboard text fields, races,
security issues).

What holds it back from "best in the world" is not one bug but four gaps:

1. **Reliability under real gameplay** - keyboard/IME, touch semantics, crash recovery, lifecycle races.
2. **Speed** - JVM startup is measured at minutes on low-end devices, and there is no staged instrumentation.
3. **Feature parity** - no Microsoft OAuth, no Forge/NeoForge/Quilt, no modpack import, no localization.
4. **Content trust** - the online skin catalog is partly fabricated and mods/shaders have unverified flows.

The plan below fixes the foundation first, then performance, then controls, then content and parity.

---

## 2. Competitive Analysis

### 2.1 Desktop launchers

| Launcher | Strengths worth matching | Weaknesses we can beat |
| --- | --- | --- |
| **Prism Launcher** (GPL-3, MultiMC fork) | Per-instance isolation, pack sources (CurseForge, Modrinth, FTB, Technic, ATLauncher), Java auto-download, instance export/import, no telemetry, huge settings depth | Overwhelms beginners, no auto mod/pack updates, no server management |
| **Modrinth App** (GPL-3) | Beautiful UI, one-click install/update, skin selector, cross-instance settings sync, imports from other launchers | Modrinth-only, still beta, Linux issues, sidebar ad |
| **CurseForge App** (proprietary) | Biggest pack catalog, one-click everything | Ad/overlay-heavy, CurseForge-only, no Modrinth |
| **GDLauncher** | Modern UI, cloud instance sharing by code, built-in server management, both CF + Modrinth | Heavy RAM use, closed source |
| **ATLauncher** | Broad catalog, lightweight, long history | Dated UI |
| **MultiMC** | Portable, proven, no-frills | Slower development, manual Java |
| **Official Launcher** | Snapshots day one, Bedrock on Windows, skins | No real mod/instance management |

### 2.2 Mobile launchers (the real competition)

| Launcher | Highlights (2026) |
| --- | --- |
| **Zalith Launcher 2** (GPL-3, our host engine upstream) | Compose/M3 polish, **Microsoft OAuth**, Forge/NeoForge/Quilt, gesture-based touch customization, modpack/mod/resource/shader/world downloads, content managers, gamepad, Weblate localization, renderer plugins |
| **FCL / Fold Craft Launcher** (GPL-3, 9.8M+ downloads) | HMCL core + Pojav backend, **all loaders** (Forge, NeoForge, Fabric, Quilt, LiteLoader, OptiFine, Cleanroom), bundled JRE 8/17/21/25, virtual mouse, **full control editor + profile manager**, Zalith layout import, custom themes, plugin system for renderers/drivers, multi-language |
| **Amethyst** (Pojav successor, LGPL-3) | Rewritten native input pipeline, headless mod installer, game-surface zoom, wide renderer support, active development |
| **MojoLauncher** | Active Pojav fork |
| **PojavLauncher** | Discontinued/archived (Sept 2025) |

### 2.3 Where Kryon stands

**We are ahead on:** potato-first heap/JVM budgeting, live-RAM clamping, hardened archives and checksum
verification, transparent compatibility matrix, offline-first installs, per-button HUD customization.

**We are behind on:** Microsoft sign-in, non-Fabric loaders, modpack import, localization, world/save
management, mod auto-updates, server bookmarks, instance import/export, renderer plugin breadth.

**Our winning position:** *"The launcher that runs best on the phones everyone else abandons."*
Every feature decision should protect that: low RAM, weak GPU, unstable storage, offline networks.

---

## 3. Current-State Assessment

**Strong:** modular `core:*` design; 17 unit-test files; hardened extraction; atomic writes in key places;
release automation (marker-driven GitHub Releases); a real CI; clear docs.

**Fragile:** two god objects (`GameActivity` ~2.7k lines, `KryonViewModel` ~1.9k lines); mixed
main-thread I/O; duplicated launch state across processes; no instrumentation tests; no localization;
upstream runtime downloads not hash-pinned; version identity duplicated in four places.

**Unmeasured:** JVM startup stages, in-game FPS by device tier, memory high-water mark, crash-free rate,
ANR rate. We cannot improve what we do not measure - see section 6.

---

## 4. Problem Backlog

Legend: `[x]` fixed in v0.6.8 · `[ ]` open · severity P0 critical, P1 high, P2 medium, P3 low.

### 4.1 Security & data safety

- [x] **KRY-S1 (P1)** Tar hard links bypassed the extraction byte budget (archive bomb). Now charged via `copyBounded`.
- [ ] **KRY-S2 (P1)** JRE archives downloaded from a mutable GitHub tag with no SHA-256 pin, then executed. Pin hashes per archive; fail closed.
- [ ] **KRY-S3 (P1)** Zalith engine APK downloaded without a pinned hash; `manifest.json` verification is circular (manifest comes from the same APK). Pin APK SHA-256 per ABI or verify the upstream signing certificate.
- [x] **KRY-S4 (P1)** Auth server URL could be plaintext `http://`. Now HTTPS is enforced before credentials are sent.
- [ ] **KRY-S5 (P2)** No session validation/refresh; `clientToken` is discarded; expired Ely.by tokens only fail at launch. Persist client token, validate before launch, mark `needsReauthentication` on 401/403.
- [x] **KRY-S6 (P2)** `hs_err.log` can persist the session token in plaintext after a crash. Scrub on exit/next start. **Fixed:** new `CrashLogScrubber` rewrites every `hs_err*.log` in `filesDir` and `filesDir/instances/<id>` through `LaunchArgsBuilder.redactCrashReport` at every launcher start (`MainActivity.onCreate`, background thread) - covering cold opens and the relaunch-on-exit path. Follow-up: also call it from `GameActivity` right before the game process exits.
- [ ] **KRY-S7 (P2)** `NoOpTokenProtector` is the constructor default and silently stores tokens in plaintext. Remove the default.
- [ ] **KRY-S8 (P2)** Keystore key creation is unsynchronized across processes (launcher + `:game`). Serialize and handle `KeyPermanentlyInvalidatedException`.
- [ ] **KRY-S9 (P2)** `allowNativeHeapPointerTagging=false` disables a real exploit mitigation. Re-enable unless a measured gain is proven.
- [ ] **KRY-S10 (P3)** `kryon_bridge.c` exports no-op shadow implementations of real bridge natives. Remove or namespace.
- [ ] **KRY-S11 (P3)** Clipboard bridge blocks the game thread up to 1.5 s. Cache on the main thread and answer asynchronously.

### 4.2 Stability & correctness

- [x] **KRY-C1 (P2)** Mod toggle raced with installs/launches. Now serialized under the operation lock.
- [x] **KRY-C2 (P2)** Account/skin mutations did Keystore + disk I/O on the main thread (ANR risk). Moved to IO.
- [x] **KRY-C3 (P2)** Stale Modrinth search responses could overwrite newer results. Previous search is cancelled.
- [x] **KRY-C4 (P2)** Crash recovery could flag a live game as crashed, was not single-flight, and could throw on a vanished file. Fixed.
- [x] **KRY-C5 (P2)** Hardware keyboard events were swallowed even while the Compose text bar was open. Now delegated to the text field.
- [x] **KRY-C6 (P2)** Activity recreation on font-scale/color-mode/touchscreen changes wiped HUD state. Added to `configChanges`.
- [x] **KRY-C7 (P2)** Skin catalog was written non-atomically and corrupt catalogs were silently dropped. Atomic + backup.
- [x] **KRY-C8 (P2)** Version comparator misordered 1.21.5+ (sorted below 1.21.4). Fixed with a regression test.
- [x] **KRY-C9 (P2)** Instance ids from disk were trusted for path building/deletion. Validated.
- [ ] **KRY-C10 (P2)** Surface teardown races JVM boot (backgrounding during the 30-60 s boot can detach the window). Keep a surface generation flag and abort cleanly.
- [ ] **KRY-C11 (P2)** JVM starts even if attaching the surface failed. Gate the boot on `surfaceReady`.
- [ ] **KRY-C12 (P2)** Exiting the game hard-kills the JVM (`killProcess`), skipping Minecraft shutdown hooks and save threads. Request a graceful quit, wait with a timeout, then kill.
- [ ] **KRY-C13 (P2)** Process-static launch state is never cleared; a failed launch can make the next Play reuse the old instance/JRE config. Re-read `pending_launch.json` unless the JVM actually started.
- [ ] **KRY-C14 (P2)** JVM args bake in 1280x720 surface defaults instead of the real scaled size. Rewrite `-Dglfwstub.*`/cacio size before `launchJVM`.
- [ ] **KRY-C15 (P2)** Mouse coordinates use decorView space while touch uses the SurfaceView. Use one space.
- [ ] **KRY-C16 (P2)** Pointer cancellation can leave the left mouse button held. Release in `finally`.
- [x] **KRY-C17 (P2)** `LoggerBridge` listener is never cleared (leaks the Activity). Clear on dispose/destroy. **Verified fixed:** `LoggerBridge.setListener(null)` runs in `onDestroy`.
- [x] **KRY-C18 (P2)** Uncaught-exception handler is re-wrapped on every `onCreate` and never restored. Install once or restore. **Verified fixed:** previous handler is stored and restored in `onDestroy`.
- [ ] **KRY-C19 (P2)** `finishAndRemoveTask()` removes the caller's task, dropping users to the home screen on exit. Use `finish()` or always relaunch.
- [ ] **KRY-C20 (P2)** `GameActivity.onCreate` does file reads, native loading and account loading on the UI thread.
- [ ] **KRY-C21 (P2)** Double-tapping Play or onboarding can run a second full install pass. Add synchronous in-flight flags.
- [ ] **KRY-C22 (P2)** Several ViewModel coroutines lack a catch: unexpected exceptions crash the app instead of showing an error. Wrap and surface via `statusBanner`.
- [ ] **KRY-C23 (P2)** Account select/remove are non-atomic read-modify-write (lost updates). Serialize whole mutations.
- [x] **KRY-C24 (P2)** Launch checklist can say "Ready" for a JRE with the wrong major version. Compare `JavaRuntimeCompatibility`. **Verified fixed:** `RuntimePackManager.findBestJre` filters candidates with `isMajorCompatible(major, required)` before the checklist consumes it.
- [ ] **KRY-C25 (P2)** Busy-lock checks silently discard user actions (rename, import, profile switch). Use `tryLock` + feedback.
- [x] **KRY-C26 (P2)** Single-task `GameActivity` ignores intents received while alive (preview vs launch handoff). Handle `onNewIntent`. **Verified fixed:** `onNewIntent` accepts the handoff and ignores duplicate intents while a JVM is active.
- [ ] **KRY-C27 (P3)** Rotation loses open dialogs and typed input (`remember` vs `rememberSaveable`).
- [x] **KRY-C28 (P3)** The "Reduced launcher animations" toggle has no effect (nothing reads it). Wire it or remove it. **Fixed:** the toggle UI was missing entirely (the callback was never invoked); a Switch was added under Settings → Appearance, and the state is now consumed through `LocalReducedAnimations` (provided by `KryonTheme`) so the onboarding step swaps render instantly instead of fading.
- [ ] **KRY-C29 (P3)** Bootstrap has no loading state and silently drops manifest failures.
- [ ] **KRY-C30 (P3)** Status-banner severity is guessed from English substrings, duplicated, and auto-clears ongoing progress.
- [x] **KRY-C31 (P3)** The crash dialog cannot be dismissed without deleting every report. **Verified fixed:** `onDismissRequest` and a "Keep & Close" button dismiss with `deleteLogs = false`.
- [ ] **KRY-C32 (P3)** Launcher-process crash reports are not redacted.
- [ ] **KRY-C33 (P3)** Selected Minecraft version can be hidden from the picker after the manifest loads.
- [ ] **KRY-C34 (P3)** `swapDirectoryAtomically` ignores a failed restore rename (can lose the old install).
- [ ] **KRY-C35 (P3)** `unpack200` child can deadlock (undrained stdout, no timeout).
- [ ] **KRY-C36 (P3)** `findLibFile` can pick another ABI's library.
- [ ] **KRY-C37 (P3)** LWJGL override jars fall back to the wrong version.
- [ ] **KRY-C38 (P3)** `AtomicFileWriter` hides fsync failures and non-atomic fallback.
- [ ] **KRY-C39 (P3)**
- [ ] **KRY-C40 (P3)** Single global shift/ctrl flag breaks when both left and right modifiers are held.
- [ ] **KRY-C41 (P3)** Joystick right stick axis preference can read a trigger as the right stick.
- [ ] **KRY-C42 (P3)** `notifyLauncher` is a silent stub (SDL init notifications discarded).

### 4.3 Performance

- [x] **KRY-P1 (P1)** JVM startup (2-5 min reported) is not instrumented, so no stage can be targeted. Add timestamps/budget per stage in `GameActivity`. **Verified shipped:** `GameActivity.bootMark` emits `BOOT[+1234ms] stage` lines to logcat (`KryonBoot`) and `latest_kryon.log` at every stage from `onCreate` config-ready through first rendered frame.
- [ ] **KRY-P2 (P2)** Whole-app recomposition on every state tick: one monolithic `KryonUiState` collected by every screen. Split flows, use immutable collections, `collectAsStateWithLifecycle`.
- [ ] **KRY-P3 (P2)** Skin previews decode bitmaps on the main thread during composition. Decode on IO with a small shared cache.
- [ ] **KRY-P4 (P2)** Blocking I/O and side effects inside `MutableStateFlow.update` lambdas (CAS may re-run them).
- [ ] **KRY-P5 (P2)** Engine loading and native `System.load` happen on the UI thread.
- [ ] **KRY-P6 (P2)** Assets/libraries are re-verified on every launch with no verification cache.
- [ ] **KRY-P7 (P3)** Lexicographic JNA "latest" selection (5.9.0 beats 5.13.0).
- [ ] **Kryon-P8** No frame-time/memory telemetry to tune renderer, resolution scale and heap per device.

### 4.4 Controls, HUD & input

- [x] **KRY-U1** Per-button size, opacity, position and visibility; Minimal preset. (v0.6.8)
- [x] **KRY-U2** Custom-key HUD button (voice chat V). (v0.6.8)
- [x] **KRY-U3** Live FPS chip + toggle. (v0.6.8)
- [x] **KRY-U4** Two-finger scroll in game menus. (v0.6.8)
- [x] **KRY-U5** Mid-field text edits scrambled; Clear did not clear pre-existing text. (v0.6.8)
- [ ] **KRY-U6 (P1)** HUD is still too busy for casual play. Deliver a Bedrock-inspired default: joystick left, jump/sneak/sprint right, hotbar, one compact top row; advanced buttons folded away.
- [x] **KRY-U7 (P1)** Inventory size cannot be adjusted per device. Add a GUI-scale control (Minecraft `guiScale`) with preview, plus a tablet layout. **Core shipped:** `InstanceSettings.guiScale` (0-4) is editable in Settings, persisted per instance and written to `options.txt` by the ViewModel. Still open: live preview and a dedicated tablet preset.
- [ ] **KRY-U8 (P1)** Keyboard/IME flow is still unreliable on real devices (can't join servers). Reproduce on device, fix focus/insets, keep the field above the keyboard, test Add Server / chat / search.
- [ ] **KRY-U9 (P2)** No layout profiles/presets export-import. Add named profiles and JSON export/import.
- [ ] **KRY-U10 (P2)** Edit mode lacks snapping, reset-per-button, duplicate/hide lists and a live preview of keys.
- [ ] **KRY-U11 (P2)** HUD does not auto-hide in menus/inventory or fade while typing.
- [ ] **KRY-U12 (P2)** No haptic feedback on touch buttons.
- [ ] **KRY-U13 (P2)** No gesture layer (double-tap jump, two-finger tap, swipe actions).
- [ ] **KRY-U14 (P3)** No left-handed/tablet/TV layout presets beyond a mirror flag.

### 4.5 Content (mods, shaders, skins)

- [ ] **KRY-M1 (P1)** "1,000+ online skins" is largely a generated catalog of nonexistent accounts; unknown names return Steve. Verify names against a real API or relabel as local presets.
- [ ] **KRY-M2 (P1)** Mods "don't work" in practice: verify loader/version filtering, dependency resolution, JAR integrity and the enabled/disabled state end-to-end with real packs.
- [ ] **KRY-M3 (P1)** Shader (Iris + Sodium) flow is unverified on device; confirm auto-install, renderer switch and `iris.properties`.
- [ ] **KRY-M4 (P2)** Skin files collide by username; deleting one profile deletes shared PNGs. Name files by profile id.
- [ ] **KRY-M5 (P2)** Skin downloads are unbounded and trust remote URLs. Allowlist hosts, stream with a byte cap, validate dimensions.
- [ ] **KRY-M6 (P2)** Mojang installs share `<name>.tmp` and downloads are unbounded. Unique temp files + size caps.
- [ ] **KRY-M7 (P2)** Modrinth artifact downloads are unbounded when size is unknown and checksum is optional. Always cap; require sha512.
- [ ] **KRY-M8 (P2)** JRE staging dir is shared across concurrent installs. Unique staging + per-version lock.
- [ ] **KRY-M9 (P2)** No mod auto-update/update-all, no pack import (.mrpack / CurseForge zip).
- [ ] **KRY-M10 (P3)** No world/save manager, no resource-pack manager UI.

### 4.6 Platform & feature parity

- [ ] **KRY-F1 (P1)** **Microsoft OAuth login is missing** - the single biggest parity gap vs Zalith/FCL/Prism/Modrinth.
- [ ] **KRY-F2 (P1)** Forge / NeoForge / Quilt loaders unsupported.
- [ ] **KRY-F3 (P2)** No multi-language support (effectively English-only; hundreds of hardcoded strings).
- [ ] **KRY-F4 (P2)** No instance import/export or modpack formats.
- [ ] **KRY-F5 (P2)** No server bookmarks / one-tap join / server pack support.
- [ ] **KRY-F6 (P2)** No OptiFine + OptiFabric path.
- [ ] **KRY-F7 (P2)** No modpack/curseforge browser.
- [ ] **KRY-F8 (P3)** No renderer plugin system (users cannot add drivers/renderers).
- [ ] **KRY-F9 (P3)** No cloud sync of settings/instances.

### 4.7 Build, CI, release & docs

- [ ] **KRY-R1 (P1)** CI never runs lint or the minified release build on PRs. Add `lintDebug assembleRelease`.
- [ ] **KRY-R2 (P1)** Actions are pinned to mutable tags. Pin to commit SHAs. **Prepared, pending apply:** the full SHA map is resolved from the upstream tag lists (checkout v5.1.0, setup-java v5.7.0, setup-android v4.0.4, cache v5.1.0, upload-artifact v5.0.0, configure-pages v5.0.0, upload-pages-artifact v3.0.1, deploy-pages v4.0.5) and the three workflow patches are written; they cannot be pushed through the GitHub App integration until it is granted the `workflows` permission, so apply them locally or re-scope the App.
- [ ] **KRY-R3 (P1)** `android-ci.yml` has no `permissions:` block. Add `contents: read`. **Prepared, pending apply:** the least-privilege block is written and queued with the R2 patch (same `workflows`-permission blocker).
- [ ] **KRY-R4 (P2)** Version identity duplicated in Gradle, marker JSON, tag and site. Single source + CI assertions.
- [x] **KRY-R5** Release keystore path resolved against `app/` instead of the repo root. Fixed.
- [ ] **KRY-R6 (P2)** Release `curl` calls have no retries and the tag is created before the APK upload. Harden ordering/retries.
- [ ] **KRY-R7 (P2)** Docs drift: README/ARCHITECTURE heap rule outdated; site advertises the removed `AlwaysPreTouch` flag; site version strings hardcoded.
- [x] **KRY-R8** Stale `User-Agent` versions across modules. Synced to 0.6.8.
- [ ] **KRY-R9 (P3)** No PR template, CODEOWNERS, Dependabot, SECURITY.md.
- [ ] **KRY-R10 (P3)** No reproducible-build or SBOM artifact.

---

## 5. Feature Roadmap

Priorities: P0 = next release, P1 = soon, P2 = later, P3 = exploratory.

### 5.1 Controls & HUD (make it *easy* and *premium*)

- **P0 - Bedrock-inspired default HUD**: fewer visible buttons; advanced actions in a fold-out; larger
  touch targets; consistent icon language; auto-hide in menus; fade while typing.
- **P0 - Inventory / GUI scale control**: `guiScale` setting per instance with a live preview; presets
  Phone / Large Phone / Tablet; stored in options.txt.
- **P0 - Keyboard reliability**: focus/insets, cursor-aware forwarding, select-all/copy/paste, IME
  action handling, never cover the focused field.
- **P1 - Layout profiles**: named profiles, export/import JSON, share codes.
- **P1 - Gesture layer**: double-tap jump, two-finger tap, configurable swipe actions.
- **P1 - Haptics** on press/release/long-press with intensity setting.
- **P2 - Per-control key remapping UI** for every button, including mouse buttons and combos.
- **P2 - Tablet/TV/gamepad layouts** with auto-detection.

### 5.2 Performance (the potato-first promise)

- **P0 - Startup instrumentation** with per-stage timings in the console log and a startup budget.
- **P0 - Startup cuts**: lazy scans, cached verification, parallel asset checks, deferred UI, JVM flag
  tuning per tier, avoid redundant classloading, surface-ready gating.
- **P0 - Frame budget work**: resolution scale auto-tune, chunk/FPS presets at 45 FPS, GPU-aware
  renderer choice, MobileGlues config tuning, heap/GC tuning, avoid main-thread jank.
- **P1 - Live performance overlay**: FPS, frame time, memory, chunk count, GC pauses; toggleable.
- **P1 - Recomposition diet**: split UI state per screen, lifecycle-aware collection, immutable models.
- **P2 - Per-device benchmark on first run** to seed the optimization tier.
- **P2 - Background download/verify with WorkManager** so installs survive app restarts.
- **P3 - Baseline profiles / App Startup library / R8 full mode tuning**.

### 5.3 Content

- **P0 - Real skin catalog** (verified names) + local preset library.
- **P0 - Verify and harden mods/shaders on device**; clear error messages; one-tap install from Modrinth.
- **P1 - Mod update center** (check all, update selected, changelog).
- **P1 - Modpack import** (.mrpack, CurseForge zip) and instance export.
- **P1 - Shader one-tap** (Iris + Sodium + renderer auto-config + `iris.properties`).
- **P2 - Resource pack & world managers**.

### 5.4 Accounts & social

- **P0 - Microsoft OAuth** (device code or loopback flow, token refresh, multiple accounts).
- **P1 - Session health**: validate before launch, refresh silently, clear re-auth UI.
- **P1 - Skin sync** across accounts and the in-game KryonSkinPack.
- **P2 - Ely.by + custom authlib improvements**, auth server presets.
- **P3 - Friend/server sharing codes**.

### 5.5 Launcher UX

- **P0 - Settings cleanup**: every toggle does something; search; sensible grouping; reset section.
- **P1 - Loading/splash state**, consistent error banners with severity and actions.
- **P1 - Crash center**: triage, keep/delete, copy, share, redacted.
- **P1 - Downloads center** with progress, retry, cancel.
- **P2 - Onboarding wizard polish** (restore/import, recommended settings, skip).
- **P2 - Localization** (string resources + Weblate-ready).

### 5.6 Platform

- **P0 - Graceful game shutdown** (save safety).
- **P1 - Loaders**: Forge, NeoForge, Quilt.
- **P2 - Renderer/driver plugin system** and file manager.
- **P3 - Cloud sync** (settings/instances).

---

## 6. Performance Engineering Plan

### 6.1 Measure first

Add a `BootTimeline` logger in `GameActivity` emitting `BOOT[+1234ms] stage` lines for:
activity create → surface ready → engine loaded → JVM args built → JLI dlopen → JVM start → classpath ready →
first frame. Also record peak heap and available RAM at each stage. Target budgets (mid-range, first run after
install):

| Stage | Budget |
| --- | --- |
| Launcher cold open → onboarding ready | < 1.5 s |
| Tap Play → surface ready | < 1 s |
| Surface → JVM started | < 10 s (warm), < 30 s (cold) |
| JVM → first frame | < 15 s |
| Total cold launch | < 60 s |

### 6.2 Optimize in order of measured cost

1. **Verification & I/O** - cache SHA-1 results, parallelize, skip unchanged files.
2. **Classloading / JVM flags** - tier-specific flags, CDS/`-Xshare`, code cache, GC choice, metaspace.
3. **Asset extraction** - extract only what the launch needs; cache extraction manifests.
4. **UI jank** - recomposition diet, off-main decoding, no I/O in `update`.
5. **Rendering** - resolution scale, renderer/driver choice, MobileGlues tuning, chunk settings, FPS cap.
6. **Memory** - live-RAM budget, GC ergonomics, leak fixes (listeners, bitmaps).

### 6.3 Guardrails

- Every optimization must cite a measurement before/after.
- No "quality compromise": keep textures, keep chunks at the user's setting, prefer smarter work over lower fidelity.
- 45+ FPS at 6 chunks is the *target*, not a guarantee: report device-tier results honestly.

---

## 7. Execution Phases

| Phase | Scope | Exit criteria |
| --- | --- | --- |
| **0 - Audit** ✅ | Three deep audits, competitive scan | This report |
| **1 - Foundation** | P1 security + stability items, CI hardening, dead toggles | `test` + `lintVitalRelease` + `assembleRelease` green; no P1 open |
| **2 - Performance** | Boot timeline, startup cuts, recomposition diet, renderer tuning | Startup budget met on 3 device tiers |
| **3 - Controls** | Bedrock-style HUD, GUI scale, keyboard/IME, gestures, profiles | User can join a server and play with a clean HUD |
| **4 - Content** | Real skins, verified mods/shaders, update center | Mods/shaders/skins verified on device |
| **5 - Parity** | Microsoft OAuth, Forge/NeoForge/Quilt, modpack import | Account + loader matrix complete |
| **6 - Polish** | Localization, settings, crash center, docs | Weblate-ready, no dead toggles |
| **7 - Release** | Versioning single-source, SBOM, release notes | Signed release published |

### Current position

Phase 1 is essentially complete: v0.6.8 shipped the first 20+ fixes, and v0.6.9-0.6.11 plus the
`dream-launcher` branch landed most of the rest (S6 scrub, C17/C18/C24/C26/C28/C31, P1 boot timeline,
U7 GUI scale). Remaining concrete actions, in order:
1. Land the queued R2/R3 CI patch - three workflow files are ready but blocked on the GitHub App gaining the `workflows` permission (apply locally meanwhile).
2. Keyboard/IME device fixes (KRY-U8) - still the top reproducible complaint on real hardware.
3. Remaining P1 security items (KRY-S2/S3 upstream hash pinning).
4. Phase 2 performance work, using the now-shipped `BOOT[+ms]` timeline as its data source.

---

## 8. KPIs & Test Matrix

**KPIs:** crash-free sessions > 99% · ANR rate < 0.1% · cold start < 60 s · 45+ FPS at 6 chunks on the Potato tier
(aspirational) · mod install success > 95% · zero plaintext-token writes.

**Device tiers:** 2 GB / 32-bit ARM (clamped heap) · 3 GB ARM64 · 4-6 GB ARM64 · 8 GB+ flagship · tablet
(landscape, large screen) · emulator x86_64 · Bluetooth gamepad.

**Verification:** unit tests (all `core:*`) · `lintVitalRelease` · `assembleRelease` · manual smoke on a
real device for every release (launch, join server, type in Add Server, scroll inventory, toggle mods,
install shader, crash recovery).

---

## 9. Risks & Non-Goals

- **Cannot guarantee 45 FPS on the worst hardware.** We can optimize aggressively and set honest presets.
- **Cannot copy Bedrock's HUD.** Proprietary; we build an original Bedrock-inspired design.
- **iOS is out of scope** (this project is the Android launcher).
- **Bedrock Edition is out of scope** (this launches Java Edition).
- Upstream engine/JRE integrity pinning depends on publishing hashes from the upstream projects we already use.
- A large refactor (god objects) must be incremental to avoid destabilizing a shipping launcher.
