# Baseline Profile

The app ships a hand-written seed profile at `app/src/main/baseline-prof.txt` covering the
launcher startup classes (`MainActivity`, `KryonApplication`, `KryonViewModel`, theme and brand
header). AGP merges it into the APK and ART uses it for ahead-of-time compilation of the startup
path on API 28+; `androidx.profileinstaller` (added as a dependency) installs/refreshes it on
devices that need it.

## Why the Baseline Profile Gradle plugin is not applied yet

The `androidx.baselineprofile` plugin requires a **Macrobenchmark module** (a device-only
`androidTest` module that generates the profile by running the app). That module is explicitly
out of scope for this phase, so the plugin cannot be applied yet - applying it without a profile
producer fails configuration.

## Generating the real profile (later phase)

1. Add a `:baselineprofile` module with `com.android.test`, applying
   `androidx.baselineprofile` and depending on `:app`.
2. Apply `androidx.baselineprofile` in `app/build.gradle.kts` with:
   ```kotlin
   baselineProfile {
       saveInSrc = true
   }
   ```
3. Run on a connected device:
   ```
   ./gradlew :app:generateBaselineProfile
   ```
   This overwrites `app/src/main/baseline-prof.txt` with measured startup rules.
4. Verify packaging:
   ```
   ./gradlew :app:assembleRelease
   unzip -l app/build/outputs/apk/release/*.apk | Select-String baseline.prof
   ```
   Expected: `assets/dexopt/baseline.prof` and `assets/dexopt/baseline.profm` are present.

Until then, treat the bundled profile as a conservative seed, not a measured optimization.
