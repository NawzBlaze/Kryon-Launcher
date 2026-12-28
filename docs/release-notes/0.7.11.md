# Kryon Launcher v0.7.11 — Game Start Fix, Server Boot Fix, Sharper Graphics

## Game start fix (critical — "game stopped unexpectedly")
- Ek galat combo tha: AppCDS dump (`-XX:ArchiveClassesAtExit`) + Java agent (Ely.by authlib-injector / MioLibPatcher) — JVM launch ke turant baad abort ho jata tha, isliye game kabhi first frame tak nahi pahunchta tha.
- Fix: Java 20+ par dump ab `-XX:+AllowArchivingWithJavaAgent` ke saath chalta hai; Java 17-19 par dump skip (launch kabhi block nahi hoga). Agent ke bina waisa hi pehle jaisa.

## Server boot fix (critical — "No implementation found for LoggerBridge.start")
- Server process me natives load hone se PEHLE log-bridge call ho raha tha — har server start isi error pe fail hoti thi. Ab pehle natives load, phir logging (game ke same order me). Server ab boot ho sakta hai.

## Ab sab samajh aane wala copy
- Server dialog: **"How it works: tap Start server — friends on the same WiFi then join in Minecraft: Multiplayer → Direct Connection."**
- Remote start: **"ON — friends can start it from their phone"** / **"OFF — only you can start it from this screen"**; list header **"Phones that can start the server:"**, blocked row **"Blocked — can't start or stop"**.
- Join-a-friend section: **"Join a friend's server (or restore their backup)…"**, field **"Friend's invite link"** (format placeholder me), buttons **"Start their server"** / **"Check status"**.
- Server errors ab aam bhasha me: raw exception ki jagah clear next-step message (poora technical detail log me rehta hai).

## Graphics ab pehle se sharp (quality-first)
- Potato render scale **50% → 75%** + **FSR1 sharp upscaling** (MobileGlues) — purana50% raw downscale hi blur tha.
- FSR1 ab har below-native launch par on (sirf shaders par nahi) — slider/tier scale par bhi sharp output.
- Forced coarse mips (`LIBGL_MIPMAP=3`) completely hata diye — textures ab native quality par.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings/worlds preserved (`versionCode` 29).
