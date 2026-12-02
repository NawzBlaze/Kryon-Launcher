# Kryon Launcher — Technical Architecture

## 1. Design Principles
1. **Zero-Bloat Launcher UI:** Never allocate heavy 3D OpenGL contexts just to render the launcher menu; use lightweight Jetpack Compose Canvas for skin previews and Coil with strict memory budgets for icons.
2. **Potato-First Defaults:** Every new device is profiled on startup (`DeviceProfiler`). Devices with <= 3 GB RAM or weak GPUs automatically get safe memory ceilings, reduced render scale (`65%`), and lightweight Potato UI mode.
3. **Clean Separation of Concerns:** All business logic lives in independent Gradle modules (`core:*`), making unit testing fast on desktop JVM without needing an Android emulator for core logic.

## 2. Module Responsibilities

### `:core:model`
Pure Kotlin data classes with `kotlinx.serialization`:
- `MinecraftInstance`, `ModLoader` (`VANILLA`, `FABRIC`, `NEOFORGE`, `FORGE`, `QUILT`)
- `Account` (`Offline`, `ElyBy`, `CustomAuthlib`, `Microsoft`)
- `SkinProfile`, `SkinModel` (`CLASSIC`, `SLIM`)
- `RendererBackend` (`GL4ES`, `MOBILE_GLUES`, `ZINK_TURNIP`, `VIRGL`, `ANGLE`)
- `DeviceProfile`, `PotatoPreset`

### `:core:performance`
- **`DeviceProfiler`**: Reads `/proc/meminfo` / `ActivityManager.MemoryInfo`, CPU core count, primary ABI, and GLES renderer string.
- **`PotatoOptimizer`**:
  - Caps JVM `-Xmx` safely (e.g., `768m` on 2 GB devices, `1152m` on 3 GB, `1536m` on 4 GB, `2560m+` on 6–8 GB+).
  - Selects GC flags (`-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions -XX:G1NewSizePercent=20 ...` or compact low-overhead flags for Java 8/17/21).
  - Selects optimal `RendererBackend` and resolution scale (`50%`–`100%`).
  - Curates the **Potato Boost** Modrinth optimization bundle (`sodium`, `lithium`, `ferrite-core`, `immediatelyfast`, `entityculling`, `modernfix`).

### `:core:auth` & `:core:skins`
- Unified `AccountRepository` supporting Offline, Ely.by, Custom Yggdrasil (`authlib-injector`), and Microsoft.
- Automatic JVM `-javaagent:<path>/authlib-injector.jar=<authUrl>` generation inside `LaunchArgsBuilder`.
- `SkinValidator` checks PNG dimensions (`64x64`, `64x32`), computes skin type (`CLASSIC` vs `SLIM`), and extracts head/body texture regions for lag-free Compose rendering.

### `:core:modplatform` & `:core:instances`
- `ModrinthClient` queries `https://api.modrinth.com/v2/search` & `/project/{id}/version` with strict timeouts and pagination.
- `InstanceManager` stores isolated instances in `filesDir/instances/<id>/` with `kryon.json` metadata and `mods/`, `shaderpacks/`, `resourcepacks/` folders.

### `:core:runtime`
- Native C++20 JNI bridge (`libkryon_bridge.so`) exposing device/ABI capabilities, fast native memory metrics, and launch environment preparation.
- `RuntimeRegistry` manages pluggable Android OpenJDK (Java 8 / 17 / 21) and LWJGL/Renderer (`GL4ES`, `MobileGlues`, `Zink`) packages so Kryon can download/link open-source runtime bundles cleanly without bloating the base APK.
