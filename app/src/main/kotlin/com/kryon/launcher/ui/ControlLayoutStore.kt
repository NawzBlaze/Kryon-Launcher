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
        return runCatching {
            json.decodeFromString<ControlLayoutConfig>(file.readText())
        }.getOrDefault(ControlLayoutConfig())
    }

    fun save(filesDir: File, config: ControlLayoutConfig) {
        val file = File(filesDir, "controls_layout.json")
        runCatching { AtomicFileWriter.writeText(file, json.encodeToString(config), fsync = true) }
    }
}
