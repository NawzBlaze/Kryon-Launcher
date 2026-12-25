package com.kryon.launcher.core.model

/**
 * Single source of truth for the launcher's own version string, used for
 * User-Agent headers and diagnostics. Keep in sync with `versionName` in
 * `app/build.gradle.kts` (core modules have no BuildConfig).
 *
 * Bump together with the app versionCode and a new release marker file;
 * the release workflow only fires for a marker matching versionName.
 */
object KryonVersion {
    const val VERSION_NAME = "1.0.11"
    const val USER_AGENT = "KryonLauncher/$VERSION_NAME"
}
