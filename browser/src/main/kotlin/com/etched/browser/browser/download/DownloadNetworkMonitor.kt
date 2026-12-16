// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadNetworkMonitor, DownloadWifiLock

package com.etched.browser.browser.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager

/** Connectivity state for offline/unmetered waits; callbacks resume waiting transfers. */
class DownloadNetworkMonitor(
    context: Context,
    private val onChanged: (NetworkState) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val connectivity: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onChanged(state())
        }

        override fun onLost(network: Network) {
            onChanged(state())
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            onChanged(state())
        }
    }

    @Volatile private var registered = false

    fun register() {
        if (registered) return
        val cm = connectivity ?: return
        runCatching {
            cm.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                callback,
            )
            registered = true
        }
        // Read the current state synchronously at registration so waits are
        // re-evaluated immediately instead of lingering until the next change.
        if (registered) onChanged(state())
    }

    fun unregister() {
        if (!registered) return
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
        registered = false
    }

    fun state(): NetworkState {
        val cm = connectivity ?: return NetworkState(available = false)
        val network = cm.activeNetwork ?: return NetworkState(available = false)
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkState(available = false)
        // VALIDATED is intentionally not required: it lags or never arrives on
        // some Wi-Fi/VPN setups, which parked every download as OFFLINE at 0 B.
        // An INTERNET-capable active network is enough to attempt a transfer;
        // real failures surface as FAILED/RETRYING with a reason.
        val available = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return NetworkState(available = available, metered = metered)
    }
}

/** Optional Wi-Fi lock, held only for active heavy (segmented) transfers. */
class DownloadWifiLock(context: Context) {
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(WifiManager::class.java)
    private var lock: WifiManager.WifiLock? = null

    fun acquire() {
        if (lock?.isHeld == true) return
        lock = runCatching {
            wifiManager?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "etched:downloads")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    fun release() {
        runCatching { if (lock?.isHeld == true) lock?.release() }
        lock = null
    }
}
