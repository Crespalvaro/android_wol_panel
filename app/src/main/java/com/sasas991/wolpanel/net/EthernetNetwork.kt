package com.sasas991.wolpanel.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Selects the phone's directly-connected Ethernet network when one is available.
 *
 * We deliberately do not bind the whole process: Wi-Fi remains the default network
 * for unrelated app traffic and internet access. Only WoL and host-probe sockets
 * are bound to the returned Network.
 */
object EthernetNetwork {
    fun get(context: Context): Network? {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return manager.allNetworks.firstOrNull { network ->
            manager.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        }
    }
}
