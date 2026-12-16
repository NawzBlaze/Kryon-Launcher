package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AuthType(val displayName: String) {
    OFFLINE("Offline"),
    ELY_BY("Ely.by"),
    CUSTOM_AUTHLIB("Custom Authlib"),
    MICROSOFT("Microsoft")
}

@Serializable
enum class SkinModel(val apiValue: String, val displayName: String) {
    CLASSIC("default", "Classic (Steve 4px)"),
    SLIM("slim", "Slim (Alex 3px)")
}

@Serializable
data class SkinProfile(
    val id: String,
    val name: String,
    val model: SkinModel = SkinModel.CLASSIC,
    val localFilePath: String? = null,
    val remoteUrl: String? = null,
    val elyByUsername: String? = null,
    val isActive: Boolean = false
)

@Serializable
data class Account(
    val id: String,
    val username: String,
    val uuid: String,
    val authType: AuthType,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtEpochMs: Long = 0L,
    val authServerUrl: String? = null,
    val skinUrl: String? = null,
    val skinModel: SkinModel = SkinModel.CLASSIC,
    val useAuthlibInjector: Boolean = authType == AuthType.ELY_BY || authType == AuthType.CUSTOM_AUTHLIB,
    val isSelected: Boolean = false,
    /** True when the stored session could not be decrypted and the player must sign in again. */
    val needsReauthentication: Boolean = false
)
