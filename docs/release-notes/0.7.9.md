# Kryon Launcher v0.7.9 — Launch Fix (0.7.8), World Import/Export in Settings

## 0.7.8 ka launch crash fix (critical)
- v0.7.8 me AppCDS ke galat flag syntax (`-XX:+ArchiveClassesAtExit`) ki wajah se **game start hi nahi ho raha tha** ("Unexpected +/- setting in VM option"). Flag ab official form (`-XX:ArchiveClassesAtExit=<path>`) me hai — JVM kabhi isi wajah se fail nahi hoga.
- AppCDS ka startup speed benefit waisa hi hai: pehli clean exit pe archive banta hai, uske baad classes shared memory se.

## Worlds ab Settings me — Import + Export
- **Settings → Worlds**: ab **Import world** aur **Export world** dono ek hi jagah hain, clear labels ke saath:
  - **Import world** — PC/backup world folder (level.dat wala) apni profile me copy karo.
  - **Export world** *(naya)* — latest world ko `.zip` me save karo, kahin bhi share ya backup karo.

## Home card ab saaf hai
- Hero card me ab sirf **Play world** + **Server** — teen clipped buttons hata diye.
- **Explore** bottom navigation me hai (waisa hi accessible).
- Profile ke Rename/Delete icons card header me hain.

## Update in place
Install over your existing version — no uninstall needed, all instances/settings/worlds preserved (`versionCode` 27).
