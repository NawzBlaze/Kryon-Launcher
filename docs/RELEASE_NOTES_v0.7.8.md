# Kryon Launcher v0.7.8 — Local Server, Friends' Remote Start, Premium HUD Editor & Faster Startup

## Apna hi Minecraft server — phone par, launcher se
- **Settings → Server** se local server host karo: LAN pe dost seedha join karte hain (Direct Connection → tera IP). Owner game khelte-khulte host kar sakta hai — alag device ki zaroorat nahi.
- **World backups khud share**: server ke worlds har dost ke mobile pe automatic sync hote rehte hain (LAN-first, invite token se protected, SHA-256 verified). Dost hamesha teri latest world ke saath khelte hain.
- **Server ab 2 GB phones par bhi smooth**: entry-SoC tuning (RAM-aware JVM args, world-copy on start, graceful stop) — kam se kam compromise.

## Dost server tab bhi start kar sakte hain jab tum offline ho
- Server dialog me **invite token** banao aur dost ke launcher ko **owner** banao.
- Owner ke phone par launcher band ho, phir bhi — dost apne launcher se **Start** dabata hai, tera phone server khud start kar deta hai (MQTT control plane, battery-optimization safe, FGS low-priority notification).
- Live status: Starting → Running (address ke saath) → friend seedha join karta hai. Stop bhi door se ho sakta hai.

## HUD Editor ab asli studio hai
- **Customize HUD** panel redesign: gradient header, sections (Position & Size / Camera & Movement / Overlay), saaf Save button.
- **Naye features**: per-element **Size slider** (har button alag size), **Nudge pad** (arrow buttons se pixel-perfect position), **Center element**, **Joystick Deadzone slider**, **Auto-Jump toggle** (options.txt me har launch likha jata hai), **Snap-to-grid** (drag 8px grid pe line up).
- Puri purani flexibility wahi: drag-to-move, opacity, per-button hide, Minimal preset, Joystick/D-Pad, Lefty.

## Premium UI sweep
- Naya shared **SectionHeader** (gradient accent bar) — Settings, Skins, Discover ab ek jaise section headers.
- Discover ke result cards ab hairline border ke saath depth me dikhte hain.

## Startup ab pehle se tez (AppCDS)
- Java 17/21 launches ab **class data sharing** use karte hain: pehli clean exit pe archive banta hai, uske baad hazaron class files flash se nahi — shared memory se padhi jati hain. "Starting JVM" window chhoti.
- Kharab/stale archive sirf warning deta hai — launch kabhi block nahi hota. JRE upgrade = naya archive automatically.
- Boot log me ab **"first JVM log line"** mark bhi hai (`latest_kryon.log` → `BOOT[+…ms]` lines) — slow startup report karna ab easy.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings/worlds preserved (`versionCode` 26).
