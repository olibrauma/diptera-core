package com.olibrauma.dipteracore.engine.sending

import com.olibrauma.dipteracore.engine.payload.BinaryPayload
import com.olibrauma.dipteracore.engine.payload.CborPayload
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.HarvestPayload
import com.olibrauma.dipteracore.engine.payload.MsgpackPayload
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import com.olibrauma.dipteracore.engine.transport.SharedHttpClient
import com.olibrauma.dipteracore.engine.transport.httpFailureText
import com.olibrauma.dipteracore.engine.transport.stringAtMost
import com.olibrauma.dipteracore.engine.transport.UNIFIED_ADDRESS
import com.olibrauma.dipteracore.engine.transport.UNIFIED_HOST
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import android.net.Network
import com.olibrauma.dipteracore.engine.tunnel.TunnelNetwork
import com.olibrauma.dipteracore.engine.tunnel.BoundClients
import com.olibrauma.dipteracore.engine.tunnel.TunnelDns
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed class UploadResult {
    /** [httpStatusCode] only for HTTP. */
    data class Success(val httpStatusCode: Int?) : UploadResult()
    /**
     * Not sent because the tunnel is not connected. **The reason is in the type**, so stopping it in the sending
     * loop or in the sender gives the same result.
     */
    data object Offline : UploadResult()

    /** [detail] is what the exception or the server's reply said. It may say nothing. */
    data class Failure(val detail: String?) : UploadResult()
}

/**
 * The endpoint that sends one record. The real one is [HarvestUploader]. Blocking, so call it from IO.
 *
 * [sentAt] is the send time (UNIX time, ms). The content's time fields are filled with it.
 */
fun interface Uploader {
    fun upload(
        sentAt: Long,
        snapshot: SensorSnapshot,
        selection: SensorSelection,
        model: DeviceModel,
        format: PayloadFormat,
        protocol: Protocol,
    ): UploadResult
}

/**
 * After the Soracom Arc WireGuard tunnel is up, sends sensor data to Harvest through Unified Endpoint
 * (HTTP, TCP, UDP).
 *
 * The destination is Unified Endpoint (uni.soracom.io = 100.127.69.42). It is inside 100.127.64.0/18 in Arc's
 * AllowedIPs, so it is reached through the tunnel. **Traffic is bound to the tunnel's network** ([TunnelNetwork]).
 * Names are not looked up in DNS but resolve to fixed addresses ([TunnelDns]). Without a tunnel, nothing is sent
 * (never sent in plain text over the regular network). It is plain HTTP, so res/xml/network_security_config.xml
 * allows cleartext for this destination only.
 *
 * Note: 100.127.100.127 is metadata.soracom.io (Air metadata service), not Unified Endpoint. POSTing there
 * returns 405.
 */
