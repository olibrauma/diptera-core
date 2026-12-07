package com.olibrauma.dipteracore.ui.viewmodel

import com.olibrauma.dipteracore.engine.vsim.ArcProfile

/**
 * Values read from the saved vSIM's connection config. The connection config screen shows them beside the values
 * Soracom returns. Not a screen component; the view model builds and passes it.
 */
data class StoredPeer(
    val publicKey: String?,
    val endpoint: String?,
    val interfacePublicKey: String?,
    val addresses: String?,
    val allowedIps: List<String>,
) {
    companion object {
        fun from(profile: ArcProfile): StoredPeer? {
            val config = profile.parseConfig() ?: return null
            val peer = config.peers.firstOrNull()
            return StoredPeer(
                // The placeholder (the key of a peer not asked yet) is not a value, so it is passed as empty.
                publicKey = peer?.publicKey?.toBase64()
                    ?.takeIf { it != ArcProfile.UNSET_PUBLIC_KEY },
                endpoint = peer?.endpoint?.orElse(null)?.toString(),
                interfacePublicKey = config.getInterface().keyPair.publicKey.toBase64(),
                addresses = config.getInterface().addresses
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() },
                allowedIps = peer?.allowedIps?.map { it.toString() }.orEmpty(),
            )
        }
    }
}
