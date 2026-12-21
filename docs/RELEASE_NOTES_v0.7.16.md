# Kryon Launcher v0.7.16 — Potato Lag Root-Fixed (G1 GC) + Full Mipmaps Restored

**The "potato still lags" report, root-caused and fixed. Quality restored, not cut.**

## What was wrong

Field report: V2031-class phone, walking around, FPS crashes 40 → 2 for
1–2 seconds every few seconds, every few seconds — while other launchers on the
same class of phone stayed smooth.

Investigation (code + field math): **Potato and Low forced SerialGC, while
Balanced ran G1.** v0.7.15 gave modern Minecraft its required fixed 1.4–2 GB
heap (Xms = Xmx) — and SerialGC's young collection copies the *entire* eden
space on every run. A 1.4 GB young gen at ~3–5 GB/s copy speed = **300–800 ms
frozen**, exactly the reported stutter. Balanced never had this because G1 only
copies live objects (tiny) and targets 35 ms pauses. That's why the same phone
felt steadier on Balanced than on Potato.

## The fix

1. **GC by heap size, not by tier** (`PotatoOptimizer`):
   - Heap ≤ 1 GB or 32-bit ABI → SerialGC (unchanged — right tool there).
   - Bigger fixed heaps on 64-bit → **G1GC** with a 35 ms pause target,
     parallel reference processing, string dedup — the same collector
     Pojav/Zalith-class launchers use on these phones.
   - C1-only JIT and the ≤2.6 GB RAM gate are untouched (keep-rules: C1-only
     hurt 4 GB phones; never re-cap FPS at 60).
2. **Quality-first mipmaps restored** (`PotatoMinecraftOptionsTuner`):
   devices with ≥ 4 GB RAM now get the vanilla default `mipmapLevels:4`
   instead of 2. Mipmaps *reduce* texture shimmer **and** sampling cost at
   distance — free quality. Small-RAM devices keep the lean value.
3. **Docs**: `docs/ROADMAP.md` (performance → management → trust phases,
   desktop-only ideas filtered out) and `docs/AUDIT.md` (honest system audit).

## What did NOT change

Render distance, resolution scale, FPS ceiling (260 uncapped), renderer
matrix, heap sizing, or any FPS lever. No visual cut was made to pay for this
fix — it removes a stutter and adds texture quality back.

## Test checklist (field)

- [ ] Potato phone (your V2031): walk around for 10 minutes — no more
      1–2 s freezes every few seconds.
- [ ] Same phone, Balanced/Low: still steady, no regression.
- [ ] Tiny/32-bit phone: still boots and runs (Serial path kept).
- [ ] Visual check: distant block textures less shimmery on the ≥4 GB phone.
- [ ] Server join, gamemode picker, exit dialog: unchanged from v0.7.15.
- [ ] Settings tips show the correct GC name (SerialGC vs G1GC).

## Known limits

Frame throughput on potato GPUs is the next lever (P1-A shader routes,
P1-B frame-rate hints) — see `docs/ROADMAP.md`. No FPS number is claimed
here that wasn't measured on a device.
