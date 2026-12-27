# Kryon Launcher v1.3.3 — the keys your mods ask for, and nothing more

Field report, verbatim in spirit: *"Cobblemon needs its own keys — M and R — and Simple
Voice Chat needs V, but the phone has no keyboard, so the mod is installed and still
unusable. And don't fill my screen with a keyboard for mods I don't have."*

That second half is the important one. A touch launcher can synthesise any key, but a
launcher that shows forty keys "just in case" is worse than one that shows none. This
patch adds exactly the keys an installed mod declares, and takes them away again with
the mod.

## 1. Mod keys appear in the HUD, one button per key the mod actually uses

| Installed mod | Keys added to the HUD |
|---|---|
| Cobblemon | `R` send out / recall / start a battle · `M` party summary · `O` party overlay · `▲`/`▼` party slot · `Alt` freelook while riding |
| Simple Voice Chat | `V` — *and this one is skipped*, because the HUD's voice button already sends V |
| Mod Menu | `M` open the mod list |
| JourneyMap | `J` world map |
| Zoomify / Ok Zoomer | `C` hold to zoom |

These are the mods' own documented default keybinds, not guesses: Cobblemon 1.8.4
declares six keybinds (R, M, O, ↑, ↓, Left Alt) and the table above is that list.

Rules that keep the HUD quiet:

- **Nothing is added for a mod you don't have.** With no mods, the key list is empty and
  the HUD is exactly what it was in v1.3.2.
- **A key the HUD already has is not duplicated.** V is the voice button, F is offhand,
  Ctrl is sprint, Space is jump, Shift is sneak, WASD is the pad, E is inventory.
- **Two mods wanting the same key produce one button** (Cobblemon and Mod Menu both bind
  M → one M).
- **Buttons live in the extra-buttons corner**, climbing upwards from just above the
  voice button and wrapping into a second column after five keys, so a Cobblemon stack
  never reaches the crosshair.

Every key button is a normal HUD slot: Customize HUD → Controls lists it, and you can
drag it, resize it, change its opacity, hide it or reset it like any other control.

## 2. Keys arrive with the mod, and leave with it

The set is reconciled at the start of every session from the profile's actual `mods`
folder:

- install Cobblemon → launch → `R M O ▲ ▼ Alt` are on the HUD;
- delete the jar → launch → those buttons are gone, and their saved positions with them
  (so a later reinstall starts at the default spot instead of somewhere you forgot);
- keys **you** added by hand are never touched by that reconciliation.

## 3. Add any key yourself — the full PC keyboard, not a shortlist

Customize HUD → Controls → **MOD & CUSTOM KEYS → Add a key…** opens a keyboard with
digits, A–Z, F1–F12, arrows, Space/Enter/Tab/Esc/Delete/Backspace and the modifiers.
Pick one and it becomes a HUD button that presses that key — so `M`, `1`, `F5` or
anything else a tutorial told you to press is one tap away.

The same panel lists every key currently on the HUD, says whether a mod brought it or
you did, and removes it.

## 4. What this does **not** fix: the chunk and FPS report

The same report says the world takes about three minutes before any chunk appears and
then runs at a few frames per second with an unresponsive inventory. **No frame rate in
this release is measured on a device, and nothing here claims to fix that.** It is
being worked as its own problem: the heap floor from v1.3.2 was only one of the
plausible causes, and the next step needs the device's own numbers:

1. after a session, the crash/exit dialog's **Share** button — that report carries the
   renderer, the driver strings, the instance, the exit stage and the tail of
   Minecraft's own crash report;
2. `session_perf.txt` in that profile's folder (Settings → open the profile folder) —
   that file is the only source of real frame rates, and it is what the FPS claims in
   these notes would have to be based on.

Without those, any fix would be a guess, so none is claimed here.

## Tests

`ModKeysTest` (7 cases) covers the promises above: a vanilla profile gets no keys; the
Cobblemon set is exactly its six keybinds; V is not duplicated; two mods wanting M get
one M; deleting a mod removes its keys **and** their saved positions while a hand-added
key survives; re-syncing is idempotent; and every key in the picker can be added and
reads back with a human name.
