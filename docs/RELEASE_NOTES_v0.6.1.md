## Kryon Launcher v0.6.1 — Consistent Signing & Clean APK Packaging

Follow-up release to v0.6.0 fixing CI APK signing consistency and packaging:

- **Consistent Debug Signing (`app/debug.keystore`)**: All CI and local debug builds now share a deterministic debug keystore instead of generating a fresh random keystore per runner, preventing package-conflict errors on future updates. *(Note: if upgrading from an older build signed with a different keystore, uninstall the old `com.kryon.launcher.debug` package once before installing `v0.6.1`.)*
- **Clean APK Filename**: Renamed the release asset from `KryonLauncher-v0.6.0.apk` to `Kryon-v0.6.1.apk`.
- Includes everything from **v0.6.0** (Offline Mojang/Fabric caching, Ultra-Potato 2GB & Balanced 60 FPS tuning, MCPE-parity touch controls, First-run Onboarding Wizard, and ~145 unit tests).

---
**Install APK:** download `Kryon-v0.6.1.apk` (applicationId `com.kryon.launcher.debug`). The runtime and renderer engine is downloaded inside the app on first launch.
