# Kryon Launcher v0.7.10 — Server Actually Runs + Per-Friend Control + Peak Shader Performance

## Server ab sach me chalta hai (error=13 fix — critical)
- Purana tarika (`ProcessBuilder` se `jre/bin/java` chalana) Android 10+ par **blocked** tha — app-private binaries execute nahi ho sakti, isliye server `error=13` (EACCES) se fail hota hi tha.
- Server JVM ab **in-process JLI** se chalta hai ek dedicated **`:server` process** me — game apne `:game` process me chalti rehti hai, dono saath me. Graceful stop + world save ab **loopback RCON** se hota hai (koi stdin nahi chahiye).
- Server log launcher me live dikhta hai; crash/kill bhi detect hoke saaf message ke saath settle hota hai.

## Server ka naam ab tumhara (rename)
- Server dialog me naya field: **"Server name (friends see this)"** — jaise `KryonSmp.xyz`. Yahi naam friends ko **Multiplayer list me (MOTD)** dikhega.
- Kabhi bhi badlo; next server start pe apply ho jata hai. Default: `Kryon • <profile>`.

## Per-friend start control (kisi ko start nahi dena)
- **Remote start** ke neeche ab **"Who can start"** list: jis bhi device ne gate ko contact kiya, wahan list me aata hai — har device ka **allow/deny switch**.
- Blocked device server **start/stop nahi** kar payega (status check kar sakta hai). Toggle on = wapas allow.
- Token abhi bhi har invited friend ke paas rehta hai — yeh unhe alag-alag block karne ka tareeqa hai, ek saath sabka access nahi todna.

## Peak performance — shaders ke saath bhi
- **Shaders ab har tier par chalte hain**: potato stack (GL4ES) par shaderpacks pehle fail hote the (non-BSL wala bug) — ab active shaderpack dekhte hi launch **MobileGlues** par auto-upgrade ho jata hai.
- **Mid-range (4.2–6 GB) shader profile**: shadow pass — mobile par sabse mehnga shader cost — ek level down (3-chunk shadow distance, 384px shadow maps, 24-block) bina low-end quality cut ke.
- **Render scale mid step**: in phones par shaders ke time rendering **50%** (pehle 40% low / 55% upar) + FSR1 upscale — FPS smooth, quality FSR se maintain.
- Sodium/ModernFix/Iris tuning + chunk-rebuild stutter block waisa hi strong as before.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings/worlds/RCON history preserved (`versionCode` 28).
