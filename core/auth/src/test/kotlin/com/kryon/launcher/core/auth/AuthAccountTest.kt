package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AuthAccountTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `offline uuid matches standard Mojang offline format`() {
        val uuid = AccountRepository.offlineUuid("Steve")
        assertEquals(36, uuid.length)
        assertTrue(uuid.contains("-"))
    }

    @Test
    fun `ely by account builds automatic authlib injector flag`() {
        val repo = AccountRepository(tempFolder.newFile("accounts.json"), tokenProtector = NoOpTokenProtector)
        val account = repo.addQuickElyByProfile("KryonTester")

        val agentArg = AuthlibJvmConfigurator.buildJavaAgentArg(account, "/data/authlib-injector.jar")
        // Full injector API URL: the bare "ely.by" host resolves to the public site
        // (no /api/authlib-injector), which broke in-game sessions for accounts that
        // otherwise showed as connected.
        assertEquals(
            "-javaagent:/data/authlib-injector.jar=https://authserver.ely.by/api/authlib-injector",
            agentArg
        )
        assertEquals(AuthType.ELY_BY, account.authType)
    }

    @Test
    fun `offline account does not emit authlib agent`() {
        val repo = AccountRepository(tempFolder.newFile("accounts.json"), tokenProtector = NoOpTokenProtector)
        val account = repo.addOfflineAccount("PotatoPlayer")

        assertNull(AuthlibJvmConfigurator.buildJavaAgentArg(account, "/data/authlib-injector.jar"))
    }

    @Test
    fun `migrates legacy plaintext tokens to protected storage without losing accounts`() {
        val file = tempFolder.newFile("legacy_accounts.json")
        val legacy = listOf(
            Account(
                id = "1",
                username = "LegacyUser",
                uuid = "00000000-0000-0000-0000-000000000001",
                authType = AuthType.ELY_BY,
                accessToken = "raw-secret-token-123",
                isSelected = true
            )
        )
        file.writeText(Json.encodeToString(legacy))

        val fakeProtector = object : TokenProtector {
            override fun isProtected(stored: String): Boolean = stored.startsWith("enc:")
            override fun protect(plaintext: String): String = "enc:${plaintext.reversed()}"
            override fun unprotect(stored: String): String = stored.removePrefix("enc:").reversed()
        }

        val repo = AccountRepository(file, tokenProtector = fakeProtector)
        val loaded = repo.loadAccounts()
        assertEquals(1, loaded.size)
        assertEquals("raw-secret-token-123", loaded.first().accessToken)

        val onDisk = file.readText()
        assertFalse(onDisk.contains("raw-secret-token-123"))
        assertTrue(onDisk.contains("enc:"))
    }

    @Test
    fun `undecryptable session clears the token and asks for a fresh sign-in`() {
        val file = tempFolder.newFile("broken_session.json")
        val stored = listOf(
            Account(
                id = "2",
                username = "DeadSession",
                uuid = "00000000-0000-0000-0000-000000000002",
                authType = AuthType.ELY_BY,
                accessToken = "enc:v1:not-decryptable",
                isSelected = true
            )
        )
        file.writeText(Json.encodeToString(stored))

        val failingProtector = object : TokenProtector {
            override fun isProtected(stored: String) = stored.startsWith("enc:")
            override fun protect(plaintext: String) = "enc:ok:$plaintext"
            override fun unprotect(stored: String): String? = null
        }
        val repo = AccountRepository(file, tokenProtector = failingProtector)
        val accounts = repo.loadAccounts()

        assertEquals(1, accounts.size)
        assertTrue(accounts[0].needsReauthentication)
        assertTrue(accounts[0].accessToken.isBlank())
        // The failure must survive the immediate migration save, not be re-read as a healthy account.
        val reloaded = repo.loadAccounts()
        assertTrue(reloaded[0].needsReauthentication)
        assertTrue(reloaded[0].accessToken.isBlank())
    }

    @Test
    fun `missing session marking is persisted and offline accounts stay usable`() {
        val repo = AccountRepository(tempFolder.newFile("mixed_accounts.json"), tokenProtector = NoOpTokenProtector)
        val offline = repo.addOfflineAccount("LanPlayer")
        assertFalse(offline.needsReauthentication)
        assertTrue(repo.loadAccounts().any { it.username == "LanPlayer" && !it.needsReauthentication })
    }

    @Test
    fun `markSessionInvalid persists the stale-session flag and keeps other accounts intact`() {
        val repo = AccountRepository(tempFolder.newFile("session_flag.json"), tokenProtector = NoOpTokenProtector)
        val stale = repo.addQuickElyByProfile("StaleUser")
        val healthy = repo.addOfflineAccount("HealthyUser")

        repo.markSessionInvalid(stale.id)

        val reloaded = repo.loadAccounts()
        val marked = reloaded.first { it.id == stale.id }
        assertTrue(marked.needsReauthentication)
        assertTrue(marked.accessToken.isBlank())
        val untouched = reloaded.first { it.id == healthy.id }
        assertFalse(untouched.needsReauthentication)
        // The flag must survive another save/load round trip.
        repo.selectAccount(healthy.id)
        assertTrue(repo.loadAccounts().first { it.id == stale.id }.needsReauthentication)
    }
}
