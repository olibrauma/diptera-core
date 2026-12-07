package com.olibrauma.dipteracore.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.engine.tunnel.isVpnPermitted
import com.olibrauma.dipteracore.ui.common.appSettingsIntent
import com.olibrauma.dipteracore.ui.common.rememberReadOnResume
import com.olibrauma.dipteracore.ui.common.vpnSettingsIntent
import com.olibrauma.dipteracore.ui.edition.SecurityRow
import com.olibrauma.dipteracore.ui.edition.SettingsEntry

/**
 * Safety & regulatory. Lists the constraints on the app, split into technical and documentary.
 *
 * - [Security]: what the app can access and how it protects data. Permissions, VPN permission, and value rows the
 *   edition adds ([securityRows]; where encryption keys are stored and so on).
 * - [Legal]: what the app complies with. Rows with destinations the edition adds ([legalEntries]; privacy policy and
 *   so on), and licenses.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityLegalScreen(
    securityRows: List<SecurityRow>,
    legalEntries: List<SettingsEntry>,
    onLegalEntryRequested: (route: String) -> Unit,
    onLicensesRequested: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vpnPermitted = rememberReadOnResume(read = ::isVpnPermitted)
    SettingsPage(title = stringResource(R.string.title_security_legal), onBack = onBack) {
        stage(0) {
            section(stringResource(R.string.section_security)) {
                // The permission list and revoking are in Android's App info. The app does not build the same thing.
                chevron(
                    title = stringResource(R.string.settings_permissions_title),
                    value = stringResource(R.string.settings_permissions_summary),
                    onClick = { context.startActivity(appSettingsIntent(context)) },
                )
                // VPN permission is not a runtime permission, so it does not appear in App info's permissions. It is in Android's VPN settings.
                chevron(
                    title = stringResource(R.string.settings_vpn_title),
                    value = stringResource(
                        if (vpnPermitted) R.string.settings_vpn_permitted else R.string.settings_vpn_not_permitted,
                    ),
                    onClick = { context.startActivity(vpnSettingsIntent()) },
                )
                securityRows.forEach { row -> value(row.title(), row.value()) }
            }
            section(stringResource(R.string.section_legal)) {
                legalEntries.forEach { entry ->
                    chevron(
                        title = entry.title(),
                        value = entry.subtitle(),
                        onClick = { onLegalEntryRequested(entry.route) },
                    )
                }
                chevron(
                    title = stringResource(R.string.legal_licenses),
                    value = stringResource(R.string.legal_licenses_summary),
                    onClick = onLicensesRequested,
                )
            }
        }
    }
}
