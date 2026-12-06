package iad1tya.echo.music.utils

import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32

/**
 * Owner 2026-12-04: «Las listas que ya cargué por completo que sus resultados queden en caché… con todo lo que sea complementado de
 * otras plataformas» (approved plan: about 30 MB on the phone, the least recently opened go first). One file per entry in [dir], all of
 * them together at most [maxBytes]: past it, the entries opened least recently ([read], [touch], [write]) are removed. A write goes to a
 * temporary file, synced, then renamed over the old one; a read takes the whole file and checks its length and checksum, so a damaged or
 * partial file is never read (it is removed). [name]s are file names: letters, digits, `.`, `-`, `_` and `~` only. Thread-safe; every
 * call does file I/O (call it off the main thread). Nothing is logged. [nowMs]: the wall clock, in milliseconds.
 */
class CompletedDataStore(
    private val dir: File,
    private val maxBytes: Long = MAX_BYTES,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()

    /** [name]'s text, or null when there is none or its file is not whole (then it is removed). */
    fun read(name: String): String? = synchronized(lock) {
        val file = fileOf(name) ?: return null
        if (!file.isFile) return null
        val text = runCatching { decode(file.readBytes()) }.getOrNull()
        if (text == null) {
            file.delete()
        } else {
            file.setLastModified(nowMs())
        }
        text
    }

    /** [name] was opened: it is the last to go. */
    fun touch(name: String) {
        synchronized(lock) { fileOf(name)?.takeIf { it.isFile }?.setLastModified(nowMs()) }
    }

    /**
     * Keeps [text] as [name] (replacing the old one only once the new one is whole on disk), then removes the least recently opened
     * entries past [maxBytes]. False when it could not be written (the old one, if any, stays) or alone it is larger than [maxBytes].
     */
    fun write(name: String, text: String): Boolean = synchronized(lock) {
        val target = fileOf(name) ?: return false
        val bytes = encode(text)
        if (bytes.size > maxBytes) return false
        val written = runCatching {
            dir.mkdirs()
            val tmp = File(dir, name + TMP)
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            tmp.renameTo(target) || run {
                tmp.delete()
                false
            }
        }.getOrDefault(false)
        if (written) {
            target.setLastModified(nowMs())
            evict(keep = target)
        }
        written
    }

    fun remove(name: String) {
        synchronized(lock) { fileOf(name)?.delete() }
    }

    /** Removes every entry whose name starts with [prefix]. */
    fun removeAll(prefix: String) {
        synchronized(lock) { dir.listFiles()?.filter { it.isFile && it.name.startsWith(prefix) }?.forEach { it.delete() } }
    }

    /** Bytes the entries take now. */
    fun sizeBytes(): Long = synchronized(lock) { dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L }

    private fun fileOf(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(dir, it) }

    /** Least recently opened first, until the whole is under [maxBytes]; a temporary file left by a write that died goes first. */
    private fun evict(keep: File) {
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        files.filter { it.name.endsWith(TMP) }.forEach { it.delete() }
        val entries = files.filterNot { it.name.endsWith(TMP) }.map { Triple(it, it.length(), it.lastModified()) }
        var total = entries.sumOf { it.second }
        for ((file, length, _) in entries.sortedBy { it.third }) {
            if (total <= maxBytes) break
            if (file == keep) continue
            if (file.delete()) total -= length
        }
    }

    companion object {
        /**
         * Owner 2026-12-04: «si tú consideras que 30 MB es suficiente». Measured on the JVM with the real encoding: a 300-track list
         * takes ~0.2 MB (~690 bytes a track), so about 150 such lists fit; an artist with every shelf full ~0.16 MB (about 190).
         */
        const val MAX_BYTES = 30L * 1024 * 1024

        private const val TMP = ".tmp"
        private const val MAGIC = "AURA1"
        private val NAME = Regex("[A-Za-z0-9._~-]{1,200}")

        @Volatile private var shared: CompletedDataStore? = null

        /** The app's one store, in [noBackupDir] (it is a cache, not the user's data: no backup). */
        fun shared(noBackupDir: File): CompletedDataStore =
            shared ?: synchronized(this) { shared ?: CompletedDataStore(File(noBackupDir, "completed_data")).also { shared = it } }

        private fun crcOf(bytes: ByteArray, from: Int): Long = CRC32().apply { update(bytes, from, bytes.size - from) }.value

        /** `AURA1 <body length> <crc32>\n<body>`. */
        internal fun encode(text: String): ByteArray {
            val body = text.toByteArray(Charsets.UTF_8)
            val header = "$MAGIC ${body.size} ${CRC32().apply { update(body) }.value}\n".toByteArray(Charsets.US_ASCII)
            return header + body
        }

        /** The body of a whole file, or null for one that is not (cut, damaged, another format). */
        internal fun decode(bytes: ByteArray): String? {
            val end = bytes.indexOf('\n'.code.toByte()).takeIf { it in 1..64 } ?: return null
            val parts = String(bytes, 0, end, Charsets.US_ASCII).split(' ')
            if (parts.size != 3 || parts[0] != MAGIC) return null
            val length = parts[1].toIntOrNull() ?: return null
            val crc = parts[2].toLongOrNull() ?: return null
            val from = end + 1
            if (bytes.size - from != length || crcOf(bytes, from) != crc) return null
            return String(bytes, from, length, Charsets.UTF_8)
        }
    }
}
