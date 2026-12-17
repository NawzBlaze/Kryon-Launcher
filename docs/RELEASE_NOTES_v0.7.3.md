# Kryon Launcher v0.7.3 — Dedicated Mini Server Keyboard, Shader & Crash Fixes

## Dedicated Built-in Server & Menu Keyboard
- **Zero-IME Built-in Mini Keyboard**: When typing in Minecraft menus (Server Name, Server Address, World Name, Search), Kryon opens a compact, draggable **Mini QWERTY Keyboard** at the bottom-center that sends every character directly via `CallbackBridge.sendChar` / `sendKeyPress` — bypassing Android IME autocorrect/composition glitches.
- **Full Server Address Support**: Dedicated number & symbol row (`0-9`, `.`, `:`, `-`, `_`, `/`), `⌫` Backspace, **Clear All** (`Ctrl+A` + Backspace), **Paste**, `Tab` (jump from Server Name to Server Address), `←` / `→` cursor arrows, `Enter`, and `Sys` toggle.

## Shaders, Surface Resize & Crash Fixes
- **Fixed Game Surface Resize Lag/Crashes**: Switched `GameActivity` to `windowSoftInputMode="adjustNothing"` so opening a keyboard no longer resizes Minecraft's OpenGL surface (`810 -> 360 -> 810`), preventing massive viewport re-allocations and crashes.
- **Auto-MobileGlues for Sodium & Iris**: Launching any instance with Sodium or Iris enabled automatically enforces `MobileGlues` (OpenGL 3.x), preventing `GL4ES` `exit(-1)` crashes.
- **MobileGlues Compute Shader Flag + Mobile Shader Preset**: Enabled `enableExtComputeShader` in MobileGlues config and added a **Mobile Shader** (`MakeUp - Ultra Fast`) quick preset in **Discover** that runs smoothly on Android GPUs without PC-only compute shader errors.

## Developer & Open-Source Credits
- Added the **Developer & Credits** card in **Settings** crediting **Shahnawaz Hussain (NawzBlaze)** along with upstream open-source projects.
