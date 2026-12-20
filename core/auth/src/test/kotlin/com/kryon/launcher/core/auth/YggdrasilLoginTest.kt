package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.AuthType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Ely.by login correctness (user requirement: "Ely.by account sahi mein login
 * hona chahiye"): the agreement flag their API requires, the server's own
 * error text surfaced instead of a bare HTTP code, and profile selection that
 * tolerates servers which only return `availableProfiles`.
 */
class YggdrasilLoginTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun repo() = AccountRepository(
        tempFolder.newFile("accounts-${System.nanoTime()}.json"),
        tokenProtector = NoOpTokenProtector
    )

    @Test
    fun `ely by authenticate payload carries accept_agreement`() {
        val body = repo().yggdrasilRequestBody(
            authType = AuthType.ELY_BY,
            login = "user@ely.by",
            password = "secret",
            clientToken = "ct-1"
        )
        // The repository's Json uses prettyPrint — colons are followed by a space.
        assertTrue(
            "Ely.by rejects authenticate without accept_agreement=true; got: $body",
            body.contains("\"accept_agreement\": true")
        )
        assertTrue(body.contains("\"username\": \"user@ely.by\""))
        assertTrue(body.contains("\"clientToken\": \"ct-1\""))
    }

    @Test
    fun `other yggdrasil servers never receive the agreement field`() {
        val custom = repo().yggdrasilRequestBody(
            authType = AuthType.CUSTOM_AUTHLIB,
            login = "player",
            password = "pw",
            clientToken = "ct-2"
        )
        assertFalse(
            "accept_agreement is an Ely.by-ism — strict servers must not see it",
            custom.contains("accept_agreement")
        )
    }

    @Test
    fun `auth failures surface the server message not just the http code`() {
        val repo = repo()
        // Standard Yggdrasil error body.
        assertEquals(
            "Invalid username or password",
            repo.yggdrasilFailureMessage(
                """{"error":"ForbiddenOperationException","errorMessage":"Invalid username or password"}""",
                403
            )
        )
        // errorMessage preferred over the short error code.
        assertEquals(
            "You must accept the user agreement",
            repo.yggdrasilFailureMessage(
                """{"error":"BadRequest","errorMessage":"You must accept the user agreement"}""",
                400
            )
        )
        // Garbage body still yields a usable message with the status code.
        assertEquals(
            "Auth failed (HTTP 502)",
            repo.yggdrasilFailureMessage("<html>bad gateway</html>", 502)
        )
    }

    @Test
    fun `profile selection prefers selectedProfile and falls back to availableProfiles`() {
        val repo = repo()

        val selected = repo.decodeYggdrasilAuth(
            """{"accessToken":"t1","selectedProfile":{"id":"abc","name":"Steve"}}"""
        )
        assertNotNull(selected)
        assertEquals("Steve", selected!!.selectProfile()?.name)

        // Ely.by-style response without a selection: first available nickname wins.
        val available = repo.decodeYggdrasilAuth(
            """{"accessToken":"t2","availableProfiles":[{"id":"1","name":"Alex"},{"id":"2","name":"Notch"}]}"""
        )
        assertNotNull(available)
        assertEquals("Alex", available!!.selectProfile()?.name)

        val noProfiles = repo.decodeYggdrasilAuth("""{"accessToken":"t3"}""")
        assertNotNull(noProfiles)
        assertNull("No profile must be a clear error, not a crash", noProfiles!!.selectProfile())

        assertNull(repo.decodeYggdrasilAuth("not json at all"))
    }
}
