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
        val repo = AccountRepository(tempFolder.newFile("accounts.json"))
        val account = repo.addQuickElyByProfile("KryonTester")

        val agentArg = AuthlibJvmConfigurator.buildJavaAgentArg(account, "/data/authlib-injector.jar")
        assertEquals("-javaagent:/data/authlib-injector.jar=ely.by", agentArg)
        assertEquals(AuthType.ELY_BY, account.authType)
    }

    @Test
    fun `offline account does not emit authlib agent`() {
        val repo = AccountRepository(tempFolder.newFile("accounts.json"))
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
}
