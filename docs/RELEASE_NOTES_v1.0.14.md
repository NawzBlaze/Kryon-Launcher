# Kryon Launcher v1.0.14 — Editing the HUD stops fighting you

## The editor now opens position-first

Previously the Customize HUD panel opened *over* the controls it exists to let
you move, and it was the first thing you saw. Now edit mode opens **collapsed**
with one thin bar at the top:

- **Done** — save and leave
- the **selected element's name**
- a **four-way nudge pad** (6 px per tap, exact placement without dragging)
- **More** — the detail sheet (sensitivity, toggles, sprint mode, presets, reset)

The whole middle of the screen stays free: tap an element to select it and drag
it where you want. Drag a corner-of-screen element precisely with the nudge pad
instead of fighting your thumb.

## "The game menu does not open on some phones"

Real bug, now fixed at the cause. The pause, chat and back buttons sent
**press and release in the same frame**. Minecraft samples key state once per
frame, so on a phone rendering slowly both events landed between two polls and
the key was never registered — the menu simply did not open. Taps now hold the
key for ~90 ms, so at least one frame always sees it pressed.

## Coming next (not in this release)

Every version in the list should launch. Kryon runs **1.13 and newer** today;
1.7.10 / 1.8.9 / 1.12.2 need an LWJGL 2 bridge, Java 8 and the legacy launch
arguments — a separate engine job, not a settings toggle. Say the word and that
is what I take on next.
