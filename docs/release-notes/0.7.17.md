# Kryon Launcher v0.7.17 — Server Removed, Game Mode Fixed, Chunk-Load Boost, New Quick Menu

Four things you asked for, engineered properly.

## 1. Server hosting: removed 100%

The Server button, the whole host/join sheet, the background server process,
remote-start, world backups over LAN, RCON, Paper/Geyser options — all gone
from the app and from the code (20 files, −4688 lines). Nothing left to tap,
nothing left to run. Your worlds, mods and normal Play flow are untouched.

## 2. Game mode switcher: fixed for real

Root cause found in our own code: the menu's coroutine scope died the instant
the menu closed — and the menu closes before the command runs — so the
injected chat command was cancelled before its first keystroke. That's why
tapping a game mode did nothing.

- The command now runs on a scope that lives with the game session, not the menu.
- Chat-injection timing raised for slow phones (chat needs ~700 ms to open at 12–20 FPS).
- **Cheats are enabled in this profile's worlds before launch** so Minecraft
  actually accepts `/gamemode` (Java Edition keeps achievements with cheats
  on). Toggle: Settings → Game Mode Switcher.

## 3. Chunks load late + low FPS: the real levers shipped

Settings alone cannot buy chunk throughput — the fix is mods. The auto FPS
Boost now also installs, where supported:

- **C2ME** — parallel chunk loading & worldgen (the direct anti-pop-in fix)
- **Noisium** — faster world generation while exploring
- **MoreCulling** — skips blocks/entities you cannot see

Plus two reliability changes:

- **Self-heal**: if Sodium vanished (failed install, wiped folder), the boost
  reinstalls on the next Play even if it claimed "already applied".
- **Visible outcome**: the launch banner now says "FPS Boost active — N mods"
  or exactly which part failed and that it will retry — no more silent misses.

Expected result on your phone: noticeably less chunk pop-in while walking and
higher, steadier FPS. If a specific version can't take a mod it is skipped
safely. Full modpack support (`.mrpack` one-tap packs) is Phase 1 of
`docs/ROADMAP.md`.

## 4. Quick Actions menu: redesigned

The neon-cyan chip grid (the "AI look") is gone: neutral monochrome tiles,
flat surfaces, hairline border, state shown in text, Game mode on its own
page with a back button. Same actions, professional skin.

## Test checklist (field)

- [ ] Potato phone: Game mode → Survival/Creative/… actually switches (worlds
      get cheats on first launch after this update — banner confirms).
- [ ] Walk for 10 minutes: chunks pop in sooner; compare FPS to v0.7.16
      (report numbers —19–30 was the baseline).
- [ ] Banner after Play shows "FPS Boost active — N mods" (or a clear reason).
- [ ] Server button is gone; instance/profile flows unchanged.
- [ ] Quick menu: every action works; layout correct in portrait + landscape.

## Known limits

Lunar/Dawn/Badlion-style PVP clients are desktop-only — PVP Mode with
Kryon's own HUD overlay + packs is Phase 3 of the roadmap, not in this
release. Modpack browser = Phase 2. No FPS claim here beyond what you measure.
