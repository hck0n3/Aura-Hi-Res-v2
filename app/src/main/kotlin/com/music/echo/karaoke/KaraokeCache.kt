package iad1tya.echo.music.karaoke

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

/**
 * The instrumentals already made, so a song plays without its vocals straight away the next time (limusic keeps them too,
 * up to a size the user picks). One file per song and model ([KaraokeModel.cacheTag]): a small header (magic, sample rate,
 * frames) and 16-bit stereo PCM at the SONG's own sample rate, so the player reads it frame for frame. The oldest files go
 * first once the folder passes [maxBytes]. File names are a hash of the song id: the folder says nothing about what was played.
 */
object KaraokeCache {
    private const val MAGIC = 0x41524B31 // "ARK1"
    private const val HEADER_BYTES = 12
    const val DEFAULT_MAX_BYTES = 1L shl 30

    private fun dir(context: Context): File = File(context.cacheDir, "karaoke").apply { mkdirs() }

    fun workDir(context: Context): File = File(dir(context), "work").apply { mkdirs() }

    fun file(context: Context, model: KaraokeModel, mediaId: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(mediaId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir(context), "${model.cacheTag}-$hash.pcm")
    }

    fun has(context: Context, model: KaraokeModel, mediaId: String): Boolean = file(context, model, mediaId).isFile

    /**
     * Writes the instrumental (whole, then renamed into place: a half-written file is never read) and trims the folder.
     * Throws when it cannot be stored (disk full): the caller reports the song as not prepared.
     */
    fun write(context: Context, model: KaraokeModel, mediaId: String, sampleRate: Int, left: FloatArray, right: FloatArray, maxBytes: Long) {
        val target = file(context, model, mediaId)
        val tmp = File(target.path + ".tmp")
        val frames = left.size
        try {
            RandomAccessFile(tmp, "rw").use { raf ->
                raf.setLength(HEADER_BYTES + frames * 4L)
                val mapped = raf.channel.map(FileChannel.MapMode.READ_WRITE, 0, HEADER_BYTES + frames * 4L)
                val map = mapped.order(ByteOrder.LITTLE_ENDIAN)
                map.putInt(MAGIC).putInt(sampleRate).putInt(frames)
                for (i in 0 until frames) {
                    map.putShort(toShort(left[i]))
                    map.putShort(toShort(right[i]))
                }
                mapped.force()
            }
            if (!tmp.renameTo(target)) error("could not store the instrumental")
        } finally {
            tmp.delete()
        }
        trim(context, maxBytes, keep = target)
    }

    private fun toShort(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()

    /** A read-only view of one instrumental, or null when absent or not one of ours. */
    fun open(context: Context, model: KaraokeModel, mediaId: String): Instrumental? {
        val f = file(context, model, mediaId)
        if (!f.isFile || f.length() < HEADER_BYTES) return null
        return runCatching {
            RandomAccessFile(f, "r").use { raf ->
                val map = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length()).order(ByteOrder.LITTLE_ENDIAN)
                if (map.getInt(0) != MAGIC) return null
                val rate = map.getInt(4)
                val frames = map.getInt(8)
                if (HEADER_BYTES + frames * 4L > f.length()) return null
                map.position(HEADER_BYTES)
                // Least recently PLAYED goes first when the folder is trimmed, not least recently made.
                f.setLastModified(System.currentTimeMillis())
                Instrumental(rate, frames, map.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer())
            }
        }.getOrNull()
    }

    fun sizeBytes(context: Context): Long = dir(context).listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun trim(context: Context, maxBytes: Long, keep: File) {
        // A .tmp left by a write that died with the process is dropped first.
        dir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".tmp") }?.forEach { it.delete() }
        val files = dir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".pcm") }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    /** Interleaved 16-bit stereo, [frames] long, at [sampleRate]. */
    class Instrumental(val sampleRate: Int, val frames: Int, val pcm: ShortBuffer)
}
