package com.olibrauma.dipteracore.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.olibrauma.dipteracore.ui.R

/** A settings screen node. Ones with [operations] are listed in the metadata service list. */
data class SettingsNode(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val subtitle: Int,
    @param:DrawableRes val icon: Int,
    val operations: List<SimOperation> = emptyList(),
)

/**
 * The catalog of operations the metadata service exposes. The Soracom API's operations under `/subscribers/{imsi}`
 * (25 operations) plus `/v1/userdata`, split by whether they mean anything for a vSIM.
 *
 * Names and descriptions are not written here; the API reference's `summary` and `description` are copied as is
 * (the source is the OpenAPI bundled with soracom-cli: `generators/assets/soracom-api.ja.yaml`).
 * `/v1/subscriber/configuration` borrows from `getGroup`, and `/v1/subscriber/downlink/ping` from
 * `subscriberDownlinkPingToUserEquipment`.
 */
object SettingsCatalog {

    val subscriber = SettingsNode(
        id = "subscriber",
        title = R.string.catalog_subscriber_title,
        subtitle = R.string.catalog_subscriber_subtitle,
        icon = R.drawable.ic_person_fill,
        operations = listOf(
            op("getSubscriber", "GET", "", R.drawable.ic_badge),
            op(
                "setGroup", "POST", "set_group", R.drawable.ic_group_add,
                risk = SimRisks.SetGroup,
            ),
            op(
                "unsetGroup", "POST", "unset_group", R.drawable.ic_group_remove,
                risk = SimRisks.LeaveGroup,
            ),
            SimOperation(
                "getConfiguration", "(metadata only)", "GET",
                "/groups/{group_id}",
                R.drawable.ic_tune,
                metadataPath = "/v1/subscriber/configuration",
                docId = "getGroup",
            ),
            op("putSubscriberTags", "PUT", "tags", R.drawable.ic_new_label),
            op("deleteSubscriberTag", "DELETE", "tags/{tag_name}", R.drawable.ic_label_off),
        ),
    )

    private val session = SettingsNode(
        id = "session",
        title = R.string.catalog_session_title,
        subtitle = R.string.catalog_session_subtitle,
        icon = R.drawable.ic_timeline,
        operations = listOf(
            op("listSessionEvents", "GET", "events/sessions", R.drawable.ic_history),
            op(
                "deleteSubscriberSession", "POST", "delete_session", R.drawable.ic_content_cut,
                risk = SimRisks.DeleteSession,
            ),
        ),
    )

    private val data = SettingsNode(
        id = "data",
        title = R.string.catalog_data_title,
        subtitle = R.string.catalog_data_subtitle,
        icon = R.drawable.ic_storage,
        operations = listOf(
            op("getDataFromSubscriber", "GET", "data", R.drawable.ic_agriculture),
            // There is no equivalent Subscriber API operation, and no description.
            SimOperation(
                "getUserData", "(metadata only)", "GET",
                "/v1/userdata",
                R.drawable.ic_sticky_note_2,
                metadataPath = "/v1/userdata",
                docId = null,
            ),
        ),
    )

    private val terminate = SettingsNode(
        id = "terminate",
        title = R.string.catalog_terminate_title,
        subtitle = R.string.catalog_terminate_subtitle,
        icon = R.drawable.ic_delete_forever,
        operations = listOf(
            op(
                "terminateSubscriber", "POST", "terminate", R.drawable.ic_delete_forever,
                risk = SimRisks.Terminate,
            ),
            op("enableTermination", "POST", "enable_termination", R.drawable.ic_lock_open),
            op("disableTermination", "POST", "disable_termination", R.drawable.ic_lock),
            op("setExpiryTime", "POST", "set_expiry_time", R.drawable.ic_hourglass_top),
            op("unsetExpiryTime", "POST", "unset_expiry_time", R.drawable.ic_hourglass_disabled),
        ),
    )

    /**
     * Operations that can be called but have no use: ones with no point calling from this device (downlink ping), and
     * ones that do not work for virtual SIMs (deactivate, changing speed class and so on). Grouped at the end of the
     * list to see what is exposed.
     */
    private val other = SettingsNode(
        id = "other",
        title = R.string.catalog_other_title,
        subtitle = R.string.catalog_other_subtitle,
        icon = R.drawable.ic_block,
        operations = listOf(
            SimOperation(
                "subscriberDownlinkPing", "subscriberDownlinkPingToUserEquipment", "POST",
                "/subscribers/{imsi}/downlink/ping",
                R.drawable.ic_network_ping,
                metadataPath = "/v1/subscriber/downlink/ping",
            ),
            op("activateSubscriber", "POST", "activate", R.drawable.ic_play_circle),
            // Deactivate and suspend stop traffic, and the device cannot bring it back to active. Standby returns some SIMs
            // to active when they communicate, but this has not been checked with a vSIM.
            op(
                "deactivateSubscriber", "POST", "deactivate", R.drawable.ic_bedtime,
                risk = SimRisks.StopCommunication,
            ),
            op(
                "setSubscriberToStandby", "POST", "set_to_standby", R.drawable.ic_pending,
                risk = SimRisks.Standby,
            ),
            op(
                "suspendSubscriber", "POST", "suspend", R.drawable.ic_pause_circle,
                risk = SimRisks.StopCommunication,
            ),
            op("putBundles", "PUT", "bundles", R.drawable.ic_package_2),
            op("updateSpeedClass", "POST", "update_speed_class", R.drawable.ic_speed),
            op("reportLocalInfo", "POST", "report_local_info", R.drawable.ic_my_location),
            op("setImeiLock", "POST", "set_imei_lock", R.drawable.ic_phonelink_lock),
            op("unsetImeiLock", "POST", "unset_imei_lock", R.drawable.ic_smartphone),
            op("registerSubscriber", "POST", "register", R.drawable.ic_how_to_reg),
            op("sendSms", "POST", "send_sms", R.drawable.ic_sms),
        ),
    )

    /**
     * The WireGuard config saved on the device. Not an operation group, so it is not in [roots]. The only screen
     * readable without connecting, so it is placed at the top of the list.
     */
    private val wireguard = SettingsNode(
        id = "wireguard",
        title = R.string.catalog_wireguard_title,
        subtitle = R.string.catalog_wireguard_subtitle,
        icon = WIREGUARD_ICON,
    )

    /** The connection config icon. The same one is used for the list row and the empty state with no vSIM. */
    val WIREGUARD_ICON: Int get() = R.drawable.ic_vpn_key_fill

    /**
     * The screen showing the current session by combining two endpoints: `/v1/subscriber` (now) and
     * `/v1/subscriber/events/sessions` (when it was set up). The id is a name that does not collide with [session].
     */
    val currentSession = SettingsNode(
        id = "current_session",
        title = R.string.catalog_current_session_title,
        subtitle = R.string.catalog_current_session_subtitle,
        icon = R.drawable.ic_link,
    )

    /** All groups shown in the metadata service list. */
    val roots: List<SettingsNode> = listOf(subscriber, session, data, terminate, other)

    /**
     * What is shown in the settings screen's "SIM" section. The others are for checking, so they are not shown.
     * Termination is inside Subscriber, and session operations are inside Connection.
     */
    val settingsEntries: List<SettingsNode> = listOf(wireguard, subscriber, currentSession)

    /** The names descriptions are looked up by. Only these are taken from the spec. */
    val documentedOperationIds: Set<String> =
        roots.flatMap { it.operations }.mapNotNull { it.docKey }.toSet()
}
