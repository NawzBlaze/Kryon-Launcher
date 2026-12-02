package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * Version-aware Minecraft `options.txt` auto-tuner.
 * Preserves existing keybinds and audio settings while enforcing safe render distance,
 * fast graphics, minimal particles, and thermal-friendly FPS caps.
 */
object PotatoMinecraftOptionsTuner {

    fun applyOptimalVideoOptions(
        instanceDir: File,
        tier: PerformanceTier,
        minecraftVersion: String = "1.21.1"
    ) {
        instanceDir.mkdirs()
        val optionsFile = File(instanceDir, "options.txt")
        val existing = linkedMapOf<String, String>()

        if (optionsFile.exists()) {
            optionsFile.readLines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1)
                    existing[key] = value
                }
            }
        }

        val minor = parseMinorVersion(minecraftVersion)
        val tuned = when (tier) {
            PerformanceTier.POTATO -> buildMap {
                put("renderDistance", "4")
                put("simulationDistance", "4")
                if (minor >= 16) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (minor >= 16) "false" else "0")
                put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", "0")
                put("entityDistanceScaling", "0.5")
                put("enableVsync", "false")
                put("maxFps", "30")
                put("bobView", "false")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.LOW -> buildMap {
                put("renderDistance", "6")
                put("simulationDistance", "5")
                if (minor >= 16) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (minor >= 16) "false" else "0")
                put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", "0")
                put("entityDistanceScaling", "0.75")
                put("enableVsync", "false")
                put("maxFps", "60")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.BALANCED -> buildMap {
                put("renderDistance", "8")
                put("simulationDistance", "6")
                if (minor >= 16) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (minor >= 16) "true" else "2")
                put("biomeBlendRadius", "1")
                put("renderClouds", "\"fast\"")
                put("particles", "1")
                put("entityShadows", "false")
                put("mipmapLevels", "2")
                put("enableVsync", "false")
                put("maxFps", "60")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.HIGH -> buildMap {
                put("renderDistance", "12")
                put("simulationDistance", "8")
                if (minor >= 16) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (minor >= 16) "true" else "2")
                put("biomeBlendRadius", "2")
                put("particles", "0")
                put("entityShadows", "true")
                put("mipmapLevels", "4")
                put("enableVsync", "false")
                put("maxFps", "120")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
        }

        existing.putAll(tuned)
        val serialized = existing.entries.joinToString("\n") { (k, v) -> "$k:$v" } + "\n"
        optionsFile.writeText(serialized)
    }

    internal fun parseMinorVersion(version: String): Int {
        val parts = version.split(".")
        return parts.getOrNull(1)?.toIntOrNull() ?: 21
    }
}
