# Kryon Launcher v0.7.6 — HUD Drag Fix, Richer Potato Quality & Playable Low-End Shaders

## HUD customization actually works now
- **Every HUD/control button keeps the position you drag it to.** The editor had a stale-state bug: each drag gesture kept adding to the position captured when the gesture started, so buttons snapped back and "position change nahi ho rahi". Fixed for all control buttons (Move Pad, Jump, Sneak, Attack, Use, Offhand, Sprint, Voice), the Hotbar and the Top Bar.
- Hotbar swipe-to-change-slot now also tracks the live selected slot.

## Potato preset: less compromise
- **Mipmaps ON (2 levels)** — kills the grainy/shimmering textures.
- **Fast clouds** instead of none, **more particles**, and a **hint of biome blending**.
- The real FPS levers stay aggressive: fast graphics, no smooth lighting, no entity shadows, render distance 4, half-density entities.

## Shaders on low-end phones (≤4.2 GB): built to be playable
Field tests showed 5-7 FPS; this release cuts the shader workload where it actually hurts:
- **View/simulation distance 3** with shaders active (4 on stronger phones)
- **Shadow pass halved**: Iris shadow distance 4 → 2 chunks, shadow maps 512px/48 blocks → **256px/16 blocks**
- **Render scale 40%** with FSR1 upscaling — and a hidden bug fix: a resolution floor was silently pinning 720p phones back to ~50%, cancelling every lower cut. The floor now lets the 40% profile through.
- Fast vanilla graphics through the shader (leaves/water skip the translucent pass)
- Your own shaderpack tweaks stay untouched — only the launcher's own profile is refreshed.

## Balanced preset: smoother on mid-end
- Render distance 6 → **5** and entity distance 0.75 → **0.6** (the first, least-visible cuts) after lag reports.
- Fancy graphics, smooth lighting, mipmaps, clouds, entity shadows and biome blend all stay ON.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings preserved (`versionCode` 24).
