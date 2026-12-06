## Kryon Launcher v0.6.2 — Kryon Obsidian HUD, Ultra-Potato Tuning & MCPE Controls

Production-ready update bringing the **Kryon Obsidian HUD** design, deeper potato optimizations, and tighter MCPE touch controls:

### UI & Design ("Kryon Obsidian HUD")
- Updated the default dark palette to deep obsidian surfaces (`#0F1417` → `#262B2E`) with **Ice-Cyan** (`#5CC8FF`) primary actions and **Amethyst** (`#D2BBFF`) highlights.
- Refined the top utility bar and hero console card with `1.dp` crystal-edge hairlines and faceted `10.dp` / `16.dp` radii.
- Fixed RTL icon mirroring in the Onboarding Wizard (`Icons.AutoMirrored.Filled.ArrowBack` / `ArrowForward`).

### Ultra-Potato & 60 FPS Optimizations
- **Potato & Low `options.txt`**: Disabled `screenEffectScale` and `fovEffectScale` (0.0) on modern MC, disabled enchantment `glintStrength` (0.0) on Potato, and enabled `useVbo=true` on legacy pre-1.15 versions.
- **GL4ES**: Added `LIBGL_NOBANNER=1` and `LIBGL_VSYNC=0` on Potato & Low tiers to eliminate EGL swap stalls.
- **G1GC (Balanced & High)**: Added `-XX:+AlwaysPreTouch` to eliminate first-GC page-fault frame hitches.

### MCPE-Parity Controls & HUD
- **Button Opacity Range**: Expanded from `30%–100%` to **`15%–100%`** for ultra-clean screen visibility.
- **Hotbar Horizontal Swipe**: Swipe left/right across the hotbar to cycle slots 1–9 smoothly (in addition to tapping).
- **Quick Drop (`Q`)**: Added a dedicated Drop Held Item button in the top-center Bedrock HUD bar.

---
**Install APK:** download `Kryon-v0.6.2.apk`. Signed with the shared keystore so it updates cleanly over `v0.6.1`.
