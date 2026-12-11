package com.kryon.launcher.ui

import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.HudButtonSlot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ControlLayoutStoreTest {

    private fun tempDir(): File = Files.createTempDirectory("kryon-layout-store").toFile()

    @Test
    fun `v1 with 124 percent and offsets is replaced by clean v2 defaults`() {
        val dir = tempDir()
        val v1 = ControlLayoutConfig(
            buttonScale = 1.24f,
            opacity = 0.78f,
            joystickOffsetX = 120f,
            buttonSlots = mapOf("attack" to HudButtonSlot(offsetX = 480f, offsetY = -220f))
        )
        File(dir, "controls_layout.json").writeText(Json.encodeToString(v1))

        val loaded = ControlLayoutStore.load(dir)
        assertEquals(1.0f, loaded.buttonScale, 0.001f)
        assertEquals(1.0f, loaded.opacity, 0.001f)
        assertEquals(0f, loaded.joystickOffsetX, 0.001f)
        assertEquals(0f, loaded.hudSlot("attack").offsetX, 0.001f)
        assertFalse(File(dir, "controls_layout.json").exists())
        assertTrue(File(dir, "hud_layout_v2.json").exists())
    }

    @Test
    fun `out of range v2 values are clamped on read and written back once`() {
        val dir = tempDir()
        val stored = ControlLayoutConfig(
            buttonScale = 1.24f,
            opacity = 0.05f,
            buttonSlots = mapOf("attack" to HudButtonSlot(opacity = 0.02f, scale = 3f))
        )
        File(dir, "hud_layout_v2.json").writeText(Json.encodeToString(stored))

        val loaded = ControlLayoutStore.load(dir)
        assertEquals(1.15f, loaded.buttonScale, 0.001f)
        assertEquals(0.10f, loaded.opacity, 0.001f)
        assertEquals(0.10f, loaded.hudSlot("attack").opacity, 0.001f)
        assertEquals(1.60f, loaded.hudSlot("attack").scale, 0.001f)

        // The clamped value was persisted; a second read is already clean.
        val persisted = Json.decodeFromString<ControlLayoutConfig>(File(dir, "hud_layout_v2.json").readText())
        assertEquals(1.15f, persisted.buttonScale, 0.001f)
    }
}
