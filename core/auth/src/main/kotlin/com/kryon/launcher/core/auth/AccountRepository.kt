package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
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
    val requestUser: Boolean = true,
    /**
     * Ely.by requires explicit ToS acceptance on `/auth/authenticate`; other
     * Yggdrasil servers get null so the field is omitted entirely (encodeDefaults
     * is off — only a non-null value different from the default is written).
     */
    @SerialName("accept_agreement") val acceptAgreement: Boolean? = null
)

@Serializable
internal data class YggdrasilProfile(
    val id: String,
    val name: String
)

@Serializable
internal data class YggdrasilAuthResponse(
    val accessToken: String,
    val selectedProfile: YggdrasilProfile? = null,
    /** Fallback: some Yggdrasil servers only return the list, not the selection. */
    val availableProfiles: List<YggdrasilProfile> = emptyList()
) {
    /** Preferred profile: explicit selection, else the first available nickname. */
    fun selectProfile(): YggdrasilProfile? = selectedProfile ?: availableProfiles.firstOrNull()
}

@Serializable
internal data class YggdrasilAuthError(
    val error: String? = null,
    val errorMessage: String? = null
)

class AccountRepository(
    private val storageFile: File,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val tokenProtector: TokenProtector = NoOpTokenProtector,
    private val microsoftAuthClient: MicrosoftAuthClient = MicrosoftAuthClient(httpClient)
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    @Volatile
    var lastLoadWarning: String? = null
        private set
    private val preservedProtectedTokens = mutableMapOf<String, String>()
    private val preservedProtectedRefreshTokens = mutableMapOf<String, String>()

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
            val rawRefresh = acc.refreshToken
            var updated = acc

            if (rawToken.isNotBlank()) {
                if (!tokenProtector.isProtected(rawToken)) {
                    needsMigrationSave = true
                } else {
                    val plain = tokenProtector.unprotect(rawToken)
                    if (plain == null) {
                        preservedProtectedTokens[acc.id] = rawToken
                        updated = updated.copy(accessToken = "", needsReauthentication = true)
                    } else {
                        preservedProtectedTokens.remove(acc.id)
                        updated = updated.copy(accessToken = plain)
                    }
                }
            }

            if (rawRefresh.isNotBlank()) {
                if (!tokenProtector.isProtected(rawRefresh)) {
                    needsMigrationSave = true
                } else {
                    val plainRefresh = tokenProtector.unprotect(rawRefresh)
                    if (plainRefresh == null) {
                        preservedProtectedRefreshTokens[acc.id] = rawRefresh
                        updated = updated.copy(refreshToken = "", needsReauthentication = true)
                    } else {
                        preservedProtectedRefreshTokens.remove(acc.id)
                        updated = updated.copy(refreshToken = plainRefresh)
                    }
                }
            }

            updated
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
            var updated = acc
            if (acc.accessToken.isBlank()) {
                val preserved = if (acc.needsReauthentication) preservedProtectedTokens[acc.id] else null
                if (preserved != null) {
                    updated = updated.copy(accessToken = preserved, needsReauthentication = false)
                }
            } else {
                preservedProtectedTokens.remove(acc.id)
                val enc = if (tokenProtector.isProtected(acc.accessToken)) {
                    acc.accessToken
                } else {
                    tokenProtector.protect(acc.accessToken)
                }
                updated = updated.copy(accessToken = enc)
            }

            if (acc.refreshToken.isBlank()) {
                val preservedRefresh = if (acc.needsReauthentication) preservedProtectedRefreshTokens[acc.id] else null
                if (preservedRefresh != null) {
                    updated = updated.copy(refreshToken = preservedRefresh, needsReauthentication = false)
                }
            } else {
                preservedProtectedRefreshTokens.remove(acc.id)
                val encRefresh = if (tokenProtector.isProtected(acc.refreshToken)) {
                    acc.refreshToken
                } else {
                    tokenProtector.protect(acc.refreshToken)
                }
                updated = updated.copy(refreshToken = encRefresh)
            }

            updated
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
     * For Microsoft accounts, automatically refreshes the token if expired or expiring soon.
     */
    suspend fun validateSession(account: Account): Boolean = withContext(Dispatchers.IO) {
        if (account.authType == AuthType.MICROSOFT) {
            if (account.accessToken.isBlank()) return@withContext false
            val expiringSoon = TokenExpiry.isExpiringSoon(account.expiresAtEpochMs)
            if (!expiringSoon) return@withContext true
            if (account.refreshToken.isBlank()) return@withContext false
            val refreshed = microsoftAuthClient.refreshAndAuthenticate(account.refreshToken)
            return@withContext refreshed.fold(
                onSuccess = { res ->
                    val updated = account.copy(
                        username = res.username,
                        uuid = res.uuid,
                        accessToken = res.accessToken,
                        refreshToken = res.refreshToken,
                        expiresAtEpochMs = res.expiresAtEpochMs,
                        skinUrl = res.skinUrl ?: account.skinUrl,
                        needsReauthentication = false
                    )
                    upsertAndSelect(updated)
                    true
                },
                onFailure = { false }
            )
        }

        val base = account.authServerUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: return@withContext true
        if (account.accessToken.isBlank()) return@withContext false
        runCatching {
            val payload = """{"accessToken":"${account.accessToken}"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("$base/auth/validate")
                .post(payload)
                .header("User-Agent", KryonVersion.USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                response.code != 403
            }
        }.getOrDefault(true)
    }

    suspend fun requestMicrosoftDeviceCode(): Result<MicrosoftDeviceCode> =
        microsoftAuthClient.requestDeviceCode()

    suspend fun completeMicrosoftDeviceCode(
        deviceCode: MicrosoftDeviceCode,
        isCancelled: () -> Boolean = { false }
    ): Result<Account> = withContext(Dispatchers.IO) {
        microsoftAuthClient.pollAndAuthenticate(deviceCode, isCancelled).map { res ->
            val account = Account(
                id = UUID.randomUUID().toString(),
                username = res.username,
                uuid = res.uuid,
                authType = AuthType.MICROSOFT,
                accessToken = res.accessToken,
                refreshToken = res.refreshToken,
                expiresAtEpochMs = res.expiresAtEpochMs,
                skinUrl = res.skinUrl,
                useAuthlibInjector = false,
                isSelected = true,
                needsReauthentication = false
            )
            upsertAndSelect(account)
            account
        }
    }

    /**
     * Wire payload for `/auth/authenticate`. Ely.by needs `accept_agreement=true`
     * (without it their API rejects the login before checking credentials);
     * other Yggdrasil servers receive no such field.
     */
    internal fun yggdrasilRequestBody(
        authType: AuthType,
        login: String,
        password: String,
        clientToken: String
    ): String = json.encodeToString(
        YggdrasilAuthRequest(
            username = login.trim(),
            password = password,
            clientToken = clientToken,
            acceptAgreement = if (authType == AuthType.ELY_BY) true else null
        )
    )

    /**
     * Yggdrasil errors are JSON bodies (`{"error":…,"errorMessage":…}`) — the
     * server's own text ("Invalid credentials", agreement required, …) is what
     * the user needs; the HTTP code alone hides the real reason.
     */
    internal fun yggdrasilFailureMessage(rawBody: String, httpCode: Int): String {
        val server = runCatching { json.decodeFromString<YggdrasilAuthError>(rawBody) }.getOrNull()
        val message = server?.errorMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: server?.error?.trim()?.takeIf { it.isNotEmpty() }
        return message ?: "Auth failed (HTTP $httpCode)"
    }

    internal fun decodeYggdrasilAuth(rawBody: String): YggdrasilAuthResponse? =
        runCatching { json.decodeFromString<YggdrasilAuthResponse>(rawBody) }.getOrNull()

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
            val body = yggdrasilRequestBody(
                authType = authType,
                login = login,
                password = password,
                clientToken = UUID.randomUUID().toString()
            ).toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(endpoint)
                .post(body)
                .header("User-Agent", KryonVersion.USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(yggdrasilFailureMessage(raw, response.code))
                }
                val parsed = decodeYggdrasilAuth(raw)
                    ?: error("Auth server sent an unreadable response — try again.")
                val profile = parsed.selectProfile()
                    ?: error(
                        if (authType == AuthType.ELY_BY) {
                            "No Minecraft profile on this Ely.by account — " +
                                "pick a nickname on ely.by first, then sign in again."
                        } else {
                            "No Minecraft profile returned by auth server."
                        }
                    )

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

    @Synchronized
    fun selectAccount(accountId: String): List<Account> {
        val updated = loadAccounts().map { it.copy(isSelected = it.id == accountId) }
        saveAccounts(updated)
        return updated
    }

    @Synchronized
    fun markSessionInvalid(accountId: String): List<Account> {
        preservedProtectedTokens.remove(accountId)
        preservedProtectedRefreshTokens.remove(accountId)
        val updated = loadAccounts().map { acc ->
            if (acc.id == accountId) {
                acc.copy(accessToken = "", refreshToken = "", needsReauthentication = true)
            } else acc
        }
        saveAccounts(updated)
        return updated
    }

    @Synchronized
    fun removeAccount(accountId: String): List<Account> {
        val remaining = loadAccounts().filterNot { it.id == accountId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isSelected }) {
            remaining.mapIndexed { idx, acc -> acc.copy(isSelected = idx == 0) }
        } else remaining
        saveAccounts(normalized)
        return normalized
    }

    @Synchronized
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
