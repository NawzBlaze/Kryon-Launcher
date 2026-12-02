package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
private data class YggdrasilAuthRequest(
    val username: String,
    val password: String,
    val clientToken: String,
    val requestUser: Boolean = true
)

@Serializable
private data class YggdrasilProfile(
    val id: String,
    val name: String
)

@Serializable
private data class YggdrasilAuthResponse(
    val accessToken: String,
    val selectedProfile: YggdrasilProfile? = null
)

class AccountRepository(
    private val storageFile: File,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun loadAccounts(): List<Account> {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<Account>>(storageFile.readText())
        }.getOrDefault(emptyList())
    }

    fun saveAccounts(accounts: List<Account>) {
        storageFile.parentFile?.mkdirs()
        storageFile.writeText(json.encodeToString(accounts))
    }

    fun addOfflineAccount(username: String): Account {
        val cleanName = username.trim().ifEmpty { "Player" }
        val account = Account(
            id = UUID.randomUUID().toString(),
            username = cleanName,
            uuid = offlineUuid(cleanName),
            authType = AuthType.OFFLINE,
            useAuthlibInjector = false,
            isSelected = true
        )
        upsertAndSelect(account)
        return account
    }

    suspend fun authenticateYggdrasil(
        authType: AuthType,
        authServerBaseUrl: String,
        login: String,
        password: String
    ): Result<Account> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = authServerBaseUrl.trimEnd('/') + "/auth/authenticate"
            val payload = YggdrasilAuthRequest(
                username = login.trim(),
                password = password,
                clientToken = UUID.randomUUID().toString()
            )
            val body = json.encodeToString(payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(endpoint)
                .post(body)
                .header("User-Agent", "KryonLauncher/0.1.0")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Auth failed (${response.code}): ${raw.take(200)}")
                }
                val parsed = json.decodeFromString<YggdrasilAuthResponse>(raw)
                val profile = parsed.selectedProfile
                    ?: error("No Minecraft profile returned by auth server.")

                val account = Account(
                    id = UUID.randomUUID().toString(),
                    username = profile.name,
                    uuid = formatUuid(profile.id),
                    authType = authType,
                    accessToken = parsed.accessToken,
                    authServerUrl = authServerBaseUrl.trimEnd('/'),
                    skinUrl = if (authType == AuthType.ELY_BY) {
                        "https://skinsystem.ely.by/skins/${profile.name}.png"
                    } else null,
                    useAuthlibInjector = true,
                    isSelected = true
                )
                upsertAndSelect(account)
                account
            }
        }
    }

    fun addQuickElyByProfile(username: String): Account {
        val cleanName = username.trim().ifEmpty { "ElyPlayer" }
        val account = Account(
            id = UUID.randomUUID().toString(),
            username = cleanName,
            uuid = offlineUuid(cleanName),
            authType = AuthType.ELY_BY,
            authServerUrl = ELY_BY_AUTH_URL,
            skinUrl = "https://skinsystem.ely.by/skins/$cleanName.png",
            useAuthlibInjector = true,
            isSelected = true
        )
        upsertAndSelect(account)
        return account
    }

    fun selectAccount(accountId: String): List<Account> {
        val updated = loadAccounts().map { it.copy(isSelected = it.id == accountId) }
        saveAccounts(updated)
        return updated
    }

    fun removeAccount(accountId: String): List<Account> {
        val remaining = loadAccounts().filterNot { it.id == accountId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isSelected }) {
            remaining.mapIndexed { idx, acc -> acc.copy(isSelected = idx == 0) }
        } else remaining
        saveAccounts(normalized)
        return normalized
    }

    private fun upsertAndSelect(newAccount: Account) {
        val existing = loadAccounts()
            .filterNot { it.username.equals(newAccount.username, ignoreCase = true) && it.authType == newAccount.authType }
            .map { it.copy(isSelected = false) }
        saveAccounts(existing + newAccount)
    }

    companion object {
        const val ELY_BY_AUTH_URL = "https://authserver.ely.by"

        fun offlineUuid(username: String): String {
            return UUID.nameUUIDFromBytes("OfflinePlayer:$username".toByteArray(StandardCharsets.UTF_8)).toString()
        }

        fun formatUuid(rawId: String): String {
            val clean = rawId.replace("-", "")
            if (clean.length != 32) return rawId
            return "${clean.substring(0, 8)}-${clean.substring(8, 12)}-${clean.substring(12, 16)}-${clean.substring(16, 20)}-${clean.substring(20, 32)}"
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
