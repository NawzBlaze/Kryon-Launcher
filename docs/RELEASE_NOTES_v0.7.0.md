# Kryon Launcher v0.7.0 — Bedrock-Parity HUD, Microsoft OAuth, Boot Screen & Mid-End Performance

## In-Game Experience & Controls
- **Animated Boot Loading Screen**: Replaced the blank black startup screen with a full-screen animated loading screen showing instance name, Minecraft version, active renderer, live boot progress, and quick `View Logs` / `Cancel` controls.
- **Pixel-Accurate Hotbar & Bedrock Inventory (`...`)**: Hotbar touch strip now matches Minecraft Java's exact `182 * guiScale` width on every phone screen, with a Bedrock-style `...` Inventory button docked beside it and long-press to drop (`Q`).
- **Smooth Joystick Sprint-Lock & 0ms Bedrock D-Pad**: Joystick now smoothly locks `SPRINT` when held at the top rim (`380ms`) instead of snapping abruptly; D-Pad responds with zero touch-slop delay and active diagonal corner tiles.
- **Ultra-Compact Floating Keyboard**: Slimmer single-row draggable keyboard bar with reliable `Paste`, `Send/Enter`, and expandable quick keys (`Esc`, `Tab`, `Ctrl+V`, `↑`, `↓`, `F3`, `F1`, `Clear`), plus automatic open when tapping text fields.
- **Cleaner Minimal HUD**: Removed the unused Mic button from the default HUD and redesigned the `⋯` Quick Menu into a clean 2-column icon grid.
- **Background Audio Pause**: Game audio mutes cleanly when switching to the home screen or another app and restores on resume.

## Accounts, Mods & Skins
- **Microsoft OAuth 2.0 (Optional)**: Sign in with a Microsoft account (Device Code Flow + automatic token refresh) in **Settings → Accounts** to join official `online-mode=true` servers, while Offline accounts continue to work directly.
- **Mods, Shaders & Resource Packs**: Blocks mod installs onto Vanilla instances with a clear message, auto-switches renderer to MobileGlues for Sodium/Iris/Shaders, and auto-activates installed resource packs in `options.txt`.
- **Offline Skins Fix**: Syncs the active skin across all 9 Minecraft 1.19.3+ default skin paths (`wide/` + `slim/` + legacy) with `supported_formats: [4, 99]`.

## Performance & Setup Speed
- **Mid-End Phone Performance**: Keeps 4–6 GB devices on `BALANCED` (`G1GC` + full C2 JIT + `MaxGCPauseMillis=25`) instead of throttling them to `LOW` C1-only mode, and enables C2 JIT on 64-bit 4+ core `LOW` devices for faster chunk loading.
- **Faster Runtime Setup**: Buffered 64 KB `.tar.xz` extraction, higher library/asset download concurrency, and live MB/% progress for engine and Java downloads.
