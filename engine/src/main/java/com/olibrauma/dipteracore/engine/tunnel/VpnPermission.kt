package com.olibrauma.dipteracore.engine.tunnel

import android.content.Context
import android.net.VpnService

/**
 * Whether this app has permission to use VPN. It is not a runtime permission but per-app consent recorded in Android's
 * VPN settings. The user can revoke it in VPN settings, so it is re-read whenever the screen returns.
 */
fun isVpnPermitted(context: Context): Boolean = VpnService.prepare(context) == null
