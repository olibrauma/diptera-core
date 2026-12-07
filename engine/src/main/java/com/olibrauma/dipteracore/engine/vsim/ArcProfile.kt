package com.olibrauma.dipteracore.engine.vsim

import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.KeyPair
import org.json.JSONObject
import java.io.BufferedReader
import java.io.StringReader

/**
 * One registered vSIM.
 *
 * The SIM's name is not in the QR code (a WireGuard config has only keys, addresses and endpoints). It is known only
 * by connecting and asking the metadata service.
 */
data class ArcProfile(
    /**
     * The interface's public key.
     *
     * Scanning the same vSIM's QR code again gives the same value, so it can detect duplicate registrations. Until the
     * name is known, it is the only way to tell vSIMs apart.
     */
    val id: String,
    /** The config text in wg-quick format. */
    val configText: String,
    /**
     * The SIM's name from the metadata service (actually the `name` tag).
     *
     * Held only for this run and never saved. The name can change on Soracom's side at any time, and the truth is known
     * only by connecting, so it is fetched on every launch. Saving it would keep showing the old name after a rename on
     * Soracom's side.
     *
     * It cannot be fetched when not connected, when the tunnel is down, or when the group has no metadata service, so
     * null is a normal state. The UI shows the public key instead.
     */
    val simName: String?,
    /**
     * This vSIM's SIM ID (ICCID) and IMSI. **Unlike the name, these are saved.**
     *
     * Both are fixed to the SIM and never change on Soracom's side. On the other hand, the only way to read them is the
     * metadata service, and when the group settings turn it off, every path returns `403`, and the response does not
     * even name the SIM (measured). So **there is a state where it is connected but cannot say what it is.** Keeping
     * values read once lets it say so even then.
     */
    val simId: String?,
    val imsi: String?,
    /**
     * The ID of the operator that owns this vSIM. **Also saved.**
     *
     * Like the SIM ID and IMSI, the only way to read it is the metadata service, so it is kept so it can be shown even
     * after the service is turned off. **But unlike the SIM ID and IMSI, it can change** (when a SIM is transferred
     * between operators). That is extremely rare, so it gets no special handling and is overwritten whenever it is
     * read ([withIdentity]).
     */
    val operatorId: String?,
    val addedAtMillis: Long,
    /**
     * Whether to keep overwriting AllowedIPs with the value the metadata service returns (`arcAllowedIPs`).
     *
     * This array is assembled and distributed by Soracom, and the soratun reference also says it is "automatically
     * generated or updated; do not edit". On the other hand, a vSIM registered again by hand can only start with a
     * provisional value (one `100.127.0.0/16`, for example). A placeholder **to be replaced with the real one once connected.**
     *
     * **Defaults to true.** This array is not really the user's to decide; holding it by hand is the exception. Turning
     * it off makes it the owner's.
     */
    val autoAllowedIps: Boolean = true,
) {
    /**
     * **The connection config ([configText]) is not written.** It contains the private key. A data class's default
     * string lists every property, so just logging the list or a crash report would leak the key.
     */
    override fun toString(): String =
        "ArcProfile(id=$id, simName=$simName, simId=$simId, imsi=$imsi, operatorId=$operatorId, " +
            "addedAtMillis=$addedAtMillis, autoAllowedIps=$autoAllowedIps, configText=<redacted>)"

    /** Destinations routed through the tunnel in the saved config. Empty if it cannot be read. */
    fun allowedIps(): List<String> =
        parseConfig()?.peers?.firstOrNull()?.allowedIps?.map { it.toString() }.orEmpty()

    fun parseConfig(): Config? = try {
        Config.parse(BufferedReader(StringReader(configText)))
    } catch (e: Exception) {
        null
    }

    /**
     * Returns the config with only the peer (Arc server) side replaced.
     *
     * The device's keys and addresses stay. The id is the interface's public key, so it does not change, and saving it
     * again updates the same vSIM.
     *
     * Items passed as null keep their current values. Returns null for an unreadable config, or if the result is not a
     * valid WireGuard config.
     */
    fun withServerPeer(
        publicKey: String? = null,
        endpoint: String? = null,
        allowedIps: List<String>? = null,
    ): ArcProfile? = try {
        val config = parseConfig()
        if (config == null) {
            null
        } else {
            // There may be no peer yet (a vSIM created with [blank] has only a key pair).
            // In that case, create one here. Items not passed stay empty.
            val peer = config.peers.firstOrNull()
            val builder = Peer.Builder()
                // A WireGuard peer cannot be built without a public key. Until it has been asked, use
                // [UNSET_PUBLIC_KEY], shown as "—" on screen.
                .parsePublicKey(publicKey ?: peer?.publicKey?.toBase64() ?: UNSET_PUBLIC_KEY)
            when {
                // An empty list is also an instruction. **Everything can be removed.** parseAllowedIPs("") is
                // rejected, so not passing it means "none".
                allowedIps != null -> if (allowedIps.isNotEmpty()) {
                    builder.parseAllowedIPs(allowedIps.joinToString(", "))
                }
                peer != null -> builder.addAllowedIps(peer.allowedIps)
            }
            (endpoint ?: peer?.endpoint?.orElse(null)?.toString())
                ?.let { builder.parseEndpoint(it) }
            peer?.preSharedKey?.orElse(null)?.let { builder.setPreSharedKey(it) }
            peer?.persistentKeepalive?.orElse(null)?.let { builder.setPersistentKeepalive(it) }

            val updated = Config.Builder()
                .setInterface(config.getInterface())
                .addPeer(builder.build())
                .build()
            copy(configText = updated.toWgQuickString())
        }
    } catch (e: Exception) {
        null
    }

    /**
     * Returns the config with the device's IP address rewritten. The key pair and the endpoint settings stay.
     *
     * For a vSIM added from a QR code, it holds the value Soracom distributed. For a vSIM built by hand ([blank]) it
     * is empty and is filled in here.
     */
    fun withAddresses(addresses: String): ArcProfile? = try {
        val config = parseConfig()
        val old = config?.getInterface()
        if (old == null) {
            null
        } else {
            val builder = Interface.Builder()
                .setKeyPair(old.keyPair)
                .parseAddresses(addresses)
                .addDnsServers(old.dnsServers)
                .addDnsSearchDomains(old.dnsSearchDomains)
                .excludeApplications(old.excludedApplications)
                .includeApplications(old.includedApplications)
            old.listenPort.orElse(null)?.let { builder.setListenPort(it) }
            old.mtu.orElse(null)?.let { builder.setMtu(it) }

            val updated = Config.Builder()
                .setInterface(builder.build())
                .addPeers(config.peers)
                .build()
            copy(configText = updated.toWgQuickString())
        }
    } catch (e: Exception) {
        null
    }

    /**
     * **Regenerates the key pair.** Replaces only the device side; the endpoint (Arc server) settings stay.
     *
     * The private key is not held by Soracom and the console shows it only once. The only way to reuse a vSIM that
     * lost it is "register a public key you made yourself", so that key is made here. **The private key never leaves
     * the device.**
     *
     * The id is the interface's public key, so it **changes.** It is still the same vSIM, so the caller removes the
     * registration under the old id and adds this one again. The SIM ID, IMSI and name belong to the SIM, so they carry over.
     *
     * The handshake does not succeed until the new public key is registered with Soracom.
     */
    fun withNewKeyPair(): ArcProfile? = try {
        val config = parseConfig()
        val old = config?.getInterface()
        if (old == null) {
            null
        } else {
            val keys = KeyPair()
            val builder = Interface.Builder()
                .setKeyPair(keys)
                .addAddresses(old.addresses)
                .addDnsServers(old.dnsServers)
                .addDnsSearchDomains(old.dnsSearchDomains)
                .excludeApplications(old.excludedApplications)
                .includeApplications(old.includedApplications)
            old.listenPort.orElse(null)?.let { builder.setListenPort(it) }
            old.mtu.orElse(null)?.let { builder.setMtu(it) }

            val updated = Config.Builder()
                .setInterface(builder.build())
                .addPeers(config.peers)
                .build()
            copy(id = keys.publicKey.toBase64(), configText = updated.toWgQuickString())
        }
    } catch (e: Exception) {
        null
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put(KEY_ID, id)
        put(KEY_CONFIG, configText)
        put(KEY_ADDED_AT, addedAtMillis)
        simId?.let { put(KEY_SIM_ID, it) }
        imsi?.let { put(KEY_IMSI, it) }
        operatorId?.let { put(KEY_OPERATOR_ID, it) }
        // The default is true, so also record when it is turned off (no key = default = automatic).
        put(KEY_AUTO_ALLOWED_IPS, autoAllowedIps)
    }

    companion object {
        private const val KEY_ID = "id"
        private const val KEY_CONFIG = "config"
        private const val KEY_ADDED_AT = "addedAt"
        private const val KEY_SIM_ID = "simId"
        private const val KEY_IMSI = "imsi"
        private const val KEY_OPERATOR_ID = "operatorId"
        private const val KEY_AUTO_ALLOWED_IPS = "autoAllowedIps"

        fun fromJson(o: JSONObject): ArcProfile? {
            val id = o.optString(KEY_ID).takeIf { it.isNotBlank() } ?: return null
            val configText = o.optString(KEY_CONFIG).takeIf { it.isNotBlank() } ?: return null
            return ArcProfile(
                id = id,
                configText = configText,
                // The name is not saved. It is fetched again on the next connection.
                simName = null,
                simId = o.optString(KEY_SIM_ID).takeIf { it.isNotBlank() },
                imsi = o.optString(KEY_IMSI).takeIf { it.isNotBlank() },
                operatorId = o.optString(KEY_OPERATOR_ID).takeIf { it.isNotBlank() },
                addedAtMillis = o.optLong(KEY_ADDED_AT),
                autoAllowedIps = o.optBoolean(KEY_AUTO_ALLOWED_IPS, true),
            )
        }

        /**
         * The value used in place of a public key not asked yet (32 zero bytes).
         *
         * A WireGuard peer cannot be built without a public key, but a vSIM built by hand does not know the endpoint's
         * key yet. A placeholder to represent "empty" while keeping the config valid; the screen reads it as "—"
         * ([StoredPeer]), and no connection is attempted with it.
         */
        const val UNSET_PUBLIC_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

        /**
         * The AllowedIPs used before the metadata service response has been read.
         *
         * The real array Soracom distributes is returned by the metadata service, but reading it needs the tunnel to work
         * first. soratun's authkey bootstrap solves the same chicken-and-egg problem with this one entry. All of Soracom's
         * services are inside this range, so with only this routed, the response can be read.
         *
         * https://developers.soracom.io/en/docs/arc/soratun-authkey-bootstrapping/
         */
        const val BOOTSTRAP_ALLOWED_IPS = "100.127.0.0/16"

        /**
         * **Creates a vSIM with only a key pair.** The entry point for building a connection config by hand.
         *
         * For a vSIM without a QR code (one just created in the console, or one whose private key was lost), the only
         * way is "register a public key you made yourself". That key is made here. **The private key never leaves the device.**
         *
         * The endpoint settings and the device IP address are empty. The owner fills them in, and it does not start
         * connecting until they are.
         */
        fun blank(nowMillis: Long = System.currentTimeMillis()): ArcProfile {
            val keys = KeyPair()
            val config = Config.Builder()
                .setInterface(Interface.Builder().setKeyPair(keys).build())
                // Automatic is on by default, so the one entry used until the response can be read is also in from the
                // start. Without it, it would show automatic with an empty list.
                .addPeer(
                    Peer.Builder()
                        .parsePublicKey(UNSET_PUBLIC_KEY)
                        .parseAllowedIPs(BOOTSTRAP_ALLOWED_IPS)
                        .build(),
                )
                .build()
            return ArcProfile(
                id = keys.publicKey.toBase64(),
                configText = config.toWgQuickString(),
                simName = null,
                simId = null,
                imsi = null,
                operatorId = null,
                addedAtMillis = nowMillis,
            )
        }

        /** Built from a scanned config. The id comes from the config itself. */
        fun from(config: Config, nowMillis: Long = System.currentTimeMillis()): ArcProfile =
            ArcProfile(
                id = config.getInterface().keyPair.publicKey.toBase64(),
                configText = config.toWgQuickString(),
                simName = null,
                simId = null,
                imsi = null,
                operatorId = null,
                addedAtMillis = nowMillis,
            )
    }
}

/**
 * **Whether the config is worth starting a connection with.** If something is missing, it is known on this device alone
 * that it cannot connect.
 *
 * These four count as missing. With any of them, no handshake can succeed whoever the peer is, or nothing can be sent
 * even if it does.
 *
 * - The peer's public key: no peer, or still [ArcProfile.UNSET_PUBLIC_KEY]. There is no peer to handshake with
 * - The endpoint: without a destination, this side cannot start a handshake
 * - The device IP address: without a source, packets cannot be sent (Arc accepts only the assigned source)
 * - AllowedIPs: with none, no traffic enters the tunnel
 *
 * **What cannot be known without connecting is not checked:** whether the public key is registered with Soracom,
 * whether the values are correct, whether AllowedIPs is too narrow. Those show up by starting a connection and seeing
 * whether a handshake happens ([com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.NO_HANDSHAKE]). The
 * private key is not checked either; without it, the config cannot be read.
 */
internal fun Config.isComplete(): Boolean {
    val peer = peers.firstOrNull() ?: return false
    return peer.publicKey.toBase64() != ArcProfile.UNSET_PUBLIC_KEY &&
        peer.endpoint.isPresent &&
        getInterface().addresses.isNotEmpty() &&
        peer.allowedIps.isNotEmpty()
}
