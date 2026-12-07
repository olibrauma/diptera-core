package com.olibrauma.dipteracore.engine.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.HttpMetadataTransport
import com.olibrauma.dipteracore.engine.Diptera
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only. Calls **only reads** of the metadata service and writes the results to Logcat.
 *
 *   adb shell am broadcast -a com.olibrauma.dipteracore.DEBUG_METADATA_PROBE \
 *     -n com.olibrauma.dipteracore/com.olibrauma.dipteracore.engine.debug.MetadataProbeReceiver \
 *     --es base http --es paths /v1/subscriber,/v1/subscriber/tags
 *
 * The first half of `-n` is the edition's applicationId (here, Diptera Core's). It lives in :engine, so it
 * is in the debug build of every edition.
 *
 * - `base`: `https` (default) | `http` | `ip`
 * - `paths`: comma-separated paths to call. Without it, reads a fixed set of five.
 *
 * Asking the real service is faster than guessing paths. It answers only while the tunnel is up.
 */
class MetadataProbeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val baseUrl = when (intent.getStringExtra("base")) {
            "http" -> MetadataClient.BASE_URL_HTTP
            "ip" -> MetadataClient.BASE_URL_IP
            else -> MetadataClient.BASE_URL_HTTPS
        }
        val paths = intent.getStringExtra("paths")
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = MetadataClient(HttpMetadataTransport(Diptera.get().tunnelNetwork::network, baseUrl))
                Log.i(TAG, "base=$baseUrl")
                if (paths.isNullOrBlank()) {
                    log("getSubscriber", client.getSubscriber())
                    log("getSubscriberField(imsi)", client.getSubscriberField("imsi"))
                    log("getSubscriberField(groupId)", client.getSubscriberField("groupId"))
                    log("getUserData", client.getUserData())
                    log("getData", client.getData())
                } else {
                    paths.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { p ->
                        log(p, client.get(p))
                    }
                }
                Log.i(TAG, "done")
            } finally {
                pending.finish()
            }
        }
    }

    private fun log(name: String, result: MetadataResult) {
        when (result) {
            is MetadataResult.Success -> Log.i(TAG, "$name OK: ${result.body.take(4000)}")
            is MetadataResult.Failure -> Log.w(TAG, "$name NG: ${result.message}")
        }
    }

    private companion object {
        const val TAG = "MetadataProbe"
    }
}
