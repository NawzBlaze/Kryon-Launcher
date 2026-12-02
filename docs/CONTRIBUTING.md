# Contributing to Kryon Launcher

Thank you for helping make **Kryon Launcher** the fastest, cleanest open-source Minecraft: Java Edition launcher for Android!

## Principles
1. **Potato-First Performance:** Every PR should respect low-RAM (2–3 GB) devices—avoid heavy UI overdraw, unbounded image caches, or blocking the main thread.
2. **Modular Architecture:** Keep business logic inside `:core:*` Gradle modules so desktop JVM unit tests remain fast.
3. **GPL-3.0 Compliance:** All contributions are licensed under the **GNU General Public License v3.0**. Credit upstream open-source projects properly.

## Local Development
1. Open `D:\Kryon Launcher` (or your cloned repo) in Android Studio / CLI with **JDK 21** + **Android SDK 35** + **NDK**.
2. Run all unit tests before submitting a PR:
   ```bash
   ./gradlew test
   ```
3. Build the Debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
