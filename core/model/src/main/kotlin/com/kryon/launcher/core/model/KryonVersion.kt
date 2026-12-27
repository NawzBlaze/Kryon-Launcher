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
 * matches [VERSION_NAME], and write `docs/RELEASE_NOTES_v<name>.md`. Nothing else.
 */
object KryonVersion {
    const val VERSION_NAME = "1.1.1"
    const val VERSION_CODE = 126
    const val USER_AGENT = "KryonLauncher/$VERSION_NAME"
}
