package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.GpuVendor

/**
 * Kryon 1.0 — GPU capability classification.
 *
 * The older code only knew the GPU *vendor* (Adreno / Mali / PowerVR …).
 * Vendor alone cannot answer the question that actually decides FPS: how much
 * fill-rate does this part have? An Adreno 610 and an Adreno 830 are both
 * "Adreno", but one renders a 55% scale and the other renders 100% + shaders
 * without breaking a sweat.
 *
 * [GpuClassifier] turns whatever truth is available — the real `GL_RENDERER`
 * string captured by [GpuProbe] when present, otherwise the SoC hint from
 * `DeviceProfiler` — into a single [GpuClass] with a fill-rate score and a
 * quality-first maximum render scale. Pure Kotlin, no Android types, so the
 * whole table is unit-testable on the JVM.
 *
 * Quality rule: classification only ever *caps* the scale a weak GPU can
 * realistically fill. Strong GPUs get no cap at all (100%), and an unknown
 * GPU gets a middle-of-the-road cap so first launches stay playable without
 * pretending to know the hardware.
 */
enum class GpuClass {
    /** Pre-GLES3 / ancient parts (Mali-T, Adreno 3xx/4xx, PowerVR Series 6). */
    LEGACY,
    /** GLES 3.0-era budget parts (Adreno 610/619, Mali-G51/G52, Dimensity 600-series). */
    WEAK,
    /** Mid-range parts (Adreno 650–720, Mali-G68/G77/G78, Dimensity 700-series). */
    MID,
    /** Upper-mid / performance parts (Adreno 730–825, Mali-G715/G615, Dimensity 8-series). */
    STRONG,
    /** Flagships (Adreno 8xx, Mali-G720/G710, Xclipse 9xx, Snapdragon 8 Gen 3+). */
    FLAGSHIP,
    /** Not enough signal to classify — treated conservatively, never optimistically. */
    UNKNOWN
}

data class GpuClassification(
    val gpuClass: GpuClass,
    /** 0..100 fill-rate estimate. Heuristic ranking only — never shown as a benchmark. */
    val fillRateScore: Int,
    /** Highest render scale (percent) this class is expected to fill without starving. */
    val maxRecommendedScalePercent: Int,
    /** True when the part plausibly runs a Vulkan renderer (Zink) without a black screen. */
    val vulkanCapableHint: Boolean,
    /** Short human label, e.g. "Adreno 720-class". */
    val summary: String
) {
    companion object {
        val UNKNOWN_DEFAULT = GpuClassification(
            gpuClass = GpuClass.UNKNOWN,
            fillRateScore = 45,
            maxRecommendedScalePercent = 75,
            vulkanCapableHint = false,
            summary = "Unknown GPU"
        )
    }
}

object GpuClassifier {

    private val MALI_CORE_COUNT = Regex("""mc(\d+)""")

    fun classify(
        rendererName: String = "",
        socHint: String = "",
        esVersion: Int = 0,
        vendor: GpuVendor = GpuVendor.UNKNOWN
    ): GpuClassification {
        // Normalize "Adreno (TM) 610" -> "adreno 610" so every token below
        // matches one form ("adreno (tm) 610" does not contain "adreno 610").
        val text = "$rendererName $socHint".lowercase().replace("(tm) ", "").trim()
        if (text.isBlank()) {
            // No string at all: trust the measured GLES level, if any.
            return when {
                esVersion in 1..20 -> legacy("GLES 2.0-era GPU", vendor)
                esVersion == 30 -> weak("GLES 3.0 GPU", vendor)
                esVersion == 31 -> mid("GLES 3.1 GPU", vendor)
                esVersion >= 32 -> GpuClassification.UNKNOWN_DEFAULT.copy(
                    summary = "${vendor.displayName} (unclassified)"
                )
                else -> GpuClassification.UNKNOWN_DEFAULT
            }
        }

        // Hard GLES gates first: no amount of marketing beats a measured level.
        if (esVersion in 1..20) return legacy("GLES 2.0 GPU", vendor)

        // WEAK before MID: "Adreno (TM) 610" also contains the mid-range
        // token "adreno (tm) 6", so the specific weak tokens must win first.
        val cls = when {
            isFlagship(text) -> GpuClass.FLAGSHIP
            isStrong(text) -> GpuClass.STRONG
            isWeak(text) -> GpuClass.WEAK
            isMid(text) -> GpuClass.MID
            isLegacy(text) -> GpuClass.LEGACY
            else -> GpuClass.UNKNOWN
        }

        // A measured GLES < 3.2 can never host a flagship-class workload via
        // MobileGlues' core profile; downgrade the *cap* (not the class) so
        // the plan stays honest while the class still drives scoring.
        val baseCap = when (cls) {
            GpuClass.FLAGSHIP -> 100
            GpuClass.STRONG -> 85
            GpuClass.MID -> 70
            GpuClass.WEAK -> 55
            GpuClass.LEGACY -> 50
            GpuClass.UNKNOWN -> 75
        }
        val cappedByEs = when {
            esVersion == 30 -> 55
            esVersion == 31 -> 65
            else -> 100
        }
        val score = baseScore(cls) + maliCoreBonus(text)
        return GpuClassification(
            gpuClass = cls,
            fillRateScore = score.coerceIn(0, 100),
            maxRecommendedScalePercent = minOf(baseCap, cappedByEs),
            vulkanCapableHint = cls == GpuClass.STRONG || cls == GpuClass.FLAGSHIP ||
                "vulkan" in text || isMid(text),
            summary = summaryFor(text, cls, vendor)
        )
    }

