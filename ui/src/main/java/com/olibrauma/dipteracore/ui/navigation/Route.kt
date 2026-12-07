package com.olibrauma.dipteracore.ui.navigation

import kotlinx.serialization.Serializable

/** Screen destinations. Navigation's typed routes. */
internal sealed interface Route {
    @Serializable data object Home : Route
    @Serializable data object Settings : Route
    @Serializable data object Subscriber : Route
    @Serializable data object Group : Route
    @Serializable data object UserData : Route
    @Serializable data object Detail : Route
    @Serializable data object Terminate : Route
    @Serializable data object Tags : Route
    @Serializable data object Session : Route
    @Serializable data object SessionHistory : Route
    @Serializable data object WireGuard : Route
    @Serializable data object ConfigQr : Route
    @Serializable data object ClientKey : Route
    @Serializable data object AllowedIps : Route
    @Serializable data object Telemetry : Route
    @Serializable data object Payload : Route
    @Serializable data object SecurityLegal : Route
    @Serializable data object Licenses : Route
    @Serializable data class LicenseDetail(val id: String) : Route
    /**
     * Metadata service. It sits under the settings screen, but the settings screen has no row for it. The only entry is
     * the link inside the SORACOM API license attribution ([com.olibrauma.dipteracore.ui.settings.LicenseDetailScreen]).
     */
    @Serializable data object Metadata : Route

    /** A screen the edition adds. [key] is [com.olibrauma.dipteracore.ui.edition.SettingsEntry.route]. */
    @Serializable data class Edition(val key: String) : Route
}
