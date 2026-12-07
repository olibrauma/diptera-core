package com.olibrauma.dipteracore.engine.vsim

import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader

/**
 * vSIMs for tests. **Keys are generated on the spot** (no real vSIM values are kept in the repository).
 *
 * Destinations are documentation addresses (192.0.2.0/24), so they reach nowhere.
 */
internal fun testProfile(endpoint: String = "192.0.2.1:11010", now: Long = 0L): ArcProfile {
    val config = Config.parse(
        BufferedReader(
            StringReader(
                """
                [Interface]
                PrivateKey = ${KeyPair().privateKey.toBase64()}
                Address = 10.0.0.2/32

                [Peer]
                PublicKey = ${KeyPair().publicKey.toBase64()}
                AllowedIPs = 100.127.0.0/16
                Endpoint = $endpoint
                """.trimIndent(),
            ),
        ),
    )
    return ArcProfile.from(config, nowMillis = now)
}

/** Storage with no capacity limit. Setting [failing] makes writes throw. */
internal class MapProfileStore(vararg initial: ArcProfile) : ProfileStore {
    private val map = linkedMapOf<String, ArcProfile>().apply { initial.forEach { put(it.id, it) } }
    var failing = false

    /** Refuses to register vSIMs for which this returns true ([ProfileRejected]). Not unwritable: must not be registered. */
    var rejects: (ArcProfile) -> Boolean = { false }

    /** How many it can hold. Null means unlimited. */
    var limit: Int? = null

    override val capacity: Int? get() = limit

    override var activeId: String? = initial.firstOrNull()?.id
        set(value) {
            check(!failing) { "Cannot write" }
            field = value
        }

    override fun list(): List<ArcProfile> = map.values.toList()

    override fun upsert(profile: ArcProfile) {
        check(!failing) { "Cannot write" }
        if (rejects(profile)) throw ProfileRejected("Refused")
        map[profile.id] = profile
    }

    override fun remove(id: String) {
        check(!failing) { "Cannot write" }
        map.remove(id)
        if (activeId == id) activeId = map.keys.firstOrNull()
    }

    override fun clearAll() {
        check(!failing) { "Cannot write" }
        map.clear()
        activeId = null
    }
}
