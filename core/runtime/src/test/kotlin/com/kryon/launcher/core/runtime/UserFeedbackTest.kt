package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFeedbackTest {

    private fun submission(
        kind: UserFeedback.Kind = UserFeedback.Kind.BUG,
        title: String = "Game disappears after launch",
        description: String = "Steps: open a world, then the game window closes."
    ) = UserFeedback.Submission(
        kind = kind,
        title = title,
        description = description,
        appVersion = "1.3.23",
        contact = "player@example.com",
        device = UserFeedback.Device(
            model = "Redmi Note 12",
            android = "13",
            ramMb = 4096,
            abi = "arm64-v8a"
        ),
        instance = UserFeedback.Instance(
            minecraftVersion = "1.21.1",
            loader = "FABRIC",
            renderer = "mobileglues"
        )
    )

    @Test
    fun `bug payload follows the supplied contract`() {
        val json = UserFeedback.toJson(submission())

        assertTrue(json.startsWith("{\"type\":\"bug\",\"title\":"))
        assertTrue(json.contains("\"description\":\"Steps: open a world, then the game window closes.\""))
        assertTrue(json.contains("\"appVersion\":\"1.3.23\""))
        assertTrue(json.contains("\"contact\":\"player@example.com\""))
        assertTrue(json.contains("\"device\":{\"model\":\"Redmi Note 12\",\"android\":\"13\",\"ramMb\":4096,\"abi\":\"arm64-v8a\"}"))
        assertTrue(json.contains("\"instance\":{\"minecraftVersion\":\"1.21.1\",\"loader\":\"FABRIC\",\"renderer\":\"mobileglues\"}"))
        assertTrue(json.endsWith("}}"))
    }

    @Test
    fun `suggestion keeps its own kind and omits blank contact`() {
        val json = UserFeedback.toJson(
            submission(kind = UserFeedback.Kind.SUGGESTION).copy(contact = "  ")
        )
        assertTrue(json.startsWith("{\"type\":\"suggestion\""))
        assertFalse(json.contains("\"contact\""))
    }

    @Test
    fun `quotes newlines and control characters cannot break JSON`() {
        val json = UserFeedback.toJson(
            submission(title = "A \"quoted\" title").copy(
                description = "first line\nsecond \\ line\t\u0001"
            )
        )
        assertTrue(json.contains("A \\\"quoted\\\" title"))
        assertTrue(json.contains("first line\\nsecond \\\\ line\\t\\u0001"))
        assertFalse(json.contains("\nsecond"))
    }

    @Test
    fun `required text and documented limits are validated`() {
        assertEquals("Add a short title.", UserFeedback.validationError(submission(title = "  ")))
        assertTrue(
            UserFeedback.validationError(submission(title = "x".repeat(201))) != null
        )
        assertEquals(
            "Describe the bug or suggestion so the Kryon team can act on it.",
            UserFeedback.validationError(submission(description = " \n "))
        )
        assertTrue(
            UserFeedback.validationError(submission(description = "x".repeat(3001))) != null
        )
        assertNull(UserFeedback.validationError(submission()))
    }
}
