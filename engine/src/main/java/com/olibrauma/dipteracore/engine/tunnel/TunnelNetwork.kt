package com.olibrauma.dipteracore.engine.tunnel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress

/**
 * The network of this app's tunnel (VPN). **Traffic to Soracom is bound to it** ([BoundClients]).
 *
 * The destinations (Unified Endpoint, metadata service) are inside AllowedIPs, so they go through the tunnel while it
 * is up. But when the tunnel is down (disconnected from outside, reconnecting), traffic to the same destinations goes
 * out the regular network in plain text. Names are also resolved by DNS outside the tunnel, so if a forged response
 * points outside AllowedIPs, it goes out even with the tunnel up.
 *
 * So every connection is bound to this network. Without a tunnel, [network] is null and it fails without sending.
 * Names are resolved with the tunnel's DNS ([ARC_DNS_SERVERS]).
 */
class TunnelNetwork(context: Context) {

    @Volatile
    private var current: Network? = null

    init {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        // The default request excludes VPNs (NOT_VPN). Look only at VPNs. There is only one tunnel this app goes through
        // (the tunnel carries only this app; onlyFor).
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        connectivity.registerNetworkCallback(
            request,
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    current = network
                }

                override fun onLost(network: Network) {
                    if (current == network) current = null
                }
            },
        )
    }

    /** The current tunnel's network. Null if not connected. */
    fun network(): Network? = current
}

/**
 * Clients bound to the tunnel's network, **one per network, reused.** Connections are made on that network, and
 * names are resolved with [TunnelDns].
 *
 * Creating one per call would prevent connection reuse. Whether OkHttp can reuse a connection depends on the
 * equality of its destination (`Address`), which includes `dns` but not `socketFactory`. Creating `dns` each time
 * makes a different destination each time and reconnects on every send. The same client allows reuse, and a client
 * for another network has a different `dns`, so they do not mix.
 */
class BoundClients(
    private val base: OkHttpClient,
    /** Destinations with fixed addresses ([TunnelDns]). */
    private val fixed: Map<String, String>,
) {
    private var cached: Pair<Network, OkHttpClient>? = null

    /** The client bound to [network]. Recreated when the network changes. */
    @Synchronized
    fun on(network: Network): OkHttpClient =
        cached?.takeIf { it.first == network }?.second ?: base.newBuilder()
            .socketFactory(network.socketFactory)
            .dns(TunnelDns(network, fixed))
            .build()
            .also { cached = network to it }
}

/**
 * Name resolution inside the tunnel. **Destinations with fixed addresses ([fixed], name to address) return that
 * address without asking DNS.** Other names are resolved with [network]'s DNS.
 *
 * On devices with Private DNS set to "Private DNS provider hostname" (strict), name resolution inside the tunnel also
 * tries to query the specified DNS server over encryption and fails (confirmed on an emulator, 2026-11-26). The
 * destination names stay as they are in URLs and on screen.
 */
class TunnelDns(private val network: Network, private val fixed: Map<String, String>) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        fixed[hostname]?.let { listOf(InetAddress.getByAddress(hostname, InetAddress.getByName(it).address)) }
            ?: network.getAllByName(hostname).toList()
}

/**
 * The DNS servers inside the Arc tunnel. The same ones given in the session information (`dns0`, `dns1`). The config the
 * console outputs has no DNS line, so they are added when connecting ([onlyFor]). Inside 100.127.0.0/21 in AllowedIPs.
 */
val ARC_DNS_SERVERS = listOf("100.127.0.53", "100.127.1.53")
