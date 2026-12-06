package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Reconnection watcher for the offline outbox. A NetworkCallback
 * fires [onAvailable] whenever a network with internet appears —
 * including once at registration when the phone is already online,
 * so the queue also flushes on app launch. It needs
 * ACCESS_NETWORK_STATE (a normal permission, no prompt). It only
 * watches while the app process is alive: if the app is fully
 * closed when the connection returns, the flush happens on the next
 * open instead (the Mood and Bathroom screens flush on load too).
 */
class OfflineConnectivity(context: Context) {
    private val manager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun isOnline(): Boolean = runCatching {
        val network = manager?.activeNetwork ?: return@runCatching false
        val caps = manager.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    fun register(onAvailable: () -> Unit) {
        if (callback != null) return
        val connectivityManager = manager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching { onAvailable() }
            }
        }
        try {
            connectivityManager.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                cb,
            )
            callback = cb
        } catch (_: Exception) {
            // Offline sync is a convenience; failing to watch for
            // reconnection must never crash the signed-in app.
            callback = null
        }
    }

    fun unregister() {
        callback?.let { cb -> runCatching { manager?.unregisterNetworkCallback(cb) } }
        callback = null
    }
}
