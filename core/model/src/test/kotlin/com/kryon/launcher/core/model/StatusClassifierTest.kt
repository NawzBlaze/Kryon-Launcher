package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusClassifierTest {

    @Test
    fun `failure beats a success word in the same sentence`() {
        assertEquals(
            StatusTone.ERROR,
            StatusClassifier.classify("Mod installed, but the shader pack failed to unpack")
        )
    }

    @Test
    fun `successful install is not painted as an error`() {
        assertEquals(
            StatusTone.SUCCESS,
            StatusClassifier.classify("Sodium installed for 1.21.4")
        )
        assertEquals(StatusTone.SUCCESS, StatusClassifier.classify("Profile created"))
    }

    @Test
    fun `legacy version caveat is a warning, not a failure`() {
        assertEquals(
            StatusTone.WARNING,
            StatusClassifier.classify("1.7.10 needs LWJGL 2 natives that are not installed")
        )
    }

    @Test
    fun `a caveat that reuses success vocabulary is still a caveat`() {
        // The caveat wins over the word "installed": this is the sentence the user
        // has to act on, so it must not be painted as a confirmation.
        assertEquals(
            StatusTone.WARNING,
            StatusClassifier.classify("Java 21 already installed — engine pack out of date")
        )
        assertEquals(StatusTone.WARNING, StatusClassifier.classify("Engine missing"))
    }

    @Test
    fun `plain information stays neutral`() {
        assertEquals(
            StatusTone.INFO,
            StatusClassifier.classify("Checking the Modrinth library")
        )
        assertEquals(StatusTone.INFO, StatusClassifier.classify(""))
    }

    @Test
    fun `dwell time follows the tone`() {
        assertTrue(
            StatusClassifier.dwellMillis("Download failed") >
                StatusClassifier.dwellMillis("Instance created")
        )
        assertTrue(
            StatusClassifier.dwellMillis("Java 21 already installed") >
                StatusClassifier.dwellMillis("Syncing library")
        )
        assertEquals(4_500L, StatusClassifier.dwellMillis("Syncing library"))
    }
}
