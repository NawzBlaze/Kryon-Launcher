package com.kryon.launcher.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HudFadePolicyTest {

    @Test
    fun `primary controls never fade while looking`() {
        listOf("joystick", "attack", "jump", "use", "crouch", "sprint", "hotbar").forEach { id ->
            assertFalse("$id must stay fully visible while playing", ControlLayoutConfig.fadesWhileLooking(id))
        }
    }

    @Test
    fun `only optional chrome may fade while looking`() {
        listOf("voice", "keyboard", "perspective", "eye", "screenshot", "chat", "topbar").forEach { id ->
            assertTrue("$id may fade", ControlLayoutConfig.fadesWhileLooking(id))
        }
    }
}
