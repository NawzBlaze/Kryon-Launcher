package com.kryon.launcher.ui

import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.HudLayoutClamp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.logging.Logger

object ControlLayoutStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val logger = Logger.getLogger("KryonHud")

    private const val V1_FILE = "controls_layout.json"
    private const val V2_FILE = "hud_layout_v2.json"

    fun load(filesDir: File): ControlLayoutConfig {
        val v2 = File(filesDir, V2_FILE)
        val v1 = File(filesDir, V1_FILE)

        if (!v2.exists()) {
            // The v1 defaults placed attack in the top-right corner. Migrating old offsets
            // would reproduce that broken layout, so v1 is discarded entirely.
            if (v1.exists()) {
                runCatching { v1.delete() }
                logger.info("HUD layout reset to defaults (v1 -> v2)")
            }
            val defaults = ControlLayoutConfig()
            // Persist v2 once so the migration log happens only on the first read.
            save(filesDir, defaults)
            return defaults
        }

        val parsed = runCatching {
            json.decodeFromString<ControlLayoutConfig>(v2.readText())
        }.getOrDefault(ControlLayoutConfig())

        val (clamped, changed) = HudLayoutClamp.clamp(parsed)
        if (changed) save(filesDir, clamped)
        return clamped
    }

    fun save(filesDir: File, config: ControlLayoutConfig) {
        runCatching {
            val file = File(filesDir, V2_FILE)
            file.parentFile?.mkdirs()
            com.kryon.launcher.core.model.AtomicFileWriter.writeText(file, json.encodeToString(config), fsync = true)
        }
    }
}
