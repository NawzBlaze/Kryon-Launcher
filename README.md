<p align="center">
  <img src="docs/assets/kryon-logo.png" width="140" alt="Kryon Launcher Logo" />
</p>

<h1 align="center">Kryon Launcher</h1>

<p align="center">
  <strong>A fast, potato-phone friendly, open-source Minecraft: Java Edition launcher for Android.</strong><br/>
  Inspired by FreesmLauncher & Prism Launcher, built natively with Kotlin, Jetpack Compose, and a lean C11 JNI bridge.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-GPL--3.0-cba6f7?style=flat-square" alt="GPL-3.0 License" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-89b4fa?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-a6e3a1?style=flat-square" alt="Kotlin + Compose" />
  <img src="https://img.shields.io/badge/Native-C11%20JNI%20%2B%20EGL-f9e2af?style=flat-square" alt="C11 JNI" />
</p>

---

## Key Features

* **Potato-Phone Optimization Engine (`:core:performance`)**
  * Automatically profiles device RAM, 32/64-bit ABI, CPU cores, and SoC/GPU hints in `< 1 ms` (4 tiers: `Potato`, `Low-End`, `Balanced`, `High`).
  * Caps JVM `-Xmx` safely (including `-XX:+UseSerialGC`, `-Xms256M`, no `AlwaysPreTouch`, 32-bit clamp, `hs_err.log`) so Android's Low Memory Killer doesn't terminate the game on 2–4 GB RAM phones.
  * Version-aware `options.txt` tuner (`renderDistance`, fast graphics, minimal particles, 0 mipmaps, `30 FPS` thermal cap on Potato) while preserving keybinds.
  * **1-Click Potato Boost**: Installs version-filtered FPS mods (`Sodium`, `Sodium Extra`, `Lithium`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `Dynamic FPS`, `Krypton`, `Clumps`, `Starlight`, `Phosphor`, `ModernFix`).
  * **Zero-Lag UI Mode & Lite Mode**: Reduces animations, separates progress flows from main screen state, kills the launcher process on ≤3.4 GB phones during gameplay, and relaunches on exit.

* **1-Click Modrinth Hub (`:core:modplatform`)**
  * Browse and install **Mods**, **Shaders**, and **Resource Packs** directly from Modrinth API v2 with SHA-1 verification.
  * Toggle installed mods on/off per profile cleanly.

* **Accounts & Player Skin Studio (`:core:auth`, `:core:skins`)**
  * Supports **Offline**, **Ely.by**, and **Custom Authlib** profiles with automatic `-javaagent` `authlib-injector` configuration.
  * **Pixel-Art Full-Body Skin Preview** rendered on pure Compose Canvas plus cached web skin gallery, Ely.by lookup, and local `64×64` / `64×32` PNG import.

* **Freesm-Inspired Themes**
  * **Obsidian Violet (Catppuccin Mocha)**, **Daylight Crisp (Catppuccin Latte)**, **Rosé Pine**, **Fluent Dark**, and **AMOLED Potato Black**.

* **Mojang & Fabric Installer + Pocket-Style Controls (`:core:installer`, `:core:runtime`)**
  * Downloads `version_manifest_v2.json`, client JARs, OS-filtered libraries, game assets, Fabric loader libraries, and Android OpenJDK (Java 8 / 17 / 21).
  * `GameActivity` in an isolated `:game` process using `CallbackBridge` / `ZLBridge` / `VMLauncher` (`libpojavexec.so` + LWJGL 3.3.3 + `GL4ES` / `MobileGlues`), Pocket/Bedrock-style left joystick + right action cluster + 9-slot hotbar, interactive Control Layout Editor, hardware keyboard/gamepad support, and full Crash Report dialog.

---

## Current Status & Roadmap

- [x] Multi-module Kotlin + Jetpack Compose architecture & Pojav/Zalith host-side bridge (`CallbackBridge`, `ZLBridge`, `VMLauncher`)
- [x] 4-tier Device profiler, Potato JVM tuner, version-aware `options.txt` Tuner, & 1-Click Potato Boost
- [x] Offline / Ely.by / Custom Authlib accounts + Full-Body Skin Studio & Web Skin Gallery
- [x] Live Modrinth v2 browser + Mojang & Fabric downloader + OpenJDK `.tar.xz` installer
- [x] Pocket/Bedrock-style touch controls + interactive in-game Control Layout Editor + Crash Report Viewer
- [x] **R8 Release APK (`v0.5.0-beta`)**
- [ ] **Next:** On-device end-to-end 3D frame verification across Adreno / Mali / x86_64 GPUs

---

## Architecture

```text
Kryon Launcher/
├── app/                   # Jetpack Compose UI, Themes, GameActivity, ViewModel
├── core/
│   ├── model/             # Pure Kotlin domain models
│   ├── performance/       # DeviceProfiler, PotatoOptimizer, options.txt Tuner
│   ├── auth/              # Offline, Ely.by, Custom Authlib, authlib-injector
│   ├── skins/             # PNG validator, Ely.by skin fetcher, SkinRepository
│   ├── modplatform/       # Modrinth API v2 client & SHA-1 downloader
│   ├── instances/         # Isolated per-version profiles & mod toggles
│   ├── installer/         # Mojang manifest v2, Fabric Meta, authlib-injector
│   └── runtime/           # C11 JNI bridge (EGL/input/JLI_Launch), JRE & Renderer managers
└── docs/                  # Architecture, Contributing, Code of Conduct, Brand Assets
```

---

## Building from Source

```bash
./gradlew test assembleDebug
```

Requirements: **JDK 21**, **Android SDK 35**, **NDK 27+**, **CMake 3.22.1+**.

---

## License & Credits

Licensed under **GNU General Public License v3.0** ([LICENSE](LICENSE)).

Inspired by **FreesmLauncher**, **Prism Launcher**, **ZalithLauncher 2**, **MojoLauncher**, and **Amethyst / PojavLauncher**.
