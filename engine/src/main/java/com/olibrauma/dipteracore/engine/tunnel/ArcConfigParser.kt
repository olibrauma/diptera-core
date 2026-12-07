package com.olibrauma.dipteracore.engine.tunnel

import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader

/**
 * The WireGuard config issued by Soracom Arc is text in the standard `.conf` format, distributed as a QR code that
 * encodes it as is. The [com.wireguard.config.Config] parser is used as is.
 */
object ArcConfigParser {

    sealed class Result {
        data class Success(val config: Config) : Result()
        /** [detail] is what the parser said. It may say nothing. The screen turns it into words. */
        data class Failure(val detail: String?) : Result()
    }

    fun parse(qrContent: String): Result {
        return try {
            val config = Config.parse(BufferedReader(StringReader(qrContent)))
            Result.Success(config)
        } catch (e: BadConfigException) {
            Result.Failure(e.message)
        } catch (e: Exception) {
            Result.Failure(e.message)
        }
    }
}
