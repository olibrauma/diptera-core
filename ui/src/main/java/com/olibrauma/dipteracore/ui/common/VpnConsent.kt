package com.olibrauma.dipteracore.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R

/**
 * Starts the flow that asks for permission to use VPN. **The root sets it.** Whatever screen it was pressed on, it
 * shows the same explanation ([VpnConsentDialog]) before going to Android's permission screen.
 */
val LocalVpnConsentRequest = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The explanation shown before Android's VPN permission screen. Shows **what VPN is used for and what goes through it**
 * before permission is asked (no system screen out of nowhere). If cancelled, the permission screen is not shown.
 */
@Composable
internal fun VpnConsentDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    SettingsDialog(
        title = stringResource(R.string.vpn_consent_title),
        confirmLabel = stringResource(R.string.action_continue),
        onConfirm = onContinue,
        onDismiss = onDismiss,
    ) {
        Text(stringResource(R.string.vpn_consent_body))
    }
}
