# Kryon Launcher v1.0.11 — The interface holds still

## "Inventory is tiny at the start, normal after a while"

Fixed at the cause, and this one was invisible until now.

Minecraft does not simply obey the GUI scale it is given: it clamps that value
to the window it renders into (it only allows scale N when the window is at
least N×320 pixels wide). Kryon renders into a scaled surface for FPS. On a
1080×2400 phone at a 50% render scale the window is 540 px, so GUI 3 was
silently clamped to **GUI 1** — the tiny inventory — and once dynamic
resolution had grown the window back, the same option became GUI 3. That is
the "small at first, average later" behaviour, and it is why the earlier
explicit-scale fix made no difference.

- One **plan** per session: a render scale and a GUI scale that fit each other.
  Auto matches the size your full screen would give; picking GUI 1–4 in
  Settings gives you exactly that size, with the render scale raised as far as
  it needs to be (960 px wide for GUI 3).
- **Dynamic resolution is off.** Every step resized the window, so the
  interface changed size mid-session and each resize cost a frame — the second
  half of the report. The profile's render-scale slider is the FPS lever now.
- The Play screen tells you when the interface raised the render scale, so the
  number never silently changes.
- If your profile sits right at the edge (for example 50% on a 1080p phone),
  Kryon raises it to 60% so the inventory is normal-sized. That is the price of
  a stable interface, and it is stated on screen.

## New loading screen

Rebuilt to the reference: real key art behind the panel, a violet orbit hero
card with the Kryon mark, the KRYON wordmark, "Minecraft <version>" with the
version in gradient violet, version and renderer chips, a ruled stage divider,
the live launch stage with "Ns in this stage", and a violet progress bar with
its percentage — plus the honest elapsed clock and the live stage chip on top.

Nothing invented: the bar reflects real completed launch stages, the clock is
real seconds, and the stage line is the stage the boot thread reported. No
per-frame Canvas drawing anywhere (the v1.0.3 crash source), so it costs the
JVM boot nothing.

## Still true from 1.0.10

- Missing mod dependencies are installed before launch (the MoreCulling →
  cloth-config exit code 1).
- Crash reports carry Minecraft's own crash file, one classified cause line,
  and the device's native page-size alignment.
