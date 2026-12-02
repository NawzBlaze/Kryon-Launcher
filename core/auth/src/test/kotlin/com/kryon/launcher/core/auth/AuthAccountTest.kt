package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.AuthType
import org.junit.Assert.assertEquals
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
}
