package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the Phase 3 MCPE-parity fields on [ControlLayoutConfig].
 *
 * The goal is to lock in safe defaults that match pre-Phase-3 behaviour so existing
 * `controls_layout.json` files upgrade transparently, while ensuring every new field is
 * round-trippable through kotlinx.serialization.
 */
class ControlLayoutConfigTest {

    @Test
    fun `default config matches pre-Phase-3 behaviour for existing fields`() {
        val config = ControlLayoutConfig()
        assertTrue(config.useJoystick)
        assertEquals(1.0f, config.buttonScale, 0.001f)
        assertEquals(1.0f, config.opacity, 0.001f)
        assertFalse(config.leftHanded)
        assertEquals(0f, config.joystickOffsetX, 0.001f)
        assertEquals(0f, config.joystickOffsetY, 0.001f)
        assertEquals(0f, config.actionsOffsetX, 0.001f)
        assertEquals(0f, config.actionsOffsetY, 0.001f)
        assertEquals(0f, config.hotbarOffsetY, 0.001f)
    }

    @Test
    fun `default config has safe Phase 3 defaults that preserve old behaviour`() {
        val config = ControlLayoutConfig()
        // lookSensitivity = 1.0 matches the old raw-delta look handler (no multiplier).
        assertEquals(1.0f, config.lookSensitivity, 0.001f)
        // invertY = false matches the old non-inverted look handler.
        assertFalse(config.invertY)
        // joystickDeadzone = 0.25 matches the hard-coded value in the old BedrockJoystickPad.
        assertEquals(0.25f, config.joystickDeadzone, 0.001f)
        // dynamicJoystick = false matches the old fixed-position joystick.
        assertFalse(config.dynamicJoystick)
        // autoJump = false matches the old behaviour (no autoJump key written to options.txt).
        assertFalse(config.autoJump)
        // sneakMode and sprintMode = TOGGLE match the old onTapToggle behaviour.
        assertEquals(ToggleMode.TOGGLE, config.sneakMode)
        assertEquals(ToggleMode.TOGGLE, config.sprintMode)
        // hotbarOffsetX = 0 matches the old fixed-center hotbar.
        assertEquals(0f, config.hotbarOffsetX, 0.001f)
        // profileName = "Default" so existing configs upgrade cleanly.
        assertEquals("Default", config.profileName)
    }

