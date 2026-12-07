package com.olibrauma.dipteracore.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import com.olibrauma.dipteracore.ui.common.text

/** One library's license. [text] is cut out when read. */
data class OssLicense(val name: String, private val offset: Int, private val length: Int) {
    fun text(context: Context): String = runCatching {
        context.resources.openRawResource(OssLicenses.raw(context, OssLicenses.TEXT)).use { stream ->
            stream.skip(offset.toLong())
            String(ByteArray(length).also { stream.read(it) })
        }
    }.getOrDefault("")
}

/**
 * The library license list. Its content is the two raw resources oss-licenses-plugin generates at build time
 * (`third_party_license_metadata` and `third_party_licenses`). Only the data is borrowed; the screen shows it with the
 * same look as everything else. The resources are in the app module, so they are looked up by name, and empty if
 * absent. Debug builds have only one entry (`Debug License Info`).
 */
object OssLicenses {
    internal const val TEXT = "third_party_licenses"
    internal const val METADATA = "third_party_license_metadata"

    @SuppressLint("DiscouragedApi")
    internal fun raw(context: Context, name: String): Int =
        context.resources.getIdentifier(name, "raw", context.packageName)

    private var cache: List<OssLicense>? = null

    fun load(context: Context): List<OssLicense> = cache ?: read(context).also { cache = it }

    private fun read(context: Context): List<OssLicense> = runCatching {
        context.resources.openRawResource(raw(context, METADATA))
            .bufferedReader()
            .useLines { lines ->
                lines.mapNotNull(::parse).sortedBy { it.name.lowercase() }.toList()
            }
    }.getOrDefault(emptyList())

    /** Each line has the form `offset:length name`. Unreadable lines are dropped. */
    internal fun parse(line: String): OssLicense? {
        val separator = line.indexOf(' ')
        if (separator <= 0) return null
        val (offset, length) = line.substring(0, separator).split(':').let {
            if (it.size != 2) return null
            (it[0].toIntOrNull() ?: return null) to (it[1].toIntOrNull() ?: return null)
        }
        val name = line.substring(separator + 1).trim()
        return if (name.isEmpty()) null else OssLicense(name, offset, length)
    }
}
