package com.kryon.launcher.core.model

/**
 * The launcher's own version, and the only place it is written down.
 *
 * Core modules have no `BuildConfig`, so this object is the source: `app/build.gradle.kts`
 * parses [VERSION_NAME] and [VERSION_CODE] out of this file at build time, and the release
 * workflow reads [VERSION_NAME] to match a release marker. That direction matters — the
 * version used to be typed in two places, so an APK could claim one version while the
 * User-Agent core modules send claimed another.
 *
 * To release: bump both constants, add `.github/releases/v<name>.json` whose `version`
 * matches [VERSION_NAME], and write `docs/release-notes/<name>.md`. Nothing else.
 *
 * **Versioning rule (set by the project owner, 2026-12):** releases step the PATCH
 * number — 1.3.0 → 1.3.1 → 1.3.2 — not the minor. A minor bump (1.3 → 1.4) is
 * reserved for a change that breaks compatibility with existing profiles, saves or
 * runtime packs; everything else ships as a small increment so users can adopt each
 * step without waiting for one large release. [VERSION_CODE] increments by one for
 * every release, whatever the name.
 */
object KryonVersion {
    const val VERSION_NAME = "1.3.13"
    const val VERSION_CODE = 144
    const val USER_AGENT = "KryonLauncher/$VERSION_NAME"
}
