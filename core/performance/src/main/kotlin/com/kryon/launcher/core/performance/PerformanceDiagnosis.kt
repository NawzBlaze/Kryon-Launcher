package com.kryon.launcher.core.performance

/**
 * Why a device is not reaching its panel rate — as a list of facts, not guesses.
 *
 * Two things are true on entry-level hardware at once: the GPU genuinely cannot push a high
 * frame rate through a GL translation layer, and many "very low FPS" reports are not physics
 * at all — a stale `maxFps:30` in `options.txt`, Sodium never installed, GL4ES chosen while
 * the driver supports MobileGlues, a heap that invites the low-memory killer, a render
 * distance set for a flagship.
 *
 * [diagnose] separates the two. It reads only what the launcher observed (panel rate, session
 * FPS, the `maxFps` actually written, heap, renderer, GLES level, mod presence) and returns
 * findings in priority order, each with the action that changes it. Nothing is inferred from
 * a device name. Pure JVM, so the rules are unit-tested; the Settings card renders the list.
 */
object PerformanceDiagnosis {

    /** How much a finding matters. [BLOCKER] is "this is why you are slow, fix it first". */
    enum class Severity { BLOCKER, WARNING, INFO }

    /** Everything the diagnosis is allowed to look at. All fields are observations. */
    data class Facts(
        val panelHz: Int = 0,
        val tier: String = "",
        val renderer: String = "",
        /** GLES level from the probe as major*10+minor (32 = 3.2); 0 = not probed yet. */
        val gpuGlEsVersion: Int = 0,
        val gpuRenderer: String = "",
        val socHint: String = "",
        val totalRamMb: Int = 0,
        val heapMb: Int = 0,
        val renderDistance: Int = 0,
        val renderScalePercent: Int = 0,
        /** `peak` | `sync` | `uncapped`. */
        val framePacing: String = "",
        val modCount: Int = 0,
        val hasSodium: Boolean = false,
        val hasLithium: Boolean = false,
        /** The `maxFps` value currently in the profile's options.txt; 0 = not read yet. */
        val maxFpsWritten: Int = 0,
        /** Last measured session (`session_perf.txt`); sampleCount 0 = never measured. */
        val sustainedFps: Int = 0,
        val averageFps: Int = 0,
        val worstFps: Int = 0,
        val sampleCount: Int = 0
    )

    data class Finding(
        val severity: Severity,
        /** One line, the headline. */
        val title: String,
        /** What it means, in the player's terms. */
        val detail: String,
        /** The single next action, or empty when there is nothing to do. */
        val action: String = ""
    )

    /** Mods whose absence costs the most frames in a translated Java renderer. */
    const val SODIUM_HINT = "Sodium (or Embeddium) replaces the renderer's chunk pipeline"