class HarvestUploader(
    /** The current tunnel's network. Nothing is sent without it. */
    private val tunnel: () -> Network?,
    client: OkHttpClient = SharedHttpClient,
) : Uploader {

    /** The client bound to the tunnel's network. Reuses connections ([BoundClients]). */
    private val clients = BoundClients(client, FIXED_ADDRESSES)

    override fun upload(
        sentAt: Long,
        snapshot: SensorSnapshot,
        selection: SensorSelection,
        model: DeviceModel,
        format: PayloadFormat,
        protocol: Protocol,
    ): UploadResult {
        val network = tunnel() ?: return UploadResult.Offline
        val bytes = encodePayload(format, snapshot, selection, model, sentAt)
        return when (protocol) {
            Protocol.HTTP -> postHttp(network, bytes, format, endpointFor(model, protocol))
            Protocol.TCP -> sendTcp(network, bytes)
            Protocol.UDP -> sendUdp(network, bytes)
        }
    }

    /** Only this protocol can state the content format with `Content-Type` ([PayloadFormat.mediaType]). */
    private fun postHttp(network: Network, bytes: ByteArray, format: PayloadFormat, endpoint: String): UploadResult {
        val request = Request.Builder()
            // The destination also depends on the model. Some models use a different port and path for HTTP.
            .url("http://$endpoint")
            .post(bytes.toRequestBody(format.mediaType.toMediaType()))
            .build()

        return try {
            clients.on(network).newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    UploadResult.Success(response.code)
                } else {
                    // 4xx bodies hold reasons such as Harvest being off, so keep them
                    UploadResult.Failure(httpFailureText(response.code, response.body?.stringAtMost()?.take(200).orEmpty()))
                }
            }
        } catch (e: IOException) {
            UploadResult.Failure(e.message)
        }
    }

    /**
     * Connects, sends, and **waits for the server's reply.**
     *
     * Closing right after writing leaves some records that were written but never stored in Harvest (measured:
     * 4 of 19). Waiting for the reply stored all of them (19 of 19). The reply comes within 100 ms.
     */
    /** Unified Endpoint's address. Not looked up in DNS ([TunnelDns]). */
    private fun unifiedAddress(network: Network): InetAddress = TunnelDns(network, FIXED_ADDRESSES).lookup(UNIFIED_HOST).first()

    private fun sendTcp(network: Network, bytes: ByteArray): UploadResult = try {
        network.socketFactory.createSocket().use { socket ->
            socket.connect(
                InetSocketAddress(unifiedAddress(network), Protocol.TCP.port),
                CONNECT_TIMEOUT_MILLIS,
            )
            socket.soTimeout = REPLY_TIMEOUT_MILLIS
            socket.getOutputStream().apply { write(bytes); flush() }
            tcpResult(readReplyLine(socket.getInputStream().buffered(), REPLY_MAX_BYTES))
        }
    } catch (e: IOException) {
        UploadResult.Failure(e.message)
    }

    /**
     * Fire and forget. **No reply.**
     *
     * No exception means success, but that only means **it left the device.** This protocol cannot tell whether it
     * arrived or whether the server accepted it.
     */
    private fun sendUdp(network: Network, bytes: ByteArray): UploadResult = try {
        DatagramSocket().use { socket ->
            network.bindSocket(socket)
            val address = unifiedAddress(network)
            socket.send(DatagramPacket(bytes, bytes.size, address, Protocol.UDP.port))
        }
        UploadResult.Success(null)
    } catch (e: IOException) {
        UploadResult.Failure(e.message)
    }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val REPLY_TIMEOUT_MILLIS = 10_000
        private const val REPLY_MAX_BYTES = 256

        /** A destination with a fixed address ([TunnelDns]). */
        private val FIXED_ADDRESSES = mapOf(UNIFIED_HOST to UNIFIED_ADDRESS)
    }
}

/**
 * Reads the one line Unified Endpoint returns over TCP.
 *
 * Replies seen: `201`, and `400 Subscriber configuration is not found` (when Harvest is off). Only 2xx counts as
 * success. Other statuses and **replies that do not look like a status** are failures, with the line itself as the
 * reason. Recording something not known to be accepted as a success would show undelivered records as delivered.
 */
internal fun tcpResult(reply: String): UploadResult {
    val line = reply.trim()
    if (line.isEmpty()) return UploadResult.Failure(null)
    val status = line.substringBefore(' ').toIntOrNull()
    return if (status != null && status in 200..299) UploadResult.Success(null) else UploadResult.Failure(line)
}

/**
 * Reads the first line of the reply. **Reads until the end of the line (newline), the peer closing, or [maxBytes].**
 * A single `read` would get only part of a reply that arrives in two packets.
 */
internal fun readReplyLine(input: InputStream, maxBytes: Int): String {
    val bytes = java.io.ByteArrayOutputStream()
    while (bytes.size() < maxBytes) {
        val next = input.read()
        if (next < 0 || next == '\n'.code) break
        bytes.write(next)
    }
    return bytes.toString(Charsets.UTF_8.name())
}

/** Builds the body in [format]. **The same input gives the same bytes.** The time is passed in too. */
internal fun encodePayload(
    format: PayloadFormat,
    snapshot: SensorSnapshot,
    selection: SensorSelection,
    model: DeviceModel,
    sentAt: Long,
): ByteArray = when (format) {
    PayloadFormat.JSON -> HarvestPayload.toJson(snapshot, selection, model, sentAt).toString().toByteArray()
    PayloadFormat.BINARY -> BinaryPayload.encode(snapshot, selection, model, sentAt)
    PayloadFormat.CBOR -> CborPayload.encode(snapshot, selection, model, sentAt)
    PayloadFormat.MSGPACK -> MsgpackPayload.encode(snapshot, selection, model, sentAt)
}
