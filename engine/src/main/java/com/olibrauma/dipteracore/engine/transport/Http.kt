package com.olibrauma.dipteracore.engine.transport

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.ResponseBody

/**
 * The app's single HTTP client. **Both sending and the metadata service use it.**
 *
 * OkHttp reuses connections and threads within a client, so sharing one is the convention. Connecting and waiting
 * for each read both time out at 10 seconds. **The whole call is also cut off at [HTTP_CALL_TIMEOUT_SECONDS].** A
 * read wait does not time out while data keeps trickling in, so that alone would leave calls that never end.
 */
val SharedHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(HTTP_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

private const val HTTP_TIMEOUT_SECONDS = 10L
private const val HTTP_CALL_TIMEOUT_SECONDS = 30L

/** The most bytes read as a response body. Metadata service responses fit in a few KB. */
const val MAX_RESPONSE_BYTES = 1L shl 20

/**
 * Reads the body as a string. **Throws `IOException` without reading if it exceeds [maxBytes].** Whatever the peer
 * returns, it never uses up the device's memory.
 */
fun ResponseBody.stringAtMost(maxBytes: Long = MAX_RESPONSE_BYTES): String {
    if (contentLength() > maxBytes) throw IOException("Response too large: ${contentLength()} bytes")
    val source = source()
    if (source.request(maxBytes + 1)) throw IOException("Response too large: over $maxBytes bytes")
    return source.buffer.readString(contentType()?.charset() ?: Charsets.UTF_8)
}

/**
 * Turns a non-2xx response into one line: `HTTP 400 {body}`.
 *
 * **The body is kept.** Reasons such as Harvest Data being off or the metadata service being read only are written
 * only there.
 */
fun httpFailureText(code: Int, body: String): String =
    body.trim().let { if (it.isEmpty()) "HTTP $code" else "HTTP $code $it" }
