# Kryon Launcher v0.7.12 — Ely.by Login Fix, NG-GL4ES, Boost Toggle, Benchmark

## Ely.by login ab sach me chalega
- Login request me ab `accept_agreement=true` bheja jata hai (Ely.by ko yahi chahiye tha) — pehle ye field JSON default ki wajah se wire par kabhi jaati hi nahi thi.
- Server ka asli error ab dikhata hai (jaise "This account has no nickname") — chupke se generic "Auth failed" nahi.
- Agar account par koi game nickname hi nahi hai to clear hint: ely.by par nickname banao, phir try karo. Har launch par nahi — profile sirf pehli baar choose hoti hai.
- In-game session pehle se theek tha (injector URL + token) — ab login side bhi.

## Mali phones ke liye naya renderer: NG-GL4ES (P0-A)
- **Potato/Low tier + Mali GPU → NG-GL4ES** (GL 3.1, GPU ke native GLES 3.1 par) — Mali par GL4ES ki purani quirks aur MobileGlues ki overhead dono se bachav.
- AUTO matrix ab: Mali potato/low → NG-GL4ES; Android Go / purane Android / 32-bit / PowerVR → GL4ES (as before); baaki sab → MobileGlues. Balanced/High Mali par bhi wahi MobileGlues (bina test ke koi switch nahi).
- Shaderpack active ho to NG-GL4ES apne aap MobileGlues par upgrade (Iris ko GL 3.3+ chahiye).
- Google Tensor (Mali-G710/G720) GPUs ab bhi sahi detect hote hain.
- Pack me lib maujood hai (Zalith runtime APK ke andar, per-ABI SHA-256 pin se covered); purane packs par missing-pack fallback apne aap MobileGlues dikha dega.

## FPS boost mods ab default, Settings se OFF bhi kar sakte ho (P0-C)
- Pehli Fabric launch par Sodium, Lithium, FerriteCore, ModernFix, Krypton wale boost mods apne aap install hote hain — ab **Settings → Memory, Display & Controls → "Auto FPS Boost Mods"** se per-profile OFF bhi kar sakte ho (default ON).

## Native memory reserve — LMK kills se bachav (P0-C)
- Har renderer ke driver memory (heap ke BAHAR) ke liye ab budget me reserve kat-ta hai: **Zink +256 MB, MobileGlues +128 MB, GL4ES/NG-GL4ES +64 MB** — game beech me Android se mara nahi jayega.
- Device heap ceiling ab 3584 MB (pehle 4096). 2 GB phones ka field-tested 512 MB default waisa hi rakha gaya.

## Built-in 60-second benchmark (P0-C)
- Game ke first frame ke baad ek baar apne aap 60-second benchmark chalta hai (real frame counter se, wahi jo FPS chip dikhata hai): avg FPS, min, 1%-low, device + settings hash → `<instance>/benchmark/latest.json`.
- Dobara run ke liye file delete karo. Numbers isi file se aage ke har phase validate honge — koi fake FPS claim nahi.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings/worlds preserved (`versionCode` 30).
