# Kryon Launcher — 0→Z Remaster Plan

> Execution blueprint for the full remaster: turning the open KRY-* backlog into shippable,
> CI-verified waves. Companion to `docs/archive/IMPROVEMENT_PLAN.md` (the audit); this file is the
> build order. One wave = one reviewed commit series on `remaster`, gated by CI
> (`test` + `assembleDebug`; release waves also run `lintVitalRelease` + signed
> `assembleRelease` via the marker-driven Release workflow).

---

## 0. Ground truth (audited 2026-12-15)

Verified against current `main` before this plan was written:

- **KRY-S3 (engine APK) is ALREADY FIXED in code** — `RendererPackManager` pins the
  Zalith 2.9.2 engine APK SHA-256 per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`), fails
  closed on mismatch, verifies every extracted file against the in-APK manifest SHA-1 +
  size, and validates ELF ABI. The improvement plan's "open" status was stale.
  *Follow-up in Wave A:* ~~re-compute and confirm those three pinned digests from the
  upstream release assets~~ **done 2026-12-15: all three upstream APK digests match the
  pins exactly (see §2).**
- **KRY-S2 (JRE archives) was the real open hole** — archives were downloaded from the
  mutable `2.9.2` tag with zero integrity verification and then executed. **Fixed in
  Wave A commit 1**: source pinned to immutable commit `ea0a8a6…`, SHA-256 pins for all
  19 runtime archives (computed from the pinned commit, xz-magic verified), fail-closed
  hash check before extraction, guard-rail tests.
- **Push-size constraint (tooling):** single-file pushes are capped at ~100 KB. That
  excludes direct rewrites of `GameActivity.kt` (~165 KB) and makes `KryonViewModel.kt`
  (~100 KB) borderline. Strategy: extract logic into new files (`core:*`, helpers) and
  keep god-object edits minimal; when a GameActivity edit is unavoidable, do it via a
  future session with the git data API (blob/tree/commit) instead of file-push.

---

## 1. Wave order (A→Z)

| Wave | Theme | Items (KRY-*) | Primary files | Verification |
| --- | --- | --- | --- | --- |
| **A** | Supply-chain trust | **S2** (done, commit 1), **S3 re-verified** (commit 2), **S10** (done, commit 4), **S9** (decision documented, commit 4; device gate in Wave D) | `RuntimePackManager.kt`, `RendererPackManager.kt`, `AndroidManifest.xml`, `core/runtime/cpp/kryon_bridge.c` | New pin tests; CI test+build |
| **B** | Auth & session health | **S5** (done: 401/403 handling, persisted stale-session flag, client token stored), **S7** (done: protector is now required), **S8** (done: in-process + cross-process key lock, race retry, invalidation handling) | `core/auth/*`, `app/.../AndroidKeystoreTokenProtector.kt`, `KryonApplication.kt` | Unit tests for session states |
| **C** | ViewModel stability batch | **C23** (done, commit 7), **C32** (done, commit 7), C21/C22/C25 (designed, deferred: single-file push size cap on `KryonViewModel.kt` — see §4), C29/C30 (deferred to banner rework) | `KryonViewModel.kt`, `MainActivity.kt` | Unit tests; CI build |
| **D** | GameActivity wave (data-API) | **C10/C11** (surface generation + `surfaceReady` gating), **C12** (graceful JVM shutdown), **C13** (re-read `pending_launch.json`), **C14** (real surface size in JVM args), **C15** (one coordinate space), **C16** (pointer cancel release), **C19** (`finish()` not `finishAndRemoveTask`), **C20** (move onCreate I/O off UI thread), S6 follow-up (scrub before game-process exit), **U8** (IME/insets focus fixes) | `GameActivity.kt` | Full CI + manual smoke list in PR |
| **E** | Performance | **P3** (skin decode off-main + cache), **P4** (no I/O inside `update{}`), **P6** (verification cache keyed by size+mtime), **P2** (split `KryonUiState` per screen), **P5** (engine load off UI thread), **P7** (semantic JNA version compare), **P8** (frame/mem telemetry into boot log) | `KryonViewModel.kt`, `SkinsScreen.kt`, `core/performance/*`, new `VerificationCache.kt` | Boot-timeline before/after numbers in PR |
| **F** | Controls & HUD | **U6** (Bedrock-inspired default preset, fold-out advanced), **U9** (layout profiles + JSON export/import), **U10** (edit-mode snapping/reset/preview), **U11** (auto-hide in menus, fade while typing), **U12** (haptics), **U13** (gesture layer), **U7 close-out** (GUI-scale live preview + tablet preset), **U14** (handedness presets) | `ControlLayoutStore.kt`, HUD composables, `SettingsScreen.kt` | CI build; HUD preset unit tests |
| **G** | Content trust | **M1** (verify skin names via real API or relabel as presets), **M4** (skin files by profile id), **M5/M6/M7** (host allowlist + byte caps + required checksums), **M8** (unique JRE staging + per-version lock — partially done by S2 work), **M9** (.mrpack / CurseForge zip import) | `core/skins/*`, `core/modplatform/*`, `MojangInstaller.kt` | Unit tests for caps/allowlist |
| **H** | Parity | **F1** (Microsoft OAuth: device-code flow, refresh, multi-account), **F2** (Forge/NeoForge/Quilt installers), **F5** (server bookmarks + one-tap join), **F4/F6/F7** | new `core/auth/msa/*`, `core/installer/*` | OAuth unit tests with mocked IdP |
| **I** | Launcher UX polish | Settings search + reset section, **C27** (`rememberSaveable`), crash center (triage/copy/share), downloads center, loading/splash states, empty/error states | screens under `app/.../ui/screens/` | CI build; screenshot list in PR |
| **J** | Localization & docs | **F3** (extract strings, Weblate-ready; ship `hi` + `en` first), **R7** (README/ARCHITECTURE/site sync), **R4** (version single-source in `gradle.properties` + CI assertion), **R9** (PR template, CODEOWNERS, Dependabot, SECURITY.md), **R10** (SBOM), **R1** (PR CI runs `lintDebug assembleRelease`), **R6** (release curl retries + upload-before-tag ordering) | res, docs, workflows | CI; locale smoke |
| **Z** | Remaster release | Cut v0.7.0 via marker: notes summarizing A–J; keep 45+ FPS/potato promises honest; update site + compatibility matrix | `.github/releases/v0.7.0.json` | Signed release published + smoke |

Rules: every wave cites its audit item IDs; no wave mixes unrelated fixes; CI green
before merge; releases only via the marker flow; GameActivity work (Wave D) lands only
after A–C are merged so reverts stay cheap.

---

## 2. Wave A details (merged via PR #17)

1. **S2 — runtime archive pinning** (commit 1):
   - `ZALITH_RUNTIMES_COMMIT = ea0a8a64cc2127be605c49117eeb33fbaaf9a49b` (tag 2.9.2
     resolved 2026-12-15; raw URLs at a commit are immutable).
   - `ARCHIVE_SHA256`: 19 pins covering every `presetForDevice` URL for majors
     8/17/21/25 × arm64-v8a/armeabi-v7a/x86_64/x86 (jre-25/bin-x86 does not exist
     upstream and is already rejected by `presetForDevice`).
   - Hashes computed from the pinned commit on 2026-12-15 and each download verified as
     a real xz stream before pinning (scripted, reproducible).
   - `downloadAndInstallJre` now hashes each archive after download and fails closed on
     mismatch or missing pin.
   - `RuntimePackHashPinsTest` locks the matrix (30 preset URLs ↔ 19 pins, digest shape,
     commit-pinned base, no mutable tag).
   - `USER_AGENT` synced to `KryonLauncher/0.6.11` (KRY-R8 hygiene).
2. **S3 digest re-verification** — DONE (commit 2): the three upstream ZalithLauncher
   2.9.2 engine APKs were re-downloaded from the GitHub release on 2026-12-15 and
   hashed; all three match `ENGINE_APK_SHA256` in `RendererPackManager` exactly:
   - `arm64-v8a`: `2fc5f60690fe85e29d979df5ea7ccda5e58c83e2e0a5010191f01a54e1ec37c4` ✓
   - `armeabi-v7a`: `4b213861c0028eef3bf0d22841ca5ef78b419f82ebe8e890b6d3aaaf5e4cacd9` ✓
   - `x86_64`: `076e1908be47bbf33c135309747eaf64752bb575e12170fda6a24e26e378d39f` ✓
   Sizes: 183,827,988 / 175,863,773 / 189,694,616 bytes. S3 is closed.
3. **S10 — shadow JNI exports removed** (commit 4): `kryon_bridge.c` exported five
   no-op `Java_org_lwjgl_glfw_CallbackBridge_*` stubs on the legacy Pojav ABI. Four of
   those names have no declaration in the bundled `CallbackBridge.java`; the fifth
   (`nativeSetGrabbing`) duplicates a method whose real implementation lives in the
   engine's `libpojavexec.so` — ART resolves JNI symbols across all loaded `.so` files,
   so a same-named no-op could silently hijack mouse grabbing depending on load order.
   All five are removed with an explanatory comment; binding now falls through to the
   engine's real implementation (and every `CallbackBridge` call site already catches
   `UnsatisfiedLinkError` when the engine pack is absent).
4. **S9 — pointer tagging decision documented** (commit 4): `allowNativeHeapPointerTagging="false"`
   stays. Re-enabling restores a real ARM64 exploit mitigation, but the embedded
   Pojav/Zalith engine chain is known upstream to require untagged heap pointers; Kryon
   runs that engine in-process, so this is a compatibility requirement. The rationale and
   the re-evaluation gate (device test matrix: arm64 flagship + 32-bit potato tier) are
   recorded as an XML comment in `AndroidManifest.xml`. Device verification itself rides
   with the Wave D on-device smoke list.

**Wave A is complete and merged (PR #17).**

---

## 3. Wave B details (this branch)

1. **S7 — token protector is required** (commit 5): `AccountRepository` no longer accepts
   a silent `NoOpTokenProtector` default. How tokens are stored at rest is now an explicit
   decision at every call site (production passes `AndroidKeystoreTokenProtector`, unit
   tests pass `NoOpTokenProtector` explicitly).
2. **S5 — session health** (commit 5):
   - `validateSession` now treats HTTP 401 **and** 403 as rejection (previously only 403).
   - A rejection persists `needsReauthentication = true` on the stored account through the
     new `markSessionInvalid(accountId)`, which reuses the KR-08 protected-blob retention
     so the ciphertext stays recoverable while the plaintext token is cleared.
   - The Yggdrasil `clientToken` minted at authenticate time is now stored on `Account`
     (`Account.clientToken`) instead of being discarded.
   - Auth failures surface precise messages for 401 (bad credentials) vs 403 (rejected).
   - `User-Agent` synced to `KryonLauncher/0.6.11` in both auth endpoints.
3. **S8 — Keystore key creation serialized** (commits 5-6):
   - In-process lock around key creation.
   - Cross-process `FileLock` (lock file under `filesDir/keystore/`) so the launcher and
     `:game` processes cannot race `generateKey` on the same alias — a raced regeneration
     would silently invalidate the other process's ciphertext.
   - Generation race healed by re-reading the existing key; a permanently invalidated key
     is deleted and regenerated once on encryption failure.
   - `KryonApplication` passes `lockDir` to opt into the cross-process lock (commit 6).
4. Tests: three `AuthAccountTest` constructions updated to pass `NoOpTokenProtector`
   explicitly; new `markSessionInvalid persists the stale-session flag...` test covers
   flag persistence, token clearing, sibling isolation and save/load round trips.

**Wave B is complete after commit 6.**

---

## 4. Wave C details (this branch)

1. **C23 — atomic account mutations** (commit 7): `selectAccount`, `removeAccount` and
   `upsertAndSelect` are now single `@Synchronized` read-modify-write operations.
2. **C32 — redacted launcher crash reports** (commit 7): launcher-process reports go
   through `LaunchArgsBuilder.redactCrashReport` like game `hs_err` logs.
3. **C21/C22/C25 — designed, deferred** (push-size cap on `KryonViewModel.kt`, which
   sits at ~101 KB with the changes applied and the connector caps single-file pushes):
   - **C21**: add `playInFlight = AtomicBoolean(false)`; in `playActiveInstance()` run
     `if (!playInFlight.compareAndSet(false, true)) return` on the main thread after every
     validation return (before launching) and clear it in the existing `finally`.
     `isBusyOperation` is only set inside `operationMutex.withLock` on IO, so two rapid
     Play taps both pass the busy check and queue a second full install pass.
   - **C22**: add `uiExceptionHandler = CoroutineExceptionHandler { _, e -> banner }` and
     `ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + uiExceptionHandler)`;
     replace all ~34 `viewModelScope.launch(Dispatchers.IO)` with `ioScope.launch`;
     cancel the scope in `onCleared`. Unexpected exceptions then surface via
     `statusBanner` instead of crashing the process.
   - **C25**: add `flagBusy()` ("Another operation is running. Try again when it
     finishes.") at the 11 silent `if (operationMutex.isLocked) return@launch` sites.
   - All three diffs are designed and reviewed; they land via the git-data-API session
     (§0 tooling constraint) in a follow-up commit series.
4. **C29/C30** (bootstrap loading state, banner severity model) are deferred to the
   banner rework in Wave I, where `statusBanner` becomes a structured type.
