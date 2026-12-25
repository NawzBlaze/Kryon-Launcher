# Kryon Launcher v1.0.16 — PC mode, and the truth about shaders

## Keyboard + mouse = PC mode

Connect a keyboard **and** a mouse and the launcher behaves like a desktop
client:

- The whole touch HUD disappears — joystick, action buttons, hotbar strip. One
  line on screen says why. Edit mode still draws the HUD, so it can still be
  arranged.
- The game surface **captures the pointer**, so mouse movement arrives as
  relative deltas and turns the camera exactly like a desktop game window;
  capture is released the moment a GUI opens, so menus stay clickable.
- Clicks map to GLFW left / right / middle. Hardware keys already worked and
  are unchanged.
- Detection uses Android's own device list (add / remove / change), and virtual
  or on-screen keyboards never count.

## Shaders: 10 FPS, and what is actually possible

Frames-first preset, from **Settings**:

- 35% render scale, 2-chunk render distance, cheapest shadow profile, clouds
  off, entity distance 0.35.
- A profile at 45% render scale or below is treated as frames-first at launch,
  so even a 6 GB phone gets the cheapest shader profile: RAM was never the
  limit here, the GPU is.

The honest numbers on an Adreno 618 / Snapdragon 720G class phone:

| shader pack | realistic FPS |
|---|---|
| MakeUp UltraFast / Sildur's Basic / Chocapic Very Low | 35–50 |
| Complementary / BSL on medium | 10–20 |
| Anything with volumetrics + 1024px shadows | 5–10 |

60 FPS **under a shader pack** is not physically available on this GPU class —
no launcher can buy that. What Kryon guarantees instead is that the cheapest
shader profile is applied automatically, that the renderer and resolution are
paced for it, and that the interface tells you the real expectation rather than
promising a number it cannot deliver.

If 60 FPS is the goal: run without shaders (Sodium + our mobile profile reaches
45–70), or keep shaders at 35% scale and accept 30–45.

## Unchanged

Dependency repair that never blocks Play, crash reports that explain
themselves, one render/GUI scale per session, the reference-matched loading
screen, the HUD editor bars, and held key taps.
