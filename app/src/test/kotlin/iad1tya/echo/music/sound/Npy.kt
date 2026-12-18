package iad1tya.echo.music.sound

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A tiny reader for the golden `.npy` files (v1/v2 header, little-endian float32, C order) of row 1691. */
internal object Npy {
    class Array32(val shape: IntArray, val data: FloatArray)

    fun read(resource: String): Array32 {
        val bytes = requireNotNull(Npy::class.java.getResourceAsStream(resource)) { "missing $resource" }.use { it.readBytes() }
        require(bytes[0] == 0x93.toByte() && String(bytes, 1, 5, Charsets.US_ASCII) == "NUMPY") { "not npy" }
        val major = bytes[6].toInt()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerLen = if (major == 1) buf.getShort(8).toInt() and 0xFFFF else buf.getInt(8)
        val headerStart = if (major == 1) 10 else 12
        val header = String(bytes, headerStart, headerLen, Charsets.US_ASCII)
        require("'<f4'" in header) { "only little-endian float32: $header" }
        require("'fortran_order': False" in header) { "only C order" }
        val shape = Regex("""'shape': \(([^)]*)\)""").find(header)!!.groupValues[1]
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { it.toInt() }.toIntArray()
        val count = shape.fold(1) { a, b -> a * b }
        buf.position(headerStart + headerLen)
        val data = FloatArray(count) { buf.float }
        return Array32(shape, data)
    }
}
