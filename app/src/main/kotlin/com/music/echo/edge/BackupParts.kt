package iad1tya.echo.music.edge

import java.nio.ByteBuffer

/**
 * Row 1832 (owner 2026-12-21, «todo es importante»: a big library must not hit the cloud's 24 MB limit) — a backup ZIP larger than
 * one cloud copy travels in parts, with no change to the Worker: each part is an ordinary encrypted copy ([BackupCrypto], the user's
 * own secret) at its own address.
 *
 * A ZIP that fits in one copy is uploaded exactly as before (an older app restores it). A bigger one becomes [count] parts; each
 * plaintext starts with [MAGIC], the upload's random token (16 bytes) and a number (the head: how many parts; the others: their
 * index), then its slice of the ZIP. The head lives at the ordinary address; the other parts live at addresses of the upload's own
 * token ([tailSecret]), so no other upload (a second tap, another paired phone) ever writes or deletes them. They go up first and the
 * head last; a failed upload deletes its own parts, and a restore takes a head only with all its parts. Pure: unit-tested.
 */
object BackupParts {
    const val MAGIC = "AURAP1"
    const val TOKEN_BYTES = 16
    const val HEADER_BYTES = 6 + TOKEN_BYTES + 4

    /** Largest slice of the ZIP per part: one copy is at most 24 MB on the Worker, minus this header and the encryption's 50 bytes. */
    const val CHUNK_BYTES = 23 * 1024 * 1024

    /** At most this many parts (chosen, not measured: about 230 MB, far past any real library); a bigger ZIP is «too-big». */
    const val MAX_PARTS = 10

    /** The text whose [BackupCrypto.backupId] is the address of part [index] (1+) of the upload with [token]: no other upload's. */
    fun tailSecret(secret: String, token: ByteArray, index: Int): String = "$secret#parts-${hex(token)}#$index"

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /** [hex] read back; null when it is not a token. */
    fun unhex(text: String): ByteArray? {
        if (text.length != TOKEN_BYTES * 2) return null
        return runCatching { ByteArray(TOKEN_BYTES) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }

    /** How many parts a ZIP of [size] bytes needs: 1 = the old single copy, no header. */
    fun count(size: Long): Int = if (size <= CHUNK_BYTES) 1 else ((size + CHUNK_BYTES - 1) / CHUNK_BYTES).toInt()

    /** The plaintext of part [index] of [total]: header + [slice]. */
    fun frame(token: ByteArray, index: Int, total: Int, slice: ByteArray): ByteArray {
        require(token.size == TOKEN_BYTES)
        val b = ByteBuffer.allocate(HEADER_BYTES + slice.size)
        b.put(MAGIC.toByteArray(Charsets.US_ASCII)).put(token).putInt(if (index == 0) total else index).put(slice)
        return b.array()
    }

    /** One part read back: its token, its number (head: how many parts; tail: its index) and its slice of the ZIP. */
    class Part(val token: ByteArray, val number: Int, val slice: ByteArray)

    /** The part [plain] holds, or null when it is not a part (an old single copy is the ZIP itself). */
    fun parse(plain: ByteArray): Part? {
        if (plain.size < HEADER_BYTES || String(plain, 0, MAGIC.length, Charsets.US_ASCII) != MAGIC) return null
        val b = ByteBuffer.wrap(plain)
        b.position(MAGIC.length)
        val token = ByteArray(TOKEN_BYTES).also { b.get(it) }
        val number = b.getInt()
        return Part(token, number, plain.copyOfRange(HEADER_BYTES, plain.size))
    }

    /** True when [part] is tail [index] of the upload whose head carried [token]. */
    fun belongs(part: Part, token: ByteArray, index: Int): Boolean = part.number == index && part.token.contentEquals(token)
}
