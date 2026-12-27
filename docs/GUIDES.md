# Kryon Launcher — Guides

Short, practical guides. Each one answers "where do I tap" and "why is it like that".

- [Mods that need keys (Cobblemon, Voice Chat, maps)](#mods-that-need-keys)
- [Adding any key yourself](#adding-any-key-yourself)
- [Moving and resizing HUD buttons](#moving-and-resizing-hud-buttons)
- [Why the touch buttons only appear inside a world](#why-the-touch-buttons-only-appear-inside-a-world)

---

## Mods that need keys

Some mods are played with **keys the launcher has to press for you**, because a phone
has no keyboard of its own. Kryon now adds a button for every such key — but only for
the mods that are actually installed in that profile.

### What appears, and why

| Installed mod | Buttons you get | What they do |
|---|---|---|
| Cobblemon | `R` | Send out / recall your Pokémon, start a battle |
| | `M` | Party summary (starter selection before your first Pokémon) |
| | `O` | Hide or show the party overlay |
| | `▲` `▼` | Previous / next party slot |
| | `Alt` | Freelook while riding |
| Mod Menu | `M` | Open the mod list |
| JourneyMap | `J` | Open the world map |
| Zoomify / Ok Zoomer | `C` | Hold to zoom |
| Simple Voice Chat | *nothing added* | The HUD's existing **Voice** button already sends V |

These are the mods' own default keybinds. Cobblemon 1.8.4 declares exactly six keys
(R, M, O, ↑, ↓, Left Alt) and that is exactly what you get — no extras.

### When they appear and disappear

- **Install** the mod → next time you enter a world, its keys are on the HUD.
  (The launcher reads the profile's `mods` folder at the start of each session.)
- **Delete** the mod → next time, its keys are gone, together with any position you
  had dragged them to.
- Keys **you** added by hand are never removed by that.

### Why not just show every key?

Because that is the thing that makes a touch HUD unusable. A vanilla profile gets zero
extra keys; a Cobblemon profile gets six; a Cobblemon + map + zoom profile gets eight.
Nothing is ever added "just in case".

### Placement

The keys stack upwards from just above the **Voice** button on the action side, in a
column that wraps to a second column after five keys — out of the way of the crosshair,
reachable by the thumb that already does jump and attack. If you use left-handed mode
they mirror with the rest of the HUD.

### Moving, hiding or resizing one

Customize HUD → **Controls** → the key appears in the list as `M key`, `R key`, … Tap it,
then use the position, size and opacity controls, or drag it directly while Customize HUD
is open. **Reset this control** puts it back to its default spot.

---

## Adding any key yourself

Some tutorials, servers or mods expect a key that no mod declares. You can add it:

1. While in a world, open **Customize HUD**.
2. Go to **Controls** → **MOD & CUSTOM KEYS**.
3. Tap **Add a key…**
4. Tap the key you want on the on-screen PC keyboard: digits `1`–`0`, letters `A`–`Z`,
   `F1`–`F12`, arrows, `Space`, `Enter`, `Tab`, `Esc`, `Delete`/`Backspace`, `Caps`,
   `Shift`, `Ctrl`, `Alt` (and the right-hand variants).
5. The key becomes a HUD button immediately. Drag it where your thumb expects it.

Notes:

- Adding the same key twice does nothing bad — the existing button is selected instead.
- A hand-added key stays until **you** remove it, even if you uninstall every mod.
- To remove one: the same panel, the **Remove** button on that row.
- The button presses the key exactly as a keyboard would (down, then up), so it works
  with any mod or server plugin that listens for that key.

---

## Moving and resizing HUD buttons

**Customize HUD** (the pencil on the in-game menu) opens the editor:

- **Controls** lists everything: move pad, jump, sneak, sprint, offhand, voice, every mod
  key you have, and any key you added.
- Tap a control to select it; drag it on screen, or use the position sliders for
  fine adjustment.
- **Size** and **Opacity** are per control; **Reset this control** restores that one;
  **Reset all** restores everything.
- **Presets** (right/left handed, small/large) are one tap, and your mod keys move with
  them.
- Undo/redo are in the editor's top bar, so an accidental drag is one tap away from gone.

---

## Why the touch buttons only appear inside a world

Touch controls are hidden on the title screen, in menus and while the game is loading.
They appear only after the world has actually been joined, because buttons that press
keys into a client that is not in a world do nothing — and on a phone, a control that
looks pressable and does nothing is worse than no control.

If the HUD has not appeared a few seconds after you can see and move in the world, the
session log will say why: Settings → the crash/exit report for that session, or
`session_perf.txt` in the profile folder.
