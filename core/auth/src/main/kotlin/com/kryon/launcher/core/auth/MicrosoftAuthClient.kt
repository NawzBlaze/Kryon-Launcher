package com.kryon.launcher.core.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class MicrosoftDeviceCode(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

data class MicrosoftAuthResult(
    val username: String,
    val uuid: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val skinUrl: String?
)

@Serializable
private data class DeviceCodeResponse(
    @SerialName("user_code") val userCode: String,
    @SerialName("device_code") val deviceCode: String,
    @SerialName("verification_uri") val verificationUri: String = "https://www.microsoft.com/link",
    @SerialName("expires_in") val expiresIn: Int = 900,
    @SerialName("interval") val interval: Int = 5
)

@Serializable
private data class MsaTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)

@Serializable
private data class MinecraftLoginResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 86400
)

@Serializable
private data class MinecraftSkin(
    val url: String? = null,
    val state: String? = null
)

@Serializable
private data class MinecraftProfileResponse(
    val id: String,
    val name: String,
    val skins: List<MinecraftSkin> = emptyList()
)

/**
 * Authenticates a Microsoft account for Minecraft: Java Edition using the OAuth 2.0
 * Device Code Flow (MSA -> Xbox Live -> XSTS -> Minecraft Services -> Profile).
 */
class MicrosoftAuthClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clientId: String = DEFAULT_CLIENT_ID
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun requestDeviceCode(): Result<MicrosoftDeviceCode> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", SCOPE)
                .build()
            val request = Request.Builder()
                .url(DEVICE_CODE_URL)
                .post(form)
                .build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Microsoft sign-in init failed (HTTP ${response.code})")
                }
                val parsed = json.decodeFromString<DeviceCodeResponse>(raw)
                MicrosoftDeviceCode(
                    userCode = parsed.userCode,
                    deviceCode = parsed.deviceCode,
                    verificationUri = parsed.verificationUri,
                    expiresInSeconds = parsed.expiresIn,
                    intervalSeconds = parsed.interval.coerceAtLeast(3)
                )
            }
        }
    }

    suspend fun pollAndAuthenticate(
        deviceCode: MicrosoftDeviceCode,
        isCancelled: () -> Boolean = { false }
    ): Result<MicrosoftAuthResult> = withContext(Dispatchers.IO) {
        runCatching {
            val deadlineMs = System.currentTimeMillis() + deviceCode.expiresInSeconds * 1000L
            var intervalMs = deviceCode.intervalSeconds * 1000L
            var msaToken: MsaTokenResponse? = null

            while (System.currentTimeMillis() < deadlineMs) {
                if (isCancelled()) error("Sign-in cancelled.")
                delay(intervalMs)
                if (isCancelled()) error("Sign-in cancelled.")

                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .add("device_code", deviceCode.deviceCode)
                    .build()
                val request = Request.Builder()
                    .url(TOKEN_URL)
                    .post(form)
                    .build()
                val body = httpClient.newCall(request).execute().use { resp ->
                    resp.body?.string().orEmpty()
                }
                val parsed = json.decodeFromString<MsaTokenResponse>(body)
                if (!parsed.accessToken.isNullOrBlank()) {
                    msaToken = parsed
                    break
                }
                when (parsed.error) {
                    "authorization_pending" -> continue
                    "slow_down" -> intervalMs += 2000L
                    "expired_token" -> error("Sign-in code expired. Try again.")
                    "authorization_declined" -> error("Microsoft sign-in was declined.")
                    else -> error(parsed.errorDescription ?: parsed.error ?: "Microsoft sign-in failed.")
                }
            }

            val token = msaToken ?: error("Sign-in timed out. Try again.")
            val accessToken = token.accessToken?.takeIf { it.isNotBlank() }
                ?: error("Microsoft sign-in returned no access token. Try again.")
            authenticateFromMsaAccessToken(
                msaAccessToken = accessToken,
                msaRefreshToken = token.refreshToken.orEmpty()
            )
        }
    }

    suspend fun refreshAndAuthenticate(refreshToken: String): Result<MicrosoftAuthResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(refreshToken.isNotBlank()) { "Missing Microsoft refresh token." }
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .add("scope", SCOPE)
                .build()
            val request = Request.Builder()
                .url(TOKEN_URL)
                .post(form)
                .build()
            val parsed = httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Microsoft token refresh failed (HTTP ${resp.code})")
                }
                json.decodeFromString<MsaTokenResponse>(raw)
            }
            val access = parsed.accessToken ?: error("Microsoft refresh returned no access token.")
            authenticateFromMsaAccessToken(
                msaAccessToken = access,
                msaRefreshToken = parsed.refreshToken ?: refreshToken
            )
        }
    }

    private fun authenticateFromMsaAccessToken(
        msaAccessToken: String,
        msaRefreshToken: String
    ): MicrosoftAuthResult {
        val (xblToken, userHash) = authenticateXboxLive(msaAccessToken)
        val xstsToken = authenticateXsts(xblToken)
        val (mcToken, expiresInSec) = loginMinecraftWithXbox(userHash, xstsToken)
        val profile = fetchMinecraftProfile(mcToken)
        val activeSkin = profile.skins.firstOrNull { it.state == "ACTIVE" }?.url
            ?: profile.skins.firstOrNull()?.url
        return MicrosoftAuthResult(
            username = profile.name,
            uuid = AccountRepository.formatUuid(profile.id),
            accessToken = mcToken,
            refreshToken = msaRefreshToken,
            expiresAtEpochMs = System.currentTimeMillis() + expiresInSec * 1000L,
            skinUrl = activeSkin
        )
    }

    private fun authenticateXboxLive(msaAccessToken: String): Pair<String, String> {
        val payload = """
            {
              "Properties": {
                "AuthMethod": "RPS",
                "SiteName": "user.auth.xboxlive.com",
                "RpsTicket": "d=$msaAccessToken"
              },
              "RelyingParty": "http://auth.xboxlive.com",
              "TokenType": "JWT"
            }
        """.trimIndent()
        val request = Request.Builder()
            .url(XBL_URL)
            .post(payload.toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Xbox Live auth failed (HTTP ${resp.code})")
            val root = json.decodeFromString<JsonObject>(raw)
            val token = root["Token"]?.jsonPrimitive?.content ?: error("Missing Xbox Live token")
            val uhs = root["DisplayClaims"]?.jsonObject?.get("xui")?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("uhs")?.jsonPrimitive?.content
                ?: error("Missing Xbox user hash")
            return token to uhs
        }
    }

    private fun authenticateXsts(xblToken: String): String {
        val payload = """
            {
              "Properties": {
                "SandboxId": "RETAIL",
                "UserTokens": ["$xblToken"]
              },
              "RelyingParty": "rp://api.minecraftservices.com/",
              "TokenType": "JWT"
            }
        """.trimIndent()
        val request = Request.Builder()
            .url(XSTS_URL)
            .post(payload.toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val xerr = runCatching {
                    json.decodeFromString<JsonObject>(raw)["XErr"]?.jsonPrimitive?.content
                }.getOrNull()
                val msg = when (xerr) {
                    "2148916233" -> "This Microsoft account has no Xbox profile. Sign into xbox.com once first."
                    "2148916238" -> "This is a child Microsoft account and must be added to a Family by an adult."
                    else -> "Xbox XSTS auth failed (HTTP ${resp.code})"
                }
                error(msg)
            }
            val root = json.decodeFromString<JsonObject>(raw)
            return root["Token"]?.jsonPrimitive?.content ?: error("Missing XSTS token")
        }
    }

    private fun loginMinecraftWithXbox(userHash: String, xstsToken: String): Pair<String, Long> {
        val payload = """{"identityToken":"XBL3.0 x=$userHash;$xstsToken"}"""
        val request = Request.Builder()
            .url(MC_LOGIN_URL)
            .post(payload.toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Minecraft Services login failed (HTTP ${resp.code})")
            val parsed = json.decodeFromString<MinecraftLoginResponse>(raw)
            return parsed.accessToken to parsed.expiresIn
        }
    }

    private fun fetchMinecraftProfile(mcAccessToken: String): MinecraftProfileResponse {
        val request = Request.Builder()
            .url(MC_PROFILE_URL)
            .get()
            .header("Authorization", "Bearer $mcAccessToken")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 404) {
                error("This Microsoft account does not own Minecraft: Java Edition.")
            }
            if (!resp.isSuccessful) error("Failed to load Minecraft profile (HTTP ${resp.code})")
            return json.decodeFromString(raw)
        }
    }

    companion object {
        private const val DEFAULT_CLIENT_ID = "c36a9fb6-4f2a-41ff-90bd-ae7cc92031eb"
        private const val SCOPE = "XboxLive.signin offline_access"
        private const val DEVICE_CODE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        private const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
        private const val XBL_URL = "https://user.auth.xboxlive.com/user/authenticate"
        private const val XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize"
        private const val MC_LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox"
        private const val MC_PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
