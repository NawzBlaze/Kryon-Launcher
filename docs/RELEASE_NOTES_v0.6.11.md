# Kryon Launcher v0.6.11 — Crash-Log Privacy, Working Reduced-Animations & Hardened CI

## Privacy & security
- **Crash logs no longer leak your session token** (KRY-S6): at every launcher start the new
  `CrashLogScrubber` redacts the `hs_err*.log` files in every instance directory through
  `LaunchArgsBuilder.redactCrashReport`, which blanks `--accessToken` values. Crash logs you
  share for debugging no longer carry a live Ely.by/Microsoft session token.

## UI
- **"Reduced launcher animations" is back — and it actually works** (KRY-C28): a new switch
  under Settings → Appearance & Themes feeds the preference through `LocalReducedAnimations`
  (provided by `KryonTheme`), so onboarding transitions become instant
  (`None togetherWith None`). It persists via the existing `reduced_anim` SharedPreferences
  key. v0.6.10 removed the old toggle because it was dead code; this release makes it real.

## Continuous integration
- **Supply-chain hardening** (KRY-R2/R3): every GitHub Action used by the workflows is pinned
  to an immutable commit SHA, and every workflow declares least-privilege permissions
  (CI runs with `contents: read`; Release keeps only the `contents: write` it needs to
  publish). A compromised action can no longer do more than read this repository's code.

## Documentation
- `docs/IMPROVEMENT_PLAN.md` synced with code reality: S6 and C28 marked landed; C17, C18,
  C24, C26, C31, P1 and the core of U7 verified as already fixed and checked off.

## Notes
- Verified by the full unit-test suite and `lintVitalRelease` before publishing; the APK is a
  signed minified release build and a `.sha256` checksum is attached to the release.
