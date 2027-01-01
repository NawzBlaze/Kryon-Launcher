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
- `RendererBackend` (`AUTO`, `GL4ES`, `NG_GL4ES`, `MOBILE_GLUES`, `ZINK`)
- `ModKeys` (`ExtraKeyBinding`, `KeyNames`, `ModKeyCatalog`, `ControlLayoutConfig.extraKeys`):
  the HUD's mod-key layer. `ModKeyCatalog` maps an installed jar name to the keybinds that
  mod documents (Cobblemon → R/M/O/↑/↓/Alt, Voice Chat → V, Mod Menu → M, JourneyMap → J,
  zoom mods → C), drops keys the HUD already sends, and de-duplicates across mods;
  `syncedModKeys` reconciles a saved layout with the profile's current `mods` folder so a
  key appears with its mod and disappears with it (manual keys are never touched).
  `KeyNames.PICKER_ROWS` is the full PC keyboard the in-game picker renders, so "add any
  key" is data, not a hand-written UI list.
- `DeviceProfile`, `OptimizationPlan`, `PerformanceTier`, `ControlLayoutConfig`
- `HudEditing` (`HudEditHistory`, `HudGeometry`, `resetSlot` / `resetAllSlots`): the
  in-game HUD editor's rules, kept out of Compose so they are unit-testable. Undo/redo
  snapshots the whole immutable `ControlLayoutConfig` (an exact inverse per gesture is
  where undo bugs come from) and coalesces a burst of drag/slider updates into one step,
  so undoing a drag is one tap instead of forty. Snapping and nudging are expressed in
  **dp** and converted with the device density once, at the point of use: the editor used
  to snap to 8 raw pixels and nudge by 6, which is an invisible 2.7 dp grid on a 3× phone
  and a coarse 8 dp one on a 1× tablet — the same build felt different on every device.

### `:core:performance`
- **`DeviceProfiler`**: Reads `ActivityManager.MemoryInfo` (total + available RAM), `Process.is64Bit()`, `Build.SUPPORTED_ABIS`, CPU count, SoC hardware strings, and the Android Go `isLowRamDevice` flag. The launcher's first plan is built only after `GpuProbe.awaitResult` (bounded ≤3 s, cache-first) so `gpuGlEsVersion` is measured rather than 0 on a cold install — otherwise the GLES renderer gate was inactive exactly on the first launch after install or an OTA.
- **`PotatoOptimizer`**: Computes complete, consistent `OptimizationPlan` presets (`POTATO`, `LOW`, `BALANCED`, `HIGH`) with 32-bit heap clamping (`<= 700 MB`), SerialGC/G1GC selection, and per-instance heap override support. Android Go devices are forced to `POTATO`. On `POTATO`/`LOW` (and any device `<= 3.5 GB` total RAM) the heap is additionally clamped by a live budget: `clamp(80% of available RAM - 128 MB headroom, 384 MB, static ceiling)`, so heap size follows what the OS can actually spare right now. The Potato JVM profile is lean: `SerialGC` on 32-bit (G1 tiny/lean on 64-bit), full tiered C2 JIT everywhere (`Tier4InvocationThreshold` at HotSpot's default 5000, `CICompilerCount` scaled 2–4 per CPU, no `ReservedCodeCacheSize` cap), `MaxMetaspaceSize=256m`, and the uncapped 260 FPS engine ceiling.
  * **The suggested version is a function of the heap, not just the tier.** `suggestVersionFor` keeps the tier's preferred build (`1.21.1` weak tiers, `1.21.4` strong) when that build's heap floor is reachable, and otherwise walks a 1.16.5→1.21.1 ladder down to the newest build the plan can actually start. It uses the same 0.65 fit ratio as `LaunchViability`, so the launcher can never recommend a version its own memory verdict then refuses — the 2 GB failure mode where "1.21.1 needs ~1400 MB, this plan is 448 MB" produced either a veto dialog or a JVM that died before the title screen. A cross-module test (`LaunchViabilityTest`) fails if the two rules drift apart.
  * **`ExitOnOutOfMemoryError` is Potato-tier-inclusive off.** On a deliberate 448–768 MB heap a heap wall is the likeliest failure; hard-exiting it produced "exit 1, no Java exception" that no dialog could explain. With the flag off the `OutOfMemoryError` reaches the log and classifies as `OUT_OF_MEMORY`. Larger tiers keep the clean exit.
  * Renderer routing treats "no probe yet **and** no resolvable GPU vendor" as unknown and takes the GL4ES compatibility wrapper instead of guessing MobileGlues (which needs GLES 3.1+ and black-screens when guessed wrong).
- **`PotatoMinecraftOptionsTuner`**: Backs up `options.txt` and tunes video settings cleanly for both `1.x` and `26.x` versions while preserving keybinds. Potato/Low tiers get `prioritizeChunkUpdates:0` (emitted only for MC >= 1.16.2 via the version comparator; chunk rebuilds stop pre-empting frames) and an optional `maxFpsOverride` that wins over the tier default.
- **`PotatoBoostCatalog`**: Version- and loader-filtered Modrinth optimization mod catalog.

### `:core:auth` & `:core:skins`
- **`AccountRepository`**: Manages Offline, Ely.by and custom authlib Yggdrasil accounts with `TokenProtector` encryption (`AndroidKeystoreTokenProtector` AES-256-GCM on Android) and transparent legacy plaintext migration. `MicrosoftAuthClient` holds an OAuth device-code implementation, but it is **not wired into the UI** — Microsoft sign-in is not a supported feature (see `README.md`), so official servers and Realms are unavailable.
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
- **`RendererFallbackPolicy`**: which backend to try after a launch dies *before* its first frame. The self-heal used to flip to "the other" renderer in both directions, so a GL4ES death — GL4ES is the safest backend in the pack — was answered with MobileGlues, which needs GLES 3.2+, and the next launch died the same way. The policy walks **down** only (`MOBILE_GLUES`/`NG_GL4ES` → `GL4ES`, `ZINK` → `MOBILE_GLUES` only when the probe proved ES 3.2, else `GL4ES`, `GL4ES` → terminal), never retries a backend that already failed for that instance, and says so plainly when there is nothing safer left. Sodium/Iris force MobileGlues only when the measured stack can host it; otherwise the launch runs GL4ES and explains why instead of dying at GL init forever.
- **`RuntimePackManager` & `RendererPackManager`**: Hardened archive extraction (`ArchiveSecurity`), `release` + ELF machine ABI verification (`AbiUtils`), selective Zalith `2.9` component extraction with `manifest.json` SHA-1 verification, and `OpenJDK 8/17/21/25` management.
- **`LaunchArgsBuilder`**, **`SurfaceScaleHelper`**, **`GlfwInputMapper`**: Builds verified Pojav/Zalith env (`POJAV_RENDERER`, `LIBGL_*`, `POJAVEXEC_EGL`, `MG_DIR_PATH`), Caciocavallo / `MioLibPatcher` / `MioLaunchWrapper` / JNA / DNS args, single-pass surface scaling, and full keyboard/mouse/gamepad mappings. Potato-tier GL4ES launches additionally set `LIBGL_SHRINK=2` (upstream-verified texture shrinking: only textures with a side > 512 px are halved, saving GPU memory/bandwidth on 1–2 GB devices without touching vanilla 16 px block textures).
