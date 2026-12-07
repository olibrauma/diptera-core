package com.olibrauma.dipteracore.engine.tunnel

import com.wireguard.config.Config
import com.wireguard.config.Interface
import java.net.InetAddress

/**
 * **Makes a tunnel that only the [packageName] app goes through.** Applied right before connecting, only to the config
 * being connected (not to the saved config or the exported QR code).
 *
 * By default, a VPN receives traffic from every app on the device. Left that way, any app's traffic to the
 * AllowedIPs destinations (Soracom's services) would go through this tunnel and could read and write the metadata
 * service as this SIM (and unless read only, even terminate it), even an app with only the internet permission.
 *
 * The app list in the config (included or excluded) is discarded. WireGuard cannot hold both at once, and there is no
 * reason to route any app but this one.
 *
 * **DNS is set to the servers inside the tunnel ([ARC_DNS_SERVERS]).** Without DNS in the config, names would be
 * resolved by DNS outside the tunnel, and a forged response could point the destination outside. If the config has
 * DNS, that is used.
 */
fun Config.onlyFor(packageName: String): Config {
    val old = getInterface()
    val scoped = Interface.Builder()
        .setKeyPair(old.keyPair)
        .addAddresses(old.addresses)
        .addDnsServers(old.dnsServers.ifEmpty { ARC_DNS_SERVERS.map(InetAddress::getByName) })
        .addDnsSearchDomains(old.dnsSearchDomains)
        .includeApplication(packageName)
    old.listenPort.orElse(null)?.let { scoped.setListenPort(it) }
    old.mtu.orElse(null)?.let { scoped.setMtu(it) }
    return Config.Builder()
        .setInterface(scoped.build())
        .addPeers(peers)
        .build()
}