    private fun isFlagship(t: String): Boolean =
        "adreno (tm) 8" in t || "adreno 8" in t ||
            "mali-g720" in t || "mali-g710" in t ||
            "xclipse 9" in t || "xclipse 940" in t || "xclipse 950" in t ||
            // Snapdragon 8 Gen 3 / Elite silicon ids
            "sm8650" in t || "sm8651" in t || "sm8750" in t || "sm8751" in t || "sm8550" in t ||
            "dimensity 9" in t || "mt698" in t || "mt699" in t

    private fun isStrong(t: String): Boolean =
        "adreno (tm) 7" in t || "adreno 730" in t || "adreno 740" in t ||
            "adreno 750" in t || "adreno 825" in t || "adreno 700" in t ||
            "mali-g715" in t || "mali-g615" in t || "mali-g610" in t ||
            "xclipse 5" in t || "dimensity 8" in t || "mt687" in t ||
            "sm8450" in t || "sm8350" in t || "sm8475" in t

    private fun isMid(t: String): Boolean =
        "adreno (tm) 6" in t || "adreno 650" in t || "adreno 660" in t ||
            "adreno 670" in t || "adreno 680" in t || "adreno 690" in t ||
            "adreno 720" in t ||
            "mali-g68" in t || "mali-g77" in t || "mali-g78" in t ||
            "dimensity 7" in t || "mt687" in t || "exynos 1480" in t ||
            "exynos 1380" in t || "exynos 2100" in t

    private fun isWeak(t: String): Boolean =
        "adreno 610" in t || "adreno 619" in t || "adreno 620" in t ||
            "adreno 505" in t || "adreno 506" in t || "adreno 510" in t ||
            "adreno 5" in t ||
            "mali-g51" in t || "mali-g52" in t || "mali-g57" in t ||
            "mali-g72" in t || "mali-g62" in t ||
            "dimensity 6" in t || "mt676" in t || "mt678" in t

    private fun isLegacy(t: String): Boolean =
        "adreno 3" in t || "adreno 4" in t || "adreno 30" in t ||
            "mali-t" in t || "mali-400" in t || "mali-450" in t ||
            "powervr gx" in t || "series 6" in t || "imgtec" in t

    private fun baseScore(cls: GpuClass): Int = when (cls) {
        GpuClass.FLAGSHIP -> 96
        GpuClass.STRONG -> 78
        GpuClass.MID -> 55
        GpuClass.WEAK -> 30
        GpuClass.LEGACY -> 10
        GpuClass.UNKNOWN -> 45
    }

    /** Mali core count (MC2..MC16) is the single best fill-rate proxy we can read from a string. */
    private fun maliCoreBonus(t: String): Int {
        if ("mali" !in t) return 0
        val cores = MALI_CORE_COUNT.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: return 0
        return when {
            cores >= 10 -> 8
            cores >= 6 -> 5
            cores >= 4 -> 2
            else -> 0
        }
    }

    private fun legacy(summary: String, vendor: GpuVendor): GpuClassification =
        GpuClassification(GpuClass.LEGACY, 10, 50, false, summary.ifBlank { "${vendor.displayName} (legacy)" })

    private fun weak(summary: String, vendor: GpuVendor): GpuClassification =
        GpuClassification(GpuClass.WEAK, 30, 55, false, summary.ifBlank { "${vendor.displayName} (weak)" })

    private fun mid(summary: String, vendor: GpuVendor): GpuClassification =
        GpuClassification(GpuClass.MID, 55, 70, true, summary.ifBlank { "${vendor.displayName} (mid-range)" })

    private fun summaryFor(text: String, cls: GpuClass, vendor: GpuVendor): String {
        val name = when {
            "adreno" in text -> "Adreno"
            "mali" in text -> "Mali"
            "xclipse" in text -> "Xclipse"
            "powervr" in text || "img" in text -> "PowerVR"
            else -> vendor.displayName
        }
        val tierWord = when (cls) {
            GpuClass.FLAGSHIP -> "flagship"
            GpuClass.STRONG -> "performance"
            GpuClass.MID -> "mid-range"
            GpuClass.WEAK -> "budget"
            GpuClass.LEGACY -> "legacy"
            GpuClass.UNKNOWN -> "unclassified"
        }
        return "$name $tierWord GPU"
    }
}
