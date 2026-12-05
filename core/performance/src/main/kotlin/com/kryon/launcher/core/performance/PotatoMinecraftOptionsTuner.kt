package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * Version-aware Minecraft `options.txt` auto-tuner.
 * Creates a backup before modifying, preserves existing keybinds and audio settings,
 * and emits only keys supported by the target Minecraft version (including year-based 26.x).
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

        if (optionsFile.isFile) {
            val backupFile = File(instanceDir, "options.txt.bak")
            runCatching { optionsFile.copyTo(backupFile, overwrite = true) }

            optionsFile.readLines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1)
                    existing[key] = value
                }
            }
        }

        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
        val modern = parsed?.usesModernVideoOptions ?: true
        val simDist = parsed?.supportsSimulationDistance ?: true

        val tuned = when (tier) {
            PerformanceTier.POTATO -> buildMap {
                put("renderDistance", "4")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                if (modern) put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", "0")
                if (modern) put("entityDistanceScaling", "0.5")
                put("enableVsync", "false")
                put("maxFps", "30")
                put("bobView", "false")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.LOW -> buildMap {
                put("renderDistance", "4")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                if (modern) put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", "0")
                if (modern) put("entityDistanceScaling", "0.65")
                put("enableVsync", "false")
                put("maxFps", "60")
                put("bobView", "false")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.BALANCED -> buildMap {
                put("renderDistance", "6")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                if (modern) put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "1")
                put("entityShadows", "false")
                put("mipmapLevels", "0")
                if (modern) put("entityDistanceScaling", "0.75")
                put("enableVsync", "false")
                put("maxFps", "60")
                put("narrator", "0")
                put("tutorialStep", "none")
            }
            PerformanceTier.HIGH -> buildMap {
                put("renderDistance", "12")
                if (simDist) put("simulationDistance", "8")
                if (modern) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (modern) "true" else "2")
                if (modern) put("biomeBlendRadius", "2")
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
        val tempFile = File(instanceDir, "options.txt.tmp")
        tempFile.writeText(serialized)
        if (optionsFile.exists()) optionsFile.delete()
        if (!tempFile.renameTo(optionsFile)) {
            tempFile.copyTo(optionsFile, overwrite = true)
            tempFile.delete()
        }
    }
}
