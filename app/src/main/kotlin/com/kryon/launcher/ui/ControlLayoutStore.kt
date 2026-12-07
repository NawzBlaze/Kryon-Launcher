package com.kryon.launcher.ui

import com.kryon.launcher.core.model.ControlLayoutConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

object ControlLayoutStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun load(filesDir: File): ControlLayoutConfig {
        val file = File(filesDir, "controls_layout.json")
        if (!file.exists()) return ControlLayoutConfig()

        return runCatching {
            val raw = file.readText()
            val decoded = json.decodeFromString<ControlLayoutConfig>(raw)
            val storedVersion = runCatching {
                json.parseToJsonElement(raw).jsonObject["layoutVersion"]?.jsonPrimitive?.intOrNull ?: 1
            }.getOrDefault(1)

            if (storedVersion < 2) {
                // Replace the old oversized, multi-row layout once. Preserve personal preferences,
                // but reset stale offsets and widget sizes so the new HUD has a clean baseline.
                val migrated = ControlLayoutConfig(
                    leftHanded = decoded.leftHanded,
                    lookSensitivity = decoded.lookSensitivity.coerceIn(0.3f, 3.0f),
                    invertY = decoded.invertY,
                    joystickDeadzone = decoded.joystickDeadzone.coerceIn(0.05f, 0.5f),
                    autoJump = decoded.autoJump,
                    profileName = decoded.profileName.ifBlank { "Default" },
                    layoutVersion = 2
                )
                save(filesDir, migrated)
                migrated
            } else {
                decoded
            }
        }.getOrDefault(ControlLayoutConfig())
    }

    fun save(filesDir: File, config: ControlLayoutConfig) {
        val file = File(filesDir, "controls_layout.json")
        runCatching {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(json.encodeToString(config))
            if (!temporary.renameTo(file)) {
                temporary.copyTo(file, overwrite = true)
                temporary.delete()
            }
        }
    }
}
