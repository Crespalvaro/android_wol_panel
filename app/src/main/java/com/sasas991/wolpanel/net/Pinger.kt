package com.sasas991.wolpanel.net

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Probes whether a host is reachable.
 *
 * Android can rarely send raw ICMP without root, so [InetAddress.isReachable] is unreliable.
 * When a TCP probe port is configured, the socket is explicitly bound to Ethernet when
 * available, matching the network used by [WakeOnLan].
 */
object Pinger {

    private const val TIMEOUT_MS = 1500

    /** Returns true if [host] looks online. [pingPort] of 0 uses the legacy reachability check. */
    suspend fun isOnline(context: Context, host: String, pingPort: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (host.isBlank()) return@withContext false

            if (pingPort > 0 && tcpReachable(context, host, pingPort)) return@withContext true

            runCatching {
                InetAddress.getByName(host).isReachable(TIMEOUT_MS)
            }.getOrDefault(false)
        }

    private fun tcpReachable(context: Context, host: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            EthernetNetwork.get(context)?.bindSocket(socket)
            socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            true
        }
    }.getOrDefault(false)
}
