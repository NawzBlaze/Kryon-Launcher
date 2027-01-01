package com.kryon.launcher

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Connectivity pre-flight for downloads that cost hundreds of megabytes.
 *
 * A raw `UnknownHostException` halfway through a runtime install reads as "the
 * launcher is broken"; checking once before starting lets Kryon say the useful
 * thing instead: downloads need internet, already-installed profiles play offline.
 */
object NetworkAvailability {

    fun hasInternet(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = manager.activeNetwork
        if (active != null && manager.isInternetCapable(active)) return true
        // activeNetwork can be null or not yet validated for a moment while a network comes up.
        return allNetworksInternetCapable(manager)
    }

    fun isMetered(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return manager.isActiveNetworkMetered
    }

    @Suppress("DEPRECATION") // allNetworks is deprecated on API 31+, but it is the only enumeration on API 26-30.
    private fun allNetworksInternetCapable(manager: ConnectivityManager): Boolean =
        manager.allNetworks.any { manager.isInternetCapable(it) }

    private fun ConnectivityManager.isInternetCapable(network: android.net.Network): Boolean {
        val caps = getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