    @Test
    fun `config with all Phase 3 fields set round-trips through serialization`() {
        val original = ControlLayoutConfig(
            useJoystick = true,
            buttonScale = 1.2f,
            opacity = 0.6f,
            leftHanded = true,
            joystickOffsetX = 10f,
            joystickOffsetY = 20f,
            actionsOffsetX = -5f,
            actionsOffsetY = 15f,
            hotbarOffsetY = -8f,
            lookSensitivity = 1.5f,
            invertY = true,
            joystickDeadzone = 0.15f,
            dynamicJoystick = true,
            autoJump = true,
            sneakMode = ToggleMode.HOLD,
            sprintMode = ToggleMode.DOUBLE_TAP_FORWARD,
            hotbarOffsetX = -30f,
            profileName = "PvP Lefty"
        )
        val json = kotlinx.serialization.json.Json { prettyPrint = true }
        val encoded = json.encodeToString(ControlLayoutConfig.serializer(), original)
        val decoded = json.decodeFromString(ControlLayoutConfig.serializer(), encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `legacy config without Phase 3 fields upgrades with safe defaults`() {
        // Simulates loading an old controls_layout.json written before Phase 3.
        // The decoder must fill in the new fields with their defaults.
        val legacyJson = """
            {
                "useJoystick": true,
                "buttonScale": 1.1,
                "opacity": 0.85,
                "leftHanded": false,
                "joystickOffsetX": 5.0,
                "joystickOffsetY": 10.0,
                "actionsOffsetX": 0.0,
                "actionsOffsetY": 0.0,
                "hotbarOffsetY": -5.0
            }
        """.trimIndent()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val config = json.decodeFromString(ControlLayoutConfig.serializer(), legacyJson)
        // Existing fields preserved from the JSON.
        assertEquals(1.1f, config.buttonScale, 0.001f)
        assertEquals(0.85f, config.opacity, 0.001f)
        assertEquals(5f, config.joystickOffsetX, 0.001f)
        assertEquals(-5f, config.hotbarOffsetY, 0.001f)
        // Phase 3 fields get safe defaults.
        assertEquals(1.0f, config.lookSensitivity, 0.001f)
        assertFalse(config.invertY)
        assertEquals(0.25f, config.joystickDeadzone, 0.001f)
        assertFalse(config.dynamicJoystick)
        assertFalse(config.autoJump)
        assertEquals(ToggleMode.TOGGLE, config.sneakMode)
        assertEquals(ToggleMode.TOGGLE, config.sprintMode)
        assertEquals(0f, config.hotbarOffsetX, 0.001f)
        assertEquals("Default", config.profileName)
    }

    @Test
    fun `ToggleMode enum has exactly three variants`() {
        // Lock in the enum contract: HOLD, TOGGLE, DOUBLE_TAP_FORWARD.
        // Adding a fourth mode would require updating the GameActivity input handlers.
        assertEquals(3, ToggleMode.entries.size)
        assertEquals(ToggleMode.HOLD, ToggleMode.valueOf("HOLD"))
        assertEquals(ToggleMode.TOGGLE, ToggleMode.valueOf("TOGGLE"))
        assertEquals(ToggleMode.DOUBLE_TAP_FORWARD, ToggleMode.valueOf("DOUBLE_TAP_FORWARD"))
    }

    @Test
    fun `default config hides the launcher hotbar widget so the game hotbar stays native`() {
        // The launcher-drawn 9-slot widget occludes Minecraft's own rendered hotbar and
        // consumes every touch in that strip. The default is now the widget OFF: the game's
        // hotbar stays visible and touchable, and slot selection runs through the invisible
        // native-touch strip instead. Existing controls_layout.json files without the field
        // decode to the same default, so upgrades are transparent.
        assertFalse(ControlLayoutConfig().showHotbarWidget)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val config = json.decodeFromString(
            ControlLayoutConfig.serializer(),
            """{"buttonScale":1.1}"""
        )
        assertFalse(config.showHotbarWidget)
        val enabled = json.decodeFromString(
            ControlLayoutConfig.serializer(),
            """{"buttonScale":1.1,"showHotbarWidget":true}"""
        )
        assertTrue(enabled.showHotbarWidget)
    }

    @Test
    fun `new layouts start at 100 percent size and 100 percent opacity`() {
        val config = ControlLayoutConfig()
        assertEquals(1.0f, config.buttonScale, 0.001f)
        assertEquals(1.0f, config.opacity, 0.001f)
        assertEquals(1.0f, config.hudSlot("attack").opacity, 0.001f)
        assertEquals(1.0f, config.hudSlot("attack").scale, 0.001f)
        // A legacy layout with a scaled-down global opacity still honours the saved value.
        val legacy = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(
            ControlLayoutConfig.serializer(),
            """{"buttonScale":1.24,"opacity":0.78}"""
        )
        assertEquals(1.24f, legacy.buttonScale, 0.001f)
        assertEquals(0.78f, legacy.hudSlot("attack").opacity, 0.001f)
    }

    @Test
    fun `hidden optional button stays hidden when its offsets are edited`() {
        val config = ControlLayoutConfig()
        // Offhand and the extra-key button are optional: hidden until enabled explicitly.
        assertFalse(config.hudSlot("voice").visible)
        assertFalse(config.hudSlot("offhand").visible)
        // Editing writes offsets onto the EFFECTIVE slot...
        val edited = config.hudSlot("voice").copy(offsetX = 40f, offsetY = -20f)
        // ...but must never flip it to visible as a side effect.
        assertFalse(edited.visible)
        assertEquals(40f, edited.offsetX, 0.001f)
        // An explicit user choice wins over the default.
        val enabled = ControlLayoutConfig(
            buttonSlots = mapOf("voice" to HudButtonSlot(visible = true))
        )
        assertTrue(enabled.hudSlot("voice").visible)
        // Primary controls are visible by default.
        assertTrue(config.hudSlot("jump").visible)
    }

    @Test
    fun `tap to attack defaults on and survives legacy configs`() {
        assertTrue(ControlLayoutConfig().tapToAttack)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString(
            ControlLayoutConfig.serializer(),
            """{"buttonScale":1.1}"""
        )
        assertTrue(legacy.tapToAttack)
    }
}
