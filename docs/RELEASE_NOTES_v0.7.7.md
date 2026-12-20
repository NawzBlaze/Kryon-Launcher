# Kryon Launcher v0.7.7 — Honest Launch Feedback, World Import Button, Auto Ely Skins & Kopper Zink (Vulkan)

## Play button ab kabhi chup nahi rehta
Har silent moment ab bataata hai kya ho raha hai:
- Step chal raha hai → "Another step is still running — wait a moment, then try again."
- Account nahi selected → seedha Accounts settings ka hint; profile nahi selected → Play screen ka hint; device abhi detect ho rahi hai → "Still detecting this device…"
- Instance banate hi: agar Java pehli Play par download hoga toh likha aata hai — "— Java N downloads on first Play".

## Screens consistent aur Import ab visible
- Settings/Instances cards ab same 18dp radius, section headers same style, lists animate — purani mismatched UI hati.
- **World Import button** ab Play aur Explore ke saath ek visible button hai — folder icon dhundhne ki zaroorat nahi. Koi bhi version ka world import karo (safely capped depth, no crash).

## Ely.by skin ab khud aa jaati hai
- Active Ely.by account select karte hi launcher preview ke liye **skin auto-fetch** hoti hai (pehli baar aur har naye sign-in par). Offline ya fetch fail → silently skip, banner spam nahi. Manual Skins-screen button waisa hi feedback deta hai.

## Kopper Zink (Vulkan) — naya experimental renderer
- **Settings → Renderer → Kopper Zink (Vulkan)**: desktop GL 4.6 over Vulkan (Mesa zink stack) — Vulkan-capable phones par sabse fast path.
- **Auto kabhi Zink nahi chunta** — manual pick. Sodium/Iris waise bhi MobileGlues par force rehte hain.
- Zink crash kare toh launcher instance ko ek baar me **MobileGlues par khud shift** kar deta hai — koi dead end nahi.
- Zink ke libs engine pack ke saath already aati hain (koi extra download nahi).

## Update in place
Install over your existing version — no uninstall needed, all instances/settings preserved (`versionCode` 25).
