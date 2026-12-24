package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.RendererBackend

/**
 * Curated per-SoC tuning data for the launchers' most common low/mid-end
 * silicon, gathered from field reports and renderer benchmarks (Zalith 2.9
 * release notes, MobileGlues/MobileGL field reports, Mesa RADV plugin
 * benchmarks, community device reports).
 *
 * The database is a *prior*, not a verdict: it only matches on specific
 * SoC/GPU tokens (never on generic hints) and it only overrides the last
 * resort of [PotatoOptimizer]'s renderer chain. The hard safety rules
 * (32-bit, pre-API-29, measured GLES < 3.1, PowerVR) always win, and the
 * renderer A/B flip ([RendererAutoPick]) still measures on device.
 *
 * `startingScaleCap` is a second ceiling into the adaptive profile, the
 * same way the GPU class caps it: it never raises a scale, only holds
 * weak SoCs at a proven-starting point so DRS has room to borrow.
 */
data class SocTuning(
    val socLabel: String,
    val gpuLabel: String,
    val recommendedRenderer: RendererBackend,
    /** Highest sensible starting render scale (35..100). */
    val startingScaleCap: Int,
    val note: String,
    /**
     * Lowest DRS floor for this silicon, or null to keep the legacy rule
     * (min(50, ceiling-10)). Weak GPUs get a deeper floor: on a Mali-G52
     * the surface at 50% still blows the frame budget in dense terrain,
     * and DRS needs room below the classic floor to recover any FPS at
     * all. The floor only ever binds under proven load — the pinned
     * ceiling is untouched.
     */
    val drsFloorPercent: Int? = null
)

object SocTuningDatabase {

    private data class Rule(
        val tokens: List<String>,
        val tuning: SocTuning
    )

