package iad1tya.echo.music.cloud

import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import iad1tya.echo.music.localmedia.parseTagNumber
import java.io.IOException
import okhttp3.Request

/**
 * Registry row 891 — reads one cloud file's tags WITHOUT downloading it.
 *
 * Owner 2026-12-21 («tengo 80 GB en nube y cuando le doy importar no quiero que la descargue»): the first version handed the
 * serve URL to MediaMetadataRetriever, whose platform HTTP source caches ahead of the parser (AOSP NuCachedSource2, up to
 * its high-water mark of 20 MB) — so reading a title could pull most of a song. Now the retriever reads through
 * [CloudRangeSource], a [MediaDataSource] that fetches ONLY the bytes the parser asks for, with HTTP Range requests of
 * 64 KB that grow while it reads straight on (the header of an MP3/FLAC/OGG, the `moov` box of an M4A wherever it is), and
 * that refuses to go past [MAX_BYTES_PER_FILE]: a file whose header needs more (a huge embedded picture) is taken as
 * «no tags» (its file name is its title) instead of being downloaded.
 *
 * Chosen over the ffprobe path of rows 724-725: that one reads a local path or a SAF descriptor; for a URL it would need
 * FFmpegKit's http protocol (not checked in the build Aura ships) with the credentials in its argument list. What it does
 * not read: ReplayGain (a cloud song is levelled by the unknown-loudness default, like a phone song without the tag).
 *
 * [read] null = the file could not be read (the next index tries again); a [Read] whose tags are all null = read, no tags
 * (the title is then the file name, [CloudTagFallback]). Blocking: call it off the main thread. Logs nothing.
 */
internal object CloudTagReader {
    /** The most a tag read may fetch of one file. Design value: a header plus a large embedded cover. */
    const val MAX_BYTES_PER_FILE = 8L * 1024 * 1024

    class Read(val tags: CloudTags, val picture: ByteArray?, val bytesFetched: Long)

    fun read(url: String, authorization: String, size: Long): Read? {
        val source = CloudRangeSource(url, authorization, size, MAX_BYTES_PER_FILE)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(source)
            fun text(key: Int): String? = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            val tags = CloudTags(
                title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                albumArtist = text(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                year = parseTagNumber(text(MediaMetadataRetriever.METADATA_KEY_YEAR)),
                disc = parseTagNumber(text(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                track = parseTagNumber(text(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                durationMs = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 },
            )
            val picture = runCatching { retriever.embeddedPicture }.getOrNull()?.takeIf { it.isNotEmpty() }
            // A request that failed on the way (the network, the serve) may have left the parser with half a header: not
            // «read», so the next index tries again instead of keeping empty tags for good.
            if (source.failed) null else Read(tags, picture, source.fetched)
        } catch (e: Exception) {
            // Past the budget the file is «read, no tags»: reading it again next time would fetch the same bytes again.
            if (source.overBudget && !source.failed) Read(CloudTags(), null, source.fetched) else null
        } finally {
            runCatching { retriever.release() }
            source.close()
        }
    }

    /** A small whole file through the serve (a folder's cover image), at most [limit] bytes; null on any failure. */
    fun fetchSmall(url: String, authorization: String, limit: Long): ByteArray? = try {
        val request = Request.Builder().url(url).header("Authorization", authorization).build()
        CloudLoopbackHttp.client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body.contentLength() > limit) return null
            val bytes = body.byteStream().readNBytesCompat(limit.toInt() + 1)
            bytes.takeIf { it.size <= limit && it.isNotEmpty() }
        }
    } catch (e: IOException) {
        null
    }
}

/**
 * The bytes of one cloud file as the platform parser asks for them: blocks of [BLOCK] bytes fetched with Range requests
 * through the serve, a run of consecutive blocks fetched in one request that doubles up to [MAX_RUN] blocks, the last
 * [CACHE_BLOCKS] blocks kept in memory. Nothing is fetched that the parser did not ask for, and nothing past [budget].
 */
internal class CloudRangeSource(
    private val url: String,
    private val authorization: String,
    private val size: Long,
    private val budget: Long,
) : MediaDataSource() {
    private val blocks = object : LinkedHashMap<Long, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?) = size > CACHE_BLOCKS
    }
    private var lastFetched = -2L
    private var run = 1

    @Volatile var fetched = 0L
        private set

    @Volatile var overBudget = false
        private set

    /** A request failed (network, serve, an unexpected answer): what the parser saw cannot be trusted. */
    @Volatile var failed = false
        private set

    override fun getSize(): Long = if (size > 0) size else -1L

    @Synchronized
    @Throws(IOException::class)
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        if (position < 0 || (size > 0 && position >= size)) return -1
        val index = position / BLOCK
        // Null = past the budget (the parser sees the end); a failed request throws, so it is never taken for the end.
        val block = blocks[index] ?: fetchFrom(index) ?: return -1
        val within = (position - index * BLOCK).toInt()
        if (within >= block.size) {
            // Past a block cut at the budget: refused like the next request would be.
            if (fetched >= budget) overBudget = true
            return -1
        }
        val count = minOf(length, block.size - within)
        System.arraycopy(block, within, buffer, offset, count)
        return count
    }

    /** Fetches block [index] and, when the parser reads straight on, the next ones with it. Null at the end or on failure. */
    private fun fetchFrom(index: Long): ByteArray? {
        run = if (index == lastFetched + 1) minOf(run * 2, MAX_RUN) else 1
        val start = index * BLOCK
        var end = start + run * BLOCK - 1
        if (size > 0) end = minOf(end, size - 1)
        val allowed = budget - fetched
        if (allowed <= 0L) {
            overBudget = true
            return null
        }
        // The budget ends inside this request: it is cut there, and the next one is refused.
        if (end - start + 1 > allowed) end = start + allowed - 1
        if (end < start) return null
        val wanted = end - start + 1
        val bytes = try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", authorization)
                .header("Range", "bytes=$start-$end")
                .build()
            CloudLoopbackHttp.client.newCall(request).execute().use { response ->
                // 206 is the answer to a Range request; a 200 from offset 0 is the same bytes when the range is the file.
                if (response.code != 206 && !(response.code == 200 && start == 0L)) throw IOException("cloud range ${response.code}")
                response.body.byteStream().readNBytesCompat(wanted.toInt())
            }
        } catch (e: IOException) {
            failed = true
            throw e
        }
        if (bytes.isEmpty()) {
            failed = true
            throw IOException("cloud range empty")
        }
        fetched += bytes.size
        var i = 0
        var at = index
        while (i < bytes.size) {
            val n = minOf(BLOCK.toInt(), bytes.size - i)
            blocks[at] = bytes.copyOfRange(i, i + n)
            i += n
            at++
        }
        lastFetched = at - 1
        return blocks[index]
    }

    override fun close() {
        synchronized(this) { blocks.clear() }
    }

    private companion object {
        const val BLOCK = 64L * 1024
        // At most 512 KB per request: a parser reading straight on is served in few round trips, and one that stops
        // early wastes little.
        const val MAX_RUN = 8
        const val CACHE_BLOCKS = 48
    }
}

/** InputStream.readNBytes is API 33: reads up to [max] bytes or to the end. */
internal fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(minOf(max, 256 * 1024).coerceAtLeast(0))
    val chunk = ByteArray(16 * 1024)
    var left = max
    while (left > 0) {
        val n = read(chunk, 0, minOf(chunk.size, left))
        if (n < 0) break
        out.write(chunk, 0, n)
        left -= n
    }
    return out.toByteArray()
}
