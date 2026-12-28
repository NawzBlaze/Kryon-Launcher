# Kryon Launcher v0.7.19 — Performance Batch: C2 JIT for 2-3 GB phones, Dynamic Resolution, Ely.by login fix

One big themed release (per the new cadence: no more single-fix releases).
Four foundation levers + the biggest remaining FPS lever + the Ely.by
login fix, in one batch.

## 1. Steady FPS: C2 JIT now reaches 2-3 GB phones

The old gate kept **C1-only JIT on exactly the phones this launcher is
built for** — and C1-only costs 20-40% steady-state frame rate. Now:

- **Full-tiered JIT down to 1.7 GB RAM** (was 2.6 GB): hot render/chunk
  loops reach C2 with a shortened warmup (Tier3 at 2000, Tier4 at 10000,
  64 MB code cache so it never sweeps mid-session).
- **G1 garbage collector on every 64-bit device** — even 512 MB heaps.
  Serial GC's whole-eden young copy was the documented "40 → 2 FPS for
  1-2 s while walking" hitch; small heaps now run a tiny G1 profile
  (4 MB regions, 20 ms pause target) instead.
- **Android Go no longer forced onto GL4ES** — GL4ES reports GL 2.1,
  which makes Sodium refuse to start and disables FSR1. Go hardware is
  64-bit/API 29+/GLES3-capable and gets the modern path (old pre-Android
  10 stacks still keep GL4ES).
- **Unisoc T606/T612/T616/T618 recognized** — 4 GB T616-class phones
  were invisible to the entry-SoC matcher and stranded on Balanced at
  ~26 FPS.

## 2. Dynamic Resolution (new setting, ON for Minimal/Low)

The single biggest remaining lever from the performance brief:

- In heavy scenes the render scale steps **down 5% at a time** to hold
  the frame budget; when the scene calms it steps back up — **never above
  your slider value** (the Resolution Scale slider is a hard ceiling).
- Floor is 50%. It remembers the last stable scale per profile and
  resumes there next launch.
- Uses the game's real frame counter (the same one the FPS chip shows) —
  no fake numbers.
- **Turns itself off while a shader pack is active** (shaders own the
  frame budget) and only runs on Minimal/Low profiles.
- Settings → "Dynamic Resolution" switch, next to the scale slider.

## 3. Ely.by sign-in fixed + account recovery links

- **2FA accounts can now sign in**: Ely.by's protocol carries the
  authenticator code inside the password (`password:token`); we added an
  optional **2FA Code** field that does exactly that, plus a clear hint
  when the server reports two-factor protection.
- **Forgot password?** and **Create account** buttons now sit right under
  the sign-in form → open the official pages
  (`account.ely.by/forgot-password`, `account.ely.by/register`).

## What's deliberately NOT in this release

The brief's P2 (GPU probe), P3 (renderer auto-pick), P4 (renderer
fail-safe) and P5 (Zink trial) change **renderer selection** — the
highest-risk class of change for "the game must 100% run". The brief's
own method requires an on-device A/B between levers; shipping them blind
next to DRS would make field attribution impossible. They ship in the
next batch, validated against THIS release's data (gc.log, benchmark
JSON, your FPS report).

## Test checklist

- [ ] Version shows **0.7.19**
- [ ] First minute FPS vs v0.7.18 (should start higher — C2 + G1 tiny)
- [ ] Walking for 10 min: no more "40 → 2 FPS for 1-2 s" freezes
- [ ] Heavy scene: log line `Dynamic resolution: 75% -> 70% ...` appears,
      FPS recovers; calm scene: steps back up
- [ ] `dynamic_scale.txt` appears in the instance folder after a session
- [ ] Ely.by sign-in (with and without 2FA) + Forgot password opens
- [ ] Sodium active? Confirm it still starts (renderer now MobileGlues/NG)
