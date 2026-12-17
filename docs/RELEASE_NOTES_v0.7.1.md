# Kryon Launcher v0.7.1 — Faster Play Launch, Surface Scaling & Smooth UI

## Performance & Launch Speed
- **Verified-Files Cache**: `MojangInstaller` now caches per-version SHA-1 verification (`.verified`), skipping redundant re-hashing of 3,500+ assets and libraries on subsequent Play taps while still verifying any missing files.
- **Off-Main-Thread Skin Decoding**: `SkinPreviewCanvas` decodes skin PNGs on `Dispatchers.IO` with a 24-entry `LruCache`, eliminating UI frame drops when browsing skins or switching tabs.
- **Numeric JNA Version Selection**: Fixed `RendererPackManager.findJnaNativesDir` so newer JNA versions (e.g. `5.13.0` over `5.9.0`) are selected accurately.

## Stability & In-Game Polish
- **Real Scaled Surface Dimensions**: `GameActivity` now rewrites `-Dglfwstub.windowWidth`, `-Dglfwstub.windowHeight`, and `-Dcacio.managed.screensize` with the actual scaled `SurfaceView` dimensions before starting the JVM.
- **Clean Exit to Launcher**: Exiting Minecraft when `relaunchOnExit` is off now calls `finish()` instead of `finishAndRemoveTask()`, returning directly to `MainActivity`.
- **Resilient Background Operations**: Added a `CoroutineExceptionHandler` across `KryonViewModel` background tasks and synchronized account state mutations (`markSessionInvalid`, `selectAccount`, `removeAccount`).
