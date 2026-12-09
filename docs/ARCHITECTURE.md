# Kryon Launcher — Technical Architecture

## 1. Design Principles
1. **Zero-Bloat Launcher UI:** Never allocate heavy 3D OpenGL contexts just to render the launcher menu; use lightweight Jetpack Compose Canvas for skin previews and Coil with strict memory budgets for icons.
2. **Potato-First Defaults:** Device RAM, 32/64-bit ABI, CPU cores, and SoC hints are inspected on startup (`DeviceProfiler`). Low-RAM and 32-bit devices get safe `-Xmx` ceilings (static device ceiling plus a live free-RAM budget), SerialGC, reduced resolution scale, and reduced UI animations. Android Go (`isLowRamDevice`) is treated as potato hardware regardless of total RAM.
3. **Clean Separation of Concerns:** Domain models, performance tuning, auth, skins, Modrinth client, instance management, installers, and runtime/arg construction live in independent Gradle modules (`core:*`) for fast JVM unit testing.

## 2. Module Responsibilities

### `:core:model`
Pure Kotlin domain models and version comparator (`kotlinx.serialization`):
- `MinecraftVersion`: Parses and compares both traditional (`1.16.5`, `1.21.4`) and year-based (`26.1`, `26.3`) versions, maps Java requirements (`8`, `17`, `21`, `25`), LWJGL version (`3.3.3` vs `3.4.1`), and blocks unsupported `< 1.13` LWJGL 2 versions.
- `MinecraftInstance`, `ModLoader` (`VANILLA`, `FABRIC`)
- `Account`, `SkinProfile`, `SkinModel` (`CLASSIC`, `SLIM`)
- `RendererBackend` (`AUTO`, `GL4ES`, `MOBILE_GLUES`)
- `DeviceProfile`, `OptimizationPlan`, `PerformanceTier`, `ControlLayoutConfig`

### `:core:performance`
- **`DeviceProfiler`**: Reads `ActivityManager.MemoryInfo` (total + available RAM), `Process.is64Bit()`, `Build.SUPPORTED_ABIS`, CPU count, SoC hardware strings, and the Android Go `isLowRamDevice` flag.
- **`PotatoOptimizer`**: Computes complete, consistent `OptimizationPlan` presets (`POTATO`, `LOW`, `BALANCED`, `HIGH`) with 32-bit heap clamping (`<= 700 MB`), SerialGC/G1GC selection, and per-instance heap override support. Android Go devices are forced to `POTATO`. On `POTATO`/`LOW` (and any device `<= 3.5 GB` total RAM) the heap is additionally clamped by a live budget: `clamp(80% of available RAM - 128 MB headroom, 384 MB, static ceiling)`, so heap size follows what the OS can actually spare right now. The Potato JVM profile is lean: `SerialGC`, C1-only JIT (`TieredStopAtLevel=1` + `CICompilerCount=1`), `MaxMetaspaceSize=256m`, `ReservedCodeCacheSize=32m`, `MinHeapFreeRatio=20`/`MaxHeapFreeRatio=40`, and a 45 FPS ceiling.
- **`PotatoMinecraftOptionsTuner`**: Backs up `options.txt` and tunes video settings cleanly for both `1.x` and `26.x` versions while preserving keybinds. Potato/Low tiers get `prioritizeChunkUpdates:0` (emitted only for MC >= 1.16.2 via the version comparator; chunk rebuilds stop pre-empting frames) and an optional `maxFpsOverride` that wins over the tier default.
- **`PotatoBoostCatalog`**: Version- and loader-filtered Modrinth optimization mod catalog.

### `:core:auth` & `:core:skins`
- **`AccountRepository`**: Manages Offline and Ely.by Yggdrasil accounts with `TokenProtector` encryption (`AndroidKeystoreTokenProtector` AES-256-GCM on Android) and transparent legacy plaintext migration.
- **`SkinRepository` & `SkinValidator`**: Validates `64x64` / `64x32` PNGs and fetches skins from web/Ely.by.

### `:core:modplatform` & `:core:instances`
- **`ModrinthClient` & `ModInstallCoordinator`**: Queries Modrinth API v2, validates SHA-1 checksums, sanitizes filenames, resolves `required` dependencies, checks `incompatible` conflicts, and avoids duplicate JARs via `tracked_resources.json`.
- **`InstanceManager`**: Stores isolated instances in `filesDir/instances/<id>/` with atomic `.tmp` writes.

### `:core:installer`
- **`MojangInstaller` & `FabricInstaller`**: Fetches `version_manifest_v2.json`, client JARs, OS-filtered libraries, asset objects (with SHA-1 verification), and Fabric Meta profiles (deduplicating Maven artifacts by `group/artifact` so loader libraries take precedence).
- **`AuthlibInjectorInstaller`**: Downloads pinned `authlib-injector-1.2.8.jar` with SHA-256 verification.

### `:core:runtime`
- **Pojav/Zalith Java Bridges**: `ZLBridge`, `ZLNativeInvoker`, `LoggerBridge`, `NativeLibraryLoader`, `VMLauncher`, `CallbackBridge`, and `CriticalNativeTest` matching `libpojavexec.so` / `libexithook.so` / `libpojavexec_awt.so`.
- **`kryon_bridge.c` (`libkryon_bridge.so`)**: C11 JNI helper for native memory/CPU inspection.
- **`RuntimePackManager` & `RendererPackManager`**: Hardened archive extraction (`ArchiveSecurity`), `release` + ELF machine ABI verification (`AbiUtils`), selective Zalith `2.9` component extraction with `manifest.json` SHA-1 verification, and `OpenJDK 8/17/21/25` management.
- **`LaunchArgsBuilder`**, **`SurfaceScaleHelper`**, **`GlfwInputMapper`**: Builds verified Pojav/Zalith env (`POJAV_RENDERER`, `LIBGL_*`, `POJAVEXEC_EGL`, `MG_DIR_PATH`), Caciocavallo / `MioLibPatcher` / `MioLaunchWrapper` / JNA / DNS args, single-pass surface scaling, and full keyboard/mouse/gamepad mappings. Potato/Low-tier GL4ES launches additionally set `LIBGL_SHRINK=7` (upstream-verified texture shrinking: textures with a side > 512 px are halved and empty textures are skipped, saving GPU memory/bandwidth on 1–2 GB devices; the ≥1024 px block atlas is halved as well, so block textures look softer). `LIBGL_MIPMAP=3` (mipmaps fully disabled) is Potato-only; other tiers use gl4es' default `0`.
