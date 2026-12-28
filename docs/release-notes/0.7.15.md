# Kryon Launcher v0.7.15

**The lag fix, the dead Gamemode button, and the server that wouldn't join — all three, done.**

## 🥔 Performance — the freeze/FPS patch (Potato + Balanced)

Your report: 40 → 2 FPS drops for 1-2 s while walking, screen freezes, Balanced at 20-30 FPS with late chunks. Three real causes, three fixes:

1. **Heap thrash (the 1-2 s freezes)** — Potato/Low ran a 256 MB starting heap against a 1.4-2 GB max, with aggressive shrink settings. Every time the heap grew while you walked into new chunks, the game did a full stop-the-world GC — that's the freeze. The heap is now **fixed (start = max)** so it never churns. Also applies when the launcher clamps memory at launch.
2. **Render distance silently reset to 6** — the Potato/Balanced tuner sets 4 chunks (measured for your V2031-class phone), but every launch rewrote it back to 6 from profile settings. The preset now ships the right value with it: **4 chunks on Potato/Low/Balanced** (you can still raise it in Settings).
3. **Vanilla profiles never got mods** — FPS Boost only installed Sodium/Lithium on Fabric profiles. The first Play on a boost-enabled **vanilla** profile now sets up Fabric (same worlds, same saves) and installs the boost mods; if that fails it quietly starts vanilla anyway.

## 🎮 Gamemode button — now actually works

The old button sent F3+F4 key events the game could never see (it checks real key state) — that's why nothing happened. It's now a **4-way picker: Survival / Creative / Adventure / Spectator**, and each one runs `/gamemode …` through the game's own chat, same as typing it. If the world has cheats off, the game tells you in chat instead of doing nothing.

## 🎛 Quick menu + Exit — UI refresh

Keyboard, Camera, Offhand, Hide Pad, FPS and Logs tiles get icon chips, bigger tap targets, and a **cyan ON-state** so you can see what's enabled. New "QUICK ACTIONS" header. Exit dialog now says exactly what happens with **Exit Game / Keep Playing**.

## 🌐 Server — joining finally works (the192.168.0.106 bug)

**Why it never joined:** the app showed "Server running + address" the *instant* it started the server process — before Minecraft had even booted or opened the port. You were dialling a socket that didn't exist yet.

**Now:** the address appears only after the server prints **"Done ("** *and* the join port answers a real connection test. You'll see *"Server ready — friends join at …"* in the log, plus a self-check that warns if your address isn't reachable (hotspot/VPN). Starting can be **cancelled**, and slow first boots get up to 5 minutes with an honest error if something's wrong.

## 📂 Pick WHICH world the server hosts

**Start server** now asks two questions:

1. **Which profile?** — every profile you've made (e.g. Profile 1 with "Blaze").
2. **Which world?** — every saved world in it, or "fresh new world".

The choice sticks for next time, and your **live server world keeps its progress** between restarts — switching worlds is what re-copies.

## 🧪 Paper (plugins) — never blocks the start

If Paper has no build for your exact Minecraft version (the "no stable build for 1.21.1" error), the server **starts Vanilla instead** and says so in the log — crossplay/ViaVersion switches stay off for that run. The server always boots.

## 📦 Downloads

Grab **`KryonLauncher-v0.7.15.apk`** below (verify: `.apk.sha256`).

## ⬆ In-place update

Settings → About → "Update to 0.7.15" — settings, instances and worlds are kept.

## Test checklist

1. Play on Potato → walk around → **no more 1-2 s freezes**, higher stable FPS.
2. Menu (⋯) → **Gamemode** → tap Creative → you're in creative.
3. Server → Start → pick profile → pick world → wait for *"Server ready"* → join from the other device at the shown address.
4. Ely.by login field check (still pending from v0.7.12).
