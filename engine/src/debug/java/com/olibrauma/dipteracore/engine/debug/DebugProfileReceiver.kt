package com.olibrauma.dipteracore.engine.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.olibrauma.dipteracore.engine.Diptera

/**
 * Debug builds only. Registers a vSIM without a QR code.
 *
 *   adb shell am broadcast -a com.olibrauma.dipteracore.DEBUG_ADD_PROFILE \
 *     -n com.olibrauma.dipteracore/com.olibrauma.dipteracore.engine.debug.DebugProfileReceiver \
 *     --es conf "'[Interface]\nPrivateKey = ...\nAddress = 10.0.0.2/32\n\n[Peer]\n...'"
 *
 * The first half of `-n` is the edition's applicationId (here, Diptera Core's). It lives in :engine, so it
 * is in the debug build of every edition.
 *
 * The emulator camera can show only one QR code, so other vSIMs are added here. The content goes to the
 * same entry point as a scanned QR code, so it registers and starts connecting right away.
 *
 * **Wrap the `conf` value in single quotes inside.** Otherwise the device's sh splits it at spaces and
 * parsing fails.
 */
class DebugProfileReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Newlines cannot pass through adb as is (the remote sh treats them as commands),
        // so turn the written \n back into newlines
        val conf = intent.getStringExtra("conf")?.replace("\\n", "\n")
        if (conf.isNullOrBlank()) {
            Log.w(TAG, "conf is empty")
            return
        }
        Diptera.get().session.onQrScanned(conf)
        Log.i(TAG, "Registered")
    }

    private companion object {
        const val TAG = "DebugProfile"
    }
}
