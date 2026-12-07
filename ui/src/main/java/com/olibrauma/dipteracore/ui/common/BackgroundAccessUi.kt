package com.olibrauma.dipteracore.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.olibrauma.dipteracore.engine.sending.BackgroundAccess

/**
 * The Android settings screen that grants or revokes this. For exact alarms, this app's page under the special app
 * access "Alarms & reminders".
 */
internal fun BackgroundAccess.settingsIntent(context: Context): Intent = when {
    this == BackgroundAccess.EXACT_ALARMS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
    else -> appSettingsIntent(context)
}

/** This app's "App info" screen. It has the list of permissions and where to revoke each. */
internal fun appSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** Whether each is granted now. Re-read whenever the screen returns (from the Settings app, for example). */
@Composable
internal fun rememberAccessGranted(access: Set<BackgroundAccess>): Map<BackgroundAccess, Boolean> =
    rememberReadOnResume(access) { context -> access.associateWith { it.isGranted(context) } }

/** Android's VPN settings screen. It has the list of VPN apps and where to revoke each one's permission. */
internal fun vpnSettingsIntent(): Intent = Intent(Settings.ACTION_VPN_SETTINGS)

/**
 * Reads a value that changes in the Settings app with [read]. Re-read whenever the screen returns (from the Settings
 * app, for example) and when [key] changes.
 */
@Composable
internal fun <T> rememberReadOnResume(key: Any? = Unit, read: (Context) -> T): T {
    val context = LocalContext.current
    var generation by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        generation++
        onPauseOrDispose {}
    }
    return remember(key, generation) { read(context) }
}
