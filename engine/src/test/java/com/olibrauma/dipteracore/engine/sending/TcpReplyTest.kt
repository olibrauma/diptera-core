package com.olibrauma.dipteracore.engine.sending

import org.junit.Assert.assertEquals
import org.junit.Test

class TcpReplyTest {

    @Test
    fun `2xx is success`() {
        assertEquals(UploadResult.Success(null), tcpResult("201\n"))
    }

    @Test
    fun `non-2xx is failure, with the reply line as the reason`() {
        assertEquals(
            UploadResult.Failure("400 Subscriber configuration is not found"),
            tcpResult("400 Subscriber configuration is not found\n"),
        )
    }

    @Test
    fun `no reply is failure without a reason`() {
        assertEquals(UploadResult.Failure(null), tcpResult(""))
    }

    @Test
    fun `a reply not shaped like a status is failure, since acceptance is unknown`() {
        assertEquals(UploadResult.Failure("ok"), tcpResult("ok\n"))
    }

    @Test
    fun `reads the reply to the end of the line (does not cut it off when split)`() {
        // A stream returning one byte at a time. A single read gets only "4".
        val input = object : java.io.InputStream() {
            private val bytes = "400 Subscriber configuration is not found\nnext".toByteArray()
            private var at = 0
            override fun read(): Int = if (at < bytes.size) bytes[at++].toInt() else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (at < bytes.size) { b[off] = bytes[at++]; 1 } else -1
        }
        assertEquals("400 Subscriber configuration is not found", readReplyLine(input, maxBytes = 256))
    }

    @Test
    fun `when the peer closes or the limit is reached, what was read is the reply`() {
        assertEquals("201", readReplyLine("201".byteInputStream(), maxBytes = 256))
        assertEquals("40", readReplyLine("400 x\n".byteInputStream(), maxBytes = 2))
    }
}