    // Most specific first. GPU tokens are checked before SoC marketing
    // names because `GL_RENDERER` strings carry the GPU truth even when
    // the SoC model string is a board codename.
    private val RULES = listOf(
        // ---- Qualcomm Adreno ----
        Rule(
            listOf("adreno 830", "adreno(tm) 830", "sd 8 elite", "snapdragon 8 elite"),
            SocTuning(
                "Snapdragon 8 Elite", "Adreno 830", RendererBackend.MOBILE_GLUES, 90,
                "Bundled Zink/Freedreno crash on Adreno 830 until Mesa 26.2+; MobileGlues is the safe path."
            )
        ),
        Rule(
            listOf("adreno 810", "adreno 825", "snapdragon 8 gen 1", "snapdragon 8 gen 2"),
            SocTuning(
                "Snapdragon 8 Gen 1/2", "Adreno 810/825", RendererBackend.MOBILE_GLUES, 90,
                "Flagship Adreno — MobileGlues with full resolution headroom."
            )
        ),
        Rule(
            listOf("adreno 660", "adreno 730", "snapdragon 8 gen 1"),
            SocTuning(
                "Snapdragon 8 Gen 1", "Adreno 660", RendererBackend.MOBILE_GLUES, 85,
                "MobileGlues with full resolution headroom."
            )
        ),
        Rule(
            listOf("adreno 740", "snapdragon 7s gen 2", "snapdragon 7 gen 1"),
            SocTuning(
                "Snapdragon 7s Gen 2", "Adreno 740", RendererBackend.MOBILE_GLUES, 80,
                "MobileGlues is the default; if rainbow-textured mobs appear, GL4ES fixes it on this chip."
            )
        ),
        Rule(
            listOf("adreno 710", "adreno 720", "snapdragon 720g", "snapdragon 730", "snapdragon 778"),
            SocTuning(
                "Snapdragon 720G/730/778", "Adreno 710/720", RendererBackend.MOBILE_GLUES, 75,
                "MobileGlues; mid-range Adreno with solid GLES 3.2 support."
            )
        ),
        Rule(
            listOf("adreno 642l", "snapdragon 680", "snapdragon 690", "snapdragon 695"),
            SocTuning(
                "Snapdragon 680/690/695", "Adreno 642L", RendererBackend.MOBILE_GLUES, 70,
                "MobileGlues; the classic budget Adreno that runs well at 65-70% scale."
            )
        ),
        Rule(
            listOf("adreno 619", "adreno 620", "snapdragon 675", "snapdragon 712"),
            SocTuning(
                "Snapdragon 675/712", "Adreno 619/620", RendererBackend.MOBILE_GLUES, 65,
                "MobileGlues; keep the starting scale moderate for thermal headroom."
            )
        ),
        Rule(
            listOf("adreno 610", "adreno 612", "snapdragon 450", "snapdragon 632", "snapdragon 660", "snapdragon 665"),
            SocTuning(
                "Snapdragon 450/632/660/665", "Adreno 610/612", RendererBackend.GL4ES, 55,
                "GL4ES is the proven renderer on Adreno 610/612; MobileGlues often stutters here."
            )
        ),
        Rule(
            listOf("adreno 615", "adreno 618", "snapdragon 430", "snapdragon 435", "snapdragon 612", "snapdragon 625"),
            SocTuning(
                "Snapdragon 430/435/612/625", "Adreno 615/618", RendererBackend.GL4ES, 55,
                "GL4ES for this Adreno generation; MobileGlues is unreliable on 615/618."
            )
        ),
        // ---- Unisoc T6xx (Vivo V2031 class) ----
        // Mali-G52 MC2 on a 1.6 GHz octa-core: CPU-bound chunk meshing, not
        // fill-rate. MobileGlues translates GL far cheaper here than the
        // NG-GL4ES compatibility wrapper, and DRS needs the deep 35% floor
        // to dig out of terrain spikes. Sodium (FPS Boost) is what moves
        // the needle most; this keeps the rest of the stack honest.
        Rule(
            listOf("t606", "ums9230", "ums9320", "ums9330", "unisoc tiger t606"),
            SocTuning(
                "Unisoc T606", "Mali-G52 MC2", RendererBackend.MOBILE_GLUES, 55,
                "T606/Mali-G52 MC2: MobileGlues + deep DRS floor; Sodium is the biggest FPS lever.",
                drsFloorPercent = 35
            )
        ),
        // ---- Arm Mali ----
        Rule(
            listOf("mali-g710", "mali-g720", "tensor"),
            SocTuning(
                "Google Tensor", "Mali-G710/G720", RendererBackend.MOBILE_GLUES, 80,
                "Tensor Mali GPUs run MobileGlues well; keep shaders for the Balanced tier."
            )
        ),
        Rule(
            listOf("mali-g83", "mali-g80", "mali-g78"),
            SocTuning(
                "Dimensity 1080/900/1200", "Mali-G83/G80/G78", RendererBackend.MOBILE_GLUES, 80,
                "Modern Mali — MobileGlues with full resolution headroom."
            )
        ),
        Rule(
            listOf("mali-g57"),
            SocTuning(
                "Helio G99 / Dimensity 610", "Mali-G57 MC2", RendererBackend.MOBILE_GLUES, 65,
                "MobileGlues reports ~60 FPS on Helio G99 (Mali-G57 MC2) at moderate scale."
            )
        ),
        Rule(
            listOf("mali-g68", "mali-g76"),
            SocTuning(
                "Dimensity 700/720/730", "Mali-G68/G76", RendererBackend.MOBILE_GLUES, 70,
                "MobileGlues; many Dimensity 720/730 drivers lack Vulkan 1.2, so OpenGL is the path."
            )
        ),
        Rule(
            listOf("mali-g52 mc2", "mali-g52 mc4"),
            SocTuning(
                "Helio G85 / Dimensity 810", "Mali-G52 MC2/MC4", RendererBackend.MOBILE_GLUES, 60,
                "MobileGlues at a moderate starting scale; thermal headroom matters here.",
                drsFloorPercent = 40
            )
        ),
        Rule(
            listOf("mali-g52 mc1", "mali-g71", "mali-g72"),
            SocTuning(
                "Helio A22 / Exynos 9611", "Mali-G52 MC1/G71/G72", RendererBackend.GL4ES, 50,
                "GL4ES is the stable renderer on these early Mali GPUs.",
                drsFloorPercent = 35
            )
        ),
        // ---- Samsung Xclipse (RDNA) ----
        Rule(
            listOf("xclipse 920", "xclipse 940", "exynos 2200", "exynos 2400", "exynos 2600"),
            SocTuning(
                "Exynos 2200/2400/2600", "Xclipse 920/940", RendererBackend.MOBILE_GLUES, 85,
                "Flagship Xclipse — MobileGlues with full resolution headroom."
            )
        ),
        Rule(
            listOf("xclipse 540", "s5e8835", "exynos 1580"),
            SocTuning(
                "Exynos 1580", "Xclipse 540", RendererBackend.MOBILE_GLUES, 75,
                "MobileGlues is the bundled path; an external RADV+Zink plugin measures far faster on this GPU."
            )
        ),
        Rule(
            listOf("xclipse 530", "s5e8545", "exynos 1480"),
            SocTuning(
                "Exynos 1480", "Xclipse 530", RendererBackend.MOBILE_GLUES, 70,
                "MobileGlues; Xclipse 530 pairs well with the GLES 3.2 path."
            )
        )
    )

    /**
     * Best match for a device, or null when the SoC is unknown. [socHint]
     * is `Build.SOC_MODEL` + board tokens; [gpuRenderer] is the probed
     * `GL_RENDERER` string (may be blank before the first probe).
     */
    fun lookup(socHint: String, gpuRenderer: String): SocTuning? {
        val haystack = "$socHint $gpuRenderer".lowercase()
        if (haystack.isBlank()) return null
        for (rule in RULES) {
            if (rule.tokens.any { it in haystack }) return rule.tuning
        }
        return null
    }
}
