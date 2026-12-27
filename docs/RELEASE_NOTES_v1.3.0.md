# Kryon Launcher v1.3.0 — shaders that self-heal, and packs that admit they cannot run

1.2.0 made a *running* shader pack cheap enough to hold a frame rate. This release
handles the other two ways shaders were still wrecking sessions: the pack was never
going to run, and the pack took the game down without anyone being told why. The
policy and its research are in `docs/SHADER_OPTIMIZATION.md` §6.

## A shader death now says what it was

The crash classifier had no shader branch at all, so a shader-compile death came
back as "the game stopped" — leaving the pack in place to kill the next launch too.
`ShaderSafety` reads the game log for the handful of phrases only Iris and the GL
driver print and names the failure in the banner and in the report:

| Diagnosis | Recognised from |
|---|---|
| Out of GPU memory | `GL_OUT_OF_MEMORY`, "out of memory (GL)" |
| Compile error | "shader compilation failed", `error: 0(`, GLSL compile errors |
| Link error | "failed to link", "program link failed" |
| Pack incompatible | "failed to load shaderpack", "shaderpack is not compatible" |
| Never drew a frame | Kryon's own `kryon:zero-frames` marker |

"Iris", "shader" and "compiled" alone never decide anything — a healthy launch
prints all three. The report quotes the log line the verdict came from.

**Self-heal:** when a death is diagnosed as a shader failure and a pack is enabled,
shaders are turned off for that profile (`enableShaders=false`) while the pack stays
selected. The banner says which pack and why, and the pack comes back with one tap.
No more profiles that crash on every launch until you find the shader screen you
cannot reach without launching the game.

The 20-second zero-FPS fail-safe now writes `kryon:zero-frames` into
`latest_kryon.log` before it aborts, so a pack that hangs its first frame and prints
nothing is still diagnosed on the next launch.

## Packs that cannot run are refused, with a reason

Some packs ask for throughput no entry GPU has at any setting. They are no longer
applied and left to crash:

| Pack class | Examples | Entry GPUs (LEGACY/WEAK) | Mid | Strong |
|---|---|---|---|---|
| Path-traced | SEUS PTGI, Continuum RT, Kappa, Solaris, Bliss RT | **refused** | ~10–20 FPS, lowest profile | runs, expensive |
| Voxel GI | Rethinking Voxels, VoxelGI | **refused** | ~15–25 FPS | runs |
| Shadow-map | Complementary, BSL, Sildur's, MakeUp, Photon | ~20–30 FPS, 1024 px shadows | ~40–60 FPS | runs |

Every number above is an **estimate**, and the UI words it that way ("roughly",
"expect"). The only measured FPS is the one your own device writes to
`session_perf.txt`.

Refusal keeps the file: "Installed <pack>. Shaders stay off for this profile —
not runnable on this device: …", so moving the profile to a stronger phone keeps
the pack.

## The shader profile now follows the GPU, not the RAM

The tuner picked the shader profile from RAM, which meant a 6 GB phone with an
Adreno 610 was handed the mid profile while the GPU paying for the shadow pass
could not afford it. The GPU class and the pack class are now inputs:

- Weak/legacy GPU → cheapest profile, whatever the RAM.
- Path-traced or voxel-GI pack on anything below strong → cheapest profile, which
  is exactly what the refusal/verdict text promises.
- No classification available → the previous RAM-only behaviour.

## What is verified, and what is not

- **Verified:** 183 JVM unit tests (the 173 from 1.2.0 plus 10 for this policy:
  diagnosis precedence, evidence, pack classification, per-GPU verdicts, and the
  GPU-driven profile pick). The launcher compiles in CI.
- **Not verified:** FPS figures on real phones — this sandbox has no Android
  device, no GPU and no Minecraft. Everything in the tables is an estimate from
  the sources in `docs/SHADER_OPTIMIZATION.md` §3, not a measurement.
- **How to check it:** play 10 minutes and read `session_perf.txt` in the instance
  folder — that is your device's real sustained rate, and the next launch paces to it.
