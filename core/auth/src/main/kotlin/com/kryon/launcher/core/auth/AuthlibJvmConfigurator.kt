package com.kryon.launcher.core.auth

import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType

object AuthlibJvmConfigurator {

    const val AUTHLIB_INJECTOR_DOWNLOAD_URL =
        "https://github.com/yushijinhun/authlib-injector/releases/download/v1.2.8/authlib-injector-1.2.8.jar"

    fun buildJavaAgentArg(account: Account, authlibInjectorJarPath: String): String? {
        if (!account.useAuthlibInjector) return null
        val targetServer = when (account.authType) {
            AuthType.ELY_BY -> "ely.by"
            AuthType.CUSTOM_AUTHLIB -> account.authServerUrl?.takeIf { it.isNotBlank() } ?: return null
            else -> return null
        }
        return "-javaagent:$authlibInjectorJarPath=$targetServer"
    }
}
