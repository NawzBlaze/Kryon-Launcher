package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AtomicFileWriter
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

interface TokenProtector {
    fun isProtected(stored: String): Boolean
    fun protect(plaintext: String): String
    fun unprotect(stored: String): String?
}

object NoOpTokenProtector : TokenProtector {
    override fun isProtected(stored: String): Boolean = true
    override fun protect(plaintext: String): String = plaintext
    override fun unprotect(stored: String): String = stored
}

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
    private val httpClient: OkHttpClient = defaultHttpClient(),
    /**
     * KRY-S7: the token protector is a required parameter. How tokens are stored at rest
     * is a security decision that callers must make explicitly (Android production:
     * [com.kryon.launcher.AndroidKeystoreTokenProtector]; unit tests: an explicit
     * [NoOpTokenProtector]). There is deliberately no silent plaintext default.
     */
    private val tokenProtector: TokenProtector
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    @Volatile
    var lastLoadWarning: String? = null
        private set
    private val preservedProtectedTokens = mutableMapOf<String, String>()

    @Synchronized
    fun loadAccounts(): List<Account> {
        lastLoadWarning = null
        if (!storageFile.exists()) return emptyList()
        val rawContent = runCatching { storageFile.readText() }.getOrElse { err ->
            lastLoadWarning = "Could not read accounts file: ${err.message}"
            return emptyList()
        }
        val stored = runCatching {
            json.decodeFromString<List<Account>>(rawContent)
        }.getOrElse {
            // KR-07: Preserve corrupt file with timestamped backup instead of wiping it.
            val backup = File(storageFile.parentFile, "${storageFile.name}.corrupt-${System.currentTimeMillis()}")
            runCatching { AtomicFileWriter.moveReplacing(storageFile, backup) }
            lastLoadWarning = "Saved accounts file was corrupted and backed up to ${backup.name}."
            return emptyList()
        }

        var needsMigrationSave = false
        val decrypted = stored.map { acc ->
            val rawToken = acc.accessToken
            if (rawToken.isBlank()) {
                acc
            } else if (!tokenProtector.isProtected(rawToken)) {
                // Legacy plaintext token: preserve in memory and migrate to encrypted storage
                needsMigrationSave = true
                acc
            } else {
                val plain = tokenProtector.unprotect(rawToken)
                if (plain == null) {
                    // KR-08: Preserve encrypted blob in memory so subsequent saveAccounts() calls
                    // do not overwrite it while Keystore is transiently unavailable.
                    preservedProtectedTokens[acc.id] = rawToken
                    acc.copy(accessToken = "", needsReauthentication = true)
                } else {
                    preservedProtectedTokens.remove(acc.id)
                    acc.copy(accessToken = plain)
                }
            }
        }

        if (needsMigrationSave) {
            // Only rewrite when migrating legacy plaintext tokens to encrypted form.
            saveAccounts(decrypted)
        }
        return decrypted
    }

    @Synchronized
    fun saveAccounts(accounts: List<Account>) {
        val protectedAccounts = accounts.map { acc ->
            if (acc.accessToken.isBlank()) {
                val preserved = if (acc.needsReauthentication) preservedProtectedTokens[acc.id] else null
                if (preserved != null) acc.copy(accessToken = preserved, needsReauthentication = false) else acc
            } else {
                preservedProtectedTokens.remove(acc.id)
                val enc = if (tokenProtector.isProtected(acc.accessToken)) {
                    acc.accessToken
                } else {
                    tokenProtector.protect(acc.accessToken)
                }
                acc.copy(accessToken = enc)
            }
        }
        AtomicFileWriter.writeText(storageFile, json.encodeToString(protectedAccounts), fsync = true)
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

    /**
     * Best-effort session check against the account's auth server before launch.
     * Returns false only when the server explicitly rejects the token (HTTP 401 or 403,
     * KRY-S5), so a flaky network never blocks an otherwise valid launch. A rejection
     * also persists `needsReauthentication` on the stored account so the accounts UI
     * can surface the stale session immediately.
     */
    suspend fun validateSession(account: Account): Boolean = withContext(Dispatchers.IO) {
        val base = account.authServerUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: return@withContext true
        if (account.accessToken.isBlank()) return@withContext false
        runCatching {
            val payload = """{"accessToken":"${account.accessToken}"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("$base/auth/validate")
                .post(payload)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    401, 403 -> {
                        // KRY-S5: the server rejected this session - mark the stored account
                        // so the user sees the stale state even before the next launch.
                        markSessionInvalid(account.id)
                        false
                    }
                    else -> true
                }
            }
        }.getOrDefault(true)
    }

    /**
     * KRY-S5: persists the stale-session state for [accountId]. Token decryption already
     * preserves the encrypted blob via [preservedProtectedTokens] (KR-08), so clearing
     * the plaintext token here keeps the stored ciphertext recoverable while
     * `needsReauthentication=true` drives the sign-in-again UI.
     */
    @Synchronized
    fun markSessionInvalid(accountId: String) {
        val updated = loadAccounts().map { acc ->
            if (acc.id == accountId) acc.copy(needsReauthentication = true, accessToken = "") else acc
        }
        saveAccounts(updated)
    }

    suspend fun authenticateYggdrasil(
        authType: AuthType,
        authServerBaseUrl: String,
        login: String,
        password: String
    ): Result<Account> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = authServerBaseUrl.trim().trimEnd('/')
            // Credentials go over the wire here: never allow plaintext HTTP for the
            // auth server, even when the user typed a custom authlib URL.
            require(baseUrl.startsWith("https://")) {
                "Authentication server must use HTTPS: $baseUrl"
            }
            val endpoint = "$baseUrl/auth/authenticate"
            val clientToken = UUID.randomUUID().toString()
            val payload = YggdrasilAuthRequest(
                username = login.trim(),
                password = password,
                clientToken = clientToken
            )
            val body = json.encodeToString(payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(endpoint)
                .post(body)
                .header("User-Agent", USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(
                        when (response.code) {
                            401 -> "Auth failed (HTTP 401): wrong username or password."
                            403 -> "Auth failed (HTTP 403): the auth server rejected this account."
                            else -> "Auth failed (HTTP ${response.code})"
                        }
                    )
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
                    // KRY-S5: persist the client token with the account for session continuity.
                    clientToken = clientToken,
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

    /** KRY-C23: whole select mutation is atomic; concurrent select/remove calls cannot lose updates. */
    @Synchronized
    fun selectAccount(accountId: String): List<Account> {
        val updated = loadAccounts().map { it.copy(isSelected = it.id == accountId) }
        saveAccounts(updated)
        return updated
    }

    /** KRY-C23: whole remove mutation is atomic; concurrent select/remove calls cannot lose updates. */
    @Synchronized
    fun removeAccount(accountId: String): List<Account> {
        val remaining = loadAccounts().filterNot { it.id == accountId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isSelected }) {
            remaining.mapIndexed { idx, acc -> acc.copy(isSelected = idx == 0) }
        } else remaining
        saveAccounts(normalized)
        return normalized
    }

    /** KRY-C23: upsert-then-select runs as one atomic read-modify-write. */
    @Synchronized
    private fun upsertAndSelect(newAccount: Account) {
        val existing = loadAccounts()
            .filterNot { it.username.equals(newAccount.username, ignoreCase = true) && it.authType == newAccount.authType }
            .map { it.copy(isSelected = false) }
        saveAccounts(existing + newAccount)
    }

    companion object {
        const val ELY_BY_AUTH_URL = "https://authserver.ely.by"
        private const val USER_AGENT = "KryonLauncher/0.6.11"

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
