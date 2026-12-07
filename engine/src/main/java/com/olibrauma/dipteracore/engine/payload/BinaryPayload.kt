package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The layout for sending binary. **Only for models whose layout can be reproduced.**
 *
 * Soracom's binary parser turns it back into JSON; this side only lays out bytes. So **the bytes sent and the
 * format string pasted into the group must always be a pair.** Fix only one and the pasted string still
 * validates, but the resulting JSON comes out wrong, and Soracom does not question the bytes, so there is no
 * clue. That is why [BinaryLayout] builds both from the same fields.
 *
 * The layout is written in the `binary` of the device definition file.
 *
 * https://users.soracom.io/ja-jp/docs/binary-parser/custom-format/
 */
object BinaryPayload {

    /** The model's bytes. */
    fun encode(
        snapshot: SensorSnapshot,
        selection: SensorSelection = SensorSelection.All,
        model: DeviceModel,
        sentAt: Long = System.currentTimeMillis(),
    ): ByteArray = layoutOf(model).encode(snapshot, model.effective(selection), sentAt)

    /** The string to paste into the group's binary parser. */
    fun format(model: DeviceModel): String = layoutOf(model).format()

    /** Length of those bytes. */
    fun size(model: DeviceModel): Int = layoutOf(model).size

    /** Loading the definitions checks that models able to send binary have a layout. */
    private fun layoutOf(model: DeviceModel): BinaryLayout = checkNotNull(model.binary) {
        "$model has no binary layout"
    }
}

/**
 * One layout. **Builds the bytes and the format string from the same [fields].**
 *
 * Byte positions are not written. Sequential `::` is enough, and real format strings are written that way too.
 */
internal class BinaryLayout(val fields: List<BinaryField>) {
    val size: Int = fields.sumOf { it.type.bytes }

    fun format(): String = fields.joinToString(" ") { it.format() }

    fun encode(snapshot: SensorSnapshot, on: SensorSelection, sentAt: Long): ByteArray {
        val buffer = ByteBuffer.allocate(size)
        fields.forEach { it.write(buffer, snapshot, on, sentAt) }
        return buffer.array()
    }
}

/** Where one value goes. **Never skipped, even without a value.** Byte positions would shift, so [default] is used. */
internal class BinaryField(
    val key: String,
    val type: BinaryType,
    private val condition: FieldCondition,
    private val value: FieldValue,
    private val default: Any?,
) {
    /** In the form `lat::float:64:little-endian`. The byte position is empty (sequential). */
    fun format(): String = "$key::${type.spec}"

    fun write(buffer: ByteBuffer, snapshot: SensorSnapshot, on: SensorSelection, sentAt: Long) {
        val read = if (condition.holds(snapshot, on, sentAt)) value.read(snapshot, sentAt) else null
        type.write(buffer, read ?: default)
    }
}

/** A type spelled like `int:8`, `float:64:little-endian` or `char:12`. */
internal class BinaryType private constructor(
    val spec: String,
    private val name: String,
    private val bits: Int,
    private val order: ByteOrder,
) {
    /** For `char` the number is characters; otherwise bits. */
    val bytes: Int = if (name == CHAR) bits else bits / Byte.SIZE_BITS

    /**
     * Whether a value written in the definition (`const`, `default`, `whenCharging`) fits this type. **Checked at
     * load time** (no type exceptions at send time). Characters take a string (ASCII) or a number; numeric types take only numbers.
     */
    fun accepts(value: Any): Boolean = when (name) {
        CHAR -> (value is String && Charsets.US_ASCII.newEncoder().canEncode(value)) || value is Number
        else -> value is Number
    }

    /** If [value] is null, numbers get 0 and characters get all zero bytes. */
    fun write(buffer: ByteBuffer, value: Any?) {
        buffer.order(order)
        when (name) {
            CHAR -> buffer.putAscii(value?.toString().orEmpty(), bytes)
            FLOAT -> {
                val number = (value as Number?)?.toDouble() ?: 0.0
                if (bits == 32) buffer.putFloat(number.toFloat()) else buffer.putDouble(number)
            }
            else -> {
                val number = (value as Number?)?.toLong() ?: 0L
                when (bits) {
                    8 -> buffer.put(number.toByte())
                    16 -> buffer.putShort(number.toShort())
                    32 -> buffer.putInt(number.toInt())
                    else -> buffer.putLong(number)
                }
            }
        }
    }

    companion object {
        private const val CHAR = "char"
        private const val FLOAT = "float"
        private val Spec = Regex("""(int|uint|float|char):(\d+)(?::(little|big)-endian)?""")

        /** Parses the spelling. Throws `IllegalArgumentException` if it cannot. */
        fun parse(spec: String): BinaryType {
            val match = requireNotNull(Spec.matchEntire(spec)) { "Cannot read binary type: $spec" }
            val (name, digits, endian) = match.destructured
            val bits = digits.toInt()
            val valid = when (name) {
                CHAR -> bits > 0
                FLOAT -> bits == 32 || bits == 64
                else -> bits == 8 || bits == 16 || bits == 32 || bits == 64
            }
            require(valid) { "Unsupported binary type size: $spec" }
            val order = if (endian == "little") ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            return BinaryType(spec, name, bits, order)
        }
    }
}

/** Writes ASCII as is into [length] bytes. Pads with 0 if short. */
private fun ByteBuffer.putAscii(text: String, length: Int) {
    val bytes = text.toByteArray(Charsets.US_ASCII)
    repeat(length) { put(if (it < bytes.size) bytes[it] else 0) }
}
