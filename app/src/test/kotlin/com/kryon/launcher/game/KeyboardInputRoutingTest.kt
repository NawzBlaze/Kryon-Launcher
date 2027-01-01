package com.kryon.launcher.game

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardInputRoutingTest {

    @Test
    fun `built-in menu key pad leaves hardware keys to the game`() {
        assertFalse(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = false,
                useSystemIme = false,
                textFieldFocused = false
            )
        )
    }

    @Test
    fun `visible system IME without focus does not consume hardware keys`() {
        assertFalse(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = false,
                useSystemIme = true,
                textFieldFocused = false
            )
        )
    }

    @Test
    fun `focused system IME text field consumes hardware keys`() {
        assertTrue(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = false,
                useSystemIme = true,
                textFieldFocused = true
            )
        )
    }

    @Test
    fun `in-world chat bar consumes hardware keys only while its field is focused`() {
        assertTrue(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = true,
                useSystemIme = true,
                textFieldFocused = true
            )
        )
        assertFalse(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = true,
                useSystemIme = true,
                textFieldFocused = false
            )
        )
    }

    @Test
    fun `built-in mode cannot inherit stale text-field focus`() {
        assertFalse(
            shouldRouteHardwareKeysToCompose(
                isGrabbed = false,
                useSystemIme = false,
                textFieldFocused = true
            )
        )
    }
}
