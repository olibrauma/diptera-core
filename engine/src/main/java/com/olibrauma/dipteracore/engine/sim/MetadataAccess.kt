package com.olibrauma.dipteracore.engine.sim

/**
 * How far the metadata service can be reached right now.
 *
 * Everything the settings screen can do sits on the metadata service, so when something is wrong, the top of the
 * screen shows what is wrong first. Faster than being refused with 405 after acting.
 */
enum class MetadataAccess {
    /** Not checked yet. */
    UNKNOWN,

    /** Can read and write. No warning. */
    OK,

    /** Reachable but read only. "Read only" is on in the group settings. */
    READ_ONLY,

    /**
     * In a group, but the metadata service is off.
     *
     * Measured: `403 You are not allowed to access Metadata Server.`
     */
    DISABLED,

    /**
     * Not in any group.
     *
     * Measured: `400 Group Configuration for {imsi} not found`. Both the status and the message differ from the 403
     * for off, so the response alone tells them apart.
     *
     * **Not being in a group wins.** Even when it is not in a group and the metadata service is off, it returns this
     * 400, not 403 (measured). So there is no state of "not sure whether it is not in a group or off".
     */
    NO_GROUP,

    /** Not reachable at all, for example because the tunnel is not up. */
    UNREACHABLE,
}

/**
 * Whether the group serves, or can serve, the metadata service. **Only not in a group and off "do not serve".**
 * In either case, asking again gives the same response, and there is no Harvest list.
 */
val MetadataAccess.servesGroup: Boolean
    get() = this != MetadataAccess.NO_GROUP && this != MetadataAccess.DISABLED

/**
 * The [MetadataAccess] when refused at the door. **The response gives the reason** (all measured).
 *
 * - Not in a group: `400 Group Configuration for {imsi} not found`
 * - Off: `403 You are not allowed to access Metadata Server.`
 * - Not even HTTP = the tunnel is not up
 *
 * **The rest have nothing to do with the group or being off.** Not in a group (400) and off (403) always respond
 * that way, so anything else has another reason, such as a 429 rate limit. Presenting it as a settings issue
 * would be untrue, so it is left as unknown.
 */
fun refusedAccess(message: String, httpStatusCode: Int?): MetadataAccess = when {
    message.contains(NO_GROUP_MARKER) -> MetadataAccess.NO_GROUP
    httpStatusCode == HTTP_FORBIDDEN -> MetadataAccess.DISABLED
    httpStatusCode == null -> MetadataAccess.UNREACHABLE
    else -> MetadataAccess.UNKNOWN
}

/** The IMSI named in the not-in-a-group refusal. Null if none. */
fun imsiInRefusal(message: String): String? = NO_GROUP_IMSI.find(message)?.groupValues?.get(1)

private const val HTTP_FORBIDDEN = 403

/** The message returned only when not in a group. `Group Configuration for {imsi} not found`. */
private const val NO_GROUP_MARKER = "Group Configuration"

/** The digits in `Group Configuration for 999999999999999 not found`. */
private val NO_GROUP_IMSI = Regex("""Group Configuration for (\d+) not found""")
