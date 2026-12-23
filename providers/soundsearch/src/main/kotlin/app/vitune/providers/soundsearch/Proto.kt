package app.vitune.providers.soundsearch

import okio.Buffer
import okio.ByteString
import okio.EOFException

private const val WIRE_VARINT = 0
private const val WIRE_FIXED64 = 1
private const val WIRE_BYTES = 2
private const val WIRE_FIXED32 = 5

internal class ProtoWriter {
    private val buffer = Buffer()

    fun int(field: Int, value: Int) {
        tag(field, WIRE_VARINT)
        varint(value)
    }

    fun bool(field: Int, value: Boolean) = int(field, if (value) 1 else 0)

    fun float(field: Int, value: Float) {
        tag(field, WIRE_FIXED32)
        buffer.writeIntLe(value.toRawBits())
    }

    fun string(field: Int, value: String) = bytes(field, value.encodeToByteArray())

    fun bytes(field: Int, value: ByteArray) {
        tag(field, WIRE_BYTES)
        varint(value.size)
        buffer.write(value)
    }

    fun message(field: Int, block: ProtoWriter.() -> Unit) = bytes(field, proto(block))

    fun toByteArray(): ByteArray = buffer.readByteArray()

    private fun tag(field: Int, wireType: Int) = varint((field shl 3) or wireType)

    private fun varint(value: Int) {
        var remaining = value
        while (remaining and 0x7F.inv() != 0) {
            buffer.writeByte((remaining and 0x7F) or 0x80)
            remaining = remaining ushr 7
        }
        buffer.writeByte(remaining)
    }
}

internal fun proto(block: ProtoWriter.() -> Unit) = ProtoWriter().apply(block).toByteArray()

internal data class ProtoField(
    val number: Int,
    val varint: Long? = null,
    val bytes: ByteString? = null
)

internal fun ByteString.protoFields(): List<ProtoField>? = try {
    val buffer = Buffer().write(this)

    buildList {
        while (!buffer.exhausted()) add(buffer.readField() ?: return null)
    }
} catch (_: EOFException) {
    null
}

private fun Buffer.readField(): ProtoField? {
    val tag = readVarint() ?: return null
    val number = (tag ushr 3).toInt()
    if (number <= 0) return null

    return when ((tag and 7).toInt()) {
        WIRE_VARINT -> readVarint()?.let { ProtoField(number, varint = it) }

        WIRE_FIXED64 -> {
            skip(8)
            ProtoField(number)
        }

        WIRE_BYTES -> readVarint()
            ?.takeIf { it in 0..size }
            ?.let { ProtoField(number, bytes = readByteString(it)) }

        WIRE_FIXED32 -> {
            skip(4)
            ProtoField(number)
        }

        else -> null
    }
}

private fun Buffer.readVarint(): Long? {
    var result = 0L
    for (shift in 0 until Long.SIZE_BITS step 7) {
        val byte = readByte().toLong()
        result = result or ((byte and 0x7F) shl shift)
        if (byte and 0x80 == 0L) return result
    }
    return null
}
