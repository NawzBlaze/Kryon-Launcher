# Kryon Launcher v1.0.17 — shaders that keep the world

The last build answered "10 FPS with shaders" by cutting the render distance to 2 chunks. You told us that looked terrible, and you were right. This build undoes it and spends the frame budget where the research says it belongs.

## Shaders now use the pack's own profile

Iris/BLS packs ship tuned profiles — `Potato`, `Very Low`, `Low`, `Medium`, `High`, `Ultra` — and the spread between them is **1.5–1.75×** on the same GPU. Kryon now reads a pack's `shaders.properties`, indexes its own `profile.*` keys in declaration order, and writes the right one into the pack before launch:

- **Mid-range phones** get the cheapest profile that still has shadows (Complementary `VLOW`: short shadows, reflections and the full colour grading, no volumetrics).
- **Phone class (≤4.2 GB or a frames-first scale)** gets `POTATO`.
- Packs without profiles are left exactly as they are; the option file keeps every other choice you made.

Under a shader pack the render distance is now **6 / 5 / 4** chunks (was 4 / 3 / 2), the simulation distance trails it by one, and clouds are only dropped on the cheapest tier. The one-tap preset is **55% scale + 6 chunks**, and it says so honestly instead of pretending to be a frames-first mode.

Realistic expectations on an Adreno 618 / Snapdragon 720G with a mid pack: **25–40 FPS**. Light packs (MakeUp UltraFast, Sildur's Basic): **40–55**. 60 FPS with shaders is not available on this GPU class — without shaders, Sodium plus the mobile profile still gives 45–70.

## The launcher now tunes itself from measured FPS

The 60-second benchmark has always measured real engine frames; nothing used it to change a setting. It does now:

- **≥ 40 FPS** → next launch raises render scale by 8% and view distance by one chunk.
- **< 25 FPS twice in a row** → next launch lowers both by one step.
- **25–40 FPS** → hold. A slow world load is not a verdict.

A raise that later has to be undone becomes a ceiling for that phone, so the ladder cannot ping-pong between a setting that looked fine while standing still and one that collapses in a village. It never goes below 45% scale or 4 chunks, it stops measuring once it has settled (4 windows), and **any manual change to render scale, render distance or backend deletes the ladder file** — your choice always wins.

The performance card shows the current level, e.g. `Auto quality: 47% scale, 5 chunks (2 measured session(s), step -1)`.

## Everything from v1.0.16

Keyboard + mouse PC mode, the honest shader numbers, and the rest of the v1.0.x line are unchanged.