    fun diagnose(facts: Facts): List<Finding> {
        val out = mutableListOf<Finding>()
        val uncapped = facts.framePacing.equals("uncapped", ignoreCase = true)
        val panel = facts.panelHz.takeIf { it in 24..240 } ?: 0

        // 1. A hard cap below the panel is a configuration bug, not a slow phone.
        if (!uncapped && panel > 0 && facts.maxFpsWritten in 1 until panel) {
            out += Finding(
                severity = Severity.BLOCKER,
                title = "Your options.txt caps the game at ${facts.maxFpsWritten} FPS",
                detail = "The screen can show $panel, but the profile's maxFps is written lower. " +
                    "Minecraft obeys that number exactly, so this alone explains the ceiling you see.",
                action = "Open Settings → Frame rate and pick Peak FPS (or Uncapped) once; " +
                    "the launcher rewrites maxFps on the next launch."
            )
        }

        // 2. The measurement itself: how far from the panel, and what that means.
        if (facts.sampleCount >= 10 && panel > 0) {
            val pct = facts.sustainedFps * 100 / panel
            when {
                pct >= FrameStability.NEAR_PANEL_PERCENT -> out += Finding(
                    severity = Severity.INFO,
                    title = "Holding the panel: ${facts.sustainedFps} of $panel FPS",
                    detail = "Sustained FPS is at ${pct}% of the refresh rate, with a worst second of " +
                        "${facts.worstFps}. This device is doing what its screen can show.",
                    action = if (uncapped) "" else "Try Uncapped if you want to see how much headroom is left."
                )
                else -> out += Finding(
                    severity = Severity.WARNING,
                    title = "Sustained ${facts.sustainedFps} of $panel FPS (${pct}%)",
                    detail = "Average ${facts.averageFps}, worst second ${facts.worstFps}. Frames take " +
                        "longer than one refresh interval — GPU fill, chunk building, or both; on " +
                        "entry hardware it is usually the CPU-bound chunk meshing, which render " +
                        "scale alone cannot fix.",
                    action = "Fix the blockers below in order, then measure again."
                )
            }
        } else if (facts.sampleCount == 0) {
            out += Finding(
                severity = Severity.INFO,
                title = "No measured session yet",
                detail = "The launcher only knows what the phone sustained after a world has run " +
                    "for a minute; until then any FPS number is a guess.",
                action = "Play a world for a minute, then reopen Settings."
            )
        }

        // 3. The single biggest lever in a translated renderer.
        if (facts.modCount > 0 && !facts.hasSodium && facts.tier != "HIGH") {
            out += Finding(
                severity = Severity.WARNING,
                title = "Sodium is not installed in this profile",
                detail = "$SODIUM_HINT. Vanilla chunk rendering through GL translation is the " +
                    "usual reason an entry-level phone sits far below its refresh rate.",
                action = "Profile → FPS Boost installs Sodium/Lithium for Fabric profiles; " +
                    "check that it finished (a failed download leaves the profile vanilla)."
            )
        } else if (!facts.hasLithium && facts.modCount > 0) {
            out += Finding(
                severity = Severity.INFO,
                title = "Lithium is missing",
                detail = "Sodium fixes rendering; Lithium fixes server-side tick cost, which matters " +
                    "once you are in a village, a farm or any redstone.",
                action = "Profile → FPS Boost adds it for Fabric profiles."
            )
        }

        // 4. Renderer choice: MobileGlues is much faster where the driver can host it.
        val esAtLeast32 = facts.gpuGlEsVersion >= 32
        if (facts.renderer.equals("GL4ES", true) || facts.renderer.equals("NG_GL4ES", true)) {
            out += Finding(
                severity = if (esAtLeast32) Severity.WARNING else Severity.INFO,
                title = "Renderer: ${facts.renderer}",
                detail = if (esAtLeast32) {
                    "Your driver reports OpenGL ES ${formatEs(facts.gpuGlEsVersion)}, which MobileGlues " +
                        "can use. For Sodium-based profiles it is usually much faster than GL4ES, because " +
                        "GL4ES translates every GL call."
                } else {
                    "GL4ES is the safe choice on a driver below OpenGL ES 3.2"
                },
                action = if (esAtLeast32) {
                    "Settings → Renderer → MobileGlues, then measure a session (the launcher's " +
                        "renderer A/B does this automatically when a launch averages under 45 FPS)."
                } else ""
            )
        }

        // 5. Heap: too small thrashes the GC, too large invites the low-memory killer.
        if (facts.totalRamMb in 1..4096 && facts.heapMb > 2048) {
            out += Finding(
                severity = Severity.WARNING,
                title = "Heap ${facts.heapMb} MB is large for ${facts.totalRamMb} MB of RAM",
                detail = "Android starts killing other apps — including this one mid-world — when the " +
                    "JVM reserves more than the device can spare.",
                action = "Settings → Memory: 1024–1536 MB is the useful range on this class of device."
            )
        }
        if (facts.heapMb in 1..767 && facts.modCount >= 10) {
            out += Finding(
                severity = Severity.WARNING,
                title = "Heap ${facts.heapMb} MB with ${facts.modCount} mods",
                detail = "Below ~768 MB the collector runs constantly with a modded world, which reads " +
                    "as stutter rather than a steady low frame rate.",
                action = "Settings → Memory: raise it to 1024 MB if the device has the RAM."
            )
        }

        // 6. Render distance and scale are the two dials that buy frames.
        val lowTier = facts.tier == "POTATO" || facts.tier == "LOW"
        if (lowTier && facts.renderDistance > 4) {
            out += Finding(
                severity = Severity.WARNING,
                // ${facts.tier} with braces: `$facts.tier` interpolates the whole
                // Facts object ("...on a Facts(...hasSodium=false...).tier device")
                // — garbage in the player's diagnosis card, caught by CI when the
                // RD>4 threshold started firing this title in the vanilla test.
                title = "Render distance ${facts.renderDistance} chunks on a ${facts.tier} device",
                detail = "Each extra chunk multiplies the geometry the translated driver has to push " +
                    "and the meshes the entry CPU has to build. This is the cheapest frame-rate " +
                    "trade available.",
                action = "Settings → Render distance: 3 chunks on Potato/Low (4 is the Balanced default)."
            )
        }
        if (lowTier && facts.renderScalePercent > 80) {
            out += Finding(
                severity = Severity.INFO,
                title = "Render scale ${facts.renderScalePercent}%",
                detail = "Fill rate is what an entry-level GPU runs out of first; the scale is a direct " +
                    "multiplier on it. Kryon's Auto GUI plan already launches weak tiers below the " +
                    "slider when the panel allows it — a stored value this high means the profile " +
                    "was raised by hand or by an old default.",
                action = "Settings → Game Resolution Scale: 60% or lower on this tier."
            )
        }

        // 7. The cheapest frame-rate trade there is, offered when nothing else is left.
        // Only when the miss is real: a device sustaining 58 of 60 is not a candidate for
        // turning the world into 2 chunks.
        if (facts.sampleCount >= 10 && panel > 0 &&
            facts.sustainedFps * 100 < panel * FrameStability.NEAR_PANEL_PERCENT &&
            !SpeedPreset.isAlreadyMaxSpeed(facts.renderScalePercent, facts.renderDistance, facts.totalRamMb)
        ) {
            val target = SpeedPreset.maxSpeed(facts.totalRamMb)
            val gap = facts.sustainedFps * 100 / panel
            out += Finding(
                severity = if (gap < 60) Severity.WARNING else Severity.INFO,
                title = "Max speed mode: ${target.scalePercent}% scale, ${target.renderDistance} chunks",
                detail = "This profile renders at ${facts.renderScalePercent}% of the screen and " +
                    "${facts.renderDistance} chunks, and measured ${facts.sustainedFps} of $panel FPS. " +
                    "Pixels and chunks are what a low-power GPU runs out of first: the preset cuts " +
                    "both, which buys frames and costs view distance.",
                action = "Apply it below. Nothing else about the profile changes."
            )
        }

        // 8. The display has a hard ceiling of its own, and no code change moves it.
        if (panel >= 24 && panel < 80) {
            out += Finding(
                severity = Severity.INFO,
                title = "This screen shows at most $panel FPS",
                detail = "The panel's own refresh rate is $panel Hz, so $panel is the most distinct " +
                    "frames it can present. Rendering above that is measurable (Peak or Uncapped) " +
                    "but not visible: 80–120 FPS needs a 80–120 Hz panel as well as a GPU that can fill it.",
                action = ""
            )
        }

        // 9. Uncapped really is uncapped — say what it costs.
        if (uncapped) {
            out += Finding(
                severity = Severity.INFO,
                title = "Frame cap: Uncapped",
                detail = "Nothing is limiting the frame rate, so the FPS counter can read above the " +
                    "refresh rate. The screen still shows at most $panel frames; the rest is heat, " +
                    "battery and information.",
                action = "Switch to Peak FPS for normal play once you have your number."
            )
        }

        // 10. Fallback so the card is never empty on a device we know nothing about.
        if (panel == 0) {
            out += Finding(
                severity = Severity.INFO,
                title = "Panel rate not probed yet",
                detail = "The launcher reads the display's fastest mode at launch; until it has, " +
                    "Peak keeps the engine ceiling rather than inventing a panel-rate cap.",
                action = "Launch any profile once."
            )
        }
        return out.sortedBy { it.severity.ordinal }
    }

    private fun formatEs(level: Int): String =
        if (level >= 10) "${level / 10}.${level % 10}" else "$level"
}
