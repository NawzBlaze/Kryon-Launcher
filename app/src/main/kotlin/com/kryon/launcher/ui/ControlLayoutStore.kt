package com.kryon.launcher.ui

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.ControlLayoutConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object ControlLayoutStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun load(filesDir: File): ControlLayoutConfig {
        val file = File(filesDir, "controls_layout.json")
        if (!file.exists()) return ControlLayoutConfig()
        val config = runCatching {
            json.decodeFromString<ControlLayoutConfig>(file.readText())
        }.getOrDefault(ControlLayoutConfig())
        // One-time cleanup (field: "remove this system entirely for now"): the
        // PVP controls preset (left-side actions + auto PVP HUD) is retired.
        // Revert exactly what it changed and clear the keystrokes overlay so
        // the screen stays as empty as possible; PVP HUD can still be switched
        // back on from the PVP card. Idempotent — the flags clear themselves.
        if (config.pvpPresetApplied || config.showPvpHud) {
            val reverted = config.copy(
                leftHanded = if (config.pvpPresetApplied) false else config.leftHanded,
                pvpPresetApplied = false,
                showPvpHud = false,
                buttonSlots = if (config.pvpPresetApplied) {
                    config.buttonSlots
                        .plus("attack" to config.slotFor("attack").copy(scale = 1.0f))
                        .plus("use" to config.slotFor("use").copy(scale = 1.0f))
                } else {
                    config.buttonSlots
                }
            )
            save(filesDir, reverted)
            return reverted
        }
        return config
    }

    fun save(filesDir: File, config: ControlLayoutConfig) {
        val file = File(filesDir, "controls_layout.json")
        runCatching { AtomicFileWriter.writeText(file, json.encodeToString(config), fsync = true) }
    }
}
