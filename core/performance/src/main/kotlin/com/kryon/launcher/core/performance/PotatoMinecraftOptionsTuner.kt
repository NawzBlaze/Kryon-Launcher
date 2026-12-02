package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * Automatically tunes Minecraft's `options.txt` inside an instance directory
 * so low-end ("potato") phones boot with fast graphics, minimal particles,
 * 0 mipmaps, and safe render distance out of the box.
 */
object PotatoMinecraftOptionsTuner {

    fun applyOptimalVideoOptions(instanceDir: File, tier: PerformanceTier) {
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

        val tuned = when (tier) {
            PerformanceTier.POTATO -> mapOf(
                "renderDistance" to "4",
                "simulationDistance" to "4",
                "graphicsMode" to "0",
                "ao" to "false",
                "biomeBlendRadius" to "0",
                "renderClouds" to "\"false\"",
                "particles" to "2",
                "entityShadows" to "false",
                "mipmapLevels" to "0",
                "entityDistanceScaling" to "0.5",
                "enableVsync" to "false",
                "maxFps" to "60",
                "bobView" to "false"
            )
            PerformanceTier.BALANCED -> mapOf(
                "renderDistance" to "7",
                "simulationDistance" to "6",
                "graphicsMode" to "1",
                "ao" to "true",
                "biomeBlendRadius" to "1",
                "renderClouds" to "\"fast\"",
                "particles" to "1",
                "entityShadows" to "false",
                "mipmapLevels" to "2",
                "enableVsync" to "false",
                "maxFps" to "60"
            )
            PerformanceTier.HIGH -> mapOf(
                "renderDistance" to "10",
                "simulationDistance" to "8",
                "graphicsMode" to "1",
                "ao" to "true",
                "biomeBlendRadius" to "2",
                "particles" to "0",
                "entityShadows" to "true",
                "mipmapLevels" to "4",
                "enableVsync" to "false",
                "maxFps" to "120"
            )
        }

        existing.putAll(tuned)
        val serialized = existing.entries.joinToString("\n") { (k, v) -> "$k:$v" } + "\n"
        optionsFile.writeText(serialized)
    }
}
