package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JnaVersionPinsTest {
    @Test
    fun `26.3 pairs with JNA 5.17 and 26.4 with 5.19`() {
        assertEquals("5.17.0", JnaVersionPins.forVersion("26.3"))
        assertEquals("5.17.0", JnaVersionPins.forVersion("26.3.1"))
        assertEquals("5.19.1", JnaVersionPins.forVersion("26.4"))
        assertEquals("5.19.1", JnaVersionPins.forVersion("26.4.1"))
    }

    @Test
    fun `unpinned and malformed versions return null`() {
        assertNull(JnaVersionPins.forVersion("26.2"))
        assertNull(JnaVersionPins.forVersion("1.21.11"))
        assertNull(JnaVersionPins.forVersion(""))
        assertNull(JnaVersionPins.forVersion(null))
        // A future 26.30 must not collide with the 26.3 prefix.
        assertNull(JnaVersionPins.forVersion("26.30"))
    }
}
