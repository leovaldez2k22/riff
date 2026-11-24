package com.musicglass.personal

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Whether the default network is metered, kept current by the system (4.6.2). Readable from any thread without a
 * binder call: a stream lookup used to ask `ConnectivityManager` each time, on main and on the playback looper.
 * Unknown counts as metered, as `isActiveNetworkMetered != false` did.
 */
internal object MeteredNetwork {
    @Volatile var metered = true; private set
    @Volatile private var started = false
    /** The default network whose capabilities are the state below; a loss of any other one says nothing about it. */
    @Volatile private var current: Network? = null

    internal val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            current = network
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }

        /**
         * A mobile-to-Wi-Fi handover can announce Wi-Fi's capabilities before mobile is lost. Treating every loss as
         * "no network" left the whole Wi-Fi session on metered quality, cache and prefetch policy, so only losing the
         * network whose capabilities are current counts.
         */
        override fun onLost(network: Network) {
            if (current != null && network != current) return
            current = null
            metered = true
        }
    }

    /** Once per process, off main: one binder call to read the current state, then the callback keeps it. */
    fun start(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
            metered = manager.isActiveNetworkMetered
            runCatching { manager.registerDefaultNetworkCallback(callback) }
        }
    }

    /** The current state, starting the watch first if nothing has yet (one binder call, once per process). */
    fun metered(context: Context): Boolean { start(context); return metered }

    internal fun setForTest(value: Boolean?) { if (value == null) { started = false; metered = true } else { started = true; metered = value } }
}
