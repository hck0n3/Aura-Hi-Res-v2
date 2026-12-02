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
    private const val MIN_FREE_BYTES = 64L * 1024 * 1024

    private fun dir(context: Context): File = File(context.cacheDir, "karaoke").apply { mkdirs() }

    fun workDir(context: Context): File = File(dir(context), "work").apply { mkdirs() }

    fun file(context: Context, model: KaraokeModel, mediaId: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(mediaId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir(context), "${model.cacheTag}-$hash.pcm")
    }

    fun has(context: Context, model: KaraokeModel, mediaId: String): Boolean = file(context, model, mediaId).isFile

    /**
     * An instrumental written while it is being made, readable at the same time: the player plays [Instrumental.readyFrames]
     * of it as they come. [finish] stores it like [write] does; [abort] leaves nothing behind.
     */
    class Progressive internal constructor(
        private val target: File,
        private val part: File,
        private val map: java.nio.MappedByteBuffer,
        val instrumental: Instrumental,
    ) {
        /** Writes frames [from] until [from] + [count] of the instrumental, then lets the player have everything up to there. */
        fun write(from: Int, left: FloatArray, right: FloatArray, count: Int) {
            var at = HEADER_BYTES + from * 4
            for (i in 0 until count) {
                map.putShort(at, toShort(left[i]))
                map.putShort(at + 2, toShort(right[i]))
                at += 4
            }
            instrumental.readyFrames = from + count
        }

        fun finish(context: Context, maxBytes: Long) {
            map.force()
            // «Borrar modelos y canciones preparadas» while it was being made: the user's choice, not a failure.
            if (!part.exists()) throw KaraokeCancelled()
            if (!part.renameTo(target)) {
                part.delete()
                error("could not store the instrumental")
            }
            trim(context, maxBytes, keep = target)
        }

        fun abort() {
            part.delete()
        }
    }

    /** Starts the instrumental of [mediaId], [frames] long at [sampleRate], to be written in [Progressive.write] steps. */
    fun progressive(context: Context, model: KaraokeModel, mediaId: String, sampleRate: Int, frames: Int): Progressive {
        val target = file(context, model, mediaId)
        val part = File(target.path + ".part")
        val bytes = HEADER_BYTES + frames * 4L
        // The file is mapped and written over minutes: on a full disk that write would end the app (SIGBUS) instead of
        // failing this one song, so the room is checked first.
        if (dir(context).usableSpace < bytes + MIN_FREE_BYTES) error("no space")
        try {
            val map = RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(bytes)
                raf.channel.map(FileChannel.MapMode.READ_WRITE, 0, bytes)
            }
            map.order(ByteOrder.LITTLE_ENDIAN)
            map.putInt(0, MAGIC).putInt(4, sampleRate).putInt(8, frames)
            map.position(HEADER_BYTES)
            val pcm = map.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            map.position(0)
            return Progressive(target, part, map, Instrumental(sampleRate, frames, pcm, readyFrames = 0))
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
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
        dir(context).listFiles()?.filter { it.isFile && (it.name.endsWith(".tmp") || it.name.endsWith(".part")) && it != keep }
            ?.forEach { it.delete() }
        val files = dir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".pcm") }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    /**
     * Interleaved 16-bit stereo, [frames] long, at [sampleRate]. [readyFrames] is how much of it can be played: all of a
     * stored one, and a growing part of one still being made ([Progressive]).
     */
    class Instrumental(val sampleRate: Int, val frames: Int, val pcm: ShortBuffer, @Volatile var readyFrames: Int = frames)
}
